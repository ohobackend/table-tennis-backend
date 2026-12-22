package com.tabletennis.app.domain.tournament;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TournamentRuleRepository extends JpaRepository<TournamentRule, TournamentId> {
}
