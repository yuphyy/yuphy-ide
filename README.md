<img src="icons/icon.png" width="96" alt="">

# yuphy IDE

[**По-русски**](#по-русски) · [Download 1.11.0](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.11.0) · [Start](#start) · [Features](#what-it-can-do) · [Agent Workspace](#parallel-tasks) · [Pull Requests](#pull-requests) · [Releases](https://github.com/yuphyy/yuphy-ide/releases)

**yuphy IDE is a free desktop app for working with coding agents on Windows, macOS and Linux.** Give each agent a separate Git branch, [test their changes together](#required-checks) and decide which version to accept. You can also start with one chat or work on documents without opening a project.

Connect [Codex CLI](#codex-cli), a [bb server](#bb-on-a-server) or an OpenAI-compatible provider such as Z.ai (GLM), DeepSeek, OpenAI, OpenRouter or Yandex AI Studio. For local models, use Ollama or LM Studio. The IDE has no ads or telemetry and requires no yuphy account.

![A pinned booking chat in the Daybreak project, Workshop.kt in the editor and four agents in Studio](docs/screenshots/window.png)

*In this sample project, a guest could book two seats when only one was left. Follow the links in the chat to the fix and its test. Studio shows who reviewed the change. The conversations and token counts are examples.*

**Try Agent Studio without a model key.** Switch to **Code**, press `Ctrl+G` and choose **Watch demo**.

Made by people for people. Powered by Abibulla Akimov · [Moving from Digital Agent](docs/INSTALL.md#coming-from-digital-agent) · [Changelog](CHANGELOG.md) · [Contribute](docs/CONTRIBUTING.md)

## Start

See [INSTALL.md](docs/INSTALL.md) for installation, updates, removal and troubleshooting.

### Windows

Download `yuphy.exe` from [the latest release](https://github.com/yuphyy/yuphy-ide/releases/latest). The executable is unsigned. [Verify the download](SECURITY.md#check-a-download) before opening it. No installation is required.

### macOS, Linux and Windows with Node.js

Use Node.js 18 or later.

```
npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.11.0/yuphy-ide-1.11.0.tgz
yuphy .
```

`yuphy .` opens the current folder as a project. Run `yuphy` to launch the IDE. On Windows x64, Linux x64 and Macs with Apple silicon, the first launch downloads the app and verifies its checksum.

On Intel Macs, Windows ARM64 and Linux ARM64, the first launch builds the app locally. Allow several minutes and about 1.5 GB of disk space.

<details>
<summary>Run from source or build an installer</summary>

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

**One exe.** Double-click `launchers/make-exe.bat` on Windows. The script creates `yuphy.exe` with its own Java runtime in the project root. The first start takes a little longer, while it unpacks itself into `%LOCALAPPDATA%\yuphy`.

</details>

Open **Settings → Models** with `Ctrl+,` (`⌘,` on macOS). Choose a provider, supply a key if required and select **Check the connection**.

Open **Connection capabilities** under the model name to see what the current settings and adapter allow. This view sends no request. Image input and tool calls are separate capabilities. **Check the connection** sends a test request and may use your quota. For a specific model, select its exact ID. Remove a conflicting `model` from additional request fields before retrying.

## What it can do

| Goal | Where to start |
|---|---|
| Work with a model | [Connect Codex CLI](#codex-cli), [resume a bb chat](#resuming-a-bb-chat) or choose a model in the chat. |
| Keep project history | [Pin and organize chats](#organizing-chats), [export Markdown or PDF](#exporting-and-restoring-chats) and restore archived conversations. |
| Review a fix | [Set permissions](#project-files-and-permissions), inspect the edits and [select files for a commit](#from-edit-to-commit). |
| Divide the work | [Assign team roles](#a-team-of-agents) or [run tasks in separate branches](#parallel-tasks). |
| Work with documents | [Turn a spreadsheet into a report and slides](#working-with-documents) and preview them in the editor. |
| Coordinate agents | [See which files overlap](#task-overlaps), [set dependencies](#task-dependencies) and [share a progress summary](#shared-context). |
| Check the combined result | [Build a trial candidate](#trial-integration), [run project tests](#required-checks), [request an agent review](#agent-reviewer) and [decide whether to accept it](#conflicts-and-acceptance). |
| Prepare a pull request | [Inspect the branch graph](#git-flow), then [draft a request for your Git server or check a GitHub PR](#pull-requests). |

### Parallel tasks

**Tasks → Plan a task** works in a local folder even before you set up Git or a model. Save a title and goal, set priority and an optional date, then add dependencies or open **Specification**. **Assign** selects the worker, team and optional reviewer for the next confirmed run. Choose a different connection or model for independent review. Saving a plan sends nothing.

Open **Tasks → Team dashboard** to see who owns each task, what it is waiting for and which checks are missing. Filter the current project by team, assignment, run model, priority, dependencies, review or CI. **Evidence** separates manual checks, candidate tests, cached PR data and the human decision. **Ready for review** opens a preview. You choose whether to send it.

Pause an approved development run in **Execution** or **Studio**. A started action can finish. **Resume** rechecks the assignment, access, approved version and commit before the next step. **Stop** ends the run. Review and accept changes separately.

When the folder is a Git repository, enable Git and choose **Link workspace…**. Check the base and branch, then confirm. The task keeps its ID, draft and history. Approve the specification, resolve dependencies and check access in **Execution** before starting. A new date or priority leaves the approved version and its checks intact.

If a local task record is unreadable, the board shows a warning and continues listing available tasks. Check the `task-links` folder in the IDE data directory. Keep the original records for recovery.

**Agent Workspace** lets two agents work on the same file in different branches. In **Code**, enable Git in **Commit**, open the repository root and choose **Tasks → New task**. Enter a goal and a local branch or commit. Git creates a new branch and folder from that commit. Your uncommitted changes stay where they are.

**Tasks → Task builder** lets you describe the result in plain language or fill in a form. You can also import a UTF-8 TASK.md with a title, goal, requirements and acceptance criteria. Review the form before approving. Export writes a new file. To get suggestions from a model, select a connection, preview the request and send it once. Apply or dismiss each suggestion yourself.

In **Skills**, check the worker and reviewer destinations before approval. When Codex CLI lists a model already entered by hand with different capitalization, the menu shows it once. Saved assignments keep their exact model IDs.

Link every mandatory requirement to a required check. Choose who receives each project file, note or skill. Both roles see the specification. Review the previews under **Overview** and confirm the version. You can still open a simple task without a specification.

Choose **Approve and start** or open **Execution** on an existing task. Select the worker and check its access before starting. The chat keeps the history and any questions. Approval alone sends nothing.

For a dry run, open **Execution → Preview a coding plan locally** on an approved local task with one worker. Pick a criterion and enter a signature such as `normalize(int)`, a relative path or an exact line range. **Build local plan** shows the model, references, restrictions and estimated input size. Resolve ambiguous definitions before continuing. The preview uses local Git and reads files. It never calls a model or runs tests. A saved fingerprint records no source text and grants no access. Switch preview off for the regular run.

With **Text preparation**, open **Exact edit** and choose the implementation lines. **Prepare request locally** shows the worker brief and selected code. Paste a reply for a local check or choose **Send once** to contact the selected model. A single replacement uses two unique markers. Strict JSON can also include selected call sites in up to two other files. Review the entire diff and apply or decline it together. In restricted mode you can only review the proposal. No tests or commits run automatically.

**Check before commit** runs a command you enter in the local task folder. Review the command, timeout and output files before allowing one run. The process can write files and use the network. A zero exit code alone leaves the selected tests unconfirmed. Compare with a baseline on the clean tree. [Runner instructions](docs/AGENT-PROFILES.md#working-checks). Commit and integration checks stay separate.

For one line, enable [**Repair from diagnostics**](docs/AGENT-PROFILES.md#diagnostic-repair). Reproduce a failing test, inspect the proposed fix and run the same check again. Up to two corrections use the same selected model. You confirm each request, edit and command. The IDE stops on repeated failures, stale files or insufficient budget. Compare all edits before committing.

After a restart, **Check last edit** compares the files with the saved versions. **Undo this edit** requires separate confirmation. It restores only the unchanged results of that attempt. To inspect conflicts, use **Compare** in the task card. [Limits and examples](docs/AGENT-PROFILES.md#exact-edit).

**Settings → Team → Agent profiles** checks Markdown locally. Try the [helper](docs/examples/agents/api-finder.md), [worker](docs/examples/agents/java-developer.md) and [reviewer](docs/examples/agents/java-reviewer.md). Save a personal copy or a project copy under `.yuphy/agents/`. Confirm its version in the task preview. See the [profile guide](docs/AGENT-PROFILES.md) for role limits, skills and version checks.

If **Start development** is blocked, check the agent and team named in **Execution**. **Fix connection** opens that team member. Choose **the model of the chat** or an available local connection and save. You can also choose **Solo** in **Skills** and approve the updated specification. Fixing a connection does not start a run.

**Automatic review** is off by default. For a direct run, choose whether to send the approved review materials, filtered commit diff and check results to a read-only reviewer. Enable rework and repeat review separately. Only failures on required criteria can trigger a return. A task with uncommitted changes pauses. Inspect and commit the files, then choose **Continue with review**. Each explicit start has its own limits. Usage is checked between turns, so a single turn can exceed the budget. The dollar estimate uses your rate per million tokens.

<details>
<summary>Choose a worker, a reviewer and a limit on rework</summary>

![A monthly report task with automatic review and rework enabled. Another review after rework is optional](docs/screenshots/task-run.png)

</details>

Open **Specification → Acceptance** to see what each criterion needs. Record manual evidence, confirm a command or request an independent review. Commands use your system permissions. A combined criterion needs all three. For criteria scoped to a combined candidate, first accept the individual results for comparison. Run the matching commands in the candidate checks and complete the candidate checklist. Confirm the local merge separately.

Choose a model and team, check permissions and send the draft in the task chat. Repeat for another task. Use **Tasks** to switch, stop one agent, open Agent Studio or check command results. After a restart open **Tasks** in the original project. Interrupted local answers stay stopped.

**Review** compares files with the starting commit. Use **Agent edits** to review individual blocks, then commit the selected files in the task folder. Check both branch names and confirm the local merge. Both folders must be clean. If branches diverged, Git 2.38+ checks for conflicts before the merge. You can leave the result unmerged.

Use **⋯** on the task card to rename it on the board, stop a run, archive or delete the task. To keep the folder, archive the task. **Delete task** checks the closed folder for changes, including ignored files. Confirming removes the card and folder. The local branch and saved chat stay on disk unless selected separately. Branch deletion requires another local branch containing its commits to be checked out in the original project. Attachments and specification records remain.

Task chats use local Git worktrees and the IDE’s own tools. A separate action in **Details** can send an approved task to bb on this computer. Remote copies and user-configured MCP servers are unavailable for worktrees. Branches share Git data. Shell commands run with your system permissions and can reach outside the folder. Use **Read only** or review each command when needed.

Choose **Local MCP** under a task message. Enter a relative path such as `src/Main.kt` and a page number. **Check locally** screens the file from the latest commit. Review the branch, commit and lines, then confirm once to see the page or count its characters. The page stays in this window. Nothing goes to the model or an external server. Only UTF-8 TXT, MD, KT and JAVA files up to 256 KiB qualify. Pages cover 40 lines and at most 8,000 characters. A possible secret anywhere in the file blocks the check.

In a regular chat, you can check a single configured server. **Settings → MCP servers** can start programs or contact servers even during a check. Only configure servers you trust. A one-time approval covers one call. Changing access, reconnecting or refreshing the tool list clears approval for that connection. Switching back to the previous mode does not restore it. When prompted again, review the request before allowing it.

**Check a bb folder.** In bb settings select a registered machine and **With what is open here**. In **Tasks → Details**, choose the connection. On Windows, enter the exact WSL2 distribution if the machine runs there. Choose **Check folder**. The check needs an existing ready bb environment for that exact worktree. It does not create one, upload files or start an agent. An unavailable or changed link needs a fresh check. bb 0.51 and 0.52 cannot enforce read-only access in that folder.

**Before using WSL2**, check the task folder in your chosen distribution. The WSL2 check uses `PATH=/usr/bin:/bin`. Run `PATH=/usr/bin:/bin git --version` in WSL2 to check the same Git executable. Run `git rev-parse --show-toplevel`, `git rev-parse --path-format=absolute --git-common-dir`, `git branch --show-current` and `git rev-parse HEAD` in that folder on both sides. The paths must identify the same Git directories. Branch and commit must match. A Windows drive path in a worktree’s `.git` file may be unreadable to Linux Git. Relative worktree links require compatible Git versions on both sides. If either check fails, stop. The IDE leaves Git configuration and the original files untouched.

**Run a task in bb.** Choose an agent and model in bb settings. Approve the specification for one worker, resolve dependencies and start with a clean task folder. After checking the folder, choose **Preview task for bb**. Check the branch, model, text and permissions. The IDE sends the displayed text once, without chat history, attachments or a project copy. The agent can access the folder directly. Read-only and edit-only modes are blocked. Even with “Ask”, bb’s `accept-edits` can run commands in the workspace without asking each time. Only allow that mode or full access if you trust the task. This action does not start automatic review.

**After a disconnect**, use **Continue monitoring** in Details for the original thread. This only reads its status and history. The IDE checks that the machine and environment are active, the folder is still a Git worktree and the thread is available. Even an idle thread needs confirmation that its queue is empty and background agents have finished. If the ID is missing, check in bb before unlocking the task manually. A lost connection or manual unlock does not stop the agent. Review the local diff, tests and acceptance criteria before accepting changes.

![Three Daybreak tasks with separate branches and links to each chat, review and command results](docs/screenshots/tasks.png)

*Daybreak is a sample project.*

### Task overlaps

Two tasks changed `src/booking.js`. Both also plan to edit the same test. **Tasks → Overlaps** shows those matches separately. The agents keep working while you decide whether to compare their changes.

![The two booking tasks share a changed file and a planned test. The order form only shares a planned path](docs/screenshots/overlaps.png)

<details>
<summary>Specify a scope and interpret the results</summary>

In **Tasks → New task**, optionally list one relative path per line. Use `src/booking/` for a folder or `src/booking/Order.kt` for a file. Plans stay on this computer and do not change agent permissions.

**Tasks → Overlaps** lists pairs of tasks in the project. **Review** compares each task with its own starting commit. A confirmed overlap means both tasks changed the same path, even on different lines. A potential overlap involves at least one plan. Failed Git checks appear as unknown. An empty result means no shared paths were detected. Only a merge check can establish a Git conflict. Run tests to check how the changes work together.

The open panel checks paths in the background, including uncommitted changes, deletions, both names of a rename and eligible new files. Use **Refresh** for an immediate check after external edits. Undoing all changes to a file removes the actual match. A planned overlap can remain. Agents keep working.

</details>

### Task dependencies

In **Tasks**, open **Dependencies** on the task that needs another result. Choose **Add dependency** beside the task it should wait for. In Daybreak, the ticket count check depends on the last seat fix. **Open task** takes you to the original chat.

![Ticket count waits for a rejected result from Last available seat. The order form stays independent](docs/screenshots/dependencies.png)

A finished reply still needs review. Open **Review**, check the files and command results, then **Accept result** or **Reject result**. Commit file edits before accepting. A confirmed local merge also records acceptance for a successfully reviewed result. The decision alone leaves Git untouched. Only accepted results can clear a chain of dependencies. A new reply, changed commit or uncommitted edits require another check.

**Dependencies → Unlink** removes a link. **⋯ → Archive** keeps the branch, folder, chat and links of a closed task. You can restore it. Archiving or removing a predecessor leaves a visible broken link. Links stay on this computer and only affect readiness. You choose when to start or stop agents.

### Workflow

Open **Tasks → Workflow** and add local tasks with approved specifications. Choose which earlier steps each one needs. For example, check the API and the client independently, then require a tested candidate with those sources in order. If Git merges both changes but the protocol test fails, the final decision stays blocked. Correct the source in its own task, approve the new commit, build and test a new candidate, then start a fresh run. [Execution and recovery](docs/AGENT-PROFILES.md#workflows).

### Shared context

In a local worktree chat, write a request without attachments. Open **Shared context → Enable → Preview**. Check the recipient and the exact snapshot. **Send draft and snapshot once** sends it to the lead model with this request. Sharing starts off. Enabling it applies to this project and survives restart. Ordinary sends, queued messages and retries never attach a snapshot.

![Preview of the other Daybreak tasks before sending a request](docs/screenshots/shared-context.png)

The snapshot includes up to six other tasks, direct dependencies first. It lists goals, progress, dependencies, human decisions, command counts and up to six planned and six changed paths per task. It has a source, a UTC timestamp and a 6,000 character limit. **Refresh** reads local data at most once every five seconds. A preview expires in five minutes.

The IDE filters known secrets and omits conversations, instructions, attachments, file contents and command output. Check names, goals and paths for private information before sending. The snapshot grants no permissions. **Disable** stops future sharing. A provider may retain or quote data it has already received.

### Trial integration

With Git 2.38 or newer, open **Tasks → Check compatibility**. Pick a local target branch, add at least two tasks and set their order with **Up** and **Down**. Each source must be committed, clean and accepted in **Review**. The target may have local edits. Only its selected commit goes into the trial.

Choose **Build trial candidate**. A conflict stops the trial at that step and shows the branches and paths. Otherwise Git checks out the candidate in a separate temporary folder. You can see the commit, tree and changes against the target. This checks Git compatibility only. It runs no project tests, changes no branches and pushes nothing.

![Two Daybreak tasks merge without conflicts in a detached worktree. Tests have not run](docs/screenshots/trial.png)

Reopen the panel or use **Refresh** to recheck the saved result. Each project keeps one candidate until you confirm **Remove temporary folder**. If the folder has changed or its ownership is uncertain, inspect Git worktrees and keep any local files before trying again.

### Required checks

**Two branches can merge cleanly and still break the app.** One agent renames the API field `seats` to `free`. Another agent writes a client that reads `seats`. Here’s what the same check shows before and after the client is updated.

| Client reads | `python3 -B verify.py` | What happens to `main` |
|---|---|---|
| `seats` | Exit `1`, `KeyError` | Acceptance is blocked. The branch stays unchanged. |
| `free` after a fix | Exit `0` | The new candidate still needs review and explicit confirmation. |

<details>
<summary>See both attempts in the IDE</summary>

![The most recent candidate was accepted locally after exit code 0. The earlier attempt exited with code 1 and was not accepted](docs/screenshots/trial-history.png)

*History from a local Git and Python example. The newest attempt comes first. Each candidate has its own commit.*

</details>

In the trial panel, enter 1–12 commands you trust, one per line, and set a timeout of 1–3,600 seconds per command. Git and command access must be enabled for this project and the selected tasks.

**Review commands** shows the exact list and working folder. **Confirm and run** starts them there in order. The shell has your system permissions and can reach outside the folder. Run only trusted code. Keep secrets out of commands and output. The IDE stores commands and a short, filtered output locally.

Agent commands and checks inherit selected system and development variables. If a build needs a custom variable, run it yourself in a trusted terminal. See [Security](SECURITY.md) for limitations, download verification and private reporting.

The first failure, timeout, cancellation or missing exit code blocks acceptance. Once every check returns `0`, inspect the files and results. Mark the review complete, then choose **Accept verified candidate**. Check the local branch and commits before confirming. The original checkout must be clean and on the selected target. Git advances that branch to the tested commit without pushing.

![Successful checks for the Daybreak candidate and the separate local merge confirmation](docs/screenshots/gate.png)

Reopening the panel keeps the report. Enter and confirm the checks again before accepting. If a branch tip, task order, candidate tree, command list or timeout changes, remove the old candidate and build a new one. Save your files first. Even ignored build output blocks removal until you move or clear it yourself.

### Agent reviewer

The syntax check passes, but the form reads `count` from a function that now returns a number. Ask a reviewer to look for mismatches like this in the trial candidate.

1. Under **Check compatibility**, choose a model or a team reviewer. Use a configured API or Codex CLI.
2. Open **Preview review**. Check the instructions, commit IDs, diff and recorded command results for private data. Goals are included only with **Shared context** enabled. The IDE omits chat history, attachments, command output and files it cannot safely share.
3. Choose **Send once for review**. The reviewer has no tools to edit files or run commands. **Add to draft** quotes a suggestion in the selected source task. You can edit or discard it before sending.

![A demo provider flags a possible API mismatch at order.js line 2 when the integration test fails](docs/screenshots/reviewer.png)

The IDE stores the latest report locally with the model, time and candidate commit. Refresh after changes. A different candidate or check run makes the report stale. Always verify suggestions yourself. You still need passing checks and human confirmation.

### Conflicts and acceptance

**Tasks → Check compatibility** shows what to do next. Read the source tasks in order. Each row shows the agent's progress, the decision on that task and its dependencies. The summary separates common paths, Git conflicts, checks, agent feedback and your decision.

![Two Daybreak tasks conflict in booking.js. The user can draft a question for either task](docs/screenshots/conflict.png)

- **Draft question** opens the selected task with an editable quote. Inspect it before sending. A conflict stops the trial. Later tasks do not receive questions about that conflict.
- **Files and commits** shows exact revisions. **View diff** compares the current candidate with its pinned target locally. The preview uses the reviewer's file and size limits. Check omitted files in Git before deciding.
- **Return for changes** keeps the files and prevents acceptance of that candidate. Have the correction made in the chosen task. Inspect and accept the revised task result. Confirm removal of the old temporary folder if one exists. Build a new candidate and run every required check again.

**History** keeps summaries of the last 20 earlier attempts locally. Opening a past result cannot start a command or authorize a merge.

### Pull Requests

For a Git server without a platform API, choose **Pull Requests → Platform → Git + Web**. Prepare a draft offline, switch tabs to inspect the changes and come back to your text. The IDE keeps edits in memory until you close the project. Copy the draft first if you need it later.

![A local draft for feature/monthly-report into main, with a commit, a checklist and a link to the web form](docs/screenshots/git-web.png)

Confirm the push separately. Submit the request in your browser and check reviews and CI on your site.

<details>
<summary>Use SSH or HTTPS without a platform API</summary>

1. Open the existing checkout or choose **Clone repository** in the project menu. Use a trusted address without a password or token. Sign in through your system SSH agent or Git credential manager. Enable Git in **Commit**.
2. Select the remote and a local target branch. Check both fetch and push addresses. Choose **Git** for Git commands alone or **Git + Web** for browser links. Save, then test the connection on your company network. Fetch reads the selected target. Updating a clean checked-out target needs separate confirmation and a fast-forward.
3. Enter your HTTPS site including any port. Copy paths from your own site and replace values with placeholders. For example, `/{namespace}/{repository}/pull-requests/new?source={sourceBranch}&target={targetBranch}` is just an illustration. `{host}` is the web host, `{namespace}` includes all groups, `{project}` is the first group. Other pages may use `{commit}`, `{taskId}` or `{prId}`. Check the example and the actual destination. Leave unsupported pages blank. Authentication stays in your browser.
4. Commit your changes, choose a task or the current branch and click **Prepare**. Review the files and checks. After switching branches in a terminal, refresh Pull Requests. If the comparison changes, copy any text you need before replacing the old draft. The IDE rechecks the published source and target commits before opening the creation form. Paste the new request number and link into the IDE.
5. A linked request stores a local snapshot. Set its status manually and verify CI, reviews and merges on the site. Git ancestry alone cannot identify squash or rebase merges. You can quote feedback in the linked task draft for the recorded commit and review it before sending.

Automatic Git checks and AI editing start off. Enabling polling checks Git every 90 seconds while the tab is visible. AI editing requires a separate preview and confirmation for the selected model. Only send text allowed by your company.

</details>

Open **Pull Requests → Checks** to see which CI jobs passed for the selected GitHub request. Local commands and GitHub checks have separate results.

![GitHub pull request 3 in yuphy IDE with successful Windows, macOS and Linux checks and a skipped release job](docs/screenshots/pull-requests.png)

<details>
<summary>Connect GitHub CLI, review changes and publish a pull request</summary>

Enable Git in **Commit**. Install GitHub CLI and sign in to GitHub.com using `gh auth login` in your terminal. Open **Pull Requests** from the left rail, Git Flow or a task. Choose a repository if there are several HTTPS or SSH remotes. The tab reads the existing GitHub CLI session. No token goes into IDE settings.

Search loaded requests by number, title, author or branch, filter by task, agent or CI, and open the files, commits, checks, discussion and merge decision. Use **Load more** for older requests. The visible tab refreshes every 90 seconds when idle. A failed refresh leaves cached results marked as such. Check GitHub for complete history and large patches.

For a new PR, commit changes in the local task and sync the destination branch in the main checkout. Select the source remote and review the commits. Pushing the task branch, creating the PR, publishing comments and merging each require separate confirmation. A review comment can become an unsent chat draft. Treat external text as untrusted. Merge checks use GitHub's current revisions, permissions, rules and CI. Local command history and file overlaps are separate signals. A GitHub merge leaves local branches and worktrees in place.

</details>

### User guide

<details>
<summary>Chats, models, permissions, editing and commits</summary>

[Message queue](#requests-and-the-queue) · [Editor tabs](#editor-tabs) · [Themes](#themes-and-layout) · [Keyboard shortcuts](#keyboard-shortcuts) · [bb chat recovery](#resuming-a-bb-chat)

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

Each project has its own chat list. Hover over a conversation and open **…**. In this example, a pinned chat in **Workshops** holds a stargazing plan for 12 guests.

![The Workshops folder with a pinned chat and its menu open to the Markdown, PDF and archive commands](docs/screenshots/chats.png)

| To do this | Choose |
|---|---|
| Keep a conversation at the top of its group | **Pin**. Choose **Unpin** to return it to date order. |
| Create a folder with this chat in it | **Move to folder… → New folder…**. Type the name and press Enter. |
| Move the chat again | **Move to folder…**, then a folder name or **No folder**. Empty folders disappear. |

Click a folder name to collapse or expand it. Click the pencil beside the name to rename the folder. These folders organize conversations inside the IDE and leave project files in place.

#### Exporting and restoring chats

Long table cells continue on the next page of a PDF. If the IDE cannot save changes to a chat, it warns you and keeps the project open. Check disk space and folder permissions, then try closing again. If the history is unreadable, look for a `state.broken*.json` backup in the chat folder.

1. **Save a local copy.** Open **… → Export to Markdown** for editable text or **Export to PDF** for a document to share or print. Choose a new file name. The copy includes messages, clarifications and file names. It leaves out attachments, internal steps and tool logs. The IDE masks recognizable secrets and keys it can read from configured connections. Export does not follow links or load pictures. Review the text before sharing.
2. **Archive the chat.** Once the answer is complete, choose **… → Archive**. The archive icon appears beside **New** when the archive contains a chat.
3. **Bring it back.** Click the archive icon and open **… → Restore**. Sending a new message also restores the conversation. You can read or export an archived chat without restoring it.

![The archived stargazing chat with Restore in its menu and the exported Workshop.pdf open alongside the conversation](docs/screenshots/archive.png)

#### Requests and the queue

Unsent text is saved locally per project and chat. Restoring a draft never sends it. Known secrets are masked. Attachments, the temporary queue and one-time permissions are excluded. Check the text and reattach files before sending.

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
2. In **Settings → Models**, add a model and choose **Codex CLI**. This checks sign-in and reads the catalog with `codex debug models` without sending a chat message. Choose a model from the list or enter an ID. With `default`, the CLI chooses the model and reasoning.
3. Save and open the model menu below the chat input. **Refresh Codex CLI models** updates the saved list for that connection. You can also refresh in settings. The list may include built-in entries. Your account determines what actually runs. Models on bb are separate.
4. **Check the connection** sends a short request using your Codex allowance. Save and select the model below the chat input. Try “Explain this project” with read-only access.
5. Choose a listed model to see its reasoning levels. For a manual ID outside the catalog, levels marked **Manual** are unverified. Under **Execution**, the worker and automatic reviewer can use different levels. Save the choices for the task or project.

![Settings → Models with Codex CLI selected, the default model and the Check the connection button](docs/screenshots/codex.png)

![A draft asking which field the client expects, with a Codex model, very high reasoning and read-only access selected](docs/screenshots/codex-chat.png)

*This draft has not been sent. The available models and reasoning levels depend on your CLI catalog and account.*

<details>
<summary>See the settings with the model list loaded</summary>

![A model from the local CLI catalog with the selection and refresh buttons and the reasoning level](docs/screenshots/codex-models.png)

</details>

The IDE passes the conversation and available tools to the local CLI. Codex uses your sign-in and contacts its model service. The IDE never asks for your Codex credentials. Each step uses an ephemeral `codex exec` process with a read-only sandbox and without your CLI configuration. The IDE manages chat history, permissions, edits and undo. Results appear after each step. If your CLI does not support `--ignore-user-config`, update it before use.

**Load models** checks sign-in and reads the catalog. **Check the connection** sends one small request that uses your quota. You can stop waiting. The check passes only for a single `check` call with `word = ok`. The time and requested model refer to this session. With `default`, the exact model is up to the CLI. An idle agent can still have a failed check.

If Codex CLI reports a permission error, look for the OS error code and the affected resource. The IDE can identify the Codex profile, temporary folder, response schema or Windows sandbox when the CLI provides enough detail. If the resource is unknown, check access in the same user session. Keep system protection enabled.

If Codex cannot use the selected model, try `default`. For a 403 response, check your account permissions and network or proxy restrictions. For a sign-in error, run `codex login status` and sign in again if needed.

#### Resuming a bb chat

If the connection drops while reading the log or status of an existing task, the IDE retries the read for up to ten minutes. It keeps your place in the log and never resends the prompt during reconnection. Press **Stop** to stop waiting. A sign-in or permission error needs your attention right away.

If the IDE cannot reconnect or a document fails to download, open the task in bb to check its status. Choose **Continue** in the original chat to retrieve the result without resending your prompt.

If bb reports a different project, computer or folder, check the original task and restore the original connection before continuing. If a command has no exit code or the log ends mid-turn, check the result in bb. **Continue** reads the log again without running the command a second time.

- **bb confirmed delivery.** Each clarification stays between the replies where you sent it, even after you reopen the project. You don’t need to send it again.
- **Delivery is uncertain.** The IDE pauses the queue and puts the clarification first. Check whether the agent has already acted on it. If so, remove it from the queue before you resume.

In this example, the connection dropped after three clarifications about an astronomy workshop. After reconnecting, the test agent included all three details in the invitation — the telescope, the 12 remaining places and the start time.

![A resumed bb chat shows three messages marked Your clarification and the finished workshop invitation](docs/screenshots/resume.png)

#### Project files and permissions

- **Start a Git task.** If the folder has no repository, open **Commit** for setup instructions. Create the first commit before starting a worktree. A remote is optional for local tasks.
- **Read and edit.** Click the file before using Ctrl+Home or Ctrl+End (Command on macOS). Search shows the line and column. A minus sign marks a removed line. Expand **Viewing** to see a restriction. After restoring write access, use **Check again**. A read-only text file can be copied to a new name in the project.
- **Before sending.** Check the name, type and size. **Preview** shows up to 2,000 characters of the selected lines locally for UTF-8 files up to 64 KiB. Removing it leaves the file intact. For bb tasks bound to a worktree, remove all attachments.
- **Analyze files.** Attach a file, type a question and choose **Analyze files → Preview locally**. Check the recipient, selected lines or PDF pages, omissions, estimated tokens and request size. **Show source** lets you inspect the proposed data. Only **Confirm and send** starts this analysis. Ordinary **Send** still starts the usual chat.
- **Choose a mode.** Assisted starts with prepared text and one send. Auto chooses per file, Native takes compatible text, images or PDFs, and Hybrid can combine selections and images. Enable Vision for PNG or JPEG and check the whole image including metadata. Text extraction skips scans without readable text. Review **Request limits** for optional read calls and the separate CLI launch limit.
- **Check a table locally.** Open **Analyze files** on an XLSX, XLSM, CSV or TSV. Enter the exact visible Excel sheet name and an address such as `B1:C20`. Choose **Sum** for one column or **Compare totals** for two adjacent columns. Mark the first row if it contains headers, enter one unit such as `RUB` and choose **Calculate without a model**. No question or send is required. The IDE skips and counts blanks, sums the stored decimals without rounding and subtracts the right total from the left.
- **Ask about the result.** Enter a question in chat, check the preview and confirm sharing just the calculation or choose **Cells** to share a range. Hidden rows, columns or sheets block the selection. Formula caches may be stale and cannot be summed. Check the units yourself, especially if the header is outside the range. The model’s explanation stays separate from the IDE result. For chart questions, attach a picture. CSV uses commas, TSV uses tabs. Both use UTF-8, decimal points for sums and one row per record even across quoted line breaks.
- **Find a passage in Word or PowerPoint.** Choose **Paragraphs** or **Slides**. Leave the range empty to search, or enter `149` or `2-5`. Check the section, paragraph and table cell or the slide number in **Show source**. Paragraphs start at 1 and include headings, empty paragraphs and paragraphs inside cells. Word page numbers depend on layout and are omitted.
- **Check one Office picture.** Choose Auto or Hybrid, Vision and a free answer. Enter one paragraph or slide and the picture number within it, starting at 1. Inspect the complete embedded picture, including cropped areas. Only that picture is proposed for sharing. Text analysis skips graphics, notes and external resources. Ordinary chat can include notes.
- **Check a PDF diagram.** In Auto or Hybrid with Vision, choose **PDF pages**. Enter `7,90` and choose page `7` as the image. Preview the whole page image and use **Show source** to read the text from page 90. Check the picture for private information before approving it. **Open p.** takes you to the original in the project. Without Vision, ask separately about the text on page 90. There is no OCR.
- **Send a whole PDF.** In **Settings → Models → API protocol**, choose **Responses** only if your provider supports it. Enable PDF input for the selected model and confirm diagram support separately. Choose **Native** with a free answer and no page range. Auto can also offer the original. Check the file, metadata and embedded content before approving one transmission. Page links identify pages in your question. Check the interpretation against the original.
- **Control the connection.** Existing HTTP connections use Chat Completions. Responses uses the same configured base address with `/responses` and requests `store: false`. The provider may still keep logs. A refusal stops the request. Check the model and protocol before trying again. The IDE never uploads the file through a separate file service.
- **Check a clause.** In Assisted or Auto, ask “When is a reply due under section 4.2?” or choose **Find a quote**. Use **Show matching excerpts** to check the exact selection. The IDE builds the quote and address from the selected file. An existing quote may answer a different question. A missing match only concerns the excerpts sent.
- **Compare evidence.** Choose **Cited summary** for matching source lines or **Free answer** for an explanation. Check competing clauses side by side. Visual interpretations and number warnings require your judgment. Scans need a readable alternative.
- **Optional skill.** Choose a text skill or **No skill**. Preview the instructions before sending. The skill cannot start scripts or MCP. A document cannot activate a skill. Reopen the preview after a change to the skill.
- **Keep a summary.** This action uses the chosen connection without previous messages, agent tools or bb. The chat records the question, status and source references. Review the answer and choose **Save summary in chat** before closing to keep it. Stopping can still incur a charge.
- **Work without a model.** In Code, start a file or folder from the project card. Hide the chat to make room for the editor. A pending request is marked next to **Show chat**. The file header shows the path and editing mode. If a file moves and its identity is uncertain, locate it or save a new copy.
- **Start from scratch.** Choose **Create project**, name the new folder and choose its parent. In **Project**, choose **New file** or **New folder**. Use **Create** for the root or the **…** menu on a folder for a child. Right-click an entry or press F2 on a focused row to rename it. Save any edits first. An existing name is never replaced.

- **Read a selection.** Project files stay in place. Sending an external file creates a separate chat copy (up to 50 MiB, bb accepts up to 25 MB). Select lines inside the project or save an external excerpt as a separate file. The selection limits attachment reads. Other tools keep the chat's project permissions.
- **If the file changes**, reattach it. For an ordinary `Read` continuation, start from line 1. **Stop** cancels preparation and leaves completed copies intact. A new bb message attaches only its selected copies. If the IDE detects a secret in plain text, send a redacted excerpt. Project mirroring still requires separate consent.

- **Attach a project file.** In Code, open **Project** and drag a file from the tree into the chat. Release it inside the highlighted area to add it to your draft. Press Esc or release outside the chat to cancel. Your text stays in place. Dropping the same file twice adds it once. Send the message when you are ready.

- **Secrets.** Read and Grep hide the contents of secret files such as `.env`. The IDE masks lines it recognizes as containing keys or passwords in tool results, team reports, provider errors, the diagnostic log and generated commit messages. A command can still read files within its permissions. Review it before approving.

- **Work with the project.** The agent searches, reads and edits files, runs commands, keeps a plan. Several chats can work at the same time.
- **Access.** Use the menu under the message box to set permissions for this chat. In Code, the agent asks before each command by default. You can also choose “Read only”, “Edits, no commands” or “Full access”. In Chat, a regular model can read or work with chat files only. Changes apply to the next message. Choose “Use settings” to return to the default. New chats start with the default.
- **Full access for one message.** Choose this option in Access to let the agent run commands without prompts for one request. The menu returns to the previous setting as soon as you send or queue the message. The queued message keeps its own grant. Withdrawing or retrying the message does not reuse it. A regular Chat still cannot run commands. If bb cannot report a previous server default, the next request asks before commands.
- **Where the agent works.** The badge beside the chat title shows where the lead agent uses tools for the next message. While a task runs, it shows the current task instead. Hover for details about the local folder, chat files, a copy on bb or bb’s own workspace.
- **Changes side by side.** Every edited file can be compared, accepted or reverted.
- **Find in file.** Press `Ctrl+F` (`⌘F` on macOS) or click the magnifying glass above a file or comparison. Search matches literal text regardless of case. The counter shows your position. Press `Enter` for the next match or `Shift+Enter` for the previous one. The view scrolls to the match and wraps at either end. `Esc` closes the search and returns focus without stopping the agent. Switching tabs clears the search.
- **Find in files.** Press `Ctrl+Shift+F` (`⌘⇧F` on macOS) or choose **Find in files** in quick search. Type literal text in any letter case. Use ↑ and ↓ to choose a line, then press `Enter` or click the preview to open the highlighted match. **Stop** cancels the search and keeps the query. `Esc` closes the window. Search runs locally without bb or a model. It shows up to 200 matching lines in text files up to 4 MB, skipping binary files, secrets, build folders and ignored paths. The IDE reads `.gitignore` locally. When Git is enabled it handles the rules.
- **Edit a file.** Open a project file, click **Edit** and press `Ctrl+S` (`⌘S` on macOS) to save. Line numbers stay visible as you type. Wrapped lines keep one number. Code uses the same syntax colors as the preview. Use `Ctrl+End` or `Ctrl+Home` to move the caret and scroll to the end or start of the file. Hold `Shift` to extend the selection. A dot marks an unsaved tab. Closing the tab, project or window lets you save, discard or cancel. **Undo save** restores the previous version even after reopening the file. If another editor or the agent changed the file, use **Compare** to check the disk version against your draft. Copy any edits you want to keep before reloading from disk.
- **[Editor tabs](#editor-tabs).** Switch between code, document previews and comparisons, or close a group of tabs.
- **File formats.** Editing works with writable UTF-8 text files up to 4 MB. Copying from the viewer preserves blank lines and intentional spaces. The editor keeps the BOM, LF or CRLF line endings and any existing final newline. You can add one or more line breaks at the end, even in a new file. Other encodings, mixed line endings, secret files, symbolic links, Git history and comparisons stay read-only.
- **Navigate changes.** Use the up and down arrows above a comparison to move between changes. Adjacent lines form one block, marked by a bar in the margin. The counter shows your position. **Before** and **After** show the original and new line numbers. A dash means that side has no lines. Moving between changes leaves the file and your selection intact.
- **Review one block at a time.** Open a text file under **Changed in the project**. Use the arrows or click a changed line number. **Accept block** keeps that change without rewriting the file. **Revert block** restores just those lines. The comparison moves to the next pending block and remembers your decisions when you reopen the project. **Accept all** and **Revert all** above the comparison apply to the remaining changes in that file. If the file has changed elsewhere, the IDE refreshes the comparison and disables block actions.
- **Request changes.** Open a pending agent edit and click a line number, including a deleted line. Shift+click another number to select a range. Choose **Request changes**, write your comment and click **Add to draft**. The original chat opens with the file path, line numbers before or after the edit and your note. Review the draft before sending. The edit stays pending. Each chat keeps its own unsent text and attachments while the project is open.

#### Editor tabs

When you reopen a project, the editor restores its visibility, tab order and last active file. It reopens saved files inside the project, skipping missing files and sensitive names. Save edits before closing. In Settings, preview a theme and click **Save** to keep it or **Cancel** to revert.

Press `Ctrl+Tab` for the next tab and `Ctrl+Shift+Tab` for the previous one. Use Control on macOS too. The selection follows the order on the tab bar and wraps at either end. The active tab scrolls into view.

Right-click any tab to act on it, or click **…** in the editor toolbar for the current tab. Choose **Close tab**, **Close other tabs** or **Close all tabs**. The IDE asks about each file with unsaved changes. If you cancel or a save fails, the tabs stay open and you keep your unsaved drafts.

[See an example with a spreadsheet, report and presentation](#try-it-with-one-spreadsheet).

#### From edit to commit

For a Java program with a main method, **Check console output** groups print statements by file. Click a line to inspect it. **Go back** keeps your selection.

For a regular commit, filenames are matched literally. Selecting `[a].tsx` leaves `a.tsx` untouched. You can also select a deletion or rename already staged in Git.

- **Pull Requests.** Use **Back to project** or any left panel to leave the wide view. With no remote, open the connection guide and check the local Git configuration again. The IDE never adds a remote for you.
- **Local review.** Navigate findings by line or with **Previous** and **Next**. Resolve possible secrets and conflict markers first. Advisory findings require explicit confirmation for the same files. Push is separate.
- **Commit.** Select files and click **Write it for me**. The draft appears in the editable message field with your team's template (`[{task}] {message}`). If a task number is missing, enter it or click again to skip it. When bb writes the draft, Git history stays on your computer. Review the message and click **Create commit** to check for secrets, conflict markers and debugging leftovers.
- **Branches.** Press the name of the branch at the top, or Ctrl+B: find, switch, create, update, push, merge, rename, delete. See [below](#branches).
- **Git Flow.** The icon with branches on the left: a picture of all the branches, and the way of a change step by step. See [below](#git-flow).

</details>

<details>
<summary>Documents, themes and keyboard shortcuts</summary>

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

![The spreadsheet and Word report are open in adjacent tabs. The draft quotes the 12 places left in astronomy](docs/screenshots/report.png)

**2. Make a presentation.** Attach the chart as a PNG and ask “Make three PowerPoint slides from the spreadsheet. Put the attached chart on slide 2.” Check the slide beside the answer. Add the invitation and flyer to the queue as separate requests.

**3. Check the numbers.** With the tabs in the order shown below, press `Ctrl+Shift+Tab` to check the report, then `Ctrl+Tab` to return to slide 2. Both show 12 places in astronomy, 6 in design and 4 in robotics. To keep only the presentation open, choose **… → Close other tabs**.

![Slide 2 with a chart of the 22 available places, the tab menu open and two requests in the paused queue](docs/screenshots/slides.png)

#### Open, inspect and save a file

- **Files for you** lists the files in the reply. **View** opens one in the IDE, **Open** uses its desktop application, and **Show in folder** reveals the local copy.
- **Download** in a reply opens a save dialog for the corresponding file. Pick a new name or a different folder. Other links to these files open them in the IDE. Saved bb replies use the same local files. When a bb slide gallery refers to server-only images and the reply contains one PPTX, **Preview presentation** opens that deck.
- **Preview** shows PDF, PNG, JPEG, BMP, TIFF and static GIF directly. On Windows, Word and PowerPoint prepare pages from private copies of DOCX and PPTX files. The Excel preview pane shows worksheets and has its own controls.
- Use the arrows to change pages or slides, `−` and `+` to zoom and the percentage to reset. Switching windows preserves the page, zoom and scroll position if the file is unchanged. Recent Office exports are reused in memory. A changed file refreshes when you return.
- **Without Microsoft Office**, you can install LibreOffice locally on Windows, macOS or Linux for Office and OpenDocument previews (ODT, ODS, ODP). For a custom installation, set `YUPHY_LIBREOFFICE` to the absolute path of `soffice`. Print layout, fonts and page breaks can differ.
- Choose **Simplified** for DOCX, XLSX, PPTX or their macro-enabled variants. You can switch sheets and browse slides. PowerPoint slides show grouped vector drawings and keep manual line breaks using fonts installed on your computer. Some formatting, charts and objects may be missing.
- In **Text**, press `Ctrl+F` (`⌘F` on macOS) to search the extracted text. If a renderer is missing or the file is blocked because of a download mark, macros or external content, use **Open externally** only for files you trust.

**Office support.** Editing refers to built-in agent tools. The last two columns apply only to **Analyze files**. This action uses no installed office suite and sends no Office originals.

| Format | Read text | Preview | Edit | Share text | Share one picture |
|---|---|---|---|---|---|
| DOCX / PPTX | Yes | Simplified or local renderer | Yes | Body / slides | Embedded PNG or JPEG |
| DOCM / PPTM | Yes | Simplified | No | Body / slides | Embedded PNG or JPEG |
| XLSX / XLSM | Yes | Simplified | XLSX only | Visible range or totals | No |
| CSV / TSV | Text | Text | Text | Records or totals | No |
| ODT / ODP / ODS | No | Optional LibreOffice | No | No | No |
| DOC / PPT / XLS / RTF | No | No | No | No | No |

**Format limits.** The built-in tools do not recognize text in scans or images. Convert old `.doc`, `.xls` and `.ppt` files first. Macro-enabled files (`.docm`, `.xlsm`, `.pptm`) are read-only. The agent can preserve existing charts and pivot tables when editing a workbook. It cannot create new ones with the built-in tools. The chart above is an attached image.

### Themes and layout

- **Panels.** The three buttons at the top right show or hide the left sidebar, bottom panel and editor independently. Hiding the editor keeps your tabs open. Opening a file shows the editor again.
- **Terminal.** On Windows the shell name and output encoding appear together. If a command prints unreadable text, choose **Windows-1251**, **OEM 866** or **UTF-8** for the next command. **Read as…** reinterprets the last retained output in memory without running the command again. Auto detection is an estimate. The next run returns to **Auto**. Press Ctrl+J to toggle the terminal below the workspace. Drag its top edge to resize it. It runs commands in the project folder and shows the agent’s output. Interactive and full-screen programs are unsupported.
- **Appearance.** Choose Dark, Light, Midnight or Paper from the theme menu at the top right. The window icon follows the theme’s accent and panel colors, including custom color previews. Settings → General has previews, a switch for animations and the English and Russian language options.
- **Custom colors.** In Settings → General, check “Customize colors”. Pick an interface element or a Git Flow branch type and use the sliders or paste a hex color. The preview adjusts contrast for readability. Save keeps the colors for this theme. Uncheck the box to use the preset without losing your colors. “Reset colors” clears only the selected theme’s overrides.

![Customize interface and Git Flow colors for the Midnight theme](docs/screenshots/themes.png)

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

</details>

<details>
<summary>Agent Studio, branches and Git Flow</summary>

### A team of agents

![Spark hands the fix to Prism for review in Studio’s Paper theme](docs/screenshots/studio.png)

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

![Two files selected for a commit alongside the branch graph, labels, authors, hashes and dates](docs/screenshots/git-flow.png)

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

</details>

<details>
<summary>bb, project memory and local storage</summary>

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

**Read-only access.** bb 0.51 and 0.52 can edit files even in their most restrictive execution mode. With **Read only** selected, the IDE blocks a new bb request in the actual folder before sending it. To inspect the folder without edits, select Codex CLI directly in the IDE and keep **Read only**.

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

</details>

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

[Contributing to yuphy IDE](docs/CONTRIBUTING.md) explains how to report a bug, suggest a feature, run the program locally and add a test.

The [guides and screenshots](docs/) live together. [Launchers](launchers/) contains the startup scripts and the Windows executable builder. Use the `start` files in the project root to open the app.

The Java 21 engine lives in `src/main/java/yuphy/engine`. The desktop app uses Kotlin and Compose Desktop in `src/main/kotlin/yuphy/desktop`. The [architecture guide](docs/ARCHITECTURE.md) maps each feature to its layer.

Start with the [repository rules](AGENTS.md) and [project context](docs/CONTEXT.md), both in Russian. Follow the links for your task. For example, [editor decisions](docs/context/editor.md) explain how the IDE preserves edits, and [storage decisions](docs/context/storage.md) cover session recovery. The team’s per-task `.digital-agent/<task>/CONTEXT.md` is separate.

Update the English and Russian sections of this README after every task. Describe how the feature or workflow works today. Release history belongs in the [changelog](CHANGELOG.md).

```
./gradlew selfTest     # all the tests against a fake provider, no key needed
./gradlew desktopTest  # only the program, engineTest is only the engine
./gradlew selfTest -PparallelDesktop=true  # full run with two desktop JVMs
npm install && npm run format  # lays out the sources, format:check only looks
./gradlew run
```

The [build workflow](.github/workflows/build.yml) tests pull requests on Windows, macOS and Linux and opens the packaged app. **Compile test classes** and **Tests** report separate times. On all three platforms, two JVMs run independent groups of desktop checks in parallel. Tests that share a project stay together. Look for `slow` in the log to find checks taking at least five seconds. After a merge, GitHub can reuse the results for the exact tree it tested. Release packages are always built and checked again from the tag.

**A release.** The owner updates the version in `package.json` and the texts, describes the release in [CHANGELOG.md](CHANGELOG.md), commits the changes and pushes the tag `v<version>`. GitHub builds the program for all the systems, checks that its window opens and publishes the release with that description.

## License

yuphy IDE is free software under the [GNU General Public License, version 3 only](LICENSE). You may use, study, modify and share it. When you distribute a modified version, provide the corresponding source under the same license as required by the GPL. There is no warranty.

**Credit the original author.** The [attribution requirement](NOTICE.md) under GPL section 7(b) covers the entire product, including its original code, assets and documentation. When you distribute all or part of yuphy IDE, in source or compiled form, with or without changes, keep **yuphy IDE — Abibulla Akimov** in the material or in the work’s legal notices.

You can add your own credits. Simply using the IDE to create a file does not require a credit.

Copyright © 2026 Abibulla Akimov. What others have made is listed in [THIRD-PARTY.md](THIRD-PARTY.md).

---

## По-русски

[**English**](#yuphy-ide) · [Скачать 1.11.0](https://github.com/yuphyy/yuphy-ide/releases/tag/v1.11.0) · [Запуск](#запуск) · [Возможности](#что-умеет) · [Задачи агентов](#параллельные-задачи) · [Pull Requests](#запросы-на-слияние) · [Выпуски](https://github.com/yuphyy/yuphy-ide/releases)

**yuphy IDE — бесплатное приложение для работы с ИИ-агентами на Windows, macOS и Linux.** Дайте каждому агенту задачу в отдельной ветке Git, [проверьте изменения вместе](#обязательные-проверки) и решите, какую версию принять. Можно начать с одного чата или работать с документами без проекта.

Подключите [Codex CLI](#подключение-codex-cli), [сервер bb](#bb-на-сервере) или OpenAI-совместимый сервис, например Z.ai (GLM), DeepSeek, OpenAI, OpenRouter или Yandex AI Studio. Для локальных моделей подойдут Ollama и LM Studio. В IDE нет рекламы и телеметрии. Регистрироваться в yuphy не нужно.

![В проекте Daybreak закреплён чат о бронировании, в редакторе открыт Workshop.kt, в Студии видна команда из четырёх агентов](docs/screenshots/window.ru.png)

*В учебном проекте гость мог забронировать два места, когда оставалось одно. Из чата можно перейти к исправлению и тесту, а в Студии видно, кто проверил правку. Переписки и расход токенов на снимках приведены для примера.*

**Попробуйте Студию без ключа модели.** В режиме **«Код»** нажмите `Ctrl+G` и выберите **«Смотреть демо»**.

[Переход с «Цифрового агента»](docs/INSTALL.ru.md#переход-с-цифрового-агента) · [История изменений](CHANGELOG.md) · [Как помочь](docs/CONTRIBUTING.md#как-помочь-проекту)

### Запуск

В [INSTALL.ru.md](docs/INSTALL.ru.md) есть пошаговые инструкции по установке, обновлению, удалению и решению проблем.

**Windows.** Скачайте `yuphy.exe` из [последнего выпуска](https://github.com/yuphyy/yuphy-ide/releases/latest). Файл без цифровой подписи. [Проверьте загрузку](SECURITY.md#как-проверить-загрузку) перед первым запуском. Установка не нужна.

**macOS, Linux и Windows с Node.js 18+**

```
npm install -g https://github.com/yuphyy/yuphy-ide/releases/download/v1.11.0/yuphy-ide-1.11.0.tgz
yuphy .
```

`yuphy .` открывает текущую папку как проект. Команда `yuphy` просто запускает IDE. На Windows x64, Linux x64 и Mac с чипом Apple при первом запуске программа скачивается из выпуска и проверяется по контрольной сумме.

На Mac с процессором Intel, Windows ARM64 и Linux ARM64 программа при первом запуске собирается на вашем компьютере. Понадобится несколько минут и около 1,5 ГБ на диске.

<details>
<summary>Запуск из исходников и сборка установщика</summary>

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

**Один exe.** В Windows дважды щёлкните `launchers/make-exe.bat`. В корне проекта появится `yuphy.exe` со своей Java внутри. Первый запуск чуть дольше: файл распаковывает себя в `%LOCALAPPDATA%\yuphy`.

</details>

Чтобы включить русский язык, нажмите **EN** справа вверху. Откройте **«Настройки → Модели»** сочетанием `Ctrl+,` (`⌘,` на macOS). Выберите провайдера, укажите ключ, если он нужен, и нажмите **«Проверить подключение»**.

Под именем модели раскройте **«Возможности подключения»**. Здесь видно, что доступно по настройкам и через выбранный адаптер. Просмотр не отправляет запрос. Поддержка изображений и вызов инструментов проверяются отдельно. Кнопка **«Проверить подключение»** отправляет тестовый запрос и может расходовать лимит. Если нужна конкретная модель, выберите её точный ID. При конфликте удалите поле `model` из дополнительных параметров запроса.

### Что умеет

| Задача | С чего начать |
|---|---|
| Подключить модель | [Настройте Codex CLI](#подключение-codex-cli), [продолжите чат с bb](#продолжение-чата-с-bb) или выберите модель в чате. |
| Сохранить историю проекта | [Закрепите чаты и разложите их по папкам](#порядок-в-чатах), [выгрузите в Markdown или PDF](#экспорт-и-восстановление-чатов) или восстановите из архива. |
| Проверить исправление | [Задайте права](#работа-с-файлами-и-доступ), просмотрите правки и [выберите файлы для коммита](#от-правки-до-коммита). |
| Распределить работу | [Назначьте роли в команде](#команда-агентов) или [запустите задачи в отдельных ветках](#параллельные-задачи). |
| Подготовить документы | [Соберите отчёт и презентацию по таблице](#работа-с-документами) и откройте их в редакторе. |
| Согласовать работу агентов | [Посмотрите пересечения по файлам](#пересечения-задач), [задайте зависимости](#зависимости-задач) и [поделитесь сводкой](#общий-контекст). |
| Проверить общий результат | [Объедините правки в пробной версии](#пробное-объединение), [запустите тесты](#обязательные-проверки), [запросите ревью агента](#агент-ревьюер) и [решите, что принять](#конфликты-и-приёмка). |
| Подготовить запрос на слияние | [Посмотрите граф веток](#git-flow-1), затем [составьте черновик для своего Git-сервера или проверьте PR на GitHub](#запросы-на-слияние). |

### Параллельные задачи

В разделе **«Задачи → Запланировать»** можно начать с обычной папки без Git и модели. Укажите название, цель, приоритет и при желании срок. Добавьте зависимости или откройте **«ТЗ»**. Кнопка **«Назначить»** позволяет выбрать исполнителя, команду и ревьюера для следующего подтверждённого запуска. Для независимого ревью выберите другое подключение или модель. При сохранении плана IDE ничего не отправляет.

Откройте **«Задачи → Панель команды»**, чтобы увидеть, кто за что отвечает, чего ждёт задача и каких проверок не хватает. Выберите команду, исполнителя, модель запуска, приоритет, зависимость, ревью или CI. В **«Сведениях»** отдельно показаны ручные проверки, тесты кандидата, данные PR из кеша и решение человека. **«Готово к ревью»** открывает предпросмотр. Вы сами решаете, отправлять ли запрос.

Запуск по утверждённому ТЗ можно поставить на паузу в **«Исполнении»** или **Студии**. Начатое действие может завершиться. При продолжении IDE повторно проверяет назначение, доступ, версию ТЗ и коммит. **«Остановить»** завершает запуск. Просмотр и принятие изменений остаются отдельными действиями.

Когда в этой папке появится репозиторий, включите Git и нажмите **«Привязать папку…»**. Проверьте основу и ветку, затем подтвердите создание рабочей папки. У задачи сохранятся ID, черновик и история. Перед запуском утвердите ТЗ, закройте зависимости и проверьте доступ во вкладке **«Исполнение»**. Смена приоритета и срока сохраняет утверждённую версию и результаты проверок.

Если локальная запись задачи не читается, панель покажет предупреждение и остальные доступные задачи. Проверьте папку `task-links` в каталоге данных IDE. Сохраните исходные записи для восстановления.

**Agent Workspace** позволяет двум агентам работать над одним файлом в разных ветках. В режиме **«Код»** включите Git в разделе **«Коммит»**, откройте корень репозитория и нажмите **«Задачи → Новая задача»**. Укажите цель и локальную ветку или коммит. Git создаст новую ветку и папку от выбранного коммита. Незакоммиченные правки останутся на месте.

В разделе **«Задачи → Конструктор ТЗ»** опишите желаемый результат своими словами или заполните форму. Можно импортировать TASK.md в UTF-8 с названием, целью, требованиями и критериями приёмки. Проверьте форму перед утверждением. Экспорт создаёт новый файл. Для подсказок модели выберите подключение, просмотрите запрос и отправьте его один раз. Каждое предложение можно изменить, принять или отклонить.

Во вкладке **«Навыки»** перед утверждением проверьте провайдера и модель исполнителя и ревьюера. Если название модели Codex CLI отличается от введённого вручную только регистром, в меню появится один вариант. В существующих назначениях ID моделей не меняются.

Свяжите каждое обязательное требование с обязательным критерием. Выберите, кому доступны файлы проекта, заметки и навыки. Само ТЗ видят обе роли. Проверьте материалы на вкладке «Обзор» и утвердите версию. По-прежнему можно создать простую задачу без ТЗ.

Выберите **«Утвердить и запустить»** или откройте **«Исполнение»** у существующей задачи. Выберите исполнителя и проверьте доступ. История и вопросы останутся в чате. Само утверждение ТЗ ничего не отправляет.

Чтобы проверить замысел заранее, в утверждённой локальной задаче с одним исполнителем откройте **«Исполнение → Предпросмотр плана правки на компьютере»**. Выберите критерий, укажите сигнатуру вроде `normalize(int)` и путь от корня проекта либо файл и строки. Нажмите **«Составить план»**. IDE покажет модель, найденные ссылки, ограничения и оценку объёма данных. Если вариантов несколько, уточните определение. Предпросмотр читает файлы и сверяется с локальным Git. Вызовов модели и запуска тестов нет. Сохранённый отпечаток не содержит исходного кода и не даёт прав. Снимите галочку для обычного запуска.

В режиме **«Подготовка текста»** откройте **«Точная правка»** и выберите строки реализации. Кнопка **«Подготовить запрос локально»** покажет ТЗ исполнителя и выбранный код. Вставьте ответ для локальной проверки или нажмите **«Отправить один раз»** для обращения к выбранной модели. Для одной замены достаточно двух уникальных меток. В строгом JSON можно добавить места вызова ещё в двух файлах. Сверьте весь diff и примените или отклоните комплект целиком. В ограниченном режиме доступен только просмотр предложения. Тесты и коммит автоматически не запускаются.

В разделе **«Проверить до коммита»** введите свою команду для локальной папки задачи. Перед разовым запуском сверьте команду, таймаут и файлы вывода. Процесс может менять файлы и обращаться в сеть. Для подтверждения выбранных тестов одного нулевого кода выхода недостаточно. Сравните результат с исходным прогоном на чистом дереве. [Как настроить проверку](docs/AGENT-PROFILES.md#проверка-до-коммита). Коммит и общий кандидат проверяются отдельно.

Для одной строки включите [**«Исправлять по диагностике»**](docs/AGENT-PROFILES.md#исправление-по-диагностике). Воспроизведите сбой, сверьте правку и повторите ту же проверку. Доступны до двух исправлений с выбранной моделью. Каждую отправку, запись и команду подтверждаете вы. При повторе ошибки, изменении файлов или нехватке лимита IDE остановится. Перед коммитом сравните все правки.

После перезапуска нажмите **«Сверить последнюю правку»**. IDE сравнит файлы с сохранёнными версиями. Кнопка **«Отменить правку»** запросит отдельное подтверждение. Откат затронет только неизменённые результаты этой попытки. Если версия не совпала, нажмите **«Сравнить»** в карточке задачи. [Ограничения и примеры](docs/AGENT-PROFILES.md#точная-правка).

В **«Настройки → Команда → Профили агентов»** можно локально проверить Markdown. Попробуйте примеры [помощника](docs/examples/agents/api-finder.md), [исполнителя](docs/examples/agents/java-developer.md) и [ревьюера](docs/examples/agents/java-reviewer.md). Сохраните личную копию или копию в `.yuphy/agents/` проекта. Подтвердите версию в предпросмотре задачи. [Руководство по профилям](docs/AGENT-PROFILES.md#профили-агентов) объясняет ограничения ролей, навыки и проверку версий.

Если кнопка **«Запустить разработку»** недоступна, откройте **«Исполнение»**. При ошибке подключения участника там видны его имя и команда. Нажмите **«Исправить подключение»**, выберите **«модель чата»** или доступное локальное подключение и сохраните настройки. Можно также выбрать **«Без команды»** в **«Навыках»** и утвердить обновлённое ТЗ. После исправления запустите разработку сами.

**Автоматическое ревью** по умолчанию выключено. При прямом запуске можно передать ревьюеру утверждённые для него материалы, отфильтрованный diff коммита и результаты проверок. Ревьюер работает только на чтение. Возврат на доработку и повторное ревью включаются отдельно. Возврат возможен при замечании по обязательному критерию. Если остались правки без коммита, проверьте файлы, сделайте коммит и нажмите **«Продолжить с ревью»**. Лимит действует на один запуск и проверяется между шагами. Один шаг может превысить бюджет. Оценка в долларах использует ваш тариф за миллион токенов.

<details>
<summary>Как выбрать исполнителя, ревьюера и лимит доработок</summary>

![Для отчёта за месяц включены автоматическое ревью и возврат на доработку. Повторное ревью можно включить отдельно](docs/screenshots/task-run.ru.png)

</details>

В разделе **«ТЗ → Приёмка»** видно, как проверить каждый критерий. Запишите наблюдения, подтвердите запуск команды или запросите независимое ревью. Команды используют ваши системные права. Комбинированная проверка требует всех трёх результатов. Для проверки общего кандидата сначала примите отдельные результаты для сравнения. Подтвердите соответствующие команды в проверках кандидата и заполните его перечень критериев. Локальное слияние требует отдельного подтверждения.

Выберите модель и команду, проверьте права и отправьте черновик в чате задачи. Так же запустите вторую задачу. Через **«Задачи»** можно переключить чат, остановить одного агента, открыть студию или проверить результаты команд. После перезапуска откройте **«Задачи»** в исходном проекте. Прерванный запрос сам не возобновится.

Кнопка **«Сравнить»** показывает изменения с начального коммита. Проверьте отдельные блоки через **«Правки агента»**, затем сделайте коммит нужных файлов в папке задачи. Сверьте обе ветки и подтвердите локальное слияние. Обе папки должны быть чистыми. Если ветки разошлись, Git 2.38+ сначала проверит конфликты. Результат можно оставить без слияния.

Откройте **«⋯»** на карточке, чтобы переименовать задачу на панели, остановить запуск, отправить задачу в архив или удалить её. Чтобы сохранить папку, выберите архив. **«Удалить задачу»** проверит закрытую папку на изменения, включая игнорируемые файлы. После подтверждения исчезнут карточка и папка. Локальная ветка и переписка останутся на диске, если отдельно не отметить их удаление. Ветку можно удалить, когда в исходном проекте открыта другая локальная ветка с этими коммитами. Вложения и записи ТЗ сохранятся.

Задачи используют локальные рабочие деревья Git и инструменты IDE. В **Подробностях** можно отдельно запустить утверждённое ТЗ через bb на этом компьютере. В рабочих деревьях отключены удалённые копии и настроенные пользователем MCP-серверы. Данные Git у веток общие. Команды оболочки выполняются с вашими системными правами и могут выйти за пределы папки. При необходимости включите режим «Только чтение» или проверяйте каждую команду.

В чате задачи откройте **Локальный MCP** под полем сообщения. Укажите относительный путь, например `src/Main.kt`, и номер страницы. Кнопка **Проверить локально** проверяет файл из последнего коммита. Сверьте ветку, коммит и строки, затем подтвердите просмотр страницы или подсчёт символов. Результат остаётся в окне. Модель и внешние серверы его не получают. Подходят файлы TXT, MD, KT и JAVA в UTF-8 до 256 КиБ. На странице до 40 строк и 8 000 символов. Проверка остановится при признаках секрета в любой части файла.

В обычном чате можно проверить отдельно один сервер. В разделе **Настройки → MCP-серверы** даже проверка может запустить программу или обратиться к серверу. Добавляйте только доверенные серверы. Разовое разрешение действует на один вызов. Смена прав, переподключение и обновление списка инструментов сбрасывают разрешение для подключения. Возврат к прежнему режиму его не восстанавливает. Если IDE спросит снова, проверьте запрос перед подтверждением.

**Проверка папки bb.** В настройках bb выберите зарегистрированный компьютер и режим «С тем, что открыто здесь». В **Задачи → Подробности** выберите подключение. Если машина работает в WSL2, укажите в Windows точное имя дистрибутива. Нажмите **Проверить папку**. Для этого рабочего дерева уже должно существовать готовое окружение bb. Проверка не создаёт его, не отправляет файлы и не запускает агента. Если привязка изменилась или недоступна, проверьте её заново. bb 0.51 и 0.52 не гарантируют режим «Только чтение» в этой папке.

**Перед запуском в WSL2** проверьте папку задачи в выбранном дистрибутиве. Для проверки в WSL2 IDE использует `PATH=/usr/bin:/bin`. Команда `PATH=/usr/bin:/bin git --version` покажет версию этого Git. В папке задачи на обеих системах выполните `git rev-parse --show-toplevel`, `git rev-parse --path-format=absolute --git-common-dir`, `git branch --show-current` и `git rev-parse HEAD`. Пути должны указывать на те же каталоги Git, ветка и коммит должны совпадать. Linux Git может не распознать букву диска Windows в файле `.git` рабочего дерева. Для относительных ссылок нужны совместимые версии Git на обеих системах. При ошибке остановитесь. IDE не меняет настройки Git и исходные файлы.

**Запуск через bb.** Выберите агента и модель в настройках bb. Утвердите ТЗ для одного исполнителя, закройте зависимости и убедитесь, что в папке задачи нет незакоммиченных правок. После проверки папки нажмите **Предпросмотр для bb**. Сверьте ветку, модель, текст и права. IDE отправит показанный текст один раз, без истории чата, вложений и копии проекта. Агент получит прямой доступ к папке. Режимы «Только чтение» и «Только правки» заблокированы. Даже при выборе «С разрешения» режим bb `accept-edits` позволяет запускать команды в рабочей папке без отдельного запроса. Подтверждайте этот режим или полный доступ только для доверенных задач. Автоматическое ревью при таком запуске отключено.

**После обрыва связи** нажмите **Продолжить наблюдение** в подробностях задачи. IDE прочитает статус и историю исходной задачи по ID. Она проверит, что компьютер и окружение активны, задача доступна, а папка остаётся рабочим деревом Git. Даже при статусе `idle` для завершения нужны подтверждение пустой очереди и окончание работы фоновых агентов. Если ID неизвестен, проверьте результат в bb перед ручной разблокировкой. Обрыв связи и разблокировка не останавливают агента. Перед приёмкой проверьте местные изменения, тесты и критерии ТЗ.

![Три задачи проекта Daybreak в отдельных ветках с переходом к чату, сравнению и результатам команд](docs/screenshots/tasks.ru.png)

*Daybreak — учебный проект.*

### Пересечения задач

Две задачи уже изменили `src/booking.js`. В планах обеих указан один и тот же тест. Вкладка **«Задачи → Пересечения»** показывает эти совпадения отдельно. Пока вы сравниваете правки, агенты продолжают работу.

![У двух задач совпали изменённый файл и запланированный тест. У формы заказа совпадает только путь из плана](docs/screenshots/overlaps.ru.png)

<details>
<summary>Как указать область работы и прочитать результаты</summary>

В форме **«Задачи → Новая задача»** можно указать область работы. Запишите по одному пути от корня проекта на строку. Для папки добавьте в конце `/`, например `src/booking/`. Для файла укажите путь целиком, например `src/booking/Order.kt`. План остаётся на компьютере и не меняет права агента.

Вкладка **«Задачи → Пересечения»** показывает пары задач проекта. Кнопка **«Сравнить»** открывает правки задачи от её начального коммита. Пересечение по файлам означает, что обе задачи изменили один путь, даже если правили разные строки. При возможном пересечении хотя бы одна сторона указала путь в плане. Если Git не смог проверить задачу, результат неизвестен. Отсутствие совпадений по путям не гарантирует совместимость кода. Конфликты проверяет Git при слиянии.

Пока панель открыта, IDE в фоне учитывает незакоммиченные правки, удаления, оба имени при переименовании и допустимые новые файлы. Для немедленной проверки внешних изменений нажмите **«Обновить»**. После полного отката файла фактическое пересечение исчезает. Совпадение по плану может остаться. Агенты продолжают работу.

</details>

### Зависимости задач

В панели **«Задачи»** откройте **«Зависимости»** у задачи, которой нужен чужой результат. Нажмите **«Добавить связь»** рядом с её предшественником. В Daybreak проверка количества билетов ждёт исправления брони последнего места. Кнопка **«К задаче»** открывает исходный чат.

![Задача «Количество билетов» ждёт исправления брони последнего места. Результат отклонён. Форма заказа остаётся независимой](docs/screenshots/dependencies.ru.png)

Когда агент ответит, нажмите **«Сравнить»**. Проверьте файлы и результаты команд, затем выберите **«Принять результат»** или **«Отклонить результат»**. Перед приёмкой сделайте коммит правок. Подтверждённое локальное слияние тоже фиксирует приёмку успешно проверенного результата. Само решение не меняет Git. Для готовности нужны принятые результаты по всей цепочке. Новый ответ, смена коммита или незакоммиченные правки требуют повторной проверки.

Ненужную связь можно убрать через **«Зависимости → Убрать связь»**. Команда **«⋯ → В архив»** сохраняет ветку, папку, чат и связи закрытой задачи. Задачу можно восстановить. Если предшественник в архиве или удалён, в карточке видна разорванная связь. Зависимости хранятся на этом компьютере и влияют только на готовность. Агенты запускаются и останавливаются вручную.

### Процесс

Откройте **«Задачи → Процесс»** и добавьте локальные задачи с утверждённым ТЗ. У каждого шага отметьте, какие предыдущие шаги нужны. Например, независимо проверьте API и клиент, затем потребуйте проверенного кандидата с этими источниками по порядку. Если Git объединил правки, но проверка протокола упала, итоговое решение останется заблокированным. Исправьте источник в его задаче, подтвердите новый коммит, соберите и проверьте нового кандидата, начните новый запуск. [Управление и восстановление](docs/AGENT-PROFILES.md#процессы).

### Общий контекст

В чате локальной задачи напишите запрос без вложений. Выберите **«Общий контекст → Включить → Предпросмотр»**. Проверьте получателя и точный состав снимка. Кнопка **«Отправить запрос и снимок один раз»** передаст сводку основной модели вместе с запросом. По умолчанию общий контекст выключен. Настройка действует для проекта и сохраняется после перезапуска. Обычная отправка, очередь и повтор обходятся без снимка.

![Сводка соседних задач Daybreak перед отправкой запроса](docs/screenshots/shared-context.ru.png)

В снимок попадает до шести соседних задач. Первыми идут прямые предшественники. Видны цели, ход работы, зависимости, решения человека, итоги команд и до шести запланированных и шести изменённых путей по каждой задаче. В снимке указаны источник и время по UTC. Объём ограничен 6 000 знаков. Кнопка **«Обновить»** читает локальные данные не чаще раза в пять секунд. Снимок действителен пять минут.

IDE отфильтровывает известные секреты и исключает переписку, инструкции, вложения, содержимое файлов и вывод команд. Проверьте названия, цели и пути на наличие личных данных. Снимок не даёт агенту дополнительных прав. Кнопка **«Выключить»** прекращает дальнейшую передачу. Уже полученные данные могут остаться у провайдера или попасть в ответ модели.

### Пробное объединение

С Git 2.38 или новее откройте **«Задачи → Проверить совместимость»**. Укажите локальную целевую ветку, добавьте хотя бы две задачи и задайте порядок кнопками **«Выше»** и **«Ниже»**. Для каждой задачи нужен принятый на экране сравнения коммит и чистая рабочая папка. В целевой папке могут быть свои правки. В проверку входит только выбранный коммит цели.

Нажмите **«Собрать пробный кандидат»**. При конфликте IDE остановится на этом шаге и покажет ветки и пути. Если конфликтов нет, Git откроет кандидат в отдельной временной папке. В карточке видны коммит, дерево и отличия от цели. Проверка совместимости в Git не запускает тесты проекта, не меняет ветки и ничего не отправляет на сервер.

![Две задачи Daybreak объединились без конфликтов в отдельном рабочем дереве. Тесты ещё не запускались](docs/screenshots/trial.ru.png)

Откройте панель заново или нажмите **«Обновить»**, чтобы перепроверить сохранённый результат. Каждый проект хранит один кандидат до подтверждения действия **«Удалить временную папку»**. Если папка изменилась или принадлежность не подтверждается, проверьте рабочие деревья Git и сохраните свои файлы перед повторной попыткой.

### Обязательные проверки

**Git объединил ветки без конфликта, но приложение сломалось.** В примере один агент переименовал поле API из `seats` в `free`. Другой написал клиент, который читает `seats`. Сравните результаты одной и той же проверки до и после исправления клиента.

| Поле в клиенте | `python3 -B verify.py` | Что происходит с `main` |
|---|---|---|
| `seats` | Код выхода `1`, `KeyError` | Приёмка заблокирована. Ветка остаётся без изменений. |
| `free` после исправления | Код выхода `0` | Новую версию ещё нужно проверить и явно подтвердить слияние. |

<details>
<summary>Посмотреть обе попытки в IDE</summary>

![Сверху результат после исправления с кодом выхода 0 и локальной приёмкой. Ниже первая попытка с кодом 1, которую не приняли](docs/screenshots/trial-history.ru.png)

*История локального примера с Git и Python. Последняя попытка вверху. У каждой версии свой коммит.*

</details>

В панели пробного объединения введите от 1 до 12 команд, по одной на строку. Используйте только команды, которым доверяете. Задайте таймаут от 1 до 3600 секунд на команду. В проекте и выбранных задачах нужны доступ к Git и разрешение на запуск команд.

Нажмите **«Проверить команды»** и сверьте список и папку. Кнопка **«Подтвердить и запустить»** запускает команды по порядку в этой папке. Оболочка работает с вашими системными правами и может менять файлы за пределами папки. Запускайте только доверенный код. Исключите секреты из команд и вывода. IDE хранит команды и часть отфильтрованного вывода на вашем компьютере.

Команды агента и проверки получают ограниченный набор переменных системы и инструментов разработки. Если для сборки нужна своя переменная, запустите команду самостоятельно в доверенном терминале. В разделе [«Безопасность»](SECURITY.md#безопасность-в-yuphy-ide) описаны ограничения, проверка загрузок и порядок сообщения об уязвимостях.

Первая ошибка, таймаут, отмена или отсутствие кода выхода блокируют приёмку. Когда все команды вернут `0`, проверьте файлы и результаты. Отметьте, что провели ревью, и нажмите **«Принять проверенный кандидат»**. Перед подтверждением сверьте локальную ветку и коммиты. В исходной папке должна быть открыта выбранная ветка без незакоммиченных правок. Git передвинет её на проверенный коммит без отправки на сервер.

![Успешные проверки кандидата Daybreak и отдельное подтверждение локального слияния](docs/screenshots/gate.ru.png)

После повторного открытия панели отчёт сохранится. Для приёмки заново введите и подтвердите команды. Если изменились вершина любой ветки, порядок задач, дерево кандидата, список команд или таймаут, удалите старый кандидат и соберите новый. Сначала сохраните свои файлы. Даже игнорируемые результаты сборки нужно самостоятельно перенести или убрать перед удалением папки.

### Агент-ревьюер

Проверка синтаксиса прошла, но форма читает поле `count` у функции, которая теперь возвращает число. Попросите ревьюера найти такие несоответствия в пробном кандидате.

1. В разделе **«Проверить совместимость»** выберите модель или ревьюера из команды. Подходит настроенное подключение к API или Codex CLI.
2. Нажмите **«Что увидит ревьюер…»**. Проверьте, нет ли личных данных в инструкциях, списке коммитов, изменениях и результатах команд. Цели задач попадут в запрос только при включённом **«Общем контексте»**. IDE исключает переписку, вложения, вывод команд и файлы, которые нельзя безопасно передать.
3. Нажмите **«Отправить на ревью один раз»**. У ревьюера нет инструментов для правки файлов или запуска команд. Кнопка **«В черновик»** добавит замечание как цитату в исходную задачу. Текст можно изменить или удалить до отправки.

![Тестовый провайдер указывает на возможную несовместимость API в строке 2 файла order.js после ошибки интеграционного теста](docs/screenshots/reviewer.ru.png)

IDE хранит последний отчёт локально вместе с моделью, временем и коммитом кандидата. После изменений обновите панель. При смене кандидата или повторном запуске проверок отчёт устаревает. Проверьте предположения агента самостоятельно. Для приёмки по-прежнему нужны успешные тесты и подтверждение человека.

### Конфликты и приёмка

В разделе **«Задачи → Проверить совместимость»** сверху видно, что делать дальше. В каждой строке показаны ход работы агента, решение по задаче и её зависимости. Сводка отдельно показывает общие пути, конфликты Git, результаты проверок, замечания агента и ваше решение.

![Две задачи Daybreak конфликтуют в booking.js. Можно подготовить уточнение для каждой из них](docs/screenshots/conflict.ru.png)

- **«Уточнить»** открывает редактируемую цитату в черновике выбранного чата. Проверьте текст перед отправкой. При конфликте проверка останавливается. Для задач, до которых очередь ещё не дошла, уточнение по этому конфликту недоступно.
- **«Файлы и коммиты»** показывает точные версии. **«Показать diff»** локально сравнивает кандидат с зафиксированной целью. Действуют те же ограничения на файлы и размер, что и при ревью. Перед решением проверьте пропущенные файлы через Git.
- **«Вернуть на доработку»** сохраняет файлы и запрещает приёмку этого кандидата. Поручите исправление выбранному агенту в его задаче. Проверьте и примите обновлённый результат. Подтвердите удаление старой временной папки, если она есть. Соберите новый кандидат и повторите все обязательные проверки.

В **«Истории»** на этом компьютере остаются сводки последних 20 предыдущих попыток. Просмотр истории не запускает команды и не даёт права на слияние.

### Запросы на слияние

Для Git-сервера без API платформы выберите **Pull Requests → Платформа → Git + веб**. Подготовьте черновик без подключения к серверу, переключитесь на другую вкладку и вернитесь к тексту. IDE хранит правки в памяти до закрытия проекта. Если текст понадобится позже, скопируйте его заранее.

![Черновик запроса из feature/monthly-report в main. Видны коммит, список проверок и кнопка перехода к форме на сайте](docs/screenshots/git-web.ru.png)

Отдельно подтвердите отправку ветки. Создайте запрос в браузере. Согласования и результаты CI проверяйте на сайте.

<details>
<summary>Работа через SSH или HTTPS без API платформы</summary>

1. Откройте существующий проект или выберите «Клонировать репозиторий» в меню проектов. Укажите доверенный адрес без пароля и токена. Для входа используйте системный SSH-агент или менеджер учётных данных Git. Включите Git на панели «Коммит».
2. Выберите удалённый репозиторий и локальную целевую ветку. Сверьте адреса чтения и отправки. Для команд Git выберите **Git**, для ссылок в браузере — **«Git + веб»**. Сохраните настройки и проверьте подключение в сети компании. Fetch получает выбранную ветку. Обновить её можно при чистой рабочей папке и отдельном подтверждении, только через fast-forward.
3. Укажите HTTPS-сайт с портом, если он нужен. Возьмите пути с вашего сайта и подставьте переменные. Пример шаблона формы — `/{namespace}/{repository}/pull-requests/new?source={sourceBranch}&target={targetBranch}`. Точный путь зависит от вашей установки. `{host}` обозначает адрес сайта, `{namespace}` — все группы, `{project}` — первую группу. Для других страниц доступны `{commit}`, `{taskId}`, `{prId}`. Проверьте пример и конечный адрес. Ненужные шаблоны оставьте пустыми. Авторизация остаётся в браузере.
4. Создайте коммит, выберите задачу или текущую ветку и нажмите **«Подготовить»**. Сверьте файлы и проверки. После смены ветки в терминале обновите Pull Requests. Если сравнение изменилось, скопируйте нужный текст перед заменой черновика. Перед открытием формы IDE заново сверит опубликованные коммиты исходной и целевой веток. Вставьте в IDE номер PR и ссылку на него.
5. Привязка сохраняет локальный снимок. Укажите статус вручную. CI, согласования и слияние проверяйте на сайте. По истории Git нельзя однозначно установить слияние через squash или rebase. Для сохранённого коммита можно перенести замечание в черновик исходной задачи и проверить его перед отправкой.

Автопроверка Git и правка описания с ИИ изначально выключены. При включении опроса IDE сверяет Git раз в 90 секунд, пока видна вкладка. Запрос к выбранной модели требует отдельного просмотра и подтверждения. Отправляйте только разрешённый в компании текст.

</details>

Откройте **Pull Requests → Проверки**, чтобы увидеть результаты CI для выбранного запроса на GitHub. Результаты локальных команд показаны отдельно.

![В запросе №3 на GitHub пройдены проверки Windows, macOS и Linux. Публикация релиза пропущена](docs/screenshots/pull-requests.ru.png)

<details>
<summary>Как подключить GitHub CLI, проверить изменения и опубликовать PR</summary>

Включите Git на панели **«Коммит»**. Установите GitHub CLI и войдите на GitHub.com командой `gh auth login` в терминале. Откройте **Pull Requests** на левой панели, из Git Flow или из карточки задачи. Если подключено несколько репозиториев по HTTPS или SSH, выберите нужный. IDE использует текущий сеанс GitHub CLI и не сохраняет токен в настройках.

Ищите среди загруженных запросов по номеру, названию, автору или ветке. Можно отфильтровать список по задаче, агенту и CI. В карточке доступны файлы, коммиты, проверки, обсуждение и приёмка. Для старых запросов нажмите **«Показать ещё»**. Открытая вкладка обновляется каждые 90 секунд, пока свободна. При ошибке обновления она пометит сохранённые данные. Полную историю и большие изменения смотрите на GitHub.

Для нового PR сделайте коммит в локальной задаче и синхронизируйте целевую ветку в основной папке. Выберите исходный репозиторий и проверьте коммиты. Отправка ветки, создание PR, публикация комментария и слияние требуют отдельных подтверждений. Замечание из ревью можно перенести в черновик чата без отправки. Проверяйте текст из внешних источников. Перед слиянием IDE сверяет коммиты, права, правила ветки и CI на GitHub. История локальных команд и пересечения путей показаны отдельно. После слияния на GitHub локальные ветки и рабочие папки сохраняются.

</details>

### Руководство

<details>
<summary>Чаты, модели, права, редактор и коммиты</summary>

[Очередь сообщений](#запросы-и-очередь) · [Вкладки редактора](#вкладки-редактора) · [Темы](#темы-и-панели) · [Горячие клавиши](#горячие-клавиши) · [Восстановление чата с bb](#продолжение-чата-с-bb)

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

У каждого проекта свой список чатов. Наведите указатель на разговор и нажмите **…**. На снимке в папке «Мастерские» закреплён чат с планом наблюдений за звёздами для 12 гостей.

![В папке «Мастерские» открыт закреплённый чат. В меню видны команды экспорта в Markdown и PDF и переноса в архив](docs/screenshots/chats.ru.png)

| Что хотите сделать | Как это сделать |
|---|---|
| Оставить важный чат в начале группы | Нажмите **Закрепить**. Команда **Открепить** вернёт чат на место по дате. |
| Создать папку для чата | Выберите **Переместить в папку… → Новая папка…**, введите имя и нажмите Enter. |
| Перенести чат | Нажмите **Переместить в папку…** и выберите имя папки или **Без папки**. Пустые папки исчезают. |

Нажмите на имя папки, чтобы свернуть или развернуть её. Для переименования нажмите на карандаш рядом с именем. Папки чатов существуют только в IDE. Файлы проекта остаются на месте.

#### Экспорт и восстановление чатов

Длинные ячейки таблиц в PDF продолжаются на следующей странице. Если сохранить изменения чата не удалось, IDE предупредит и оставит проект открытым. Проверьте свободное место и права на запись, затем повторите закрытие. Если история не читается, проверьте резервные копии `state.broken*.json` в папке чатов.

1. **Сохраните копию на компьютере.** Выберите **… → Экспорт в Markdown**, чтобы отредактировать текст, или **Экспорт в PDF**, чтобы поделиться документом или распечатать его. Укажите новое имя файла. В копию входят сообщения, уточнения и имена файлов. Сами вложения, служебные шаги и журналы инструментов в неё не попадают. IDE скрывает распознанные секреты и доступные ей ключи из настроенных подключений. При экспорте ссылки не открываются, изображения не загружаются. Перед отправкой проверьте текст.
2. **Уберите чат в архив.** Дождитесь окончания ответа и выберите **… → В архив**. Когда в архиве есть чаты, рядом с кнопкой **Новый** появляется значок архива.
3. **Верните чат.** Нажмите на значок архива и выберите **… → Восстановить**. Отправка нового сообщения тоже вернёт чат в основной список. Для чтения и экспорта восстанавливать чат не нужно.

![В меню архивного чата «Вечер под звёздами» видна команда «Восстановить». Справа видна копия переписки в файле «Мастерская.pdf»](docs/screenshots/archive.ru.png)

#### Запросы и очередь

Неотправленный текст сохраняется локально для каждого проекта и чата. При восстановлении черновика отправка не происходит. Известные секреты маскируются. Вложения, временная очередь и разовые разрешения в черновик не входят. Перед отправкой проверьте текст и заново приложите файлы.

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
2. В разделе **«Настройки → Модели»** добавьте модель и выберите **Codex CLI**. IDE проверит вход и прочитает каталог через `codex debug models` без отправки сообщения. Выберите модель из списка или введите ID. При `default` модель и размышление выбирает CLI.
3. Сохраните настройки. Под полем чата откройте меню модели и выберите **«Обновить модели Codex CLI»**, чтобы обновить сохранённый список подключения. Обновление доступно и в настройках. В списке могут быть встроенные модели. Доступ зависит от учётной записи. Каталог bb хранится отдельно.
4. Кнопка **«Проверить подключение»** отправит короткий запрос за счёт лимита Codex. Сохраните настройки и выберите модель под полем ввода. Для начала можно попросить «Объясни устройство проекта» в режиме чтения.
5. Выберите конкретную модель из списка, чтобы увидеть её уровни размышления. Если ID отсутствует в каталоге, поддержка уровней с пометкой **«Вручную»** не подтверждена. На вкладке **«Исполнение»** можно выбрать разные уровни для исполнителя и автоматического ревьюера. Сохраните настройки для задачи или проекта.

![В настройках моделей выбраны Codex CLI и модель default. Ниже находится кнопка «Проверить подключение»](docs/screenshots/codex.ru.png)

![В черновике вопрос о поле, которое ожидает клиент. Под ним выбраны модель Codex, очень высокий уровень размышления и режим чтения](docs/screenshots/codex-chat.ru.png)

*Запрос на снимке ещё не отправлен. Доступные модели и уровни размышления зависят от каталога CLI и вашего аккаунта.*

<details>
<summary>Как выглядят настройки после загрузки списка моделей</summary>

![Модель из локального каталога CLI, кнопки выбора и обновления списка и уровень размышления](docs/screenshots/codex-models.ru.png)

</details>

IDE передаёт переписку и список доступных инструментов локальной команде Codex. Команда использует ваш вход и обращается к сервису модели. Вводить ключи Codex в IDE не нужно. Для каждого шага IDE запускает отдельный временный сеанс `codex exec` в режиме чтения без пользовательской конфигурации CLI. Историей чата, разрешениями, правками и откатом управляет IDE. Результат появляется после каждого шага. Если команда не поддерживает `--ignore-user-config`, обновите Codex CLI.

**Загрузить модели** проверяет вход и читает каталог. **Проверить подключение** отправляет один короткий запрос с расходом лимита. Ожидание можно остановить. Для успеха нужен один вызов `check` со значением `word = ok`. Время и выбранная модель относятся к текущему сеансу. При `default` точную модель выбирает CLI. Статус «свободен» говорит только о занятости агента.

При отказе в доступе проверьте код ошибки ОС и подсказку Codex CLI. По сообщению CLI программа может определить, где искать причину — в профиле Codex, временной папке, файле схемы ответа или песочнице Windows. Если ресурс неизвестен, проверьте доступ в том же сеансе пользователя. Оставьте защиту системы включённой.

Если выбранная модель Codex недоступна, попробуйте `default`. При отказе 403 проверьте права аккаунта и ограничения сети или прокси. При ошибке входа выполните `codex login status` и при необходимости войдите снова.

#### Продолжение чата с bb

Если при чтении истории или статуса текущей задачи пропала связь, IDE повторяет чтение до десяти минут. Чат продолжается с последней полученной записи. Повторно отправлять запрос не нужно. Ожидание можно прервать кнопкой «Остановить». Об ошибке входа или нехватке прав IDE сообщит сразу.

Если связь не восстановилась или документ не удалось скачать, проверьте состояние задачи в bb. Нажмите **«Продолжить»** в исходном чате, чтобы получить результат без повторной отправки запроса.

Если bb сообщает о другом проекте, компьютере или папке, проверьте исходную задачу и верните прежние настройки подключения. Если у команды нет кода выхода или журнал оборвался, сверьте результат в bb. Кнопка **«Продолжить»** повторяет чтение журнала без повторного запуска команды.

- **bb подтвердил доставку.** Каждое уточнение остаётся там, где вы его отправили, даже после повторного открытия проекта. Отправлять его заново не нужно.
- **Подтверждения нет.** IDE ставит очередь на паузу и возвращает уточнение в начало списка. Проверьте переписку. Если агент уже учёл поправку, удалите её из очереди перед запуском.

В этом примере связь с тестовым bb оборвалась после трёх уточнений. Когда работа возобновилась, агент включил в приглашение все три детали — наблюдение в телескоп, 12 свободных мест и время начала занятия.

![После восстановления чата с bb видны три сообщения с пометкой «Ваше уточнение» и готовое приглашение в мастерскую астрономии](docs/screenshots/resume.ru.png)

#### Работа с файлами и доступ

- **Работа без модели.** В режиме «Код» создайте файл или папку из карточки проекта. Сверните чат, чтобы расширить редактор. Рядом с кнопкой «Показать чат» появится подсказка, если нужен ответ. В шапке файла видны путь и режим. Если файл переместили и его не удалось опознать, найдите его или сохраните новую копию.
- **Начать задачу Git.** Если в папке нет репозитория, откройте «Коммит» и следуйте подсказке. Для рабочего дерева нужен первый коммит. Удалённый репозиторий для локальных задач не требуется.
- **Просмотр и правка.** Перед Ctrl+Home или Ctrl+End щёлкните в файле (на macOS используйте Command). В поиске видны строка и столбец, минус отмечает удалённую строку. Если правка недоступна, раскройте «Просмотр». После восстановления доступа нажмите «Проверить снова». Текстовый файл только для чтения можно скопировать под новым именем внутри проекта.
- **Перед отправкой.** Проверьте имя, тип и размер. Кнопка **Просмотр** показывает локально до 2 000 символов из выбранных строк файла UTF-8 размером до 64 КиБ. «Убрать» оставит файл на диске. Перед запуском задачи bb в привязанном рабочем дереве снимите все вложения.
- **Анализ вложений.** Прикрепите файл, напишите вопрос и выберите **Анализ вложений → Предпросмотр на компьютере**. Проверьте получателя, строки или страницы PDF, пропуски, оценку токенов и размер запроса. По кнопке **Показать источник** можно прочитать подготовленный текст. Для запуска нажмите **Подтвердить и отправить**. Обычная кнопка **Отправить** работает как раньше.
- **Выбор режима.** По умолчанию Assisted готовит текст для одной отправки. Auto подбирает способ для каждого файла, Native передаёт совместимый текст, изображение или PDF целиком, Hybrid позволяет сочетать фрагменты с изображениями. Для PNG и JPEG включите Vision и проверьте весь файл, включая метаданные. При чтении текста IDE отмечает пропущенные сканы. В **Лимитах запроса** можно разрешить вызовы чтения и проверить ограничения CLI.
- **Посчитать без модели.** Откройте **Анализ вложений** для XLSX, XLSM, CSV или TSV. Для Excel укажите точное имя видимого листа. Введите диапазон, например `B1:C20`. Выберите **Сумма** для одного столбца или **Сравнить суммы** для двух соседних. Отметьте строку заголовков, если она входит в диапазон первой. Введите общую единицу, например `RUB`, и нажмите **Посчитать без модели**. Вопрос и отправка не требуются. IDE считает пропуски отдельно, складывает сохранённые десятичные значения без округления и вычитает правый итог из левого.
- **Спросить об итоге.** Напишите вопрос в чате, проверьте предпросмотр и подтвердите передачу расчёта. Для передачи самого диапазона выберите **Ячейки**. Скрытые листы, строки и столбцы блокируют выборку. Сохранённые значения формул могут устареть, суммировать их нельзя. Проверьте единицы, особенно если заголовок остался за границами выборки. Объяснение модели показывается отдельно от расчёта IDE. Для вопроса о диаграмме приложите изображение. В CSV разделитель — запятая, в TSV — табуляция. Используйте UTF-8 и десятичную точку для сумм. Перенос внутри кавычек не начинает новую строку.
- **Фрагмент Word или PowerPoint.** Нажмите **Абзацы** или **Слайды**. Для поиска оставьте поле пустым, для выбора укажите `149` или `2-5`. Нажмите **Показать источник** и проверьте раздел, абзац и ячейку таблицы или номер слайда. Абзацы считаются с 1, включая заголовки, пустые абзацы и абзацы в ячейках. Страницы Word зависят от вёрстки, поэтому их номера не указываются.
- **Отдельный рисунок Office.** Выберите Auto или Hybrid, модель с Vision и свободный ответ. Укажите один абзац или слайд и номер рисунка внутри него, начиная с 1. Перед отправкой проверьте весь рисунок, включая обрезанные края. К отправке готовится только этот рисунок. При анализе текста пропускаются рисунки, заметки и внешние ресурсы. В обычном чате заметки могут попасть в текст.
- **Схема в PDF.** В Auto или Hybrid с Vision нажмите **Страницы PDF**. Укажите `7,90` и выберите страницу `7` как изображение. На предпросмотре проверьте всю картинку на конфиденциальные данные. Нажмите **Показать источник**, чтобы прочитать текст со страницы 90. Кнопка **Открыть стр.** ведёт к оригиналу в проекте. Без Vision можно отдельно спросить о тексте со страницы 90. Распознавания сканов нет.
- **PDF целиком.** Если провайдер поддерживает Responses, выберите его в **Настройки → Модели → Протокол API**. Для выбранной модели включите передачу PDF и отдельно подтвердите поддержку схем. Выберите Native и свободный ответ, оставьте диапазон страниц пустым. Auto тоже может предложить оригинал. Проверьте файл, метаданные и встроенные материалы перед подтверждением единственной отправки. Ссылки указывают на страницы из вопроса. Сверьте интерпретацию с оригиналом.
- **Контроль подключения.** Существующие HTTP-подключения используют Chat Completions. Для Responses IDE добавляет к настроенному адресу `/responses` и указывает `store: false`. Провайдер может вести журналы. При отказе отправка останавливается. Проверьте протокол и модель перед повтором. IDE не загружает файл в отдельный файловый сервис.
- **Проверка пункта.** В Assisted или Auto задайте вопрос «Какой срок ответа по пункту 4.2?» или выберите **Найти цитату**. Нажмите **Показать найденные фрагменты**, чтобы проверить выбор. IDE берёт цитату и адрес из файла. Если модель указала пункт о регистрации, сверьте номер и смысл. Отсутствие подтверждения относится только к переданным фрагментам.
- **Сравнение.** Для дословных выдержек выберите **Сводка с источниками**, для объяснения — **Свободный ответ**. Сопоставьте разные редакции пункта. Проверьте интерпретацию изображений и предупреждения о числах. Для сканов потребуется читаемый источник.
- **Необязательный навык.** Выберите текстовую методику или **Без навыка**. Проверьте инструкцию до отправки. Анализ не запускает скрипты или MCP. Содержимое документа не активирует навыки. При изменении методики откройте предпросмотр заново.
- **Сохранение итога.** Анализ использует выбранное подключение без прошлых сообщений, инструментов агента и bb. В чате остаются вопрос, статус и ссылки на источники. Чтобы сохранить ответ, проверьте его и нажмите **Сохранить итог в чате** перед закрытием. При остановке возможен расход за уже отправленный запрос.
- **Начать с нуля.** Нажмите **Создать проект**, назовите новую папку и выберите, где её создать. В панели **Проект** нажмите **Новый файл** или **Новая папка**. Для корня используйте **Создать**, для вложенных файлов откройте **…** у папки. Чтобы переименовать файл или папку, откройте меню правой кнопкой или нажмите F2 на строке в фокусе. Сначала сохраните правки. Занятое имя заменить нельзя.

- **Чтение фрагмента.** Файлы проекта остаются на месте. При отправке внешнего файла в чате сохраняется отдельная копия до 50 МиБ. Для bb действует предел 25 МБ. Выбирайте строки в проекте или сохраните внешний фрагмент отдельным файлом. Выбор ограничивает чтение вложения. У других инструментов остаются права чата на проект.
- **Если файл изменился**, прикрепите его заново. Для обычного продолжения `Read` начните с первой строки. **Стоп** прерывает подготовку и сохраняет готовые копии. В новое сообщение bb попадают только выбранные копии. Если IDE нашла секрет в тексте, приложите обезличенный фрагмент. Для зеркала проекта по-прежнему нужно отдельное согласие.

- **Вложение из проекта.** В режиме «Код» откройте панель **Проект** и перетащите файл из дерева в чат. Отпустите его в подсвеченной области, чтобы добавить в черновик. Для отмены нажмите Esc или отпустите файл за пределами чата. Набранный текст сохранится. Если перетащить тот же файл ещё раз, второй копии не появится. Сообщение отправляете вы.

- **Секреты.** Инструменты Read и Grep скрывают содержимое секретных файлов, например `.env`. В результатах инструментов, отчётах команды, ошибках провайдера, журнале диагностики и черновиках коммитов IDE скрывает строки, в которых распознала ключи или пароли. Команда по-прежнему может читать доступные ей файлы. Проверяйте её перед запуском.

- **Работа с проектом.** Агент ищет, читает и правит файлы, запускает команды, ведёт план. Несколько чатов могут работать одновременно.
- **Доступ.** В меню под полем ввода выберите, что разрешено агенту в этом диалоге. В «Коде» по умолчанию агент спрашивает перед каждой командой. Ещё есть «Только чтение», «Правки без команд» и «Полный доступ». В «Чате» у обычной модели на выбор «Только чтение» и «Файлы чата». Выбор действует со следующего сообщения. Пункт «Как в настройках» возвращает общий режим. С него начинается каждый новый диалог.
- **Полный доступ на одно сообщение.** Выберите этот пункт в меню «Доступ», чтобы агент мог запускать команды без вопросов в рамках одного запроса. Сразу после отправки или добавления в очередь меню вернётся к прежнему режиму. Разрешение останется только у этого сообщения в очереди. Если вернуть его в поле ввода или повторить запрос, разрешение нужно выбрать заново. У обычной модели в «Чате» команды по-прежнему недоступны. Если bb не сообщает прежний режим сервера, со следующего запроса он спросит разрешение на команды.
- **Где работает агент.** Метка возле заголовка чата показывает, где главный агент будет работать с файлами следующего сообщения. Пока идёт работа, метка показывает место выполнения текущей задачи. Наведите на неё курсор, чтобы узнать подробности об открытой папке, файлах чата, копии проекта или собственном окружении bb.
- **Изменения рядом.** Каждый изменённый файл можно сравнить, принять или откатить.
- **Поиск в файле.** Нажмите `Ctrl+F` (`⌘F` на macOS) или лупу над файлом или сравнением версий. Регистр букв не важен. Счётчик показывает номер совпадения и общее количество. `Enter` переводит к следующему совпадению, `Shift+Enter` — к предыдущему. Редактор прокручивает текст до совпадения. Переходы работают по кругу. `Esc` закрывает поиск и возвращает фокус, агент продолжает работу. При смене вкладки поиск сбрасывается.
- **Поиск по проекту.** Нажмите `Ctrl+Shift+F` (`⌘⇧F` на macOS) или выберите **Текст в файлах** в окне быстрого поиска. Введите текст, регистр букв не важен. Выберите строку стрелками ↑ и ↓ и нажмите `Enter` или щёлкните по фрагменту. Редактор откроет файл и подсветит совпадение. Кнопка **Остановить** прерывает поиск и оставляет запрос в поле. `Esc` закрывает окно. Поиск идёт на компьютере без обращения к bb и модели. В выдаче до 200 строк из текстовых файлов до 4 МБ. Поиск пропускает двоичные файлы, секреты, папки сборки и исключённые пути. IDE читает `.gitignore` локально. После включения Git проверку выполняет он.
- **Правка файла.** Откройте файл проекта, нажмите **Изменить** и сохраните правки сочетанием `Ctrl+S` (`⌘S` на macOS). При вводе остаются номера строк и подсветка синтаксиса из просмотра. Если строка переносится по ширине окна, её номер показывается один раз. Сочетания `Ctrl+End` и `Ctrl+Home` перемещают курсор в конец или начало файла и прокручивают текст до него. Удерживайте `Shift`, чтобы выделить текст до этой позиции. Точка на вкладке означает, что есть несохранённые изменения. При закрытии вкладки, проекта или окна можно сохранить правки, отказаться от них или отменить закрытие. Кнопка **Откатить** возвращает предыдущую версию даже после повторного открытия файла. Если файл изменил агент или другой редактор, нажмите **Сравнить**, чтобы увидеть разницу между версией на диске и черновиком. Скопируйте нужные правки, прежде чем перечитать файл с диска.
- **[Вкладки редактора](#вкладки-редактора).** Переключайтесь между кодом, предпросмотром документов и сравнением версий или закрывайте несколько вкладок сразу.
- **Форматы файлов.** Можно править доступные для записи текстовые файлы UTF-8 до 4 МБ. При копировании из просмотра сохраняются пустые строки и пробелы исходного текста. Редактор сохраняет BOM, переносы LF или CRLF и уже имеющийся перевод строки в конце файла. Можно добавить один или несколько переносов в конце даже в новом файле. Файлы в других кодировках, файлы со смешанными переносами, секреты, символические ссылки, история Git и сравнения доступны только для чтения.
- **Переходы между правками.** Стрелки вверх и вниз над сравнением переводят к предыдущему и следующему блоку. Соседние изменённые строки образуют один блок. Полоска на полях отмечает текущий блок, а счётчик показывает его номер. В полях **«До»** и **«После»** видны номера строк в обеих версиях. Прочерк означает, что с этой стороны строк нет. При переходе файл и выделение остаются без изменений.
- **Проверка по блокам.** В разделе **«Изменено в проекте»** откройте текстовый файл. Выберите блок стрелками или нажмите на номер изменённой строки. **«Принять блок»** оставляет правку без перезаписи файла. **«Откатить блок»** возвращает прежнее содержимое только этих строк. IDE покажет следующий блок и запомнит ваши решения, даже если закрыть проект. Кнопки **«Принять всё»** и **«Откатить всё»** над сравнением действуют на оставшиеся правки в этом файле. Если файл изменился извне, IDE обновит сравнение и отключит действия с блоками.
- **На доработку.** Откройте правку агента, которая ждёт проверки, и нажмите на номер строки, в том числе удалённой. Чтобы выделить диапазон, нажмите на второй номер с Shift. Выберите **«На доработку»**, напишите замечание и нажмите **«В черновик»**. В исходном чате к тексту сообщения добавятся путь к файлу, номера строк до или после правки и ваш комментарий. Отправляете сообщение вы. Правка остаётся на проверке. Пока проект открыт, каждый чат хранит свой черновик и вложения.

#### Вкладки редактора

Когда вы возвращаетесь в проект, редактор восстанавливает видимость панели, порядок вкладок и последний активный файл. Открываются сохранённые файлы внутри проекта. Пропавшие файлы и имена, указывающие на секреты, пропускаются. Сохраните правки перед выходом. В настройках можно примерить тему и нажать **Сохранить** либо вернуть прежнюю кнопкой **Отмена**.

Нажмите `Ctrl+Tab`, чтобы перейти к следующей вкладке, или `Ctrl+Shift+Tab`, чтобы вернуться к предыдущей. На macOS тоже используйте Control. Вкладки переключаются по кругу в том порядке, в каком видны на панели. Если вкладка скрыта за краем окна, панель прокрутится до неё.

Щёлкните правой кнопкой по нужной вкладке или нажмите **…** в панели редактора для текущей вкладки. Выберите **Закрыть вкладку**, **Закрыть все, кроме этой** или **Закрыть все вкладки**. IDE спросит о каждом файле с несохранёнными изменениями. Если вы отмените закрытие или сохранение завершится ошибкой, вкладки останутся открытыми, а черновики сохранятся.

[Посмотреть пример с таблицей, отчётом и презентацией](#одна-таблица-два-документа).

#### От правки до коммита

Для Java-приложения с методом main подсказка **Проверьте вывод в консоль** объединяет вызовы печати по файлам. Нажмите номер строки, чтобы перейти к коду. Кнопка **Вернуться** сохраняет выбор файлов.

При обычном коммите имена файлов учитываются буквально. Если выбрать `[a].tsx`, файл `a.tsx` останется без изменений. Можно выбрать уже подготовленные в Git удаление или переименование.

- **Pull Requests.** Нажмите «К проекту» или выберите панель слева для выхода из широкого режима. Если нет удалённого репозитория, откройте справку и проверьте локальные настройки Git ещё раз. IDE сама не добавляет адрес.
- **Проверка коммита.** Переходите по строкам либо кнопками «Предыдущая» и «Следующая». Сначала устраните возможные секреты и метки конфликтов. Для советов нужно явное подтверждение с теми же файлами. Отправка на сервер выполняется отдельно.
- **Коммит.** Отметьте файлы и нажмите «Написать за меня». В поле сообщения появится черновик по шаблону команды (`[{task}] {message}`). Если номера задачи нет, введите его или нажмите кнопку ещё раз, чтобы пропустить. При подготовке черновика через bb история Git остаётся на компьютере. Текст можно поправить. По кнопке «Создать коммит» программа проверит изменения на секреты, метки конфликтов и отладочный код.
- **Ветки.** Нажмите на имя ветки вверху или Ctrl+B: найти, перейти, создать, обновить, отправить, влить, переименовать, удалить. Подробнее [ниже](#ветки).
- **Git Flow.** Значок с ветками слева: схема всех веток и путь правки по шагам. Подробнее [ниже](#git-flow-1).

</details>

<details>
<summary>Документы, темы и горячие клавиши</summary>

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

![Таблица и отчёт Word открыты в соседних вкладках. В черновике процитирована фраза о 12 свободных местах на астрономии](docs/screenshots/report.ru.png)

**2. Подготовьте презентацию.** Приложите диаграмму в формате PNG и попросите «Сделай по таблице три слайда PowerPoint. На второй слайд добавь приложенную диаграмму». Проверьте слайд рядом с ответом. В очередь можно отдельно добавить приглашение для школ и листовку для родителей.

**3. Сверьте цифры.** Откройте по очереди таблицу, отчёт и презентацию, как на снимке ниже. Нажмите `Ctrl+Shift+Tab`, чтобы посмотреть отчёт, и `Ctrl+Tab`, чтобы вернуться ко второму слайду. В обоих документах свободны 12 мест на астрономии, 6 на дизайне и 4 на робототехнике. Чтобы оставить только презентацию, выберите **… → Закрыть все, кроме этой**.

![На втором слайде диаграмма с 22 свободными местами. Над ней открыто меню вкладок, а слева в очереди на паузе два запроса](docs/screenshots/slides.ru.png)

#### Как открыть, проверить и сохранить файл

- В разделе **Файлы для вас** нажмите **Посмотреть**, чтобы открыть документ в IDE. Кнопка **Открыть** запустит приложение для этого формата, а **Показать в папке** покажет локальную копию.
- Ссылка **Скачать** в ответе открывает окно сохранения копии. Выберите новое имя или другую папку. Остальные ссылки на эти файлы открывают их в IDE. Это работает и в сохранённых ответах bb. Если картинки для галереи остались на сервере, а в ответе одна презентация PPTX, ссылка **Предпросмотр презентации** откроет её в IDE.
- В режиме **Просмотр** PDF и изображения (PNG, JPEG, BMP, TIFF, статичный GIF) открываются напрямую. В Windows Word и PowerPoint готовят страницы по локальным копиям DOCX и PPTX. Листы таблиц показывает панель Excel со своими элементами управления.
- Стрелки переключают страницы и слайды, `−` и `+` меняют масштаб, нажатие на проценты сбрасывает его. При переключении окон сохраняются страница, масштаб и прокрутка. IDE хранит последние результаты экспорта из Office в памяти и быстрее открывает их повторно. Если файл изменился, при возврате в IDE вы увидите новую версию.
- **Без Microsoft Office** для просмотра файлов Office и OpenDocument (ODT, ODS, ODP) можно установить LibreOffice на Windows, macOS или Linux. Если программа установлена в нестандартную папку, укажите полный путь к `soffice` в переменной `YUPHY_LIBREOFFICE`. Печатная разметка, шрифты и разбивка на страницы могут отличаться.
- Режим **Упрощённый** включается вручную для DOCX, XLSX, PPTX и их вариантов с поддержкой макросов. Можно переключать листы и листать слайды. На слайдах PowerPoint видны сгруппированные векторные рисунки и сохраняются ручные переносы строк. Шрифты берутся с компьютера. Часть оформления, диаграмм и объектов может пропасть.
- В режиме **Текст** нажмите `Ctrl+F` (`⌘F` на macOS) для поиска по извлечённому тексту. Если нет движка или автоматический просмотр отключён из-за метки загрузки из интернета, макросов или внешних данных, нажимайте **Открыть отдельно** только для файлов, которым доверяете.

**Поддержка Office.** Правка означает работу встроенных инструментов агента. Последние два столбца относятся только к **Анализу вложений**. Эта команда не запускает офисные программы и не передаёт оригиналы Office.

| Формат | Чтение текста | Просмотр | Правка | Передача текста | Передача одного рисунка |
|---|---|---|---|---|---|
| DOCX / PPTX | Да | Упрощённый или локальный движок | Да | Основной текст / слайды | Встроенный PNG или JPEG |
| DOCM / PPTM | Да | Упрощённый | Нет | Основной текст / слайды | Встроенный PNG или JPEG |
| XLSX / XLSM | Да | Упрощённый | Только XLSX | Видимый диапазон или итоги | Нет |
| CSV / TSV | Текст | Текст | Текст | Записи или итоги | Нет |
| ODT / ODP / ODS | Нет | Через LibreOffice | Нет | Нет | Нет |
| DOC / PPT / XLS / RTF | Нет | Нет | Нет | Нет | Нет |

**Ограничения форматов.** Встроенные инструменты не распознают текст на сканах и картинках. Старые `.doc`, `.xls` и `.ppt` нужно сначала преобразовать в современные форматы. Файлы с макросами (`.docm`, `.xlsm`, `.pptm`) доступны только для чтения. При правке книги встроенные инструменты сохраняют готовые диаграммы и сводные таблицы. Создание новых пока не поддерживается. На слайде выше использована готовая картинка.

### Темы и панели

- **Панели.** Три кнопки справа вверху независимо скрывают и возвращают левую панель (Ctrl+Shift+L), нижнюю панель и редактор (Ctrl+Shift+R). Вкладки остаются открытыми. При открытии файла редактор появляется снова. На macOS используйте ⌘ вместо Ctrl.
- **Терминал.** В Windows рядом с оболочкой видна кодировка вывода. Если буквы искажены, выберите **Windows-1251**, **OEM 866** или **UTF-8** для одной команды. «Прочитать иначе» меняет кодировку последнего доступного вывода в памяти без повторного запуска. Автоматический выбор может ошибаться. Затем вернётся режим **Авто**. Ctrl+J открывает и скрывает терминал под рабочей областью. Чтобы изменить высоту, потяните за верхнюю границу. Терминал запускает команды в папке проекта и показывает вывод команд агента. Программы, которые задают вопросы или рисуют на весь экран, в нём не работают.
- **Оформление.** Справа вверху можно выбрать тему «Тёмная», «Светлая», «Полночь» или «Бумага». Значок окна берёт цвета акцента и панелей из темы, в том числе при предпросмотре своих цветов. В разделе «Настройки → Общие» есть образцы тем, переключатель анимаций и выбор языка.
- **Свои цвета.** В разделе «Настройки → Общие» включите «Настроить цвета вручную». Выберите элемент окна или тип ветки Git Flow. Подберите цвет ползунками или вставьте HEX-код. При необходимости программа подправит контраст для читаемости. Нажмите «Сохранить». Если снять галочку, свои цвета останутся в памяти. «Сбросить цвета» очистит только правки выбранной темы.

![Ручная настройка цветов интерфейса и Git Flow в теме «Полночь»](docs/screenshots/themes.ru.png)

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

</details>

<details>
<summary>Студия агентов, ветки и Git Flow</summary>

### Команда агентов

![Студия в теме «Бумага». Искра передаёт исправление Призме на проверку](docs/screenshots/studio.ru.png)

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

![Слева черновик коммита для двух файлов, справа граф веток, сообщения, авторы, хеши и даты](docs/screenshots/git-flow.ru.png)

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

</details>

<details>
<summary>Сервер bb, память проекта и локальные данные</summary>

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

**Только чтение.** bb 0.51 и 0.52 разрешают правку файлов даже в самом строгом режиме выполнения. Если выбрано **«Только чтение»**, IDE останавливает новый запрос к bb до его отправки при работе прямо в папке проекта. Для просмотра без правок можно выбрать Codex CLI напрямую в IDE и оставить режим **«Только чтение»**.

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

</details>

### Если не получилось

**Обратная связь.** Нажмите **Обратная связь** внизу окна или откройте **Настройки → О программе → Обратная связь**. Сообщите об ошибке или предложите функцию. Проверьте текст, уберите личные данные и при необходимости исправьте версию или ОС. Кнопка **Открыть GitHub** передаёт текст из предпросмотра в адресе страницы. Он может остаться в истории браузера. Длинный текст скопируйте и вставьте в пустую форму. Публикацию вы подтверждаете на GitHub. IDE не прикрепляет файлы, чаты или журналы.

- **Прокси.** Добавьте в `~/.gradle/gradle.properties` (в Windows `%USERPROFILE%\.gradle\gradle.properties`) строки `systemProp.https.proxyHost=…` и `systemProp.https.proxyPort=…`.
- **Сборка не достаёт до сети.** Нужны `services.gradle.org`, `plugins.gradle.org`, `repo.maven.apache.org`, `dl.google.com`, а для Java ещё `api.adoptium.net` и `github.com`.
- **В пути к папке есть русские буквы** и сборка падает: перенесите папку, например, в `C:\yuphy`.
- **Окно не открывается.** Посмотрите `~/.yuphy/log.txt`. На старой видеокарте или в виртуальной машине задайте переменную `SKIKO_RENDER_API=SOFTWARE`.

### Для разработчиков

В [руководстве для участников](docs/CONTRIBUTING.md#как-помочь-проекту) описано, как сообщить об ошибке, предложить функцию, запустить программу у себя и подключить тест.

В [docs](docs/) собраны руководства и снимки экрана, в [launchers](launchers/) лежат сценарии запуска и сборки Windows-приложения. Для запуска используйте файлы `start` в корне проекта.

Движок на Java 21 находится в `src/main/java/yuphy/engine`, приложение на Kotlin и Compose Desktop — в `src/main/kotlin/yuphy/desktop`. Найти нужный слой и пакет поможет [описание архитектуры](docs/ARCHITECTURE.ru.md).

Начните с [правил репозитория](AGENTS.md) и [контекста проекта](docs/CONTEXT.md). В таблице выберите разделы по задаче. Например, в [решениях по редактору](docs/context/editor.md) описано сохранение правок, а в [разделе о данных](docs/context/storage.md) — восстановление сеанса. У команды агентов есть отдельный файл поручения `.digital-agent/<задача>/CONTEXT.md`.

После каждой задачи обновляйте английскую и русскую части README. Описывайте текущие возможности и порядок работы. Историю выпусков оставляйте в [журнале изменений](CHANGELOG.md).

Для полной проверки выполните `./gradlew selfTest`. Чтобы запустить две независимые группы проверок приложения в отдельных JVM, используйте `./gradlew selfTest -PparallelDesktop=true`. В PowerShell замените `./gradlew` на `.\gradlew.bat`. Проверки, работающие с одним проектом, сохраняют порядок.

[Сборка на GitHub](.github/workflows/build.yml) проверяет каждый запрос на слияние на Windows, macOS и Linux и открывает собранную программу. Время компиляции видно в шаге **Compile test classes**, время выполнения — в **Tests**. На всех трёх платформах независимые группы тестов приложения выполняются параллельно в двух JVM. В журнале метка `slow` отмечает проверки от пяти секунд. После слияния GitHub может использовать результаты повторно, если дерево файлов в точности совпадает с проверенным. Пакеты для выпуска всегда собираются и проверяются заново по тегу.

### Лицензия

yuphy IDE — свободная программа под лицензией [GNU GPL только версии 3](LICENSE). Её можно использовать, изучать, менять и передавать другим. При распространении изменённой версии предоставьте соответствующий исходный код на условиях той же лицензии в порядке, предусмотренном GPL. Гарантий нет.

**Укажите автора.** [Условие об авторстве](NOTICE.md) по пункту 7(b) GPL распространяется на весь продукт, включая оригинальный код, ресурсы и документацию. Если вы распространяете yuphy IDE целиком или по частям, в виде исходников или сборок, с изменениями или без них, сохраните подпись **yuphy IDE — Abibulla Akimov** в самих материалах или в правовых уведомлениях программы.

Свой вклад можно подписать отдельно. Если вы просто создали файл в IDE, подпись не нужна.

© 2026 Абибулла Акимов. Чужие библиотеки и шрифты перечислены в [THIRD-PARTY.md](THIRD-PARTY.md).
