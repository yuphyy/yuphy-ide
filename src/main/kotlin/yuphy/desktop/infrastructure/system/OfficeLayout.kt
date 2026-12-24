package yuphy.desktop.infrastructure.system

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.editor.TabContent
import yuphy.desktop.application.port.OriginalPreview
import yuphy.desktop.application.port.OriginalPreview.Renderer
import yuphy.desktop.common.MAC
import yuphy.desktop.common.WINDOWS
import yuphy.engine.common.Product
import yuphy.engine.document.office.OfficePackage
import yuphy.engine.document.pdf.PdfDocuments

/** One export per open view. Keep only the PDF bytes while flipping pages. */
internal class OfficeLayout(
    private val installed: () -> Path? = ::findProgram,
    private val convert: (List<String>, Path) -> Unit = ::runConversion,
) {
    fun preview(file: Path, extension: String, microsoft: Boolean): OriginalPreview {
        val office = microsoft && extension in setOf("docx", "pptx")
        val program = installed()
        if (!office && program == null) return OriginalPreview.Unavailable
        val folder = Files.createTempDirectory(Product.ID + "-preview-")
        try {
            val input = folder.resolve("document.$extension")
            Files.copy(file, input, NOFOLLOW_LINKS)
            if (
                !Files.isRegularFile(input, NOFOLLOW_LINKS) ||
                    Files.size(input) > TabContent.MAX_DOCUMENT ||
                    !OfficePackage.canPreview(input, extension)
            )
                return OriginalPreview.Restricted
            if (office) {
                try {
                    exportOffice(folder)
                    return pages(
                        folder,
                        if (extension == "docx") Renderer.WORD else Renderer.POWER_POINT,
                    )
                } catch (failed: IOException) {
                    // A Windows installation may have only one of the Office applications.
                    if (program == null) return OriginalPreview.Unavailable
                    Files.deleteIfExists(folder.resolve("document.pdf"))
                }
            }
            if (program == null) return OriginalPreview.Unavailable
            exportLibreOffice(folder, program, input)
            return pages(folder, Renderer.LIBRE_OFFICE)
        } finally {
            Files.walk(folder).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }

    private fun pages(folder: Path, renderer: Renderer): OriginalPreview.Pages {
        val result = folder.resolve("document.pdf")
        if (
            !Files.isRegularFile(result, NOFOLLOW_LINKS) ||
                Files.size(result) !in 1..TabContent.MAX_DOCUMENT
        )
            throw IOException("No preview PDF")
        val pdf = Files.readAllBytes(result)
        return OriginalPreview.Pages(renderer) { number -> PdfDocuments.preview(pdf, number) }
    }

    private fun exportOffice(folder: Path) {
        val windows = System.getenv("SystemRoot") ?: throw IOException("Windows directory missing")
        val shell = Path.of(windows, "System32", "WindowsPowerShell", "v1.0", "powershell.exe")
        val script =
            javaClass.getResourceAsStream("/office/preview.ps1")?.bufferedReader()?.use {
                it.readText()
            } ?: throw IOException("Missing Office exporter")
        // No text from the file, filename or project is interpolated into the command.
        // PowerPoint may share one COM server across simultaneous requests.
        officeExport.acquire()
        try {
            convert(
                listOf(
                    shell.toString(),
                    "-NoProfile",
                    "-NonInteractive",
                    "-WindowStyle",
                    "Hidden",
                    "-Command",
                    script,
                ),
                folder,
            )
        } finally {
            officeExport.release()
        }
    }

    private fun exportLibreOffice(folder: Path, program: Path, input: Path) {
        // A private profile prevents forwarding the request to the user's running application.
        val profile = folder.resolve("profile")
        val user = Files.createDirectories(profile.resolve("user"))
        Files.writeString(user.resolve("registrymodifications.xcu"), SETTINGS)
        convert(
            listOf(
                program.toString(),
                "-env:UserInstallation=" + profile.toUri().toASCIIString(),
                "--headless",
                "--norestore",
                "--nologo",
                "--nodefault",
                "--convert-to",
                "pdf",
                "--outdir",
                folder.toString(),
                input.toString(),
            ),
            folder,
        )
    }

    private companion object {
        val officeExport = Semaphore(1, true)
        const val TIMEOUT_SECONDS = 45L
        const val SETTINGS =
            """<?xml version="1.0" encoding="UTF-8"?>
<oor:items xmlns:oor="http://openoffice.org/2001/registry">
  <item oor:path="/org.openoffice.Office.Common/Security/Scripting">
    <prop oor:name="DisableMacrosExecution" oor:op="fuse"><value>true</value></prop>
    <prop oor:name="MacroSecurityLevel" oor:op="fuse"><value>3</value></prop>
  </item>
</oor:items>"""

        fun findProgram(): Path? {
            val configured = System.getenv(Product.ID.uppercase() + "_LIBREOFFICE")
            val candidates =
                when {
                    !configured.isNullOrBlank() -> listOf(Path.of(configured))
                    WINDOWS ->
                        listOfNotNull(
                                System.getenv("ProgramFiles"),
                                System.getenv("ProgramFiles(x86)"),
                                System.getenv("LOCALAPPDATA")?.plus("/Programs"),
                            )
                            .map { Path.of(it, "LibreOffice", "program", "soffice.com") }
                    MAC ->
                        listOf(
                            Path.of("/Applications/LibreOffice.app/Contents/MacOS/soffice"),
                            Path.of(
                                System.getProperty("user.home"),
                                "Applications/LibreOffice.app/Contents/MacOS/soffice",
                            ),
                        )
                    else ->
                        listOf(
                            Path.of("/usr/bin/libreoffice"),
                            Path.of("/usr/local/bin/libreoffice"),
                            Path.of("/usr/bin/soffice"),
                            Path.of("/snap/bin/libreoffice"),
                        )
                }
            return candidates.firstOrNull {
                it.isAbsolute && Files.isRegularFile(it) && Files.isExecutable(it)
            }
        }

        fun runConversion(command: List<String>, folder: Path) {
            val process =
                ProcessBuilder(command)
                    .directory(folder.toFile())
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
            try {
                process.outputStream.close()
                if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS) || process.exitValue() != 0)
                    throw IOException("Office conversion failed")
            } finally {
                if (process.isAlive) {
                    process.descendants().use { children ->
                        children.forEach { it.destroyForcibly() }
                    }
                    process.destroyForcibly()
                    process.waitFor(3, TimeUnit.SECONDS)
                }
            }
        }
    }
}
