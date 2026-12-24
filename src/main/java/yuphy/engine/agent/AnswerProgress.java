// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Lang;
import yuphy.engine.llm.AnswerListener;

import java.util.function.Function;

/** Passes the answer of the model to the chat while it is being written. */
final class AnswerProgress implements AnswerListener {
    private final Progress progress;
    private final Function<String, String> preparing;
    private boolean thinking;

    /**
     * @param preparing what to say when the model has begun to write a call of this tool
     */
    AnswerProgress(Progress progress, Function<String, String> preparing) {
        this.progress = progress;
        this.preparing = preparing;
    }

    @Override
    public void text(String delta) {
        thinking = false;
        progress.text(delta);
    }

    @Override
    public void thinking(String delta) {
        if (!thinking) progress.status(Lang.t("Thinking…", "Думает…"));
        thinking = true;
        progress.thought(delta);
    }

    @Override
    public void toolStarted(String name) {
        thinking = false;
        progress.status(preparing.apply(name));
    }

    @Override
    public void restart() {
        progress.rewind();
    }

    @Override
    public void waiting(String reason, long seconds) {
        progress.status(
                reason
                        + Lang.t(". Trying again in ", ". Повтор через ")
                        + seconds
                        + Lang.t(" s…", " с…"));
    }

    @Override
    public void dropped(String what) {
        progress.notice(what);
    }
}
