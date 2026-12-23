package com.tabletennis.app.domain.criteria;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;

public interface EventCriteriaRepository extends JpaRepository<EventCriteria, Integer> {
    List<EventCriteria> findAllByOrderByDisplayOrderAscCriteriaIdAsc();
    List<EventCriteria> findByCategoryOrderByDisplayOrderAscCriteriaIdAsc(String category);
    // Block concurrent foreign key references until the delete transaction completes.
    @Query(value = "select * from event_criteria where criteria_id = ?1 for update", nativeQuery = true)
    Optional<EventCriteria> findForDeletion(int criteriaId);

    Optional<EventCriteria> findByName(String name);
    boolean existsByNameIgnoreCase(String name);
    boolean existsByNameIgnoreCaseAndCriteriaIdNot(String name, Integer criteriaId);
}
