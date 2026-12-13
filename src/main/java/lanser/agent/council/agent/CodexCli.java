package lanser.agent.council.agent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

@Component
@Profile("!test")
public class CodexCli implements AgentProvider {
    private final String executable;
    private final Duration timeout;

    public CodexCli(@Value("${council.codex.executable:codex}") String executable,
                    @Value("${council.codex.timeout:PT3M}") Duration timeout) {
        this.executable = executable;
        this.timeout = timeout;
    }

    @Override
    public AgentType type() { return AgentType.CODEX; }

    @Override
    public String check(Path directory) {
        var status = CliProcess.run(directory, List.of(executable, "login", "status"),
                "", Duration.ofSeconds(10), true);
        if (status.exitCode() != 0 || status.text().lines().noneMatch("Logged in using ChatGPT"::equals)) {
            throw new IllegalStateException("Codex не подтвердил вход через ChatGPT. Выполните codex login.");
        }
        return "Вход через ChatGPT подтверждён";
    }

    @Override
    public String execute(Path directory, String prompt) {
        check(directory);
        var result = CliProcess.run(directory, List.of(executable, "exec", "--ignore-user-config",
                "--ephemeral", "--sandbox", "read-only", "-c", "forced_login_method=\"chatgpt\"",
                "--color", "never", "-"), prompt, timeout, false);
        if (result.exitCode() != 0 || result.text().isBlank()) {
            throw new IllegalStateException("Codex не вернул ответ. Проверьте вход и лимиты подписки.");
        }
        return result.text().strip();
    }
}
