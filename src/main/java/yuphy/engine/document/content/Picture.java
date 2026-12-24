// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.document.content;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import javax.imageio.ImageIO;

/**
 * A picture of a document.
 *
 * @param type "png" or "jpeg"
 */
public record Picture(byte[] data, String type, int width, int height) {
    /** Other formats than PNG and JPEG become PNG. Null when the file is not a picture. */
    public static Picture read(Path file) throws IOException {
        byte[] data = Files.readAllBytes(file);
        ImageIO.setUseCache(false);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
        if (image == null) return null;
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".jpg") || name.endsWith(".jpeg"))
            return new Picture(data, "jpeg", image.getWidth(), image.getHeight());
        return new Picture(
                name.endsWith(".png") ? data : png(image),
                "png",
                image.getWidth(),
                image.getHeight());
    }

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
