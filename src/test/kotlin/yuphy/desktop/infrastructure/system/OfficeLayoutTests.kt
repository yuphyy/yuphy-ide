package yuphy.desktop.infrastructure.system

import java.awt.image.BufferedImage
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import yuphy.desktop.application.port.OriginalPreview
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
        val preview = LocalEditorStorage(office).original(file, false) as OriginalPreview.Pages
        same(OriginalPreview.Renderer.LIBRE_OFFICE, preview.renderer)
        yes(Files.notExists(folder))
        same(2, preview.page(1).count())
        same(2, preview.page(2).number())
        same(1, runs)
        yes(Files.readAllBytes(file).contentEquals(bytes))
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
