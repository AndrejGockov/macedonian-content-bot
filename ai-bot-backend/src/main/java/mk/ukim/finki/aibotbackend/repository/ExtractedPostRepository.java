package mk.ukim.finki.aibotbackend.repository;

import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import mk.ukim.finki.aibotbackend.model.domain.ExtractedPost;
import mk.ukim.finki.aibotbackend.model.dto.PostFilterDto;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

@Repository
public interface ExtractedPostRepository
        extends JpaRepository<ExtractedPost, Long>, JpaSpecificationExecutor<ExtractedPost> {

    static Specification<ExtractedPost> withFilter(PostFilterDto filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (filter.sessionId() != null) {
                predicates.add(cb.equal(root.get("session").get("id"), filter.sessionId()));
            }
            if (filter.socialNetwork() != null) {
                predicates.add(cb.equal(root.get("session").get("socialNetwork"), filter.socialNetwork()));
            }
            if (filter.minMacedonianConfidence() != null) {
                predicates.add(cb.greaterThanOrEqualTo(
                        root.get("macedonianConfidence"), filter.minMacedonianConfidence()));
            }
            if (filter.donated() != null) {
                predicates.add(filter.donated()
                        ? cb.isNotNull(root.get("donationBatch"))
                        : cb.isNull(root.get("donationBatch")));
            }
            if (filter.search() != null && !filter.search().isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("content")), "%" + filter.search().toLowerCase() + "%"));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}