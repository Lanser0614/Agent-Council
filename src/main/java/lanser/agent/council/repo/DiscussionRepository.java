package lanser.agent.council.repo;

import jakarta.persistence.LockModeType;
import lanser.agent.council.entity.Discussion;
import lanser.agent.council.enums.DiscussionStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import java.util.List;
import java.util.Optional;

public interface DiscussionRepository extends JpaRepository<Discussion, Long> {
    Optional<Discussion> findByIdAndProjectOwnerId(Long id, Long ownerId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Discussion> findLockedByIdAndProjectOwnerId(Long id, Long ownerId);
    Page<Discussion> findByProjectOwnerIdOrderByIdDesc(Long ownerId, Pageable pageable);
    Page<Discussion> findByProjectIdAndProjectOwnerIdOrderByIdDesc(Long projectId, Long ownerId, Pageable pageable);
    List<Discussion> findByStatus(DiscussionStatus status);
}
