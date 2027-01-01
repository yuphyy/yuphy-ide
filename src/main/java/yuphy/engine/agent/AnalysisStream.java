// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Secrecy;
import yuphy.engine.llm.AnswerListener;

/** Stream only completed, masked passages. Structured attempts and tool envelopes stay private. */
final class AnalysisStream implements AnswerListener {
    private static final int PREVIEW = 32000;
    private final String key;
    private final AnswerListener listener;
    private final boolean silent;
    private final StringBuilder received = new StringBuilder();
    private String shown = "";
    private int last;
    private boolean capped;
    private String pending = "";

    AnalysisStream(String key, AnswerListener listener, boolean silent) {
        this.key = key;
        this.listener = listener;
        this.silent = silent;
    }

    @Override
    public void text(String delta) {
        if (silent || capped || delta.isEmpty()) return;
        if (received.length() + delta.length() > PREVIEW) {
            capped = true;
            return;
        }
        received.append(delta);
        if (!pending.isEmpty()) {
            if (!delta.contains("<")) publish(pending);
            pending = "";
        }
        int length = received.length();
        char end = received.charAt(length - 1);
        if (end != '\n' && end != '.' && end != '!' && end != '?') return;
        if (last > 0 && length - last < 128) return;
        last = length;
        String text = received.toString();
        if (text.contains("<") || text.contains("-----BEGIN")) return;
        pending = Secrecy.mask(text, key);
    }

    void interrupted() {
        if (!pending.isEmpty()) publish(pending);
    }

    @Override
    public void restart() {
        received.setLength(0);
        pending = "";
        last = 0;
        capped = false;
        if (!shown.isEmpty()) listener.restart();
        shown = "";
    }

    private void publish(String value) {
        if (!value.startsWith(shown)) {
            listener.restart();
            shown = "";
        }
        if (value.length() > shown.length()) listener.text(value.substring(shown.length()));
        shown = value;
    }

    String finish(String text) {
        StringBuilder result = new StringBuilder();
        int from = 0;
        while (from < text.length()) {
            int open = text.indexOf("<think>", from);
            int close = text.indexOf("</think>", from);
            if (close >= 0 && (open < 0 || close < open)) {
                result.setLength(0);
                from = close + 8;
            } else if (open < 0) {
                result.append(text, from, text.length());
                break;
            } else {
                result.append(text, from, open);
                if (close < 0) break;
                from = close + 8;
            }
        }
        String safe = Secrecy.mask(result.toString(), key);
        if (!silent) publish(safe);
        return safe;
    }
}
