package lanser.agent.council.agent;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

@DisabledOnOs(OS.WINDOWS)
class CodexCliTest {
    @Test
    void requiresChatGptAndEnforcesReadOnly(@TempDir Path folder) throws IOException {
        Path executable = Files.writeString(folder.resolve("fake codex"), """
                #!/bin/sh
                set -eu
                test -z "${ANTHROPIC_API_KEY+x}" || exit 2
                if test "$*" = "login status"; then
                  cat status >&2
                  exit 0
                fi
                echo "$*" > args
                cat
                """);
        assertTrue(executable.toFile().setExecutable(true));
        var cli = new CodexCli(executable.toString(), Duration.ofSeconds(3));
        var status = folder.resolve("status");
        Files.writeString(status, "Logged in using an API key");
        assertThrows(IllegalStateException.class, () -> cli.execute(folder, "secret"));
        assertFalse(Files.exists(folder.resolve("args")));
        Files.writeString(status, "Logged in using ChatGPT\n");
        assertEquals("привет", cli.execute(folder, "привет"));
        String args = Files.readString(folder.resolve("args"));
        assertTrue(args.contains("--sandbox read-only"));
        assertTrue(args.contains("--ignore-user-config"));
        assertTrue(args.contains("--ephemeral"));
        assertTrue(args.contains("forced_login_method=\"chatgpt\""));
        assertFalse(args.contains("привет"));
    }
}
