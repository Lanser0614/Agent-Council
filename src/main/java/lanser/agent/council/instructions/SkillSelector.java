package lanser.agent.council.instructions;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

final class SkillSelector {
    private SkillSelector() {}

    static Map<String, String> stack(Path project) {
        var stack = new LinkedHashMap<String, String>();
        for (String module : List.of(".", "frontend", "backend", "web", "server")) {
            var dir = project.resolve(module);
            if (!Files.isDirectory(dir, NOFOLLOW_LINKS)) continue;
            if (has(dir, "build.gradle", "build.gradle.kts", "pom.xml")) {
                stack.put("JVM", "jvm-spring-engineering");
            }
            if (has(dir, "artisan", "composer.json")) {
                stack.put(has(dir, "artisan") ? "Laravel" : "PHP", "php-laravel-engineering");
            }
            if (has(dir, "tsconfig.json", "package.json")) {
                stack.put(has(dir, "tsconfig.json") ? "TypeScript" : "Node.js", "typescript-engineering");
            }
        }
        return stack;
    }

    private static boolean has(Path dir, String... files) {
        return Arrays.stream(files).anyMatch(name -> Files.isRegularFile(dir.resolve(name), NOFOLLOW_LINKS));
    }

    static Set<String> automatic(String question, Collection<String> stack) {
        var names = new LinkedHashSet<String>();
        String text = question.toLowerCase(Locale.ROOT);
        if (mentions(text, "review", "ревью", "revyu", "проверь код", "prover kod"))
            names.add("engineering-review");
        if (mentions(text, "debug", "bug", "ошиб", "причин", "баг", "не работает", "oshib", "ne rabotaet"))
            names.add("debugging");
        if (mentions(text, "postgres", "mysql", "sql", "redis", "индекс", "базу данных", "миграци", "бд "))
            names.add("data-store-engineering");
        if (mentions(text, "kafka", "rabbitmq", "webhook", "кафк", "очеред", "событи"))
            names.add("messaging-integrations");
        if (mentions(text, "test", "тест")) names.add("testing");
        if (mentions(text, "spring", "java ", "kotlin", "jvm")) names.add("jvm-spring-engineering");
        if (mentions(text, "laravel", "php")) names.add("php-laravel-engineering");
        if (mentions(text, "typescript", "react", "frontend", "фронтенд")) names.add("typescript-engineering");
        names.addAll(stack);
        return names;
    }

    private static boolean mentions(String text, String... terms) {
        return Arrays.stream(terms).anyMatch(text::contains);
    }
}
