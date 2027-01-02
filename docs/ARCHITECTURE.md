# How yuphy IDE is built

[По-русски](ARCHITECTURE.ru.md)

Two parts live in one program, and there is nothing between them but calls: no web server, no open port.

- **The engine** (`src/main/java/yuphy/engine`, Java 21) talks to models, runs tools, leads the team. It knows nothing of the program and needs only Gson and PDFBox.
- **The program** (`src/main/kotlin/yuphy/desktop`, Kotlin and Compose Desktop) shows chats, files, git and servers of bb.

## Layers of the program

Every layer knows only the ones inside it.

```
ui ──────────────┐
                 ├──► application ──► domain ──► common
infrastructure ──┘         │            │
                           └────────────┴──► engine

Main.kt puts all of them together, and nobody else knows them all.
```

| Layer | What is there | What is not |
|---|---|---|
| `common` | translations, JSON fields, the kind of the system, writing a file safely | anything about agents |
| `domain` | chats, settings, branches, servers of bb and the rules for them; the same input always gives the same answer | files, network, threads, the window |
| `application` | what the user does: asking, taking a change back, committing, working with bb. Ports in `application/port` say what it needs from the outside | the window, HTTP, starting programs |
| `infrastructure` | the ports for a real computer: settings on the disk, protected storage, processes, ssh, bb | the window |
| `ui` | screens by packages; the state of a big form stands beside it (`ComposerState`, `SettingsDraft`) | files, network, `infrastructure` |

`ArchitectureTests.kt` holds these rules: a wrong import fails the build. It also checks that packages do not go in circles. `RepositoryTests.kt` holds the other rules of [AGENTS.md](../AGENTS.md).

## Where to look

| What | Where |
|---|---|
| Start of the program | `StartOptions.kt`, `Main.kt`, `ui/window/MainWindow.kt`. On Linux, `launchers/launch-linux.sh` selects a UTF-8 locale before the packaged JVM starts. |
| State of the whole program | `ui/state/App.kt` |
| Left and bottom panels, editor visibility and resizing | `ui/state/Navigation.kt`, `application/editor/EditorTabs.kt`, `ui/frame/WorkArea.kt` |
| Transitions when opening, hiding or switching panels | `ui/kit/Transitions.kt` |
| Theme presets, Git Flow colors and contrast | `ui/theme/Palette.kt`, `ui/theme/Appearance.kt`, `ui/theme/CustomColors.kt` |
| Custom color preview before saving | `ui/settings/CustomTheme.kt`, `ui/settings/SettingsDraft.kt`, `ui/frame/Root.kt` |
| Feedback form and GitHub issue preview | `ui/settings/FeedbackWindow.kt`, `domain/settings/Feedback.kt` |
| Window icon in the active palette | `ui/theme/WindowIcon.kt`, `ui/window/MainWindow.kt` |
| Agent studio and standalone demo script | `domain/team/TeamActivity.kt`, `ui/agents/TeamPanel.kt`, `ui/agents/StudioScene.kt`, `ui/agents/Studio.kt`, `ui/agents/PixelAgent.kt` |
| Current roster and participants saved with a reply | `application/chat/AnswerRoster.kt`, `domain/team/TeamHistory.kt`, `application/project/Workspace.kt` |
| Stable agent portraits, customization and drawing | `domain/settings/AgentAvatar.kt`, `ui/settings/AvatarEditor.kt`, `ui/agents/PixelAgent.kt`, `ui/theme/StudioColors.kt` |
| Named teams, per-chat selection and the roster for a running answer | `domain/settings/AgentTeam.kt`, `domain/settings/Settings.kt`, `ui/settings/TeamPage.kt`, `ui/chat/ComposerBar.kt`, `application/chat/ModelSelection.kt`, `application/chat/ModelAnswers.kt`, `application/chat/BbAnswers.kt`, `engine/AgentEngine.java` |
| Token counts per reply and participant | `engine/agent/Usage.java`, `application/bb/BbTokenUsage.kt`, `application/chat/AnswerBuilder.kt`, `domain/team/TaskTokens.kt`, `ui/chat/TokenCard.kt`, `ui/chat/TokenChart.kt` |
| Command results and review decisions by round | `engine/agent/TeamTask.java`, `engine/agent/TeamMember.java`, `domain/team/AgentRound.kt`, `ui/agents/RoundPanel.kt` |
| An open project and its parts | `application/project/Workspace.kt` |
| Per-project draft text and editor positions | `application/project/WorkspaceSession.kt`, `application/chat/MessageDraft.kt`, `application/editor/EditorTabs.kt` |
| Local start, chat visibility and returning from Pull Requests | `ui/frame/FileStart.kt`, `ui/frame/WorkArea.kt`, `ui/pulls/LocalRepository.kt` |
| Picker reconciliation by file identity | `application/editor/FileRecovery.kt`, `application/port/EditorStorage.kt`, `infrastructure/system/WindowsFileId.kt` |
| Reinterpreting the last output without running a command | `engine/process/TerminalText.java`, `application/project/Console.kt`, `ui/editor/ConsolePanel.kt` |
| Rechecking a selection and branch before committing | `application/git/CommitPanel.kt`, `ui/git/CommitPanelView.kt` |
| Create or rename one project entry | `application/editor/ProjectEntry.kt`, `ui/side/FilesTree.kt`, `ui/frame/NewProject.kt` |
| Document preview in the editor | `ui/editor/DocumentView.kt`, `ui/editor/SheetView.kt`, `application/port/EditorStorage.kt`, `infrastructure/system/LocalEditorStorage.kt`, `engine/document/office/OfficePreview.java`, `engine/document/pdf/PdfDocuments.java` |
| Local document renderers, Windows worksheet pane and image previews | `application/port/OriginalPreview.kt`, `infrastructure/system/OfficeLayout.kt`, `infrastructure/system/PreviewCache.kt`, `office/preview.ps1`, `engine/document/office/OfficePackage.java`, `infrastructure/system/WindowsOffice.kt`, `ui/editor/OfficePanel.kt`, `infrastructure/system/PicturePreview.kt` |
| Slide layout, grouped drawings and text | `engine/document/office/SlidePreview.java`, `engine/document/office/SlideGeometry.java`, `engine/document/office/SlideText.java` |
| An agent asks for a decision | `Host.supportsUserQuestions()` enables `agent/UserQuestion.java` → `AgentEvents.ask` or `application/bb/BbQuestionCard.kt` → `ui/bb/BbQuestionForm.kt` and `QuestionDraft` → `Answers.reply` |
| Chat folders, pins and archive | `domain/chat/Chat.kt`, `application/chat/Conversations.kt`, `application/project/Workspace.kt`, `ui/side/ChatList.kt` |
| Local Markdown and PDF transcripts | `application/chat/ChatExport.kt`, `application/port/EditorStorage.kt`, `infrastructure/system/LocalEditorStorage.kt`, `ui/system/FileDialogs.kt` |
| Sending a question | `application/chat/Answers.kt` → `ModelAnswers` for models, `BbAnswers` for agents of bb |
| Checking bb versions and copying a diagnostic report | `ui/settings/BbServerCheck.kt` → `application/bb/BbDiagnostics.kt` → `application/port/BbClient.kt` |
| How events become an answer on the screen | `application/chat/AnswerBuilder.kt` |
| Comments on agent edits and drafts per chat | `ui/editor/ReviewBar.kt`, `application/editor/ReviewLines.kt`, `application/project/Workspace.kt`, `application/chat/MessageDraft.kt` |
| Edit a request in the same chat | `ui/chat/RequestEditor.kt`, `application/chat/RequestEdit.kt`, `application/chat/Answers.kt` |
| Links to files in replies and saving a copy | `ui/chat/AnswerFiles.kt`, `application/chat/AnswerFiles.kt`, `ui/system/FileDialogs.kt`, `infrastructure/system/LocalEditorStorage.kt` |
| Quote selected answer text in a chat draft | `ui/chat/Messages.kt`, `ui/chat/AnswerSelection.kt`, `application/chat/MessageDraft.kt` |
| Per-chat queue and steering the active answer | `ui/chat/QueuePanel.kt`, `application/chat/MessageQueue.kt`, `application/chat/Guidance.kt`, `application/chat/Answers.kt`, `engine/agent/Agent.java`, `application/bb/BbTaskWatcher.kt` |
| Drag a file from the project tree into a chat draft | `ui/side/FilesTree.kt`, `ui/side/ProjectFileDrag.kt`, `ui/state/ProjectFileDrag.kt`, `ui/chat/ChatPanel.kt`, `application/chat/MessageDraft.kt` |
| Change blocks and navigation in a comparison | `engine/file/Diff.java`, `domain/text/DiffBlock.kt`, `application/editor/TabContent.kt`, `ui/editor/DiffNavigation.kt`, `ui/editor/TabText.kt` |
| Accept or revert a block of an agent edit | `application/chat/AnswerChanges.kt`, `application/editor/BlockReview.kt`, `engine/change/FileJournal.java`, `infrastructure/system/LocalEditorStorage.kt` |
| Find text in a file or comparison | `domain/text/FileMatches.kt`, `application/editor/EditorTabs.kt`, `ui/editor/FileFind.kt`, `ui/editor/TabText.kt` |
| Local project search and Git ignore rules | `ui/frame/SearchWindow.kt`, `ui/frame/SearchState.kt`, `application/editor/ProjectFiles.kt`, `application/FolderRules.kt`, `application/editor/SearchPaths.kt`, `application/editor/ProjectSearch.kt` |
| File drafts, conflict checks, saving and undo | `application/editor/FileDraft.kt`, `application/port/EditorStorage.kt`, `infrastructure/system/LocalEditorStorage.kt`, `engine/change/FileJournal.java`, `ui/editor/DraftEditor.kt`, `ui/editor/DraftAppearance.kt`, `domain/text/Highlight.kt`, `ui/state/CloseEdits.kt` |
| A copy of a project on a server of bb | `application/bb/ProjectMirror.kt`, `FileMirror` and `FileTransfer` by default, `MirrorStore` and `MirrorHistory` after opt-in, `MirrorWriter` in both modes |
| Branches and Git Flow | `application/git` |
| Navigating revisions and reading one branch's history | `ui/git/HistoryNavigation.kt`, `ui/git/HistoryState.kt`, `application/git/GitFlowReader.kt` |
| Commit history, search and paths shared with pending chat edits | `ui/git/CommitHistory.kt`, `ui/git/HistoryRow.kt`, `ui/git/HistoryDetails.kt`, `application/git/CommitOverlaps.kt` |
| The way into the engine | `AgentEngine.java` |
| One answer of a model, step by step | `engine/agent/Agent.java` |

## The engine

| Package | What it does |
|---|---|
| `api` | what the program gives to the engine (`Host`) and what the two talk about |
| `agent` | an answer: the conversation, permissions, the plan, the team, memory of the project |
| `tool` | what a model can call, one class for a tool |
| `llm` | OpenAI-compatible providers: requests, streams, their oddities and mistakes. Codex CLI uses `CodexCli` and `CodexProtocol` for ephemeral model calls over standard input and JSONL output. The engine checks each requested tool and applies its normal permissions. `CodexDiscovery` reads the local CLI catalog on explicit provider selection or refresh. `CodexCatalog` resolves an exact ID or a single case variant and supplies reasoning levels to the menus and endpoint. `RunSettings` keeps worker and reviewer levels keyed by recipient outside the approved specification. |
| `mcp`, `skill` | MCP servers and skills |
| `document` | Word, Excel, PowerPoint and PDF: `content` reads Markdown, `office` and `pdf` read and make files. The parts that are the same in every new file lie in `src/main/resources/office` |
| `change` | old contents of changed files, so that every change can be taken back |
| `file`, `git`, `commit`, `process`, `common` | the ground the others stand on |

An answer goes to the program as events: `text`, `think`, `step`, `edited`, `usage`, `done` and others. They come from a background thread; `ProjectScope.ui` brings them to the thread of the window.

## Connection capabilities

`ProviderProfile` describes a selected endpoint, adapter revision, model and settings. Each capability needs evidence for both the adapter and the model. A catalogue entry alone leaves support unknown. The settings card reads local facts without fetching keys. `MaterialRoute` plans one approved source at a time. It stages authorized fragments locally and cannot open a path or send a document by itself.

The protocol belongs to the connection. Old settings select Chat Completions. For Responses, `ResponsesRequest` maps typed input and function schemas, `ResponsesEvents` checks indexed SSE fragments against terminal output and `ResponsesReader` releases complete batches only. `ResponsesTurn` keeps encrypted items in memory within the operation. It uses the same HTTP client without protocol fallback, Files API or server-side history. Each tool receipt references the original call ID.

`OriginalPdf` uses the existing checked original stream only when the model declares PDF support, with a separate capability for diagrams. Explicit page selections exclude the original. The preview requires separate consent for the entire container. Native PDF analysis spends one send, including Base64 in the byte budget. Links to pages in the question are unverified.

`LlmClient.request` snapshots input and schemas. `RequestBudget` checks the recipient and final fields, then charges each HTTP attempt or CLI launch before dispatch. Selected-text analysis has a single send and no tools. In a bounded agent run `ToolBatch` checks the whole reply against the offered schemas before `ToolCalls` can invoke the existing access checks. Only independent reads can share a batch. Regular chat keeps its provider extensions and ordered edits. Both paths reject a model override, an incomplete group or a repeated call ID within the operation.

### One-model file analysis

The composer opens an optional `AnalysisSession`. It snapshots the chat, workspace, selected connection, credential revision, permission policy, draft and attachment stamps. `AnalysisSource` binds the approved representation to a pinned `SourceRef` and `MaterialRoute.Selection`. The local preview reads the saved version. It refuses dirty editor buffers, excluded paths and broader ranges. Prepared data has no access to commands or the agent toolbox. The ordinary send queue and model history are independent.

`OneModel` measures the serialized UTF-8 body or CLI input and estimates the context including the output reserve. `AnalysisWindow` also provides an offline calculation for versioned code fragments. A planned `RequestBudget` disables transport retries. On an explicit Tools declaration, `AnalysisInput` accepts only selected text IDs and batches the corresponding read receipts. Only a preapproved Auto fallback on a definitive unsupported-parameter error may switch to direct text. A new selection requires a new preview. CLI runs require process permission and explicit confirmation. Strict network budgets block CLI.

For Word and PowerPoint, `OfficeRead` checks a paragraph or slide grant against the pinned source and recipient. `OfficeArchive` bounds ZIP reads. `OfficeExcerpt` feeds the existing `MarkupText` scanner in presentation or paragraph order. `OfficeAnalysis` keeps the coordinates with each excerpt through ranking and verification. A separate grant selects one embedded picture for Vision. Neither path launches a renderer or opens external links. Ordinary chat, document editing and local preview retain their existing readers.

For XLSX, XLSM, CSV and TSV, `TableRead` pins the source version and checks a grant covering the sheet, rectangle, header choice, operation and unit. A line grant cannot become a record grant. `WorkbookRange` streams a single bounded worksheet and resolves only selected shared strings. `TableReader` counts delimited records across quoted line breaks. `TableCells` retains a sparse selection or accumulates decimal totals. Local calculations stop here. For a confirmed analysis, `TableAnalysis` supplies the selected representation through `OneModel`. `AnswerEvidence` preserves the IDE result separately from unverified prose. This path never evaluates formulas or offers the original workbook.

For PDFs, `PdfSelection` binds page numbers and representation to the recipient. `PdfRead` freezes the grants, checks extraction rights and feeds one page at a time from a single `PdfPass`. PDFBox uses an 8 MiB stream buffer and up to 248 MiB in a temporary directory per pass. These limits exclude the Java object graph. `PdfAnalysis` ranks text incrementally or combines selected text with one explicitly previewed full-page image (up to two million pixels). The image requires Vision and a separate confirmation. A masked text layer blocks that image. There is no OCR. The editor checks the local source again before opening a page. Analysis results never enter the preview cache.

In Assisted or Auto, `EvidencePlan` divides a bounded local search across selected sources after range and privacy checks. `EvidenceSearch` retains coordinates and nearby context. `AnswerEvidence` accepts only IDs in this submission and builds quotes from the pinned excerpts. `CheckedAnswer` scopes references to the request part, file and revision. A match is evidence of wording, never a write grant. Free answers keep their explanation and visual interpretations are labelled separately.

`AnalysisSkill` uses installed skill metadata and the active project to resolve an optional reading method. Manual selection takes priority. An unavailable or changed requirement stops the dependent operation. The text counts toward the same request budget. No resource catalogue, script execution, MCP or second model is involved.

Only the question, local status, addresses, reported usage and a user-approved summary enter display history. The optional `Message.analysis` flag defaults to false. It keeps these pairs out of normal retries, handoff to another provider, task progress and decision stamps. Answer coverage remains unknown.

## Reading attachments

`MessageDraft` keeps a metadata stamp. Only an explicit preview opens the selected small text locally. At send time `AttachedFiles` passes a chat-specific `SourceRef.Link` separately from the display name in `Question`. `AgentEngine` checks policy before binding. The lead's `ToolContext` owns a transient `ReadSession`. bb receives an explicit list of selected copies instead of enumerating the chat folder.

`ReadTool` keeps one-based `offset` and `limit`. `ReadRequest` also supports a YI-50 `MaterialRoute.Selection` for a particular recipient and part. Direct input requires a separate whole-container decision. Plain text is checked for known secrets before the first block is released or a bb upload starts. Binary containers still require a separate content policy. Only checked local bytes are available to a profile reader. No handler interprets a document as a command. The ordinary chat's other tools still use their existing policy.

`SourceRef` checks real paths, file identity and size. SHA-256 binds content to a version. `ContentRows` counts text without building a whole-file string, masks before clipping and returns one UTF-8 block per pull (32 KiB maximum). Original text offsets are zero-based half-open bytes, line numbers start at one. Converted text has no invented byte offsets. PDF processing can stop at a page boundary and omit unselected pages and form fields. Office extractors retain their existing bounded conversion. Unknown coverage is explicit. Local extraction never implies transmission.

`MaterialWork` admits one heavy reader or copy at a time, independent of network or confirmation waits. Temporary disk reservations are separate from admission. `ChatCopy` stages outside the chat and publishes a complete file under a free name. A stopped or closed answer cancels preparation. Source capabilities, cursors and image payloads do not enter saved history.

## MCP admission

The host supplies an immutable `CapabilityPolicy`. It can only narrow `Access`. A task workspace overrides an ordinary chat policy. `Agent` routes tool-free analysis before discovery. `TaskProvider` checks delegation. `Toolbox` filters definitions and `ToolCalls` verifies availability and arguments around approval. Unknown effects fail closed.

`McpPage` passes the original project to `McpServers.check`. Both check and open reject protected contexts before creating a process or HTTP client. Manual chat connections recheck policy and configuration before I/O. `McpOffers` invalidates stale tools and instructions. A new connection or list revision invalidates remembered grants. `McpServers` holds `McpGrants` only in memory per project and chat. Workers share the same revocable scope. History cannot restore it. A rejected call can return to `ToolCalls` once for fresh discovery, an exact comparison and a new access decision. A timeout or an incomplete response never triggers this retry.

`Workspace.taskPages` runs direct local checks outside model history. `TaskPages` verifies the task receipt, policy, approved revision, commit, regular path and immutable Git blob. It screens the bounded text locally. `TaskMcp` binds one page to a `McpPolicy` snapshot and one operation ID. Only the selected text reaches the built-in `tools/call` endpoint. It has no model, file handle or external channel. A reply has to match its ID, type, contents and current task. Only the method and outcome are saved under the operation ID. Manual servers cannot supply this evidence. See the [access matrix and limits](context/security.md#mcp-и-границы-действий).

## How to add something

**A tool.** Write a class that implements `Tool` in `engine/tool` and add it to the list in `Toolbox`. `effect()` says whether the user has to allow the call.

**A provider.** Add it to `Provider.PRESETS`. If it wants its requests in another way, that belongs to `ProviderQuirks`.

**A page of settings.** Add it to `Page` in `ui/state/Navigation.kt`; the compiler then shows the places in `SettingsDialog.kt` that need it.

**A kind of document.** Write a class that makes it from `Markdown` blocks and add it to `Documents.create`, a class that takes the text out to `Documents.text`.

**Something from the outside** (another storage, another server). Describe it as an interface in `application/port`, implement it in `infrastructure`, put it into `DesktopServices`.

## Agreements

`ProviderCheck` loads `CodexCatalog` on demand in a background worker. A disposable directory separates CLI discovery from the project. The login check uses the exit status. Only visible model IDs, labels and thinking levels survive validation. Settings keep this optional list per connection. Cancelling or changing connections invalidates pending results. Only a separate connection check sends a prompt.

`CommandEnvironment` selects variables for agent shells and local checks. `UserProcesses` replaces the process environment for those launches. The interactive terminal keeps its normal environment. `Shell` filters decoded output before forwarding it or retaining a bounded tail. This limits incidental exposure while the child still has the user's OS permissions.

`Secrecy` checks text before line numbering and truncation. `ChatMessage.masked` protects copies of messages and structured tool arguments for history and provider requests. Local tools receive the original arguments. The permission prompt shows the actual command.

- A text for the user is always `tr("English", "Русский")`, in Java `Lang.t(…)`: both languages stand side by side, so none can be forgotten.
- Chats and settings of older versions must open. A field of a saved class may get another name only with `@SerializedName("old name")`.
- The state of a project is changed on the thread of the window. Slow work goes to `ProjectScope.background`.
- Keys, codes and contents of secret files never get into logs, requests to a model or a copy on a server.
- A comment tells why, or what cannot be seen from the name.
- The format is made by `npm run format`: google-java-format `--aosp` for Java, ktfmt `--kotlinlang-style` for Kotlin.

## Tests

`./gradlew selfTest` runs everything against a fake provider: no key and no network. The tests need no test library. They stand in the same packages as the code; `engine/testing` and `desktop/testing` have the fake provider, a fake MCP server and `Bench`, the program without its window.

`DesktopTests.kt` is the entry point for both modes. By default, one JVM runs the groups in order. With `-PparallelDesktop=true`, Gradle schedules two workers and launches a separate JVM per group. The integration group owns trial candidates, test gates, reviews, specifications and acceptance. All checks sharing a desktop bench stay in the workspace group. Both use the same test Git configuration. Either group failing or running no checks fails the task. The engine suite remains separate.

The bb task, team and project sync tests run on Windows, Linux and macOS. `FakeBb` starts `BbCli` in a separate JVM for each command. It uses a temporary folder with spaces and Cyrillic letters in its name. Only the bb executable is replaced. The IDE still runs its own Git and terminal commands against local repositories. On Windows these commands use the shell from Git for Windows.

`BbGateTests` uses a loopback HTTP server, an in-memory credential store and the same JVM fixture. A missing local task path forces the terminal and Git bundle transfer even on loopback. `BbConnectionsTests` checks the opposite case, a known machine editing a project directly.

`BbTaskWatcher` retries only interrupted log and status reads for a running task. Each read has its own retry budget. The watcher leaves message delivery, permissions and file operations outside the retry loop. `CodexProtocol` interprets the final CLI failure without displaying the raw error stream.

## Agent Workspace

`application/git/TaskTrees` uses the existing Git launcher. It persists a local receipt in `task-links/<id>.json` before creating `worktrees/<id>` in the application data folder. A marker in the linked checkout’s Git administration directory confirms completion. Incomplete or mismatched registrations require inspection. Board names live in `DependencyStore` alongside archive flags so renaming leaves the approved task identity intact. `TaskRemoval` checks both heads, the chat fingerprint, pending bb work and cleanliness under the closed-folder reservation. Git removes only the linked checkout. Local branch deletion with `git branch -d` and deletion of the verified chat file each require a separate choice.

The ID selects one normal chat in a distinct `Workspace`. `TaskCatalog` reads the saved chat for closed projects. `ui/state/TaskBoard` prefers live state and runs Git on a worker. `TaskProvider` holds connection settings for one request and team. Ordinary task chats use local tools without bb or manually configured MCP servers. `TaskFiles` checks file paths including link components. This is not a security sandbox for processes or shared Git metadata.

**Checking a bb worktree.** Opening Details in `TaskWindow` only shows the controls. On request `BbFolderPanel` runs `BbWorkspace` on a worker. `TaskTrees.verify` checks the managed checkout and the Git common directory. `BbConnector.localWorkspace` checks registration on this computer or the selected WSL2 distribution. `BbIdentity` queries existing machines and environments using the configured CLI. The path must match the main Git root reported by bb. No agent, terminal on bb, mirror or new environment is started.

The versioned record in `bb-workspaces/<task-id>.json` stores local and execution paths, IDs, branch, base, head, source, versions and time. Only one check runs at a time. It has a 45-second cancellation deadline. A record describes the last observation. Each reuse requires fresh evidence. Changing the binding requires a second explicit check. See the [support matrix](context/providers.md#bb-workspace-identity).

**Explicit bb execution.** `BbExecutionPanel` previews a single-use `BbDispatch` for one approved revision, connection, worker, model, permission mode and checked folder. `BbExecution` rechecks the worktree, commits, dependencies and settings before dispatch. It uses the task chat and the existing `RunningAnswers` lifecycle. A synchronous storage checkpoint on a worker records an uncertain outcome before the one allowed spawn, then the thread ID before reading history. No chat transcript, attachments, project upload, fallback or automatic review.

`BoundThread` guards the existing `BbTaskRun` and `BbTaskWatcher`. Reconnects verify the original binding and resume read-only observation by ID. The folder list and thread details share the same Git worktree check. Archived and deleted threads cannot supply events. Closing observation requires both the background agent count and the queued message count to be zero. Commands such as stop and approval require a fresh identity check. One observation is limited to 30 minutes, 10,000 events and 16 MiB of records. An unresolved run blocks further work in that tree until verified or explicitly unlocked. Manual unlock leaves an unverified result. Local review still controls acceptance.

`TaskReview` pins both heads and reuses the editor’s comparison and journal review. Acceptance requires committed work, clean checkouts and a fresh comparison. For diverged heads it prepares the tree with `merge-tree --write-tree` and a two-parent commit with `commit-tree`. The only checkout update is a confirmed fast-forward. Existing Git hooks, signing policies and external writers can affect outcomes. After interruption inspect Git before retrying.

`WorktreeTests`, `ParallelTaskTests`, `TaskCatalogTests` and `TaskReviewTests` use temporary repositories. Parallel model responses come from FakeProvider. Tests include denied access, independent cancellation, restart, conflicts and stale approvals.

`TaskCatalog` supplies the task rows. The optional `planned` field in the receipt holds relative paths, with a trailing slash for directories. Old receipts have no plan. While the board is open, `OverlapWatch` coalesces file, Git and task status changes. It reuses unchanged path sets and periodically checks for external edits. Closing or refreshing the board cancels the scan separately from agent requests.

`TaskOverlaps` compares tasks from one original checkout and common Git directory. `TaskReview` verifies each worktree and reads net changes from its own pinned SHA. It shares NUL parsing and exact path matching with `CommitOverlaps`. A failed read produces an unknown result. `TaskOverlapTests` and `OverlapWatchTests` exercise real Git and a delayed scan.

`DependencyStore` saves task ID pairs, archive flags and local review decisions atomically in the original project’s `dependencies.json`. Existing task receipts and chat files keep their original format. A missing file means no dependencies. Removed tasks leave their ID and a masked title on each incoming link.

`PlanDesk` keeps planning separate from dispatch. `DependencyStore` also stores optional `TaskPlan` records keyed by a project-local UUID. Before binding, `SpecStore` uses that UUID for a draft only. Explicit binding passes it to `TaskTrees.create` and preserves the draft, links and plan events. No branch or commit is inferred for an unbound plan.

`DashboardDesk` joins the current project's tasks by ID. `ManagementStatus` projects events, criterion evidence and PR observations without command text or a second event store. `OverlapWatch` invalidates changed rows. Candidate and review stamps must match all sources. Remote signals require the PR Center snapshot, never a CLI request from the board. Review opens `SpecDesk` with a revalidated preview.

A `StepPause` belongs to one approved run. `TaskProvider` gates model and tool steps for the entire team. `DevelopmentRun` holds pending dispatches and rechecks the snapshot on resume. Stop cancels a wait. In-flight actions may finish. No paused process or authority is restored after restart.

`Staffing` pins recipient identities and a configuration fingerprint. Only a change of assignment changes the assignment stamp. A new development session records the selected roles, access and effort alongside the revision key, options and turn commits. `PlanGuard` checks dependencies and recipients before dispatch. A later plan edit cannot redirect a running request, change the approved revision or grant permissions. Review previews expire on reassignment.

`TaskDependencies` checks for cycles iteratively and propagates accepted results through the graph. `TaskBoard` combines live or restored answer status with the decision for a specific commit and reply. `OverlapWatch` checks the worktree and commit in the background. An interrupted answer, unavailable checkout or unverified result keeps dependents waiting. These links never control execution or grant access. `TaskDependencyTests` and `DependencyBoardTests` cover graph rules, local decisions, restart, invalidation and navigation.

## Shared context

`ContextPanel` collects live status and command counts on the UI thread. On a manual refresh, `SharedContext` verifies each selected local worktree against the original checkout and common Git directory. It reads closed task status via `TaskCatalog`, paths via `TaskReview` and links and decisions via `DependencyStore`. It filters free text and paths with `Secrecy` and provider keys before building the bounded v1 JSON preview. No model call, new tool or chat write is needed to refresh.

`ContextPreference` stores a revocable opt-in ID in the original project's `shared-context` file. `ContextPreview` binds one in-memory snapshot to the task, draft, recipient, team and access mode. `TaskProvider` rechecks project consent and expiry. Only the lead's first `Conversation.ask` can add the separate untrusted data message. It stays outside history, compaction and the queue. `LlmClient.chatOnce` skips automatic retries for that call. Model replies may quote the data. `SharedContextTests` and `ContextPanelTests` exercise isolation, opt-in, revocation, permissions and delivery.

## Trial integration

`TaskTrees` reads the root and Git directories together for each checkout. Embedded line breaks trigger separate path queries. The layout only lives for one validation. A batch object check must return the requested IDs in order and identify each as a commit. Git can return a successful exit code even for missing objects.

`TrialPanel` submits an explicit local target and ordered task IDs from `TaskBoard`. `TrialIntegration` checks Git 2.38+, local objects, task receipts, dependency decisions, reply stamps and clean sources. It pins the checkout and common Git directory, target and source commits and merge method. `TaskReview.mergeObjects` uses `merge-tree --write-tree` and `commit-tree` in the object database. Exit 1 with NUL-delimited paths records a conflict at the incoming step. A different Git error stops the operation. Only a complete candidate gets a detached checkout. No branch is advanced.

`TrialStorage` saves the plan, intermediate commits and trees, comparison paths and checkout state atomically in the project's `trial.json`. On restart an incomplete record stays interrupted. Reopening revalidates saved inputs. Cleanup checks the canonical directory under the IDE worktree root, Git backlinks, a private marker, detached HEAD, tree, locks and clean files including ignored paths. A stop during checkout takes effect after registration. Unverified folders are left for inspection. As with normal worktrees, use trusted Git settings and filters. `TrialTests` and `TrialPanelTests` use disposable Git repositories.

## Required checks

`GatePanel` starts with an empty editor. Only explicit confirmation sends a fixed `CheckInput` to `CheckedTrial.run` through the task board worker. `TrialChecks` checks Git and command access, then uses the existing `Shell` in the detached folder. The shell has ordinary system privileges. `GateReport` in `trial.json` records the run ID, UTC start, per-command timeout, ordered commands, states, exit codes, durations and bounded output filtered with `Secrecy` and known keys. A saved running command is shown as interrupted. A successful exit only counts after final validation. `TrialIntegration` rechecks source decisions and heads, target, candidate parents, tree, paths, checkout identity and cleanliness. Ignored build products stay local and still block cleanup.

Review and pending approval live only in memory. A new configuration requires a new trial. `TrialAcceptance` consumes the reviewed result once, checks the inputs, access and clean checked-out target again, then calls `TaskReview.fastForward` with the tested commit. Once the final validation finishes, Git completes the local update without interruption. The receipt records local acceptance. `GateTests` and `GatePanelTests` exercise Git and shell processes in disposable projects and inject a launch failure.

## Agent reviewer

`ReviewerPanel` offers the reviewer role from a team or its preset with a configured model. `AgentReview` revalidates the trial before preview, before sending, after the response and before quoting a finding. The preview expires after five minutes and permits one explicit `LlmClient.chatOnce` call without tools or provider parameter overrides. No chat, tool loop, bb session or gate approval is involved.

`CandidateDiff` compares the pinned target and candidate via literal Git paths. It considers the first 32 paths, checks both blobs (up to 1 MiB each) and skips ignored, sensitive, binary and non-regular files. The JSON limit is 48,000 characters. Only shared context permits filtered goals. Command states and exit codes come from the gate report. Command output stays local. Only references to changed lines can identify a file and its source tasks.

`trial-review.json` stores the latest attempt atomically, including trial and check IDs, commit and tree IDs, a SHA-256 digest of the preview data, model, UTC time and up to seven validated findings. Interrupted or invalid replies and tool requests produce no usable advice. A changed snapshot invalidates the report. `AgentReviewTests` and `ReviewerPanelTests` use real Git and a test provider.

## Conflicts and acceptance

`AcceptanceWindow` reads task progress, dependencies, overlap pairs for the selected tasks, the Git trial, check results, reviewer suggestions and the human decision independently. `OverlapWatch` also checks the target and temporary tree on full refreshes. While a dependency is being checked, actions wait. A changed candidate invalidates confirmation. Only `TrialAcceptance` can transfer the checked commit, after final validation.

`TrialActions` validates the saved trial, repository and source task again before a question can be quoted in its chat. Only tasks up to the conflicting step participate. The local diff uses the filtered `CandidateDiff` without calling a provider. Returning a result records `RETURNED`, keeps the worktrees and excludes that candidate from further checks and acceptance. Rebuilding starts a new trial.

`TrialHistory` keeps up to 20 local summaries in `trial-history.json` across reruns, replacement and confirmed cleanup. They contain pinned commits, times, decisions and short filtered command labels with statuses or exit codes. No output, editable command list or merge ticket is restored. `TrialActionTests` and `AcceptanceTests` cover real Git repositories, stale decisions, restart, conflict drafts and both languages and themes.

## Pull requests

`PlatformRepository` first reads local Git settings. An unambiguous GitHub.com project can enter the existing `PullCenter` flow. Git and Git + Web use the system Git through `TaskTrees`, with no platform API. `PlatformDesk` cancels work when the tab closes. Polling and optional description editing are off by default. The latter reuses the tool-free reviewer channel after preview and explicit consent.

The per-project `git-platform.json` stores a profile and manual links, keyed by the effective remote addresses and site. `PlatformLinks` expands templates against an explicitly selected HTTPS origin. Each link records the two revisions, task and local checks. Git observations are separate from manual PR status. `PlatformProposal` checks the branch, commit range and addresses again before a single-branch push or opening the creation form. `PlatformGit` separates fetching the tracking ref from advancing a clean target by fast-forward. `PlatformTests` use real bare repositories with a local transport adapter. SSH authentication, enterprise SSO and site routes need validation on the intended network.

`ProposalDrafts` keeps edits in memory for one open workspace, scoped to the Git addresses, site, task and branches. `PlatformDesk` prepares the comparison again on return. Changed inputs leave the prior text available for copying without restoring a publication action or confirmation.

`PullCenter` belongs to one workspace. Opening the tab starts cancellable work in `ProjectScope`. The `PullRequests` port is implemented by `GithubPulls`. It uses the installed gh with its existing GitHub.com session, sends JSON on stdin, and keeps stderr out of logs and chats. Addresses come from the selected Git remote. A single HTTPS or SSH repository can be selected automatically. Other hosts retain the browser workflow.

`PullWorkspace` checks the task receipt, source and target remotes, head and task base ancestry. The project stores links separately in `pulls.json`. They survive worktree removal and retain the original revisions until verified again. `TaskCatalog` and `TaskOverlaps` supply local context. Comments are inert text and only become drafts through a user action. The board hides historical links when the observed revision changes or the local head or remotes no longer match. A fresh verified snapshot can restore the link for the same task.

`PullActions` separates a normal single-branch push, PR creation, comments and merging. It checks for an existing PR before creating one and after a lost response. A merge re-reads the PR and pins its head SHA on GitHub. The base and permissions can still change between the read and GitHub's decision. There is no rule override, local reset, queue management or automatic cleanup. GitHub determines eligibility. A stale approval, incomplete CI or an unknown gate blocks merging here. Skipped optional jobs are shown separately.

The list loads 20 requests at a time. Details bound checks to 50, commits to 100, comments, reviews and threads to 50 each and replies to 20 per thread. GitHub patches may be incomplete and the tab loads at most 500 files. `PullTests`, `PullActionTests` and `GithubPullTests` use real temporary Git repositories and simulated GitHub responses without network access.

## Task specifications

`domain/spec` holds requirements, stable criterion IDs, TASK.md conversion and evidence rules. The form and the Markdown view share one draft. Use a level-one title, level-two Goal, Requirements and Acceptance criteria headings, and list items such as “REQ-01 — Filter” and “AC-01 — Only matching rows remain”. An indented “links: REQ-01” connects the two. Russian headings are supported. A checkbox never counts as evidence. Unrecognized sections remain text. A conversion failure leaves the raw draft editable.

`SpecStore` persists drafts and immutable versions in local project data outside Git. A task ID points to the original worktree receipt. Templates contain form fields only. Profiles supply default skills. `Materials` checks selected resources, Git exclusions and file identity. `TaskProvider` freezes the approved role payloads for the duration of an answer. These temporary messages grant no permissions. The task brief for each role is limited to 24,000 characters.

`SpecAssistant` uses an explicit single-use preview and a tool-free request. A response must address each relevant criterion exactly once. `SpecificationChecks` binds evidence to the approved version and commit. Candidate evidence also binds to ordered inputs, candidate and check run. A worker report is advisory. A failed or missing mandatory check prevents acceptance. Direct transfer requires all mandatory criteria. Only a preliminary decision can defer candidate checks. Changing the version invalidates earlier evidence and dependency decisions. The original chat format is unchanged.

## Local coding plan

`DevelopmentDesk` owns separate cancellable inspections by worktree. `CodingPlanner` calls the same `TaskProvider`, `TaskTrees`, `DevelopmentChecks` and `SpecStore` guards as the specification flow. It resolves the direct worker and checks the worker-only brief, skill versions, policy, branch, clean HEAD and assignment before and after the scan. `CodingChoice` combines `ProviderProfile`, control limits and `AnalysisWindow`. There is no model call or code execution.

`SearchPaths` applies Git exclusions. `CodeSearch` uses a single `MaterialWork` slot and the existing `ReadRequest` line reader. The small-file filter can only skip a negative literal match. Positive matches still pass the full privacy and revision checks. Candidates are limited to 2 MiB. Source excerpts stay in memory. Saving a comparison fingerprint is a separate action and only replaces the previous bookmark for the same task. [Profile format and examples](AGENT-PROFILES.md).

## Exact edits

`EditDesk` tracks editor revisions and cancels stale previews. Only the Assisted route can create an `EditOffer` for one local worker. The draft is local until the user requests one tool-free call through `LlmClient`. A pasted proposal follows the same `EditEnvelope` parsing path. `ExactSource` resolves non-overlapping changes against the original bytes. `EditProposal` binds one decision to the complete diff. No model path lookup or execution of a test command occurs here.

`EditTree` checks the task, Git, permissions, tracked paths and file identities. Under a task lock `EditLedger` saves all originals with `FileJournal` before the first replacement. `EditorStorage` stages a file in the private attempt directory. The ledger records its physical ID before the atomic rename and checks the result afterwards. A batch may stop partway. Reopening compares recorded versions with disk. Explicit undo restores only matching results in reverse order. Normal editor saves and agent Edit calls retain their own flows.

## Working tree checks

`WorkingPanel` takes a human-entered procedure. `WorkingCheck` binds one consent to the expanded command and a `WorkingTree` snapshot. The snapshot covers local task identity, approved revision, criterion, assignment, access, profile, HEAD, index, candidate identity and bounded file hashes, including ignored inputs. The task lock shared with `EditLedger` covers the final verification, command and comparison. Only explicitly listed ignored outputs may differ. This is a before/after check and cannot detect every transient or external change.

`TrialChecks.execute` runs the existing limited `Shell`. Its optional observer consumes masked lines. `TestSignals` requires a complete stream and an unambiguous current-run event per selected ID. `WorkingResult` separates exit, test observations and snapshot validity. The editor keeps the last 20 results until closed. Rechecking can produce a small structured note without logs. Nothing dispatches it. Only the original specification and integration flows record formal evidence.

## Diagnostic repair

`DiagnosticRepair` owns one explicitly selected, one-line Assisted step. `DevelopmentDesk` holds a task claim so a chat or specification launch cannot compete for it. Each phase consumes one confirmation. The provider receives a one-shot child of the same `RequestBudget`. A correction uses `WorkingCheck.note`, a fresh envelope and the last installed receipt. Under the existing lock, `EditLedger` allows only the verified predecessor to start dirty. The clock excludes user waits and reserves a complete command timeout through the last write check.

The session records structured symptoms and counters. `RepairLearning` optionally keeps five comparable outcomes per key for the session. It cannot promote an active plan. One terminal summary releases the claim, without creating formal evidence or triggering review. The separate post-commit path retains its own consent and rework rules.

## Direct development

The builder and dispatch both use `TaskTeam.kt` to check the participating roles against their configured connections. The engine receives the same filtered roster. In a specification run the separate reviewer replaces built-in team reviewers. A review without automatic rework needs no worker call. A blocked assignment is reported before creating a run record.

`DevelopmentDesk` owns one cancellable run per local worktree. It opens the dedicated workspace without switching the visible chat. `ModelAnswers` sends a separate request with the approved version and head, without draft files, temporary access or intermediate team reviewers. Manual chats retain the full team. A completed worker turn triggers `DevelopmentChecks` only if the task is still current. It checks dependencies, Git identity and the specification, then reuses the tool-free `SpecAssistant` for each local criterion. Rework uses the original worker, requires confirmation for shell commands and pauses if the result has no new commit.

The project stores options and turn history separately in `specifications/runs-*.json`. A running entry read after restart is interrupted. Project defaults and task overrides never come from Markdown. Token budgets pause automation if the count is incomplete. Cost uses one user-supplied rate. Per-turn estimates do not cap individual requests. Tests use local Git and scripted provider responses.

## Workflow execution

`Workflow` validates a bounded DAG of project tasks. `FlowRun` derives readiness from the journal. `FlowDesk` serializes state changes per project and rechecks the exact inputs off the UI thread. Independent local worktrees may run concurrently. One task has at most one worker step. A shared token ceiling allows a single worker at a time and requires an explicit per-task cap. The run limit counts worker and command starts. Tool turns and opt-in review stay under the original task controls.

`FlowStore` writes a versioned local snapshot under a file lock before dispatch. A ticket binds the run, step and attempt. `DevelopmentRun` returns one result after persistence. Cancelling the parent signals its active workers and commands. An interrupted write or send remains unknown across restarts. Reading evidence can be repeated. A failed command with an exit code requires fresh confirmation before retry.

`FlowChecks` uses the existing task catalog, specification matrices, trial verification and PR snapshot. Each action revalidates prior evidence, including ordered sources and candidate tests. A changed input invalidates dependent decisions. The dashboard shows progress. The workflow never authorizes publication or accepts a candidate.
