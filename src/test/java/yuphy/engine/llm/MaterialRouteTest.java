// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import static yuphy.engine.llm.MaterialRoute.*;
import static yuphy.engine.llm.MaterialRoute.Channel.*;
import static yuphy.engine.llm.MaterialRoute.Mode.*;
import static yuphy.engine.llm.ProviderProfile.Feature.*;
import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.common.Cancel;
import yuphy.engine.llm.ProviderProfile.Evidence;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.llm.ProviderProfile.Identity;
import yuphy.engine.llm.ProviderProfile.Protocol;
import yuphy.engine.llm.ProviderProfile.Support;

import java.io.ByteArrayInputStream;
import java.util.EnumMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class MaterialRouteTest {
    private MaterialRouteTest() {}

    private static final Source FILE =
            new Source("project", "task", "local", "Регламент.pdf", "sha");
    private static final Part ALL = new Part(FILE, Location.ORIGINAL, "", 0, 0, false);
    private static final Part SEVEN = page(7);
    private static final Part NINETY = page(90);
    private static final Handler PARSER =
            new Handler(
                    "pdf",
                    "1",
                    Set.of(PDF),
                    Execution.LOCAL,
                    Set.of(Effect.READ_SELECTED),
                    1024,
                    true);
    private static final Limits ROOM = new Limits(1_000_000, 120000, 2, 2048, true, true);

    private static Part page(int n) {
        return new Part(FILE, Location.PAGE, "", n, n, false);
    }

    private static ProviderProfile profile(String name, int window, Feature... features) {
        var facts = new EnumMap<Feature, Evidence>(Feature.class);
        for (var f : features)
            facts.put(
                    f,
                    new Evidence(
                            Support.YES, Support.YES, ProviderProfile.Source.EXCHANGE, "fixture"));
        return new ProviderProfile(
                new Identity(
                        name,
                        "addr",
                        Protocol.CHAT_COMPLETIONS,
                        "adapter/1",
                        "same",
                        "high",
                        "options"),
                window,
                3000,
                facts);
    }

    private static Selection consent(ProviderProfile profile, Part... parts) {
        return new Selection(
                profile.identity(), FILE, Set.of(parts), Set.of(parts), false, () -> true);
    }

    private static Piece part(Part location, Feature format, long bytes) {
        return new Piece(location, PDF, format, "fixture", Coverage.COMPLETE, bytes, 1000);
    }

    private static Offer prepared(Mode mode, Channel channel, Piece... pieces) {
        return new Offer(mode, channel, List.of(pieces), PARSER);
    }

    public static void run() {
        var visual = profile("visual", 128000, TEXT, VISION, PDF, PDF_GRAPHICS);
        var tool = profile("tools", 4000, TEXT, TOOLS);
        var text = profile("form", 4000, TEXT);
        var full = new Offer(NATIVE, DIRECT, List.of(part(ALL, PDF, 95519)), null);
        var hybrid = prepared(HYBRID, DIRECT, part(SEVEN, VISION, 70000), part(NINETY, TEXT, 300));
        var read = prepared(ASSISTED, TOOL, part(NINETY, TEXT, 300));
        var form = prepared(ASSISTED, FORM, part(NINETY, TEXT, 300));
        var offers = List.of(full, hybrid, read, form);
        test(
                "SM-17 and PL-22: independent vision, tools and explicit form",
                () -> {
                    same(
                            choose(visual, consent(visual, SEVEN, NINETY), ROOM, AUTO, offers)
                                    .selected(),
                            hybrid);
                    same(
                            choose(tool, consent(tool, SEVEN, NINETY), ROOM, AUTO, offers)
                                    .selected(),
                            read);
                    same(choose(text, consent(text, NINETY), ROOM, AUTO, offers).selected(), form);
                    check(
                            !choose(text, consent(text, NINETY), ROOM, ASSISTED, List.of(read))
                                    .available(),
                            "manual tool");
                    check(
                            !choose(tool, consent(tool, SEVEN, NINETY), ROOM, HYBRID, offers)
                                    .available(),
                            "no vision");
                    check(
                            !choose(tool, consent(tool, SEVEN), ROOM, AUTO, List.of(hybrid))
                                    .available(),
                            "chart only");
                    check(
                            !choose(visual, consent(tool, ALL), ROOM, NATIVE, offers).available(),
                            "recipient");
                });
        test(
                "native input preserves size and the assisted ceiling belongs only to excerpts",
                () -> {
                    same(choose(visual, consent(visual, ALL), ROOM, AUTO, offers).selected(), full);
                    check(
                            !choose(text, consent(text, ALL), ROOM, NATIVE, offers).available(),
                            "no implicit downgrade");
                    check(
                            !choose(
                                            text,
                                            consent(text, NINETY),
                                            ROOM,
                                            ASSISTED,
                                            List.of(
                                                    prepared(
                                                            ASSISTED,
                                                            FORM,
                                                            part(NINETY, TEXT, 65537))))
                                    .available(),
                            "automatic excerpt");
                    var narrow = new Limits(4000, 800, 2, 2048, true, true);
                    check(
                            !choose(text, consent(text, NINETY), narrow, AUTO, List.of(form))
                                    .available(),
                            "reserve");
                    var single = new Limits(4000, 3000, 1, 2048, true, true);
                    same(
                            choose(tool, consent(tool, NINETY), single, AUTO, offers).selected(),
                            form);
                });
        test(
                "no full container via page selection, hidden sheet, nearby page or read without"
                        + " consent",
                () -> {
                    var selected = consent(visual, SEVEN, NINETY);
                    var hidden = new Part(FILE, Location.SHEET, "payroll", 0, 0, true);
                    for (var invalid :
                            List.of(
                                    full,
                                    new Offer(
                                            NATIVE, DIRECT, List.of(part(SEVEN, PDF, 95519)), null),
                                    prepared(HYBRID, DIRECT, part(NINETY, PDF, 95519)),
                                    prepared(ASSISTED, DIRECT, part(page(8), TEXT, 1)))) {
                        check(
                                !choose(visual, selected, ROOM, AUTO, List.of(invalid)).available(),
                                "scope");
                    }
                    var forbidden = new Limits(1_000_000, 120000, 2, 2048, true, false);
                    check(
                            !choose(visual, consent(visual, ALL), forbidden, NATIVE, offers)
                                    .available(),
                            "local permission");
                    check(
                            !choose(
                                            visual,
                                            consent(visual, hidden),
                                            ROOM,
                                            AUTO,
                                            List.of(
                                                    prepared(
                                                            HYBRID, DIRECT, part(hidden, TEXT, 1))))
                                    .available(),
                            "hidden");
                    var local =
                            new Selection(
                                    visual.identity(),
                                    FILE,
                                    Set.of(ALL),
                                    Set.of(),
                                    false,
                                    () -> true);
                    check(!choose(visual, local, ROOM, AUTO, offers).available(), "local only");
                });
        test(
                "native input is staged in bounded chunks and mismatched sizes fail",
                () -> {
                    int size = 600000;
                    var offer = new Offer(NATIVE, DIRECT, List.of(part(ALL, PDF, size)), null);
                    for (int delta : List.of(-1, 0, 1)) {
                        var staged = new AtomicInteger();
                        try {
                            read(
                                    visual,
                                    consent(visual, ALL),
                                    ROOM,
                                    offer,
                                    (piece, token) ->
                                            new ByteArrayInputStream(new byte[size + delta]),
                                    new Cancel(),
                                    chunk -> {
                                        check(chunk.length <= 128 * 1024, "oversized chunk");
                                        staged.addAndGet(chunk.length);
                                    });
                            same(delta, 0);
                            same(staged.get(), size);
                        } catch (LlmException error) {
                            check(delta != 0 && staged.get() < size, "length");
                        }
                    }
                });
        test(
                "a revoked or cancelled read never reaches the consumer",
                () -> {
                    for (boolean stop : List.of(true, false)) {
                        var valid = new AtomicBoolean(true);
                        var cancel = new Cancel();
                        var reads = new AtomicInteger();
                        var selected =
                                new Selection(
                                        visual.identity(),
                                        FILE,
                                        Set.of(SEVEN, NINETY),
                                        Set.of(SEVEN, NINETY),
                                        false,
                                        valid::get);
                        try {
                            read(
                                    visual,
                                    selected,
                                    ROOM,
                                    hybrid,
                                    (piece, token) -> {
                                        reads.incrementAndGet();
                                        if (stop) token.cancel();
                                        else valid.set(false);
                                        return new ByteArrayInputStream(
                                                new byte[(int) piece.bytes()]);
                                    },
                                    cancel,
                                    bytes -> {
                                        throw new AssertionError("delivered");
                                    });
                            throw new AssertionError("continued");
                        } catch (LlmException | Cancel.Cancelled expected) {
                            same(reads.get(), 1);
                        }
                    }
                });
    }
}
