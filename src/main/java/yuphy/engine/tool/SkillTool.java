// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.skill.Skill;
import yuphy.engine.skill.Skills;

import java.io.IOException;
import java.util.List;

/** Opens the instructions of a skill. */
final class SkillTool implements Tool {
    private final List<Skill> skills;

    SkillTool(List<Skill> skills) {
        this.skills = skills;
    }

    @Override
    public Effect effect() {
        return Effect.NOTHING;
    }

    @Override
    public String name() {
        return "Skill";
    }

    @Override
    public boolean offered() {
        return !skills.isEmpty();
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                "Skill",
                "Loads the instructions of a skill from the list in the system prompt. Call it"
                        + " before starting work the skill describes.",
                ToolSchema.properties(
                        "name",
                        ToolSchema.property("string", "Name of the skill"),
                        "arguments",
                        ToolSchema.property("string", "Optional arguments for the skill")),
                "name");
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView(
                Lang.t("Skill", "Навык"), Texts.orEmpty(a.text("name", "skill")), name());
    }

    @Override
    public String working() {
        return Lang.t("Opening a skill…", "Открывает навык…");
    }

    @Override
    public ToolResult run(ToolArguments a) throws IOException {
        String name = a.required("name", "skill");
        Skill s = find(name);
        if (s == null)
            throw new ToolError(
                    "There is no skill named "
                            + name
                            + ". Available: "
                            + String.join(", ", skills.stream().map(Skill::name).toList()));
        return ToolResult.ok(Skills.instructions(s, a.text("arguments", "args")), "");
    }

    /** Null when there is no such skill. */
    Skill find(String name) {
        String n = Skills.slug(name);
        return skills.stream().filter(s -> s.name().equals(n)).findFirst().orElse(null);
    }
}
