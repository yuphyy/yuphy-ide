// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.llm.ProviderProfile.Feature;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Planning only. A route cannot open a path, grant access, install a handler or send data. */
public final class MaterialRoute {
    private MaterialRoute() {}

    public enum Mode {
        AUTO,
        NATIVE,
        HYBRID,
        ASSISTED
    }

    public enum Location {
        ORIGINAL,
        PAGE,
        PARAGRAPH,
        SLIDE,
        LINES,
        SHEET,
        TIME
    }

    public enum Channel {
        DIRECT,
        TOOL,
        FORM
    }

    public enum Coverage {
        COMPLETE,
        PARTIAL,
        TRUNCATED
    }

    public enum Execution {
        LOCAL,
        EXTERNAL
    }

    public record Source(
            String project, String task, String environment, String path, String fingerprint) {
        public Source {
            if (project.isBlank()
                    || task.isBlank()
                    || environment.isBlank()
                    || path.isBlank()
                    || fingerprint.isBlank()) throw new IllegalArgumentException();
        }
    }

    /** Exact coordinates. Permissions for individual parts never imply the original container. */
    public record Part(
            Source source, Location location, String label, long start, long end, boolean hidden) {
        public Part {
            Objects.requireNonNull(source);
            Objects.requireNonNull(location);
            if (start < 0 || end < start || (location == Location.SHEET && label.isBlank()))
                throw new IllegalArgumentException();
        }
    }

    /** Supplied by the host for this operation after checking the actual recipient. */
    public record Selection(
            ProviderProfile.Identity recipient,
            Source source,
            Set<Part> readable,
            Set<Part> transferable,
            boolean allowHidden,
            BooleanSupplier current) {
        public Selection {
            Objects.requireNonNull(recipient);
            Objects.requireNonNull(source);
            Objects.requireNonNull(current);
            readable = Set.copyOf(readable);
            transferable = Set.copyOf(transferable);
        }

        public boolean permits(Part part) {
            return current.getAsBoolean()
                    && source.equals(part.source())
                    && readable.contains(part)
                    && transferable.contains(part)
                    && (!part.hidden() || allowHidden);
        }
    }

    public record Handler(
            String id,
            String version,
            Set<Feature> inputs,
            Execution execution,
            Set<Effect> effects,
            long workingBytes,
            boolean cancellable) {
        public Handler {
            inputs = Set.copyOf(inputs);
            effects = Set.copyOf(effects);
            if (id.isBlank() || version.isBlank() || workingBytes < 0 || execution == null)
                throw new IllegalArgumentException();
        }
    }

    /** An address and evidence, never the actual bytes. */
    public record Piece(
            Part part,
            Feature input,
            Feature representation,
            String method,
            Coverage coverage,
            long bytes,
            int tokens) {
        public Piece {
            Objects.requireNonNull(part);
            Objects.requireNonNull(input);
            Objects.requireNonNull(representation);
            Objects.requireNonNull(coverage);
            if (method.isBlank() || tokens < 1 || bytes < 1) throw new IllegalArgumentException();
        }
    }

    public record Offer(Mode mode, Channel channel, List<Piece> pieces, Handler handler) {
        public Offer {
            Objects.requireNonNull(mode);
            Objects.requireNonNull(channel);
            pieces = List.copyOf(pieces);
        }
    }

    public record Limits(
            long bytes,
            int remainingInputTokens,
            int sends,
            long workingBytes,
            boolean confirmedModel,
            boolean localReadAllowed,
            boolean automaticDocument) {
        public Limits(
                long bytes,
                int remainingInputTokens,
                int sends,
                long workingBytes,
                boolean confirmedModel,
                boolean localReadAllowed) {
            this(
                    bytes,
                    remainingInputTokens,
                    sends,
                    workingBytes,
                    confirmedModel,
                    localReadAllowed,
                    true);
        }
    }

    public record Plan(Offer selected, String reason) {
        public boolean available() {
            return selected != null;
        }
    }

    private static final int ASSISTED_BYTES = 64 * 1024;
    private static final List<Mode> ORDER = List.of(Mode.NATIVE, Mode.HYBRID, Mode.ASSISTED);

    /** Only the selected connection participates. No request is needed to explain the choice. */
    public static Plan choose(
            ProviderProfile profile,
            Selection selection,
            Limits limits,
            Mode requested,
            List<Offer> offers) {
        if (!selection.recipient.equals(profile.identity()) || !selection.current.getAsBoolean())
            return forbidden();
        if (limits.confirmedModel && profile.identity().delegated())
            return new Plan(
                    null,
                    Lang.t(
                            "The provider chooses the model. Select an explicit ID.",
                            "Модель выбирает провайдер. Укажите конкретный ID."));
        String reason =
                Lang.t(
                        "This input is not confirmed for the selected connection.",
                        "Поддержка этого формата для выбранного подключения не подтверждена.");
        for (Mode mode : ORDER) {
            if (requested != Mode.AUTO && mode != requested) continue;
            for (Offer offer : offers) {
                if (offer.mode != mode) continue;
                String blocked = blocked(profile, selection, limits, offer);
                if (blocked == null)
                    return new Plan(
                            offer, requested == Mode.AUTO && mode != Mode.NATIVE ? reason : "");
                reason = blocked;
            }
        }
        return new Plan(null, reason);
    }

    private static Plan forbidden() {
        return new Plan(
                null,
                Lang.t(
                        "Check the selected material and sharing permission.",
                        "Проверьте выбранный материал и разрешение на передачу."));
    }

    private static String blocked(
            ProviderProfile profile, Selection selection, Limits limits, Offer offer) {
        if (!limits.localReadAllowed || offer.pieces.isEmpty()) return forbidden().reason;
        if (offer.channel == Channel.TOOL && !profile.supports(Feature.TOOLS))
            return Lang.t(
                    "Tool support is unconfirmed. Choose the form to continue.",
                    "Вызов инструментов не подтверждён. Можно выбрать форму.");
        var handler = offer.handler;
        if (handler != null
                && (!handler.cancellable
                        || handler.execution != Execution.LOCAL
                        || !limits.localReadAllowed
                        || handler.workingBytes > limits.workingBytes
                        || !Set.of(Effect.READ_SELECTED).containsAll(handler.effects)))
            return forbidden().reason;
        if (offer.mode == Mode.NATIVE && handler != null) return forbidden().reason;
        long room =
                offer.mode == Mode.ASSISTED && limits.automaticDocument
                        ? Math.min(ASSISTED_BYTES, limits.bytes)
                        : limits.bytes;
        int tokens = Math.min(profile.contextTokens(), limits.remainingInputTokens);
        for (Piece piece : offer.pieces) {
            if (piece.part.location != Location.ORIGINAL
                    && (handler == null
                            || piece.representation != Feature.TEXT
                                    && piece.representation != Feature.VISION))
                return forbidden().reason;
            if (offer.mode == Mode.NATIVE && piece.part.location != Location.ORIGINAL)
                return forbidden().reason;
            if (!selection.permits(piece.part)
                    || handler != null && !handler.inputs.contains(piece.input))
                return forbidden().reason;
            if (!content(piece.input)
                    || !content(piece.representation)
                    || !profile.supports(piece.representation)
                    || (piece.representation != piece.input
                            && (handler == null || piece.part.location == Location.ORIGINAL))
                    || (offer.mode == Mode.NATIVE && piece.coverage != Coverage.COMPLETE))
                return Lang.t(
                        "No supported representation for this input.",
                        "Нет поддерживаемого представления для этого материала.");
            if (piece.bytes > room
                    || piece.tokens > tokens
                    || limits.sends < (offer.channel == Channel.TOOL ? 2 : 1))
                return Lang.t(
                        "The request exceeds the available budget.",
                        "Для запроса недостаточно доступного лимита.");
            room -= piece.bytes;
            tokens -= piece.tokens;
        }
        return null;
    }

    private static boolean content(Feature feature) {
        return switch (feature) {
            case TEXT,
                    VISION,
                    PDF,
                    PDF_GRAPHICS,
                    WORD,
                    WORD_GRAPHICS,
                    SLIDES,
                    SLIDE_GRAPHICS,
                    SHEETS,
                    SHEET_ROWS,
                    AUDIO,
                    VIDEO ->
                    true;
            default -> false;
        };
    }

    /** The host opens exactly the authorized piece. It must not accept a model-supplied path. */
    @FunctionalInterface
    public interface Reader {
        InputStream open(Piece piece, Cancel cancel) throws IOException;
    }

    /** Local preparation only. Discard staged chunks on failure. No transmission until complete. */
    public static void read(
            ProviderProfile profile,
            Selection selection,
            Limits limits,
            Offer offer,
            Reader reader,
            Cancel cancel,
            Consumer<byte[]> stage)
            throws LlmException {
        cancel.check();
        Plan plan = choose(profile, selection, limits, offer.mode, List.of(offer));
        if (!plan.available()) throw new LlmException(LlmException.Kind.CONFIG, plan.reason);
        for (var piece : offer.pieces) {
            check(selection, piece, cancel);
            try (InputStream in = reader.open(piece, cancel)) {
                if (in == null) throw RequestBudget.conflict("scope");
                Runnable close =
                        () -> {
                            try {
                                in.close();
                            } catch (IOException ignored) {
                                /* Cancelled. */
                            }
                        };
                cancel.onCancel(close);
                try {
                    long left = piece.bytes;
                    while (left > 0) {
                        check(selection, piece, cancel);
                        int size = (int) Math.min(128 * 1024, left);
                        byte[] chunk = in.readNBytes(size);
                        left -= size;
                        if (chunk.length != size || (left == 0 && in.read() != -1))
                            throw RequestBudget.conflict("scope");
                        check(selection, piece, cancel);
                        stage.accept(chunk);
                    }
                    check(selection, piece, cancel);
                } finally {
                    cancel.remove(close);
                }
            } catch (IOException failure) {
                cancel.check();
                throw new LlmException(
                        LlmException.Kind.CONFIG,
                        Lang.t(
                                "Cannot read the selected material.",
                                "Не удалось прочитать выбранный материал."));
            }
        }
    }

    private static void check(Selection selection, Piece piece, Cancel cancel) throws LlmException {
        cancel.check();
        if (!selection.permits(piece.part)) throw RequestBudget.conflict("scope");
    }
}
