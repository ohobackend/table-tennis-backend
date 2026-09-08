package com.tabletennis.app.domain.team;
import org.springframework.data.jpa.repository.*;
import java.util.List;
public interface TournamentTeamRegistrationRepository extends JpaRepository<TournamentTeamRegistration,Integer> {
 List<TournamentTeamRegistration> findByTournamentYearAndTournamentIdOrderByRegistrationId(int year,int id);
 boolean existsByTournamentYearAndTournamentIdAndTeamId(int year,int id,int teamId);
 boolean existsByTeamId(int teamId);
 long countByTournamentYearAndTournamentIdAndStatusNot(int year,int id,RegistrationStatus status);
}
