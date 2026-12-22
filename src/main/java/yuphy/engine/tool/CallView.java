package yuphy.engine.tool;

/** How a call is shown in the chat: "Edit" + "src/App.java". */
public record CallView(String label, String target, String tool) {}
