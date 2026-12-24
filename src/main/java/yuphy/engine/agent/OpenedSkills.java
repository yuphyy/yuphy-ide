// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.api.AgentConfig;
import yuphy.engine.common.Lang;
import yuphy.engine.skill.AutoSkills;
import yuphy.engine.skill.Skill;
import yuphy.engine.skill.Skills;
import yuphy.engine.tool.CallView;

import java.io.IOException;
import java.util.List;

/**
 * Opens skills by themselves when the code at hand belongs to one, and remembers which ones the
 * model has read.
 */
final class OpenedSkills {
    private final AutoSkills matching;
    private final History history;
    private final Progress progress;
    private final int maxLength;
    private int steps;

    OpenedSkills(List<Skill> skills, AgentConfig config, History history, Progress progress) {
        this.matching = new AutoSkills(config.autoSkills() ? skills : List.of());
        this.history = history;
        this.progress = progress;
        this.maxLength = config.contextTokens() / 2;
    }

    void opened(Skill s) {
        history.skills.add(s.name());
    }

    /**
     * Instructions for a request; empty when no skill fits. One is enough: the others follow when
     * their files appear.
     */
    String forRequest(String prompt) throws IOException {
        for (AutoSkills.Match m : matching.forText(prompt)) {
            String text = open(m);
            if (!text.isEmpty()) return text + "\n\n";
        }
        return "";
    }

    /** Instructions for a file the agent has just touched. */
    String forFile(String path) throws IOException {
        AutoSkills.Match m = matching.forFile(path);
        String text = m == null ? "" : open(m);
        return text.isEmpty() ? "" : "\n\n" + text;
    }

    /** Empty when the skill is open already or too long for the model's context. */
    private String open(AutoSkills.Match m) throws IOException {
        Skill s = m.skill();
        if (history.skills.contains(s.name())) return "";
        String text = Skills.instructions(s, null);
        if (text.length() > maxLength) return "";
        opened(s);
        progress.step(
                "a" + ++steps,
                new CallView(Lang.t("Skill", "Навык"), s.name(), "Skill"),
                "ok",
                Lang.t("opened by itself: ", "подключён сам: ") + m.why());
        return "The skill below belongs to the kind of code at hand ("
                + m.why()
                + "). Follow it where it applies.\n\n"
                + text;
    }
}
