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
import java.util.Set;

/** Uses only the local user's Claude Code login. Credentials stay with the CLI. */
@Component
@Profile("!test")
public class ClaudeCodeCli implements AgentProvider {
    private static final Set<String> PLANS = Set.of("pro", "max", "ultra", "team", "enterprise");
    private final ObjectMapper json;
    private final String executable;
    private final Duration timeout;

    public ClaudeCodeCli(ObjectMapper json,
                         @Value("${council.claude.executable:claude}") String executable,
                         @Value("${council.claude.timeout:PT3M}") Duration timeout) {
        this.json = json;
        this.executable = executable;
        this.timeout = timeout;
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
    public String execute(Path directory, String prompt) {
        checkSubscription(directory);
        var response = run(directory, prompt, timeout, "--print", "--output-format", "json",
                "--no-session-persistence", "--disable-slash-commands", "--permission-mode", "dontAsk",
                "--tools", "Read,Grep,Glob", "--allowedTools", "Read,Grep,Glob");
        var body = response.body();
        String answer = body.path("result").asString("");
        if (response.exitCode() != 0 || body.path("is_error").asBoolean(true)
                || !"success".equals(body.path("subtype").asString("")) || answer.isBlank()) {
            throw new IllegalStateException("Claude Code не вернул ответ. Проверьте вход и лимиты подписки.");
        }
        return answer;
    }

    private record Output(int exitCode, JsonNode body) {}

    private Output run(Path directory, String input, Duration limit, String... arguments) {
        // Keep the same settings and environment for the login check and the actual request.
        var command = new ArrayList<>(List.of(executable, "--safe-mode", "--restricted",
                "--strict-mcp-config", "--settings", "{\"forceLoginMethod\":\"claudeai\"}"));
        command.addAll(List.of(arguments));
        var result = CliProcess.run(directory, command, input, limit, false);
        try {
            return new Output(result.exitCode(), json.readTree(result.text()));
        } catch (JacksonException e) {
            throw new IllegalStateException("Не удалось прочитать ответ Claude Code.");
        }
    }
}
