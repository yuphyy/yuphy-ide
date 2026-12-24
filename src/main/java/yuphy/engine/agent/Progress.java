// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonObject;

import yuphy.engine.api.AgentEvents;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.tool.CallView;

/** Tells the chat what the agent does. */
final class Progress {
    private static final int MAX_TARGET = 2000;

    private final AgentEvents events;

    Progress(AgentEvents events) {
        this.events = events;
    }

    static JsonObject event(String type) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        return o;
    }

    private static JsonObject event(String type, String text) {
        JsonObject o = event(type);
        o.addProperty("text", text);
        return o;
    }

    /**
     * @param state run, wait, ok, err or denied
     */
    static JsonObject step(String id, CallView v, String state) {
        JsonObject o = event("step");
        o.addProperty("id", id);
        o.addProperty("label", v.label());
        o.addProperty("tool", v.tool());
        // The permission prompt must show the command that will actually run.
        String target = state.equals("wait") ? v.target() : Secrecy.mask(v.target());
        o.addProperty("target", Texts.cutEnd(target, MAX_TARGET));
        o.addProperty("state", state);
        return o;
    }

    void send(JsonObject event) {
        events.send(event);
    }

    /** See {@link AgentEvents#ask}. */
    String ask(String id, JsonObject question) {
        return events.ask(id, question);
    }

    void step(String id, CallView v, String state, String note) {
        JsonObject o = step(id, v, state);
        if (!note.isEmpty()) o.addProperty("note", note);
        send(o);
    }

    void text(String text) {
        send(event("text", text));
    }

    void thought(String text) {
        send(event("think", text));
    }

    /** What is going on now; the next one replaces it. */
    void status(String text) {
        send(event("status", text));
    }

    /** Words of the program, not of the model. */
    void notice(String text) {
        send(event("notice", text));
    }

    /**
     * A request to the model begins: when it is repeated, everything after this event is removed.
     */
    void turn() {
        send(event("turn"));
    }

    void rewind() {
        send(event("rewind"));
    }
}
