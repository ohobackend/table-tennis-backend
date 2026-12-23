package com.tabletennis.app.domain.entry;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface CompetitionEntryRepository extends JpaRepository<CompetitionEntry, Long> {
    List<CompetitionEntry> findByCompetitionIdOrderByEntryNoAscEntryIdAsc(Integer competitionId);
    List<CompetitionEntry> findByGroupIdOrderByGroupOrderAscEntryNoAsc(Integer groupId);
    Optional<CompetitionEntry> findByEntryIdAndCompetitionId(Long entryId, Integer competitionId);
    long countByCompetitionId(Integer competitionId);
    long countByCompetitionIdAndAttendedTrue(Integer competitionId);
}
