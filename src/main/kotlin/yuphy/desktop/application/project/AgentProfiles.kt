// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.project

import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.nio.file.StandardOpenOption.WRITE
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.spec.SpecPrivacy
import yuphy.desktop.application.spec.fingerprint
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.CodingProfile
import yuphy.desktop.domain.spec.ProfileReader
import yuphy.engine.api.Access
import yuphy.engine.api.CapabilityPolicy
import yuphy.engine.common.Cancel
import yuphy.engine.common.Secrecy
import yuphy.engine.material.SourceRef

internal data class ProfileKey(val project: Boolean, val id: String) {
    fun label() = (if (project) tr("Project", "Проект") else tr("Personal", "Личный")) + " · $id.md"
}

internal data class ProfileFile(
    val key: ProfileKey,
    val text: String,
    val profile: CodingProfile,
    val version: String,
    val owner: String,
) {
    fun reference(acl: String) =
        InputVersion(
            if (key.project) "project-agent" else "user-agent",
            key.id,
            version,
            owner,
            acl,
            profile.role,
        )
}

/** The list contains names only. A selected file has to pass the same checks on every use. */
internal class AgentProfiles(private val app: AppServices, private val project: Path?) {
    private val privacy by lazy { SpecPrivacy(app) }
    private val invalid
        get() =
            tr(
                "Check the folder, name, file size and project trust.",
                "Проверьте папку, имя, размер файла и доверие к проекту.",
            )

    private val duplicate
        get() =
            tr(
                "This ID is already in use. Choose a new name.",
                "Этот ID уже используется. Выберите другое имя.",
            )

    private val hidden
        get() =
            tr(
                "Private data detected. Remove it before import.",
                "Обнаружены закрытые данные. Уберите их перед импортом.",
            )

    private fun base(local: Boolean): Path {
        if (!local) return app.home.toRealPath()
        val dir = checkNotNull(project) { invalid }
        check(dir == dir.toRealPath() && !app.projects.describe(dir).talk()) { invalid }
        val policy = CapabilityPolicy.current(app, app.projects.describe(dir))
        check(
            policy.decide(Access.READ, CapabilityPolicy.Effect.READ_PROJECT) ==
                CapabilityPolicy.Decision.ALLOW
        ) {
            invalid
        }
        return dir
    }

    private fun directory(local: Boolean, create: Boolean = false): Path {
        var dir = base(local)
        for (part in if (local) listOf(".yuphy", "agents") else listOf("agents")) {
            dir = dir.resolve(part)
            if (create && Files.notExists(dir, NOFOLLOW_LINKS)) Files.createDirectory(dir)
            if (!Files.notExists(dir, NOFOLLOW_LINKS))
                check(SourceRef.Stamp.of(dir).folder() && dir.toRealPath() == dir) { invalid }
        }
        return dir
    }

    private fun names(local: Boolean, cancel: Cancel): List<String> {
        val dir = directory(local)
        if (Files.notExists(dir, NOFOLLOW_LINKS)) return emptyList()
        return Files.newDirectoryStream(dir).use { stream ->
            val result = mutableListOf<String>()
            for (file in stream) {
                cancel.check()
                val name = file.fileName.toString()
                if (name.endsWith(".md", true)) {
                    check(result.size < 2048) { invalid }
                    result.add(name)
                }
            }
            result.sorted()
        }
    }

    fun list(cancel: Cancel): List<ProfileKey> = buildList {
        for (local in listOf(false, true)) {
            if (local && project == null) continue
            for (name in names(local, cancel)) {
                val id = name.removeSuffix(".md")
                if (
                    CodingProfile.idPattern.matches(id) &&
                        !Secrecy.isSecretFile(name) &&
                        privacy.safe(id)
                )
                    add(ProfileKey(local, id))
            }
        }
    }

    private fun read(root: Path, file: Path, cancel: Cancel): String {
        val owner = SourceRef.Owner(root.toString(), "profile", "preview", "")
        val ref =
            SourceRef.local(
                    root,
                    file,
                    SourceRef.Origin.PROFILE,
                    owner,
                    null,
                    CodingProfile.LIMIT.toLong(),
                )
                .pin(cancel)
        val bytes = ref.profileBytes(CodingProfile.LIMIT.toLong(), cancel)
        val text =
            try {
                Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
            } catch (e: java.nio.charset.CharacterCodingException) {
                error(tr("Save this file as UTF-8.", "Сохраните файл в UTF-8."))
            }
        check(privacy.safe(text.removePrefix("\uFEFF"))) { hidden }
        return text
    }

    fun importCopy(file: Path, cancel: Cancel): Pair<String, String> {
        check(
            file.isAbsolute && file == file.normalize() && file.fileName.toString().endsWith(".md")
        ) {
            invalid
        }
        val id = file.fileName.toString().removeSuffix(".md")
        check(CodingProfile.idPattern.matches(id) && privacy.safe(id)) { invalid }
        return id to read(file.parent, file, cancel)
    }

    fun validate(key: ProfileKey, text: String): ProfileFile {
        check(privacy.safe(text.removePrefix("\uFEFF")) && privacy.safe(key.id)) { hidden }
        val profile = ProfileReader(key.id).parse(text)
        return ProfileFile(
            key,
            text,
            profile,
            fingerprint(text),
            fingerprint(listOf(project?.toString(), base(key.project).toString())),
        )
    }

    fun load(key: ProfileKey, cancel: Cancel): ProfileFile {
        check(CodingProfile.idPattern.matches(key.id)) { invalid }
        val name = key.id + ".md"
        val found = names(key.project, cancel).filter { it.equals(name, true) }
        check(found.size <= 1) { duplicate }
        check(found.singleOrNull() == name) { invalid }
        val file = directory(key.project).resolve(name)
        return validate(key, read(base(key.project), file, cancel))
    }

    /** Explicit settings action only. Never overwrite a file, even one of our own. */
    fun saveCopy(key: ProfileKey, text: String, cancel: Cancel): ProfileFile {
        val copy = validate(key, text)
        val name = key.id + ".md"
        check(!Secrecy.isSecretFile(name)) { invalid }
        if (key.project) {
            val policy = CapabilityPolicy.current(app, app.projects.describe(base(true)))
            check(
                policy.decide(
                    app.settings.value.config().access(),
                    CapabilityPolicy.Effect.WRITE,
                ) == CapabilityPolicy.Decision.ALLOW && policy.mode() == CapabilityPolicy.Mode.CHAT
            ) {
                invalid
            }
        }
        check(names(key.project, cancel).none { it.equals(name, true) }) { duplicate }
        cancel.check()
        val dir = directory(key.project, true)
        val target = dir.resolve(name)
        check(directory(key.project) == dir && dir.toRealPath() == dir) { invalid }
        Files.writeString(target, text, CREATE_NEW, WRITE, NOFOLLOW_LINKS)
        check(load(key, cancel) == copy) { invalid }
        return copy
    }
}
