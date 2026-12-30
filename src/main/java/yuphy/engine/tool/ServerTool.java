// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.mcp.McpGrants;
import yuphy.engine.mcp.McpOffer;
import yuphy.engine.mcp.McpReply;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** A tool of an MCP server. */
public final class ServerTool implements Tool {
    private static final int MAX_DESCRIPTION = 6000;
    private static final int MAX_SHOWN = 12_000;
    private static final int MAX_FOR_MODEL = 40_000;

    private final ToolContext context;
    private final McpOffer offer;

    ServerTool(ToolContext context, McpOffer offer) {
        this.context = context;
        this.offer = offer;
    }

    @Override
    public boolean offered() {
        return context.manualServers()
                && offer.belongsTo(context.host(), context.project())
                && (context.config().access() != yuphy.engine.api.Access.READ
                        || offer.tool().readOnly());
    }

    public McpOffer offer() {
        return offer;
    }

    @Override
    public String name() {
        return offer.function();
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                name(),
                Texts.cutMiddle(offer.tool().description(), MAX_DESCRIPTION),
                offer.tool().schema());
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView("MCP", offer.server().name() + ": " + offer.tool().name(), "MCP");
    }

    @Override
    public Effect effect() {
        return Effect.SERVER;
    }

    @Override
    public String working() {
        return Lang.t("Waiting for MCP: ", "Ждёт ответа MCP: ") + offer.server().name() + "…";
    }

    @Override
    public ToolResult run(ToolArguments a) {
        return ToolResult.fail(yuphy.engine.mcp.McpOffers.changed());
    }

    public ToolResult runApproved(ToolArguments a, McpGrants grants) throws McpOffer.Expired {
        if (!offered()) return ToolResult.fail(yuphy.engine.mcp.McpOffers.changed());
        String server = offer.server().name(),
                asked = a.json().isEmpty() ? "" : Json.pretty(a.json()) + "\n\n";
        if (!offer.client().alive())
            return ToolResult.fail(
                    "The MCP server "
                            + server
                            + " has ended. It will be started again with the next message of the"
                            + " user.");
        long started = System.currentTimeMillis();
        try {
            McpReply r = offer.call(a.json(), context.cancel(), grants);
            Path file = r.image() == null ? null : save(r.image(), r.mime());
            boolean seen =
                    file != null
                            && context.config().vision()
                            && r.image().length <= ToolContext.MAX_IMAGE;
            String text = r.text();
            if (file != null)
                text +=
                        (text.isEmpty() ? "" : "\n")
                                + (seen
                                        ? "(the image follows)"
                                        : "[an image, saved to " + Texts.slashes(file) + "]");
            String shown =
                    text.isEmpty()
                            ? Lang.t("(empty)", "(пусто)")
                            : Texts.cutMiddle(text, MAX_SHOWN);
            String note =
                    r.error()
                            ? Lang.t("error", "ошибка")
                            : CommandTool.took(System.currentTimeMillis() - started);
            return new ToolResult(
                    Texts.cutMiddle(text, Math.min(context.maxOutput(), MAX_FOR_MODEL)),
                    r.error(),
                    note,
                    asked + shown,
                    seen ? file : null);
        } catch (McpOffer.Expired e) {
            throw e;
        } catch (IOException e) {
            return new ToolResult(
                    "Error of the MCP server " + server + ": " + e.getMessage(),
                    true,
                    Lang.t("error", "ошибка"),
                    asked + e.getMessage(),
                    null);
        }
    }

    private Path save(byte[] image, String mime) throws IOException {
        String ending =
                switch (String.valueOf(mime)) {
                    case "image/jpeg" -> ".jpg";
                    case "image/gif" -> ".gif";
                    case "image/webp" -> ".webp";
                    default -> ".png";
                };
        return Files.write(
                Files.createTempFile(Files.createDirectories(context.scratch()), "mcp", ending),
                image);
    }
}
