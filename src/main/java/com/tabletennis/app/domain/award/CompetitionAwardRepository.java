package com.tabletennis.app.domain.award;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface CompetitionAwardRepository extends JpaRepository<CompetitionAward, Long> {
    List<CompetitionAward> findByCompetitionIdOrderByPlaceAscAwardIdAsc(Integer competitionId);
    void deleteByCompetitionId(Integer competitionId);
}
