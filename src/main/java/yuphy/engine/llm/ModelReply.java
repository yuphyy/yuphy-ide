package yuphy.engine.llm;

import java.util.ArrayList;
import java.util.List;

/** A whole answer of the model. */
public final class ModelReply {
    public String text = "";

    /** Reasoning of the model when the provider returns it in a separate field. */
    public String reasoning = "";

    /**
     * The field it came in ("reasoning_content" or "reasoning"); empty when it was a &lt;think&gt;
     * tag in the text.
     */
    public String reasoningField = "";

    public final List<ToolCall> calls = new ArrayList<>();
    public String finish = "";
    public int promptTokens;
    public int completionTokens;

    /** The answer has reached the limit of tokens. */
    public boolean cutOff() {
        return finish.equals("length");
    }
}
