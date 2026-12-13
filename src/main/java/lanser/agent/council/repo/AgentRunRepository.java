package lanser.agent.council.repo;

import lanser.agent.council.entity.AgentRun;
import lanser.agent.council.entity.Discussion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AgentRunRepository extends JpaRepository<AgentRun, Long> {
    List<AgentRun> findByDiscussionIdAndCycle(long id, int cycle);
    List<AgentRun> findByDiscussionIdAndCycleAndRoundNumber(long id, int cycle, int roundNumber);

    default List<AgentRun> current(Discussion d) {
        return findByDiscussionIdAndCycleAndRoundNumber(d.getId(), d.getCycle(), d.getRoundNumber());
    }
}
