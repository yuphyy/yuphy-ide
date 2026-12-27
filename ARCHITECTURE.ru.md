# Как устроена yuphy IDE

[In English](ARCHITECTURE.md)

В одной программе живут две части, и между ними только обычные вызовы: ни веб-сервера, ни открытого порта.

- **Движок** (`src/main/java/yuphy/engine`, Java 21) говорит с моделями, выполняет инструменты, ведёт команду агентов. О программе он ничего не знает, из библиотек ему нужны только Gson и PDFBox.
- **Программа** (`src/main/kotlin/yuphy/desktop`, Kotlin и Compose Desktop) показывает чаты, файлы, git и серверы bb.

## Слои программы

Каждый слой знает только те, что внутри него.

```
ui ──────────────┐
                 ├──► application ──► domain ──► common
infrastructure ──┘         │            │
                           └────────────┴──► engine

Main.kt собирает всё вместе, и больше никто не знает всех сразу.
```

| Слой | Что в нём есть | Чего в нём нет |
|---|---|---|
| `common` | переводы, поля JSON, вид системы, безопасная запись файла | ничего про агентов |
| `domain` | чаты, настройки, ветки, серверы bb и правила для них; на одни и те же данные ответ всегда один | файлов, сети, потоков, окна |
| `application` | то, что делает пользователь: спросить, откатить правку, сделать коммит, поработать с bb. Порты в `application/port` говорят, что для этого нужно снаружи | окна, HTTP, запуска программ |
| `infrastructure` | порты для настоящего компьютера: настройки на диске, защищённое хранилище, процессы, ssh, bb | окна |
| `ui` | экраны, разложенные по пакетам; состояние большой формы лежит рядом с ней (`ComposerState`, `SettingsDraft`) | файлов, сети, `infrastructure` |

Эти правила держит `ArchitectureTests.kt`: с неправильным импортом сборка не пройдёт. Он же проверяет, что пакеты не ходят по кругу. Остальные правила из [AGENTS.md](AGENTS.md) держит `RepositoryTests.kt`.

## Где что искать

| Что | Где |
|---|---|
| Запуск программы | `StartOptions.kt`, `Main.kt`, `ui/window/MainWindow.kt`. В сборке для Linux `scripts/launch-linux.sh` выбирает локаль UTF-8 до запуска JVM. |
| Состояние всей программы | `ui/state/App.kt` |
| Левая и нижняя панели, видимость редактора и размеры панелей | `ui/state/Navigation.kt`, `application/editor/EditorTabs.kt`, `ui/frame/WorkArea.kt` |
| Анимации при открытии, сворачивании и переключении панелей | `ui/kit/Transitions.kt` |
| Встроенные темы, цвета Git Flow и контраст | `ui/theme/Palette.kt`, `ui/theme/Appearance.kt`, `ui/theme/CustomColors.kt` |
| Предпросмотр своих цветов до сохранения | `ui/settings/CustomTheme.kt`, `ui/settings/SettingsDraft.kt`, `ui/frame/Root.kt` |
| Обратная связь и предпросмотр обращения на GitHub | `ui/settings/FeedbackWindow.kt`, `domain/settings/Feedback.kt` |
| Значок окна в текущей палитре | `ui/theme/WindowIcon.kt`, `ui/window/MainWindow.kt` |
| Студия агентов и отдельный демонстрационный сценарий | `domain/team/TeamActivity.kt`, `ui/agents/TeamPanel.kt`, `ui/agents/StudioScene.kt`, `ui/agents/Studio.kt`, `ui/agents/PixelAgent.kt` |
| Текущий состав и участники сохранённого ответа | `application/chat/AnswerRoster.kt`, `domain/team/TeamHistory.kt`, `application/project/Workspace.kt` |
| Облики агентов, настройка и отрисовка | `domain/settings/AgentAvatar.kt`, `ui/settings/AvatarEditor.kt`, `ui/agents/PixelAgent.kt`, `ui/theme/StudioColors.kt` |
| Составы команд, выбор в чате и передача состава на время ответа | `domain/settings/AgentTeam.kt`, `domain/settings/Settings.kt`, `ui/settings/TeamPage.kt`, `ui/chat/ComposerBar.kt`, `application/chat/ModelSelection.kt`, `application/chat/ModelAnswers.kt`, `application/chat/BbAnswers.kt`, `engine/AgentEngine.java` |
| Расход токенов за ответ и по участникам | `engine/agent/Usage.java`, `application/bb/BbTokenUsage.kt`, `application/chat/AnswerBuilder.kt`, `domain/team/TaskTokens.kt`, `ui/chat/TokenCard.kt`, `ui/chat/TokenChart.kt` |
| Результаты команд и решения проверяющих по кругам задачи | `engine/agent/TeamTask.java`, `engine/agent/TeamMember.java`, `domain/team/AgentRound.kt`, `ui/agents/RoundPanel.kt` |
| Открытый проект и его части | `application/project/Workspace.kt` |
| Предпросмотр документов в редакторе | `ui/editor/DocumentView.kt`, `ui/editor/SheetView.kt`, `application/port/EditorStorage.kt`, `infrastructure/system/LocalEditorStorage.kt`, `engine/document/office/OfficePreview.java`, `engine/document/pdf/PdfDocuments.java` |
| Локальные движки документов, панель Excel в Windows и просмотр изображений | `application/port/OriginalPreview.kt`, `infrastructure/system/OfficeLayout.kt`, `infrastructure/system/PreviewCache.kt`, `office/preview.ps1`, `engine/document/office/OfficePackage.java`, `infrastructure/system/WindowsOffice.kt`, `ui/editor/OfficePanel.kt`, `infrastructure/system/PicturePreview.kt` |
| Разметка слайда, группы фигур и текст | `engine/document/office/SlidePreview.java`, `engine/document/office/SlideGeometry.java`, `engine/document/office/SlideText.java` |
| Агент спрашивает пользователя | `Host.supportsUserQuestions()` включает `agent/UserQuestion.java` → `AgentEvents.ask` или `application/bb/BbQuestionCard.kt` → `ui/bb/BbQuestionForm.kt` и `QuestionDraft` → `Answers.reply` |
| Папки, закрепление и архив чатов | `domain/chat/Chat.kt`, `application/chat/Conversations.kt`, `application/project/Workspace.kt`, `ui/side/ChatList.kt` |
| Локальная копия чата в Markdown и PDF | `application/chat/ChatExport.kt`, `application/port/EditorStorage.kt`, `infrastructure/system/LocalEditorStorage.kt`, `ui/system/FileDialogs.kt` |
| Отправка вопроса | `application/chat/Answers.kt` → `ModelAnswers` для моделей, `BbAnswers` для агентов bb |
| Проверка версий bb и копирование отчёта диагностики | `ui/settings/BbServerCheck.kt` → `application/bb/BbDiagnostics.kt` → `application/port/BbClient.kt` |
| Как события становятся ответом на экране | `application/chat/AnswerBuilder.kt` |
| Комментарии к правкам агента и черновики по чатам | `ui/editor/ReviewBar.kt`, `application/editor/ReviewLines.kt`, `application/project/Workspace.kt`, `application/chat/MessageDraft.kt` |
| Правка запроса в том же чате | `ui/chat/RequestEditor.kt`, `application/chat/RequestEdit.kt`, `application/chat/Answers.kt` |
| Ссылки на файлы в ответах и сохранение копии | `ui/chat/AnswerFiles.kt`, `application/chat/AnswerFiles.kt`, `ui/system/FileDialogs.kt`, `infrastructure/system/LocalEditorStorage.kt` |
| Цитата из выделенного фрагмента ответа в черновике чата | `ui/chat/Messages.kt`, `ui/chat/AnswerSelection.kt`, `application/chat/MessageDraft.kt` |
| Очередь чата и уточнения во время ответа | `ui/chat/QueuePanel.kt`, `application/chat/MessageQueue.kt`, `application/chat/Guidance.kt`, `application/chat/Answers.kt`, `engine/agent/Agent.java`, `application/bb/BbTaskWatcher.kt` |
| Перетаскивание файла из дерева проекта в черновик чата | `ui/side/FilesTree.kt`, `ui/side/ProjectFileDrag.kt`, `ui/state/ProjectFileDrag.kt`, `ui/chat/ChatPanel.kt`, `application/chat/MessageDraft.kt` |
| Блоки изменений и переходы между ними при сравнении | `engine/file/Diff.java`, `domain/text/DiffBlock.kt`, `application/editor/TabContent.kt`, `ui/editor/DiffNavigation.kt`, `ui/editor/TabText.kt` |
| Принятие и откат отдельного блока правок агента | `application/chat/AnswerChanges.kt`, `application/editor/BlockReview.kt`, `engine/change/FileJournal.java`, `infrastructure/system/LocalEditorStorage.kt` |
| Поиск текста в файле или сравнении версий | `domain/text/FileMatches.kt`, `application/editor/EditorTabs.kt`, `ui/editor/FileFind.kt`, `ui/editor/TabText.kt` |
| Локальный поиск по содержимому проекта и правила исключений Git | `ui/frame/SearchWindow.kt`, `ui/frame/SearchState.kt`, `application/editor/ProjectFiles.kt`, `application/FolderRules.kt`, `application/editor/SearchPaths.kt`, `application/editor/ProjectSearch.kt` |
| Черновики файлов, проверка конфликтов, сохранение и откат | `application/editor/FileDraft.kt`, `application/port/EditorStorage.kt`, `infrastructure/system/LocalEditorStorage.kt`, `engine/change/FileJournal.java`, `ui/editor/DraftEditor.kt`, `ui/state/CloseEdits.kt` |
| Копия проекта на сервере bb | `application/bb/ProjectMirror.kt`, `FileMirror` и `FileTransfer` по умолчанию, `MirrorStore` и `MirrorHistory` после включения Git, `MirrorWriter` в обоих режимах |
| Ветки и Git Flow | `application/git` |
| Переходы по коммитам и история отдельной ветки | `ui/git/HistoryNavigation.kt`, `ui/git/HistoryState.kt`, `application/git/GitFlowReader.kt` |
| Журнал коммитов, поиск и сравнение путей с правками из чатов | `ui/git/CommitHistory.kt`, `ui/git/HistoryRow.kt`, `ui/git/HistoryDetails.kt`, `application/git/CommitOverlaps.kt` |
| Вход в движок | `AgentEngine.java` |
| Один ответ модели, шаг за шагом | `engine/agent/Agent.java` |

## Движок

| Пакет | Что делает |
|---|---|
| `api` | что программа даёт движку (`Host`) и на каком языке они говорят |
| `agent` | ответ: разговор, разрешения, план, команда, память проекта |
| `tool` | то, что может вызвать модель, по классу на инструмент |
| `llm` | OpenAI-совместимые провайдеры: запросы, потоки, их странности и ошибки. Для Codex CLI классы `CodexCli` и `CodexProtocol` передают запрос через стандартный ввод и разбирают ответ JSONL. Движок проверяет каждый запрошенный инструмент и применяет обычные разрешения. |
| `mcp`, `skill` | MCP-серверы и навыки |
| `document` | Word, Excel, PowerPoint и PDF: `content` разбирает Markdown, `office` и `pdf` читают и создают файлы. Части, одинаковые в каждом новом файле, лежат в `src/main/resources/office` |
| `change` | прежнее содержимое изменённых файлов, чтобы любую правку можно было откатить |
| `file`, `git`, `commit`, `process`, `common` | то, на чём стоят остальные |

Ответ приходит в программу событиями: `text`, `think`, `step`, `edited`, `usage`, `done` и другими. Они приходят из фонового потока, в поток окна их переводит `ProjectScope.ui`.

## Как добавить своё

**Инструмент.** Напишите в `engine/tool` класс, который реализует `Tool`, и добавьте его в список в `Toolbox`. `effect()` говорит, нужно ли на вызов разрешение пользователя.

**Провайдера.** Добавьте его в `Provider.PRESETS`. Если он ждёт запросы в другом виде, это место в `ProviderQuirks`.

**Страницу настроек.** Добавьте её в `Page` в `ui/state/Navigation.kt`, дальше компилятор сам покажет места в `SettingsDialog.kt`.

**Вид документа.** Напишите класс, который собирает его из блоков `Markdown`, и добавьте в `Documents.create`, а класс, который достаёт текст, в `Documents.text`.

**Что-то внешнее** (другое хранилище, другой сервер). Опишите интерфейс в `application/port`, реализуйте в `infrastructure`, подключите в `DesktopServices`.

## Договорённости

`Secrecy` проверяет текст до нумерации и обрезки строк. Для истории и запросов к провайдеру `ChatMessage.masked` обрабатывает копии сообщений и аргументов инструментов с сохранением структуры JSON. Локальные инструменты получают исходные аргументы. В запросе разрешения видна сама команда.

- Текст для пользователя всегда `tr("English", "Русский")`, в Java `Lang.t(…)`: языки стоят рядом, и ни один не забудется.
- Чаты и настройки старых версий должны открываться. Полю сохраняемого класса можно дать другое имя только с `@SerializedName("старое имя")`.
- Состояние проекта меняется в потоке окна. Долгая работа уходит в `ProjectScope.background`.
- Ключи, коды и содержимое секретных файлов не попадают ни в журнал, ни в запросы к модели, ни в копию на сервере.
- Комментарий объясняет, почему так, или то, чего не видно из имени.
- Формат делает `npm run format`: google-java-format `--aosp` для Java, ktfmt `--kotlinlang-style` для Kotlin.

## Тесты

`./gradlew selfTest` прогоняет всё на поддельном провайдере: ключ и сеть не нужны. Библиотек для тестов тоже не нужно. Они лежат в тех же пакетах, что и код; в `engine/testing` и `desktop/testing` есть поддельный провайдер, поддельный MCP-сервер и `Bench`, то есть программа без окна.

Тесты задач bb, работы команды и синхронизации проекта запускаются на Windows, Linux и macOS. Вместо команды bb `FakeBb` запускает `BbCli` в отдельной JVM для каждого вызова. Состояние хранится во временной папке с пробелами и кириллицей в имени. IDE выполняет свои обычные команды Git и терминала на локальных репозиториях. В Windows для этого нужна оболочка из Git for Windows.

`BbGateTests` использует локальный HTTP-сервер, хранилище в памяти и ту же тестовую команду на JVM. Папка задачи недоступна по указанному пути, поэтому клиент получает файлы через терминал и пакет Git даже при локальном подключении. `BbConnectionsTests` проверяет работу на выбранном компьютере прямо в папке проекта.

`BbTaskWatcher` повторяет только прерванное чтение истории и статуса текущей задачи. У каждого чтения свой срок ожидания. Отправка сообщений, подтверждения и операции с файлами остаются вне цикла повторов. `CodexProtocol` разбирает итоговую ошибку CLI и скрывает исходный текст журнала.

## Задачи агентов

`application/git/TaskTrees` использует существующий механизм запуска Git. Перед созданием `worktrees/<id>` в каталоге данных программы он сохраняет локальную запись `task-links/<id>.json`. Завершение подтверждает метка в служебном каталоге Git этого дерева. Незавершённую или несовпадающую привязку нужно проверить вручную. Удаление штатной командой Git сохраняет ветку и не чистит другие деревья.

ID выбирает обычный чат в отдельном `Workspace`. `TaskCatalog` читает сохранённые чаты закрытых проектов. `ui/state/TaskBoard` берёт текущее состояние открытых проектов и запускает Git в фоне. `TaskProvider` фиксирует параметры подключения на время запроса всей команды. В задачах работают локальные инструменты без bb и MCP. `TaskFiles` проверяет компоненты файлового пути, включая ссылки. У процессов нет дополнительной песочницы, метаданные Git общие.

`TaskReview` фиксирует обе вершины и использует сравнение редактора и журнал правок. Приёмка требует коммита, чистых папок и актуального сравнения. Для разошедшихся веток `merge-tree --write-tree` готовит дерево, а `commit-tree` создаёт коммит с двумя родителями. Целевая папка обновляется только после подтверждения через fast-forward. На результат могут повлиять хуки Git, требования подписи и внешние процессы. После обрыва проверьте состояние Git перед повтором.

`WorktreeTests`, `ParallelTaskTests`, `TaskCatalogTests` и `TaskReviewTests` используют временные репозитории. Модели заменяет FakeProvider. Тесты охватывают отказ в доступе, раздельную отмену, перезапуск, конфликты и устаревшее подтверждение.

`TaskCatalog` даёт список задач. Необязательное поле `planned` в локальной записи хранит относительные пути, у папок на конце стоит косая черта. Старые записи открываются без плана. Пока открыта панель, `OverlapWatch` объединяет уведомления о файлах, состоянии Git и статусах задач. Он повторно использует списки путей неизменившихся задач и периодически проверяет внешние изменения. Закрытие или обновление панели отменяет чтение отдельно от запросов агентов.

`TaskOverlaps` сравнивает задачи с одной исходной папкой и общим служебным каталогом Git. `TaskReview` проверяет привязку каждого рабочего дерева и читает итоговые изменения от его базового SHA. Разбор путей с разделителем NUL и поиск точных совпадений общие с `CommitOverlaps`. При ошибке чтения результат неизвестен. `TaskOverlapTests` и `OverlapWatchTests` проверяют работу с настоящим Git и задержку при чтении.

`DependencyStore` атомарно записывает пары ID задач, отметки архива и решения о приёмке в `dependencies.json` исходного проекта. Форматы записей задач и чатов сохраняются. Если файла нет, зависимостей нет. После удаления задачи в каждой ссылке на неё остаются ID и название с маскировкой секретов.

`TaskDependencies` проверяет циклы без рекурсии и учитывает принятые результаты по всей цепочке. `TaskBoard` сопоставляет текущее или восстановленное состояние ответа с решением для конкретного коммита и ответа. `OverlapWatch` в фоне проверяет рабочее дерево и коммит. При обрыве ответа, недоступном дереве или непроверенном результате зависимые задачи ждут. Связи не управляют запуском и не дают прав. `TaskDependencyTests` и `DependencyBoardTests` проверяют правила связей, локальные решения, перезапуск, устаревание и навигацию.

## Общий контекст

`ContextPanel` собирает статусы открытых задач и счётчики команд в потоке окна. При ручном обновлении `SharedContext` в фоне сверяет рабочие деревья с исходным проектом и общим каталогом Git. Состояние закрытого чата читает через `TaskCatalog`, пути через `TaskReview`, связи и решения через `DependencyStore`. Перед формированием ограниченного снимка JSON v1 проверяет текст и пути через `Secrecy` с учётом ключей провайдеров. Обновление обходится без вызова модели, нового инструмента и записи в чат.

`ContextPreference` хранит отзывной идентификатор согласия в файле `shared-context` исходного проекта. `ContextPreview` привязывает разовый снимок в памяти к задаче, черновику, получателю, команде и правам. `TaskProvider` повторно проверяет согласие и срок действия. Только первый вызов `Conversation.ask` ведущего агента может добавить отдельное сообщение с недоверенными данными. Снимок не попадает в историю, сжатие и очередь. Для этого вызова `LlmClient.chatOnce` исключает автоматические повторы. Модель может процитировать данные в ответе. Изоляцию, включение, отзыв, права и передачу проверяют `SharedContextTests` и `ContextPanelTests`.

## Пробное объединение

`TrialPanel` передаёт из `TaskBoard` явно выбранную локальную цель и упорядоченные ID задач. `TrialIntegration` проверяет Git 2.38+, доступность объектов, привязки, решения по зависимостям, отметки ответов и чистоту источников. Фиксируются исходная папка, общий каталог Git, коммиты цели и задач, способ объединения. `TaskReview.mergeObjects` применяет `merge-tree --write-tree` и `commit-tree` в базе объектов. Код 1 со списком путей через NUL отмечает конфликт на текущем шаге. Другая ошибка Git останавливает операцию. Только полный кандидат получает отдельное рабочее дерево без ветки. Указатели веток не меняются.

`TrialStorage` атомарно сохраняет план, промежуточные коммиты и деревья, пути сравнения и состояние папки в файле проекта `trial.json`. После перезапуска незаконченная проверка остаётся прерванной. При открытии входные данные сверяются заново. Перед удалением проверяются точный путь в каталоге рабочих деревьев IDE, обратная ссылка Git, метка владения, отделённая HEAD, дерево, блокировки и чистота папки с учётом игнорируемых файлов. Остановка во время создания папки применяется после регистрации. Непроверенные папки остаются для ручного разбора. Используйте доверенные настройки и фильтры Git. `TrialTests` и `TrialPanelTests` работают с временными Git-репозиториями.

## Обязательные проверки

При открытии `GatePanel` поле команд пустое. Только после явного подтверждения панель задач в фоне передаёт фиксированный `CheckInput` в `CheckedTrial.run`. Сервис `TrialChecks` проверяет доступ к Git и запуску команд и вызывает штатный `Shell` во временной папке с обычными системными правами. Объект `GateReport` в `trial.json` хранит ID запуска, время начала по UTC, таймаут на команду, список по порядку, состояния, коды выхода, длительность и часть вывода после фильтрации через `Secrecy` и маскирования известных ключей. Незаконченная команда после перезапуска отмечена как прерванная. Нулевые коды выхода засчитываются только после финальной сверки. `TrialIntegration` перепроверяет решения и вершины задач, цель, родителей коммитов кандидата, дерево, пути, принадлежность и чистоту папки. Игнорируемые результаты сборки остаются в ней и блокируют удаление.

Отметка ревью и ожидающее подтверждение живут только в памяти. Для другого набора проверок нужно новое пробное объединение. `TrialAcceptance` однократно использует проверенный результат, заново сверяет входные данные, доступ, ветку и чистоту целевой папки и вызывает `TaskReview.fastForward` с проверенным коммитом. После финальной сверки Git завершает локальное обновление без прерывания. Решение записывается в отчёт. В `GateTests` и `GatePanelTests` используются Git и команды во временных проектах. Ошибка запуска процесса моделируется отдельно.

## Агент-ревьюер

`ReviewerPanel` предлагает ревьюера команды или стандартную роль с выбранной моделью. `AgentReview` сверяет кандидат перед предпросмотром, перед отправкой, после ответа и перед переносом цитаты в черновик. Предпросмотр действует пять минут. Подтверждение разрешает один вызов `LlmClient.chatOnce` без инструментов и дополнительных параметров провайдера. Ревью не запускает чат или сессию bb и не даёт разрешения на приёмку.

`CandidateDiff` сравнивает зафиксированные коммиты цели и кандидата. Git получает имена файлов буквально. Из первых 32 путей исключаются игнорируемые, секретные, двоичные и нестандартные файлы. Обе версии файла проходят проверку, каждая ограничена 1 МиБ. Лимит JSON составляет 48 000 символов. Отфильтрованные цели можно передать только при включённом общем контексте. Статусы и коды выхода берутся из отчёта проверок. Вывод команд остаётся локально. Файл и исходные задачи IDE определяет по ссылке на изменённую строку.

В `trial-review.json` атомарно сохраняется последняя попытка. В отчёт входят ID кандидата и запуска проверок, SHA коммитов и дерева, SHA-256 данных предпросмотра, модель, время UTC и до семи проверенных замечаний. При прерывании, неверном ответе или вызове инструмента замечания недоступны. Изменение снимка делает отчёт устаревшим. В `AgentReviewTests` и `ReviewerPanelTests` используются настоящий Git и тестовый провайдер.

## Запросы на слияние

`PullCenter` принадлежит одному рабочему пространству. Открытие вкладки запускает отменяемые операции в `ProjectScope`. Порт `PullRequests` реализован в `GithubPulls`. Он использует установленный gh с текущим сеансом GitHub.com, передаёт JSON через стандартный ввод и не выводит stderr в журнал или чат. Адрес берётся из выбранного подключения Git. Единственный репозиторий HTTPS или SSH может быть выбран автоматически. Для других серверов сохраняется работа через браузер.

`PullWorkspace` проверяет запись задачи, адреса источника и назначения, коммит ветки и происхождение от основы задачи. Связи проекта хранятся отдельно в `pulls.json`. Они переживают удаление рабочего дерева и сохраняют исходные коммиты до новой проверки. Локальные сведения дают `TaskCatalog` и `TaskOverlaps`. Комментарии отображаются как текст и только по действию человека попадают в черновик.

`PullActions` разделяет обычную отправку одной ветки, создание PR, комментарии и слияние. Существующий PR проверяется перед созданием и после обрыва ответа. При слиянии IDE заново читает данные PR и передаёт GitHub точный SHA исходной ветки. Целевая ветка и права могут измениться между чтением и решением GitHub. Нет обхода правил, сброса локальной ветки, управления очередью или автоматической очистки. Правила применяет GitHub. Устаревшее одобрение, неполные сведения о CI или неизвестное состояние блокируют слияние в IDE. Пропущенные необязательные задания показаны отдельно.

Список загружает по 20 запросов. В карточке доступны до 50 проверок, 100 коммитов, по 50 комментариев, ревью и обсуждений, до 20 ответов в каждом. GitHub может сократить изменения файла. Вкладка загружает до 500 файлов. `PullTests`, `PullActionTests` и `GithubPullTests` используют временные репозитории настоящего Git и тестовые ответы GitHub без сети.
