package yuphy.engine.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.common.Json;
import yuphy.engine.common.Texts;
import yuphy.engine.llm.ChatMessage;
import yuphy.engine.llm.ModelReply;
import yuphy.engine.llm.ToolCall;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The conversation of one chat as the model sees it, kept in the chat folder between questions. */
public final class History {
    private static final String CLEARED =
            "[Old result removed to save space. Call the tool again if it is needed.]";
    private static final int IMAGE_TOKENS = 1500;

    final List<JsonObject> messages = new ArrayList<>();
    private final Permissions permissions = new Permissions();

    /** Skills whose instructions are in the conversation. */
    final Set<String> skills = new LinkedHashSet<>();

    /** Tokens per character, measured from the provider's own numbers when it sends them. */
    double ratio = 1 / 3.0;

    /** The model that wrote the last answers; empty when it is not known. */
    private String writer = "";

    private final Path file;
    private JsonObject seen = new JsonObject();

    private History(Path file) {
        this.file = file;
    }

    public static History load(Path chatDir) {
        History h = new History(chatDir.resolve(".agent").resolve("history.json"));
        if (!Files.isRegularFile(h.file)) return h;
        try {
            JsonObject o = Json.parse(Files.readString(h.file));
            if (o == null) return h;
            for (JsonElement e : o.getAsJsonArray("messages")) h.messages.add(e.getAsJsonObject());
            if (o.has("allowCommands") && o.get("allowCommands").getAsBoolean())
                h.permissions.allowCommands();
            if (o.has("ratio")) h.ratio = Math.max(0.1, Math.min(1, o.get("ratio").getAsDouble()));
            if (o.has("writer")) h.writer = o.get("writer").getAsString();
            if (o.has("allowedTools"))
                for (JsonElement e : o.getAsJsonArray("allowedTools"))
                    h.permissions.tools().add(e.getAsString());
            if (o.has("skills"))
                for (JsonElement e : o.getAsJsonArray("skills")) h.skills.add(e.getAsString());
            if (o.has("seen")) h.seen = o.getAsJsonObject("seen");
        } catch (IOException | RuntimeException e) {
            h.messages.clear(); // a damaged file: the chat goes on without its past
        }
        h.closeCalls();
        return h;
    }

    public Permissions permissions() {
        return permissions;
    }

    /** Forgets the conversation: the agent is asked only once. */
    void clear() {
        messages.clear();
        skills.clear();
        seen = new JsonObject();
    }

    void restoreSeen(Map<String, String> to) {
        for (Map.Entry<String, JsonElement> e : seen.entrySet())
            to.put(e.getKey(), e.getValue().getAsString());
    }

    void save(Map<String, String> seenNow) throws IOException {
        JsonObject o = new JsonObject();
        JsonArray arr = new JsonArray();
        messages.forEach(arr::add);
        o.add("messages", arr);
        o.addProperty("allowCommands", permissions.commands());
        o.addProperty("ratio", ratio);
        o.addProperty("writer", writer);
        JsonObject s = new JsonObject();
        seenNow.forEach(s::addProperty);
        o.add("seen", s);
        JsonArray sk = new JsonArray();
        skills.forEach(sk::add);
        o.add("skills", sk);
        JsonArray at = new JsonArray();
        permissions.tools().forEach(at::add);
        o.add("allowedTools", at);
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling("history.json.tmp");
        Files.write(tmp, Json.GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    static String role(JsonObject m) {
        return String.valueOf(Json.text(m, "role"));
    }

    /**
     * Adds the user's message; two in a row are joined, because some models insist on alternation.
     */
    void user(String text) {
        if (!messages.isEmpty()) {
            JsonObject last = messages.get(messages.size() - 1);
            if (role(last).equals("user") && last.get("content").isJsonPrimitive()) {
                last.addProperty("content", last.get("content").getAsString() + "\n\n" + text);
                return;
            }
        }
        messages.add(ChatMessage.of("user", text));
    }

    void toolResult(String callId, String content) {
        JsonObject m = ChatMessage.of("tool", content);
        m.addProperty("tool_call_id", callId);
        messages.add(m);
    }

    /** Every tool call must have an answer, or the provider refuses the whole conversation. */
    void closeCalls() {
        for (int i = 0; i < messages.size(); i++) {
            JsonElement calls = messages.get(i).get("tool_calls");
            if (calls == null || !calls.isJsonArray()) continue;
            int at = i + 1;
            List<String> answered = new ArrayList<>();
            while (at < messages.size() && role(messages.get(at)).equals("tool")) {
                answered.add(Json.text(messages.get(at), "tool_call_id"));
                at++;
            }
            for (JsonElement c : calls.getAsJsonArray()) {
                String id = Json.text(c.getAsJsonObject(), "id");
                if (answered.contains(id)) continue;
                JsonObject m = ChatMessage.of("tool", "Interrupted by the user.");
                m.addProperty("tool_call_id", id);
                messages.add(at++, m);
            }
        }
    }

    /** The state before a question, for the case when the question gets no answer. */
    Runnable bookmark() {
        int size = messages.size();
        JsonObject last = size == 0 ? null : messages.get(size - 1).deepCopy();
        List<String> open = List.copyOf(skills);
        return () -> {
            while (messages.size() > size) messages.remove(messages.size() - 1);
            if (last != null && messages.size() == size) messages.set(size - 1, last);
            skills.retainAll(open);
        };
    }

    /**
     * The last words of the agent, without its thoughts; an empty string when it has said nothing.
     */
    String lastAnswer() {
        if (messages.isEmpty()) return "";
        JsonObject m = messages.get(messages.size() - 1);
        String s =
                role(m).equals("assistant") && !m.has("tool_calls")
                        ? Json.text(m, "content")
                        : null;
        return s == null ? "" : withoutThoughts(s);
    }

    private static String withoutThoughts(String s) {
        return (s.startsWith("<think>") && s.contains("</think>")
                        ? s.substring(s.indexOf("</think>") + 8)
                        : s)
                .strip();
    }

    /**
     * Marks a stopped answer, so that the model does not take the next question for a part of the
     * previous one.
     */
    void stopped() {
        if (!messages.isEmpty() && !role(messages.get(messages.size() - 1)).equals("assistant")) {
            messages.add(ChatMessage.of("assistant", "(The user stopped this answer.)"));
        }
    }

    /**
     * Another model goes on with the conversation. The thoughts of the previous one and what its
     * provider adds to the calls mean nothing to it, and some providers refuse them.
     */
    void handover(String model) {
        if (!writer.isEmpty() && !writer.equals(model)) {
            for (JsonObject m : messages) {
                if (!role(m).equals("assistant")) continue;
                m.remove("reasoning_content");
                m.remove("reasoning");
                String text = Json.text(m, "content");
                if (text != null && text.startsWith("<think>"))
                    m.addProperty("content", withoutThoughts(text));
                if (!m.has("tool_calls") || !m.get("tool_calls").isJsonArray()) continue;
                for (JsonElement c : m.getAsJsonArray("tool_calls"))
                    c.getAsJsonObject().keySet().retainAll(Set.of("id", "type", "function"));
            }
            ratio = 1 / 3.0;
        }
        writer = model;
    }

    /** Images of the previous questions are not sent again. */
    void dropImages() {
        for (JsonObject m : messages) {
            if (m.has("content") && m.get("content").isJsonArray())
                m.addProperty(
                        "content",
                        "[An image was shown here. Read the file again if it is needed.]");
        }
    }

    // ---------------------------------------------------------------- size --

    private static int[] measure(JsonObject m) {
        if (m.has("content") && m.get("content").isJsonArray()) return new int[] {200, 1};
        return new int[] {Json.GSON.toJson(m).length(), 0};
    }

    static int chars(List<JsonObject> list) {
        int n = 0;
        for (JsonObject m : list) n += measure(m)[0];
        return n;
    }

    static int images(List<JsonObject> list) {
        int n = 0;
        for (JsonObject m : list) n += measure(m)[1];
        return n;
    }

    int tokens(List<JsonObject> list, int extraChars) {
        return (int) ((chars(list) + extraChars) * ratio) + images(list) * IMAGE_TOKENS;
    }

    /** Learns how many tokens a character takes for this model and language. */
    void calibrate(int sentChars, int sentImages, int promptTokens) {
        int text = promptTokens - sentImages * IMAGE_TOKENS;
        if (sentChars < 2000 || text < 200) return;
        ratio = Math.max(0.1, Math.min(1, text / (double) sentChars));
    }

    /** Removes long results of old tool calls and long texts of old edits. */
    void prune() {
        int tools = 0;
        for (int i = messages.size() - 1; i >= 0; i--) {
            JsonObject m = messages.get(i);
            if (role(m).equals("tool")) {
                String c = Json.text(m, "content");
                if (++tools > 6 && c != null && c.length() > 400 && !c.contains("<skill name="))
                    m.addProperty("content", CLEARED);
                continue;
            }
            if (tools <= 6) continue;
            m.remove("reasoning_content");
            m.remove("reasoning");
            if (m.has("tool_calls")) {
                for (JsonElement e : m.getAsJsonArray("tool_calls"))
                    shorten(e.getAsJsonObject().getAsJsonObject("function"));
            }
        }
    }

    private static void shorten(JsonObject function) {
        String args = Json.text(function, "arguments");
        if (args == null || args.length() < 1000) return;
        JsonObject a = Json.parse(args);
        if (a == null) return;
        for (String k : new ArrayList<>(a.keySet())) {
            String v = Json.text(a, k);
            if (v != null && v.length() > 400) a.addProperty(k, "[removed to save space]");
        }
        function.addProperty("arguments", Json.GSON.toJson(a));
    }

    /**
     * Where the recent part that fits into {@code maxTokens} begins; it never starts with a tool
     * result.
     */
    int recentStart(int maxTokens) {
        int start = messages.size(), sum = 0;
        for (int i = messages.size() - 1; i > 0; i--) {
            sum += tokens(List.of(messages.get(i)), 0);
            if (sum > maxTokens) break;
            if (!role(messages.get(i)).equals("tool")) start = i;
        }
        return start;
    }

    /** The conversation as plain text for making a summary. */
    static String transcript(List<JsonObject> list, int maxChars) {
        StringBuilder sb = new StringBuilder();
        for (JsonObject m : list) {
            String role = role(m), text = Json.text(m, "content");
            if (text != null && !text.isEmpty()) {
                sb.append("[")
                        .append(role)
                        .append("] ")
                        .append(Texts.cutMiddle(text, role.equals("tool") ? 1500 : 6000))
                        .append("\n\n");
            }
            if (m.has("tool_calls")) {
                for (JsonElement e : m.getAsJsonArray("tool_calls")) {
                    JsonObject f = e.getAsJsonObject().getAsJsonObject("function");
                    sb.append("[call] ")
                            .append(Json.text(f, "name"))
                            .append(' ')
                            .append(Texts.cutMiddle(String.valueOf(Json.text(f, "arguments")), 800))
                            .append("\n\n");
                }
            }
        }
        return Texts.cutMiddle(sb.toString(), maxChars);
    }

    /** Puts a summary in the place of the messages before {@code cut}. */
    void replaceBefore(int cut, String summary) {
        List<JsonObject> tail = new ArrayList<>(messages.subList(cut, messages.size()));
        skills.clear(); // their instructions are gone too and may be opened again
        messages.clear();
        user(summary);
        for (JsonObject m : tail) {
            if (messages.size() == 1
                    && role(m).equals("user")
                    && m.get("content").isJsonPrimitive()) user(m.get("content").getAsString());
            else messages.add(m);
        }
    }

    // ------------------------------------------------- answers of the model --

    /**
     * Puts the answer into the history and returns the parsed arguments of its calls (null when
     * broken).
     */
    List<JsonObject> answer(ModelReply r, String model) {
        JsonObject m =
                ChatMessage.of("assistant", r.text.isEmpty() && !r.calls.isEmpty() ? null : r.text);
        // Models want their earlier reasoning back, complete and unchanged: without it they plan
        // worse and some
        // of them (DeepSeek) refuse the next request. MiniMax expects it in the text, where it came
        // from.
        if (!r.reasoning.isBlank()) {
            if (!r.reasoningField.isEmpty()) m.addProperty(r.reasoningField, r.reasoning);
            else if (model.toLowerCase(Locale.ROOT).contains("minimax"))
                m.addProperty("content", "<think>" + r.reasoning + "</think>\n\n" + r.text);
            else if (!r.calls.isEmpty()) m.addProperty("reasoning_content", r.reasoning);
        }
        List<JsonObject> parsed = new ArrayList<>();
        if (!r.calls.isEmpty()) {
            JsonArray calls = new JsonArray();
            for (ToolCall c : r.calls) {
                JsonObject a = arguments(c.arguments());
                parsed.add(a);
                JsonObject raw = c.raw();
                if (a == null) raw.getAsJsonObject("function").addProperty("arguments", "{}");
                calls.add(raw);
            }
            m.add("tool_calls", calls);
        }
        messages.add(m);
        return parsed;
    }

    private static JsonObject arguments(String s) {
        try {
            JsonElement e = JsonParser.parseString(s);
            if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString())
                e = JsonParser.parseString(e.getAsString());
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Pictures the model has asked for: they can be shown only in a message of the user. */
    void showImages(List<Path> files) throws IOException {
        JsonArray parts = new JsonArray();
        JsonObject title = new JsonObject();
        title.addProperty("type", "text");
        title.addProperty(
                "text",
                "Images requested with Read: "
                        + String.join(
                                " ", files.stream().map(f -> f.getFileName().toString()).toList()));
        parts.add(title);
        for (Path f : files) {
            String type = Texts.extension(f.getFileName().toString()).substring(1);
            JsonObject url = new JsonObject();
            url.addProperty(
                    "url",
                    "data:image/"
                            + (type.equals("jpg") ? "jpeg" : type)
                            + ";base64,"
                            + Base64.getEncoder().encodeToString(Files.readAllBytes(f)));
            JsonObject part = new JsonObject();
            part.addProperty("type", "image_url");
            part.add("image_url", url);
            parts.add(part);
        }
        JsonObject m = new JsonObject();
        m.addProperty("role", "user");
        m.add("content", parts);
        messages.add(m);
    }
}
