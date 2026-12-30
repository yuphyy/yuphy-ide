// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

/**
 * The beginning of a connection. The new protocol asks "server/discover", the old one begins with
 * "initialize", and a server may know only one of them: this class finds out which.
 */
final class McpHandshake {
    private static final long PROBE_MILLIS = 4_000;
    private static final long RENEWAL_MILLIS = 30_000;

    private final McpSession session;
    private final McpContext context;
    private final long until;

    McpHandshake(McpSession session, long until) {
        this.session = session;
        this.context = session.context;
        this.until = until;
    }

    void run() throws IOException {
        if (context.server().url() == null) local();
        else if (context.server().sse()) sse();
        else remote();
    }

    private long left() {
        return Math.max(1, until - System.currentTimeMillis());
    }

    // ------------------------------------------------------- a local server --

    private void local() throws IOException {
        LocalChannel channel = session.use(new LocalChannel(context, session));
        try {
            greet(channel);
        } catch (InterruptedException | ExecutionException e) {
            throw new McpException(e.getMessage());
        } catch (McpException e) {
            if (channel.alive() || session.closed() || e.code != 0) throw e;
            // some old servers fall when the first message is not "initialize"
            channel.close();
            initialized(await(session.use(new LocalChannel(context, session)), initialize()));
        }
    }

    /**
     * Both greetings may be on their way at once: a server that is still being downloaded by npx
     * answers late.
     */
    private void greet(McpChannel channel)
            throws IOException, InterruptedException, ExecutionException {
        CompletableFuture<JsonObject> probe =
                channel.ask(
                        session.request("server/discover", new JsonObject(), true), Map.of(), 0);
        JsonObject found = McpChannel.await(probe, Math.min(PROBE_MILLIS, left()), null);
        if (found != null && discovered(found)) return;
        context.verify();
        CompletableFuture<JsonObject> init = channel.ask(initialize(), Map.of(), 0);
        while (true) {
            if (found != null || init.isDone() && !probe.isDone()) {
                JsonObject answer = McpChannel.await(init, left(), null);
                if (answer == null) throw McpMessages.late(channel.logTail());
                if (answer.has("result")) {
                    initialized(answer);
                    return;
                }
                if (found != null || probe.isDone() && !probe.get().has("result"))
                    throw McpMessages.failure(answer);
            }
            McpChannel.await(
                    CompletableFuture.anyOf(probe, init.isDone() ? new CompletableFuture<>() : init)
                            .thenApply(x -> (JsonObject) x),
                    left(),
                    null);
            if (probe.isDone()) {
                found = probe.get();
                if (discovered(found)) return;
            }
            if (System.currentTimeMillis() >= until) throw McpMessages.late(channel.logTail());
        }
    }

    private JsonObject await(McpChannel channel, JsonObject request) throws IOException {
        JsonObject answer = McpChannel.await(channel.ask(request, Map.of(), 0), left(), null);
        if (answer == null) throw McpMessages.late(channel.logTail());
        if (!answer.has("result")) throw McpMessages.failure(answer);
        return answer;
    }

    // ------------------------------------------------------ a remote server --

    private void remote() throws IOException {
        HttpChannel channel =
                session.use(
                        new HttpChannel(
                                context,
                                session,
                                c ->
                                        initialized(
                                                c.answer(initialize(), Map.of(), RENEWAL_MILLIS))));
        try {
            if (discovered(
                    session.answer(
                            session.request("server/discover", new JsonObject(), true), left())))
                return;
        } catch (HttpRefusal e) {
            if (e.status == 401 || e.status == 403) throw e;
            if (e.code == McpMessages.VERSION_UNSUPPORTED) requireOldVersion(e.data);
            else if (e.modern()) throw e;
        }
        channel.agreed(McpSession.LEGACY, false);
        try {
            initialized(session.answer(initialize(), left()));
        } catch (HttpRefusal e) {
            if (e.status != 400 && e.status != 404 && e.status != 405) throw e;
            try {
                sse();
            } catch (IOException x) {
                throw e; // the first refusal says more
            }
        }
    }

    /** The transport of the oldest servers. */
    private void sse() throws IOException {
        initialized(await(session.use(new SseChannel(context, session, left())), initialize()));
    }

    // ------------------------------------------------------------ greetings --

    /** True when the server speaks the new protocol; false when "initialize" is needed. */
    private boolean discovered(JsonObject answer) throws McpException {
        if (answer.has("error")) {
            JsonObject e = McpMessages.object(answer, "error");
            int code = McpMessages.code(e);
            if (code == McpMessages.VERSION_UNSUPPORTED) requireOldVersion(e.get("data"));
            else if (code == McpMessages.HEADER_MISMATCH || code == McpMessages.CAPABILITY_REQUIRED)
                throw McpMessages.failure(answer);
            return false;
        }
        JsonObject r = McpMessages.object(answer, "result");
        if (!r.has("supportedVersions")) return false;
        List<String> versions = McpMessages.strings(r.get("supportedVersions"));
        if (!versions.contains(McpSession.MODERN)) {
            requireOld(versions);
            return false;
        }
        session.agreed(
                McpSession.MODERN,
                true,
                McpMessages.text(r, "instructions"),
                McpMessages.object(r, "serverInfo").toString());
        return true;
    }

    private static void requireOldVersion(JsonElement data) throws McpException {
        requireOld(
                data != null && data.isJsonObject()
                        ? McpMessages.strings(data.getAsJsonObject().get("supported"))
                        : List.of());
    }

    /** The program knows one new version and the old ones; anything else will not do. */
    private static void requireOld(List<String> versions) throws McpException {
        if (versions.stream().noneMatch(v -> v.compareTo(McpSession.MODERN) < 0)) {
            throw new McpException(
                    Lang.t(
                                    "the server works only with other versions of the protocol: ",
                                    "сервер работает только с другими версиями протокола: ")
                            + String.join(", ", versions));
        }
    }

    private JsonObject initialize() {
        JsonObject p = new JsonObject();
        p.addProperty("protocolVersion", McpSession.LEGACY);
        p.add("capabilities", new JsonObject());
        p.add("clientInfo", McpSession.clientInfo());
        return session.request("initialize", p, false);
    }

    private void initialized(JsonObject answer) throws IOException {
        JsonObject r = McpMessages.object(answer, "result");
        String version = McpMessages.text(r, "protocolVersion");
        session.agreed(
                version.isEmpty() ? McpSession.LEGACY : version,
                false,
                McpMessages.text(r, "instructions"),
                McpMessages.object(r, "serverInfo").toString());
        context.verify();
        session.channel().tell(McpMessages.message("notifications/initialized", null));
    }
}
