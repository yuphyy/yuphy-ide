// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.infrastructure.settings

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import yuphy.desktop.application.port.KeyStore
import yuphy.desktop.common.MAC
import yuphy.desktop.common.WINDOWS
import yuphy.desktop.common.writeAtomically
import yuphy.engine.common.Product

/**
 * API keys and MCP settings. macOS keeps them in the Keychain, Linux in the Secret Service
 * (secret-tool), Windows encrypts them for the current user (DPAPI). When none of these works, they
 * go to a file only the user can read.
 */
class ProtectedKeyStore(private val dir: Path) : KeyStore {
    private val cache = ConcurrentHashMap<String, String>()

    override fun get(name: String): String =
        cache[name]
            ?: read(name)?.also { cache[name] = it }
            ?: "" // "not found" is not remembered: the storage may be locked

    override fun set(name: String, value: String): Boolean {
        cache[name] = value
        val file = file(name)
        if (value.isEmpty()) {
            Files.deleteIfExists(file)
            SERVICES.forEach { removeProtected(it, name) }
            return true
        }
        val encoded = Base64.getEncoder().encodeToString(value.toByteArray())
        val stored =
            when {
                // the command goes through the input: arguments of programs are visible to others
                MAC ->
                    run(
                        "add-generic-password -U -s ${Product.ID} -a \"$name\" -w $encoded\n",
                        "security",
                        "-i",
                    ) != null && readProtected(name) == value
                WINDOWS ->
                    run(
                            "$encoded\n",
                            *powershell(
                                "ConvertTo-SecureString ([Console]::In.ReadLine()) -AsPlainText -Force | ConvertFrom-SecureString"
                            ),
                        )
                        ?.trim()
                        ?.takeIf { it.isNotEmpty() }
                        ?.let {
                            save(file, "dpapi:$it")
                            true
                        } ?: false
                else ->
                    run(
                        encoded,
                        "secret-tool",
                        "store",
                        "--label=${Product.NAME}",
                        "service",
                        Product.ID,
                        "account",
                        name,
                    ) != null && readProtected(name) == value
            }
        if (stored) {
            if (!WINDOWS) Files.deleteIfExists(file)
        } else {
            save(file, "plain:$encoded")
        }
        return stored
    }

    private fun read(name: String): String? {
        val file = file(name)
        if (Files.isRegularFile(file)) {
            val text = Files.readString(file).trim()
            if (text.startsWith("plain:")) return decode(text.substring(6))
            if (text.startsWith("dpapi:")) {
                return run(
                        text.substring(6) + "\n",
                        *powershell(
                            "\$s = ConvertTo-SecureString ([Console]::In.ReadLine()); " +
                                "[Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR(\$s))"
                        ),
                    )
                    ?.let { decode(it.trim()) }
            }
        }
        return readProtected(name)
    }

    private fun removeProtected(service: String, name: String) {
        if (MAC) run(null, "security", "delete-generic-password", "-s", service, "-a", name)
        if (!WINDOWS && !MAC) run(null, "secret-tool", "clear", "service", service, "account", name)
    }

    private fun readProtected(name: String): String? =
        SERVICES.firstNotNullOfOrNull { readProtected(it, name) }

    private fun readProtected(service: String, name: String): String? =
        when {
            MAC ->
                run(null, "security", "find-generic-password", "-s", service, "-a", name, "-w")
                    ?.let { decode(it.trim()) }
            WINDOWS -> null
            else ->
                run(null, "secret-tool", "lookup", "service", service, "account", name)?.let {
                    decode(it.trim())
                }
        }

    private fun decode(s: String): String? =
        try {
            if (s.isEmpty()) null else String(Base64.getDecoder().decode(s))
        } catch (e: IllegalArgumentException) {
            null
        }

    private fun file(name: String): Path =
        dir.resolve(name.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".secret")

    private fun save(file: Path, text: String) {
        writeAtomically(file, text)
        runCatching {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"))
        }
    }

    private fun powershell(script: String) =
        arrayOf("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script)

    /** Output of a program, or null when it is missing or has failed. */
    private fun run(input: String?, vararg command: String): String? =
        try {
            val p = ProcessBuilder(*command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            p.outputStream.use { o -> if (input != null) o.write(input.toByteArray()) }
            val out = CompletableFuture.supplyAsync { p.inputStream.readBytes() }
            if (p.waitFor(20, TimeUnit.SECONDS) && p.exitValue() == 0)
                String(out.get(5, TimeUnit.SECONDS))
            else {
                p.destroyForcibly()
                null
            }
        } catch (e: Exception) {
            null
        }

    private companion object {
        /** Keys that were saved under the old name of the program are still found, and removed. */
        val SERVICES = listOf(Product.ID, Product.OLD_ID)
    }
}
