package lanser.agent.council.repo;

import lanser.agent.council.entity.Message;
import lanser.agent.council.enums.MessageAuthorType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MessageRepository extends JpaRepository<Message, Long> {
    Page<Message> findByDiscussionIdOrderByIdAsc(Long discussionId, Pageable pageable);
    List<Message> findTop20ByDiscussionIdAndAuthorTypeNotOrderByIdDesc(Long discussionId, MessageAuthorType type);
    List<Message> findByDiscussionIdAndCycleAndRoundNumberAndAuthorType(
            long id, int cycle, int roundNumber, MessageAuthorType type);
    boolean existsByDiscussionIdAndAuthorType(Long discussionId, MessageAuthorType type);
}
