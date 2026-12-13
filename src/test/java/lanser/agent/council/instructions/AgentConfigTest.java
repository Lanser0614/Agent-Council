package lanser.agent.council.instructions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AgentConfigTest {
    @TempDir Path home;
    private AgentConfig config;
    private Path project;
    private Path root;

    @BeforeEach
    void setUp() throws IOException {
        project = Files.createDirectory(home.resolve("project"));
        root = Files.createDirectory(home.resolve("config"));
        config = new AgentConfig(true, root.toString());
        Files.writeString(root.resolve("AGENTS.md"), "shared");
        Files.writeString(project.resolve("CLAUDE.md"), "local");
        Files.createFile(project.resolve("artisan"));
        for (String name : List.of("php-laravel-engineering", "debugging", "messaging-integrations")) {
            Files.writeString(Files.createDirectories(root.resolve("skills").resolve(name)).resolve("SKILL.md"), name);
        }
    }

    @Test
    void combinesTaskAndStackWithIndependentSwitchesAndReloadsFiles() throws IOException {
        var result = config.prepare(project, AgentSettings.defaults(true), "Ошибка Kafka");
        assertEquals(List.of("debugging", "messaging-integrations", "php-laravel-engineering"), result.skills());
        assertTrue(result.text().contains("shared"));
        assertTrue(result.text().contains("local"));
        Files.writeString(root.resolve("AGENTS.md"), "new rules");
        var next = config.prepare(project, AgentSettings.defaults(false), "Ошибка Kafka");
        assertEquals(List.of("debugging", "messaging-integrations"), next.skills());
        assertTrue(next.text().contains("new rules"));
        assertFalse(result.text().contains("new rules"));
        var off = new AgentSettings(false, true, true, true, true, List.of());
        assertTrue(config.prepare(project, off, "Kafka").text().isEmpty());
        assertTrue(new AgentConfig(false, root.toString()).prepare(project, AgentSettings.defaults(true), "Kafka").text().isEmpty());
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void ignoresSymlinksAndDoesNotFollowImports() throws IOException {
        var privateFile = Files.writeString(home.resolve("private.txt"), "private text");
        Files.createSymbolicLink(project.resolve("AGENTS.md"), privateFile);
        Files.writeString(project.resolve("CLAUDE.md"), "@../private.txt");
        Files.createSymbolicLink(root.resolve("skills/linked"), root.resolve("skills/debugging"));
        Files.createSymbolicLink(Files.createDirectory(root.resolve("skills/hidden")).resolve("SKILL.md"), privateFile);
        var view = config.inspect(project, AgentSettings.defaults(true));
        assertFalse(view.availableSkills().contains("linked"));
        assertFalse(view.availableSkills().contains("hidden"));
        assertEquals(List.of("CLAUDE.md"), view.projectFiles());
        assertFalse(config.prepare(project, view.settings(), "").text().contains("private text"));
    }

    @Test
    void handlesMissingCatalogAndLimitsPromptSize() throws IOException {
        var missing = new AgentConfig(true, home.resolve("missing").toString());
        assertTrue(missing.prepare(project, AgentSettings.defaults(true), "Kafka").skills().isEmpty());
        Files.writeString(project.resolve("AGENTS.md"), "x".repeat(32769));
        assertThrows(IllegalArgumentException.class, () -> config.prepare(project, AgentSettings.defaults(true), ""));
    }
}
