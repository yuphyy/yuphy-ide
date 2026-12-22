package yuphy.engine.llm;

import com.google.gson.JsonNull;
import com.google.gson.JsonObject;

/** Messages of the conversation in the form the API expects. */
public final class ChatMessage {
    private ChatMessage() {}

    public static JsonObject of(String role, String content) {
        JsonObject m = new JsonObject();
        m.addProperty("role", role);
        if (content == null) m.add("content", JsonNull.INSTANCE);
        else m.addProperty("content", content);
        return m;
    }
}
