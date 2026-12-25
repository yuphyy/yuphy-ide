// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.git.GitInfo;
import yuphy.engine.git.GitStyle;
import yuphy.engine.skill.Skill;
import yuphy.engine.skill.Skills;
import yuphy.engine.tool.CallView;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Makes the message for the model from the words of the user: adds a chosen skill or the text of a
 * "/" command.
 */
final class RequestText {
    private final AnswerContext context;
    private final Progress progress;

    RequestText(AnswerContext context, Progress progress) {
        this.context = context;
        this.progress = progress;
    }

    String ofSkill(Skill skill, String text) throws IOException {
        progress.step(
                "skill", new CallView(Lang.t("Skill", "Навык"), skill.name(), "Skill"), "ok", "");
        return Skills.instructions(skill, null)
                + "\n\nThe user chose this skill for the following request:\n\n"
                + text;
    }

    /**
     * @param prompt the words of the user alone
     * @param text the same with what the program has added
     * @return null when there is nothing to ask the model about; the user has been told why
     */
    String ofCommand(Commands.Command command, String prompt, String text) {
        String rules = "";
        if ((command.facts() || command.git()) && !context.host().gitEnabled(context.project())) {
            progress.text(
                    Lang.t(
                            "Enable Git in Commit first.",
                            "Сначала включите Git в разделе «Коммит»."));
            return null;
        }
        if (command.facts()) {
            progress.status(Lang.t("Looking at the git history…", "Смотрит историю git…"));
            GitInfo git = new GitInfo(context.host(), context.project().base(), context.cancel());
            GitInfo.Facts facts = command.name().equals("why") ? git.why(prompt) : git.conflicts();
            if (facts.problem() != null) {
                progress.text(facts.problem());
                return null;
            }
            rules =
                    "\n\n<git>\n"
                            + Texts.cutMiddle(facts.text(), context.config().contextTokens())
                            + "\n</git>";
        } else if (command.git()) {
            Path base = context.project().base();
            rules =
                    " "
                            + style(base)
                                    .forCommand(
                                            command.name(), GitStyle.currentBranch(base), prompt);
        }
        return command.prompt() + rules + "\n\nThe user's words:\n\n" + text;
    }

    private GitStyle style(Path base) {
        GitStyle settings = context.host().gitStyle();
        try {
            return GitStyle.of(settings, base);
        } catch (IOException e) {
            progress.notice(
                    e.getMessage()
                            + Lang.t(
                                    " The rules from the settings are used.",
                                    " Действуют правила из настроек."));
            return settings;
        }
    }
}
