// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import yuphy.engine.common.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Puts an answer together from its pieces. */
final class AnswerAssembler {
    final ModelReply reply = new ModelReply();
    private final AnswerListener listener;

    /** Something of this answer is on the screen already. */
    private boolean shown;

    private final StringBuilder text = new StringBuilder();
    private final StringBuilder reasoning = new StringBuilder();
    private final List<Part> parts = new ArrayList<>();

    /**
     * Beginning of the answer while it may still be a &lt;think&gt; tag; null when that is decided.
     */
    private StringBuilder head = new StringBuilder();

    private boolean inThink;

    private static final class Part {
        int index = -1;
        String id = "";
        final StringBuilder name = new StringBuilder();
        final StringBuilder args = new StringBuilder();
        JsonElement extra;
    }

    private final boolean planned;

    AnswerAssembler(AnswerListener listener) {
        this(listener, false);
    }

    AnswerAssembler(AnswerListener listener, boolean planned) {
        this.planned = planned;
        this.listener = listener;
    }

    int strictBytes() {
        return listener.strictBytes();
    }

    boolean strict() {
        return strictBytes() > 0;
    }

    boolean shown() {
        return shown;
    }

    void usage(JsonObject o) {
        if (o.has("model") && o.get("model") instanceof JsonPrimitive model && model.isString())
            reply.observeModel(model.getAsString());
        JsonElement u = o.get("usage");
        if (u == null || !u.isJsonObject()) return;
        JsonObject usage = u.getAsJsonObject();
        int prompt = tokens(usage, "prompt_tokens");
        int completion = tokens(usage, "completion_tokens");
        if (prompt >= 0) {
            reply.promptReported = true;
            reply.promptTokens = Math.max(reply.promptTokens, prompt);
        }
        if (completion >= 0) {
            reply.completionReported = true;
            reply.completionTokens = Math.max(reply.completionTokens, completion);
        }
        reply.totalTokens = Math.max(reply.totalTokens, tokens(usage, "total_tokens"));
    }

    private static int tokens(JsonObject usage, String key) {
        String value = Json.text(usage, key);
        if (value == null) return -1;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            // A malformed optional counter must not break an otherwise valid answer.
            return -1;
        }
    }

    void finish(JsonObject choice) {
        String f = Json.text(choice, "finish_reason");
        if (f != null && !f.isEmpty()) reply.finish = f;
    }

    void delta(JsonObject d) {
        for (String field : List.of("reasoning_content", "reasoning")) {
            String t = Json.text(d, field);
            if (t != null && !t.isEmpty()) {
                reasoning.append(t);
                reply.reasoningField = field;
                shown = true;
                listener.thinking(t);
                break;
            }
        }
        JsonElement c = d.get("content");
        if (strict()
                && (c != null && !c.isJsonNull() && !string(c)
                        || d.has("function_call")
                        || d.has("refusal") && !d.get("refusal").isJsonNull()))
            reply.incompleteCalls = true;
        if (c != null && c.isJsonPrimitive()) {
            content(c.getAsString());
        } else if (c != null && c.isJsonArray()) { // a list of typed parts
            for (JsonElement p : c.getAsJsonArray()) {
                if (!p.isJsonObject()) continue;
                String t = Json.text(p.getAsJsonObject(), "text");
                if (t != null && !"thinking".equals(Json.text(p.getAsJsonObject(), "type")))
                    content(t);
            }
        }
        JsonElement tc = d.get("tool_calls");
        if (!reply.finish.isEmpty() && !d.isEmpty()) reply.incompleteCalls = true;
        if (tc != null && !tc.isJsonNull() && !tc.isJsonArray()) reply.incompleteCalls = true;
        if (tc != null && tc.isJsonArray()) {
            for (JsonElement e : tc.getAsJsonArray()) {
                if (e.isJsonObject()) call(e.getAsJsonObject());
                else reply.incompleteCalls = true;
            }
        }
    }

    private void content(String s) {
        if (s.isEmpty()) return;
        if (strict()) {
            if (s.length() > listener.strictBytes() - text.length()) reply.incompleteCalls = true;
            else text.append(s);
            return;
        }
        if (inThink) {
            reasoning.append(s);
            int close = reasoning.indexOf("</think>");
            shown = true;
            if (close < 0) {
                listener.thinking(s);
                return;
            }
            String rest = reasoning.substring(close + 8).replaceFirst("^\\s+", "");
            reasoning.setLength(close);
            inThink = false;
            show(rest);
            return;
        }
        if (head != null) {
            head.append(s);
            String h = head.toString().stripLeading();
            if (h.startsWith("<think>")) {
                head = null;
                inThink = true;
                content(h.substring(7).isEmpty() ? "\n" : h.substring(7));
                return;
            }
            if (h.isEmpty() || "<think>".startsWith(h)) return; // not enough to decide
            String all = head.toString();
            head = null;
            show(all);
            return;
        }
        show(s);
    }

    private void show(String s) {
        if (s.isEmpty()) return;
        shown = true;
        text.append(s);
        listener.text(s);
    }

    /**
     * A piece of a tool call. Normally the pieces of one call share an "index"; some providers
     * leave it out or send several whole calls under the same one, so a new id also starts a new
     * call.
     */
    private void call(JsonObject o) {
        if (!validChunk(o)) reply.incompleteCalls = true;
        String id = Json.text(o, "id");
        JsonElement fe = o.get("function");
        JsonObject f = fe != null && fe.isJsonObject() ? fe.getAsJsonObject() : new JsonObject();
        String name = Json.text(f, "name");
        int index =
                o.has("index") && o.get("index").isJsonPrimitive() ? Json.number(o, "index") : -1;

        Part part = null;
        if (index >= 0) {
            for (Part p : parts) if (p.index == index) part = p; // the last one with this index
        } else if (id != null && !id.isEmpty()) {
            for (Part p : parts) if (p.id.equals(id)) part = p;
        } else if (name == null || name.isEmpty()) {
            part = parts.isEmpty() ? null : parts.get(parts.size() - 1);
        }
        boolean other =
                part != null
                        && id != null
                        && !id.isEmpty()
                        && !part.id.isEmpty()
                        && !part.id.equals(id)
                        && name != null
                        && !name.isEmpty();
        // A complete replay is a second event for the plan ledger, not a JSON delta.
        if (planned
                && part != null
                && id != null
                && name != null
                && !name.isEmpty()
                && part.id.equals(id)
                && !part.args.isEmpty()
                && Json.uniqueObject(part.args.toString())) other = true;
        if (part == null || other) {
            part = new Part();
            part.index = index;
            parts.add(part);
        }
        if (id != null && !id.isEmpty() && !part.id.isEmpty() && !part.id.equals(id))
            reply.incompleteCalls = true;
        if (id != null && !id.isEmpty()) part.id = id;
        if (name != null && !name.isEmpty() && !part.name.toString().equals(name)) {
            part.name.append(name);
            shown = true;
            listener.toolStarted(part.name.toString());
        }
        JsonElement a = f.get("arguments");
        if (a != null && a.isJsonPrimitive()) part.args.append(a.getAsString());
        else if (a != null && a.isJsonObject()) part.args.append(Json.GSON.toJson(a));
        if (o.has("extra_content")) part.extra = o.get("extra_content"); // Gemini needs it back
    }

    private static boolean validChunk(JsonObject entry) {
        if (!Set.of("index", "id", "type", "function", "extra_content").containsAll(entry.keySet()))
            return false;
        if (entry.has("type") && !new JsonPrimitive("function").equals(entry.get("type")))
            return false;
        if (entry.has("id")
                && (!string(entry.get("id"))
                        || entry.get("id").getAsString().isBlank()
                        || entry.get("id").getAsString().chars().anyMatch(Character::isISOControl)))
            return false;
        if (entry.has("index")
                && (!(entry.get("index") instanceof JsonPrimitive n)
                        || !n.isNumber()
                        || !n.getAsString().matches("[0-9]{1,9}"))) return false;
        if (!(entry.get("function") instanceof JsonObject function)) return false;
        if (!Set.of("name", "arguments").containsAll(function.keySet()) || function.isEmpty())
            return false;
        if (function.has("name")
                && (!string(function.get("name")) || function.get("name").getAsString().isBlank()))
            return false;
        return !function.has("arguments")
                || string(function.get("arguments"))
                || function.get("arguments").isJsonObject();
    }

    private static boolean string(JsonElement value) {
        return value instanceof JsonPrimitive p && p.isString();
    }

    ModelReply done() {
        if (head != null && head.length() > 0) {
            String rest = head.toString();
            head = null;
            show(rest);
        }
        String t = text.toString();
        int close = t.indexOf("</think>");
        if (!strict() && close >= 0 && !t.substring(0, close).contains("<think>")) {
            // the opening tag was part of the prompt template, so the reasoning looked like an
            // answer
            reasoning.append(t, 0, close);
            t = t.substring(close + 8).stripLeading();
            listener.restart();
            if (!t.isEmpty()) listener.text(t);
        }
        reply.text = t;
        reply.reasoning = reasoning.toString();
        int n = 0;
        for (Part p : parts) {
            if (p.name.isEmpty()) {
                reply.incompleteCalls = true;
                continue;
            }
            if (p.id.isEmpty()) reply.generatedCallIds = true;
            if (p.args.toString().isBlank()) reply.incompleteCalls = true;
            String id =
                    p.id.isEmpty()
                            ? "call_" + Long.toString(System.nanoTime(), 36) + "_" + n
                            : p.id;
            n++;
            String args = p.args.toString().isBlank() ? "{}" : p.args.toString();
            JsonObject raw = new JsonObject();
            raw.addProperty("id", id);
            raw.addProperty("type", "function");
            JsonObject f = new JsonObject();
            f.addProperty("name", p.name.toString());
            f.addProperty("arguments", args);
            raw.add("function", f);
            if (p.extra != null) raw.add("extra_content", p.extra);
            reply.calls.add(new ToolCall(id, p.name.toString(), args, raw));
        }
        return reply;
    }
}
