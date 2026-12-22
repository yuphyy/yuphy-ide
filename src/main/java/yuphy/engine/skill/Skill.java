package yuphy.engine.skill;

import java.nio.file.Path;
import java.util.List;

/**
 * @param dir the folder of the skill: installed, or a temporary one before "Apply"
 * @param paths glob patterns from the header: files for which the skill is opened by itself
 */
public record Skill(String name, String description, Path dir, int files, List<String> paths) {}
