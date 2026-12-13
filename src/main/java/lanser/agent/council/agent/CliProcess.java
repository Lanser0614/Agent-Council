package lanser.agent.council.agent;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static java.nio.charset.StandardCharsets.UTF_8;

final class CliProcess {
    private static final int MAX_OUTPUT = 4 * 1024 * 1024;
    private static final Set<String> ENVIRONMENT = Set.of(
            "HOME", "USER", "LOGNAME", "PATH", "TMPDIR", "LANG", "LC_ALL", "CLAUDE_CONFIG_DIR", "CODEX_HOME");

    record Result(int exitCode, String text) {}

    static Result run(Path directory, List<String> command, String input, Duration limit, boolean mergeError) {
        return run(directory, command, input, limit, mergeError, Map.of());
    }

    static Result run(Path directory, List<String> command, String input, Duration limit,
                      boolean mergeError, Map<String, String> extraEnvironment) {
        var builder = new ProcessBuilder(command).directory(directory.toFile());
        if (mergeError) builder.redirectErrorStream(true);
        else builder.redirectError(ProcessBuilder.Redirect.DISCARD);
        builder.environment().keySet().retainAll(ENVIRONMENT);
        builder.environment().putAll(extraEnvironment);

        try (var io = Executors.newVirtualThreadPerTaskExecutor()) {
            Process process = builder.start();
            try {
                var output = io.submit(() -> {
                    try (var stream = process.getInputStream()) {
                        return stream.readNBytes(MAX_OUTPUT + 1);
                    }
                });
                var writer = io.submit(() -> {
                    try (var stream = process.getOutputStream()) {
                        stream.write(input.getBytes(UTF_8));
                    }
                    return null;
                });
                if (!process.waitFor(limit.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new TimeoutException();
                }
                writer.get(1, TimeUnit.SECONDS);
                byte[] bytes = output.get(1, TimeUnit.SECONDS);
                if (bytes.length > MAX_OUTPUT) {
                    throw new IllegalStateException("Ответ CLI слишком большой.");
                }
                return new Result(process.exitValue(), new String(bytes, UTF_8));
            } finally {
                if (process.isAlive()) {
                    try {
                        process.descendants().forEach(ProcessHandle::destroyForcibly);
                    } catch (RuntimeException ignored) {
                        // macOS may deny process enumeration even for our own child.
                    } finally {
                        process.destroyForcibly();
                    }
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Запрос к CLI отменён.");
        } catch (TimeoutException e) {
            throw new IllegalStateException("Истекло время ожидания CLI.");
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось запустить CLI. Проверьте путь к CLI и проекту.");
        } catch (ExecutionException e) {
            // CLI output can include account information. Never forward it to the caller or logs.
            throw new IllegalStateException("Не удалось прочитать ответ CLI.");
        }
    }
}
