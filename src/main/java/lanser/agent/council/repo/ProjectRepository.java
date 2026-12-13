package lanser.agent.council.repo;

import lanser.agent.council.entity.Project;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long> {
    Page<Project> findByOwnerIdOrderByIdDesc(Long ownerId, Pageable pageable);
    Optional<Project> findByIdAndOwnerId(Long id, Long ownerId);
}
