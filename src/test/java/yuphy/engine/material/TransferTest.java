// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.material;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.common.Cancel;
import yuphy.engine.llm.MaterialRoute;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.testing.Fixtures;

import java.io.IOException;
import java.nio.file.Files;
import java.util.Set;

public final class TransferTest {
    private TransferTest() {}

    public static void run() {
        test(
                "PL-18: whole text with a secret across a buffer boundary cannot enter direct"
                        + " transfer",
                () -> {
                    var root = Files.createTempDirectory(Fixtures.TMP, "whole").toRealPath();
                    String marker = "SYNTHETIC1234567890123456789012345";
                    var file =
                            Files.writeString(
                                    root.resolve("notes.txt"),
                                    "a".repeat(32762) + "\nsk-" + marker + "\n");
                    var owner = new SourceRef.Owner("project", "chat01", "work", "local");
                    var model =
                            new ProviderProfile.Identity(
                                    "local",
                                    "endpoint",
                                    ProviderProfile.Protocol.CHAT_COMPLETIONS,
                                    "1",
                                    "explicit",
                                    "",
                                    "revision");
                    var cancel = new Cancel();
                    var source =
                            SourceRef.local(root, file, SourceRef.Origin.CHAT, owner, null, 65536)
                                    .pin(cancel);
                    var part =
                            new MaterialRoute.Part(
                                    source.address(),
                                    MaterialRoute.Location.ORIGINAL,
                                    "",
                                    0,
                                    0,
                                    false);
                    var access =
                            new MaterialRoute.Selection(
                                    model,
                                    source.address(),
                                    Set.of(part),
                                    Set.of(part),
                                    false,
                                    () -> true);
                    var piece =
                            new MaterialRoute.Piece(
                                    part,
                                    ProviderProfile.Feature.TEXT,
                                    ProviderProfile.Feature.TEXT,
                                    "raw",
                                    MaterialRoute.Coverage.COMPLETE,
                                    source.size(),
                                    100);
                    var reader = ReadRequest.direct(source, owner, model, access, true);
                    try (var in = reader.open(piece, cancel)) {
                        throw new AssertionError("unmasked original offered");
                    } catch (IOException denied) {
                        hasNot(denied.getMessage(), marker);
                    }
                    has(Files.readString(file), marker);
                });
    }
}
