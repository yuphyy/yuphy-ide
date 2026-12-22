package yuphy.engine.common;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tells keys and passwords from ordinary text: they must not go to a provider or into a repository.
 */
public final class Secrecy {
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
                    "(?i)[\\w.-]*(password|passwd|secret|token|api[_-]?key|access[_-]?key|private[_-]?key)[\\w.-]*[\"']?\\s*[:=]\\s*[\"']([^\"'\\s]{8,})[\"']");

    /** The same without quotes: settings files. */
    private static final Pattern ASSIGNED_PLAIN =
            Pattern.compile(
                    "(?i)^\\s*[\\w.-]*(password|passwd|secret|token|api[_-]?key|access[_-]?key)[\\w.-]*\\s*[:=]\\s*([^\\s\"'#]{8,})\\s*$");

    private static final Pattern EMPTY_VALUE =
            Pattern.compile(
                    "(?i).*(\\$\\{|\\{\\{|<|%\\(|changeme|change_me|example|placeholder|your[_-]|xxxx|\\*\\*\\*|dummy|sample|test|пример).*|(.)\\2+");

    private Secrecy() {}

    /** True for files that are better kept out of a repository. */
    public static boolean isSecretFile(String path) {
        String p = path.replace('\\', '/');
        return SECRET_FILE.matcher(p).matches()
                && !p.toLowerCase(Locale.ROOT).matches(".*\\.(example|sample|template|dist)");
    }

    public static boolean hasSecret(String line) {
        return isSecretLine(line, false);
    }

    public static boolean isSecretLine(String s, boolean test) {
        if (KNOWN_SECRET.matcher(s).find()) return true;
        if (test) return false; // made-up passwords are normal there
        for (Pattern p : List.of(ASSIGNED, ASSIGNED_PLAIN)) {
            Matcher m = p.matcher(s);
            while (m.find()) {
                String v = m.group(2);
                // a value of a real secret has digits or signs; a call or a name of a constant is
                // not one
                if (!EMPTY_VALUE.matcher(v).matches()
                        && !v.contains("(")
                        && (p == ASSIGNED
                                ? !v.matches("[a-z]+([._ -][a-z]+)*|[A-Z_]+|[a-z]+([A-Z][a-z]+)+")
                                : v.matches(".*\\d.*") && !v.contains("."))) return true;
            }
        }
        return false;
    }

    /** Replaces lines that look like secrets, so that they do not go to the provider. */
    public static String mask(String text) {
        if (!text.contains("-----BEGIN")
                && !KNOWN_SECRET.matcher(text).find()
                && !ASSIGNED.matcher(text).find()
                && !text.toLowerCase(Locale.ROOT).matches("(?s).*(passw|secret|token|key).*"))
            return text;
        StringBuilder sb = new StringBuilder(text.length());
        boolean key = false;
        for (String l : text.split("\n", -1)) {
            String body = l.replaceFirst("^\\s*\\d*\\s?[-+ ]", "");
            if (body.contains("-----BEGIN") && body.contains("PRIVATE KEY")) key = true;
            boolean hide =
                    key
                            || isSecretLine(l.length() > 2000 ? l.substring(0, 2000) : l, false)
                            || isSecretLine(
                                    body.length() > 2000 ? body.substring(0, 2000) : body, false);
            if (body.contains("-----END")) key = false;
            sb.append(hide ? "(this line is hidden: it looks like a secret)" : l).append('\n');
        }
        sb.setLength(sb.length() - 1);
        return sb.toString();
    }
}
