package lanser.agent.council.decision;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

interface DecisionRepository extends JpaRepository<Decision, Long> {
    List<Decision> findByDiscussionIdOrderByCycleAsc(long discussionId);
}
