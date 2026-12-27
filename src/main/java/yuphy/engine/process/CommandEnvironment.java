// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.process;

import yuphy.engine.common.Secrecy;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Agent commands and project checks run as the user, but need no login session or API keys. */
final class CommandEnvironment {
    private CommandEnvironment() {}

    // Exact names only. Even a toolchain prefix can cover credentials and startup options.
    private static final Set<String> SYSTEM =
            Set.of(
                    "PATH",
                    "HOME",
                    "USER",
                    "LOGNAME",
                    "SHELL",
                    "TEMP",
                    "TMP",
                    "TMPDIR",
                    "XDG_CONFIG_HOME",
                    "XDG_CACHE_HOME",
                    "XDG_DATA_HOME",
                    "LANG",
                    "LANGUAGE",
                    "TZ",
                    "LC_ALL",
                    "LC_CTYPE",
                    "LC_COLLATE",
                    "LC_MESSAGES",
                    "LC_MONETARY",
                    "LC_NUMERIC",
                    "LC_TIME");
    private static final Set<String> WINDOWS =
            Set.of(
                    "SYSTEMROOT",
                    "SYSTEMDRIVE",
                    "WINDIR",
                    "COMSPEC",
                    "PATHEXT",
                    "USERPROFILE",
                    "USERNAME",
                    "HOMEDRIVE",
                    "HOMEPATH",
                    "APPDATA",
                    "LOCALAPPDATA",
                    "PROGRAMDATA",
                    "PROGRAMFILES",
                    "PROGRAMFILES(X86)",
                    "PROGRAMW6432",
                    "COMMONPROGRAMFILES",
                    "COMMONPROGRAMFILES(X86)",
                    "COMMONPROGRAMW6432",
                    "OS",
                    "NUMBER_OF_PROCESSORS",
                    "PROCESSOR_ARCHITECTURE");
    private static final Set<String> TOOLS =
            Set.of(
                    "JAVA_HOME",
                    "JDK_HOME",
                    "GRADLE_HOME",
                    "GRADLE_USER_HOME",
                    "MAVEN_HOME",
                    "M2_HOME",
                    "ANDROID_HOME",
                    "ANDROID_SDK_ROOT",
                    "DOTNET_ROOT",
                    "GOROOT",
                    "GOPATH",
                    "CARGO_HOME",
                    "RUSTUP_HOME",
                    "VIRTUAL_ENV",
                    "SDKROOT",
                    "DEVELOPER_DIR",
                    "GIT_EXEC_PATH",
                    "GIT_CONFIG_GLOBAL",
                    "GIT_CONFIG_SYSTEM",
                    "GIT_CONFIG_NOSYSTEM");

    static Map<String, String> select(Map<String, String> variables, boolean windows) {
        Map<String, String> selected = new LinkedHashMap<>();
        variables.forEach((name, value) -> {
            String key = windows ? name.toUpperCase(Locale.ROOT) : name;
            if ((SYSTEM.contains(key) || TOOLS.contains(key) || windows && WINDOWS.contains(key))
                    && !Secrecy.hasSecret(value)) selected.put(name, value);
        });
        return selected;
    }
}
