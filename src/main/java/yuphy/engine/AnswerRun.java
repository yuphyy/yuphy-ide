// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.api.AgentEvents;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Texts;
import yuphy.engine.tool.ToolContext;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** An answer in progress: it can be stopped, and its questions wait for the user. */
final class AnswerRun implements AgentEvents {
    private final Cancel cancel = new Cancel();
    private final Map<String, CompletableFuture<String>> questions = new ConcurrentHashMap<>();
    private final CountDownLatch done = new CountDownLatch(1);
    private final Consumer<JsonObject> listener;
    private ToolContext work;
    private FolderState files;

    AnswerRun(Consumer<JsonObject> listener) {
        this.listener = listener;
    }

    Cancel cancel() {
        return cancel;
    }

    /** Several agents may work at once, the listener gets their events one by one. */
    @Override
    public synchronized void send(JsonObject event) {
        listener.accept(event);
    }

    @Override
    public String ask(String id, JsonObject event) {
        CompletableFuture<String> answer = new CompletableFuture<>();
        Runnable refuse = () -> answer.complete("no");
        questions.put(id, answer);
        cancel.onCancel(refuse);
        try {
            send(event);
            return answer.get();
        } catch (ExecutionException e) {
            return "no";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "no";
        } finally {
            cancel.remove(refuse);
            questions.remove(id);
        }
    }

    /** False when nobody waits for this answer any more. */
    boolean answer(String id, String answer) {
        CompletableFuture<String> question = questions.get(id);
        return question != null && question.complete(answer);
    }

    /** Nobody needs these answers any more. */
    void refuseQuestions() {
        questions.values().forEach(q -> q.complete("no"));
    }

    /**
     * @param files the folder of the chat when files made for the user should be shown, or null
     */
    void watch(ToolContext work, FolderState files) {
        this.work = work;
        this.files = files;
    }

    /** Shows the files made for the user and the changed files of the project. */
    void showFiles(Path chatDir, Path base) throws IOException {
        if (work == null) return;
        JsonArray made = new JsonArray();
        for (Path f : files == null ? List.<Path>of() : files.changed()) {
            JsonObject o = new JsonObject();
            o.addProperty("name", Texts.slashes(chatDir.relativize(f)));
            o.addProperty("size", Files.size(f));
            made.add(o);
        }
        show("files", made);
        show("edited", work.changes().journal().save(chatDir, base));
    }

    private void show(String type, JsonArray files) {
        if (files.isEmpty()) return;
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        o.add("files", files);
        send(o);
    }

    boolean touchedProject() {
        return work != null && (work.ranCommands() || !work.changes().edited().isEmpty());
    }

    void end() {
        done.countDown();
    }

    /** Stops the answer and waits until it has written its history. */
    void stop() {
        cancel.cancel();
        try {
            done.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
