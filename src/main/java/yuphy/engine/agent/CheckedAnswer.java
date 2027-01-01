// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.common.Secrecy;

import java.util.List;

/** A local reference, not a capability. Even an exact match grants no file access. */
public record CheckedAnswer(Kind kind, String text, List<Link> links) {
    public enum Kind {
        EXACT,
        SELECTED,
        NONE,
        SUMMARY,
        FREE,
        INTERPRETATION
    }

    public enum Match {
        COORDINATE,
        TEXT,
        ASSUMPTION
    }

    public record Link(
            String part,
            String id,
            String source,
            String version,
            String address,
            Match match,
            boolean omitted,
            String reason) {
        public boolean supports(
                String expectedPart, String expectedSource, String expectedVersion) {
            return part.equals(expectedPart)
                    && source.equals(expectedSource)
                    && version.equals(expectedVersion)
                    && !omitted
                    && match != Match.ASSUMPTION;
        }
    }

    public CheckedAnswer {
        links = List.copyOf(links);
    }

    CheckedAnswer masked(String key) {
        var safe =
                links.stream()
                        .map(l ->
                                new Link(
                                        l.part,
                                        l.id,
                                        l.source,
                                        l.version,
                                        Secrecy.mask(l.address, key),
                                        l.match,
                                        l.omitted,
                                        Secrecy.mask(l.reason, key)))
                        .toList();
        return new CheckedAnswer(kind, Secrecy.mask(text, key), safe);
    }
}
