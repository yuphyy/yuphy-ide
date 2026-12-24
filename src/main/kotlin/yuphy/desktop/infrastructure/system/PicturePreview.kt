// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream
import yuphy.engine.document.preview.PreviewPage

internal object PicturePreview {
    private const val MAX_PIXELS = 24_000_000L

    fun read(file: Path, requested: Int): PreviewPage.Picture {
        Files.newInputStream(file).use { stream ->
            MemoryCacheImageInputStream(stream).use { input ->
                val reader =
                    ImageIO.getImageReaders(input).asSequence().firstOrNull()
                        ?: throw IOException("Unknown image")
                try {
                    reader.input = input
                    val count = reader.getNumImages(true)
                    if (count < 1 || (count > 1 && reader.formatName.equals("gif", true)))
                        throw IOException("Unsupported image")
                    val page = requested.coerceIn(1, count)
                    if (
                        reader.getWidth(page - 1).toLong() * reader.getHeight(page - 1) > MAX_PIXELS
                    )
                        throw IOException("Image too large")
                    return PreviewPage.Picture(page, count, reader.read(page - 1))
                } finally {
                    reader.dispose()
                }
            }
        }
    }
}
