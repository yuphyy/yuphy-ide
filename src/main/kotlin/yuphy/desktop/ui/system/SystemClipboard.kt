// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.system

import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import javax.imageio.ImageIO
import yuphy.desktop.common.tr
import yuphy.engine.common.Product

/** The clipboard of the system. */
object SystemClipboard {
    fun copy(text: String) {
        runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        }
    }

    /** Files or a picture; empty when there is only text. */
    fun files(): List<Path> =
        runCatching {
                val content = Toolkit.getDefaultToolkit().systemClipboard.getContents(null)
                fun has(what: DataFlavor) = content?.isDataFlavorSupported(what) == true
                when {
                    has(DataFlavor.javaFileListFlavor) ->
                        (content.getTransferData(DataFlavor.javaFileListFlavor) as List<*>)
                            .filterIsInstance<File>()
                            .map { it.toPath() }
                    has(DataFlavor.stringFlavor) -> emptyList()
                    has(DataFlavor.imageFlavor) ->
                        listOf(save(content.getTransferData(DataFlavor.imageFlavor) as Image))
                    else -> emptyList()
                }
            }
            .getOrElse { emptyList() }

    /** A picture becomes a file, so that it can be attached. */
    private fun save(picture: Image): Path {
        val copy =
            BufferedImage(
                picture.getWidth(null),
                picture.getHeight(null),
                BufferedImage.TYPE_INT_ARGB,
            )
        copy.createGraphics().apply { drawImage(picture, 0, 0, null) }.dispose()
        val name =
            tr("Screenshot", "Снимок") +
                LocalTime.now().format(DateTimeFormatter.ofPattern(" HH-mm-ss")) +
                ".png"
        val file = Files.createTempDirectory(Product.ID).resolve(name)
        ImageIO.write(copy, "png", file.toFile())
        return file
    }
}
