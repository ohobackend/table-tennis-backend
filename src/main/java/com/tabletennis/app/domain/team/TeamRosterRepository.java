package com.tabletennis.app.domain.team;
import org.springframework.data.jpa.repository.*;
import java.util.List;
public interface TeamRosterRepository extends JpaRepository<TeamRoster,Integer> {
 List<TeamRoster> findByRegistrationIdOrderByRosterId(int registrationId);
 @Query("""
 select r.registrationId from TeamRoster r, TournamentTeamRegistration t
 where r.registrationId=t.registrationId and t.tournamentYear=:year and t.tournamentId=:id
 and r.userId=:userId and t.status=com.tabletennis.app.domain.team.RegistrationStatus.APPROVED
 """)
 List<Integer> approvedRegistrations(int year,int id,int userId);
 @Query("""
 select count(r) from TeamRoster r, TournamentTeamRegistration t
 where r.registrationId=t.registrationId and t.tournamentYear=:year and t.tournamentId=:id
 and r.userId in :userIds and t.status<>com.tabletennis.app.domain.team.RegistrationStatus.REJECTED
 and t.registrationId<>:excluded
 """)
 long countActivePlayers(int year,int id,List<Integer> userIds,int excluded);
}
