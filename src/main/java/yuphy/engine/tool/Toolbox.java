// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonArray;

import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.mcp.McpOffers;
import yuphy.engine.skill.Skill;

import java.io.IOException;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/** The tools of one answer: the own ones and the ones of MCP servers. */
public final class Toolbox {
    private final ToolContext context;
    private final CommandTool commands;
    private final SkillTool skills;
    private final List<Tool> own;
    private List<ServerTool> servers = List.of();
    private McpOffers offers = McpOffers.EMPTY;

    public Toolbox(ToolContext context, List<Skill> installed) {
        this(context, installed, UnaryOperator.identity());
    }

    public Toolbox(
            ToolContext context, List<Skill> installed, UnaryOperator<String> maskProviderKey) {
        this.context = context;
        this.commands = new CommandTool(context, maskProviderKey);
        this.skills = new SkillTool(installed);
        this.own =
                List.of(
                        new ReadTool(context),
                        new GlobTool(context),
                        new GrepTool(context),
                        new EditTool(context),
                        new WriteTool(context),
                        commands,
                        new WebPageTool(context),
                        skills,
                        new CellsTool(context),
                        new PdfTool(context));
    }

    public ToolContext context() {
        return context;
    }

    /** Adds the tools of MCP servers. */
    public void connect(McpOffers found) {
        if (!context.manualServers()) found = McpOffers.blocked(context.policy().reason());
        else if (!found.current(context.host(), context.project()))
            found = McpOffers.blocked(McpOffers.changed());
        offers = found;
        servers = found.offers().stream().map(o -> new ServerTool(context, o)).toList();
    }

    /** Drop both schemas and instructions. Never open a replacement channel mid-answer. */
    public boolean revoked() {
        if (offers.offers().isEmpty() && offers.instructions().isEmpty()) return false;
        if (context.manualServers() && offers.current(context.host(), context.project()))
            return false;
        connect(McpOffers.blocked(McpOffers.changed()));
        return true;
    }

    public McpOffers offers() {
        return offers;
    }

    /** "Git Bash", for the model; only when the agent may run commands. */
    public String shell() {
        return commands.shellName();
    }

    public Skill skill(String name) {
        return skills.find(name);
    }

    private Stream<Tool> offered() {
        return Stream.concat(own.stream(), servers.stream()).filter(this::available);
    }

    public boolean available(Tool tool) {
        if (!context.current()
                || !(own.contains(tool) || servers.contains(tool))
                || !tool.offered()) return false;
        return switch (tool.effect()) {
            case NOTHING -> context.allows(Effect.READ_PROJECT);
            case FILES -> context.canEdit();
            case COMMAND -> context.canRun();
            case NETWORK -> context.allows(Effect.NETWORK_READ);
            case SERVER -> tool instanceof ServerTool && context.manualServers();
            case UNKNOWN -> false;
        };
    }

    public JsonArray definitions() {
        revoked();
        JsonArray a = new JsonArray();
        offered().map(Tool::definition).forEach(a::add);
        return a;
    }

    /** Null for an unknown name. Letter case does not matter. */
    public Tool find(String name) {
        for (ServerTool t : servers) if (t.name().equalsIgnoreCase(name)) return t;
        if (CommandTool.NAMES.stream().anyMatch(name::equalsIgnoreCase)) return commands;
        return own.stream().filter(t -> t.name().equalsIgnoreCase(name)).findFirst().orElse(null);
    }

    /** Mistakes come back as results: the model reads them and tries again. */
    public ToolResult run(Tool tool, ToolArguments arguments) {
        if (tool instanceof ServerTool
                || (tool.effect() == Tool.Effect.COMMAND && context.confirmCommand()))
            return ToolResult.fail(McpOffers.changed());
        return runConfirmed(tool, arguments);
    }

    /**
     * The dispatcher has resolved any interactive decision. Recheck revocation after the prompt.
     */
    public ToolResult runConfirmed(Tool tool, ToolArguments arguments) {
        if (!available(tool)) return ToolResult.fail(McpOffers.changed());
        try {
            return tool.run(arguments);
        } catch (ToolError e) {
            return ToolResult.fail(e.getMessage());
        } catch (IOException e) {
            return ToolResult.fail(
                    "Error: " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** Tools the model is told about. */
    public List<String> names() {
        revoked();
        return offered().map(Tool::name).toList();
    }
}
