package lanser.agent.council;

import lanser.agent.council.agent.AgentProvider;
import lanser.agent.council.agent.AgentType;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@TestConfiguration
class FakeAgents {
    @Bean FakeAgent claude() { return new FakeAgent(AgentType.CLAUDE); }
    @Bean FakeAgent codex() { return new FakeAgent(AgentType.CODEX); }

    volatile Set<AgentType> failing = Set.of();
    volatile CountDownLatch entered;
    volatile CountDownLatch release;
    volatile boolean object;
    volatile boolean slowClaude;
    final java.util.concurrent.ConcurrentLinkedQueue<String> prompts = new java.util.concurrent.ConcurrentLinkedQueue<>();
    final AtomicInteger calls = new AtomicInteger();

    void reset() {
        prompts.clear();
        calls.set(0);
        failing = Set.of();
        object = false;
        slowClaude = false;
        entered = null;
        release = null;
    }

    class FakeAgent implements AgentProvider {
        private final AgentType type;

        FakeAgent(AgentType type) { this.type = type; }

        public AgentType type() { return type; }

        public String check(Path directory) { return "OK"; }

        public String execute(Path directory, String prompt) {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new AssertionError("CLI inside a transaction");
            }
            prompts.add(prompt);
            calls.incrementAndGet();
            var latch = release;
            if (latch != null && (!slowClaude || type == AgentType.CLAUDE)) {
                entered.countDown();
                try {
                    latch.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    return "late result";
                }
            }
            if (failing.contains(type)) throw new IllegalStateException("limit");
            if (prompt.contains("Голосовая встреча.")) {
                if (type == AgentType.CLAUDE && !prompt.contains("CODEX: Предложение Codex"))
                    throw new AssertionError("Missing first speaker");
                return type == AgentType.CODEX ? "Предложение Codex" : "Вывод Claude";
            }
            if (prompt.contains("Раунд 3.")) {
                if (!prompt.contains("Общее предложение:\nCODEX review")) throw new AssertionError(prompt);
                var vote = """
                        {"position":"AGREE","proposalVersion":1,"summary":"PostgreSQL","objections":%s,"risks":[]}
                        """.formatted(object && type == AgentType.CLAUDE ? "[\"blocking\"]" : "[]");
                return type == AgentType.CLAUDE ? "```json\n" + vote + "```" : vote;
            }
            if (prompt.contains("Раунд 2.")) {
                if (!prompt.contains("CLAUDE initial") || !prompt.contains("CODEX initial")) throw new AssertionError(prompt);
                return type + " review";
            }
            if (slowClaude && (prompt.contains("CODEX initial") || prompt.contains("CLAUDE initial"))) {
                throw new AssertionError("First-round answers must stay independent");
            }
            return type + " initial";
        }
    }
}
