// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.testing;

import yuphy.engine.api.Access;
import yuphy.engine.api.AgentConfig;
import yuphy.engine.api.CapabilityPolicy;
import yuphy.engine.api.Host;
import yuphy.engine.api.ModelConnection;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.git.GitStyle;
import yuphy.engine.llm.LlmClient;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** A program around the engine that only records what it is told. */
public class FakeHost implements Host {
    public static final String KEY = "demo-0123456789";

    public final Path base;
    public final Path data;
    public final List<String> calls = new CopyOnWriteArrayList<>();
    public final StringBuffer output = new StringBuffer();
    public volatile AgentConfig config;
    public volatile String apiKey = "secret-key";
    public volatile HttpClient http = LlmClient.clientBuilder().build();
    public volatile TeamSetup team = TeamSetup.NONE;

    /** Besides the main one. */
    public final Map<String, ModelConnection> connections = new ConcurrentHashMap<>();

    public volatile boolean remembers;
    public volatile GitStyle git = GitStyle.DEFAULT;
    public final Map<String, String> extraEnvironment = new ConcurrentHashMap<>();

    /** Settings of MCP servers. */
    public volatile String mcp = "";

    public volatile CapabilityPolicy policy = CapabilityPolicy.CHAT;

    @Override
    public CapabilityPolicy toolPolicy(ProjectInfo project) {
        return policy;
    }

    @Override
    public boolean taskWorkspace(ProjectInfo project) {
        return policy.mode() == CapabilityPolicy.Mode.TASK;
    }

    public FakeHost(Path base, Path data, String baseUrl) {
        this.base = base;
        this.data = data;
        this.config = config(baseUrl, "test-model", "full");
    }

    public static AgentConfig config(String baseUrl, String model, String access) {
        return new AgentConfig(
                baseUrl,
                model,
                "",
                Access.of(access),
                false,
                false,
                128_000,
                0,
                50,
                "",
                "",
                "",
                Set.of(),
                true);
    }

    public ProjectInfo project(String key) {
        if (!key.equals(ProjectInfo.TALK)) return new ProjectInfo(key, "demo-shop", base);
        Path files = data.resolve("chat").resolve("files");
        files.toFile().mkdirs();
        return new ProjectInfo(key, "Чат", files);
    }

    @Override
    public boolean remembers() {
        return remembers;
    }

    @Override
    public TeamSetup team() {
        return team;
    }

    @Override
    public ModelConnection connection(String id) {
        ModelConnection c = id == null ? null : connections.get(id);
        return c != null ? c : new ModelConnection(config, () -> apiKey);
    }

    @Override
    public HttpClient httpClient() {
        return http;
    }

    @Override
    public Path dataDir() {
        return data;
    }

    @Override
    public Path skillsDir() {
        return data.resolve("skills");
    }

    @Override
    public GitStyle gitStyle() {
        return git;
    }

    @Override
    public String mcpServers() {
        return mcp;
    }

    @Override
    public Map<String, String> environment() {
        if (extraEnvironment.isEmpty()) return System.getenv();
        Map<String, String> variables = new HashMap<>(System.getenv());
        variables.putAll(extraEnvironment);
        return variables;
    }

    @Override
    public Process start(List<String> command, Path workDir) throws IOException {
        Map<String, String> variables = new HashMap<>(environment());
        variables.remove("JAVA_TOOL_OPTIONS");
        variables.remove("_JAVA_OPTIONS");
        return startWithEnvironment(command, variables, workDir);
    }

    @Override
    public Process startWithEnvironment(List<String> command, Map<String, String> env, Path workDir)
            throws IOException {
        ProcessBuilder b =
                new ProcessBuilder(command).directory(workDir.toFile()).redirectErrorStream(true);
        b.environment().clear();
        b.environment().putAll(env);
        return b.start();
    }

    @Override
    public Process startSeparate(List<String> command, Map<String, String> env, Path workDir)
            throws IOException {
        calls.add("server " + command);
        ProcessBuilder b = new ProcessBuilder(command).directory(workDir.toFile());
        b.environment().putAll(env);
        return b.start();
    }

    @Override
    public void commandOutput(ProjectInfo project, String text) {
        output.append(text);
    }

    @Override
    public void projectChanged(ProjectInfo project) {
        calls.add("changed");
    }

    @Override
    public void attention(ProjectInfo project, String text) {
        calls.add("attention " + text);
    }

    @Override
    public void log(String message, Throwable error) {
        calls.add("log " + message + " " + error);
        System.out.println("LOG: " + message);
        if (error != null) error.printStackTrace(System.out);
    }
}
