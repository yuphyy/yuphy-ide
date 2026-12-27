// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.spec

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import yuphy.desktop.application.AppServices
import yuphy.desktop.application.git.TaskTrees
import yuphy.desktop.common.tr
import yuphy.desktop.domain.spec.*
import yuphy.engine.common.Secrecy
import yuphy.engine.skill.Skills

internal class Materials(private val app: AppServices, private val root: Path) {
    private val denied
        get() =
            tr(
                "Choose a small, permitted UTF-8 file without secrets or links.",
                "Выберите небольшой разрешённый файл UTF-8 без секретов и ссылок.",
            )

    private val privacy by lazy { SpecPrivacy(app) }

    private fun read(path: Path): String {
        check(
            Files.isRegularFile(path, NOFOLLOW_LINKS) &&
                path.toAbsolutePath().normalize() == path.toRealPath() &&
                !Secrecy.isSecretFile(path.fileName.toString())
        ) {
            denied
        }
        check(Files.size(path) <= 240000) { denied }
        val text = Files.readString(path).removePrefix("\uFEFF")
        check(text.isNotBlank() && privacy.safe(text)) { denied }
        return text
    }

    fun importTask(path: Path): String {
        check(path.fileName.toString().endsWith(".md", true)) { denied }
        val actual = path.toAbsolutePath().normalize()
        if (actual.startsWith(root)) permitted(actual)
        return read(actual)
    }

    fun export(path: Path, text: String) {
        check(
            path.fileName.toString().endsWith(".md", true) &&
                path.toAbsolutePath().parent.toRealPath() ==
                    path.toAbsolutePath().parent.normalize() &&
                !Secrecy.isSecretFile(path.fileName.toString()) &&
                privacy.safe(text)
        ) {
            denied
        }
        check(Files.notExists(path, NOFOLLOW_LINKS)) {
            tr(
                "Choose a new filename. The original was preserved.",
                "Укажите новое имя. Исходный файл сохранён.",
            )
        }
        val temp = Files.createTempFile(path.toAbsolutePath().parent, ".spec-", ".tmp")
        try {
            Files.writeString(temp, text)
            Files.move(temp, path)
        } finally {
            Files.deleteIfExists(temp)
        }
    }

    private fun permitted(path: Path): String {
        check(path.startsWith(root) && path.toRealPath() == path) { denied }
        val relative = root.relativize(path).joinToString("/")
        check(
            relative.isNotBlank() &&
                !relative.startsWith(":") &&
                !relative.contains('\\') &&
                relative.split('/').none { it.equals(".git", true) || it == ".." || it == "." } &&
                !Secrecy.isSecretFile(relative) &&
                privacy.safe(relative)
        ) {
            denied
        }
        check(
            TaskTrees(app, localOnly = true)
                .result(root, "check-ignore", "--no-index", "--", relative)
                .code() == 1
        ) {
            denied
        }
        return relative
    }

    fun file(path: Path): Resource {
        val actual = path.toAbsolutePath().normalize()
        val relative = permitted(actual)
        return Resource(relative, read(actual), file = relative)
    }

    fun skills(): List<Resource> {
        val built =
            listOf(
                "backend-development" to
                    tr(
                        "Check error paths and preserve the public interface.",
                        "Проверь обработку ошибок и сохрани публичные интерфейсы.",
                    ),
                "frontend-development" to
                    tr(
                        "Check empty, busy and error states and keyboard navigation.",
                        "Проверь пустые состояния, загрузку, ошибки и навигацию с клавиатуры.",
                    ),
                "architecture-review" to
                    tr(
                        "Check module boundaries and dependency direction.",
                        "Сверь границы модулей и направление зависимостей.",
                    ),
                "code-review" to
                    tr(
                        "Look for unexpected side effects and uncovered branches.",
                        "Найди побочные эффекты и непроверенные ветви.",
                    ),
                "security-review" to
                    tr(
                        "Verify least privilege and protection of private data.",
                        "Проверь границы прав и защиту личных данных.",
                    ),
                "qa-testing" to
                    tr(
                        "Include edge cases, cancellation and repeat calls.",
                        "Проверь граничные случаи, отмену и повторные вызовы.",
                    ),
                "business-acceptance" to
                    tr(
                        "Compare observable outcomes with every criterion. Report missing evidence.",
                        "Свяжи наблюдаемое поведение с каждым критерием. Укажи, каких данных не хватает.",
                    ),
                "regression-testing" to
                    tr(
                        "Exercise old data and previously supported behavior.",
                        "Проверь старые данные и ранее доступные функции.",
                    ),
            )
        val installed =
            Skills.enabled(app.skillsDir(), app.settings.value.disabledSkills).mapNotNull { skill ->
                runCatching {
                        val path = skill.dir().resolve("SKILL.md")
                        check(path.toRealPath().startsWith(app.skillsDir().toRealPath()))
                        Resource(skill.name(), read(path), file = skill.name(), skill = true)
                    }
                    .getOrNull()
            }
        return built.map { Resource(it.first, it.second, skill = true) } + installed
    }

    fun checkCurrent(resources: List<Resource>) {
        val skills =
            if (resources.any { it.skill && it.file.isNotEmpty() }) skills() else emptyList()
        for (r in resources) {
            check(privacy.safe(r.text) && privacy.safe(r.name) && r.text.isNotBlank()) { denied }
            if (r.file.isEmpty()) continue
            val ok =
                runCatching {
                        if (r.skill) skills.any { it.file == r.file && it.text == r.text }
                        else file(root.resolve(r.file)).text == r.text
                    }
                    .getOrDefault(false)
            check(ok) {
                tr(
                    "Changed or missing material. Review a new version.",
                    "Материал изменён или недоступен. Проверьте новую версию.",
                ) + " " + Secrecy.mask(r.name)
            }
        }
    }
}
