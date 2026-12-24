// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.editor

import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import javax.imageio.ImageIO
import yuphy.desktop.testing.Bench
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.engine.document.Documents
import yuphy.engine.testing.FakeProvider

internal fun documentRefreshTests() {
    test("preview: keep the same view on focus, invalidate on change, deletion and recreation") {
        val bench = Bench(FakeProvider(0))
        try {
            val file = bench.dir.resolve("Slides.pptx")
            fun save(heading: String) {
                Files.write(
                    file,
                    Documents.create("Slides.pptx", "# $heading", { null }, arrayListOf()),
                )
            }
            fun refresh(old: TabContent?) = TabContent.refresh(file, bench.ws.scope, old)
            save("First")
            val first = refresh(null)
            yes(first.text!!.contains("First"))
            repeat(3) { yes(first === refresh(first), "unmodified preview replaced on focus") }
            save("Second")
            val second = refresh(first)
            yes(second !== first && second.text!!.contains("Second"))
            Files.delete(file)
            val missing = refresh(second)
            yes(missing !== second && missing.note != null)
            save("Back")
            val restored = refresh(missing)
            yes(restored.text!!.contains("Back") && restored === refresh(restored))
        } finally {
            bench.close()
            bench.provider.close()
        }
    }
    test("preview: changes to an image are visible even when the text stays empty") {
        val bench = Bench(FakeProvider(0))
        try {
            val file = bench.dir.resolve("Image.png")
            fun write(color: Int, time: Long) {
                val image = BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB)
                image.setRGB(1, 1, color)
                ImageIO.write(image, "png", file.toFile())
                Files.setLastModifiedTime(file, FileTime.fromMillis(time))
            }
            write(0xff0000, 1_600_000_000_000)
            val first = TabContent.refresh(file, bench.ws.scope, null)
            yes(first === TabContent.refresh(file, bench.ws.scope, first))
            write(0x00ff00, 1_600_000_030_000)
            val changed = TabContent.refresh(file, bench.ws.scope, first)
            yes(first.text == changed.text && first !== changed)
        } finally {
            bench.close()
            bench.provider.close()
        }
    }
}
