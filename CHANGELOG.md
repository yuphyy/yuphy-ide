# Changes

The section of a version becomes the description of its release.

## 1.11.0

### Analyze attachments with your chosen model

- Attach a file and choose **Analyze files**. Preview the recipient, selected lines or PDF page, missing data, estimated context and send limit before confirming. Ordinary chat stays available.
- Choose Auto, Native, Hybrid or Assisted. Read selected content in bounded chunks and recheck file versions and access before transmission. No model switching or automatic retry on an uncertain outcome.
- Find a quote or prepare a cited summary. The IDE checks fragment IDs against the submitted excerpts and supplies the original wording and location. Compare competing clauses and inspect partial coverage.
- Preview an optional text skill without running scripts. Review the answer before saving a summary in chat. An excerpt confirms the wording only. Interpretations still need human review.

### Анализ вложений выбранной моделью

- Прикрепите файл и откройте **Анализ вложений**. До отправки видны получатель, строки или страница PDF, пропуски, оценка контекста и лимит запросов. Обычный чат остаётся доступен.
- Выбирайте Auto, Native, Hybrid или Assisted. IDE читает выбранные данные порциями и проверяет версию и доступ перед отправкой. Модель сохраняется, при неизвестном результате автоповтора нет.
- Находите цитаты и составляйте сводку с источниками. IDE сверяет идентификаторы с переданными фрагментами и берёт текст и адрес из файла. Можно сопоставить разные редакции пункта и увидеть пропуски.
- Проверьте текст необязательного навыка без запуска скриптов. Перед сохранением сводки в чате просмотрите ответ. Цитата подтверждает формулировку, смысл вывода проверяет человек.

## 1.10.0

### Team Workspace

- Plan tasks before setting up Git or a model. Assign roles and priorities, connect dependencies and keep the specification draft when linking a workspace.
- Open **Tasks → Team dashboard** for blockers, next steps, criteria, integration checks and PR status. Preview review requests without sending them. Multiple PRs count as one task.
- Pause a development run before the next step. Check the current access and reported usage in Execution or Studio. An action already underway can finish.
- The model and tool capability contract keeps connection identity, review restrictions and access checks consistent.

### Командное рабочее пространство

- Планируйте задачи ещё до подключения Git и модели. Назначайте роли и приоритеты, задавайте зависимости. При привязке рабочей папки черновик ТЗ сохранится.
- В разделе **«Задачи → Панель команды»** видны блокеры, следующие действия, критерии, проверки кандидата и статус PR. Запрос ревью можно проверить до отправки. Несколько PR одной задачи учитываются один раз.
- В «Исполнении» и Студии можно поставить разработку на паузу перед следующим шагом, проверить доступ и расход токенов. Уже начатое действие может завершиться.
- Общий контракт моделей и инструментов учитывает выбранное подключение, ограничения ревью и права доступа.

## 1.9.1

### Task actions and Codex CLI

- Open **⋯** on a task card to rename it on the board, stop a run, close its folder, archive or delete. Archiving keeps the folder and chat. Deletion checks the clean folder and unfinished bb runs. Deleting saved messages or a merged local branch requires a separate choice.
- Choosing Codex CLI as a provider reads its model list. Refresh the selected connection from the chat model menu without sending a prompt. A unique spelling variant now uses the listed model ID and its reasoning levels.
- Choose separate reasoning levels for development and automatic review under **Execution**. With `default`, Codex chooses both the model and reasoning.

### Действия с задачами и Codex CLI

- В меню **«⋯»** на карточке можно переименовать задачу на панели, остановить запуск, закрыть папку, отправить задачу в архив или удалить её. Архив сохраняет папку и переписку. Перед удалением IDE проверяет чистоту папки и незавершённые запуски bb. Удаление переписки или уже объединённой локальной ветки выбирается отдельно.
- При выборе провайдера Codex CLI загружается список моделей. Обновить его можно из меню модели в чате без отправки запроса модели. Если ID отличается только регистром и совпадение однозначно, IDE использует ID и уровни размышления из каталога.
- На вкладке **«Исполнение»** можно выбрать отдельные уровни размышления для разработки и автоматического ревью. При `default` модель и размышление выбирает Codex.

## 1.9.0

### Local MCP in task worktrees

- Open **Local MCP** in a task chat to view one text page from the latest commit or count characters. Check the branch, commit and line range before confirming. Uncommitted edits stay outside this view.
- Each request belongs to one task. Changing permissions, files at HEAD or the task invalidates approval. The page stays out of chat and model requests. Configured processes and remote servers remain disabled in worktrees.
- In regular chat settings you can check one MCP server separately. Legacy SSE connections reject a change of protocol or destination.

### Локальный MCP в рабочих деревьях задач

- Откройте **Локальный MCP** в чате задачи, чтобы посмотреть страницу текста из последнего коммита или посчитать символы. Перед подтверждением видны ветка, коммит и диапазон строк. Незакоммиченные изменения в результат не входят.
- Разовое разрешение привязано к одной задаче и теряет силу при смене прав, коммита или задачи. Страница не попадает в переписку и запросы к модели. Настроенные процессы и удалённые серверы в рабочих деревьях по-прежнему отключены.
- В настройках обычного чата можно проверить один MCP-сервер отдельно. Устаревший транспорт SSE отклоняет смену протокола или адресата.

## 1.8.1

### Starting development and opening Pull Requests

- Before you approve or run a specification, the IDE identifies a team member whose connection blocks development. **Fix connection** opens their settings. A blocked assignment leaves the run history unchanged.
- A team reviewer who does not participate in the approved run no longer blocks the worker. A separate review can proceed without the worker when automatic rework is off. The task panel distinguishes a blocked start, a question from the agent and a decision about the result.
- GitHub Pull Requests displays the list, details, empty state or connection error as soon as loading finishes. You can stay on the same tab.

### Запуск разработки и открытие Pull Requests

- До утверждения ТЗ и запуска разработки IDE показывает, чьё подключение мешает начать работу. Кнопка «Исправить подключение» открывает настройки этого участника. Попытка с неподходящим назначением не попадает в историю запусков.
- Ревьюер команды, который не участвует в запуске по ТЗ, больше не блокирует исполнителя. Если автоматический возврат выключен, можно отдельно запустить ревью без исполнителя. Панель различает ошибку запуска, вопрос агента и запрос решения по результату.
- Во вкладке Pull Requests для GitHub список и подробности появляются сразу после загрузки. Если запросов нет или произошла ошибка, это видно без переключения вкладок.

## 1.8.0

### Run an approved task in a local Git worktree with bb

- Choose **Tasks → Details**, check an existing bb environment, preview the approved specification and confirm the model and access mode. The IDE sends the displayed text once, without a project copy, chat history or attachments. The worker has direct access to the folder. Even `accept-edits` can run commands without a separate prompt.
- Run tasks in separate worktrees and stop them independently. After a disconnect, **Continue monitoring** checks the original thread by ID. If the ID is missing, verify the outcome in bb before unlocking the task.
- The IDE checks the Git worktree again before reading the thread. It keeps the result unverified if bb cannot confirm an empty queue and no active background agents. A new diagnostic distinguishes Git failing to open the worktree in WSL2 from an unconfirmed folder mapping.
- See why a text file is read-only, retry access or save a separate project copy. On Windows the editor checks actual write access when the initial estimate fails. Search keeps line numbers in view, and Ctrl+Home and Ctrl+End now scroll the viewer.
- Escape closes the open menu first. Settings protect unsaved changes. The agent panel keeps its view across language changes. The task board distinguishes an empty folder, a missing first commit and a missing second task.
- Copy blank lines from the viewer without adding spaces. Saving a new file keeps line breaks typed or pasted at the end.
- Check Codex CLI sign-in, the catalog and the test reply separately. Permission errors show the OS code and affected resource when known. Stop a check without retrying it. You can also preview small text attachments locally and focus the open terminal.

### Запуск утверждённой задачи через bb в локальном рабочем дереве Git

- Откройте **Задачи → Подробности**, проверьте существующее окружение bb, просмотрите ТЗ и подтвердите модель и режим доступа. IDE отправит показанный текст один раз, без копии проекта, истории чата и вложений. У исполнителя прямой доступ к папке. Даже режим `accept-edits` допускает команды без отдельного запроса.
- Запускайте задачи в разных рабочих деревьях и останавливайте их независимо. После обрыва связи **Продолжить наблюдение** проверяет исходную задачу по ID. Если ID неизвестен, перед разблокировкой проверьте результат в bb.
- IDE повторно проверяет рабочее дерево перед чтением журнала. Если bb не подтвердил пустую очередь и завершение фоновых агентов, результат остаётся непроверенным. Для ошибки открытия рабочего дерева в Git внутри WSL2 появилось отдельное сообщение.
- Редактор объясняет, почему текст доступен только для чтения, и позволяет проверить права повторно или сохранить отдельную копию в проекте. На Windows при отрицательной оценке проверяется фактическая доступность файла для записи. Номера строк остаются на виду при поиске, Ctrl+Home и Ctrl+End прокручивают просмотр.
- Esc сначала закрывает меню. Настройки предупреждают об отмене правок. Панель агентов сохраняет вид при смене языка. Доска различает папку без Git, отсутствие первого коммита и нехватку второй задачи.
- Пустые строки копируются из просмотра без лишних пробелов. Введённые и вставленные переносы в конце нового файла сохраняются.
- Вход Codex CLI, каталог и пробный ответ показаны отдельно. При отказе в доступе видны код ошибки ОС и ресурс, если они известны. Проверку можно остановить без повтора. Добавлен локальный просмотр небольших текстовых вложений и переход к вводу в открытом терминале.

## 1.7.8

### Check a bb workspace before running an agent

- In Tasks → Details, check whether a registered machine and an existing bb environment point to this exact local Git worktree. The IDE shows the folder, commit, connection and time of the check.
- A different machine, folder or commit requires a new check. Missing evidence leaves the link unverified. The check does not copy files, create environments or run an agent. Running tasks through bb remains unavailable.
- On Windows, the optional WSL2 check uses the distribution you specify. The real Windows and bb combination still needs live validation.

### Проверка рабочей папки bb

- В разделе «Задачи → Подробности» можно проверить, что зарегистрированный компьютер и существующее окружение bb видят именно рабочее дерево задачи. IDE показывает папку, коммит, подключение и время проверки.
- После смены компьютера, каталога или коммита нужна новая проверка. При нехватке данных привязка остаётся неподтверждённой. Проверка не копирует файлы, не создаёт окружение и не запускает агента. Выполнение задач через bb пока недоступно.
- В Windows можно указать дистрибутив WSL2. Работу с реальным компьютером Windows и сервером bb ещё предстоит проверить.

## 1.7.7

### Local files, terminal output and commit review

- Start a project without a model, fold the chat and see the active path, editing mode and save status. F2 keeps focus in the project tree. Renames preserve open edits. If a move cannot be verified, locate the file or save a copy.
- Return from Pull Requests to a panel in one click. Local setup guidance distinguishes a missing remote, an unsupported address and a Git read error.
- On Windows, choose Windows-1251, OEM 866 or UTF-8 per command. Reinterpret the last available output in memory without rerunning the command.
- Jump to each finding in the editor and see the selected files and branch before committing locally. Changed files invalidate earlier approval. Possible secrets and conflict markers block the commit.

### Локальные файлы, вывод терминала и проверка коммита

- Начните проект без модели, сверните чат и следите за путём файла, режимом и сохранением. F2 удерживает фокус в дереве. Переименование сохраняет открытые правки. Если перемещение нельзя подтвердить, можно найти файл или сохранить копию.
- Из Pull Requests можно вернуться к нужной панели одним нажатием. Справка различает отсутствие удалённого репозитория, неподходящий адрес и ошибку чтения настроек Git.
- В Windows можно выбрать Windows-1251, OEM 866 или UTF-8 для одной команды и перечитать последний доступный вывод из памяти без повторного запуска.
- Переходите к каждому замечанию в редакторе и сверяйте выбранные файлы и ветку перед локальным коммитом. Изменение файлов отменяет прежнее согласие. Возможные секреты и метки конфликтов блокируют коммит.

## 1.7.6

### Start a project and pick up where you left off

- Create a project, add a folder or file and rename it from the project tree. A new text file opens for editing. Existing names and unsaved edits are protected.
- Return to unsent chat drafts, open files and editor positions. Restarting never sends a message or restores one-time permissions. Known secrets are masked in saved drafts.
- The branch stays visible in narrow windows. Cancelling a theme preview restores the previous colors. Model menus distinguish connections and remove duplicate Codex names.
- On Windows choose UTF-8 or OEM 866 for one terminal command. Folder dialogs use the IDE language and the attachment picker follows renamed files.
- Inspect Java console output by file and line before committing. Git now handles special characters in selected paths literally. Long PDF rows continue on the next page, and chat save failures are reported before closing.
- Guides and launchers are organized under `docs/` and `launchers/`. CI reuses successful PR checks when the merged Git tree matches.

### Начало проекта и возвращение к работе

- Создайте проект, добавьте папку или файл и переименуйте их в дереве проекта. Новый текстовый файл сразу открывается для правки. Занятые имена и несохранённые изменения защищены.
- После перезапуска возвращаются черновики чатов, вкладки и позиции редактора. Сообщения сами не отправляются, разовые разрешения не восстанавливаются. Известные секреты в черновиках маскируются.
- В узком окне видна ветка. Отмена предпросмотра темы возвращает прежние цвета. В списках моделей различимы подключения и убраны дубли имён Codex.
- В Windows для вывода одной команды можно выбрать UTF-8 или OEM 866. Диалог папок учитывает язык IDE, а при выборе вложений обновляется имя переименованного файла.
- Перед коммитом можно проверить вывод Java по файлам и строкам. Git учитывает специальные символы в выбранных путях буквально. Длинные строки таблиц в PDF продолжаются на следующей странице. При ошибке сохранения чата появляется предупреждение до выхода.
- Инструкции и скрипты запуска собраны в `docs/` и `launchers/`. При совпадении дерева Git после слияния CI использует успешные проверки PR.

## 1.7.5

### Moving through code

- In the editor, `Ctrl+End` and `Ctrl+Home` now scroll to the caret at the end or start of the file. Press the shortcut again after scrolling away to bring the caret back into view.
- Hold `Shift` to extend the selection from its original starting point. This also works with the numeric keypad and in unsaved drafts.

### Перемещение по коду

- В редакторе `Ctrl+End` и `Ctrl+Home` теперь прокручивают текст до курсора в конце или начале файла. Если прокрутить текст вручную, повторное нажатие снова покажет курсор.
- Удерживайте `Shift`, чтобы выделить текст от исходной позиции. Это работает и с клавишами цифрового блока, в том числе в несохранённых черновиках.

## 1.7.4

### Editing code

- Selecting **Edit** keeps line numbers and syntax highlighting visible. Colors follow the current theme and update as you type.
- Numbers follow the text as you scroll. A wrapped line gets one number, and blank lines keep their place. Numbers stay outside copied and saved text.

### Редактирование кода

- После нажатия **«Изменить»** номера строк и подсветка синтаксиса остаются на экране. Цвета соответствуют выбранной теме и обновляются при вводе.
- При прокрутке номера движутся вместе с текстом. Пустые строки учитываются, а при переносе длинной строки её номер показывается один раз. В буфер обмена и файл номера не попадают.

## 1.7.3

### Codex CLI, PR drafts and safer commands

- In Settings → Models → Codex CLI, load the model list without sending a prompt. Save your choices for chat or keep using a manual ID. Refresh after changing accounts.
- Switch tabs without losing your edited Git + Web PR draft while the project is open. If the comparison changes, copy the old text and prepare a fresh draft before publishing. Refreshing Pull Requests also updates the branch in the window header.
- Agent commands and local checks receive a limited set of environment variables. The IDE masks known secrets before displaying and trimming their output. Shell commands still run with your system permissions.
- Compare your download with `SHA256SUMS` in this release. The builds are unsigned. See SECURITY.md for reporting and verification instructions.

### Codex CLI, черновики PR и безопасность команд

- В «Настройки → Модели → Codex CLI» загрузите список моделей без отправки запроса модели. Сохраните его для работы в чате или укажите ID вручную. После смены аккаунта обновите список.
- При переключении вкладок правки черновика PR в режиме «Git + веб» сохраняются, пока открыт проект. Если сравнение изменилось, скопируйте старый текст и подготовьте новый черновик перед публикацией. При обновлении Pull Requests в заголовке окна обновляется и текущая ветка.
- Команды агента и локальные проверки получают ограниченный набор переменных окружения. IDE маскирует известные секреты до показа и обрезки вывода. Оболочка сохраняет ваши системные права.
- Сверьте скачанный файл с `SHA256SUMS` в этом выпуске. Сборки без цифровой подписи. В SECURITY.md описано, как проверить загрузку и сообщить о проблеме.

## 1.7.2

### Development from a specification and corporate Git

- Start a local task from an approved specification. Choose a worker, keep the chat draft and follow progress with the agents on the task board.
- Opt in to automatic review, rework and repeat review separately. Set limits and inspect the findings for each criterion. If changes are uncommitted, inspect and commit them before continuing with review. Acceptance stays with you.
- Clone over SSH or HTTPS. Choose Git or Git + Web for a corporate server without a platform API. Check the destination and outgoing commits before publishing a branch.
- Prepare a PR description locally, open your configured form in the browser and link the result to a task. Git facts and manual status are separate. Check CI and approvals on your site. Remote polling and model assistance for the description are optional.

### Разработка по ТЗ и корпоративный Git

- Запускайте локальную задачу из утверждённого ТЗ. Выберите исполнителя и следите за работой агентов на панели задач. Черновик чата сохранится.
- Включайте автоматическое ревью, возврат на доработку и повторную проверку по отдельности. Установите лимиты и изучите замечания по каждому критерию. Если остались незакоммиченные изменения, проверьте их и создайте коммит перед продолжением ревью. Решение о приёмке остаётся за вами.
- Клонируйте по SSH или HTTPS. Для корпоративного сервера без API платформы выберите Git или «Git + веб». Перед отправкой ветки проверьте адрес и список коммитов.
- Подготовьте описание PR локально, откройте настроенную форму в браузере и привяжите запрос к задаче. IDE показывает данные Git отдельно от ручного статуса. Проверяйте CI и согласования на сайте. Опрос сервера и помощь модели в подготовке описания включаются по желанию.

## 1.7.1

### Task specifications and acceptance

- Describe a task in plain language, build requirements in a form, or import TASK.md. Preview optional model suggestions and apply them one by one.
- Link requirements to acceptance criteria. Assign skills and context separately to the worker and reviewer. Approved versions, drafts and templates stay local to the project.
- Check each criterion against a specific commit or integration candidate. Inspect test exits, independent reviews and manual evidence before confirming a merge. Earlier results stay in history.

### Техническое задание и приёмка

- Опишите задачу своими словами, заполните форму или импортируйте TASK.md. По желанию запросите предложения модели и выберите подходящие пункты.
- Свяжите требования с критериями приёмки. Назначьте навыки и контекст отдельно исполнителю и ревьюеру. Черновики, утверждённые версии и шаблоны сохраняются локально в проекте.
- Проверьте каждый критерий для конкретного коммита или общего кандидата. Перед слиянием изучите коды выхода тестов, независимое ревью и результаты ручной проверки. Ранее полученные результаты остаются в истории.

## 1.7.0

### Agent Coordination

- Compare planned work with files that tasks actually changed. Follow dependencies and see which results still need a decision. A shared path alone does not prove a conflict.
- Share a filtered project summary with a model after inspecting it. Each task keeps its own chat and permissions.
- Choose local tasks and a target branch, then try the combination in a separate Git worktree. See conflicting files and prepare an unsent question for the right task. Original branches stay in place.
- Confirm required commands and inspect real exit codes. Request a read-only agent review of the candidate. Suggestions link to changed lines. A reviewer cannot run commands or approve a merge.
- Return a candidate for changes or approve the tested commit locally. Rebuilding requires fresh checks and confirmation. Past results remain visible in History.
- Follow GitHub pull requests, reviews and checks in the IDE using your existing GitHub CLI session. Publishing and merging require separate confirmation.
- Trial integration requires Git 2.38 or later and local worktrees. Shell commands have your normal system permissions. Review changes and commands before confirming.

### Координация агентов

- Сравнивайте планы с фактическими изменениями файлов. Задавайте зависимости и следите, какие результаты ждут решения. Совпадение путей само по себе не означает конфликт.
- Проверьте отфильтрованную сводку проекта перед передачей модели. У каждой задачи остаются свои чат и права.
- Выберите локальные задачи и целевую ветку. IDE проверит объединение в отдельной папке Git. Если файлы конфликтуют, подготовьте уточнение в нужном чате. Сообщение останется в черновике, исходные ветки сохранятся.
- Подтверждайте обязательные команды и проверяйте коды выхода. По запросу агент-ревьюер укажет на возможные проблемы в изменённых строках. Он не может запускать команды или одобрять слияние.
- Верните кандидат на доработку или подтвердите локальное слияние проверенного коммита. Для нового кандидата нужны повторные проверки и новое подтверждение. Прошлые результаты доступны в истории.
- Следите за запросами на слияние GitHub, ревью и проверками прямо в IDE через существующее подключение GitHub CLI. Публикация и слияние требуют отдельных подтверждений.
- Для пробного объединения нужны локальные рабочие деревья и Git 2.38 или новее. Команды оболочки используют ваши системные права. Изучите правки и команды до подтверждения.

## 1.6.0

### Agent Workspace

- Start parallel local tasks from a chosen Git commit or branch. Each gets a separate checkout, branch, chat, team selection, permissions and command history.
- Open **Tasks** to see progress, decisions and actual command results. Stop one agent without stopping others. Interrupted work stays stopped after restart.
- Compare against the original commit, review agent edits by block and commit what you want to keep. Confirm a local merge after checking the destination. Conflicts and stale comparisons stop the transfer. Removing a clean folder needs separate confirmation and keeps the branch.
- Task worktrees exclude bb, remote workspaces and MCP. Git metadata is shared. Shell commands have no additional sandbox. Divergent branches require Git 2.38 or later.

### Задачи агентов

- Запускайте параллельные локальные задачи от выбранного коммита или ветки Git. У каждой своя папка, ветка, чат, состав команды, права и история команд.
- В разделе **«Задачи»** видны ход работы, запросы решения и реальные результаты команд. Одного агента можно остановить независимо от остальных. Прерванная работа не запускается заново при старте IDE.
- Сравните результат с исходным коммитом, проверьте блоки правок и сделайте коммит нужных файлов. Подтвердите перенос в выбранную локальную ветку. Конфликты и устаревшее сравнение останавливают перенос. Удаление чистой папки подтверждается отдельно, ветка сохраняется.
- В рабочих деревьях задач недоступны bb, удалённые окружения и MCP. Метаданные Git общие, у команд оболочки нет дополнительной песочницы. Для слияния разошедшихся веток нужен Git 2.38 или новее.

## 1.5.2

### Projects, chats and exports

- **Code** opens Cyrillic project names such as `Проект` in the Linux distribution even when started in the C locale. An unreadable path in the recent list no longer stops the window from opening.
- Long chat and folder names keep complete Unicode characters. Switching chats prevents an old approval or retry button from acting on the current chat.
- Markdown and PDF export mask configured keys available to the IDE and hide internal instructions split across response fragments. The original conversation stays intact.
- Hover over the workspace indicator to see the folder and branch when known. The queue is temporary and clears when you close the project.

### Resuming bb tasks and checking command results

- **Continue** checks the original task, project, computer and folder against the details bb returns. If the original server is missing, restore it in Settings. The IDE keeps the request in its original chat.
- A second disconnect during replay preserves the saved steps and clarifications. The IDE rejects duplicate or foreign log records and leaves incomplete turns available to resume.
- A successful model reply cannot mark a pending command or a command without an exit code as passed.
- With **Read only** selected, the IDE blocks direct work in the open folder through bb 0.51 and 0.52 because those versions allow edits. You can use Codex CLI directly with read-only access.

### Проекты, чаты и экспорт

- В режиме **«Код»** сборка для Linux открывает папки с кириллицей, например `Проект`, даже при запуске с локалью C. Нечитаемый путь в списке недавних проектов больше не мешает открытию окна.
- Длинные названия чатов и папок обрезаются по границе символа. После переключения чата старые кнопки подтверждения и повтора не действуют на новый чат.
- При экспорте в Markdown и PDF IDE скрывает доступные ей ключи подключений и служебные инструкции, разбитые на части. Исходная переписка сохраняется.
- Наведите указатель на индикатор окружения, чтобы увидеть папку и ветку, если они известны. При закрытии проекта очередь очищается.

### Восстановление задач bb и проверка результатов команд

- При нажатии **«Продолжить»** IDE сверяет исходную задачу, проект, компьютер и папку с данными bb. Если исходный сервер удалён, восстановите его в настройках. Запрос остаётся в исходном чате.
- При повторном обрыве связи сохраняются прежние шаги и уточнения. IDE отклоняет дубли записей и события другой задачи. Чтение неполного ответа можно продолжить.
- Успешный ответ модели больше не означает, что незавершённая команда или команда без кода выхода прошла успешно.
- В режиме **«Только чтение»** IDE блокирует прямую работу с папкой через bb 0.51 и 0.52, поскольку эти версии разрешают правки. Можно подключить Codex CLI напрямую с доступом только для чтения.

## 1.5.0

### Organizing and exporting chats

- Pin important conversations at the top of each group. Older chats open as usual.
- Move conversations into collapsible folders and rename folders in the sidebar.
- Save a local Markdown or PDF copy from the chat menu. The copy includes messages, clarifications and file names. It excludes attachments, tool logs and internal steps.
- Archive a chat and restore it later with its history, folder and pin intact. Sending a new message also restores the chat.

### Папки, архив и экспорт чатов

- Закрепляйте важные разговоры в начале каждой группы. Старые чаты открываются как прежде.
- Переносите чаты в папки. Папки можно свернуть и переименовать прямо в боковой панели.
- Сохраняйте переписку в Markdown или PDF через меню чата. В копию входят сообщения, уточнения и имена файлов. Вложения, журналы инструментов и служебные шаги остаются за пределами копии.
- Убирайте чаты в архив и возвращайте их с историей, папкой и закреплением. При отправке нового сообщения чат тоже вернётся из архива.

## 1.4.7

### Reconnecting to bb and diagnosing Codex CLI errors

- The IDE now recognizes more connection failures when checking the status or history of a bb task. It retries the interrupted read without sending the request again. If access is denied, the chat shows the error immediately.
- Codex CLI now explains access denials, unavailable models, network failures and temporary service outages. The IDE uses the final error and keeps private diagnostic details out of the chat.
- Automated tests now cover signing in to bb and working in the selected computer’s folder without copying the project on Windows, macOS and Linux.

### Восстановление связи с bb и диагностика Codex CLI

- IDE распознаёт больше сетевых сбоев при проверке статуса и истории задачи bb. Она повторяет прерванное чтение без повторной отправки запроса. При отказе в доступе ошибка появляется сразу.
- При сбое Codex CLI чат подсказывает, что проверить, если нет доступа, модель недоступна, прервалось соединение или временно не отвечает сервис. IDE разбирает итоговую ошибку и скрывает личные данные из журнала.
- Автотесты проверяют вход в bb и работу в папке выбранного компьютера без копирования проекта на Windows, macOS и Linux.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.7/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.7/yuphy-1.4.7-windows-x64.zip) |
| macOS Apple Silicon | [yuphy-1.4.7-mac-arm64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.7/yuphy-1.4.7-mac-arm64.tar.gz) |
| Linux x64 | [yuphy-1.4.7-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.7/yuphy-1.4.7-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.7/yuphy-ide-1.4.7.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.4.6

### Codex CLI and more reliable bb chats

- Install or update the optional Codex CLI with `npm install -g @openai/codex`, run `codex login` and select **Codex CLI** in **Settings → Models**. Choose `default` or a model available to your account. Checking the connection sends a short request.
- The CLI uses your sign-in. The IDE runs tools under the chat’s permissions, keeps chat history and lets you undo edits. Each request uses a temporary CLI session without custom CLI configuration.
- **Settings → bb servers** compares the installed command and server versions. Copy a diagnostic report without keys, addresses or chat text. The check does not install updates.
- If bb returns a partial document, choose **Continue** in the original chat to retrieve it without resending the request. The IDE explains unexpected replies and stops waiting when bb repeats the same history page.

### Codex CLI и стабильная работа чатов bb

- Чтобы подключить Codex CLI, установите или обновите его командой `npm install -g @openai/codex`, выполните `codex login` и выберите **Codex CLI** в «Настройки → Модели». Оставьте `default` или укажите доступную вам модель. Проверка подключения отправит короткий запрос.
- CLI использует ваш вход. IDE выполняет действия с учётом разрешений чата, сохраняет историю и позволяет откатывать правки. Каждый запрос выполняется во временном сеансе без пользовательской конфигурации CLI.
- В «Настройки → Серверы bb» можно сверить версии команды и сервера и скопировать отчёт без ключей, адресов и текста чатов. Проверка не устанавливает обновления.
- Если документ получен не полностью, нажмите «Продолжить» в исходном чате. IDE заберёт файл без повторной отправки запроса, объяснит ошибку при неожиданном ответе и остановит ожидание, если bb повторяет одну страницу истории.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.6/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.6/yuphy-1.4.6-windows-x64.zip) |
| macOS Apple Silicon | [yuphy-1.4.6-mac-arm64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.6/yuphy-1.4.6-mac-arm64.tar.gz) |
| Linux x64 | [yuphy-1.4.6-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.6/yuphy-1.4.6-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.6/yuphy-ide-1.4.6.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.4.5

### Recover files from a bb task

- The bb command could stop the chat with an error about `additionalPaths` or `statusMessage` while the agent kept working. The IDE now looks up the task’s working folder in the project by its ID when the server omits these fields.
- Update the IDE and choose **Continue** in the original chat. The IDE checks the existing task and retrieves its files without resending the request.

### Получение файлов из задачи bb

- Команда bb могла прервать чат с ошибкой `additionalPaths` или `statusMessage`, хотя агент продолжал работу. Если сервер пропускает эти поля, IDE теперь находит рабочую папку по идентификатору в списке сред проекта.
- Обновите IDE и нажмите **«Продолжить»** в исходном чате. IDE проверит уже запущенную задачу и получит её файлы без повторной отправки запроса.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.5/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.5/yuphy-1.4.5-windows-x64.zip) |
| macOS Apple Silicon | [yuphy-1.4.5-mac-arm64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.5/yuphy-1.4.5-mac-arm64.tar.gz) |
| Linux x64 | [yuphy-1.4.5-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.5/yuphy-1.4.5-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.5/yuphy-ide-1.4.5.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.4.4

### Compatibility with bb 0.51 and 0.52

- With the bb 0.52 command and a 0.51 server, the chat could stop with `Cannot read properties of undefined (reading 'map')` while the agent kept working. The IDE now reads the task status and working folder separately when this happens.
- If you saw this error, update the IDE and choose **Continue** in the original chat. The IDE checks the existing task without resending your request.

### Совместимость с bb 0.51 и 0.52

- При работе с командой bb 0.52 и сервером 0.51 чат мог показать ошибку `Cannot read properties of undefined (reading 'map')`, хотя агент продолжал работу. Теперь в этом случае IDE отдельно запрашивает статус задачи и её рабочую папку.
- Если видели эту ошибку, обновите IDE и нажмите **«Продолжить»** в исходном чате. IDE проверит уже запущенную задачу без повторной отправки запроса.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.4/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.4/yuphy-1.4.4-windows-x64.zip) |
| macOS Apple Silicon | [yuphy-1.4.4-mac-arm64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.4/yuphy-1.4.4-mac-arm64.tar.gz) |
| Linux x64 | [yuphy-1.4.4-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.4/yuphy-1.4.4-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.4/yuphy-ide-1.4.4.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.4.3

### Answer questions, switch teams and start without Git

- When an agent asks you to decide, choose an option or enter your own answer, then click **Answer and continue**. The same agent resumes the task. Your reply leaves the queue and permissions unchanged.
- Create or copy teams in **Settings → Team** and choose one for each chat. A task already in progress stays with the team that started it. In Studio, switch between **Current team** and **Last reply** to see who did the work.
- Choose a color and helmet for each agent or try **New look**. The IDE draws portraits locally and keeps them when you rename an agent.
- Open an empty folder, search files or work with bb before setting up Git. When you need Git tools, choose **Commit → Enable Git for this folder**. The chat now suggests next steps for common errors.

### Ответы на вопросы агента, выбор команды и работа без Git

- Когда агент просит принять решение, выберите вариант или напишите свой ответ и нажмите **«Ответить и продолжить»**. Тот же агент продолжит задачу. Очередь сообщений и разрешения останутся прежними.
- Создайте или скопируйте команду в разделе **«Настройки → Команда»**. Для каждого чата можно выбрать свой состав. Начатую задачу завершит прежняя команда. В Студии переключайтесь между **«Текущим составом»** и **«Последним ответом»**, чтобы увидеть, кто выполнил работу.
- Выберите цвет и шлем агента или нажмите **«Новый облик»**. IDE рисует персонажей на компьютере и сохраняет их внешность при смене имени.
- Откройте пустую папку, ищите текст в файлах и работайте с bb ещё до настройки Git. Когда понадобятся инструменты Git, выберите **«Коммит → Включить Git для папки»**. При частых ошибках в чате теперь появляются подсказки.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.3/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.3/yuphy-1.4.3-windows-x64.zip) |
| macOS Apple Silicon | [yuphy-1.4.3-mac-arm64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.3/yuphy-1.4.3-mac-arm64.tar.gz) |
| Linux x64 | [yuphy-1.4.3-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.3/yuphy-1.4.3-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.3/yuphy-ide-1.4.3.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.4.2

### Review agent edits one block at a time

- Open a text file under **Changed in the project**. Use the arrows or click a changed line number to select a block. **Accept block** keeps the edit without rewriting the file. **Revert block** restores just those lines.
- The comparison moves to the next pending block. **Accept all** and **Revert all** above the comparison apply only to the remaining edits in that file. The IDE remembers your choices when you reopen the project.
- If another program changes the file, the IDE refreshes the comparison and disables block actions to protect the new contents.

### Проверка правок агента по блокам

- Откройте текстовый файл в разделе **«Изменено в проекте»**. Выберите блок стрелками или нажмите на номер изменённой строки. **«Принять блок»** оставляет правку без перезаписи файла. **«Откатить блок»** возвращает прежнее содержимое только выбранных строк.
- IDE покажет следующий блок. Кнопки **«Принять всё»** и **«Откатить всё»** над сравнением действуют только на оставшиеся правки в этом файле. Принятые изменения сохранятся и после повторного открытия проекта.
- Если другая программа изменит файл, IDE обновит сравнение и отключит действия с блоками, чтобы сохранить новые данные.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.2/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.2/yuphy-1.4.2-windows-x64.zip) |
| macOS Apple Silicon | [yuphy-1.4.2-mac-arm64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.2/yuphy-1.4.2-mac-arm64.tar.gz) |
| Linux x64 | [yuphy-1.4.2-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.2/yuphy-1.4.2-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.2/yuphy-ide-1.4.2.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.4.1

### Resume a bb chat and manage editor tabs

- If the connection to bb drops, choose **Continue**. Confirmed clarifications stay in order, even if two have the same text. They remain in the chat after you reopen the project. The IDE does not send them again.
- Right-click a file, preview or comparison tab, or open **…** in the editor toolbar. Choose **Close tab**, **Close other tabs** or **Close all tabs**. The IDE asks about each file with unsaved changes. If you cancel or a save fails, the tabs and unsaved drafts stay open.
- Press `Ctrl+Tab` to switch to the next tab or `Ctrl+Shift+Tab` to go back. Both shortcuts wrap around the tab bar and scroll the selected tab into view, including on macOS.
- Added [NOTICE.md](https://github.com/yuphyy/yuphy-ide/blob/v1.4.1/NOTICE.md) with the requirement to preserve the credit **yuphy IDE — Abibulla Akimov** under GPLv3 §7(b) when redistributing source or builds.

### Продолжение чата с bb и управление вкладками редактора

- Если связь с bb оборвалась, нажмите **Продолжить**. Подтверждённые уточнения останутся в прежнем порядке, даже если у двух сообщений одинаковый текст. Они сохранятся и после повторного открытия проекта. IDE не отправит их заново.
- Щёлкните правой кнопкой по вкладке файла, предпросмотра или сравнения либо нажмите **…** в панели редактора. Выберите **Закрыть вкладку**, **Закрыть все, кроме этой** или **Закрыть все вкладки**. IDE спросит о каждом изменённом файле. При отмене или ошибке сохранения вкладки с несохранёнными правками останутся открытыми.
- Нажмите `Ctrl+Tab` для перехода к следующей вкладке или `Ctrl+Shift+Tab` для перехода к предыдущей. Сочетания работают по кругу, в том числе на macOS. Если выбранная вкладка за пределами экрана, IDE прокрутит панель до неё.
- В [NOTICE.md](https://github.com/yuphyy/yuphy-ide/blob/v1.4.1/NOTICE.md) добавили требование сохранять подпись **yuphy IDE — Abibulla Akimov** при распространении исходников и сборок по пункту 7(b) GPLv3.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.1/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.1/yuphy-1.4.1-windows-x64.zip) |
| macOS Apple Silicon | [yuphy-1.4.1-mac-arm64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.1/yuphy-1.4.1-mac-arm64.tar.gz) |
| Linux x64 | [yuphy-1.4.1-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.1/yuphy-1.4.1-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.1/yuphy-ide-1.4.1.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.4.0

### Edit requests, queue messages and preview documents

- Use the pencil beside a sent message to change its text or attachments and send it again in the same chat. Earlier replies and your current draft stay in place.
- Queue requests, rearrange them or send one when the agent is free. **Pause** lets the current answer finish. Use **Steer** to clarify a task in progress when the agent supports it. Each chat keeps its own queue until you close the project.
- Select text or code in a reply and choose **Ask about this**. The IDE adds an editable quote to your draft and keeps your attachments.
- Preview PDFs and images directly in the IDE. On Windows, Word and PowerPoint prepare pages for DOCX and PPTX, and the Excel preview pane shows worksheets. Without Microsoft Office, you can install LibreOffice for a local print preview. **Simplified** and **Text** are separate views.
- Return to an unchanged document without losing your page, zoom or scroll position. The IDE keeps recent Office exports in memory to speed up reopening.
- In saved and new bb replies, **Download** lets you save a copy of a file from **Files for you**. Other links to these files open them in the IDE.

### Правка запросов, очередь сообщений и предпросмотр документов

- Нажмите карандаш рядом с отправленным сообщением, измените текст или вложения и отправьте запрос в том же чате. Предыдущие ответы и текущий черновик сохранятся.
- Добавляйте запросы в очередь, меняйте их порядок или отправляйте по одному, когда агент свободен. Кнопка **Пауза** даёт закончить текущий ответ. Если агент поддерживает уточнения, нажмите **Уточнить**, чтобы дополнить задачу во время работы. У каждого чата своя очередь до закрытия проекта.
- Выделите текст или код в ответе и нажмите **Спросить об этом**. В черновике появится редактируемая цитата. Вложения останутся на месте.
- Просматривайте PDF и изображения прямо в IDE. В Windows Word и PowerPoint готовят страницы DOCX и PPTX, а панель Excel показывает листы таблиц. Если Microsoft Office нет, для просмотра печатной разметки можно установить LibreOffice. **Упрощённый** вид и **Текст** выбираются отдельно.
- При возврате к неизменённому документу сохраняются страница, масштаб и прокрутка. IDE держит в памяти последние результаты экспорта из Office, чтобы быстрее открывать файлы повторно.
- В новых и сохранённых ответах bb ссылка **Скачать** позволяет сохранить копию файла из списка **Файлы для вас**. Остальные ссылки на эти файлы открывают их в IDE.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.0/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.0/yuphy-1.4.0-windows-x64.zip) |
| macOS Apple Silicon | [yuphy-1.4.0-mac-arm64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.0/yuphy-1.4.0-mac-arm64.tar.gz) |
| Linux x64 | [yuphy-1.4.0-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.0/yuphy-1.4.0-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.4.0/yuphy-ide-1.4.0.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.3.0

### Search the project, edit files and bring them into chat

- Press `Ctrl+F` to search an open file or comparison. Use `Ctrl+Shift+F` to search across the project and open a matching line. Project search runs locally and skips secrets and ignored files.
- Choose **Edit** and save with `Ctrl+S`. If another editor or an agent changed the file, **Compare** shows your draft beside the version on disk. **Undo save** restores the previous version.
- Drag a file from **Project** into the highlighted chat area. The file joins your draft without replacing the text. Press `Esc` to cancel the drag.
- Open **Task tokens** under a reply or choose **Agents → Tokens**. A ring chart shows each participant’s share, or input and output for a solo reply when both are known. The card flags partial counts and lists bb helpers separately to avoid counting them twice.
- Choose **Feedback** at the bottom of the window or in **Settings → About**. Review your bug report or idea and remove private details. **Open GitHub** can put the text in your browser history. You decide whether to publish on GitHub.
- The [contributing guide](https://github.com/yuphyy/yuphy-ide/blob/v1.3.0/CONTRIBUTING.md) and GitHub templates cover bug reports, feature requests and pull requests in English and Russian.

### Поиск по проекту, правка файлов и вложения в чате

- Нажмите `Ctrl+F` для поиска в открытом файле или сравнении версий. С помощью `Ctrl+Shift+F` найдите текст во всём проекте и откройте нужную строку. Поиск идёт на компьютере и пропускает секреты и исключённые файлы.
- Нажмите **Изменить** и сохраните правки сочетанием `Ctrl+S`. Если файл изменил агент или другой редактор, кнопка **Сравнить** покажет черновик рядом с версией на диске. Кнопка **Откатить** вернёт предыдущую версию.
- Перетащите файл из дерева **Проект** в подсвеченную область чата. Файл прикрепится к черновику, а набранный текст останется на месте. Для отмены нажмите `Esc`.
- Откройте **Токены за задачу** под ответом или выберите **Агенты → Токены**. Кольцевая диаграмма покажет вклад каждого участника. Если модель работала одна и сообщила полную разбивку, видны входящие и исходящие токены. Карточка отмечает неполные данные и показывает помощников bb отдельно, чтобы не считать их расход дважды.
- Нажмите **Обратная связь** внизу окна или в разделе **Настройки → О программе**. Опишите ошибку или идею и уберите личные данные при просмотре. После нажатия **Открыть GitHub** текст может остаться в истории браузера. Решение о публикации вы принимаете на GitHub.
- В [руководстве для участников](https://github.com/yuphyy/yuphy-ide/blob/v1.3.0/CONTRIBUTING.md#как-помочь-проекту) и шаблонах GitHub на двух языках описано, как сообщить об ошибке, предложить функцию или отправить правки.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.3.0/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.3.0/yuphy-1.3.0-windows-x64.zip) |
| macOS Apple Silicon | [yuphy-1.3.0-mac-arm64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.3.0/yuphy-1.3.0-mac-arm64.tar.gz) |
| Linux x64 | [yuphy-1.3.0-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.3.0/yuphy-1.3.0-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.3.0/yuphy-ide-1.3.0.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.2.1

### Review agent edits and check command results

![Orbit, Mint, Spark and Prism working in Agent Studio](https://github.com/yuphyy/yuphy-ide/blob/v1.2.1/docs/studio.png?raw=true)

- Jump between changes with the arrows above the comparison. The counter and the **Before** and **After** columns show where you are.
- Click a line number or Shift+click to select a range, including deleted lines. **Request changes → Add to draft** takes your note and the file location back to the original chat. You decide when to send it.
- In **Agent Studio**, inspect each round’s commands, exit codes, timeouts and cancellations. **Open step** shows the recorded output. A reviewer’s decision leaves the command results intact.
- The IDE masks recognized secrets in tool results, team reports, error messages, logs and commit drafts. Read and Grep hide the contents of files such as `.env`.
- The automated tests for bb tasks, team reviews and project sync now run on Windows using a local JVM program. They require no bb server or credentials.
- On Windows, launching the IDE from Git Bash no longer hides changes in a local bb working tree.

**Upgrading from 1.1.0?** Try **Code → Agents → Watch demo** (`Ctrl+G` opens Studio). This release also includes Git history navigation, overlapping changes, custom themes and full access for one message.

### Проверка правок и результатов команд

- Переходите между блоками правок стрелками над сравнением. Счётчик и номера строк в колонках **«До»** и **«После»** помогут сориентироваться.
- Нажмите на номер строки или выделите диапазон с Shift. Можно выбрать и удалённые строки. Кнопки **«На доработку» → «В черновик»** вернут комментарий с путём к файлу и номерами строк в исходный чат. Отправляете его вы.
- В **Студии агентов** видны команды каждого круга, коды завершения, отмены и превышения времени ожидания. Кнопка **«К шагу»** открывает сохранённый вывод. Если проверяющий принял работу, ошибка команды всё равно остаётся видна.
- IDE скрывает распознанные секреты в результатах инструментов, отчётах команды, сообщениях об ошибках, журнале и черновиках коммитов. Read и Grep скрывают содержимое файлов вроде `.env`.
- Тесты задач bb, работы команды и синхронизации проекта теперь запускаются и на Windows. Локальная программа на JVM имитирует bb без сервера и ключей.
- При запуске IDE из Git Bash на Windows снова видны изменения в локальной рабочей копии bb.

**Обновляетесь с 1.1.0?** В режиме **«Код»** откройте **«Агенты»** (`Ctrl+G`) и выберите **«Смотреть демо»**. В выпуск также вошли навигация по истории Git, поиск пересечений правок, настройка тем и полный доступ на одно сообщение.

### Download · Скачать

| Platform · Платформа | Install · Установка |
|---|---|
| Windows x64 | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.2.1/yuphy.exe) · [ZIP](https://github.com/yuphyy/yuphy-ide/releases/download/v1.2.1/yuphy-1.2.1-windows-x64.zip) |
| macOS Apple Silicon | Coming later · Сборка появится позже |
| Linux x64 | [yuphy-1.2.1-linux-x64.tar.gz](https://github.com/yuphyy/yuphy-ide/releases/download/v1.2.1/yuphy-1.2.1-linux-x64.tar.gz) |
| Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.2.1/yuphy-ide-1.2.1.tgz` |

The files are unsigned. · Файлы без цифровой подписи.

## 1.2.0

### Agent Studio, Git history and custom themes

![Orbit, Mint, Spark and Prism reviewing a search fix in Studio](https://github.com/yuphyy/yuphy-ide/blob/v1.2.0/docs/studio.png?raw=true)

- Open **Code → Agents** (`Ctrl+G`) to see who is working, who is reviewing and why a task came back. Try **Watch demo** for a guided example that uses no model calls and leaves your files untouched.
- In **Git Flow**, jump to a branch, tag or commit with `Ctrl+L` in the history list. Follow parents and children, then use `Alt+←` to go back. **Overlaps** finds commits that touched the same files as your edits or an agent’s pending changes.
- Grant **Full access for one message**. The previous setting returns when you send or queue it. The badge next to the chat title shows where the agent works.
- Choose among four themes or adjust the interface and Git graph colors yourself. The window icon follows your theme. Toggle each side panel independently. Press `Ctrl+J` to open the terminal below the editor and drag its top edge to resize it.
- Fixed branch names for task IDs like `TASK-004`. **Write it for me** now puts the draft in the commit message field, ready to edit.

### Студия агентов, история Git и свои темы

![Орбита, Мята, Искра и Призма проверяют исправление поиска](https://github.com/yuphyy/yuphy-ide/blob/v1.2.0/docs/studio.ru.png?raw=true)

- В режиме **«Код»** откройте **«Агенты»** (`Ctrl+G`). В Студии видно, кто выполняет задачу, кто проверяет результат и почему его вернули на доработку. Нажмите **«Смотреть демо»**, чтобы пройти пример по шагам без запросов к модели и изменений в проекте.
- В истории **Git Flow** нажмите `Ctrl+L`, чтобы перейти к ветке, метке или коммиту. Из карточки можно перейти к родителям и потомкам, а по `Alt+←` вернуться назад. **«Пересечения»** найдут коммиты, где менялись те же файлы, что и в ваших правках или в работе агента на проверке.
- Выдайте **полный доступ на одно сообщение**. Как только вы отправите запрос или поставите его в очередь, меню вернётся к прежнему режиму. Метка у заголовка чата показывает, где работает агент.
- Выберите одну из четырёх тем или настройте цвета интерфейса и веток Git вручную. Значок окна подстроится под тему. Боковые панели сворачиваются независимо. Терминал открывается снизу по `Ctrl+J`, а его высоту можно менять мышью.
- Исправили имена веток для номеров задач вроде `TASK-004`. Кнопка **«Написать за меня»** теперь подставляет черновик в поле сообщения коммита. Перед коммитом его можно отредактировать.

### Download · Скачать

| | |
|---|---|
| **Windows** | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.2.0/yuphy.exe) · Double-click to start · Запустите двойным щелчком |
| **macOS, Linux, Windows** with Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.2.0/yuphy-ide-1.2.0.tgz`, then · потом `yuphy .` |

The files are unsigned, so Windows may show a warning. · Файлы без цифровой подписи, поэтому Windows может показать предупреждение.

## 1.1.0

### Access in each chat

- Choose **Access** below the message box. The menu updates immediately, and your choice applies to the next message. Choose **Use settings** to restore the default.
- New chats now start with your default permissions. Choosing **Full access** in one chat no longer gives it to the next. **Read only** also prevents a regular model from creating or editing files in Chat.
- When bb works in its own environment, each chat remembers the approval mode for each server separately. The open project keeps its own permissions.
- Open Settings with the gear at the bottom left, `Ctrl+,` on Windows and Linux, or `⌘,` on macOS.

### Доступ в каждом чате

- Выберите **Доступ** под полем ввода. Меню сразу покажет выбранный режим. Он действует со следующего сообщения. Пункт **Как в настройках** возвращает общий режим.
- Новый диалог начинается с прав из настроек. **Полный доступ** из предыдущего чата больше не переносится. В режиме **Только чтение** обычная модель теперь не может создавать и менять файлы чата.
- Когда bb работает в своём окружении, каждый чат запоминает режим разрешений отдельно для каждого сервера. Права на открытый проект остаются прежними.
- Настройки открываются по шестерёнке слева внизу, клавишами `Ctrl+,` в Windows и Linux или `⌘,` в macOS.

### Download · Скачать

| | |
|---|---|
| **Windows** | [yuphy.exe](https://github.com/yuphyy/yuphy-ide/releases/download/v1.1.0/yuphy.exe) · Double-click to start · Запустите двойным щелчком |
| **macOS, Linux, Windows** with Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.1.0/yuphy-ide-1.1.0.tgz`, then · потом `yuphy .` |

The files are unsigned, so Windows may show a warning. · Файлы без цифровой подписи, поэтому Windows может показать предупреждение.

## 1.0.0

The first public release of yuphy IDE, a coding agent for your computer. You choose the model: any OpenAI-compatible provider, a model on your own machine, or the agents of a [bb](https://github.com/get-bb/bb) server. Made by people for people: free, without ads, accounts and telemetry.

Первый открытый выпуск yuphy IDE, агента для разработки на вашем компьютере. Модель выбираете вы: любой OpenAI-совместимый провайдер, модель на своей машине или агенты сервера [bb](https://github.com/get-bb/bb). Продукт от людей для людей: бесплатно, без рекламы, регистрации и слежки.

### Download · Скачать

| | |
|---|---|
| **Windows** | `yuphy.exe`: double-click it, nothing to install · дважды щёлкните, ставить ничего не нужно |
| **macOS, Linux, Windows** with Node.js 18+ | `npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.0.0/yuphy-ide-1.0.0.tgz`, then · потом `yuphy .` |

The files are not signed, so Windows may show a warning: “More info” → “Run anyway”. · Файлы не подписаны, поэтому Windows может предупредить: «Подробнее» → «Выполнить в любом случае».

### What is inside · Что внутри

- Chat and Code: ordinary conversations, and work with the files, commands and git of a project · «Чат» и «Код»: обычные разговоры и работа с файлами, командами и git проекта
- Many models at once, any of them can lead a team of agents · Несколько моделей сразу, любая может вести команду агентов
- Agents of a bb server work with the project you have open, their branches and commits come to you too · Агенты сервера bb работают с проектом, который открыт у вас, их ветки и коммиты тоже приходят к вам
- Every edit can be compared and reverted, every command waits for your permission · Каждую правку можно сравнить и откатить, каждая команда ждёт разрешения
- Commits by a template with a check for secrets, branches, Git Flow · Коммиты по шаблону с проверкой на секреты, ветки, Git Flow
- Word, Excel, PowerPoint and PDF, skills, MCP servers · Word, Excel, PowerPoint и PDF, навыки, MCP-серверы

Coming from Digital Agent? [Your chats and settings stay](https://github.com/yuphyy/yuphy-ide/blob/main/docs/INSTALL.md#coming-from-digital-agent) · Пришли с «Цифрового агента»? [Чаты и настройки остаются](https://github.com/yuphyy/yuphy-ide/blob/main/docs/INSTALL.ru.md#переход-с-цифрового-агента)
