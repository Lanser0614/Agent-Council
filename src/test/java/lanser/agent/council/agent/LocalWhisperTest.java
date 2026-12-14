package lanser.agent.council.agent;

import lanser.agent.council.shared.Conflict;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LocalWhisperTest {
    @TempDir Path temp;

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void validatesPcmWritesCanonicalWavAndCleansUp() throws Exception {
        var executable = Files.writeString(temp.resolve("stub"), """
                #!/bin/sh
                set -eu
                test "$1" = "-m"
                test "$7" != ""
                test "$(head -c 4 "$7")" = RIFF
                test "$(wc -c < "$7")" -eq 32044
                echo "$7" > "$2"
                echo "Привет"
                """);
        assertTrue(executable.toFile().setExecutable(true));
        var model = Files.createFile(temp.resolve("model"));
        var local = new LocalWhisper(executable.toString(), model.toString());
        assertEquals("Привет", local.transcribe(new ByteArrayInputStream(new byte[32000])));
        assertFalse(Files.exists(Path.of(Files.readString(model).strip())));
        assertThrows(IllegalArgumentException.class, () -> local.transcribe(new ByteArrayInputStream(new byte[1920002])));
        assertThrows(IllegalArgumentException.class, () -> local.transcribe(new ByteArrayInputStream(new byte[3])));
        assertThrows(Conflict.class, () -> new LocalWhisper("none","").transcribe(new ByteArrayInputStream(new byte[2])));
    }
}
