// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.domain.settings.Settings
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Choice
import yuphy.desktop.ui.kit.Dropdown
import yuphy.desktop.ui.kit.Field
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Tick
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.theme.c
import yuphy.engine.git.GitStyle

@Composable
internal fun CommitsPage(app: App, s: Settings, change: (Settings) -> Unit) {
    CommitAuthor(app, s, change)
    Templates(s, change)
    Item(tr("Language of messages", "Язык сообщений")) {
        Pick(
            listOf("" to tr("As before", "Как раньше"), "en" to "English", "ru" to "Русский"),
            s.commitLanguage,
        ) {
            change(s.copy(commitLanguage = it))
        }
    }
    Tick(
        s.commitBody,
        tr("Add a description under the first line", "Добавлять описание под первой строкой"),
    ) {
        change(s.copy(commitBody = it))
    }
    Item(tr("Wishes and examples", "Пожелания и примеры")) {
        Field(
            s.commitRules,
            { change(s.copy(commitRules = it)) },
            Modifier.fillMaxWidth(),
            tr("Past tense, no full stop at the end", "Прошедшее время, без точки в конце"),
            lines = 4,
        )
    }
    app.project?.let { ShareRules(it, s) }
}

/** Who writes messages for commits. */
@Composable
private fun CommitAuthor(app: App, s: Settings, change: (Settings) -> Unit) {
    app.live()
    val now by rememberUpdatedState(s)
    val all =
        allModels(app, s, s.commitId, s.commitModel) { place, model ->
            change(now.copy(commitId = place, commitModel = model))
        }
    if (all.count { !it.head } > 1)
        Item(
            tr("Who writes messages", "Кто пишет сообщения"),
            tr(
                "It gets the chosen changes; secrets in them are hidden. Something cheap and fast is enough.",
                "Получает отмеченные изменения, секреты в них скрыты. Хватит чего-нибудь дешёвого и быстрого.",
            ),
        ) {
            val main = tr("the main model", "основная модель")
            Dropdown(
                nameOfModel(app, s, s.commitId, s.commitModel) ?: main,
                {
                    listOf(
                        Choice(
                            main,
                            s.main().let { nameOfModel(app, s, it.place, it.model) } ?: "",
                            nameOfModel(app, s, s.commitId, s.commitModel) == null,
                        ) {
                            change(now.copy(commitId = "", commitModel = ""))
                        }
                    ) + all
                },
                Modifier.fillMaxWidth(),
                framed = true,
            )
        }
}

@Composable
private fun Templates(s: Settings, change: (Settings) -> Unit) {
    val style = s.gitStyle()
    val problem = style.problem()
    Item(
        tr("Commit template", "Шаблон коммита"),
        tr(
            "Fields: {task}, {type}, {message}. Empty: the style of the last commits.",
            "Поля: {task}, {type}, {message}. Пусто: в стиле последних коммитов.",
        ),
    ) {
        Field(
            s.commitTemplate,
            { change(s.copy(commitTemplate = it)) },
            Modifier.fillMaxWidth(),
            "[{task}] {message}",
            code = true,
        )
    }
    Item(
        tr("Branch template", "Шаблон ветки"),
        tr(
            "Fields: {task}, {type}, {slug}. For new branches and /branch.",
            "Поля: {task}, {type}, {slug}. Для новых веток и команды /branch.",
        ),
    ) {
        Field(
            s.branchTemplate,
            { change(s.copy(branchTemplate = it)) },
            Modifier.fillMaxWidth(),
            "feature/{task}",
            code = true,
        )
    }
    Item(
        tr("Task number", "Номер задачи"),
        tr(
            "A regular expression; the number is taken from the branch name.",
            "Регулярное выражение; номер берётся из имени ветки.",
        ),
    ) {
        Field(
            s.taskPattern,
            { change(s.copy(taskPattern = it)) },
            Modifier.fillMaxWidth(),
            GitStyle.TASK,
            code = true,
        )
    }
    if (problem != null) Label(problem, color = c.bad)
    else if (s.commitTemplate.isNotBlank())
        Label(
            tr("For example: ", "Например: ") +
                style.subject(
                    "TASK-123",
                    "feat",
                    tr("add search to the order list", "добавил поиск в список заказов"),
                ),
            color = c.ok,
        )
}

/** Writes the rules into the project, so that everybody has them. */
@Composable
private fun ShareRules(project: Workspace, s: Settings) {
    val style = s.gitStyle()
    var said by remember { mutableStateOf<Verdict?>(null) }
    Item(
        tr("The same rules for the whole team", "Те же правила для всей команды"),
        tr(
            "The file goes into the project; its rules win over these settings.",
            "Файл ляжет в проект, его правила важнее этих настроек.",
        ),
    ) {
        Action(
            tr("Save as ${GitStyle.FILE}", "Сохранить как ${GitStyle.FILE}"),
            enabled = style.problem() == null,
        ) {
            val problem = project.commits.share(style)
            said =
                Verdict(
                    problem
                        ?: tr(
                            "Saved. Commit it to share.",
                            "Сохранено. Закоммитьте файл, чтобы поделиться.",
                        ),
                    problem == null,
                )
        }
    }
    Said(said)
}
