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
    final AtomicInteger calls = new AtomicInteger();

    void reset() {
        calls.set(0);
        failing = Set.of();
        object = false;
        entered = null;
        release = null;
    }

    class FakeAgent implements AgentProvider {
        private final AgentType type;

        FakeAgent(AgentType type) { this.type = type; }

        public AgentType type() { return type; }

        public String execute(Path directory, String prompt) {
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new AssertionError("CLI inside a transaction");
            }
            calls.incrementAndGet();
            var latch = release;
            if (latch != null) {
                entered.countDown();
                try {
                    latch.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    return "late result";
                }
            }
            if (failing.contains(type)) throw new IllegalStateException("limit");
            if (prompt.contains("Раунд 3.")) {
                if (!prompt.contains("Общее предложение:\nCODEX review")) throw new AssertionError(prompt);
                return """
                        {"position":"AGREE","proposalVersion":1,"summary":"PostgreSQL","objections":%s,"risks":[]}
                        """.formatted(object && type == AgentType.CLAUDE ? "[\"blocking\"]" : "[]");
            }
            if (prompt.contains("Раунд 2.")) {
                if (!prompt.contains("CLAUDE initial") || !prompt.contains("CODEX initial")) throw new AssertionError(prompt);
                return type + " review";
            }
            return type + " initial";
        }
    }
}
