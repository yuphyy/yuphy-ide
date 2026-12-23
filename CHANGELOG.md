# Changes

The section of a version becomes the description of its release.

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

Coming from Digital Agent? [Your chats and settings stay](https://github.com/yuphyy/yuphy-ide/blob/main/INSTALL.md#coming-from-digital-agent) · Пришли с «Цифрового агента»? [Чаты и настройки остаются](https://github.com/yuphyy/yuphy-ide/blob/main/INSTALL.ru.md#переход-с-цифрового-агента)
