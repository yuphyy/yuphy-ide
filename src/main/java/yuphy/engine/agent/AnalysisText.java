// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Secrecy;
import yuphy.engine.file.TextFile;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.MaterialRoute.Mode;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.material.ReadRequest;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.BooleanSupplier;

record AnalysisText(
        String text, String address, boolean partial, EvidencePlan.Selection selection) {
    static boolean code(String ext) {
        return java.util.Set.of(
                        "java", "kt", "kts", "py", "js", "jsx", "ts", "tsx", "rs", "c", "h", "cpp",
                        "cs", "go", "sh", "swift", "rb", "sql", "scala", "php")
                .contains(ext);
    }

    static AnalysisText load(
            SourceRef source,
            Part part,
            Selection grant,
            EvidencePlan plan,
            boolean search,
            boolean code,
            Mode actual,
            ProviderProfile profile,
            int first,
            boolean complete,
            Cancel cancel)
            throws IOException {
        var read =
                ReadRequest.selected(
                        source,
                        source.owner(),
                        profile.identity(),
                        grant,
                        part,
                        ReadRequest.Purpose.EXCERPT,
                        profile.identity().optionsRevision(),
                        "",
                        0,
                        cancel);
        boolean range = first > 0;
        long limit =
                search
                        ? plan.localLimit()
                        : actual == Mode.ASSISTED && !code ? 65536 : profile.contextTokens() * 8L;
        StringBuilder result = new StringBuilder();
        ReadRequest.Cursor cursor = null;
        boolean partial = range && complete;
        int end = 0;
        long used = 0;
        do {
            var report = read.pull(cursor);
            cancel.check();
            if (report.block() == null) throw new IOException(report.reason());
            var block = report.block();
            partial |= block.omitted() || report.unknownCoverage() && report.next() == null;
            used += block.text().getBytes(StandardCharsets.UTF_8).length;
            if (used > limit && (search || actual == Mode.ASSISTED && !code)) {
                partial = true;
                break;
            }
            end = block.location().last();
            result.append(block.text());
            cursor = report.next();
            if (result.length() > limit || !AnalysisWindow.space(result.length() * 2L))
                throw AnalysisSource.narrow();
        } while (cursor != null);
        String address = (range ? first : 1) + "–" + end;
        if (!search) return new AnalysisText(result.toString(), address, partial, null);
        var selection = plan.select(result.toString(), range ? first : 1, actual, partial, cancel);
        var fragments = selection.fragments();
        String span = fragments.getFirst().id() + "–" + fragments.getLast().id();
        return new AnalysisText(selection.data(), span, selection.omitted(), selection);
    }

    static String original(
            SourceRef source,
            ProviderProfile profile,
            Part part,
            Selection selection,
            Mode mode,
            BooleanSupplier current,
            Cancel cancel)
            throws IOException {
        if (source.size() > 0
                && (source.size() > Integer.MAX_VALUE - 8
                        || source.size() > profile.contextTokens() * 8L
                        || !AnalysisWindow.space(source.size()))) throw AnalysisSource.narrow();
        if (source.size() > 0) {
            var piece =
                    new Piece(
                            part,
                            Feature.TEXT,
                            Feature.TEXT,
                            "UTF-8",
                            Coverage.COMPLETE,
                            source.size(),
                            1);
            try (var in =
                    ReadRequest.direct(source, source.owner(), profile.identity(), selection, true)
                            .open(piece, cancel)) {
                byte[] bytes = in.readNBytes((int) source.size() + 1);
                String text =
                        TextFile.binary(bytes)
                                ? null
                                : TextFile.strict(bytes, StandardCharsets.UTF_8);
                if (text != null
                        && bytes.length == source.size()
                        && text.equals(Secrecy.mask(text))) return text;
            } catch (IOException unavailable) {
                if (mode == Mode.NATIVE || !current.getAsBoolean() || source.changedOnDisk(cancel))
                    throw unavailable;
                // Auto may still offer the same approved selection as sanitized text.
            }
        }
        return null;
    }
}
