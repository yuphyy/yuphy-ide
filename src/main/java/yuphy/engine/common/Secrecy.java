// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.common;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tells keys and passwords from ordinary text: they must not go to a provider or into a repository.
 */
public final class Secrecy {
    /** Staging a save next to an ignored file must not expose it under a different name. */
    public static final String EDIT_TEMP_PREFIX = "." + Product.ID + "-edit-";

    /** Files that usually hold secrets: the model gets only their names. */
    private static final Pattern SECRET_FILE =
            Pattern.compile(
                    "(?i)(^|.*/)(\\.env(\\..+)?|.*\\.(pem|key|p12|pfx|jks|keystore|kdbx)|id_(rsa|dsa|ecdsa|ed25519)|credentials(\\.json)?|\\.npmrc|\\.pgpass|\\.netrc)");

    private static final Pattern KNOWN_SECRET =
            Pattern.compile(
                    "-----BEGIN [A-Z ]*PRIVATE"
                        + " KEY|\\bAKIA[0-9A-Z]{16}\\b|\\bgh[pousr]_[A-Za-z0-9]{30,}|\\bgithub_pat_[A-Za-z0-9_]{30,}|\\bglpat-[A-Za-z0-9_-]{20,}"
                        + "|\\bsk-[A-Za-z0-9_-]{20,}|\\bxox[abpr]-[A-Za-z0-9-]{10,}|\\bAIza[A-Za-z0-9_-]{35}|\\bAQVN[A-Za-z0-9_-]{30,}|\\beyJ[A-Za-z0-9_-]{15,}\\.eyJ[A-Za-z0-9_-]{15,}\\.[A-Za-z0-9_-]{10,}"
                        + "|://[^\\s:/@\"']+:[^\\s:/@\"'${}<>]{6,}@");
    private static final Pattern ASSIGNED =
            Pattern.compile(
                    "(?i)(?<![\\w.-])(?=[\\w.-]*(?:password|passwd|secret|token|api[_-]?key|access[_-]?key|private[_-]?key))[\\w.-]++[\"']?\\s*[:=]\\s*[\"']([^\"'\\s]{8,})[\"']");

    /** The same without quotes: settings files. */
    private static final Pattern ASSIGNED_PLAIN =
            Pattern.compile(
                    "(?i)(?<![\\w.-])(?=[\\w.-]*(?:password|passwd|secret|token|api[_-]?key|access[_-]?key))[\\w.-]++\\s*[:=]\\s*([^\\s\"'#]{8,})(?=\\s|$)");

    private static final Pattern EMPTY_VALUE =
            Pattern.compile(
                    "(?i).*(\\$\\{|\\{\\{|<|%\\(|changeme|change_me|example|placeholder|your[_-]|xxxx|\\*\\*\\*|dummy|sample|test|пример).*|(.)\\2+");

    // A short placeholder key for a local model can be a letter in ordinary words.
    private static final int MIN_KEY_SUBSTRING = 6;
    private static final Pattern FIELD = Pattern.compile("(?i)passw|secret|token|key");

    private Secrecy() {}

    /** True for files that are better kept out of a repository. */
    public static boolean isSecretFile(String path) {
        String p = path.replace('\\', '/');
        String name = p.substring(p.lastIndexOf('/') + 1);
        if (name.startsWith(EDIT_TEMP_PREFIX) && name.endsWith(".tmp")) return true;
        return SECRET_FILE.matcher(p).matches()
                && !p.toLowerCase(Locale.ROOT).matches(".*\\.(example|sample|template|dist)");
    }

    public static boolean hasSecret(String line) {
        return isSecretLine(line, false);
    }

    public static boolean isSecretLine(String s, boolean test) {
        return secret(s, test, false);
    }

    private static boolean secret(String s, boolean test, boolean embedded) {
        if (KNOWN_SECRET.matcher(s).find()) return true;
        if (test) return false; // made-up passwords are normal there
        if ((s.indexOf(':') < 0 && s.indexOf('=') < 0) || !FIELD.matcher(s).find()) return false;
        for (Pattern p : List.of(ASSIGNED, ASSIGNED_PLAIN)) {
            Matcher m = p.matcher(s);
            while (m.find()) {
                // Logs and command facts can put a timestamp or a label before an assignment.
                if (!embedded
                        && p == ASSIGNED_PLAIN
                        && (!s.substring(0, m.start()).isBlank()
                                || !s.substring(m.end()).isBlank())) continue;
                String v = m.group(1);
                // a value of a real secret has digits or signs; a call or a name of a constant is
                // not one
                if (!EMPTY_VALUE.matcher(v).matches()
                        && !v.contains("(")
                        && (p == ASSIGNED
                                ? !v.matches(
                                        "[a-z]++(?:[._"
                                            + " -][a-z]++)*+|[A-Z_]++|[a-z]++(?:[A-Z][a-z]++)++")
                                : v.matches(".*\\d.*") && !v.contains("."))) return true;
            }
        }
        return false;
    }

    /** The configured key may be opaque and have no recognizable prefix. */
    public static String mask(String text, String key) {
        if (key == null || key.isBlank() || !text.contains(key)) return mask(text);
        if (key.length() >= MIN_KEY_SUBSTRING) return mask(text.replace(key, "***"));
        return mask(
                text.replaceAll(
                        "(?<![\\p{L}\\p{N}_])" + Pattern.quote(key) + "(?![\\p{L}\\p{N}_])",
                        "***"));
    }

    /** Mask before numbering, clipping or joining lines so a partial value is never exposed. */
    public static String mask(String text) {
        return new Masker().mask(text);
    }

    /** A private key may span several chunks of command output. Use one instance per stream. */
    public static final class Masker {
        private boolean privateKey;
        private boolean incomplete;

        public void hideRemainder() {
            incomplete = true;
        }

        public String mask(String text) {
            if (incomplete)
                return Lang.t(
                        "(hidden after an oversized line)",
                        "(скрыто после слишком длинной строки)");
            if (!privateKey && !KNOWN_SECRET.matcher(text).find() && !FIELD.matcher(text).find())
                return text;
            StringBuilder safe = new StringBuilder();
            int copied = 0;
            for (int from = 0; from < text.length(); ) {
                int end = text.indexOf('\n', from);
                if (end < 0) end = text.length();
                String line = text.substring(from, end);
                if (line.contains("-----BEGIN") && line.contains("PRIVATE KEY")) privateKey = true;
                if (privateKey || secret(line, false, true)) {
                    safe.append(text, copied, from)
                            .append(
                                    Lang.t(
                                            "(this line is hidden: it looks like a secret)",
                                            "(строка скрыта, в ней может быть секрет)"));
                    copied = end;
                }
                if (line.contains("-----END")) privateKey = false;
                from = end + 1;
            }
            return copied == 0 ? text : safe.append(text, copied, text.length()).toString();
        }
    }
}
