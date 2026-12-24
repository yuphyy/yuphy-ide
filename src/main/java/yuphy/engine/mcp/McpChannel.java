// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonObject;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Moves messages between the client and a server. */
abstract class McpChannel {
    /** Gets the messages that are not answers: requests and notifications of the server. */
    interface Listener {
        void incoming(JsonObject message, McpChannel from);
    }

    /** Sends a request; the result is the whole answer with "result" or "error". */
    abstract CompletableFuture<JsonObject> ask(
            JsonObject request, Map<String, String> headers, long millis);

    abstract void tell(JsonObject message) throws IOException;

    /** The answer to this request is not needed any more. */
    abstract void forget(JsonObject request);

    abstract boolean alive();

    abstract void close();

    /** The version both sides have agreed on. */
    void agreed(String version, boolean modern) {}

    /** The end of the log of the server, for a message about a failure. */
    String logTail() {
        return "";
    }

    /** Asks and waits for the answer. */
    JsonObject answer(JsonObject request, Map<String, String> headers, long millis)
            throws IOException {
        CompletableFuture<JsonObject> f = ask(request, headers, millis);
        JsonObject r = await(f, millis, null);
        if (r == null) {
            f.cancel(true);
            throw McpMessages.late("");
        }
        return r;
    }

    /** Waits; null when the time is over. */
    static JsonObject await(CompletableFuture<JsonObject> f, long millis, Cancel cancel)
            throws IOException {
        Runnable stop = () -> f.completeExceptionally(new CancellationException());
        if (cancel != null) cancel.onCancel(stop);
        try {
            return f.get(Math.max(1, millis), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new McpException(Lang.t("interrupted", "прервано"));
        } catch (CancellationException e) {
            throw new Cancel.Cancelled();
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof CancellationException) throw new Cancel.Cancelled();
            if (c instanceof CompletionException && c.getCause() != null) c = c.getCause();
            if (c instanceof McpException m) throw m;
            throw new McpException(McpMessages.reason(c));
        } finally {
            if (cancel != null) cancel.remove(stop);
        }
    }
}
