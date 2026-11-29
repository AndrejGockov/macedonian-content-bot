package mk.ukim.finki.aibotbackend.repository;

import java.util.List;
import java.util.Optional;
import mk.ukim.finki.aibotbackend.model.domain.ExtractionSession;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ExtractionSessionRepository extends JpaRepository<ExtractionSession, Long> {
    @EntityGraph(attributePaths = "targets")
    @Override
    Optional<ExtractionSession> findById(Long id);

    @EntityGraph(attributePaths = "targets")
    List<ExtractionSession> findAllByOrderByIdDesc();
}
