package lanser.agent.council.instructions;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

@Component
public class AgentConfig {
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]{0,63}");
    private static final List<String> RULE_FILES = List.of("AGENTS.md", "CLAUDE.md");
    private static final int MAX_FILE = 32 * 1024;
    private static final int MAX_CONTEXT = 64 * 1024;

    private final boolean enabled;
    private final Path root;

    public AgentConfig(@Value("${council.agent-config.enabled}") boolean enabled,
                       @Value("${council.agent-config.path}") String directory) {
        this.enabled = enabled && !directory.isBlank();
        this.root = Path.of(directory).toAbsolutePath().normalize();
    }

    public record View(AgentSettings settings, boolean serverEnabled, boolean globalAvailable,
                       List<String> projectFiles, Map<String, String> stack, List<String> availableSkills) {}

    public record Context(String text, List<String> skills) {
        static final Context EMPTY = new Context("", List.of());
    }

    public View inspect(Path project, AgentSettings settings) {
        if (!enabled) return new View(settings, false, false, List.of(), Map.of(), List.of());
        var files = RULE_FILES.stream().filter(name -> readable(project.resolve(name))).toList();
        return new View(settings, true, readable(root.resolve("AGENTS.md")), files,
                SkillSelector.stack(project), catalog());
    }

    public void validate(AgentSettings settings, List<String> available) {
        var manual = settings.manualSkills();
        if (Set.copyOf(manual).size() != manual.size() || !available.containsAll(manual)) {
            throw new IllegalArgumentException("Проверьте список выбранных навыков. Обновите настройки проекта.");
        }
    }

    public Context prepare(Path project, AgentSettings settings, String question) {
        if (!enabled || !settings.enabled()) return Context.EMPTY;
        var context = new StringBuilder();
        if (settings.globalRules()) append(context, "Общие правила", root.resolve("AGENTS.md"));
        if (settings.projectRules()) {
            for (var name : RULE_FILES) append(context, "Проект · " + name, project.resolve(name));
        }
        var available = catalog();
        var selected = new ArrayList<String>();
        if (settings.autoSkills()) {
            var stack = settings.detectStack() ? SkillSelector.stack(project).values() : List.<String>of();
            for (var name : SkillSelector.automatic(question, stack)) {
                if (available.contains(name)) selected.add(name);
            }
        } else {
            validate(settings, available);
            selected.addAll(settings.manualSkills());
        }
        for (var name : selected) {
            if (!append(context, "Навык · " + name, root.resolve("skills").resolve(name).resolve("SKILL.md"))) {
                throw new IllegalArgumentException("Навык недоступен. Проверьте настройки проекта.");
            }
        }
        return new Context(context.toString(), List.copyOf(selected));
    }

    private List<String> catalog() {
        Path skills = root.resolve("skills");
        if (!Files.isDirectory(skills, NOFOLLOW_LINKS)) return List.of();
        try (var dirs = Files.list(skills)) {
            return dirs.filter(dir -> NAME.matcher(dir.getFileName().toString()).matches())
                    .filter(dir -> Files.isDirectory(dir, NOFOLLOW_LINKS) && readable(dir.resolve("SKILL.md")))
                    .map(dir -> dir.getFileName().toString()).sorted().toList();
        } catch (IOException | java.io.UncheckedIOException ex) {
            return List.of();
        }
    }

    private static boolean readable(Path path) {
        return Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.isReadable(path);
    }

    // Only fixed files and local catalog entries. Never follow @imports or run bundled scripts.
    private static boolean append(StringBuilder context, String label, Path path) {
        if (!readable(path)) return false;
        try (var input = Files.newInputStream(path, NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(MAX_FILE + 1);
            if (bytes.length > MAX_FILE) {
                throw new IllegalArgumentException(label + " превышает 32 КиБ. Проверьте настройки агентов.");
            }
            String body = new String(bytes, StandardCharsets.UTF_8).strip();
            if (body.isEmpty()) return false;
            context.append("\n## ").append(label).append("\n").append(body).append("\n");
            if (context.length() > MAX_CONTEXT) {
                throw new IllegalArgumentException("Слишком много инструкций. Сократите список навыков или правила.");
            }
            return true;
        } catch (IOException ex) {
            throw new IllegalArgumentException("Не удалось прочитать инструкции. Проверьте настройки агентов.");
        }
    }
}
