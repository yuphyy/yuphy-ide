// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonArray;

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
        offers = found;
        servers = found.offers().stream().map(o -> new ServerTool(context, o)).toList();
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
        return Stream.concat(own.stream().filter(Tool::offered), servers.stream());
    }

    public JsonArray definitions() {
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
        return offered().map(Tool::name).toList();
    }
}
