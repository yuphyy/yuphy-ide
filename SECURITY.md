# Security in yuphy IDE

[По-русски](#безопасность-в-yuphy-ide)

## Report a problem privately

Use **Security → Report a vulnerability** in this repository if the option is available. Otherwise ask the maintainer for a private channel in an issue with only the words “Private security contact requested”. Keep details out of public issues, pull requests, chat and feedback forms.

In private, include the version or commit, OS, provider type, access mode, expected and observed behavior, and the smallest example using invented data. Remove credentials, personal information, private addresses and paths. If a credential was exposed, revoke it with the provider and check its use. Deleting a message does not revoke a credential.

## Before running a project

- Start unfamiliar work in read-only mode. Inspect a command, its directory and the scripts it calls before approving it. A test or build can execute project code.
- Agent shell commands and local project checks receive selected system, path, locale and toolchain variables. If a command needs a custom variable, run it yourself in a trusted environment. The interactive terminal, Git, MCP servers and provider CLIs use their own launch paths.
- Worktrees separate Git changes. A shell still runs with your OS account's access to files, configuration and the network. Environment filtering cannot prevent access to those resources. Use a restricted account or an isolated environment for untrusted code.
- Review the recipient and content before sharing a specification, diff, attachment or project. Masking catches known patterns and cannot identify every private value. Never paste credentials in prompts, commands, URLs or reports.

## MCP and task boundaries

Opening a manually configured server in a regular chat may launch a local program or send HTTP requests to discover tools, even under Read or Edit. A server's read-only label filters the list in Read. It cannot enforce what that program does. Review the server and its configuration before enabling it. Declining a call stops its arguments from being sent, but discovery may already have occurred.

Task worktrees and tool-free analysis block MCP before discovery, including checks from settings. Full access cannot lift that restriction. Reading selected material grants no permission to send it. See the [access matrix](docs/context/security.md#mcp-и-границы-действий) for the limits of these checks.

## Check a download

Use the release published by this repository. Compare the SHA-256 of your file with the entry for that exact filename in `SHA256SUMS` for the same version. For example, on Windows run `Get-FileHash .\yuphy.exe -Algorithm SHA256` in PowerShell. On Linux use `sha256sum` and on macOS use `shasum -a 256` followed by the filename.

If the digest differs or the source is uncertain, stop. These checksums detect damaged or mismatched files. Anyone able to replace both the file and the list could change both. The builds are unsigned. Follow your organization's software policy.

---

# Безопасность в yuphy IDE

[English](#security-in-yuphy-ide)

## Как сообщить о проблеме

Если доступна кнопка **Security → Report a vulnerability** в этом репозитории, отправьте приватный отчёт через неё. Иначе запросите у владельца закрытый канал в issue с единственной фразой «Нужен приватный контакт по безопасности». Не публикуйте подробности в открытых issue, PR, чате или форме обратной связи.

По закрытому каналу укажите версию или коммит, ОС, тип провайдера, режим доступа, ожидаемое и фактическое поведение. Приведите минимальный пример с вымышленными данными. Уберите ключи, личные данные, внутренние адреса и пути. Если ключ раскрылся, отзовите его у провайдера и проверьте историю использования. Удаление сообщения не отзывает ключ.

## Перед запуском проекта

- Начните знакомство с проектом в режиме чтения. Перед подтверждением проверьте команду, рабочую папку и вызываемые скрипты. Сборка и тесты могут выполнять код проекта.
- Команды агента и локальные проверки получают ограниченный набор переменных системы, путей, локали и инструментов сборки. Если нужна нестандартная переменная, запустите команду самостоятельно в доверенной среде. Для терминала, Git, серверов MCP и CLI провайдеров действуют отдельные правила запуска.
- Рабочие деревья Git разделяют изменения в файлах. Оболочка сохраняет права вашей учётной записи на доступ к файлам, настройкам и сети. Фильтрация переменных не ограничивает эти права. Для недоверенного кода используйте изолированную среду или отдельную учётную запись с минимумом прав.
- Перед передачей ТЗ, изменений, вложений или проекта проверьте получателя и содержимое. Фильтры распознают известные форматы секретов и могут пропустить другие данные. Не вставляйте ключи в запросы, команды, адреса и отчёты.

## MCP и рабочие деревья

В обычном чате IDE может запустить настроенную программу или обратиться к HTTP-серверу за списком инструментов даже в режимах чтения и редактирования. Метка «только чтение» фильтрует список в режиме чтения. Реальные действия сервера она не ограничивает. Проверьте программу и её настройки перед подключением. Отказ от вызова останавливает отправку его аргументов. Обмен при подключении к этому моменту мог уже состояться.

В рабочем дереве задачи и при анализе без инструментов IDE блокирует MCP до подключения, включая проверку из настроек. Полный доступ этого не меняет. Чтение выбранного материала не даёт права его передавать. Подробности в [матрице прав](docs/context/security.md#mcp-и-границы-действий).

## Как проверить загрузку

Скачивайте программу со страницы релиза этого репозитория. Найдите в `SHA256SUMS` того же выпуска строку с точным именем файла. Сравните её с результатом `Get-FileHash .\yuphy.exe -Algorithm SHA256` в PowerShell. На Linux укажите имя файла после `sha256sum`, на macOS — после `shasum -a 256`.

При несовпадении или сомнительном источнике не запускайте файл. Контрольная сумма выявляет повреждение или подмену отдельного файла. Тот, кто может заменить и файл, и список сумм, сможет изменить оба. Сборки без цифровой подписи. Соблюдайте правила установки программ в вашей организации.
