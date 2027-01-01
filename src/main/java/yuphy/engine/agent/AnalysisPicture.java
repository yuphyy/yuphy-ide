// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.llm.MaterialRoute.*;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.material.MaterialWork;
import yuphy.engine.material.SourceRef;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Decode a bounded preview from the actual proposed bytes. The transmitted image is not resized.
 */
final class AnalysisPicture {
    private AnalysisPicture() {}

    static AnalysisSource original(
            SourceRef source,
            Selection selection,
            Part part,
            Mode mode,
            String ext,
            ProviderProfile profile,
            Cancel cancel)
            throws IOException {

        if (!profile.supports(Feature.VISION))
            throw new IOException(
                    Lang.t("Vision is not enabled.", "Поддержка изображений не включена."));
        return MaterialWork.run(
                cancel,
                0,
                () -> {
                    if (!selection.permits(part) || !AnalysisWindow.space(2 * source.size()))
                        throw AnalysisSource.narrow();
                    source.checkImage(cancel);
                    byte[] bytes = source.imageBytes(8 * 1024 * 1024, cancel);
                    String mime = ext.equals("png") ? "png" : "jpeg";
                    var picture = AnalysisPicture.preview(bytes, mime, cancel);
                    var prepared =
                            new AnalysisSource(
                                    source,
                                    selection,
                                    part,
                                    mode,
                                    mode == Mode.HYBRID ? mode : Mode.NATIVE,
                                    "data:image/"
                                            + mime
                                            + ";base64,"
                                            + Base64.getEncoder().encodeToString(bytes),
                                    "Vision",
                                    Lang.t(
                                            "Whole image including metadata",
                                            "Изображение целиком с метаданными"),
                                    false,
                                    false,
                                    Feature.VISION,
                                    profile,
                                    null);
                    prepared.picture = picture;
                    return prepared;
                });
    }

    static BufferedImage preview(byte[] data, String mime, Cancel cancel) throws IOException {
        if (mime.equals("png")) checkPng(data, cancel);
        else if (data.length < 4
                || data[0] != -1
                || data[1] != -40
                || data[data.length - 2] != -1
                || data[data.length - 1] != -39) throw SourceRef.denied();
        try (var in = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
            var readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) throw SourceRef.denied();
            var reader = readers.next();
            try {
                reader.setInput(in, true, true);
                if (!reader.getFormatName().equalsIgnoreCase(mime)) throw SourceRef.denied();
                int width = reader.getWidth(0), height = reader.getHeight(0);
                int sample = 1;
                if (width < 1 || height < 1 || width > 32768 || height > 32768)
                    throw SourceRef.denied();
                while ((long) Math.ceilDiv(width, sample) * Math.ceilDiv(height, sample)
                        > 2_000_000) sample++;
                var params = reader.getDefaultReadParam();
                params.setSourceSubsampling(sample, sample, 0, 0);
                boolean[] warning = {false};
                reader.addIIOReadWarningListener((r, message) -> warning[0] = true);
                cancel.check();
                Runnable abort = reader::abort;
                cancel.onCancel(abort);
                try {
                    var image = reader.read(0, params);
                    cancel.check();
                    if (warning[0] || image == null) throw SourceRef.denied();
                    return image;
                } finally {
                    cancel.remove(abort);
                }
            } finally {
                reader.dispose();
            }
        }
    }

    private static void checkPng(byte[] data, Cancel cancel) throws IOException {
        var input = java.nio.ByteBuffer.wrap(data);
        if (input.remaining() < 8 || input.getLong() != 0x89504e470d0a1a0aL)
            throw SourceRef.denied();
        boolean pixels = false;
        while (input.remaining() >= 12) {
            cancel.check();
            int size = input.getInt(), start = input.position();
            int type = input.getInt();
            if (size < 0 || size > input.remaining() - 4 || type == 0x6163544c)
                throw SourceRef.denied();
            CRC32 crc = new CRC32();
            crc.update(data, start, size + 4);
            input.position(input.position() + size);
            if ((int) crc.getValue() != input.getInt()) throw SourceRef.denied();
            if (type == 0x49444154) pixels = true;
            if (type == 0x49454e44 && size == 0 && pixels && !input.hasRemaining()) return;
        }
        throw SourceRef.denied();
    }
}
