<img src="icons/icon.png" width="96" alt="">

# yuphy IDE

[**По-русски**](#по-русски) · [Download](https://github.com/yuphyy/yuphy-ide/releases/latest) · [Setup](#start) · [Chat](#requests-and-the-queue) · [Tabs](#editor-tabs) · [Documents](#working-with-documents) · [Agent Studio](#a-team-of-agents) · [Git Flow](#git-flow) · [Themes](#themes-and-layout) · [Contribute](CONTRIBUTING.md)

**Work on a project with one agent or a team.** Ask for a fix, watch the team hand it off for review, then inspect the changes and commit the files you choose. You can also turn a spreadsheet into a report or presentation and review it beside the chat.

Use your choice of OpenAI-compatible provider, including Z.ai (GLM), DeepSeek, OpenAI, OpenRouter and Yandex AI Studio. Run a local model with Ollama or LM Studio, or connect your own [bb server](#bb-on-a-server). Free for Windows, macOS and Linux. No account, ads or telemetry.

![The Midnight theme with a chat, Search.kt and SearchTest.kt tabs, and four agents reviewing the search fix in Studio](docs/window.png)

### What's new in [1.5.0](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.5.0)

[Organize your chats](#organizing-chats). Pin conversations, group them in folders, archive them and bring them back. Save a copy as Markdown or PDF from the same menu.

<details>
<summary>bb and Codex CLI in 1.4.7</summary>

[Release notes for 1.4.7](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.7)

If the connection drops while the IDE checks a running [bb task](#resuming-a-bb-chat), it reconnects to that task without sending the prompt again. [Codex CLI](#codex-cli) errors now distinguish model access, sign-in and connection problems.

</details>

<details>
<summary>Codex CLI and bb chat recovery in 1.4.6</summary>

[Release notes for 1.4.6](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.6)

**[Connect Codex CLI](#codex-cli)** in Settings → Models with your existing sign-in. The IDE handles tool permissions and undo. For bb, check both versions in Settings and [resume a document download](#resuming-a-bb-chat) in the same chat.

</details>

<details>
<summary>Recovering files from bb in 1.4.5</summary>

[Release notes for 1.4.5](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.5)

**[Recover files from a bb task](#resuming-a-bb-chat).** If the chat stopped with an error mentioning `additionalPaths` or `statusMessage`, update the IDE and choose **Continue** in the original chat. The IDE can now find the task’s folder even when bb omits these fields.

</details>

<details>
<summary>Compatibility with bb 0.51 and 0.52 in 1.4.4</summary>

[Release notes for 1.4.4](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.4)

**[Continue a bb task](#resuming-a-bb-chat).** With the bb 0.52 command and a 0.51 server, the chat now follows the agent through to the end. If you saw a `map` error, update the IDE and choose **Continue** in the original chat.

</details>

<details>
<summary>Agent questions, teams and projects without Git in 1.4.3</summary>

[Release notes for 1.4.3](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.3)

- **[Answer an agent’s question](#requests-and-the-queue).** Choose an option or write your own answer to continue the task in the same chat.
- **[Choose a team for each chat](#a-team-of-agents).** Save several teams, customize agent portraits and switch between the current team and the last reply in Studio.
- **[Start in an empty folder](#from-edit-to-commit).** Search files and work with bb before enabling Git.

</details>

<details>
<summary>Reviewing edits one block at a time in 1.4.2</summary>

[Release notes for 1.4.2](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.2)

- **[Review agent edits one block at a time](#from-edit-to-commit).** Select a block with the arrows or click a changed line number. **Accept block** and **Revert block** apply only to that part of the file.
- **Resume a review after reopening the project.** The IDE remembers accepted blocks, even if you revert all remaining edits in the file.

</details>

<details>
<summary>Resuming bb chats and managing tabs in 1.4.1</summary>

[Release notes for 1.4.1](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.1)

- **[Resume a bb chat](#resuming-a-bb-chat).** Choose **Continue** after a disconnect. Confirmed clarifications stay in order and the IDE sends them only once.
- **[Close tabs](#editor-tabs).** Right-click a tab to close it, close all other tabs or close them all. You can review unsaved changes in each file.
- **Switch tabs with the keyboard.** Use `Ctrl+Tab` to move forward and `Ctrl+Shift+Tab` to go back, including in document previews.

</details>

<details>
<summary>Chat and document features introduced in 1.4.0</summary>

[Release notes for 1.4.0](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.0)

- **Edit a sent request.** Change text or attachments with the pencil. Continue in the same chat and keep your draft and earlier replies.
- **Manage the [message queue](#requests-and-the-queue).** Prepare several requests, edit or reorder them, send one next, pause or resume.
- **Steer the current task.** Send a clarification from your draft or the queue while the agent is working.
- **Ask about this.** Select text or code in a reply to quote it in a follow-up.
- **[Preview documents](#working-with-documents).** View PDFs, images, presentations, reports and spreadsheets beside the chat. Browse pages, zoom, switch to text or choose a simplified view. Switching windows keeps your place.
- **Save files from replies.** Download a copy or open the file in the IDE, including from older bb chats.

</details>

**Try Studio without a model key.** In **Code**, press `Ctrl+G` and choose **Watch demo**. Step through a search bug with Orbit, Mint, Spark and Prism. The screenshots use a sample project and the built-in demo.

Made by people for people. Powered by Abibulla Akimov · [Moving from Digital Agent](INSTALL.md#coming-from-digital-agent) · [Release notes](CHANGELOG.md)

## Start

All the ways step by step, updating, removing and problems: [INSTALL.md](INSTALL.md).

### Windows

Take `yuphy.exe` from [the latest release](https://github.com/yuphyy/yuphy-ide/releases/latest) and double-click it. It is the whole program in one file, nothing to install. The file is not signed, so Windows may show a warning: “More info” → “Run anyway”.

### macOS, Linux and Windows with Node.js

```
npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.5.0/yuphy-ide-1.5.0.tgz
yuphy .
```

`yuphy .` opens the current folder as a project. Run `yuphy` to launch the IDE. On Windows x64, Linux x64 and Macs with Apple silicon, the first launch downloads the app and verifies its checksum.

On Intel Macs, Windows ARM64 and Linux ARM64, the first launch builds the app locally. Allow several minutes and about 1.5 GB of disk space.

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

#### Chats, models and tools

- **Chat and Code.** The switch at the top left. “Chat” is for ordinary questions, texts, translations and ideas: no project is needed, the model sees only the files you attach and runs no commands. “Code” works with a project.
- **Several models.** Add as many providers as you like in Settings → Models, each with its own address, key and model, and choose one under the text of a chat. The choice can be changed in the middle of a conversation. Any of them, an agent of bb too, can be the main one: new chats begin with it. Choose it at the top of Settings → Models, or press “Make it the main one” in the list under the text. Messages for commits are written by the main one or by another one from Settings → Commits.
- **bb on a server.** If your team has a [bb](https://github.com/get-bb/bb) server, its agent stands among your models: the same project, the same chat. See [below](#bb-on-a-server).
- **A team of agents.** One model leads and accepts the work, another one does it. See [below](#a-team-of-agents).
- **Memory of the project.** After its work an agent may propose what to remember for other tasks. See [below](#memory-of-the-project).
- **[Working with documents](#working-with-documents).** Ask the agent to turn a spreadsheet into a Word report, build slides or assemble a PDF. Preview the result beside the chat.

- **Skills** from ZIP archives (`SKILL.md`) and **MCP servers** (local and HTTP).
- **Commands** in the chat: `/plan`, `/review`, `/fix`, `/test`, `/commit`, `/branch`, `/pr`, `/why`, `/conflicts`, `/init`, `/mcp`, `/compact`.

#### Organizing chats

Open **…** beside a conversation in the sidebar. Each project has its own chat list.

- **Pin** keeps the chat at the top of its group. **Unpin** returns it to its place by date.
- **Move to folder…** lets you pick a folder or create one. Click its name to collapse it or the pencil to rename it. Choose **No folder** to take a chat out. Empty folders disappear.
- **Archive** hides a finished chat from the list. Click the archive icon beside **New**, then choose **… → Restore**. The chat keeps its folder and pin. Sending another message also restores it.
- **Export to Markdown** or **Export to PDF** saves a local copy, including clarifications and attachment names. Attachments, internal steps and logs stay out of the copy. Choose a new file name and review the text before sharing.

#### Requests and the queue

**When an agent needs your decision**, choose a numbered option or type your own answer and click **Answer and continue**. The reply goes directly to the agent waiting in this chat. It leaves the message queue and permissions unchanged. The chat list and Agent Studio show who is waiting. Models that support tools can use `AskUser` with two or three choices. For bb the card follows the questions, selection rules and free-text support sent by the server. An ordinary question in a text response stays text.

**Edit a sent request.** Click the pencil beside your message, change the text or attachments and press **Send**. The new request continues the same chat. If the agent is busy, it joins the queue. Earlier messages and your current draft stay in place. After reopening the project, select any attachments again.

**Ask about part of an answer.** Select text or code in a reply and click **Ask about this**. An editable quote appears at the end of your draft, with attachments intact. Write your question below it. Press `Esc` to dismiss the selection button.

**Queue messages.** Choose **Queue** to line up requests even in a new chat. While the agent is busy, `Enter` adds a message to the queue. Each chat keeps its own queue in memory until you close the project.

| What you want to do | Control |
|---|---|
| Send just one queued request while the agent is idle | **Send now** |
| Make a request the next one after this answer, then continue the queue | **… → Send next** |
| Run requests in order or pause after the current answer | **Start queue** or **Pause** |
| Reorder a message or edit it in place | Arrows or pencil. Saving an edit clears one-time access. |
| Move a request back into the composer or discard it | **… → Take back** or **Remove from queue** |
| Clarify the current task | **Steer** beside a text draft or a queued message |

A running command finishes before the agent receives your clarification. Attachments, slash commands and one-time access require a separate message. On bb, the agent must support **Steer**.

#### Codex CLI

1. Install the official CLI with `npm install -g @openai/codex` or use an existing installation. Run `codex login` in a terminal, then check `codex login status`. Restart the IDE if it was already running during installation.
2. In **Settings → Models**, add a model and choose **Codex CLI** as the provider. Keep `default` or enter a model name available to your account.
3. **Check the connection** sends a short request using your Codex allowance. Save and select the model below the chat input. Try “Explain this project” with read-only access.

The IDE passes the conversation and available tools to the local CLI. Codex uses your sign-in and contacts its model service. The IDE never asks for your Codex credentials. Each step uses an ephemeral `codex exec` process with a read-only sandbox and without your CLI configuration. The IDE manages chat history, permissions, edits and undo. Results appear after each step. If your CLI does not support `--ignore-user-config`, update it before use.

If Codex cannot use the selected model, try `default`. For a 403 response, check your account permissions and network or proxy restrictions. For a sign-in error, run `codex login status` and sign in again if needed.

#### Resuming a bb chat

If the connection drops while reading the log or status of an existing task, the IDE retries the read for up to ten minutes. It keeps your place in the log and never resends the prompt during reconnection. Press **Stop** to stop waiting. A sign-in or permission error needs your attention right away.

If the IDE cannot reconnect or a document fails to download, open the task in bb to check its status. Choose **Continue** in the original chat to retrieve the result without resending your prompt.

- **bb confirmed delivery.** Each clarification stays between the replies where you sent it, even after you reopen the project. You don’t need to send it again.
- **Delivery is uncertain.** The IDE pauses the queue and puts the clarification first. Check whether the agent has already acted on it. If so, remove it from the queue before you resume.

In this example, the connection dropped after three clarifications about an astronomy workshop. After reconnecting, the test agent included all three details in the invitation — the telescope, the 12 remaining places and the start time.

![A resumed bb chat shows three messages marked Your clarification and the finished workshop invitation](docs/resume.png)

#### Project files and permissions

- **Attach a project file.** In Code, open **Project** and drag a file from the tree into the chat. Release it inside the highlighted area to add it to your draft. Press Esc or release outside the chat to cancel. Your text stays in place. Dropping the same file twice adds it once. Send the message when you are ready.

- **Secrets.** Read and Grep hide the contents of secret files such as `.env`. The IDE masks lines it recognizes as containing keys or passwords in tool results, team reports, provider errors, the diagnostic log and generated commit messages. A command can still read files within its permissions. Review it before approving.

- **Work with the project.** The agent searches, reads and edits files, runs commands, keeps a plan. Several chats can work at the same time.
- **Access.** Use the menu under the message box to set permissions for this chat. In Code, the agent asks before each command by default. You can also choose “Read only”, “Edits, no commands” or “Full access”. In Chat, a regular model can read or work with chat files only. Changes apply to the next message. Choose “Use settings” to return to the default. New chats start with the default.
- **Full access for one message.** Choose this option in Access to let the agent run commands without prompts for one request. The menu returns to the previous setting as soon as you send or queue the message. The queued message keeps its own grant. Withdrawing or retrying the message does not reuse it. A regular Chat still cannot run commands. If bb cannot report a previous server default, the next request asks before commands.
- **Where the agent works.** The badge beside the chat title shows where the lead agent uses tools for the next message. While a task runs, it shows the current task instead. Hover for details about the local folder, chat files, a copy on bb or bb’s own workspace.
- **Changes side by side.** Every edited file can be compared, accepted or reverted.
- **Find in file.** Press `Ctrl+F` (`⌘F` on macOS) or click the magnifying glass above a file or comparison. Search matches literal text regardless of case. The counter shows your position. Press `Enter` for the next match or `Shift+Enter` for the previous one. The view scrolls to the match and wraps at either end. `Esc` closes the search and returns focus without stopping the agent. Switching tabs clears the search.
- **Find in files.** Press `Ctrl+Shift+F` (`⌘⇧F` on macOS) or choose **Find in files** in quick search. Type literal text in any letter case. Use ↑ and ↓ to choose a line, then press `Enter` or click the preview to open the highlighted match. **Stop** cancels the search and keeps the query. `Esc` closes the window. Search runs locally without bb or a model. It shows up to 200 matching lines in text files up to 4 MB, skipping binary files, secrets, build folders and ignored paths. The IDE reads `.gitignore` locally. When Git is enabled it handles the rules.
- **Edit a file.** Open a project file, click **Edit** and press `Ctrl+S` (`⌘S` on macOS) to save. A dot marks an unsaved tab. Closing the tab, project or window lets you save, discard or cancel. **Undo save** restores the previous version even after reopening the file. If another editor or the agent changed the file, use **Compare** to check the disk version against your draft. Copy any edits you want to keep before reloading from disk.
- **[Editor tabs](#editor-tabs).** Switch between code, document previews and comparisons, or close a group of tabs.
- **File formats.** Editing works with writable UTF-8 text files up to 4 MB. The editor keeps the BOM, LF or CRLF line endings and the presence or absence of the final newline. Other encodings, mixed line endings, secret files, symbolic links, Git history and comparisons stay read-only.
- **Navigate changes.** Use the up and down arrows above a comparison to move between changes. Adjacent lines form one block, marked by a bar in the margin. The counter shows your position. **Before** and **After** show the original and new line numbers. A dash means that side has no lines. Moving between changes leaves the file and your selection intact.
- **Review one block at a time.** Open a text file under **Changed in the project**. Use the arrows or click a changed line number. **Accept block** keeps that change without rewriting the file. **Revert block** restores just those lines. The comparison moves to the next pending block and remembers your decisions when you reopen the project. **Accept all** and **Revert all** above the comparison apply to the remaining changes in that file. If the file has changed elsewhere, the IDE refreshes the comparison and disables block actions.
- **Request changes.** Open a pending agent edit and click a line number, including a deleted line. Shift+click another number to select a range. Choose **Request changes**, write your comment and click **Add to draft**. The original chat opens with the file path, line numbers before or after the edit and your note. Review the draft before sending. The edit stays pending. Each chat keeps its own unsent text and attachments while the project is open.

#### Editor tabs

Press `Ctrl+Tab` for the next tab and `Ctrl+Shift+Tab` for the previous one. Use Control on macOS too. The selection follows the order on the tab bar and wraps at either end. The active tab scrolls into view.

Right-click any tab to act on it, or click **…** in the editor toolbar for the current tab. Choose **Close tab**, **Close other tabs** or **Close all tabs**. The IDE asks about each file with unsaved changes. If you cancel or a save fails, the tabs stay open and you keep your unsaved drafts.

[See an example with a spreadsheet, report and presentation](#try-it-with-one-spreadsheet).

#### From edit to commit

- **Commit.** Select files and click **Write it for me**. The draft appears in the editable message field with your team's template (`[{task}] {message}`). If a task number is missing, enter it or click again to skip it. When bb writes the draft, Git history stays on your computer. Review the message and click **Commit** to check for secrets, conflict markers and debugging leftovers.
- **Branches.** Press the name of the branch at the top, or Ctrl+B: find, switch, create, update, push, merge, rename, delete. See [below](#branches).
- **Git Flow.** The icon with branches on the left: a picture of all the branches, and the way of a change step by step. See [below](#git-flow).

### Working with documents

In **Chat**, attach a file using the paperclip. In **Code**, you can also drag it from the **Project** tree. Name the output format in your request, for example “Make a one-page Word report from Signups.xlsx”. To keep the original, ask for a new filename.

Choose a model that supports tool calls. Give the agent write access to create or edit documents. Microsoft Office is optional for these operations. With bb, the available tools depend on the agent on your server.

| Format | What you can ask the agent to do |
|---|---|
| Word (`.docx`) | Read the text, create a report with headings, tables and pictures, or replace passages while keeping the surrounding formatting. |
| Excel (`.xlsx`) | Read rows, make a workbook with several sheets, append rows, update cells and add formulas such as `=SUM(B2:B9)`. |
| PowerPoint (`.pptx`) | Read slide text, build a deck with tables or pictures, or correct text on existing slides. |
| PDF (`.pdf`) | Extract text, create a PDF, merge files, split, reorder or rotate pages, and fill in form fields. To rewrite the text, ask for a new PDF. |

#### Try it with one spreadsheet

These screenshots use a sample conversation and fictional workshop signups. The IDE created the documents with its built-in tools and previewed them on Windows.

**1. Check a Word report.** Ask “How many places are left in each workshop? Give me a one-page Word report with a table and next steps.” Click **View** under **Files for you**. Select a sentence in the answer and choose **Ask about this** to put that quote in your draft.

![The spreadsheet and Word report are open in adjacent tabs. The draft quotes the 12 places left in astronomy](docs/report.png)

**2. Make a presentation.** Attach the chart as a PNG and ask “Make three PowerPoint slides from the spreadsheet. Put the attached chart on slide 2.” Check the slide beside the answer. Add the invitation and flyer to the queue as separate requests.

**3. Check the numbers.** With the tabs in the order shown below, press `Ctrl+Shift+Tab` to check the report, then `Ctrl+Tab` to return to slide 2. Both show 12 places in astronomy, 6 in design and 4 in robotics. To keep only the presentation open, choose **… → Close other tabs**.

![Slide 2 with a chart of the 22 available places, the tab menu open and two requests in the paused queue](docs/slides.png)

#### Open, inspect and save a file

- **Files for you** lists the files in the reply. **View** opens one in the IDE, **Open** uses its desktop application, and **Show in folder** reveals the local copy.
- **Download** in a reply opens a save dialog for the corresponding file. Pick a new name or a different folder. Other links to these files open them in the IDE. Saved bb replies use the same local files. When a bb slide gallery refers to server-only images and the reply contains one PPTX, **Preview presentation** opens that deck.
- **Preview** shows PDF, PNG, JPEG, BMP, TIFF and static GIF directly. On Windows, Word and PowerPoint prepare pages from private copies of DOCX and PPTX files. The Excel preview pane shows worksheets and has its own controls.
- Use the arrows to change pages or slides, `−` and `+` to zoom and the percentage to reset. Switching windows preserves the page, zoom and scroll position if the file is unchanged. Recent Office exports are reused in memory. A changed file refreshes when you return.
- **Without Microsoft Office**, you can install LibreOffice locally on Windows, macOS or Linux for Office and OpenDocument previews (ODT, ODS, ODP). For a custom installation, set `YUPHY_LIBREOFFICE` to the absolute path of `soffice`. Print layout, fonts and page breaks can differ.
- Choose **Simplified** for DOCX, XLSX, PPTX or their macro-enabled variants. You can switch sheets and browse slides. PowerPoint slides show grouped vector drawings and keep manual line breaks using fonts installed on your computer. Some formatting, charts and objects may be missing.
- In **Text**, press `Ctrl+F` (`⌘F` on macOS) to search the extracted text. If a renderer is missing or the file is blocked because of a download mark, macros or external content, use **Open externally** only for files you trust.

**Format limits.** The built-in tools do not recognize text in scans or images. Convert old `.doc`, `.xls` and `.ppt` files first. Macro-enabled files (`.docm`, `.xlsm`, `.pptm`) are read-only. The agent can preserve existing charts and pivot tables when editing a workbook. It cannot create new ones with the built-in tools. The chart above is an attached image.

### Themes and layout

- **Panels.** The three buttons at the top right show or hide the left sidebar, bottom panel and editor independently. Hiding the editor keeps your tabs open. Opening a file shows the editor again.
- **Terminal.** Press Ctrl+J to toggle the terminal below the workspace. Drag its top edge to resize it. It runs commands in the project folder and shows the agent’s output. Interactive and full-screen programs are unsupported.
- **Appearance.** Choose Dark, Light, Midnight or Paper from the theme menu at the top right. The window icon follows the theme’s accent and panel colors, including custom color previews. Settings → General has previews, a switch for animations and the English and Russian language options.
- **Custom colors.** In Settings → General, check “Customize colors”. Pick an interface element or a Git Flow branch type and use the sliders or paste a hex color. The preview adjusts contrast for readability. Save keeps the colors for this theme. Uncheck the box to use the preset without losing your colors. “Reset colors” clears only the selected theme’s overrides.

![Customize interface and Git Flow colors for the Midnight theme](docs/themes.png)

### Keyboard shortcuts

| Keys (on macOS ⌘ instead of Ctrl) | Action |
|---|---|
| Enter / Shift+Enter | send or queue while busy / new line |
| Ctrl+Enter in the request editor | send the revised request or save a queued edit |
| Esc in the request editor | cancel the edit |
| `@`, `/` | add a file, choose a command |
| Ctrl+P | files, chats, commands |
| Ctrl+F | find text in the open file or comparison |
| Ctrl+Shift+F | find text across project files |
| Ctrl+S | save the file being edited |
| Ctrl+N, Ctrl+O | new chat, open a folder |
| Ctrl+1, Ctrl+2 | Chat, Code |
| Ctrl+Shift+L, Ctrl+Shift+R | toggle the left panel, toggle the right panel |
| Ctrl+B | branches |
| Ctrl+L in Git history | jump to a branch, tag or commit |
| Alt+←, Alt+→ in Git history | go back or forward through visited commits |
| Ctrl+G | agents at work |
| Ctrl+J, Ctrl+W | terminal, close the tab |
| Ctrl+Tab / Ctrl+Shift+Tab (also on macOS) | cycle forward / backward through open editor tabs, including previews |
| Esc | stop the agent |

### A team of agents

![Spark hands the fix to Prism for review in Studio’s Paper theme](docs/studio.png)

*In the demo, Mint reproduces the bug, Orbit assigns the fix and Spark sends it to Prism for review. In a live task, select a character to inspect its steps.*

In **Code**, turn on **Settings → Team**. New chats start with the main team. If you already had a team, it keeps its members and review settings.

- Choose **New team** to start with a developer and a reviewer, or **Copy team** to adapt an existing roster. Give each team a unique name. You can change its members, models, instructions and review limit independently.
- Choose a team or **Alone** below the message field. Each chat remembers its choice. Switching teams leaves work in progress with the original team. The next request, including a queued one, uses the team selected when it starts. A one-time grant does not carry over to another team.
- Rename a team without losing its chats. Removing an additional team leaves its chats and history intact. They continue in **Alone** mode until you choose another team.

Give each agent a name, a model or bb agent, and individual instructions. Choose one of three roles.

- **Writes code**: changes files and runs commands.
- **Checks**: accepts the work or returns it for corrections, changes nothing. The program calls it by itself after every hand-over.
- **Searches**: looks around the project and answers. A cheap fast model is enough.

The chat model leads the team. It answers questions, makes small edits and gives each agent a task with acceptance criteria. The team shares a file at `.digital-agent/<task>/CONTEXT.md`. For each round, the IDE records changed files and commands alongside the agent’s report and review comments. You can check which tests actually ran, edit the brief above the log and resume an unfinished task in a new chat.

- The agents have no more rights than the chat: their commands wait for your permission too.
- Only one agent works at a time.
- A team takes more tokens than one model. It pays off on large tasks and when the model that writes code is much cheaper. For a small task choose “Alone” under the text of the chat.
- `.digital-agent` has its own `.gitignore`, so git does not see these files. To share them with your team, remove that `.gitignore`.

**Studio (Ctrl+G).** In Code mode, open Agents to see the lead, helpers, developers and reviewers as pixel characters. Their status and the activity feed follow the current chat. Pick a character to see its steps and answers. The feed summarizes task handoffs and results, including helpers reported by bb.

After you change the roster, Studio shows the current team. An answer in progress keeps its original team until it finishes. Choose **Last reply** to inspect the previous team’s work, then **Current team** to return. Older chats can show only the participants recorded in their steps.

**Agent portraits.** Open **Settings → Team** and select a member. Choose a color and helmet or press **New look** to shuffle the whole character. **Reset look** restores the original design. Press **Save** to use it in Studio. Renaming an agent or changing its role or model keeps its portrait. Copies get their own look. The IDE draws each character locally without calling a model.

**Task tokens.** Open **Task tokens** under a reply or select **Agents → Tokens** for the reply shown in Studio. Each reply has its own count. The card shows input and output when available, the source and the runs of each team member. The team subtotal counts once. Helpers reported by bb appear separately because bb may already include them. Missing reports and partial counts are marked. The card uses the saved chat and shows no price estimates.

The ring chart breaks the known total down by participant. Any team usage without a named participant has its own segment. For a solo reply with a complete breakdown it shows input and output. Missing and zero counts get no segment.

**Command results.** Pick an agent to see commands from its current round, their status and any exit codes the IDE received. A failure stays visible even if a later command succeeds or the reviewer accepts the work. **All commands** lists the attempts. **Open step** shows the recorded output without running the command again. A zero exit code applies only to that command. Cancellation, a timeout and a round with no commands each have their own label.

When no answer is running, **Watch demo** plays a short scripted exchange about a search bug. You can pause, step forward and replay it. With animations disabled it starts paused. The demo makes no model calls and writes nothing to your project or chats. A new task in this chat exits the demo.

**Picture** shows how tasks move through the team and back for changes. **By time** shows when each agent worked once there are tasks to display.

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

You can start in an empty folder. Describe the first change in chat. The IDE leaves Git off until you choose **Commit → Enable Git for this folder**. This enables background checks and Git tools for that project. For a new repository, run `git init` in the terminal. Use `git status` to check your files. The Git tools need Git 2.23 or newer. Common errors in chat include a suggested next step.

### Git Flow

![Two files selected for a commit alongside the branch graph, labels, authors, hashes and dates](docs/git-flow.png)

The top of the tab shows the next step for your branch. Use the expand button beside the magnifying glass to give the history more room.

- **History** keeps column headings visible as you scroll. Widen the panel to see branch labels, authors and short hashes in separate columns. The magnifying glass searches loaded commits by message, author, branch, tag or hash.
- **Go to** (branch icon, `Ctrl+L` in the list) opens a branch tip, tag, HEAD or commit by hash. Type at least four characters of the hash. For older commits, the view starts at the requested revision. Click a branch badge to see its history, then **All branches** to return.
- Use `↑` and `↓` to move through commits and `Alt+←` / `Alt+→` to go back or forward. Open a commit to follow its parents or loaded children and click a file to see its changes. Browsing leaves your files in place. **Switch to** explicitly changes the working branch.
- **Overlaps** finds commits that touched files in your working changes or in agent edits awaiting review. Open a result to see matching files first and jump to the relevant chat. Choose **Same files** on any commit to compare it with other commits, even with a clean working tree.
- The comparison runs locally and checks exact paths in the loaded history, including both names of a renamed file. Merges are compared with their first parent. A shared path alone does not mean a conflict. Load older commits to search further back.

- **Begin** a feature, a fix, a release or a hotfix: the program takes fresh commits from the server and makes a branch from the right place. The next version is suggested by the last tag.
- **Finish** shows the whole plan first. A feature goes to `develop`; a release goes to `main`, gets a tag and returns to `develop`; a hotfix goes to `main` and `develop`, or to the release that is being prepared.
- **Merge or pull request**: merge here, or push the branch and open the page of GitHub, GitLab, Bitbucket or Gitea.
- **Nothing goes to the server by itself.** After the merge the program asks, and names what will be pushed.
- **A conflict in the middle** is no trouble: resolve it, press “Finish”, then “Go on”, and the program continues from that place.
- The names of branches are taken from the settings of `git flow`, if your team has them. Without `develop` everything goes from `main` and back; “Turn Git Flow on” makes that branch.
- With the branch template `{type}/{task}`, enter `TASK-004` or `[TASK-004]` to preview `feature/TASK-004`. Even if your team captures the ID inside brackets, the brackets stay out of the branch name. “Begin” stays disabled until the ID matches.

### bb on a server

bb is an IDE for agents that stands on a server. The program talks to it through its own command `bb`, so the rights and limits of bb stay in force. Choose it under the text of a chat, where the models are, and change it back at any moment.

**Windows.** Install Git for Windows to inspect changes in a local bb working tree. The IDE can also find Bash when you start it from Git Bash.

- **The same project.** Before a question the files you have open go to a private folder on the server (`~/.yuphy`), after the answer the changes come right into your files, with “Accept” and “Revert”. With Git off the IDE copies the current files (up to 60 MB in total) and leaves overlapping edits for you to resolve. If an ignore rule cannot be read safely, the transfer stops. Git enables incremental transfer. The program asks once for every project.
- **What stays with you**: everything from `.gitignore`, files that look like secrets (`.env`, keys), files over 20 MB and the history of git. Nothing is sent to your git server.
- **The same chat.** Models and bb may take turns: each is told what the others have said and changed.
- **Agents and models of bb.** The list under the text shows everything the server offers: Codex, Claude Code and others with their models and levels of thinking. Another model goes on with the same task; another agent begins its own and is told what has been said. The list is read again once an hour or with “Read the models of bb again”.
- **Branches and commits.** Enable Git for the folder first. Ask the agent for a branch or a commit, and the program makes the same ones in your repository: with your name and your hooks, and without the changes the agent did not commit. A branch that already exists here is left alone.
- **You both change one file with Git enabled**: different places are joined; the same lines stay yours until you choose the version.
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

Choose **Check the connection**. The IDE lists projects and agents and automatically compares the installed bb command and server versions. If the server cannot report its version, you can still use a working connection. The check does not install updates. Signing in with GitHub only works in a browser. The IDE needs a code.

Choose **Copy diagnostic report** to review the versions, operating system, connection method and check results. The report omits addresses, keys, names, file paths and chat content. The IDE sends nothing automatically.

Do not open the port of bb to the Internet for this: without a required sign-in anyone could run commands on the server. If several people share the server, ask its owner first. Checked with bb 0.52.

### Memory of the project

All agents read the `AGENTS.md` of a project before every task. When the work has shown something that will be of use later (how to run the tests with a database, why a decision was made, a trap), the agent proposes to write it there. The proposal stands under the answer: untick what is not needed and press “Write down”. Nothing gets into the file without you, because it is an instruction for every agent.

- Notes go into the section “Project memory”. You may edit it by hand like the rest of the file.
- An agent may also propose to remove a note that is no longer true.
- In a team the developer and the reviewer propose too, but only from work that was accepted.
- If a project has only `CLAUDE.md`, the notes go there.
- `/init` writes the first `AGENTS.md` for a project. The proposals can be turned off in Settings → Agent.

## Where things are kept

`~/.yuphy` (`~/.digital-agent` if you came from Digital Agent): settings, chats, skills. Keys and MCP settings are in the protected storage of the system: Keychain on macOS, encryption for your account on Windows, Secret Service on Linux (`secret-tool`, package `libsecret-tools`). If it does not answer, the key goes to a file only you can read, and the program says so.

## If something goes wrong

**Feedback.** Use **Feedback** at the bottom of the window or **Settings → About → Feedback**. Report a bug or suggest a feature. Review the text, remove private details and correct the version or OS if needed. **Open GitHub** passes the preview in the browser address, which can appear in its history. For a long report, copy the text and paste it into the empty form. You decide whether to publish on GitHub. The IDE attaches no files, chats or logs.

**Proxy.** Add to `~/.gradle/gradle.properties` (on Windows `%USERPROFILE%\.gradle\gradle.properties`):

```
systemProp.https.proxyHost=proxy.example.com
systemProp.https.proxyPort=8080
```

**The build cannot reach the network.** It needs `services.gradle.org`, `plugins.gradle.org`, `repo.maven.apache.org`, `dl.google.com`, and `api.adoptium.net` with `github.com` for Java.

**The path has letters that are not Latin** and the build fails: move the folder, for example, to `C:\yuphy`.

**The window does not open.** Look at `~/.yuphy/log.txt`. On an old video card or in a virtual machine set the variable `SKIKO_RENDER_API=SOFTWARE`.

## For developers

[Contributing to yuphy IDE](CONTRIBUTING.md) explains how to report a bug, suggest a feature, run the program locally and add a test.

The engine is Java 21 (`src/main/java/yuphy/engine`), the program is Kotlin and Compose Desktop (`src/main/kotlin/yuphy/desktop`) in layers: `domain`, `application`, `infrastructure`, `ui`. What goes where and how to add a tool, a provider or a page of settings is in [ARCHITECTURE.md](ARCHITECTURE.md). Before a change read the rules in [AGENTS.md](AGENTS.md) and the reasons behind them in [CONTEXT.md](CONTEXT.md), both in Russian: agents read them too, and the tests hold what a program can check.

```
./gradlew selfTest     # all the tests against a fake provider, no key needed
./gradlew desktopTest  # only the program, engineTest is only the engine
npm install && npm run format  # lays out the sources, format:check only looks
./gradlew run
```

`.github/workflows/build.yml` builds the program on all three systems and checks that its window opens.

**A release.** The owner updates the version in `package.json` and the texts, describes the release in [CHANGELOG.md](CHANGELOG.md), commits the changes and pushes the tag `v<version>`. GitHub builds the program for all the systems, checks that its window opens and publishes the release with that description.

## License

yuphy IDE is free software under the [GNU General Public License, version 3 only](LICENSE). You may use, study, modify and share it. When you distribute a modified version, provide the corresponding source under the same license as required by the GPL. There is no warranty.

**Credit the original author.** When you distribute code covered by [NOTICE.md](NOTICE.md) or a build containing it, including a modified version, preserve **yuphy IDE — Abibulla Akimov** in that material or in the work’s legal notices (GPL section 7(b)). You can add your own credits. Simply using the IDE to create a file does not require a credit.

This additional term does not change the terms of copies already distributed, including version 1.4.0.

Copyright © 2026 Abibulla Akimov. What others have made is listed in [THIRD-PARTY.md](THIRD-PARTY.md).

---

## По-русски

[**English**](#yuphy-ide) · [Скачать](https://github.com/yuphyy/yuphy-ide/releases/latest) · [Установка](#запуск) · [Чат](#запросы-и-очередь) · [Вкладки](#вкладки-редактора) · [Документы](#работа-с-документами) · [Студия агентов](#команда-агентов) · [Git Flow](#git-flow-1) · [Темы](#темы-и-панели) · [Как помочь](CONTRIBUTING.md#как-помочь-проекту)

**Работайте над проектом с одним агентом или целой командой.** Попросите исправить ошибку, проследите, кто взял задачу и кому её передали на проверку. Сравните правки и выберите файлы для коммита. А ещё можно подготовить по таблице отчёт или презентацию и проверить результат рядом с чатом.

Выбирайте любой OpenAI-совместимый сервис, например Z.ai (GLM), DeepSeek, OpenAI, OpenRouter или Yandex AI Studio. Можно запустить модель на своём компьютере через Ollama или LM Studio либо подключить [сервер bb](#bb-на-сервере). Бесплатно для Windows, macOS и Linux. Без регистрации, рекламы и телеметрии.

![Тема «Полночь». Открыты чат и вкладки Search.kt и SearchTest.kt. В Студии четыре агента проверяют исправление поиска](docs/window.ru.png)

### Что нового в [1.5.0](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.5.0)

[Наведите порядок в чатах](#порядок-в-чатах). Закрепляйте важные разговоры, собирайте их в папки, убирайте в архив и возвращайте обратно. Из того же меню можно сохранить переписку в Markdown или PDF.

<details>
<summary>bb и Codex CLI в 1.4.7</summary>

[Описание выпуска 1.4.7](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.7)

Если связь оборвалась во время проверки [задачи bb](#продолжение-чата-с-bb), IDE снова подключится к ней без повторной отправки запроса. При ошибке [Codex CLI](#подключение-codex-cli) теперь проще понять, что проверить — вход, доступ к модели или сеть.

</details>

<details>
<summary>Codex CLI и восстановление чата bb в 1.4.6</summary>

[Описание выпуска 1.4.6](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.6)

**[Подключите Codex CLI](#подключение-codex-cli)** через «Настройки → Модели» с уже выполненным входом. Разрешениями и откатом правок управляет IDE. Для bb можно сверить версии в настройках и [продолжить получение документа](#продолжение-чата-с-bb) в том же чате.

</details>

<details>
<summary>Получение файлов из bb в 1.4.5</summary>

[Описание выпуска 1.4.5](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.5)

**[Получайте файлы из задачи bb](#продолжение-чата-с-bb).** Если чат остановился с ошибкой `additionalPaths` или `statusMessage`, обновите IDE и нажмите **«Продолжить»** в исходном чате. Теперь IDE находит папку задачи, даже если bb пропустил эти поля.

</details>

<details>
<summary>Совместимость с bb 0.51 и 0.52 в 1.4.4</summary>

[Описание выпуска 1.4.4](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.4)

**[Продолжайте задачу в bb](#продолжение-чата-с-bb).** С командой bb 0.52 и сервером 0.51 чат теперь показывает работу агента до конца. Если видели ошибку `map`, обновите IDE и нажмите **«Продолжить»** в исходном чате.

</details>

<details>
<summary>Вопросы агента, команды и проекты без Git в 1.4.3</summary>

[Описание выпуска 1.4.3](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.3)

- **[Отвечайте на вопросы агента](#запросы-и-очередь).** Выберите вариант или напишите свой ответ, чтобы продолжить задачу в том же чате.
- **[Выбирайте команду для каждого чата](#команда-агентов).** Сохраните несколько команд, настройте облики агентов и переключайтесь между текущим составом и последним ответом в Студии.
- **[Начинайте с пустой папки](#от-правки-до-коммита).** Можно искать текст в файлах и работать с bb ещё до включения Git.

</details>

<details>
<summary>Проверка правок по блокам в 1.4.2</summary>

[Описание выпуска 1.4.2](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.2)

- **[Проверяйте правки агента по блокам](#от-правки-до-коммита).** Выберите блок стрелками или нажмите на номер изменённой строки. Кнопки **«Принять блок»** и **«Откатить блок»** действуют только на этот фрагмент.
- **Продолжайте проверку после перезапуска.** IDE запоминает принятые блоки. Если откатить все оставшиеся правки в файле, принятые изменения сохранятся.

</details>

<details>
<summary>Продолжение чата с bb и управление вкладками в 1.4.1</summary>

[Описание выпуска 1.4.1](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.1)

- **[Продолжайте чат с bb](#продолжение-чата-с-bb).** Если связь оборвалась, нажмите **Продолжить**. Подтверждённые уточнения останутся в прежнем порядке. IDE не отправит их повторно.
- **[Закрывайте вкладки](#вкладки-редактора) по одной или группой.** Щёлкните правой кнопкой по вкладке, чтобы закрыть её, все остальные или все сразу. IDE спросит о несохранённых правках.
- **Переключайтесь с клавиатуры.** Нажмите `Ctrl+Tab` для перехода к следующей вкладке или `Ctrl+Shift+Tab` для перехода к предыдущей. Это работает и в предпросмотре документов.

</details>

<details>
<summary>Что появилось в чате и в работе с документами в 1.4.0</summary>

[Описание выпуска 1.4.0](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.4.0)

- **Правьте отправленные запросы.** Карандаш позволяет изменить текст и вложения. Разговор продолжится в том же чате, предыдущие ответы и черновик сохранятся.
- **Управляйте [очередью сообщений](#запросы-и-очередь).** Подготовьте несколько запросов, меняйте текст и порядок, выбирайте следующий запрос, ставьте очередь на паузу и запускайте снова.
- **Уточняйте текущую задачу.** Передайте поправку из черновика или очереди, пока агент работает.
- **Спрашивайте о фрагменте ответа.** Выделите текст или код и нажмите **Спросить об этом**, чтобы вставить цитату в черновик.
- **[Смотрите документы](#работа-с-документами) рядом с чатом.** Открывайте PDF, изображения, презентации, отчёты и таблицы. Листайте страницы, меняйте масштаб, переключайтесь на текст или упрощённый вид. При смене окна место чтения сохраняется.
- **Сохраняйте файлы из ответов.** Скачайте копию или откройте документ в IDE. Ссылки работают и в старых чатах bb.

</details>

**Попробуйте Студию без ключа модели.** В режиме **«Код»** нажмите `Ctrl+G` и выберите **«Смотреть демо»**. Вместе с Орбитой, Мятой, Искрой и Призмой разберите ошибку в поиске. На скриншотах показаны учебный проект и встроенное демо.

[Переход с «Цифрового агента» с сохранением чатов и настроек](INSTALL.ru.md#переход-с-цифрового-агента) · [Что изменилось в версии](CHANGELOG.md)

### Запуск

Все способы по шагам, обновление, удаление и решение проблем: [INSTALL.ru.md](INSTALL.ru.md).

**Windows.** Скачайте `yuphy.exe` из [последнего выпуска](https://github.com/yuphyy/yuphy-ide/releases/latest) и дважды щёлкните. Это вся программа в одном файле, ставить ничего не нужно. Подписи у файла нет, поэтому Windows может предупредить: «Подробнее» → «Выполнить в любом случае».

**macOS, Linux и Windows с Node.js:**

```
npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.5.0/yuphy-ide-1.5.0.tgz
yuphy .
```

`yuphy .` открывает текущую папку как проект. Команда `yuphy` просто запускает IDE. На Windows x64, Linux x64 и Mac с чипом Apple при первом запуске программа скачивается из выпуска и проверяется по контрольной сумме.

На Mac с процессором Intel, Windows ARM64 и Linux ARM64 программа при первом запуске собирается на вашем компьютере. Понадобится несколько минут и около 1,5 ГБ на диске.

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

#### Чаты, модели и инструменты

- **Чат и Код.** Переключатель слева вверху. «Чат» для обычных вопросов, текстов, переводов и идей: проект не нужен, модель видит только прикреплённые файлы и не запускает команд. «Код» работает с проектом.
- **Несколько моделей.** Добавьте в «Настройки → Модели» сколько угодно провайдеров, у каждого свой адрес, ключ и модель, и выбирайте нужную под полем ввода. Менять её можно и посреди разговора. Основной может быть любая, и агент bb тоже: с неё начинаются новые чаты. Выберите её вверху страницы «Настройки → Модели» или нажмите «Сделать основной» в списке под полем ввода. Сообщения коммитов пишет основная или та, которую вы выберете в «Настройки → Коммиты».
- **bb на сервере.** Если у команды есть сервер [bb](https://github.com/get-bb/bb), его агент встаёт в ряд с вашими моделями: тот же проект, тот же чат. Подробнее [ниже](#bb-на-сервере).
- **Команда агентов.** Одна модель ведёт задачу и принимает работу, другая её делает. Подробнее [ниже](#команда-агентов).
- **Память проекта.** После работы агент может предложить, что запомнить для других задач. Подробнее [ниже](#память-проекта).
- **[Работа с документами](#работа-с-документами).** Попросите агента подготовить отчёт Word по таблице, собрать презентацию или объединить PDF. Проверьте результат рядом с чатом.

- **Навыки** из ZIP-архивов (`SKILL.md`) и **MCP-серверы** (локальные и HTTP).
- **Команды** в чате: `/plan`, `/review`, `/fix`, `/test`, `/commit`, `/branch`, `/pr`, `/why`, `/conflicts`, `/init`, `/mcp`, `/compact`.

#### Порядок в чатах

Нажмите **…** рядом с разговором в боковой панели. У каждого проекта свой список чатов.

- **Закрепить** поднимает чат в начало своей группы. Команда **Открепить** возвращает его на место по дате.
- **Переместить в папку…** позволяет выбрать папку или создать новую. Нажмите на имя папки, чтобы свернуть её, или на карандаш, чтобы переименовать. Чтобы вынести чат из папки, выберите **Без папки**. Пустые папки исчезают.
- **В архив** убирает завершённый разговор из списка. Чтобы вернуть его, нажмите на значок архива рядом с кнопкой **Новый** и выберите **… → Восстановить**. Папка и закрепление сохранятся. Новое сообщение также вернёт чат из архива.
- **Экспорт в Markdown** и **Экспорт в PDF** сохраняют локальную копию переписки с уточнениями и именами вложений. Сами вложения, служебные шаги и журналы в копию не попадают. Выберите новое имя файла и проверьте текст перед отправкой другим людям.

#### Запросы и очередь

**Когда агенту нужно ваше решение**, выберите вариант по номеру или заполните поле **Свой ответ** и нажмите **Ответить и продолжить**. Ответ сразу получит тот агент, который задал вопрос в этом чате. Очередь сообщений и разрешения останутся прежними. В списке чатов и на панели агентов видно, кто ждёт ответа. Модели с поддержкой инструментов могут вызвать `AskUser` с двумя или тремя вариантами. Для bb варианты, множественный выбор и возможность написать свой ответ задаёт сервер. Вопрос в обычном тексте останется текстом.

**Правка отправленного запроса.** Нажмите карандаш рядом со своим сообщением, измените текст или вложения и нажмите **Отправить**. Разговор продолжится в том же чате. Если агент занят, запрос попадёт в очередь. Предыдущие ответы и текущий черновик сохранятся. После повторного открытия проекта вложения нужно выбрать заново.

**Вопрос о фрагменте ответа.** Выделите текст или код в ответе и нажмите **Спросить об этом**. IDE добавит редактируемую цитату в конец черновика и сохранит вложения. Под цитатой напишите вопрос или поправку. Чтобы скрыть кнопку у выделения, нажмите `Esc`.

**Очередь сообщений.** Кнопкой **В очередь** можно заранее собрать список запросов даже в новом чате. Пока агент работает, `Enter` добавляет сообщение в очередь. У каждого чата своя очередь в памяти до закрытия проекта.

| Что вы хотите сделать | Что нажать |
|---|---|
| Отправить один запрос из очереди, пока агент свободен | **Отправить сейчас** |
| Отправить запрос сразу после текущего ответа и продолжить очередь | **… → Отправить следующим** |
| Запустить запросы по порядку или остановить очередь после текущего ответа | **Запустить очередь** или **Пауза** |
| Поменять порядок или отредактировать сообщение на месте | Стрелки или карандаш. При сохранении правки разовый доступ сбрасывается. |
| Перенести запрос обратно в черновик или удалить его | **… → Вернуть в поле** или **Удалить из очереди** |
| Уточнить текущую задачу | **Уточнить** рядом с черновиком или сообщением в очереди |

Агент получит уточнение после завершения уже запущенной команды. Вложения, команды с `/` и разовый доступ требуют отдельного сообщения. В bb кнопка **Уточнить** доступна, если агент поддерживает уточнения во время работы.

#### Подключение Codex CLI

1. Если официальная команда Codex ещё не установлена, выполните `npm install -g @openai/codex`. В терминале выполните `codex login` и проверьте вход командой `codex login status`. Если IDE была открыта во время установки, перезапустите её.
2. В «Настройки → Модели» добавьте модель и выберите провайдера **Codex CLI**. Оставьте `default` для автоматического выбора или укажите имя доступной вам модели.
3. Кнопка **«Проверить подключение»** отправит короткий запрос за счёт лимита Codex. Сохраните настройки и выберите модель под полем ввода. Для начала можно попросить «Объясни устройство проекта» в режиме чтения.

IDE передаёт переписку и список доступных инструментов локальной команде Codex. Команда использует ваш вход и обращается к сервису модели. Вводить ключи Codex в IDE не нужно. Для каждого шага IDE запускает отдельный временный сеанс `codex exec` в режиме чтения без пользовательской конфигурации CLI. Историей чата, разрешениями, правками и откатом управляет IDE. Результат появляется после каждого шага. Если команда не поддерживает `--ignore-user-config`, обновите Codex CLI.

Если выбранная модель Codex недоступна, попробуйте `default`. При отказе 403 проверьте права аккаунта и ограничения сети или прокси. При ошибке входа выполните `codex login status` и при необходимости войдите снова.

#### Продолжение чата с bb

Если при чтении истории или статуса текущей задачи пропала связь, IDE повторяет чтение до десяти минут. Чат продолжается с последней полученной записи. Повторно отправлять запрос не нужно. Ожидание можно прервать кнопкой «Остановить». Об ошибке входа или нехватке прав IDE сообщит сразу.

Если связь не восстановилась или документ не удалось скачать, проверьте состояние задачи в bb. Нажмите **«Продолжить»** в исходном чате, чтобы получить результат без повторной отправки запроса.

- **bb подтвердил доставку.** Каждое уточнение остаётся там, где вы его отправили, даже после повторного открытия проекта. Отправлять его заново не нужно.
- **Подтверждения нет.** IDE ставит очередь на паузу и возвращает уточнение в начало списка. Проверьте переписку. Если агент уже учёл поправку, удалите её из очереди перед запуском.

В этом примере связь с тестовым bb оборвалась после трёх уточнений. Когда работа возобновилась, агент включил в приглашение все три детали — наблюдение в телескоп, 12 свободных мест и время начала занятия.

![После восстановления чата с bb видны три сообщения с пометкой «Ваше уточнение» и готовое приглашение в мастерскую астрономии](docs/resume.ru.png)

#### Работа с файлами и доступ

- **Вложение из проекта.** В режиме «Код» откройте панель **Проект** и перетащите файл из дерева в чат. Отпустите его в подсвеченной области, чтобы добавить в черновик. Для отмены нажмите Esc или отпустите файл за пределами чата. Набранный текст сохранится. Если перетащить тот же файл ещё раз, второй копии не появится. Сообщение отправляете вы.

- **Секреты.** Инструменты Read и Grep скрывают содержимое секретных файлов, например `.env`. В результатах инструментов, отчётах команды, ошибках провайдера, журнале диагностики и черновиках коммитов IDE скрывает строки, в которых распознала ключи или пароли. Команда по-прежнему может читать доступные ей файлы. Проверяйте её перед запуском.

- **Работа с проектом.** Агент ищет, читает и правит файлы, запускает команды, ведёт план. Несколько чатов могут работать одновременно.
- **Доступ.** В меню под полем ввода выберите, что разрешено агенту в этом диалоге. В «Коде» по умолчанию агент спрашивает перед каждой командой. Ещё есть «Только чтение», «Правки без команд» и «Полный доступ». В «Чате» у обычной модели на выбор «Только чтение» и «Файлы чата». Выбор действует со следующего сообщения. Пункт «Как в настройках» возвращает общий режим. С него начинается каждый новый диалог.
- **Полный доступ на одно сообщение.** Выберите этот пункт в меню «Доступ», чтобы агент мог запускать команды без вопросов в рамках одного запроса. Сразу после отправки или добавления в очередь меню вернётся к прежнему режиму. Разрешение останется только у этого сообщения в очереди. Если вернуть его в поле ввода или повторить запрос, разрешение нужно выбрать заново. У обычной модели в «Чате» команды по-прежнему недоступны. Если bb не сообщает прежний режим сервера, со следующего запроса он спросит разрешение на команды.
- **Где работает агент.** Метка возле заголовка чата показывает, где главный агент будет работать с файлами следующего сообщения. Пока идёт работа, метка показывает место выполнения текущей задачи. Наведите на неё курсор, чтобы узнать подробности об открытой папке, файлах чата, копии проекта или собственном окружении bb.
- **Изменения рядом.** Каждый изменённый файл можно сравнить, принять или откатить.
- **Поиск в файле.** Нажмите `Ctrl+F` (`⌘F` на macOS) или лупу над файлом или сравнением версий. Регистр букв не важен. Счётчик показывает номер совпадения и общее количество. `Enter` переводит к следующему совпадению, `Shift+Enter` — к предыдущему. Редактор прокручивает текст до совпадения. Переходы работают по кругу. `Esc` закрывает поиск и возвращает фокус, агент продолжает работу. При смене вкладки поиск сбрасывается.
- **Поиск по проекту.** Нажмите `Ctrl+Shift+F` (`⌘⇧F` на macOS) или выберите **Текст в файлах** в окне быстрого поиска. Введите текст, регистр букв не важен. Выберите строку стрелками ↑ и ↓ и нажмите `Enter` или щёлкните по фрагменту. Редактор откроет файл и подсветит совпадение. Кнопка **Остановить** прерывает поиск и оставляет запрос в поле. `Esc` закрывает окно. Поиск идёт на компьютере без обращения к bb и модели. В выдаче до 200 строк из текстовых файлов до 4 МБ. Поиск пропускает двоичные файлы, секреты, папки сборки и исключённые пути. IDE читает `.gitignore` локально. После включения Git проверку выполняет он.
- **Правка файла.** Откройте файл проекта, нажмите **Изменить** и сохраните правки сочетанием `Ctrl+S` (`⌘S` на macOS). Точка на вкладке означает, что есть несохранённые изменения. При закрытии вкладки, проекта или окна можно сохранить правки, отказаться от них или отменить закрытие. Кнопка **Откатить** возвращает предыдущую версию даже после повторного открытия файла. Если файл изменил агент или другой редактор, нажмите **Сравнить**, чтобы увидеть разницу между версией на диске и черновиком. Скопируйте нужные правки, прежде чем перечитать файл с диска.
- **[Вкладки редактора](#вкладки-редактора).** Переключайтесь между кодом, предпросмотром документов и сравнением версий или закрывайте несколько вкладок сразу.
- **Форматы файлов.** Можно править доступные для записи текстовые файлы UTF-8 до 4 МБ. Редактор сохраняет BOM, переносы LF или CRLF и наличие или отсутствие перевода строки в конце файла. Файлы в других кодировках, файлы со смешанными переносами, секреты, символические ссылки, история Git и сравнения доступны только для чтения.
- **Переходы между правками.** Стрелки вверх и вниз над сравнением переводят к предыдущему и следующему блоку. Соседние изменённые строки образуют один блок. Полоска на полях отмечает текущий блок, а счётчик показывает его номер. В полях **«До»** и **«После»** видны номера строк в обеих версиях. Прочерк означает, что с этой стороны строк нет. При переходе файл и выделение остаются без изменений.
- **Проверка по блокам.** В разделе **«Изменено в проекте»** откройте текстовый файл. Выберите блок стрелками или нажмите на номер изменённой строки. **«Принять блок»** оставляет правку без перезаписи файла. **«Откатить блок»** возвращает прежнее содержимое только этих строк. IDE покажет следующий блок и запомнит ваши решения, даже если закрыть проект. Кнопки **«Принять всё»** и **«Откатить всё»** над сравнением действуют на оставшиеся правки в этом файле. Если файл изменился извне, IDE обновит сравнение и отключит действия с блоками.
- **На доработку.** Откройте правку агента, которая ждёт проверки, и нажмите на номер строки, в том числе удалённой. Чтобы выделить диапазон, нажмите на второй номер с Shift. Выберите **«На доработку»**, напишите замечание и нажмите **«В черновик»**. В исходном чате к тексту сообщения добавятся путь к файлу, номера строк до или после правки и ваш комментарий. Отправляете сообщение вы. Правка остаётся на проверке. Пока проект открыт, каждый чат хранит свой черновик и вложения.

#### Вкладки редактора

Нажмите `Ctrl+Tab`, чтобы перейти к следующей вкладке, или `Ctrl+Shift+Tab`, чтобы вернуться к предыдущей. На macOS тоже используйте Control. Вкладки переключаются по кругу в том порядке, в каком видны на панели. Если вкладка скрыта за краем окна, панель прокрутится до неё.

Щёлкните правой кнопкой по нужной вкладке или нажмите **…** в панели редактора для текущей вкладки. Выберите **Закрыть вкладку**, **Закрыть все, кроме этой** или **Закрыть все вкладки**. IDE спросит о каждом файле с несохранёнными изменениями. Если вы отмените закрытие или сохранение завершится ошибкой, вкладки останутся открытыми, а черновики сохранятся.

[Посмотреть пример с таблицей, отчётом и презентацией](#одна-таблица-два-документа).

#### От правки до коммита

- **Коммит.** Отметьте файлы и нажмите «Написать за меня». В поле сообщения появится черновик по шаблону команды (`[{task}] {message}`). Если номера задачи нет, введите его или нажмите кнопку ещё раз, чтобы пропустить. При подготовке черновика через bb история Git остаётся на компьютере. Текст можно поправить. По кнопке «Закоммитить» программа проверит изменения на секреты, метки конфликтов и отладочный код.
- **Ветки.** Нажмите на имя ветки вверху или Ctrl+B: найти, перейти, создать, обновить, отправить, влить, переименовать, удалить. Подробнее [ниже](#ветки).
- **Git Flow.** Значок с ветками слева: схема всех веток и путь правки по шагам. Подробнее [ниже](#git-flow-1).

### Работа с документами

В **Чате** прикрепите файл скрепкой. В режиме **Код** его можно перетащить из дерева **Проект**. Назовите нужный формат в запросе, например «Сделай в Word отчёт на одну страницу по таблице Заявки.xlsx». Чтобы сохранить исходник, укажите новое имя для результата.

Выберите модель с поддержкой вызова инструментов. Для создания и правки файлов дайте агенту доступ на запись. Устанавливать Microsoft Office для этих операций не нужно. При работе через bb набор инструментов зависит от агента на сервере.

| Формат | Что можно поручить агенту |
|---|---|
| Word (`.docx`) | Прочитать текст, подготовить отчёт с заголовками, таблицами и картинками, заменить фрагмент с сохранением оформления. |
| Excel (`.xlsx`) | Прочитать строки, создать книгу с несколькими листами, добавить строки, изменить ячейки и добавить формулы, например `=SUM(B2:B9)`. |
| PowerPoint (`.pptx`) | Прочитать текст слайдов, собрать презентацию с таблицами и иллюстрациями, исправить подписи на готовых слайдах. |
| PDF (`.pdf`) | Извлечь текст, создать PDF, объединить файлы, разделить, переставить или повернуть страницы, заполнить поля формы. Для правки текста попросите создать новый PDF. |

#### Одна таблица, два документа

На снимках показан учебный чат с вымышленными данными о записи в летние мастерские. Документы созданы встроенными средствами IDE и открыты в Windows.

**1. Проверьте отчёт в Word.** Введите запрос «Посчитай свободные места по каждой мастерской. Сделай в Word отчёт на одну страницу с таблицей и планом действий». Нажмите **Посмотреть** в разделе **Файлы для вас**. Чтобы уточнить цифру, выделите фразу в ответе и нажмите **Спросить об этом**. Цитата появится в черновике.

![Таблица и отчёт Word открыты в соседних вкладках. В черновике процитирована фраза о 12 свободных местах на астрономии](docs/report.ru.png)

**2. Подготовьте презентацию.** Приложите диаграмму в формате PNG и попросите «Сделай по таблице три слайда PowerPoint. На второй слайд добавь приложенную диаграмму». Проверьте слайд рядом с ответом. В очередь можно отдельно добавить приглашение для школ и листовку для родителей.

**3. Сверьте цифры.** Откройте по очереди таблицу, отчёт и презентацию, как на снимке ниже. Нажмите `Ctrl+Shift+Tab`, чтобы посмотреть отчёт, и `Ctrl+Tab`, чтобы вернуться ко второму слайду. В обоих документах свободны 12 мест на астрономии, 6 на дизайне и 4 на робототехнике. Чтобы оставить только презентацию, выберите **… → Закрыть все, кроме этой**.

![На втором слайде диаграмма с 22 свободными местами. Над ней открыто меню вкладок, а слева в очереди на паузе два запроса](docs/slides.ru.png)

#### Как открыть, проверить и сохранить файл

- В разделе **Файлы для вас** нажмите **Посмотреть**, чтобы открыть документ в IDE. Кнопка **Открыть** запустит приложение для этого формата, а **Показать в папке** покажет локальную копию.
- Ссылка **Скачать** в ответе открывает окно сохранения копии. Выберите новое имя или другую папку. Остальные ссылки на эти файлы открывают их в IDE. Это работает и в сохранённых ответах bb. Если картинки для галереи остались на сервере, а в ответе одна презентация PPTX, ссылка **Предпросмотр презентации** откроет её в IDE.
- В режиме **Просмотр** PDF и изображения (PNG, JPEG, BMP, TIFF, статичный GIF) открываются напрямую. В Windows Word и PowerPoint готовят страницы по локальным копиям DOCX и PPTX. Листы таблиц показывает панель Excel со своими элементами управления.
- Стрелки переключают страницы и слайды, `−` и `+` меняют масштаб, нажатие на проценты сбрасывает его. При переключении окон сохраняются страница, масштаб и прокрутка. IDE хранит последние результаты экспорта из Office в памяти и быстрее открывает их повторно. Если файл изменился, при возврате в IDE вы увидите новую версию.
- **Без Microsoft Office** для просмотра файлов Office и OpenDocument (ODT, ODS, ODP) можно установить LibreOffice на Windows, macOS или Linux. Если программа установлена в нестандартную папку, укажите полный путь к `soffice` в переменной `YUPHY_LIBREOFFICE`. Печатная разметка, шрифты и разбивка на страницы могут отличаться.
- Режим **Упрощённый** включается вручную для DOCX, XLSX, PPTX и их вариантов с поддержкой макросов. Можно переключать листы и листать слайды. На слайдах PowerPoint видны сгруппированные векторные рисунки и сохраняются ручные переносы строк. Шрифты берутся с компьютера. Часть оформления, диаграмм и объектов может пропасть.
- В режиме **Текст** нажмите `Ctrl+F` (`⌘F` на macOS) для поиска по извлечённому тексту. Если нет движка или автоматический просмотр отключён из-за метки загрузки из интернета, макросов или внешних данных, нажимайте **Открыть отдельно** только для файлов, которым доверяете.

**Ограничения форматов.** Встроенные инструменты не распознают текст на сканах и картинках. Старые `.doc`, `.xls` и `.ppt` нужно сначала преобразовать в современные форматы. Файлы с макросами (`.docm`, `.xlsm`, `.pptm`) доступны только для чтения. При правке книги встроенные инструменты сохраняют готовые диаграммы и сводные таблицы. Создание новых пока не поддерживается. На слайде выше использована готовая картинка.

### Темы и панели

- **Панели.** Три кнопки справа вверху независимо скрывают и возвращают левую панель (Ctrl+Shift+L), нижнюю панель и редактор (Ctrl+Shift+R). Вкладки остаются открытыми. При открытии файла редактор появляется снова. На macOS используйте ⌘ вместо Ctrl.
- **Терминал.** Ctrl+J открывает и скрывает терминал под рабочей областью. Чтобы изменить высоту, потяните за верхнюю границу. Терминал запускает команды в папке проекта и показывает вывод команд агента. Программы, которые задают вопросы или рисуют на весь экран, в нём не работают.
- **Оформление.** Справа вверху можно выбрать тему «Тёмная», «Светлая», «Полночь» или «Бумага». Значок окна берёт цвета акцента и панелей из темы, в том числе при предпросмотре своих цветов. В разделе «Настройки → Общие» есть образцы тем, переключатель анимаций и выбор языка.
- **Свои цвета.** В разделе «Настройки → Общие» включите «Настроить цвета вручную». Выберите элемент окна или тип ветки Git Flow. Подберите цвет ползунками или вставьте HEX-код. При необходимости программа подправит контраст для читаемости. Нажмите «Сохранить». Если снять галочку, свои цвета останутся в памяти. «Сбросить цвета» очистит только правки выбранной темы.

![Ручная настройка цветов интерфейса и Git Flow в теме «Полночь»](docs/themes.ru.png)

### Горячие клавиши

| Клавиши (в macOS ⌘ вместо Ctrl) | Действие |
|---|---|
| Enter / Shift+Enter | Отправить сообщение или поставить в очередь, если агент занят / начать новую строку |
| Ctrl+Enter при правке запроса | Отправить исправленный запрос или сохранить правку в очереди |
| Esc при правке запроса | Отменить правку |
| `@`, `/` | Добавить файл, выбрать команду |
| Ctrl+P | Найти файл, чат или команду |
| Ctrl+F | Найти текст в открытом файле или сравнении версий |
| Ctrl+Shift+F | Найти текст в файлах проекта |
| Ctrl+S | Сохранить правки в открытом файле |
| Ctrl+N, Ctrl+O | Создать чат, открыть папку |
| Ctrl+1, Ctrl+2 | Перейти в «Чат» или «Код» |
| Ctrl+Shift+L, Ctrl+Shift+R | Скрыть или вернуть левую и правую панели |
| Ctrl+B | Открыть список веток |
| Ctrl+L в истории Git | Перейти к ветке, метке или коммиту |
| Alt+←, Alt+→ в истории Git | Назад и вперёд по просмотренным коммитам |
| Ctrl+G | Открыть панель агентов |
| Ctrl+J, Ctrl+W | Показать или скрыть терминал, закрыть вкладку |
| Ctrl+Tab / Ctrl+Shift+Tab (включая macOS) | По кругу перейти к следующей или предыдущей вкладке редактора, включая предпросмотр |
| Esc | Остановить агента |

### Команда агентов

![Студия в теме «Бумага». Искра передаёт исправление Призме на проверку](docs/studio.ru.png)

*В демо Мята воспроизводит ошибку, Орбита поручает её исправить, а Искра передаёт результат Призме на проверку. Во время реальной задачи можно нажать на персонажа и просмотреть его шаги.*

В режиме **«Код»** включите работу командой в разделе **«Настройки → Команда»**. В новом чате выбрана основная команда. Если у вас уже была команда, её состав и настройки проверки сохранятся.

- Нажмите **«Новая команда»**, чтобы начать с исполнителя и ревьюера, или **«Копировать команду»**, чтобы взять за основу готовый состав. Дайте каждой команде уникальное название. Участники, модели, инструкции и число возвратов на доработку настраиваются отдельно.
- Под полем сообщения выберите команду или **«Без команды»**. Каждый чат запоминает свой выбор. Начатую работу завершит прежняя команда. Следующий запрос, в том числе из очереди, получит команда, выбранная к моменту запуска. Разовый полный доступ другой команде не передаётся.
- Команду можно переименовать. Если удалить дополнительную команду, её чаты и история сохранятся. Они продолжат работу в режиме **«Без команды»**, пока вы не выберете другой состав.

Дайте каждому агенту имя и инструкции, выберите модель или агента bb. Доступны три роли.

- **Пишет код**: меняет файлы и запускает команды.
- **Проверяет**: принимает работу или возвращает на доработку, сам ничего не меняет. Программа зовёт его сама после каждой сдачи.
- **Ищет**: смотрит проект и отвечает на вопросы. Хватит дешёвой быстрой модели.

Модель чата руководит командой. Она отвечает на вопросы, вносит мелкие правки и раздаёт задачи с условиями приёмки. Агенты передают друг другу файл `.digital-agent/<задача>/CONTEXT.md`. В нём рядом с отчётом и замечаниями проверяющего IDE записывает, какие файлы менялись и какие команды запускались. Можно проверить, какие тесты действительно запускались, поправить задание в начале файла и продолжить работу в новом чате.

- Прав у агентов не больше, чем у чата: их команды тоже ждут вашего разрешения.
- Одновременно работает только один агент.
- Команда тратит больше токенов, чем одна модель. Она окупается на крупных задачах и когда модель, которая пишет код, заметно дешевле. Для мелочи выберите под полем ввода «Без команды».
- В `.digital-agent` лежит свой `.gitignore`, поэтому git эти файлы не видит. Чтобы делиться ими с командой, удалите этот `.gitignore`.

**Студия (Ctrl+G).** В режиме «Код» откройте панель «Агенты». Пиксельные персонажи показывают, чем заняты главный агент, помощники, исполнители и проверяющие в текущем чате. Нажмите на персонажа, чтобы увидеть его шаги и ответы. Справа видны поручения и результаты работы, в том числе помощников bb, если сервер о них сообщает.

После изменения состава Студия показывает текущую команду. Если ответ ещё готовится, до его завершения видна прежняя команда. Нажмите **«Последний ответ»**, чтобы посмотреть работу прежней команды, и **«Текущий состав»**, чтобы вернуться. В старых чатах можно восстановить только тех участников, которые записаны в шагах ответа.

**Облики агентов.** Откройте **«Настройки → Команда»** и выберите участника. Выберите цвет и шлем или нажмите **«Новый облик»**, чтобы сменить всего персонажа. **«Исходный вид»** вернёт первоначальный облик. Нажмите **«Сохранить»**, чтобы увидеть результат в Студии. При смене имени, роли или модели облик сохраняется. Копия получает свой облик. IDE рисует персонажей на компьютере без запросов к модели.

**Токены за задачу.** Раскройте карточку под ответом или выберите **Агенты → Токены** для ответа, который сейчас показан в Студии. Каждый ответ считается отдельно. В карточке видны входящие и исходящие токены, если они известны, источник данных и расход участников за все запуски. Сумма по команде учитывается один раз. Помощники bb показаны отдельно, потому что bb уже может учитывать их в своих данных. Если расход неизвестен или данные неполные, это отмечено в карточке. Данные сохраняются вместе с чатом. Денежных оценок нет.

Кольцевая диаграмма показывает вклад каждого участника в известную сумму. Расход команды без разбивки по участникам отмечен отдельным сектором. Если модель работала одна и сообщила полную разбивку, видны входящие и исходящие токены. Для неизвестного и нулевого расхода сектор не рисуется.

**Результаты команд.** Нажмите на агента, чтобы увидеть команды текущего круга, их состояние и код завершения, если он известен. Ошибка остаётся видна, даже если следующая команда выполнилась успешно или проверяющий принял работу. Кнопка **«Все команды»** раскрывает список, а **«К шагу»** открывает сохранённый вывод без повторного запуска. Код 0 относится только к конкретной команде. Отмена, истечение времени и отсутствие запусков отмечены отдельно.

Когда агент свободен, кнопка **«Смотреть демо»** запускает диалог по сценарию об ошибке в поиске. Его можно приостановить, пройти по шагам и повторить. Если анимации отключены, демо начинается на паузе. Оно не обращается к моделям, не меняет файлы проекта и не попадает в чаты. Начало реальной задачи в этом чате закрывает демо.

**«Схема»** показывает, кому передали задачу и когда её вернули на доработку. Когда появятся поручения, откройте **«По времени»**, чтобы увидеть, кто когда работал.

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

Можно начать с пустой папки. Опишите первую задачу в чате. IDE начнёт запускать Git только после нажатия **Коммит → Включить Git для папки**. Выбор включает фоновые проверки и инструменты Git для этого проекта. Для нового репозитория выполните в терминале `git init`. Проверить состояние файлов можно командой `git status`. Для этих функций нужен Git от 2.23. При распространённых ошибках в чате появится подсказка, что делать дальше.

### Git Flow

![Слева черновик коммита для двух файлов, справа граф веток, сообщения, авторы, хеши и даты](docs/git-flow.ru.png)

Вверху вкладки виден следующий шаг для вашей ветки. Чтобы дать истории больше места, нажмите кнопку разворачивания рядом с лупой.

- **История** сохраняет заголовки колонок при прокрутке. Расширьте панель, чтобы увидеть ветки и метки, авторов и короткие хеши в отдельных колонках. Лупа ищет по сообщению, автору, ветке, метке и хешу в загруженной истории.
- **Перейти** (значок ветки, `Ctrl+L` в списке) открывает последний коммит ветки, метку, HEAD или коммит по хешу. Введите хотя бы четыре символа хеша. Для старых коммитов история откроется с выбранной ревизии. Нажмите на плашку ветки, чтобы увидеть её историю. Кнопка «Все ветки» вернёт общий граф.
- Клавиши `↑` и `↓` перемещают по коммитам, `Alt+←` и `Alt+→` возвращают к просмотренным коммитам. В карточке можно перейти к родителям и загруженным потомкам или нажать на файл, чтобы увидеть изменения. Во время просмотра файлы остаются на месте. Рабочую ветку меняет кнопка «Переключиться на».
- **Пересечения** находят коммиты, в которых менялись те же файлы, что и в ваших текущих изменениях или правках агентов на проверке. Откройте результат, чтобы увидеть общие файлы в начале списка и перейти в связанный чат. Кнопка **«Те же файлы»** у любого коммита с изменениями позволяет сравнить его с остальными, даже когда своих правок нет.
- Сравнение идёт на компьютере по точному совпадению путей. При переименовании учитываются оба имени, при слиянии — изменения относительно первого родителя. Совпадение путей ещё не означает конфликт. Чтобы искать глубже, загрузите более ранние коммиты.

- **Начать** функцию, исправление, релиз или хотфикс: программа возьмёт свежие коммиты с сервера и создаст ветку от нужного места. Следующую версию предложит по последней метке.
- **Завершить** сначала показывает весь план. Функция идёт в `develop`; релиз идёт в `main`, получает метку и возвращается в `develop`; хотфикс идёт в `main` и `develop` или в релиз, который готовится.
- **Слияние или pull request**: влить здесь или отправить ветку и открыть страницу GitHub, GitLab, Bitbucket или Gitea.
- **Само на сервер ничего не уходит.** После слияния программа спросит и назовёт, что именно отправит.
- **Конфликт посередине** не страшен: разрешите его, нажмите «Завершить», потом «Продолжить», и программа пойдёт с того же места.
- Имена веток берутся из настроек `git flow`, если они есть у команды. Без `develop` всё идёт от `main` и обратно, а «Включить Git Flow» создаёт эту ветку.
- Если шаблон ветки — `{type}/{task}`, введите `TASK-004` или `[TASK-004]`. Для функции получится `feature/TASK-004`. Даже если команда выделяет номер скобками в коммитах, в имя ветки скобки не попадут. Пока номер не подходит под шаблон, кнопка «Начать» недоступна.

### bb на сервере

bb – это IDE для агентов, которая стоит на сервере. Программа говорит с ней через её же команду `bb`, поэтому права и ограничения bb остаются в силе. Выбирается bb под полем ввода, там же, где модели, и в любой момент меняется обратно.

**Windows.** Чтобы смотреть изменения в локальной рабочей копии bb, установите Git for Windows. IDE найдёт Bash и при запуске из Git Bash.

- **Тот же проект.** Перед вопросом открытые у вас файлы уходят в закрытую папку на сервере (`~/.yuphy`), после ответа правки приходят прямо в ваши файлы, с кнопками «Принять» и «Откатить». При выключенном Git IDE копирует текущие файлы (до 60 МБ суммарно) и оставляет выбор версии при одновременных правках за вами. Если проверить исключения безопасно не удалось, передача остановится. После включения Git передаются только изменения. Программа спрашивает один раз на проект.
- **Что остаётся у вас**: всё из `.gitignore`, файлы, похожие на секреты (`.env`, ключи), файлы больше 20 МБ и история git. На ваш сервер git ничего не отправляется.
- **Тот же чат.** Модели и bb могут отвечать по очереди: каждому рассказывают, что сказали и поменяли другие.
- **Агенты и модели bb.** Список под полем ввода показывает всё, что есть на сервере: Codex, Claude Code и других, с их моделями и уровнями размышления. Другая модель продолжает ту же задачу, а другой агент начинает свою и узнаёт, о чём шла речь. Список перечитывается раз в час или по «Обновить модели bb».
- **Ветки и коммиты.** Сначала включите Git для папки. Попросите агента создать ветку или сделать коммит, и программа повторит то же самое в вашем репозитории: от вашего имени, с вашими хуками и без правок, которые агент не закоммитил. Ветку, которая у вас уже есть, она не тронет.
- **Вы и агент правите один файл при включённом Git**: разные места соединяются, а в одних и тех же строках остаётся ваша версия, пока вы не выберете.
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

Нажмите **«Проверить подключение»**. IDE покажет проекты и агентов и автоматически сравнит установленные версии команды и сервера bb. Если сервер не сообщает версию, рабочим подключением можно пользоваться. Проверка не устанавливает обновления. Вход через GitHub работает только в браузере. Программе нужен код.

Кнопка **«Скопировать отчёт диагностики»** копирует версии, операционную систему, способ подключения и результаты проверок. В отчёте нет адресов, ключей, имён, путей к файлам и содержимого чатов. IDE никуда его не отправляет.

Не открывайте ради этого порт bb в интернет: без обязательного входа кто угодно сможет выполнять команды на сервере. Если сервером пользуются несколько человек, сначала спросите владельца. Проверено с bb 0.52.

### Память проекта

`AGENTS.md` проекта все агенты читают перед каждой задачей. Если в работе выяснилось то, что пригодится потом (как запустить тесты с базой, почему принято решение, где подвох), агент предложит это записать. Предложение появится под ответом: снимите галочки с лишнего и нажмите «Записать». Без вас в файл ничего не попадёт: это указания для всех агентов.

- Записи идут в раздел «Память проекта». Его, как и весь файл, можно править руками.
- Агент может предложить и убрать запись, которая устарела.
- В команде предлагают исполнитель и ревьюер, но только по работе, которую приняли.
- Если в проекте есть только `CLAUDE.md`, записи попадут в него.
- Первый `AGENTS.md` для проекта напишет команда `/init`. Выключить предложения можно в «Настройки → Агент».

### Где что лежит

`~/.yuphy` (после перехода с «Цифрового агента» `~/.digital-agent`): настройки, чаты, навыки. Ключи и настройки MCP хранятся в защищённом хранилище системы: Keychain в macOS, шифрование под вашей учётной записью в Windows, Secret Service в Linux (`secret-tool`, пакет `libsecret-tools`). Если оно не отвечает, ключ попадёт в файл, доступный только вам, и программа об этом скажет.

### Если не получилось

**Обратная связь.** Нажмите **Обратная связь** внизу окна или откройте **Настройки → О программе → Обратная связь**. Сообщите об ошибке или предложите функцию. Проверьте текст, уберите личные данные и при необходимости исправьте версию или ОС. Кнопка **Открыть GitHub** передаёт текст из предпросмотра в адресе страницы. Он может остаться в истории браузера. Длинный текст скопируйте и вставьте в пустую форму. Публикацию вы подтверждаете на GitHub. IDE не прикрепляет файлы, чаты или журналы.

- **Прокси.** Добавьте в `~/.gradle/gradle.properties` (в Windows `%USERPROFILE%\.gradle\gradle.properties`) строки `systemProp.https.proxyHost=…` и `systemProp.https.proxyPort=…`.
- **Сборка не достаёт до сети.** Нужны `services.gradle.org`, `plugins.gradle.org`, `repo.maven.apache.org`, `dl.google.com`, а для Java ещё `api.adoptium.net` и `github.com`.
- **В пути к папке есть русские буквы** и сборка падает: перенесите папку, например, в `C:\yuphy`.
- **Окно не открывается.** Посмотрите `~/.yuphy/log.txt`. На старой видеокарте или в виртуальной машине задайте переменную `SKIKO_RENDER_API=SOFTWARE`.

### Для разработчиков

В [руководстве для участников](CONTRIBUTING.md#как-помочь-проекту) описано, как сообщить об ошибке, предложить функцию, запустить программу у себя и подключить тест.

### Лицензия

yuphy IDE — свободная программа под лицензией [GNU GPL только версии 3](LICENSE). Её можно использовать, изучать, менять и передавать другим. При распространении изменённой версии предоставьте соответствующий исходный код на условиях той же лицензии в порядке, предусмотренном GPL. Гарантий нет.

**Укажите автора.** При распространении кода, на который действует [NOTICE.md](NOTICE.md), или сборки с таким кодом, в том числе с изменениями, сохраните подпись **yuphy IDE — Abibulla Akimov** в самих материалах или в правовых уведомлениях программы (пункт 7(b) GPL). Можно добавить своё имя. Если вы просто создали файл в IDE, подпись не нужна.

Для ранее распространённых копий, включая версию 1.4.0, условия остаются прежними.

© 2026 Абибулла Акимов. Чужие библиотеки и шрифты перечислены в [THIRD-PARTY.md](THIRD-PARTY.md).
