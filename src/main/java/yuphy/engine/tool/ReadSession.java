// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Per answer. Even an identical file path does not share a cursor across chats or roles. */
final class ReadSession {
    private final ToolContext context;
    private final Map<Path, SourceRef.Link> attached = new HashMap<>();
    private final Map<Path, SourceRef> versions = new HashMap<>();
    private final Map<Path, SourceRef> images = new HashMap<>();

    ReadSession(ToolContext context) {
        this.context = context;
    }

    void bind(List<SourceRef.Link> links, SourceRef.Owner owner) throws IOException {
        if (links.isEmpty()) return;
        if (!context.allows(Effect.READ_SELECTED)) throw SourceRef.denied();
        for (var link : links) {
            SourceRef ref = link.source();
            if (!ref.owner().equals(owner) || ref.changedOnDisk(context.cancel()))
                throw SourceRef.changed();
            Path path = ref.path();
            if (ref.origin() == SourceRef.Origin.CHAT) {
                if (!path.getParent().equals(context.chatRoot().toRealPath()))
                    throw SourceRef.denied();
            } else if (ref.origin() != SourceRef.Origin.PROJECT
                    || !path.startsWith(context.project().base())) throw SourceRef.denied();
            if (attached.putIfAbsent(path, link) != null && !attached.get(path).equals(link))
                throw SourceRef.denied();
        }
    }

    SourceRef.Link link(Path file) {
        return attached.get(file);
    }

    SourceRef file(Path file, int offset, long max) throws IOException {
        var selection = link(file);
        if (selection != null) {
            if (!context.allows(Effect.READ_SELECTED)) throw SourceRef.denied();
            selection.source().verify();
            return selection.source();
        }
        if (offset > 1 && versions.containsKey(file)) {
            var previous = versions.get(file);
            previous.verify();
            return previous;
        }
        return context.paths().source(file, context.project().key(), max);
    }

    void remember(SourceRef source, String digest) throws IOException {
        versions.put(source.path(), source.withDigest(digest));
    }

    void image(SourceRef file) throws IOException {
        SourceRef pinned = file.pin(context.cancel());
        pinned.checkImage(context.cancel());
        images.put(file.path(), pinned);
    }

    byte[] imageBytes(Path path) throws IOException {
        context.cancel().check();
        if (!context.current()) throw SourceRef.denied();
        SourceRef ref = images.get(path);
        if (ref == null) {
            // Existing, separately authorized MCP tool results are produced inside the chat.
            ref =
                    context.paths()
                            .source(path, context.project().key(), ToolContext.MAX_IMAGE)
                            .pin(context.cancel());
        }
        return ref.imageBytes(ToolContext.MAX_IMAGE, context.cancel());
    }
}
