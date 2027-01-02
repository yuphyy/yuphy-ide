# Agent profiles

Use **Settings → Team → Agent profiles** to create a helper or import a UTF-8 Markdown file. **Check** runs locally. **Save new copy** creates a file in the personal `agents/` directory or the project's `.yuphy/agents/`. A project copy may enter Git. To copy a profile, change its filename ID and the header ID together. Existing files are never overwritten. Use the editor to update an existing file and then reload it.

Choose a local task, a specific model and a single worker. Approve the specification, open **Execution** and enable the local preview. Open a saved profile and confirm its version. Confirm only instructions you trust. Compare a changed file with the assigned text before confirming again. **Use manual settings** removes the binding. It lasts only for the current preview. Existing teams, chat permissions and automatic review keep their previous settings.

| Example | Scope |
| --- | --- |
| [api-finder.md](examples/agents/api-finder.md) | Without a header, the first H1 or filename supplies the name. The helper requests Read and Grep only. |
| [java-developer.md](examples/agents/java-developer.md) | Work role with confirmations. Approve the worker skill `spring-boot` and match the connection temperature or remove these fields from a new copy. |
| [java-reviewer.md](examples/agents/java-reviewer.md) | Read-only review template. Check it separately. It cannot replace a worker or enable automatic review. |

## Profile v1

- UTF-8 with optional BOM, LF or CRLF, up to 64 KiB total. Enclose the optional header in two lines containing `---`, up to 8 KiB. A nonempty body is required.
- In a header, specify `schemaVersion: 1`, `id` matching the filename stem (`[a-z][a-z0-9-]{0,63}`), `name` (1–80 characters) and `role` (`work`, `help`, `review`). Optional `purpose` is at most 240 characters. Use simple strings, numbers and lists. Tags, anchors, includes and duplicate or unknown keys are rejected.
- `model: default` inherits the selected model. Other IDs must match. Optional `temperature` (0–2) must already match the connection. Positive `maxSteps` can lower the call limit. `control` accepts auto, autonomous, assisted, guided or restricted. An incompatible manual choice stops the preview.
- Use inline lists or indented list items for `skills` and `tools`. Omitted tools in a header request none. Recognized names include Read, Grep and Glob. Work profiles may request Edit or Write with `edit: ask`, Bash or PowerShell with `terminal: ask`. Permissions default to deny. Only deny is allowed for `delete_file` and `git_push`. No tool is executed by a preview.

**Build local plan** uses the approved worker text, the selected criterion and a bounded source scan. Confirm Tools only for a compatible connection. Check the suggested signature, path and lines. For an explicit range without a declaration, clear the symbol. Text matches and test candidates are hints. If a diagram is required, supply an approved description before relying on the text. Estimated data size is separate from actual usage. The optional comparison bookmark contains no excerpts. Rebuild after reopening. Switch off the preview for the usual development workflow.

## Exact edit

In a clean local task choose **Text preparation** and an approved criterion. For example, clear the symbol, set `service/PageSize.java` and line `4`, then select **Build local plan → Exact edit → Prepare request locally**. Check the recipient and draft. **Send once** can incur a provider charge. The request contains worker materials, the confirmed profile text and selected code. No tools or retry. For a local test, choose **Paste a response**, copy both marker lines from this draft and put the complete replacement between them, including indentation. For example, replace `return Math.min(size, 100);` with `return size <= 0 ? 20 : Math.min(size, 100);`. Do not include Markdown or any other text.

For strict JSON, use the displayed step, file and version IDs. Each `before` must match once within its selected block. The limit is three tracked source files and 200 removed and added lines in total. Test files, entry points, build configuration and detected declarations are protected. Check API compatibility and test coverage yourself. Rebuild the plan if the task or code changes. A batch can stop between files. Undo needs write access, the same Git and task state and a separate decision. The IDE checks file identities and contents before each replacement. It requires atomic moves from local task data to the worktree.

## Working checks

In the local plan, choose **Check before commit**. Enter a command you trust, such as `java Checks.java {run}` for a self-contained Java source file, and the IDs you want to verify. Mark **Baseline before editing** only on a clean tree. Use the same profile and select the same source path for a later comparison. Each run requires a new preview and consent. The command runs as your user and can access the network or change other files.

For each selected ID your trusted runner must print a single line with the UUID supplied as the `{run}` argument. For example, after checking a result in Java, use `System.out.println("YUPHY_TEST " + args[0] + " PageSize " + (actual == 20 ? "PASS" : "FAIL expected=20 actual=" + actual));`. Exit with a nonzero code on failure. Use `SKIP` for a skipped test. Select `PageSize` for this example. Supply 1–16 comma-separated IDs containing letters, digits, dots, underscores, colons, hashes or hyphens. Only signed decimal integers are supported for the optional expected and actual values on failure.

An ordinary command can run without the reporting convention. Its exit code alone cannot confirm a test. An ID prevents accidental reuse of a stale report. You still need to trust the runner. Avoid secrets and use a separate environment if you need isolation. The timeout is 1–120 seconds. Up to 16 exact ignored output files under `build/`, `target/` or `out/` may change (.class, .log, .txt, .xml). The check may refuse unsafe or oversized trees. Inspect the files manually in that case.

**Compare version** rechecks the selected run against the current form and files. Up to 20 runs remain in the open editor. Closing it clears the history. Check the committed task and integration candidate separately.

## Diagnostic repair

1. In a clean task select a single local worker with edit and command access. Build a text plan for one line in a named source file. Under **Check before commit**, enter a trusted command containing `{run}` and the test IDs. Leave this command in the form.
2. Under **Exact edit** leave JSON off, select **Repair from diagnostics** and prepare the request. Preview and confirm the baseline. A passing baseline ends the run. A failed test needs a nonzero exit and complete events. A recognized compiler failure can also qualify.
3. Approve a single request or paste a reply. Review the diff before writing. After each edit, preview and confirm the same command again. For a new actionable failure choose **Preview correction**. Inspect the current line, goal, criterion and structured diagnostic. The command output stays local.
4. End the run at any time. Closing the panel ends it too. The latest summary for this task and criterion lives in this IDE session. No automatic restart. Compare the whole task before a manual commit. Undo restores just the preceding step, which might still fail.

This pilot allows one initial edit, up to two corrections, one format retry, six provider calls or CLI launches, five commands and ten active minutes. A CLI can make internal calls. Price and tokens may be unknown. Shorter profile and task limits apply. The command timeout is reserved before each write. A repeated file or symptom, changed runner, ambiguous event, insufficient time or missing permission stops the run. Check the files after any interruption. A passing command does not approve a criterion or start a reviewer.

For a dated model ID you may opt into local comparison, then rebuild the plan. Only matching provider-reported versions count. Two identical failures in three to five comparable tasks cap Auto at Guided. After three further consecutive successes you can lift the cap for a new plan. Clearing the sample keeps the action history. Pasted replies and environment failures are excluded. No background probes run.

## Workflows

In **Tasks → Workflow**, choose a step, task and prerequisites. Choose integration sources in their merge order. Up to 24 steps are supported. To change the order, remove the last steps and add them back. Preview the specification versions, commits, local folders, models, reviewer settings, access and limits. **Start workflow** saves the plan. Use the buttons on ready steps to dispatch work individually. The dashboard only shows progress.

- The worker uses the saved execution settings for this task or the project defaults. A role change or a new approval invalidates the plan. Auto-review stays opt-in. A worker can finish while criteria still need checks. Commit changes yourself and prepare a fresh run for a new commit.
- **Run approved test** requires a local test or combined criterion with an explicit command. Read it before confirming. Commands have your system permissions. The worker and command launch limit counts top-level starts, including retries. Tool calls and automatic review rounds stay inside the existing task limits. A shared token ceiling serializes workers and requires a task cap within the remaining allowance. Missing usage stops further budgeted dispatch. A call already under way can exceed a limit.
- **Read result** checks the selected criterion, review, candidate tests or linked PR. A review step reads the recorded verdict without invoking a model. Refresh GitHub data in Pull Requests. Browser-only publication and unverified CI stay manual. Build and test candidates in Compatibility. A workflow decision records agreement for that run only. Commit, push, merge and formal acceptance use their own confirmations.
- Pause blocks new steps and asks workers to pause at a boundary. Running commands may finish. Stopping does not revert effects. Reopening after an interruption marks in-flight attempts unknown. Inspect the worktree, task history and external status before starting another run. You can recheck a missing result. Retrying a known failed command requires a fresh confirmation. Closing a run keeps its journal locally.

# Профили агентов

В **«Настройки → Команда → Профили агентов»** создайте помощника или импортируйте Markdown в UTF-8. Кнопка **«Проверить»** работает локально. **«Сохранить новую копию»** создаёт файл в личном каталоге `agents/` или в `.yuphy/agents/` проекта. Проектная копия может попасть в Git. При копировании поменяйте ID файла и заголовка вместе. Существующий файл не перезаписывается. Отредактируйте его в редакторе и перечитайте в форме.

Выберите локальную задачу, конкретную модель и одного исполнителя. Утвердите ТЗ и включите локальный предпросмотр во вкладке **«Исполнение»**. Откройте сохранённый профиль и подтвердите версию, если доверяете инструкциям. При изменении сравните новый текст с назначенным и подтвердите заново. Кнопка **«Вернуть ручные настройки»** снимает привязку. Она действует только в текущем предпросмотре. Состав команды, доступ в чате и настройки авторевью сохраняются.

| Пример | Назначение |
| --- | --- |
| [api-finder.md](examples/agents/api-finder.md) | Без заголовка имя берётся из первого заголовка H1 или имени файла. Помощник запрашивает только Read и Grep. |
| [java-developer.md](examples/agents/java-developer.md) | Исполнитель с подтверждениями. Утвердите навык исполнителя `spring-boot` и сверьте температуру подключения либо уберите эти поля из новой копии. |
| [java-reviewer.md](examples/agents/java-reviewer.md) | Образец для проверки в режиме чтения. Проверяется отдельно. Не заменяет исполнителя и не включает автоматическое ревью. |

## Формат v1

- UTF-8 с необязательным BOM, переносы LF или CRLF, до 64 КиБ на файл. Необязательный заголовок до 8 КиБ ограничивается двумя строками `---`. Текст обязателен.
- В заголовке укажите `schemaVersion: 1`, `id` по имени файла без расширения (`[a-z][a-z0-9-]{0,63}`), `name` (1–80 знаков) и `role` (`work`, `help`, `review`). До 240 знаков в необязательном `purpose`. Допустимы простые строки, числа и списки. Теги, ссылки YAML, включения, повторы и неизвестные поля блокируют профиль.
- `model: default` наследует выбранную модель. Иной ID должен совпадать. Необязательная `temperature` (0–2) должна совпасть с настройкой подключения. Положительное `maxSteps` может снизить лимит обращений. Значения `control` — auto, autonomous, assisted, guided и restricted. Несовместимый ручной выбор останавливает подготовку.
- В `skills` и `tools` используйте списки в скобках либо строки с отступом и дефисом. Пропуск tools в заголовке исключает прямые вызовы. Поддержаны Read, Grep и Glob. Исполнителю доступны Edit и Write с `edit: ask`, Bash и PowerShell с `terminal: ask`. По умолчанию действует deny. Для `delete_file` и `git_push` разрешено только deny. Предпросмотр инструменты не запускает.

**«Составить план»** использует утверждённый текст для исполнителя, выбранный критерий и ограниченный поиск. Подтверждайте Tools только для совместимого подключения. Сверьте предложенные сигнатуру, путь и строки. Для явного диапазона без объявления очистите поле символа. Совпадения текста и возможные тесты служат подсказками. Если важна схема, сначала добавьте её утверждённое описание. Оценка размера данных отделена от фактического расхода. Необязательная отметка для сравнения не содержит выдержек. После повторного открытия постройте план заново. Для привычного запуска снимите галочку предпросмотра.

## Точная правка

В чистом рабочем дереве локальной задачи выберите «Подготовка текста» и утверждённый критерий. Например, очистите поле символа, укажите `service/PageSize.java` и строку `4`. Нажмите **«Составить план → Точная правка → Подготовить запрос локально»**. Сверьте адресата и текст. По кнопке **«Отправить один раз»** провайдер может списать средства. В запрос входят материалы исполнителя, текст подтверждённого профиля и выбранный код. Инструменты и повторы отключены. Для локальной проверки выберите **«Вставить ответ»**, скопируйте обе строки с метками из этого запроса и поместите между ними полную замену с отступами. Например, вместо `return Math.min(size, 100);` укажите `return size <= 0 ? 20 : Math.min(size, 100);`. Не добавляйте Markdown и пояснения.

Для строгого JSON возьмите из запроса идентификаторы шага, файла и версии. Каждый `before` должен встретиться в выбранном блоке ровно один раз. Лимит составляет три отслеживаемых файла исходного кода и 200 удалённых и добавленных строк в сумме. Защищены тестовые файлы, точки входа, настройки сборки и распознанные объявления. Совместимость API и достаточность тестов проверьте вручную. При изменении задачи или кода составьте план заново. Запись может остановиться между файлами. Для отката нужны право записи, прежнее состояние Git и задачи и отдельное решение. IDE перед каждой заменой проверяет идентификаторы файлов и содержимое. Файловая система должна поддерживать атомарное перемещение из данных задачи в рабочее дерево.

## Проверка до коммита

В локальном плане выберите **«Проверить до коммита»**. Введите доверенную команду, например `java Checks.java {run}` для самодостаточного Java-файла, и ID выбранных тестов. Отметьте **«Исходный прогон до правки»** только на чистом дереве. Для сравнения сохраните тот же профиль и укажите путь к тому же исходнику. Каждый запуск требует нового просмотра и разрешения. Процесс с вашими правами может выйти в сеть или изменить другие файлы.

Для каждого выбранного ID доверенный скрипт должен напечатать одну строку с UUID из аргумента `{run}`. Например, после проверки в Java можно использовать `System.out.println("YUPHY_TEST " + args[0] + " PageSize " + (actual == 20 ? "PASS" : "FAIL expected=20 actual=" + actual));`. При сбое завершите процесс с ненулевым кодом. Пропущенный тест отмечайте `SKIP`. Для примера выберите `PageSize`. Можно указать от 1 до 16 ID через запятую. Допустимы буквы, цифры, точка, подчёркивание, двоеточие, решётка и дефис. Для сбоя можно передать ожидаемое и фактическое значения в виде десятичных целых чисел.

Можно запустить и обычную команду. По одному коду выхода выполнение теста подтвердить нельзя. ID защищает от случайного повтора старого отчёта. Достоверность строки зависит от доверия к скрипту. Не вводите секреты. Если нужна изоляция, выберите отдельную среду. Таймаут от 1 до 120 секунд. Укажите до 16 точных путей игнорируемых Git файлов вывода в `build/`, `target/` или `out/` (.class, .log, .txt, .xml). При небезопасных путях или превышении лимитов проверьте файлы вручную.

**«Сверить версию»** сравнивает выбранный запуск с текущими полями формы и файлами. В открытом редакторе хранятся до 20 запусков. При закрытии история исчезает. Коммит задачи и общий кандидат нужно проверить отдельно.

## Исправление по диагностике

1. В чистой локальной задаче выберите одного исполнителя с правами на запись и запуск. Составьте текстовый план для одной строки с указанием пути к исходнику. В разделе **«Проверить до коммита»** введите доверенную команду с `{run}` и ID тестов. Оставьте команду в форме.
2. В **«Точной правке»** оставьте JSON выключенным, отметьте **«Исправлять по диагностике»** и подготовьте запрос. Сверьте и подтвердите исходную команду. Успешная проверка завершит запуск. Для подтверждения падения теста нужны ненулевой код и полные события. Можно продолжить и при распознанной ошибке компиляции.
3. Разрешите одну отправку или вставьте ответ. Сверьте diff перед записью. После каждой правки снова подтвердите ту же команду. При новой подтверждённой ошибке нажмите **«Подготовить исправление»**. Сверьте текущую строку, цель, критерий и данные диагностики. Вывод команды останется на компьютере.
4. Остановить работу можно в любой момент, в том числе закрытием панели. Последняя сводка по задаче и критерию доступна в текущем сеансе IDE. Автопродолжения нет. Сравните всю задачу перед ручным коммитом. Откат вернёт только предыдущую версию, в которой ещё могла остаться ошибка.

В ручном режиме доступны одна первая правка, до двух исправлений, один повтор формата, до шести запросов или запусков CLI, пять команд и десять минут активной работы. CLI может выполнять внутренние запросы. Цена и токены иногда неизвестны. Действуют более строгие ограничения профиля и задачи. Перед записью резервируется таймаут команды. Повтор версии или симптома, смена скрипта, неполные события, нехватка времени или прав останавливают работу. После прерывания проверьте файлы. Успех команды не закрывает критерий и не запускает ревьюера.

Для ID модели с датой можно включить локальное сравнение и заново составить план. Учитываются только версии, подтверждённые провайдером. Два одинаковых сбоя в выборке из трёх–пяти сопоставимых задач ограничивают «Авто» уровнем «По шагам». После трёх последующих успехов подряд ограничение можно снять для нового плана. Сброс выборки сохраняет историю действий. Вставленные ответы и ошибки окружения исключены. Фоновых проб нет.

## Процессы

В разделе **«Задачи → Процесс»** выберите шаг, задачу и предшественников. Для интеграции укажите задачи в порядке объединения. В графе до 24 шагов. Чтобы поменять порядок, уберите последние шаги и добавьте их заново. На экране проверки сверьте версии ТЗ, коммиты, папки, модели, параметры ревью, права и лимиты. Кнопка **«Запустить процесс»** сохраняет план. Запускайте готовые шаги отдельно. Панель команды показывает ход работы.

- Исполнитель использует сохранённые параметры задачи или настройки проекта. При смене назначения или утверждении новой версии нужен новый план. Автоматическое ревью включается по желанию. Даже после завершения работы исполнителя могут остаться неподтверждённые критерии. Создайте коммит вручную и проверьте новую версию в новом запуске.
- **«Команда из ТЗ»** доступна для локального автотеста или составного критерия с явной командой. Прочитайте её перед подтверждением. Команда работает с правами пользователя. Лимит запусков учитывает старты исполнителя и команды, включая повторы. Вызовы инструментов и раунды ревью подчиняются ограничениям задачи. При общем лимите токенов исполнители работают по одному, а лимит задачи должен укладываться в остаток. Неизвестный расход останавливает новые запуски с лимитом. Уже начатый запрос может превысить бюджет.
- **«Сверить результат»** проверяет критерий, сохранённое ревью, проверки кандидата или связанный PR. Чтение ревью не вызывает модель. Обновите сведения GitHub в Pull Requests. При работе через браузер публикацию и недоступные сведения CI проверяйте вручную. Кандидата собирайте и проверяйте в разделе совместимости. Решение действует только внутри процесса. Коммит, отправку, слияние и формальную приёмку подтверждают отдельно.
- Пауза запрещает новые шаги и просит исполнителей остановиться на границе операции. Команда может завершиться. Остановка сохраняет сделанные изменения. После перезапуска исход незавершённых действий неизвестен. Перед новым запуском проверьте рабочую папку, историю и внешний результат. Если сведения недоступны, повторите чтение. Повтор команды с известной ошибкой требует нового подтверждения. Журнал закрытого процесса остаётся на компьютере.
