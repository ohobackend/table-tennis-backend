package com.tabletennis.app.domain.criteria;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface EventCriteriaRepository extends JpaRepository<EventCriteria, Integer> {
    List<EventCriteria> findAllByOrderByDisplayOrderAsc();
    List<EventCriteria> findByCategoryOrderByDisplayOrderAsc(String category);
    Optional<EventCriteria> findByName(String name);
}
