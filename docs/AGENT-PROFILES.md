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
