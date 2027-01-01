// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.api;

/** Explicit HTTP opt-in. A file declaration belongs to one selected model only. */
public record Responses(boolean enabled, String pdfModel, boolean graphics) {
    public static final Responses OFF = new Responses(false, "", false);

    public boolean pdf(String model) {
        return enabled
                && !pdfModel.isBlank()
                && pdfModel.equals(model)
                && !"default".equalsIgnoreCase(model)
                && !"auto".equalsIgnoreCase(model);
    }
}
