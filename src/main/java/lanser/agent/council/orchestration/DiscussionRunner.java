package lanser.agent.council.orchestration;

import jakarta.annotation.PreDestroy;
import lanser.agent.council.agent.AgentProvider;
import lanser.agent.council.agent.AgentType;
import lanser.agent.council.discussion.CouncilApi.DiscussionView;
import lanser.agent.council.project.ProjectPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static lanser.agent.council.enums.DiscussionStatus.IN_PROGRESS;
import static lanser.agent.council.orchestration.RoundStore.Reply;

@Service
public class DiscussionRunner {
    private static final Logger log = LoggerFactory.getLogger(DiscussionRunner.class);
    private final Map<AgentType, AgentProvider> providers = new EnumMap<>(AgentType.class);
    private final Map<Long, Thread> active = new HashMap<>();
    private final Semaphore slots = new Semaphore(4, true);
    private final RoundStore store;
    private final ProjectPaths paths;

    public DiscussionRunner(List<AgentProvider> providers, RoundStore store, ProjectPaths paths) {
        providers.forEach(p -> this.providers.put(p.type(), p));
        this.store = store;
        this.paths = paths;
    }

    public synchronized DiscussionView start(long owner, long id, boolean resume) {
        var view = store.begin(owner, id, resume, active.size() >= 2);
        var thread = Thread.ofVirtual().name("discussion-" + id).unstarted(() -> run(owner, view));
        active.put(id, thread);
        thread.start();
        return view;
    }

    public synchronized DiscussionView stop(long owner, long id, boolean cancel) {
        var view = store.stop(owner, id, cancel);
        var worker = active.remove(id);
        if (worker != null) worker.interrupt();
        return view;
    }

    private void run(long owner, DiscussionView view) {
        long id = view.id();
        try {
            while (view.status() == IN_PROGRESS && !Thread.currentThread().isInterrupted()) {
                var round = store.snapshot(owner, id, view.version());
                if (round == null) break;
                var replies = ask(round);
                if (Thread.currentThread().isInterrupted()) break;
                view = store.finish(owner, id, round, replies);
                if (view.version() != round.version() + 1) break;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException | ExecutionException e) {
            log.error("Discussion {} failed in round {} ({})", id, view.roundNumber(), e.getClass().getSimpleName());
            store.fail(owner, id, view.version());
        } finally {
            synchronized (this) {
                active.remove(id, Thread.currentThread());
            }
        }
    }

    private Map<AgentType, Reply> ask(Round round) throws InterruptedException, ExecutionException {
        var directory = paths.resolve(round.directory());
        var replies = new EnumMap<AgentType, Reply>(AgentType.class);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var jobs = new EnumMap<AgentType, Future<Reply>>(AgentType.class);
            for (var agent : round.agents()) {
                jobs.put(agent, pool.submit(() -> {
                    slots.acquire();
                    try {
                        var answer = providers.get(agent).execute(directory, round.prompt(agent));
                        if (answer.isBlank() || answer.length() > 48000) {
                            return new Reply("Ответ пуст или слишком велик.", false);
                        }
                        return new Reply(answer, true);
                    } catch (IllegalStateException e) {
                        return new Reply(e.getMessage(), false);
                    } finally {
                        slots.release();
                    }
                }));
            }
            try {
                for (var job : jobs.entrySet()) replies.put(job.getKey(), job.getValue().get());
            } finally {
                jobs.values().forEach(job -> job.cancel(true));
            }
        }
        return replies;
    }

    @PreDestroy
    synchronized void shutdown() {
        active.values().forEach(Thread::interrupt);
    }
}
