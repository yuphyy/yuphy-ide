// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.testing;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.agent.Agent;
import yuphy.engine.agent.AnswerContext;
import yuphy.engine.api.Access;
import yuphy.engine.api.AgentConfig;
import yuphy.engine.api.AgentEvents;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.common.Cancel;
import yuphy.engine.llm.Endpoint;
import yuphy.engine.llm.EndpointFactory;
import yuphy.engine.llm.LlmException;
import yuphy.engine.mcp.McpOffers;
import yuphy.engine.mcp.McpServers;
import yuphy.engine.skill.Skills;
import yuphy.engine.tool.CallView;
import yuphy.engine.tool.FileChanges;
import yuphy.engine.tool.Tool;
import yuphy.engine.tool.ToolArguments;
import yuphy.engine.tool.ToolContext;
import yuphy.engine.tool.ToolResult;
import yuphy.engine.tool.Toolbox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** A project, a provider and one chat. */
public final class Lab implements AutoCloseable {
    private static int models;

    // Task worktrees have canonical roots. The OS temp directory can be a link or a short path.
    public final Path dir = Files.createTempDirectory(Fixtures.TMP, "lab").toRealPath();
    public final Path base = Files.createDirectories(dir.resolve("проект demo"));
    public final FakeProvider api = new FakeProvider(0);
    public final FakeHost host =
            new FakeHost(base, Files.createDirectories(dir.resolve("data")), api.url());
    public final List<JsonObject> events = new ArrayList<>();
    public final List<JsonObject> asked = new ArrayList<>();
    public final McpServers mcp = new McpServers(host);

    /** What the user answers to every question. */
    public String answer = "yes";

    public Cancel cancel = new Cancel();
    public Agent agent;

    public Lab() throws IOException {
        write(
                "src/main/java/shop/Cart.java",
                "package shop;\n\n"
                        + "public class Cart {\n"
                        + "    int total = 0;\n\n"
                        + "    void add(int price) {\n"
                        + "        total -= price;\n"
                        + "    }\n"
                        + "}\n");
        write("README.md", "# demo\n");
        write("build/generated/Cart.java", "class Cart {}\n");
        model("m" + models++); // what a provider refuses is remembered per model
    }

    public ProjectInfo project() {
        return host.project(FakeHost.KEY);
    }

    // ------------------------------------------------------------- settings --

    public void model(String m) {
        AgentConfig c = host.config;
        host.config =
                new AgentConfig(
                        c.baseUrl(),
                        m,
                        c.effort(),
                        c.access(),
                        c.web(),
                        c.vision(),
                        c.contextTokens(),
                        c.maxTokens(),
                        c.maxSteps(),
                        c.extraHeaders(),
                        c.extraParams(),
                        c.extraPrompt(),
                        c.disabledSkills(),
                        c.autoSkills());
    }

    public void access(String a) {
        AgentConfig c = host.config;
        host.config =
                new AgentConfig(
                        c.baseUrl(),
                        c.model(),
                        c.effort(),
                        Access.of(a),
                        c.web(),
                        c.vision(),
                        c.contextTokens(),
                        c.maxTokens(),
                        c.maxSteps(),
                        c.extraHeaders(),
                        c.extraParams(),
                        c.extraPrompt(),
                        c.disabledSkills(),
                        c.autoSkills());
    }

    public void limits(int context, int max, int steps) {
        AgentConfig c = host.config;
        host.config =
                new AgentConfig(
                        c.baseUrl(),
                        c.model(),
                        c.effort(),
                        c.access(),
                        c.web(),
                        c.vision(),
                        context,
                        max,
                        steps,
                        c.extraHeaders(),
                        c.extraParams(),
                        c.extraPrompt(),
                        c.disabledSkills(),
                        c.autoSkills());
    }

    public void more(String effort, boolean vision, String headers, String params) {
        AgentConfig c = host.config;
        host.config =
                new AgentConfig(
                        c.baseUrl(),
                        c.model(),
                        effort,
                        c.access(),
                        c.web(),
                        vision,
                        c.contextTokens(),
                        c.maxTokens(),
                        c.maxSteps(),
                        headers,
                        params,
                        c.extraPrompt(),
                        c.disabledSkills(),
                        c.autoSkills());
    }

    public void instructions(boolean web, String extraPrompt) {
        AgentConfig c = host.config;
        host.config =
                new AgentConfig(
                        c.baseUrl(),
                        c.model(),
                        c.effort(),
                        c.access(),
                        web,
                        c.vision(),
                        c.contextTokens(),
                        c.maxTokens(),
                        c.maxSteps(),
                        c.extraHeaders(),
                        c.extraParams(),
                        extraPrompt,
                        c.disabledSkills(),
                        c.autoSkills());
    }

    public void skills(Set<String> disabled, boolean auto) {
        AgentConfig c = host.config;
        host.config =
                new AgentConfig(
                        c.baseUrl(),
                        c.model(),
                        c.effort(),
                        c.access(),
                        c.web(),
                        c.vision(),
                        c.contextTokens(),
                        c.maxTokens(),
                        c.maxSteps(),
                        c.extraHeaders(),
                        c.extraParams(),
                        c.extraPrompt(),
                        disabled,
                        auto);
    }

    // ---------------------------------------------------------------- files --

    public Path chat() {
        return host.data.resolve("chat");
    }

    public Path write(String name, String s) throws IOException {
        Path f = base.resolve(name);
        Files.createDirectories(f.getParent());
        Files.writeString(f, s);
        return f;
    }

    public String read(String name) throws IOException {
        return Files.readString(base.resolve(name));
    }

    // ------------------------------------------------------------- the agent --

    public void ask(String prompt) throws Exception {
        ask(prompt, null);
    }

    public void ask(String prompt, String skill) throws Exception {
        events.clear();
        Files.createDirectories(chat());
        Endpoint endpoint =
                EndpointFactory.create(
                        host.config, host.apiKey, host.config.model(), host.config.effort());
        agent =
                new Agent(
                        new AnswerContext(
                                host,
                                project(),
                                host.config,
                                chat(),
                                endpoint,
                                mcp,
                                new AgentEvents() {
                                    @Override
                                    public void send(JsonObject e) {
                                        synchronized (events) {
                                            events.add(e);
                                        }
                                    }

                                    @Override
                                    public String ask(String id, JsonObject e) {
                                        send(e);
                                        asked.add(e);
                                        return answer;
                                    }
                                },
                                cancel));
        agent.lead(host.team);
        agent.run(prompt, skill);
    }

    /** The mistake a question must end with. */
    public LlmException fails(String prompt) throws Exception {
        try {
            ask(prompt);
        } catch (LlmException e) {
            return e;
        }
        throw new AssertionError("an error was expected");
    }

    /** The MCP servers of the last answer. */
    public McpOffers servers() {
        return agent.servers();
    }

    /** Names of the tools the model was told about in the last request. */
    public String offered() {
        List<String> names = new ArrayList<>();
        for (JsonElement e : api.last().getAsJsonArray("tools"))
            names.add(e.getAsJsonObject().getAsJsonObject("function").get("name").getAsString());
        return String.join(", ", names);
    }

    /** The answer as the page would show it. */
    public String shown() {
        StringBuilder sb = new StringBuilder();
        int mark = 0;
        for (JsonObject e : events) {
            switch (e.get("type").getAsString()) {
                case "turn" -> mark = sb.length();
                case "rewind" -> sb.setLength(mark);
                case "text" -> sb.append(e.get("text").getAsString());
                default -> {}
            }
        }
        return sb.toString();
    }

    public JsonObject step(String label, String state) {
        for (JsonObject e : events) {
            if (e.get("type").getAsString().equals("step")
                    && e.get("label").getAsString().equals(label)
                    && e.get("state").getAsString().equals(state)) return e;
        }
        throw new AssertionError("no step " + label + "/" + state + " in " + events);
    }

    public boolean any(String type, Predicate<JsonObject> p) {
        return events.stream().anyMatch(e -> e.get("type").getAsString().equals(type) && p.test(e));
    }

    /** The tools without an agent. */
    public Tools tools() {
        return new Tools(
                new Toolbox(
                        new ToolContext(host, project(), host.config, chat(), false, cancel),
                        Skills.list(host.skillsDir())));
    }

    /** Calls tools by their names, like a model. */
    public record Tools(Toolbox box) {
        public ToolResult run(String name, JsonObject arguments) {
            Tool t = box.find(name);
            return t == null
                    ? ToolResult.fail("no tool " + name)
                    : box.run(t, new ToolArguments(arguments));
        }

        public CallView view(String name, JsonObject arguments) {
            return box.find(name).view(new ToolArguments(arguments));
        }

        public FileChanges changes() {
            return box.context().changes();
        }

        public String names() {
            return String.join(", ", box.names());
        }
    }

    @Override
    public void close() {
        api.close();
        mcp.close();
    }
}
