package lanser.agent.council.controller;

import lanser.agent.council.agent.AgentProvider;
import lanser.agent.council.agent.AgentType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

@RestController
class AgentController {
    record Status(AgentType agent, boolean ready, String detail) {}

    private final List<AgentProvider> providers;
    private List<Status> cached;
    private Instant expires = Instant.MIN;

    AgentController(List<AgentProvider> providers) {
        this.providers = providers;
    }

    // Shared local CLI credentials. Bound the frequency of subprocesses across tabs.
    @GetMapping("/api/v1/agents/status")
    synchronized List<Status> status() {
        if (Instant.now().isAfter(expires)) {
            cached = providers.stream().map(provider -> {
                try {
                    return new Status(provider.type(), true, provider.check(Path.of(".")));
                } catch (IllegalStateException ex) {
                    return new Status(provider.type(), false, ex.getMessage());
                }
            }).toList();
            expires = Instant.now().plusSeconds(5);
        }
        return cached;
    }
}
