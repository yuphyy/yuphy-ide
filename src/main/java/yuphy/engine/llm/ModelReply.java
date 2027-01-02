// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import java.util.ArrayList;
import java.util.List;

/** A whole answer of the model. */
public final class ModelReply {
    private String observedModel;

    void observeModel(String id) {
        if (id == null) return;
        if (!Models.valid(id) || (observedModel != null && !observedModel.equals(id)))
            observedModel = "";
        else observedModel = id;
    }

    /** Only an exact stable ID can contribute evidence across tasks. */
    public boolean confirms(String id) {
        return id != null && id.equals(observedModel) && !id.isEmpty();
    }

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
    public boolean incompleteCalls;
    public boolean generatedCallIds;
    public int promptTokens;
    public int completionTokens;
    public boolean promptReported;
    public boolean completionReported;

    /** Some providers give only the combined number. */
    public int totalTokens = -1;

    /** The answer has reached the limit of tokens. */
    public boolean cutOff() {
        return finish.equals("length");
    }
}
