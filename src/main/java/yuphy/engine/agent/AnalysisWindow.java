// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import yuphy.engine.llm.ProviderProfile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A pure window calculation shared with code tasks. No client, dispatch or retry here. */
public record AnalysisWindow(
        int context, int instructions, int history, int output, int reserve, int schemas) {
    public AnalysisWindow {
        if (Math.min(Math.min(context, instructions), Math.min(history, output)) < 0
                || reserve < 0
                || schemas < 0) throw new IllegalArgumentException();
    }

    public int available() {
        return (int)
                Math.max(0L, (long) context - instructions - history - output - reserve - schemas);
    }

    public record Fragment(String version, int tokens, long wireBytes, boolean code) {
        public Fragment {
            if (version.isBlank() || tokens < 0 || wireBytes < 0)
                throw new IllegalArgumentException();
        }
    }

    public boolean fits(List<Fragment> fragments, long bytesLeft, int diagnostics, int receipts) {
        long remaining = (long) available() - diagnostics - receipts;
        if (remaining < 1 || diagnostics < 0 || receipts < 0 || bytesLeft < 1) return false;
        for (var f : fragments) {
            if (f.tokens > remaining || f.wireBytes > bytesLeft) return false;
            remaining -= f.tokens;
            bytesLeft -= f.wireBytes;
        }
        return true;
    }

    // Keep only ratios, bounded and scoped to the selected adapter, endpoint, model and options.
    private static final Map<ProviderProfile.Identity, Double> RATIOS = new LinkedHashMap<>();

    static synchronized double ratio(ProviderProfile.Identity id) {
        return RATIOS.getOrDefault(id, 1 / 3.0);
    }

    static synchronized void observe(ProviderProfile.Identity id, int bytes, int tokens) {
        if (bytes < 2000 || tokens < 200) return;
        RATIOS.put(id, Math.clamp(tokens / (double) bytes, 0.1, 1));
        if (RATIOS.size() > 64) RATIOS.remove(RATIOS.keySet().iterator().next());
    }

    static boolean space(long wireBytes) {
        Runtime rt = Runtime.getRuntime();
        long free = rt.maxMemory() - rt.totalMemory() + rt.freeMemory();
        return wireBytes > 0 && wireBytes <= (free - 8 * 1024 * 1024) / 12;
    }
}
