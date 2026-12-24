// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.skill;

import yuphy.engine.file.GlobPattern;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the skill that belongs to the code in front of the agent: the Java skill for .java and .kt
 * files, the Python one for .py and so on. What a skill is for is read from its name and
 * description; a skill may also name its files itself with "paths" in the header (glob patterns).
 */
public final class AutoSkills {
    /**
     * @param words words that tell a skill or a question is about this technology
     * @param extensions files of this technology
     */
    private record Topic(String title, Set<String> words, Set<String> extensions) {}

    private static final List<Topic> TOPICS =
            List.of(
                    new Topic(
                            "Java, Kotlin",
                            Set.of(
                                    "java",
                                    "kotlin",
                                    "spring",
                                    "springboot",
                                    "jvm",
                                    "hibernate",
                                    "jpa",
                                    "ktor",
                                    "джава",
                                    "джаве",
                                    "джаву",
                                    "котлин",
                                    "котлине",
                                    "спринг"),
                            Set.of("java", "kt", "kts")),
                    new Topic(
                            "Python",
                            Set.of(
                                    "python", "django", "fastapi", "flask", "pytest", "питон",
                                    "питоне"),
                            Set.of("py", "pyi", "ipynb")),
                    new Topic(
                            "JavaScript, TypeScript",
                            Set.of(
                                    "javascript",
                                    "typescript",
                                    "react",
                                    "vue",
                                    "angular",
                                    "svelte",
                                    "nextjs",
                                    "nodejs",
                                    "frontend",
                                    "фронтенд"),
                            Set.of(
                                    "js", "jsx", "ts", "tsx", "mjs", "vue", "svelte", "css",
                                    "scss")),
                    new Topic("Go", Set.of("golang"), Set.of("go")),
                    new Topic("Rust", Set.of("rust", "cargo"), Set.of("rs")),
                    new Topic("C#", Set.of("csharp", "dotnet", "aspnet"), Set.of("cs")),
                    new Topic(
                            "C++",
                            Set.of("cpp", "cplusplus"),
                            Set.of("cpp", "cc", "cxx", "hpp", "hh")),
                    new Topic("PHP", Set.of("php", "laravel", "symfony"), Set.of("php")),
                    new Topic("Ruby", Set.of("ruby", "rails"), Set.of("rb")),
                    new Topic("Swift", Set.of("swift", "swiftui"), Set.of("swift")),
                    new Topic("Scala", Set.of("scala"), Set.of("scala")),
                    new Topic(
                            "SQL",
                            Set.of("sql", "postgresql", "mysql", "clickhouse"),
                            Set.of("sql")));

    /** Files of a build or of Spring that say as much as a source file. */
    private static final Pattern JVM_FILE =
            Pattern.compile(
                    "pom\\.xml|(build|settings)\\.gradle(\\.kts)?|(application|bootstrap)(-[\\w-]+)?\\.(ya?ml|properties)");

    private static final Pattern FILE =
            Pattern.compile("[\\p{L}\\p{N}_.\\-/\\\\]+\\.([A-Za-z]{1,10})(?![\\p{L}\\p{N}])");
    private static final Pattern FENCE = Pattern.compile("(?m)^\\s*(?:```+|~~~+)\\s*([A-Za-z+#]+)");
    private static final Map<String, String> FENCES =
            Map.of(
                    "kotlin",
                    "kt",
                    "python",
                    "py",
                    "typescript",
                    "ts",
                    "javascript",
                    "js",
                    "golang",
                    "go",
                    "rust",
                    "rs",
                    "csharp",
                    "cs");

    /** A skill to open and why: "Java, Kotlin". */
    public record Match(Skill skill, String why) {}

    private final List<Skill> skills;
    private final Map<Topic, Skill> byTopic = new HashMap<>();

    public AutoSkills(List<Skill> skills) {
        this.skills = skills;
        Map<Topic, Integer> best = new HashMap<>();
        for (Skill s : skills) {
            Map<Topic, Integer> score = new LinkedHashMap<>();
            for (Topic t : TOPICS) {
                int n = score(s, t);
                if (n > 0) score.put(t, n);
            }
            Topic main = main(score);
            if (main != null && score.get(main) > best.getOrDefault(main, 0)) {
                best.put(main, score.get(main));
                byTopic.put(main, s);
            }
        }
    }

    private static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        for (String w :
                s.toLowerCase(Locale.ROOT)
                        .replace("c++", "cpp")
                        .replace("c#", "csharp")
                        .replace(".net", "dotnet")
                        .replace("next.js", "nextjs")
                        .replace("node.js", "nodejs")
                        .split("[^\\p{L}\\p{N}]+")) {
            if (!w.isEmpty()) out.add(w);
        }
        return out;
    }

    /** The name of a skill says more than its description. */
    private static int score(Skill s, Topic t) {
        int n = 0;
        for (String w : words(s.name()))
            if (t.words().contains(w) || w.equals("go") && t.title().equals("Go")) n += 100;
        Set<String> seen = new LinkedHashSet<>(words(s.description()));
        for (String w : seen) if (t.words().contains(w)) n++;
        return n;
    }

    /** What the skill is about; null for a general one that only lists several technologies. */
    private static Topic main(Map<Topic, Integer> score) {
        Topic top = null;
        int first = 0, second = 0;
        for (Map.Entry<Topic, Integer> e : score.entrySet()) {
            if (e.getValue() > first) {
                second = first;
                first = e.getValue();
                top = e.getKey();
            } else {
                second = Math.max(second, e.getValue());
            }
        }
        return first >= 2 * second ? top : null;
    }

    /** The skill for a file the agent works with, or null. */
    public Match forFile(String path) {
        String p = path.replace('\\', '/');
        for (Skill s : skills) {
            for (String glob : s.paths()) {
                try {
                    if (GlobPattern.compile(glob).matcher(p).matches()) return new Match(s, glob);
                } catch (RuntimeException ignored) {
                    // a wrong pattern in the skill
                }
            }
        }
        String name = p.substring(p.lastIndexOf('/') + 1).toLowerCase(Locale.ROOT);
        String ext = name.substring(name.lastIndexOf('.') + 1);
        if (JVM_FILE.matcher(name).matches()) ext = "java";
        for (Topic t : TOPICS) {
            if (t.extensions().contains(ext) && byTopic.containsKey(t))
                return new Match(byTopic.get(t), t.title());
        }
        return null;
    }

    /**
     * Skills for a question: by the files it names, by the language of the code in it and by its
     * words.
     */
    public List<Match> forText(String text) {
        Map<String, Match> out = new LinkedHashMap<>();
        Matcher m = FILE.matcher(text);
        for (int n = 0; m.find() && n < 200; n++) add(out, forFile(m.group()));
        m = FENCE.matcher(text);
        while (m.find()) {
            String lang = m.group(1).toLowerCase(Locale.ROOT);
            add(out, forFile("code." + FENCES.getOrDefault(lang, lang)));
        }
        Set<String> words =
                new LinkedHashSet<>(words(text.length() > 4000 ? text.substring(0, 4000) : text));
        for (Topic t : TOPICS) {
            if (byTopic.containsKey(t) && words.stream().anyMatch(t.words()::contains))
                add(out, new Match(byTopic.get(t), t.title()));
        }
        return new ArrayList<>(out.values());
    }

    private static void add(Map<String, Match> to, Match m) {
        if (m != null) to.putIfAbsent(m.skill().name(), m);
    }
}
