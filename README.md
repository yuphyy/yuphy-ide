<img src="icons/icon.png" width="96" alt="">

# yuphy IDE

A coding agent for your computer: it reads, changes and runs the code of your project with the model **you** choose. Any OpenAI-compatible provider works: Z.ai (GLM), DeepSeek, OpenAI, OpenRouter, Yandex AI Studio, Ollama and LM Studio on your own machine. Free, without ads and accounts. Requests go only to the provider you have set up, and to your bb server if you connect one.

Made by people for people. powered by Abibulla Akimov

Earlier it was called Digital Agent. Your chats and settings stay: [how to move](INSTALL.md#coming-from-digital-agent).

[По-русски](#по-русски)

![A change of the agent next to its answer](docs/window.png)

## Start

All the ways step by step, updating, removing and problems: [INSTALL.md](INSTALL.md).

### Windows

Take `yuphy.exe` from [the latest release](https://github.com/yuphyy/yuphy-ide/releases/latest) and double-click it. It is the whole program in one file, nothing to install. The file is not signed, so Windows may show a warning: “More info” → “Run anyway”.

### macOS, Linux and Windows with Node.js

```
npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.0.0/yuphy-ide-1.0.0.tgz
yuphy .
```

`yuphy .` opens the current folder as a project, `yuphy` just opens the program. The first start downloads the ready program from the release and checks it. Where there is none (macOS on Intel, arm64 Linux and Windows), it is built on your computer: several minutes, once.

### From the sources

One script builds the program on your computer. The first start takes several minutes and needs the Internet; the next ones open the program at once.

| System | What to do |
|---|---|
| Windows 10, 11 | Double-click `start.bat` |
| macOS 12+ | In Terminal: `bash start.sh` |
| Linux | In a terminal: `./start.sh` |

You do not need to install anything beforehand. If there is no Java from 21 to 25, the script downloads Eclipse Temurin 21 into the `.jdk` folder next to it; your system is not touched. Take about 1.5 GB of free space.

| Option | What it does |
|---|---|
| a folder | opens it as a project |
| `--rebuild` | builds the program again (after an update this happens by itself) |
| `--exe` | Windows: makes `yuphy.exe` |
| `--installer` | macOS and Linux: makes a `.dmg` or a `.deb` |
| `--run` | runs from the sources without packaging |

**One exe.** Double-click `make-exe.bat` on Windows: `yuphy.exe` appears next to it, with its own Java inside. The first start takes a little longer, while it unpacks itself into `%LOCALAPPDATA%\yuphy`.

Click the gear at the bottom left to open Settings (`Ctrl+,` or `⌘,` on macOS). In Models, choose the provider, enter the key and the model, and press “Check the connection”.

## What it can do

- **Chat and Code.** The switch at the top left. “Chat” is for ordinary questions, texts, translations and ideas: no project is needed, the model sees only the files you attach and runs no commands. “Code” works with a project.
- **Several models.** Add as many providers as you like in Settings → Models, each with its own address, key and model, and choose one under the text of a chat. The choice can be changed in the middle of a conversation. Any of them, an agent of bb too, can be the main one: new chats begin with it. Choose it at the top of Settings → Models, or press “Make it the main one” in the list under the text. Messages for commits are written by the main one or by another one from Settings → Commits.
- **bb on a server.** If your team has a [bb](https://github.com/get-bb/bb) server, its agent stands among your models: the same project, the same chat. See [below](#bb-on-a-server).
- **A team of agents.** One model leads and accepts the work, another one does it. See [below](#a-team-of-agents).
- **Memory of the project.** After its work an agent may propose what to remember for other tasks. See [below](#memory-of-the-project).
- **Documents.** Reads, makes and changes `.docx`, `.xlsx` and `.pptx`, no Office needed. A change keeps the look of the document. Reads and makes PDF, joins and splits its pages, fills in forms. Works both in “Chat” and in “Code”: just ask, for example, “make a Word report from this table”.
- **Work with the project.** The agent searches, reads and edits files, runs commands, keeps a plan. Several chats can work at the same time.
- **Access.** Use the menu under the message box to set permissions for this chat. In Code, the agent asks before each command by default. You can also choose “Read only”, “Edits, no commands” or “Full access”. In Chat, a regular model can read or work with chat files only. Changes apply to the next message. Choose “Use settings” to return to the default. New chats start with the default.
- **Changes side by side.** Every edited file can be compared, accepted or reverted.
- **Commit.** The list of changes, a message by the template of your team (`[{task}] {message}`), a check for secrets, conflict marks and debugging leftovers.
- **Branches.** Press the name of the branch at the top, or Ctrl+B: find, switch, create, update, push, merge, rename, delete. See [below](#branches).
- **Git Flow.** The icon with branches on the left: a picture of all the branches, and the way of a change step by step. See [below](#git-flow).
- **Agents at work.** The robot at the bottom left, or Ctrl+G: who does what now, as a living picture.
- **Terminal.** Runs commands in the folder of the project and shows what the agent runs. It is not a full terminal: programs that ask questions or draw on the whole screen will not work in it.
- **Skills** from ZIP archives (`SKILL.md`) and **MCP servers** (local and HTTP).
- **Commands** in the chat: `/plan`, `/review`, `/fix`, `/test`, `/commit`, `/branch`, `/pr`, `/why`, `/conflicts`, `/init`, `/mcp`, `/compact`.
- **English and Russian**, dark and light themes.

| Keys (on macOS ⌘ instead of Ctrl) | |
|---|---|
| Enter / Shift+Enter | send / new line |
| `@`, `/` | add a file, choose a command |
| Ctrl+P | files, chats, commands |
| Ctrl+N, Ctrl+O | new chat, open a folder |
| Ctrl+1, Ctrl+2 | Chat, Code |
| Ctrl+B | branches |
| Ctrl+G | agents at work |
| Ctrl+J, Ctrl+W | terminal, close the tab |
| Esc | stop the agent |

### A team of agents

Works only in “Code” and is off until you turn it on in Settings → Team. There you add agents and give each a name, a model from your list or an agent of bb, and its own instructions, like an `AGENTS.md` for it alone. There are three kinds:

- **Writes code**: changes files and runs commands.
- **Checks**: accepts the work or returns it for corrections, changes nothing. The program calls it by itself after every hand-over.
- **Searches**: looks around the project and answers. A cheap fast model is enough.

The model of the chat leads: it sets the tasks and gives the work to the agents, with conditions of acceptance. Itself it only answers questions and corrects a line or two. The task goes from one agent to another through `.digital-agent/<task>/CONTEXT.md` in the project: the task, the conditions, and for every round the report, the list of changed files and commands, and the remarks. The program writes the facts itself, so it is easy to see when a report says that tests passed and nobody ran them. You may edit the part above the rounds, and a new chat can go on with an unfinished task.

- The agents have no more rights than the chat: their commands wait for your permission too.
- Only one agent works at a time.
- A team takes more tokens than one model. It pays off on large tasks and when the model that writes code is much cheaper. For a small task choose “Alone” under the text of the chat.
- `.digital-agent` has its own `.gitignore`, so git does not see these files. To share them with your team, remove that `.gitignore`.

**The picture (Ctrl+G).** The agent of the chat stands first, behind it those it has given tasks to, and then those who check. Dots run where the work goes now: forward with a task, back when it was returned. Press an agent to see its steps and its answer. “By time” shows who worked when. Helpers of the agent of bb appear there too, if bb tells about them.

**With bb.** Models of your providers and agents of bb stand in one list, so any place in the team can go to any of them:

- *A model leads, an agent of bb writes.* It works on a copy of the project, the changes come back, and the one who checks sees them. A returned task goes on in the same conversation of bb.
- *A model writes, an agent of bb checks.* A mistake is caught more often by another model than by the one that made it, and it takes less of the limits of bb.
- *An agent of bb leads.* Choose it under the text of the chat and leave “Team” on. It writes a task as a block, the program does it with your agents and gives back the outcome. “The model of the chat” then means this agent of bb.
- Commands and questions of an agent of bb come into the chat with its name. The program must stay open while a team works: it carries the work from one to another.

### Branches

One field finds a branch and names a new one: type `SHOP-7 card payment`, and by the template of your team (Settings → Commits) it becomes `feature/SHOP-7-card-payment`. Arrows and Enter work too.

- **Uncommitted changes in the way.** The program asks: take them along, or leave them on this branch and return them later with one button.
- **Update** takes new commits from the server. If both sides have commits, you choose between a merge and a rebase, unless your git settings already say which one.
- **Push** first shows which commits will go. A branch always goes under its own name, there is no force push.
- **Conflicts.** The agent can resolve them, or you can cancel everything and return to what it was.
- **Delete** removes only your local branch and warns when no other branch has its commits. It can be brought back until you close the program.
- A chat remembers its branch: when the project is on another one, the chat says so and can take you back. The branch cannot be changed while the agent is working with the files.
- To sign in to a server, the program uses what git already knows. If git asks for a password, run `git fetch` once in an ordinary terminal.

Git 2.23 or newer is needed, 2.27 or newer is better.

### Git Flow

The tab has two parts. At the top is the way of your branch: branch → commits → server → develop, with a button for the next step. Below is the picture of all the branches; press a commit to see its words and files.

- **Begin** a feature, a fix, a release or a hotfix: the program takes fresh commits from the server and makes a branch from the right place. The next version is suggested by the last tag.
- **Finish** shows the whole plan first. A feature goes to `develop`; a release goes to `main`, gets a tag and returns to `develop`; a hotfix goes to `main` and `develop`, or to the release that is being prepared.
- **Merge or pull request**: merge here, or push the branch and open the page of GitHub, GitLab, Bitbucket or Gitea.
- **Nothing goes to the server by itself.** After the merge the program asks, and names what will be pushed.
- **A conflict in the middle** is no trouble: resolve it, press “Finish”, then “Go on”, and the program continues from that place.
- The names of branches are taken from the settings of `git flow`, if your team has them. Without `develop` everything goes from `main` and back; “Turn Git Flow on” makes that branch.

### bb on a server

bb is an IDE for agents that stands on a server. The program talks to it through its own command `bb`, so the rights and limits of bb stay in force. Choose it under the text of a chat, where the models are, and change it back at any moment.

- **The same project.** Before a question the files you have open go to a private folder on the server (`~/.yuphy`), after the answer the changes come right into your files, with “Accept” and “Revert”. Only what has changed travels. The program asks once for every project.
- **What stays with you**: everything from `.gitignore`, files that look like secrets (`.env`, keys), files over 20 MB and the history of git. Nothing is sent to your git server.
- **The same chat.** Models and bb may take turns: each is told what the others have said and changed.
- **Agents and models of bb.** The list under the text shows everything the server offers: Codex, Claude Code and others with their models and levels of thinking. Another model goes on with the same task; another agent begins its own and is told what has been said. The list is read again once an hour or with “Read the models of bb again”.
- **Branches and commits.** Ask the agent for a branch or a commit, and the program makes the same ones in your repository: with your name and your hooks, and without the changes the agent did not commit. A branch that already exists here is left alone.
- **You both change one file**: different places are joined; the same lines stay yours until you choose the version.
- **“Chat” works too**: attached files go to the agent, files it makes come to you.
- When bb works on the open project, it uses the same Access menu as other models. In Chat or with a project of its own, bb offers its own modes for approving commands. Your choice is saved for that server in this chat. It does not change access to the open project.
- The work does not depend on this program: close it or lose the connection, and the chat will catch up later.
- The commands `/plan`, `/review`, `/fix`, `/test`, `/init` and your skills work; what needs the history of git (`/commit`, `/pr`, `/why`, `/conflicts`) is left to a model.

**Usage of providers.** When bb answers, the line at the bottom of the window shows its limits, for example “5 hours 42% · A week 18%”. Press it for the whole picture: every provider, plan and limit, and when it starts anew. These are the numbers of the card “Provider usage” of bb itself.

**Without a copy, right on your computer.** The agent can also work in the very folder of the project, with your programs and your git. Add your computer to bb: in bb open Settings → Machines → Add machine and run the command from there on your computer (it needs Node.js; Claude Code or Codex must be installed and signed in). Then in the program press “Check the connection” and choose this computer under “Computer”. From then on the server of bb can run commands on your computer, so do this only with a server you trust. If bb itself runs on your computer, the agent works in the folder anyway.

**With a project of bb.** In the settings of the server, “What it works with”, bb can work with a project of its own instead: with the code from the git server and in its own branch. Then “Take into a branch” brings everything to your computer. This suits very large projects.

Connecting, Settings → bb servers:

1. **Over SSH**, the best way. Enter what you write after `ssh`: `dev@bb.example.com`. In a terminal `ssh dev@bb.example.com` must enter without questions, so you need a key: `ssh-keygen -t ed25519`, then give `~/.ssh/id_ed25519.pub` to the owner of the server. Enter once by hand to confirm the fingerprint of the server. The program does not know or ask passwords.
2. **By its address**, when there is no SSH. Install bb on your computer, the program works through it: `npm install -g bb-app`. Enter the address you open in a browser and sign in with a code.
   - `https://….getbb.app`: open it in a browser → Settings → Mobile → Add mobile device and copy the code. Or run `bb connect machine-code` on the server. The code from the page of getbb.app (“Re-pair”) is for the server itself and does not fit. The program will stand among your devices there, and you can revoke it.
   - any other address: the owner of the server runs `bb access pair` and gives you the code.

Press “Check the connection”: the program shows the version of bb, its projects and agents. Signing in to the page of bb with GitHub works only in a browser; a program needs a code.

Do not open the port of bb to the Internet for this: without a required sign-in anyone could run commands on the server. If several people share the server, ask its owner first. Checked with bb 0.52.

### Memory of the project

All agents read the `AGENTS.md` of a project before every task. When the work has shown something that will be of use later (how to run the tests with a database, why a decision was made, a trap), the agent proposes to write it there. The proposal stands under the answer: untick what is not needed and press “Write down”. Nothing gets into the file without you, because it is an instruction for every agent.

- Notes go into the section “Project memory”. You may edit it by hand like the rest of the file.
- An agent may also propose to remove a note that is no longer true.
- In a team the developer and the reviewer propose too, but only from work that was accepted.
- If a project has only `CLAUDE.md`, the notes go there.
- `/init` writes the first `AGENTS.md` for a project. The proposals can be turned off in Settings → Agent.

### Documents: what does not work

- The text inside a finished PDF cannot be changed. The agent can make a new PDF from its text.
- Text on scanned pages and pictures inside documents is not recognized.
- The old formats `.doc`, `.xls` and `.ppt` do not open: save the file as `.docx`, `.xlsx` or `.pptx` first.
- New charts and pivot tables are not made. The ones already in a file stay there when it is changed.
- Files with macros (`.docm`, `.xlsm`, `.pptm`) can only be read.

## Where things are kept

`~/.yuphy` (`~/.digital-agent` if you came from Digital Agent): settings, chats, skills. Keys and MCP settings are in the protected storage of the system: Keychain on macOS, encryption for your account on Windows, Secret Service on Linux (`secret-tool`, package `libsecret-tools`). If it does not answer, the key goes to a file only you can read, and the program says so.

## If something goes wrong

**Proxy.** Add to `~/.gradle/gradle.properties` (on Windows `%USERPROFILE%\.gradle\gradle.properties`):

```
systemProp.https.proxyHost=proxy.example.com
systemProp.https.proxyPort=8080
```

**The build cannot reach the network.** It needs `services.gradle.org`, `plugins.gradle.org`, `repo.maven.apache.org`, `dl.google.com`, and `api.adoptium.net` with `github.com` for Java.

**The path has letters that are not Latin** and the build fails: move the folder, for example, to `C:\yuphy`.

**The window does not open.** Look at `~/.yuphy/log.txt`. On an old video card or in a virtual machine set the variable `SKIKO_RENDER_API=SOFTWARE`.

## For developers

The engine is Java 21 (`src/main/java/yuphy/engine`), the program is Kotlin and Compose Desktop (`src/main/kotlin/yuphy/desktop`) in layers: `domain`, `application`, `infrastructure`, `ui`. What goes where and how to add a tool, a provider or a page of settings is in [ARCHITECTURE.md](ARCHITECTURE.md). Before a change read the rules in [AGENTS.md](AGENTS.md) and the reasons behind them in [CONTEXT.md](CONTEXT.md), both in Russian: agents read them too, and the tests hold what a program can check.

```
./gradlew selfTest     # all the tests against a fake provider, no key needed
./gradlew desktopTest  # only the program, engineTest is only the engine
npm install && npm run format  # lays out the sources, format:check only looks
./gradlew run
```

`.github/workflows/build.yml` builds the program on all three systems and checks that its window opens.

**A release.** Change the version in `package.json` and in the texts, describe it in [CHANGELOG.md](CHANGELOG.md), commit and push the tag `v<version>`. GitHub builds the program for all the systems, checks that its window opens and publishes the release with that description.

## License

yuphy IDE is free software under the [GNU General Public License, version 3](LICENSE): use it, study it, change it and share it. Whoever shares a changed version shares its source code too, under the same license. There is no warranty.

Copyright © 2026 Abibulla Akimov. What others have made is listed in [THIRD-PARTY.md](THIRD-PARTY.md).

---

## По-русски

Агент для работы с кодом: читает, меняет и запускает код вашего проекта на той модели, которую выбрали **вы**. Подходит любой OpenAI-совместимый провайдер: Z.ai (GLM), DeepSeek, OpenAI, OpenRouter, Yandex AI Studio, Ollama и LM Studio на своём компьютере. Бесплатно, без рекламы и регистрации. Запросы уходят только к провайдеру, которого вы настроили, и на ваш сервер bb, если вы его подключите.

Раньше программа называлась «Цифровой агент». Чаты и настройки остаются: [как перейти](INSTALL.ru.md#переход-с-цифрового-агента).

![Git Flow рядом с чатом, светлая тема](docs/window.ru.png)

### Запуск

Все способы по шагам, обновление, удаление и решение проблем: [INSTALL.ru.md](INSTALL.ru.md).

**Windows.** Скачайте `yuphy.exe` из [последнего выпуска](https://github.com/yuphyy/yuphy-ide/releases/latest) и дважды щёлкните. Это вся программа в одном файле, ставить ничего не нужно. Подписи у файла нет, поэтому Windows может предупредить: «Подробнее» → «Выполнить в любом случае».

**macOS, Linux и Windows с Node.js:**

```
npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.0.0/yuphy-ide-1.0.0.tgz
yuphy .
```

`yuphy .` открывает текущую папку как проект, `yuphy` просто открывает программу. Первый запуск скачивает готовую программу из выпуска и проверяет её. Где готовой нет (macOS на Intel, Linux и Windows на arm64), она соберётся на вашем компьютере: несколько минут, один раз.

**Из исходников.** Программу собирает на вашем компьютере один скрипт. Первый запуск занимает несколько минут и требует интернета, следующие открывают программу сразу.

| Система | Что сделать |
|---|---|
| Windows 10, 11 | Двойной щелчок по `start.bat` |
| macOS 12+ | В Терминале: `bash start.sh` |
| Linux | В терминале: `./start.sh` |

Заранее ничего ставить не нужно. Если Java версий 21–25 нет, скрипт скачает Eclipse Temurin 21 в папку `.jdk` рядом с собой, система не меняется. Свободного места нужно около 1,5 ГБ.

| Параметр | Что делает |
|---|---|
| папка | открывает её как проект |
| `--rebuild` | собирает программу заново (после обновления это происходит само) |
| `--exe` | Windows: делает `yuphy.exe` |
| `--installer` | macOS и Linux: делает `.dmg` или `.deb` |
| `--run` | запускает из исходников без упаковки |

**Один exe.** В Windows дважды щёлкните `make-exe.bat`: рядом появится `yuphy.exe` со своей Java внутри. Первый запуск чуть дольше: файл распаковывает себя в `%LOCALAPPDATA%\yuphy`.

Программа открывается на английском. Русский включается кнопкой **EN** справа вверху. Нажмите шестерёнку слева внизу, чтобы открыть настройки (`Ctrl+,` или `⌘,` на macOS). В разделе «Модели» выберите провайдера, введите ключ и модель и нажмите «Проверить подключение».

### Что умеет

- **Чат и Код.** Переключатель слева вверху. «Чат» для обычных вопросов, текстов, переводов и идей: проект не нужен, модель видит только прикреплённые файлы и не запускает команд. «Код» работает с проектом.
- **Несколько моделей.** Добавьте в «Настройки → Модели» сколько угодно провайдеров, у каждого свой адрес, ключ и модель, и выбирайте нужную под полем ввода. Менять её можно и посреди разговора. Основной может быть любая, и агент bb тоже: с неё начинаются новые чаты. Выберите её вверху страницы «Настройки → Модели» или нажмите «Сделать основной» в списке под полем ввода. Сообщения коммитов пишет основная или та, которую вы выберете в «Настройки → Коммиты».
- **bb на сервере.** Если у команды есть сервер [bb](https://github.com/get-bb/bb), его агент встаёт в ряд с вашими моделями: тот же проект, тот же чат. Подробнее [ниже](#bb-на-сервере).
- **Команда агентов.** Одна модель ведёт задачу и принимает работу, другая её делает. Подробнее [ниже](#команда-агентов).
- **Память проекта.** После работы агент может предложить, что запомнить для других задач. Подробнее [ниже](#память-проекта).
- **Документы.** Читает, создаёт и правит `.docx`, `.xlsx` и `.pptx`, Office для этого не нужен. При правке оформление документа сохраняется. PDF читает и создаёт, соединяет и делит по страницам, заполняет в нём формы. Работает и в «Чате», и в «Коде»: просто попросите, например, «сделай отчёт в Word по этой таблице».
- **Работа с проектом.** Агент ищет, читает и правит файлы, запускает команды, ведёт план. Несколько чатов могут работать одновременно.
- **Доступ.** В меню под полем ввода выберите, что разрешено агенту в этом диалоге. В «Коде» по умолчанию агент спрашивает перед каждой командой. Ещё есть «Только чтение», «Правки без команд» и «Полный доступ». В «Чате» у обычной модели на выбор «Только чтение» и «Файлы чата». Выбор действует со следующего сообщения. Пункт «Как в настройках» возвращает общий режим. С него начинается каждый новый диалог.
- **Изменения рядом.** Каждый изменённый файл можно сравнить, принять или откатить.
- **Коммит.** Список изменений, сообщение по шаблону команды (`[{task}] {message}`), проверка на секреты, метки конфликтов и отладку.
- **Ветки.** Нажмите на имя ветки вверху или Ctrl+B: найти, перейти, создать, обновить, отправить, влить, переименовать, удалить. Подробнее [ниже](#ветки).
- **Git Flow.** Значок с ветками слева: схема всех веток и путь правки по шагам. Подробнее [ниже](#git-flow-1).
- **Работа агентов.** Робот внизу слева или Ctrl+G: кто чем занят прямо сейчас, живой схемой.
- **Терминал.** Запускает команды в папке проекта и показывает, что запускает агент. Это не полноценный терминал: программы, которые задают вопросы или рисуют на весь экран, в нём не работают.
- **Навыки** из ZIP-архивов (`SKILL.md`) и **MCP-серверы** (локальные и HTTP).
- **Команды** в чате: `/plan`, `/review`, `/fix`, `/test`, `/commit`, `/branch`, `/pr`, `/why`, `/conflicts`, `/init`, `/mcp`, `/compact`.

### Команда агентов

Работает только в режиме «Код» и выключена, пока вы не включите её в «Настройки → Команда». Там добавляют агентов и дают каждому имя, модель из вашего списка или агента bb и собственные указания, как `AGENTS.md` для него одного. Агенты бывают трёх видов:

- **Пишет код**: меняет файлы и запускает команды.
- **Проверяет**: принимает работу или возвращает на доработку, сам ничего не меняет. Программа зовёт его сама после каждой сдачи.
- **Ищет**: смотрит проект и отвечает на вопросы. Хватит дешёвой быстрой модели.

Главная – модель чата: она ставит задачи и раздаёт работу агентам вместе с условиями приёмки. Сама только отвечает на вопросы и правит строчку-другую. Задача переходит от агента к агенту через `.digital-agent/<задача>/CONTEXT.md` в папке проекта: там сама задача, условия и по каждому кругу отчёт, список изменённых файлов и команд, замечания. Факты записывает программа, поэтому сразу видно, если в отчёте тесты прошли, а на деле их никто не запускал. Часть до кругов можно править, а незаконченную задачу можно продолжить в новом чате.

- Прав у агентов не больше, чем у чата: их команды тоже ждут вашего разрешения.
- Одновременно работает только один агент.
- Команда тратит больше токенов, чем одна модель. Она окупается на крупных задачах и когда модель, которая пишет код, заметно дешевле. Для мелочи выберите под полем ввода «Без команды».
- В `.digital-agent` лежит свой `.gitignore`, поэтому git эти файлы не видит. Чтобы делиться ими с командой, удалите этот `.gitignore`.

**Схема (Ctrl+G).** Первым стоит агент чата, за ним те, кому он дал поручения, потом те, кто проверяет. Точки бегут туда, куда сейчас идёт работа: вперёд с поручением, назад, если её вернули. Нажмите на агента, чтобы увидеть его шаги и ответ. «По времени» показывает, кто когда работал. Помощники агента bb тоже появляются там, если bb о них рассказывает.

**Вместе с bb.** Модели ваших провайдеров и агенты bb стоят в одном списке, поэтому на любое место в команде можно поставить любого:

- *Модель главная, агент bb пишет код.* Он работает на копии проекта, правки возвращаются, и проверяющий их видит. Возвращённая задача продолжается в том же разговоре bb.
- *Модель пишет код, агент bb проверяет.* Ошибку чаще ловит другая модель, а не та, что её сделала, и лимитов bb уходит меньше.
- *Агент bb главный.* Выберите его под полем ввода и оставьте «С командой». Поручение он пишет блоком в ответе, программа выполняет его вашими агентами и возвращает итог. «Модель чата» тогда означает этого агента bb.
- Команды и вопросы агента bb приходят в чат с его именем. Пока работает команда, программу закрывать нельзя: она передаёт работу от одного к другому.

### Ветки

Одно поле и ищет ветку, и называет новую: введите `SHOP-7 оплата картой`, и по шаблону команды («Настройки → Коммиты») получится `feature/SHOP-7-oplata-kartoy`. Стрелки и Enter тоже работают.

- **Мешают незакоммиченные правки.** Программа спросит: взять их с собой или оставить в этой ветке и потом вернуть одной кнопкой.
- **«Обновить»** забирает новые коммиты с сервера. Если коммиты есть с обеих сторон, вы выбираете слияние или перенос (rebase), если это уже не задано в настройках git.
- **«Отправить»** сначала показывает, какие коммиты уйдут. Ветка всегда уходит под своим именем, принудительной отправки (force push) нет.
- **Конфликты** может разобрать агент, или отмените всё и вернитесь к тому, что было.
- **«Удалить»** убирает только вашу локальную ветку и предупреждает, если её коммитов нет в других ветках. Вернуть её можно, пока программа открыта.
- Чат помнит свою ветку: если проект в другой, чат скажет об этом и вернёт вас обратно. Пока агент работает с файлами, ветку сменить нельзя.
- Для входа на сервер программа использует то, что уже знает git. Если git просит пароль, один раз выполните `git fetch` в обычном терминале.

Нужен git 2.23 или новее, лучше от 2.27.

### Git Flow

Во вкладке две части. Вверху путь вашей ветки: ветка → коммиты → сервер → develop, с кнопкой для следующего шага. Ниже схема всех веток, по щелчку на коммите видны его описание и файлы.

- **Начать** функцию, исправление, релиз или хотфикс: программа возьмёт свежие коммиты с сервера и создаст ветку от нужного места. Следующую версию предложит по последней метке.
- **Завершить** сначала показывает весь план. Функция идёт в `develop`; релиз идёт в `main`, получает метку и возвращается в `develop`; хотфикс идёт в `main` и `develop` или в релиз, который готовится.
- **Слияние или pull request**: влить здесь или отправить ветку и открыть страницу GitHub, GitLab, Bitbucket или Gitea.
- **Само на сервер ничего не уходит.** После слияния программа спросит и назовёт, что именно отправит.
- **Конфликт посередине** не страшен: разрешите его, нажмите «Завершить», потом «Продолжить», и программа пойдёт с того же места.
- Имена веток берутся из настроек `git flow`, если они есть у команды. Без `develop` всё идёт от `main` и обратно, а «Включить Git Flow» создаёт эту ветку.

### bb на сервере

bb – это IDE для агентов, которая стоит на сервере. Программа говорит с ней через её же команду `bb`, поэтому права и ограничения bb остаются в силе. Выбирается bb под полем ввода, там же, где модели, и в любой момент меняется обратно.

- **Тот же проект.** Перед вопросом открытые у вас файлы уходят в закрытую папку на сервере (`~/.yuphy`), после ответа правки приходят прямо в ваши файлы, с кнопками «Принять» и «Откатить». Передаётся только то, что изменилось. Программа спрашивает один раз на проект.
- **Что остаётся у вас**: всё из `.gitignore`, файлы, похожие на секреты (`.env`, ключи), файлы больше 20 МБ и история git. На ваш сервер git ничего не отправляется.
- **Тот же чат.** Модели и bb могут отвечать по очереди: каждому рассказывают, что сказали и поменяли другие.
- **Агенты и модели bb.** Список под полем ввода показывает всё, что есть на сервере: Codex, Claude Code и других, с их моделями и уровнями размышления. Другая модель продолжает ту же задачу, а другой агент начинает свою и узнаёт, о чём шла речь. Список перечитывается раз в час или по «Обновить модели bb».
- **Ветки и коммиты.** Попросите агента создать ветку или сделать коммит, и программа повторит то же самое в вашем репозитории: от вашего имени, с вашими хуками и без правок, которые агент не закоммитил. Ветку, которая у вас уже есть, она не тронет.
- **Вы и агент правите один файл**: разные места соединяются, а в одних и тех же строках остаётся ваша версия, пока вы не выберете.
- **«Чат» тоже работает**: прикреплённые файлы уходят агенту, сделанные им файлы приходят вам.
- Для открытого проекта у bb те же уровни доступа, что и у других моделей. В «Чате» или при работе с собственным проектом bb в меню «Доступ» можно выбрать, когда сервер спрашивает разрешение на команды. Выбор сохраняется для этого сервера в этом диалоге. Права на открытый проект остаются прежними.
- Работа не зависит от этой программы: закройте её или потеряйте связь, и чат потом догонит.
- Работают команды `/plan`, `/review`, `/fix`, `/test`, `/init` и ваши навыки. То, чему нужна история git (`/commit`, `/pr`, `/why`, `/conflicts`), остаётся моделям.

**Использование провайдеров.** Когда отвечает bb, строка внизу окна показывает его лимиты, например «5 часов 42% · Неделя 18%». Нажмите на неё, и откроется вся картина: провайдеры, тарифы, лимиты и время, когда они обновятся. Это цифры карточки Provider usage самого bb.

**Без копии, прямо на вашем компьютере.** Агент может работать и в самой папке проекта, с вашими программами и вашим git. Добавьте свой компьютер в bb: откройте в bb Settings → Machines → Add machine и запустите команду оттуда у себя (нужен Node.js, а Claude Code или Codex должен быть установлен и в него нужно войти). Потом нажмите в программе «Проверить подключение» и в поле «Компьютер» выберите этот. С этого момента сервер bb может выполнять команды на вашем компьютере, поэтому делайте так только с сервером, которому доверяете. Если bb стоит на самом вашем компьютере, агент и так работает в папке.

**С проектом bb.** В настройках сервера, «С чем работает», можно выбрать собственный проект bb: тогда агент берёт код с сервера git и работает в своей ветке, а «Забрать в ветку» переносит всё к вам. Подходит для очень больших проектов.

Как подключить, «Настройки → Серверы bb»:

1. **По SSH**, это лучший способ. Введите то, что пишете после `ssh`: `dev@bb.example.com`. В терминале `ssh dev@bb.example.com` должен входить без вопросов, поэтому нужен ключ: `ssh-keygen -t ed25519`, затем отдайте `~/.ssh/id_ed25519.pub` владельцу сервера. Один раз войдите руками, чтобы подтвердить отпечаток сервера. Паролей программа не знает и не спрашивает.
2. **По адресу**, если SSH нет. Поставьте у себя bb, программа работает через него: `npm install -g bb-app`. Введите адрес, который открываете в браузере, и войдите по коду.
   - `https://….getbb.app`: откройте его в браузере → Settings → Mobile → Add mobile device и скопируйте код. Или выполните на сервере `bb connect machine-code`. Код со страницы getbb.app («Re-pair») предназначен для самого сервера и не подходит. Программа появится там среди ваших устройств, её можно отключить.
   - любой другой адрес: владелец сервера выполняет `bb access pair` и даёт вам код.

Нажмите «Проверить подключение»: программа покажет версию bb, проекты и агентов. Вход на страницу bb через GitHub работает только в браузере, программе нужен код.

Не открывайте ради этого порт bb в интернет: без обязательного входа кто угодно сможет выполнять команды на сервере. Если сервером пользуются несколько человек, сначала спросите владельца. Проверено с bb 0.52.

### Память проекта

`AGENTS.md` проекта все агенты читают перед каждой задачей. Если в работе выяснилось то, что пригодится потом (как запустить тесты с базой, почему принято решение, где подвох), агент предложит это записать. Предложение появится под ответом: снимите галочки с лишнего и нажмите «Записать». Без вас в файл ничего не попадёт: это указания для всех агентов.

- Записи идут в раздел «Память проекта». Его, как и весь файл, можно править руками.
- Агент может предложить и убрать запись, которая устарела.
- В команде предлагают исполнитель и ревьюер, но только по работе, которую приняли.
- Если в проекте есть только `CLAUDE.md`, записи попадут в него.
- Первый `AGENTS.md` для проекта напишет команда `/init`. Выключить предложения можно в «Настройки → Агент».

### Документы: что не получится

- Текст внутри готового PDF поменять нельзя. Агент может сделать из него новый PDF.
- Текст на сканах и картинках внутри документов не распознаётся.
- Старые форматы `.doc`, `.xls` и `.ppt` не открываются: сначала сохраните файл как `.docx`, `.xlsx` или `.pptx`.
- Новые диаграммы и сводные таблицы не создаются. Те, что уже есть в файле, при правке остаются.
- Файлы с макросами (`.docm`, `.xlsm`, `.pptm`) можно только читать.

### Где что лежит

`~/.yuphy` (после перехода с «Цифрового агента» `~/.digital-agent`): настройки, чаты, навыки. Ключи и настройки MCP хранятся в защищённом хранилище системы: Keychain в macOS, шифрование под вашей учётной записью в Windows, Secret Service в Linux (`secret-tool`, пакет `libsecret-tools`). Если оно не отвечает, ключ попадёт в файл, доступный только вам, и программа об этом скажет.

### Если не получилось

- **Прокси.** Добавьте в `~/.gradle/gradle.properties` (в Windows `%USERPROFILE%\.gradle\gradle.properties`) строки `systemProp.https.proxyHost=…` и `systemProp.https.proxyPort=…`.
- **Сборка не достаёт до сети.** Нужны `services.gradle.org`, `plugins.gradle.org`, `repo.maven.apache.org`, `dl.google.com`, а для Java ещё `api.adoptium.net` и `github.com`.
- **В пути к папке есть русские буквы** и сборка падает: перенесите папку, например, в `C:\yuphy`.
- **Окно не открывается.** Посмотрите `~/.yuphy/log.txt`. На старой видеокарте или в виртуальной машине задайте переменную `SKIKO_RENDER_API=SOFTWARE`.

### Лицензия

yuphy IDE – свободная программа под лицензией [GNU GPL версии 3](LICENSE): пользуйтесь, изучайте, меняйте и делитесь. Кто распространяет изменённую версию, открывает и её исходный код под той же лицензией. Гарантий нет.

© 2026 Абибулла Акимов. Чужие библиотеки и шрифты перечислены в [THIRD-PARTY.md](THIRD-PARTY.md).
