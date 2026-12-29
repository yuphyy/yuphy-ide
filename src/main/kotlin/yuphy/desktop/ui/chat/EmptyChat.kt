// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import yuphy.desktop.application.chat.WorkPlace
import yuphy.desktop.application.project.Workspace
import yuphy.desktop.common.tr
import yuphy.desktop.ui.kit.Action
import yuphy.desktop.ui.kit.Card
import yuphy.desktop.ui.kit.Label
import yuphy.desktop.ui.kit.Look
import yuphy.desktop.ui.kit.Note
import yuphy.desktop.ui.kit.WrapRow
import yuphy.desktop.ui.kit.press
import yuphy.desktop.ui.kit.round
import yuphy.desktop.ui.state.App
import yuphy.desktop.ui.state.Page
import yuphy.desktop.ui.state.Side
import yuphy.desktop.ui.theme.c
import yuphy.desktop.ui.theme.mono

/** What a new chat shows: how to begin and who will answer. */
@Composable
internal fun EmptyChat(app: App, w: Workspace, place: WorkPlace?) {
    app.live()
    val scroll = rememberScrollState()
    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Reading {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Label(
                    if (w.talk) tr("What would you like to talk about?", "О чём поговорим?")
                    else if (w.scope.taskId != null) w.displayName
                    else
                        tr(
                            "What shall we do in ${w.project.name()}?",
                            "Что сделаем в ${w.project.name()}?",
                        ),
                    size = 20.sp,
                    weight = FontWeight.SemiBold,
                )
                if (!w.selection.configured) ConnectFirst(app, w.scope.taskId != null)
                IdeaList(ideasFor(w)) {
                    w.draft.replace(it.draft)
                    app.focusComposer()
                }
                if (!w.talk && !w.scope.gitEnabled) {
                    Card(c.line) {
                        Label(
                            tr("Start with the files", "Начните с файлов"),
                            weight = FontWeight.SemiBold,
                        )
                        Note(
                            tr(
                                "Describe what to create, even in an empty folder. Git is optional.",
                                "Опишите, что создать. Начать можно даже в пустой папке. Git пока выключен.",
                            )
                        )
                        Action(tr("How to start with Git", "Как начать с Git"), small = true) {
                            app.side = Side.COMMIT
                        }
                    }
                }
                val hint = Modifier.padding(start = 10.dp)
                whoAnswers(w, place)?.let { Note(it, hint) }
                Note(
                    tr(
                        "Files can be dropped here or pasted. Shift+Enter starts a new line.",
                        "Файлы можно перетащить сюда или вставить. Shift+Enter начинает новую строку.",
                    ),
                    hint,
                )
            }
        }
    }
}

@Composable
private fun ConnectFirst(app: App, task: Boolean) =
    Card(c.accent) {
        Label(
            tr("Connect a model first", "Сначала подключите модель"),
            weight = FontWeight.SemiBold,
        )
        Label(
            if (task)
                tr(
                    "Choose a chat model in Settings. Start bb from Tasks → Details.",
                    "Выберите модель чата в настройках. Запуск bb — в разделе «Задачи → Подробности».",
                )
            else
                tr(
                    "You need the address of any OpenAI-compatible provider, a key and the name of a model. Or a bb server, if you have one.",
                    "Нужны адрес любого OpenAI-совместимого провайдера, ключ и имя модели. Или сервер bb, если он у вас есть.",
                ),
            color = c.mute,
        )
        WrapRow {
            Action(tr("Set up", "Настроить"), Look.MAIN) { app.settingsPage = Page.MODEL }
            if (!task) Action(tr("Connect bb", "Подключить bb")) { app.settingsPage = Page.BB }
        }
    }

@Composable
private fun IdeaList(ideas: List<Idea>, choose: (Idea) -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (i in ideas) Row(
            Modifier.fillMaxWidth()
                .press(round(8), Color.Transparent, c.raise) { choose(i) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Label(i.text, Modifier.weight(1f), size = 14.sp)
            if (i.command.isNotEmpty()) BasicText(i.command, style = mono(c.mute))
        }
    }

private fun ideasFor(w: Workspace): List<Idea> =
    if (w.talk) ideasForTalk()
    else if (!w.scope.gitEnabled)
        listOf(
            tr("Create a first working version", "Создай первую рабочую версию").let {
                Idea(it, "", "$it ")
            },
            ideasForCode().first(),
            ideasForCode()[2],
        )
    else if (w.selection.bb?.mirror == false) ideasForProjectOfBb() else ideasForCode()

private fun ideasForTalk() =
    listOf(
        Idea(
            tr("Explain something in simple words", "Объяснить сложное простыми словами"),
            "",
            tr("Explain in simple words: ", "Объясни простыми словами: "),
        ),
        Idea(
            tr("Improve a text", "Улучшить текст"),
            "",
            tr("Improve this text, keep the meaning:\n\n", "Улучши текст, смысл сохрани:\n\n"),
        ),
        Idea(
            tr(
                "Make a document: Word, Excel, slides or PDF",
                "Сделать документ: Word, Excel, презентацию или PDF",
            ),
            "",
            tr("Make a Word document: ", "Сделай документ Word: "),
        ),
        Idea(
            tr("Translate", "Перевести"),
            "",
            tr("Translate into Spanish:\n\n", "Переведи на английский:\n\n"),
        ),
        Idea(
            tr("Come up with ideas", "Придумать идеи"),
            "",
            tr("Give me ten ideas for ", "Придумай десять идей для "),
        ),
    )

/** The agent has no files of this computer. */
private fun ideasForProjectOfBb() =
    listOf(
            tr("Explain how this project is built", "Объясни, как устроен этот проект"),
            tr(
                "Look at the last commits and find errors in them",
                "Посмотри последние коммиты и найди в них ошибки",
            ),
            tr("Write tests for the latest changes", "Напиши тесты для последних изменений"),
        )
        .map { Idea(it, "", it) }

private fun ideasForCode() =
    listOf(
        tr("Explain how this project is built", "Объясни, как устроен этот проект").let {
            Idea(it, "", it)
        },
        Idea(
            tr("Review the uncommitted changes", "Проверь незакоммиченные изменения"),
            "/review",
            "/review ",
        ),
        Idea(tr("Find and fix the errors", "Найди и исправь ошибки"), "/fix", "/fix "),
        Idea(
            tr("Write tests for the latest changes", "Напиши тесты для последних изменений"),
            "/test",
            "/test ",
        ),
    )

/** Null when an ordinary model answers in a project: there is nothing to explain. */
private fun whoAnswers(w: Workspace, place: WorkPlace?): String? {
    val b = w.selection.bb
    if (b == null)
        return if (w.talk)
            tr(
                "An ordinary chat: it sees no files of yours, except the ones you attach, and runs no commands. For work with code there is “Code” at the top.",
                "Обычный чат: он не видит ваших файлов, кроме прикреплённых, и не запускает команд. Для работы с кодом есть «Код» вверху.",
            )
        else null
    if (place == null) return null
    return if (place == WorkPlace.BB_COMPUTER)
        tr(
            "The agent from ${b.title} works directly in this project folder on your computer.",
            "Агент ${b.title} работает прямо в папке проекта на этом компьютере.",
        )
    else if (place == WorkPlace.BB_CHAT)
        tr(
            "The agent from ${b.title} works in its own workspace. Files it creates will appear here.",
            "Агент ${b.title} работает в личном пространстве bb. Созданные файлы появятся в чате.",
        )
    else if (place == WorkPlace.BB_COPY)
        tr(
            "${b.title} answers: its agent works on a server with a copy of this project, and its changes come right into your files. You can close the program, the work goes on.",
            "Отвечает ${b.title}: его агент работает на сервере с копией этого проекта, а правки приходят прямо в ваши файлы. Программу можно закрыть, работа продолжится.",
        )
    else
        tr(
            "The task goes to ${b.title}: the agent works there with the code from the git server and not with your files. You can close the program, the work goes on.",
            "Задача уйдёт в ${b.title}: агент работает там с кодом с сервера git, а не с вашими файлами. Программу можно закрыть, работа продолжится.",
        )
}

/** A way to begin: what it is, a command to show, and what to put into the composer. */
private class Idea(val text: String, val command: String, val draft: String)
