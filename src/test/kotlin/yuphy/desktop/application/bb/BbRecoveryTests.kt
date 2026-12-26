// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.desktop.application.bb

import com.google.gson.JsonParser
import java.nio.file.Files
import yuphy.desktop.application.chat.AnswerBuilder
import yuphy.desktop.domain.bb.BbException
import yuphy.desktop.domain.bb.BbServer
import yuphy.desktop.domain.bb.BbTask
import yuphy.desktop.domain.bb.ConnectionLostException
import yuphy.desktop.domain.bb.LocalProjectState
import yuphy.desktop.domain.chat.Message
import yuphy.desktop.infrastructure.DesktopServices
import yuphy.desktop.testing.*

internal fun bbRecoveryTests() {
    test("bb: recheck the environment before showing log entries after reconnect") {
        val run = Recovery()
        Files.writeString(
            run.fake.root.resolve("switch-after-drop"),
            run.details.toString().replace("env_live", "env_foreign"),
        )
        run.log.add(
            0,
            run.record(1, "item/agentMessage/delta", """{"itemId":"m","delta":"foreign"}"""),
        )
        run.rejected()
        same("", run.reply.plain)
        same("env_live", run.task.environment)
    }

    test("bb: a task interrupted before the first status check verifies the ID before replay") {
        val run = Recovery()
        run.task.environment = ""
        run.task.path = ""
        run.details.getAsJsonObject("thread").addProperty("id", "other")
        run.log.add(
            0,
            run.record(1, "item/agentMessage/delta", """{"itemId":"m","delta":"foreign"}"""),
        )
        run.rejected()
        same("", run.reply.plain)
        yes(Files.readAllLines(run.fake.root.resolve("calls")).none { it.startsWith("thread log") })
    }

    test("bb: a saved task without a thread ID cannot select the server default") {
        val run = Recovery()
        run.task.thread = ""
        val problem = runCatching { run.resume() }.exceptionOrNull()
        yes(problem is BbException && run.task.open)
        yes(!Files.exists(run.fake.root.resolve("calls")))
    }

    for (missing in listOf("thread", "environment", "path")) test(
        "bb: Continue refuses unconfirmed $missing before reading the log"
    ) {
        val run = Recovery()
        when (missing) {
            "thread" -> run.details.getAsJsonObject("thread").remove("id")
            "environment" -> {
                run.details.getAsJsonObject("thread").remove("environmentId")
                run.details.getAsJsonObject("environment").remove("id")
            }
            "path" -> run.details.getAsJsonObject("environment").remove("path")
        }
        run.log.add(
            0,
            run.record(1, "item/agentMessage/delta", """{"itemId":"m","delta":"foreign"}"""),
        )
        run.rejected()
        same("", run.reply.plain)
    }

    for ((field, value) in
        listOf(
            "projectId" to "other",
            "environmentId" to "env_other",
            "id" to "env_other",
            "path" to "/another",
            "hostId" to "other",
        )) test("bb: Continue rejects a different $field without replacing the saved task") {
        val run = Recovery()
        val section = if (field in listOf("projectId", "environmentId")) "thread" else "environment"
        run.details.getAsJsonObject(section).addProperty(field, value)
        run.rejected()
        same("/work/мой проект", run.task.path)
        same("env_live", run.task.environment)
        same("proj_live", run.task.project)
        same("ask", run.task.access)
    }

    test("bb: Continue does not accept a log record for a different task") {
        val run = Recovery()
        run.log.add(
            0,
            bbRecord(1, "item/agentMessage/delta", """{"itemId":"m","delta":"foreign"}"""),
        )
        run.rejected()
        same("", run.reply.plain)
    }

    test("bb: reject a duplicate sequence inside a page before showing any part of it") {
        val run = Recovery()
        val delta = run.record(1, "item/agentMessage/delta", """{"itemId":"m","delta":"repeat"}""")
        run.log.addAll(0, listOf(delta, delta))
        run.rejected()
        same("", run.reply.plain)
    }

    test("bb: an incomplete turn is resumable and cannot start the next task") {
        val run = Recovery()
        run.log.clear()
        run.log.add(run.record(1, "turn/started", "{}"))
        run.log.add(
            run.record(2, "item/agentMessage/delta", """{"itemId":"m","delta":"partial"}""")
        )
        run.rejected()
        same("partial", run.reply.plain)
        run.log.add(run.end)
        run.resume()
        yes(run.reply.error == null && !run.task.open)
        same("thr_live", run.task.thread)
        same("partial", run.reply.plain)
        same("env_live", run.task.environment)
        run.noSend()
    }

    test("bb: a successful model turn cannot confirm a pending command") {
        val run = Recovery()
        run.log.add(
            0,
            run.record(
                1,
                "item/started",
                """{"item":{"type":"commandExecution","id":"cmd","status":"pending","command":"test -f ok"}}""",
            ),
        )
        run.rejected()
        yes(run.reply.parts.single().state != "ok")
        same(null, run.reply.parts.single().exitCode)
    }

    test("bb: a turn with an unknown outcome does not close the task") {
        val run = Recovery()
        run.log[0] = run.record(2, "turn/completed", """{"status":"partial"}""")
        run.rejected()
    }

    test("bb: a server failure overrides an earlier completed event") {
        val run = Recovery()
        run.details.getAsJsonObject("thread").addProperty("status", "error")
        run.resume()
        yes(run.reply.error != null && run.next == 0)
    }

    test("bb: a read-only request never starts an edit-enabled agent in the actual folder") {
        val fake = FakeBb()
        val app = DesktopServices(Files.createTempDirectory("here"), fake)
        val server =
            BbServer(id = "local", ssh = false, program = "fake-bb mirror", agent = "codex")
        val path = Files.createDirectory(fake.root.resolve("мой проект"))
        val task =
            BbTask().apply {
                filesOnly = true
                access = "read"
            }
        val mirror = ProjectMirror(app, app.projects.open(path), server)
        val failure =
            runCatching {
                    BbTaskRun(app, server, task, mirror, "here")
                        .run(
                            "do: PLAN",
                            LocalProjectState.unknown(false),
                            "Plan",
                            GitAuthor.PROGRAM,
                            {},
                            {},
                        )
                }
                .exceptionOrNull()
        yes(failure is BbException && !task.open)
        yes(!Files.exists(path.resolve("plan.txt")) && !mirror.agreed)
        yes(!Files.exists(fake.root.resolve("calls")))
    }

    test("bb: a missing exit code is not evidence that a test passed") {
        val run = Recovery()
        run.log.add(
            0,
            run.record(
                1,
                "item/completed",
                """{"item":{"type":"commandExecution","id":"cmd","command":"git diff --quiet","status":"completed","exitCode":null}}""",
            ),
        )
        run.rejected()
        yes(run.reply.parts.single().state != "ok")
    }

    test("bb: a conflicting environment in a log record stops replay") {
        val run = Recovery()
        val delta =
            JsonParser.parseString(
                    run.record(1, "item/agentMessage/delta", """{"itemId":"m","delta":"foreign"}""")
                )
                .asJsonObject
        delta.addProperty("environmentId", "wrong")
        run.log.add(0, delta.toString())
        run.rejected()
        same("", run.reply.plain)
    }

    test("bb: a recovered read-only task cannot grant command or session permissions") {
        val run = Recovery()
        run.task.access = "read"
        run.task.mirror = true
        val taskRun = BbTaskRun(run.app, run.server, run.task)
        taskRun.decide("execute", true, false, false)
        taskRun.decide("elevate", true, true, true)
        run.task.access = "edit"
        taskRun.decide("expand", true, true, true)
        run.task.access = "ask"
        taskRun.decide("approved", true, false, false)
        taskRun.decide("declined", false, false, false)
        taskRun.abort()
        val calls = Files.readAllLines(run.fake.root.resolve("calls"))
        same(listOf("deny", "deny", "deny", "approve", "deny"), calls.map { it.split(' ')[2] })
        yes(calls.all { "thr_live" in it && "--scope" !in it })
    }

    test("bb: a project registered on a different machine cannot claim the local folder") {
        val fake = FakeBb()
        val app = DesktopServices(Files.createTempDirectory("wrong-pc"), fake)
        val server = BbServer(id = "local", ssh = false, program = "fake-bb mirror")
        val path = Files.createDirectory(fake.root.resolve("мой проект"))
        val project = app.projects.open(path)
        val source = com.google.gson.JsonPrimitive(project.base().toString())
        Files.writeString(
            fake.root.resolve("projects"),
            """[{"id":"foreign","sources":[{"path":$source,"hostId":"other"}]}]""",
        )
        val mirror = ProjectMirror(app, project, server)
        val task =
            BbTask().apply {
                filesOnly = true
                access = "ask"
            }
        val error =
            runCatching {
                    BbTaskRun(app, server, task, mirror, "here")
                        .run(
                            "do: PLAN",
                            LocalProjectState.unknown(false),
                            "Plan",
                            GitAuthor.PROGRAM,
                            {},
                            {},
                        )
                }
                .exceptionOrNull()
        yes(error is BbException)
        yes(!Files.exists(path.resolve("plan.txt")) && !mirror.agreed)
    }

    test("bb: an old server cannot silently change the selected machine between retries") {
        val run = Recovery()
        run.details.getAsJsonObject("environment").remove("hostId")
        run.log[0] = run.record(2, "turn/completed", """{"status":"partial"}""")
        run.rejected()
        val saved = com.google.gson.Gson().toJson(run.task)
        val restored = com.google.gson.Gson().fromJson(saved, BbTask::class.java)
        val before = Files.readAllLines(run.fake.root.resolve("calls"))
        val other = run.server.copy(machine = "wrong")
        val problem =
            runCatching {
                    BbTaskRun(run.app, other, restored)
                        .run(
                            null,
                            LocalProjectState.unknown(true),
                            "Continue",
                            GitAuthor.PROGRAM,
                            { error("sent") },
                            {},
                        )
                }
                .exceptionOrNull()
        yes(problem is BbException && restored.open)
        same(before, Files.readAllLines(run.fake.root.resolve("calls")))
    }

    test("bb: unresolved task refuses an unexpected full mode after reconnection") {
        val run = Recovery()
        run.task.mirror = true
        run.details.add("executionOptions", JsonParser.parseString("""{"permissionMode":"full"}"""))
        run.rejected()
        same("ask", run.task.access)
    }

    test("bb: replay retains a completed command and its code across another failure") {
        val run = Recovery()
        val start = run.record(1, "turn/started", "{}")
        val step =
            run.record(
                2,
                "item/completed",
                """{"item":{"type":"commandExecution","id":"cmd","command":"git diff --quiet","status":"completed","exitCode":1}}""",
            )
        run.log.addAll(0, listOf(start, step))
        run.resume()
        val builder = AnswerBuilder(run.reply)
        builder.replayBb(0)
        builder.beforeBbRecord(1)
        builder.take(yuphy.desktop.common.event("status") { addProperty("text", "Reconnecting") })
        same(1, run.reply.parts.single().exitCode)
        same("err", run.reply.parts.single().state)
        builder.beforeBbRecord(2)
        BbEventTranslator { builder.take(it) }.take(JsonParser.parseString(step).asJsonObject)
        builder.take(yuphy.desktop.common.event("done"))
        same(1, run.reply.parts.single().exitCode)
        same("err", run.reply.parts.single().state)
    }

    test("bb: a real CLI process timeout leaves the task available for Continue") {
        val fake = FakeBb()
        val app = DesktopServices(Files.createTempDirectory("timeout"), fake)
        val server = BbServer(id = "test", ssh = false, program = "fake-bb steer")
        Files.createFile(fake.root.resolve("slow"))
        app.bb.connect(server).use {
            val e =
                runCatching { it.ask("thread", "show", "thr_live", seconds = 1) }.exceptionOrNull()
            yes(e is ConnectionLostException)
        }
    }
}

private class Recovery {
    val fake = FakeBb()
    val app = DesktopServices(Files.createTempDirectory("bb-recover"), fake)
    val server =
        BbServer(
            id = "test",
            ssh = false,
            program = "fake-bb steer",
            machine = "pc",
            mirror = false,
        )
    val task =
        BbTask().apply {
            project = "proj_live"
            thread = "thr_live"
            environment = "env_live"
            path = "/work/мой проект"
            open = true
            access = "ask"
        }
    val details =
        JsonParser.parseString(
                """{"thread":{"id":"thr_live","status":"idle","projectId":"proj_live","environmentId":"env_live"},"environment":{"id":"env_live","hostId":"pc","path":"/work/мой проект"}}"""
            )
            .asJsonObject
    val end = record(3, "turn/completed", """{"status":"completed"}""")
    val log = mutableListOf(end)
    val reply = Message()
    var next = 0

    fun record(seq: Int, type: String, data: String) =
        bbRecord(seq, type, data).replace("thr_1", "thr_live")

    fun resume() {
        Files.writeString(fake.root.resolve("details"), details.toString())
        Files.write(fake.root.resolve("replay"), log)
        val builder = AnswerBuilder(reply)
        builder.replayBb(0)
        BbTaskRun(
                app,
                server,
                task,
                more = {
                    next++
                    null
                },
            )
            .run(
                null,
                LocalProjectState.unknown(true),
                "Continue",
                GitAuthor.PROGRAM,
                { error("sent twice") },
                { builder.take(it) },
            )
    }

    fun rejected() {
        val error = runCatching { resume() }.exceptionOrNull()
        yes(error is BbException && task.open && next == 0, error.toString())
        noSend()
    }

    fun noSend() {
        yes(
            Files.readAllLines(fake.root.resolve("calls")).all {
                it.startsWith("thread log") || it.startsWith("thread show")
            }
        )
    }
}
