package lanser.agent.council.agent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
@Profile("!test")
public class ClaudeCodeCli implements AgentProvider {
    public enum AuthMode { SUBSCRIPTION, API_KEY }

    private static final Set<String> PLANS = Set.of("pro", "max", "ultra", "team", "enterprise");
    private final ObjectMapper json;
    private final String executable;
    private final Duration timeout;
    private final AuthMode authMode;
    private final String apiKey;

    public ClaudeCodeCli(ObjectMapper json,
                         @Value("${council.claude.executable:claude}") String executable,
                         @Value("${council.claude.timeout:PT3M}") Duration timeout,
                         @Value("${council.claude.auth-mode:subscription}") AuthMode authMode,
                         @Value("${ANTHROPIC_API_KEY:}") String apiKey) {
        this.json = json;
        this.executable = executable;
        this.timeout = timeout;
        this.authMode = authMode;
        this.apiKey = authMode == AuthMode.API_KEY ? apiKey.strip() : "";
    }

    private void checkSubscription(Path directory) {
        var status = run(directory, "", Duration.ofSeconds(10), "auth", "status", "--json");
        var auth = status.body();
        if (status.exitCode() != 0 || !auth.path("loggedIn").isBoolean() || !auth.path("loggedIn").asBoolean()
                || !"claude.ai".equals(auth.path("authMethod").asString(""))
                || !"firstParty".equals(auth.path("apiProvider").asString(""))
                || !PLANS.contains(auth.path("subscriptionType").asString(""))
                || auth.hasNonNull("apiKeySource")) {
            throw new IllegalStateException(
                    "Claude Code не подтвердил подписку. Выполните claude auth login --claudeai");
        }
    }

    @Override
    public AgentType type() { return AgentType.CLAUDE; }

    @Override
    public String check(Path directory) {
        if (authMode == AuthMode.SUBSCRIPTION) {
            checkSubscription(directory);
            return "Вход через Claude.ai подтверждён";
        }
        requireKey();
        var version = CliProcess.run(directory, List.of(executable, "--version"), "", Duration.ofSeconds(10), false);
        if (version.exitCode() != 0) throw new IllegalStateException("Не удалось проверить Claude Code.");
        return "Ключ Anthropic задан. Доступ к API проверяется при запросе.";
    }

    private void requireKey() {
        if (apiKey.isBlank()) {
            throw new IllegalStateException("Для режима api_key задайте ANTHROPIC_API_KEY в окружении backend.");
        }
    }

    @Override
    public String execute(Path directory, String prompt) {
        if (authMode == AuthMode.SUBSCRIPTION) {
            checkSubscription(directory);
        } else {
            requireKey();
        }
        var response = run(directory, prompt, timeout, "--print", "--output-format", "json",
                "--no-session-persistence", "--disable-slash-commands", "--permission-mode", "dontAsk",
                "--tools", "Read,Grep,Glob", "--allowedTools", "Read,Grep,Glob");
        var body = response.body();
        String answer = body.path("result").asString("");
        if (response.exitCode() != 0 || body.path("is_error").asBoolean(true)
                || !"success".equals(body.path("subtype").asString("")) || answer.isBlank()) {
            throw new IllegalStateException(authMode == AuthMode.API_KEY
                    ? "Claude Code не вернул ответ. Проверьте ключ и лимиты Anthropic API."
                    : "Claude Code не вернул ответ. Проверьте вход и лимиты подписки.");
        }
        return apiKey.isEmpty() ? answer : answer.replace(apiKey, "[скрыто]");
    }

    private record Output(int exitCode, JsonNode body) {}

    private Output run(Path directory, String input, Duration limit, String... arguments) {
        var command = new ArrayList<>(List.of(executable, "--safe-mode", "--restricted",
                "--strict-mcp-config"));
        Map<String, String> environment = Map.of();
        if (authMode == AuthMode.API_KEY) {
            // Bare mode does not read the local OAuth login or keychain.
            command.add("--bare");
            environment = Map.of("ANTHROPIC_API_KEY", apiKey);
        } else {
            command.addAll(List.of("--settings", "{\"forceLoginMethod\":\"claudeai\"}"));
        }
        command.addAll(List.of(arguments));
        var result = CliProcess.run(directory, command, input, limit, false, environment);
        try {
            return new Output(result.exitCode(), json.readTree(result.text()));
        } catch (JacksonException e) {
            throw new IllegalStateException("Не удалось прочитать ответ Claude Code.");
        }
    }
}
