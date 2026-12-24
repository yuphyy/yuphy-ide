// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.system

import java.awt.image.BufferedImage
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import yuphy.desktop.application.port.OriginalPreview
import yuphy.desktop.application.port.PreviewVersion
import yuphy.desktop.domain.text.DocumentRows
import yuphy.desktop.testing.same
import yuphy.desktop.testing.test
import yuphy.desktop.testing.yes
import yuphy.engine.document.Documents
import yuphy.engine.document.preview.PreviewPage

internal fun officeLayoutTests() {
    fun make(name: String, contents: String) =
        Documents.create(name, contents, { null }, arrayListOf())
    fun document(): Path {
        val name = "Пример & тест.docx"
        return Files.write(
            Files.createTempDirectory("office preview ").resolve(name),
            make(name, "# Report"),
        )
    }
    test(
        "preview: use an isolated LibreOffice profile and render both PDF pages from one conversion"
    ) {
        val file = document()
        val bytes = Files.readAllBytes(file)
        val program = file.parent.resolve("Office suite/soffice")
        var runs = 0
        lateinit var folder: Path
        val office =
            OfficeLayout({ program }) { command, directory ->
                runs++
                folder = directory
                same(program.toString(), command.first())
                yes("--headless" in command && "--convert-to" in command)
                yes(command.none { it.contains(file.fileName.toString()) })
                yes(
                    "-env:UserInstallation=" +
                        directory.resolve("profile").toUri().toASCIIString() in command
                )
                val settings =
                    Files.readString(directory.resolve("profile/user/registrymodifications.xcu"))
                yes("DisableMacrosExecution" in settings && "<value>true</value>" in settings)
                yes(bytes.contentEquals(Files.readAllBytes(Path.of(command.last()))))
                Files.write(
                    directory.resolve("document.pdf"),
                    make("test.pdf", "# First\n\n\\newpage\n\n# Last"),
                )
            }
        val storage = LocalEditorStorage(office)
        val preview = storage.original(file, false) as OriginalPreview.Pages
        same(OriginalPreview.Renderer.LIBRE_OFFICE, preview.renderer)
        yes(Files.notExists(folder))
        same(2, preview.page(1).count())
        same(2, preview.page(2).number())
        yes(preview === storage.original(file, false), "second export for the same document")
        same(1, runs)
        yes(Files.readAllBytes(file).contentEquals(bytes))
        Files.setLastModifiedTime(file, FileTime.fromMillis(1_600_000_000_000))
        yes(preview !== storage.original(file, false), "old PDF after a file change")
        same(2, runs)
        Files.delete(file)
        yes(runCatching { storage.original(file, false) }.exceptionOrNull() is IOException)
    }
    test("preview: a published PDF is ready before Office exits, a partial file is ignored") {
        val folder = Files.createTempDirectory("export test ")
        val partial = folder.resolve("exporting.pdf")
        val published = folder.resolve("document.pdf")
        var checks = 0
        val exited =
            OfficeLayout.waitForExport(published) { _, _ ->
                when (++checks) {
                    1 -> Files.writeString(partial, "partial")
                    2 -> Files.move(partial, published)
                    else -> error("waited for Office to quit")
                }
                false
            }
        yes(!exited && checks == 2)
        yes(OfficeLayout.waitForExport(null) { _, _ -> true })
        yes(OfficeLayout.waitForExport(published) { _, _ -> true })
    }
    test("preview: concurrent requests share an export and failed work can be retried") {
        val version = object : PreviewVersion {}
        val cache = PreviewCache()
        val runs = AtomicInteger()
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        fun request() =
            CompletableFuture.supplyAsync {
                cache.load(version, true) {
                    runs.incrementAndGet()
                    started.countDown()
                    yes(release.await(10, TimeUnit.SECONDS))
                    OriginalPreview.Pages(OriginalPreview.Renderer.WORD, 100) {
                        error("unexpected read")
                    }
                }
            }
        val first = request()
        yes(started.await(10, TimeUnit.SECONDS))
        val other = request()
        release.countDown()
        yes(first.get(10, TimeUnit.SECONDS) === other.get(10, TimeUnit.SECONDS))
        same(1, runs.get())
        val failure = runCatching {
            cache.load(version, false) { throw IOException("first attempt") }
        }
        yes(failure.exceptionOrNull() is IOException)
        same(
            OriginalPreview.Unavailable,
            cache.load(version, false) { OriginalPreview.Unavailable },
        )
        yes(cache.load(version, false) { first.get() } === first.get())
    }
    test("preview: the memory budget evicts old exports and excludes oversized files") {
        val cache = PreviewCache(200)
        fun key() = object : PreviewVersion {}
        fun load(key: PreviewVersion, size: Int = 100) =
            cache.load(key, false) {
                OriginalPreview.Pages(OriginalPreview.Renderer.LIBRE_OFFICE, size) {
                    error("unexpected read")
                }
            }
        val one = key()
        val two = key()
        val first = load(one)
        val second = load(two)
        yes(first === load(one))
        load(key())
        yes(first === load(one))
        yes(second !== load(two))
        val large = key()
        yes(load(large, 250) !== load(large, 250))
    }
    test("preview: a missing or failed renderer never silently produces an approximation") {
        val file = document()
        val absent = LocalEditorStorage(OfficeLayout({ null }))
        same(OriginalPreview.Unavailable, absent.original(file, false))
        yes(absent.preview(file, 1) is PreviewPage.Picture)
        lateinit var temporary: Path
        val broken =
            OfficeLayout({ file.parent.resolve("soffice") }) { _, folder ->
                temporary = folder
                throw IOException("conversion failed")
            }
        val failure =
            runCatching { LocalEditorStorage(broken).original(file, false) }.exceptionOrNull()
        yes(failure is IOException)
        yes(Files.notExists(temporary) && Files.exists(file))
    }
    test("preview: a picture keeps its dimensions and colors without entering the text editor") {
        val image = BufferedImage(70, 55, BufferedImage.TYPE_INT_RGB)
        image.setRGB(2, 3, 0x36578f)
        val file = Files.createTempFile("picture ", ".PNG")
        ImageIO.write(image, "png", file.toFile())
        yes(DocumentRows.hasPreview(file.toString()) && !DocumentRows.isDocument(file.toString()))
        val page = LocalEditorStorage().preview(file, 1) as PreviewPage.Picture
        same(70, page.image().width)
        same(55, page.image().height)
        same(image.getRGB(2, 3), page.image().getRGB(2, 3))
    }
}
