package lanser.agent.council.agent;

import lanser.agent.council.shared.Conflict;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.Semaphore;

@Component
public class LocalWhisper {
    private static final int RATE = 16000;
    private final Semaphore slot = new Semaphore(1);
    private final String executable;
    private final Path model;

    public LocalWhisper(@Value("${council.whisper.executable:whisper-cli}") String executable,
                        @Value("${council.whisper.model:}") String model) {
        this.executable = executable;
        this.model = Path.of(model).toAbsolutePath();
    }

    public boolean configured() {
        return Files.isRegularFile(model) && Files.isReadable(model);
    }

    public String transcribe(InputStream audio) {
        if (!configured()) throw new Conflict("Для локального распознавания задайте COUNCIL_WHISPER_MODEL.");
        if (!slot.tryAcquire()) throw new Conflict("Распознавание занято. Повторите через несколько секунд.");
        try {
            // Only mono signed 16-bit PCM. Construct a canonical WAV header on the server.
            byte[] pcm = audio.readNBytes(60 * RATE * 2 + 1);
            if (pcm.length == 0 || pcm.length % 2 != 0) throw new IllegalArgumentException("Ожидается запись до 60 секунд.");
            var wav = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
            wav.putInt(0x46464952).putInt(pcm.length + 36).putInt(0x45564157).putInt(0x20746D66)
                    .putInt(16).putShort((short) 1).putShort((short) 1).putInt(RATE).putInt(RATE * 2)
                    .putShort((short) 2).putShort((short) 16).putInt(0x61746164).putInt(pcm.length).put(pcm);
            var file = Files.createTempFile("meet-", ".wav");
            try {
                Files.write(file, wav.array());
                var result = CliProcess.run(file.getParent(), List.of(executable, "-m", model.toString(),
                        "-l", "ru", "-nt", "-f", file.toString()), "", Duration.ofSeconds(90), false);
                if (result.exitCode() != 0 || result.text().isBlank()) {
                    throw new Conflict("Whisper не распознал речь. Проверьте модель и запись.");
                }
                return result.text().strip();
            } finally {
                Files.deleteIfExists(file);
            }
        } catch (IOException | IllegalStateException ex) {
            throw new Conflict("Не удалось выполнить локальную диктовку. Проверьте whisper-cli.");
        } finally {
            slot.release();
        }
    }
}
