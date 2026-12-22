package yuphy.engine.document.content;

/** Pictures by the paths that stand in the text. */
public interface Pictures {
    /** Null when there is no such picture. */
    Picture get(String path);
}
