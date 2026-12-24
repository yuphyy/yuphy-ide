// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.api;

import java.util.List;

/**
 * Agents that may work for the agent of a chat.
 *
 * @param returns how many times work may be returned for corrections
 */
public record TeamSetup(List<Role> roles, int returns) {
    public static final TeamSetup NONE = new TeamSetup(List.of(), 0);

    public List<Role> reviewers() {
        return roles.stream().filter(Role::reviews).toList();
    }

    /** Those who may be given a task: without the right to change files only the ones who look. */
    public List<Role> callable(boolean edits) {
        return roles.stream().filter(r -> r.helps() || r.works() && edits).toList();
    }
}
