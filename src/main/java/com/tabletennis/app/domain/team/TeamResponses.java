package com.tabletennis.app.domain.team;
import java.time.LocalDate;
import java.util.List;
public class TeamResponses {
 public record Detail(Integer teamId,String teamName,TeamType teamType,Integer captainId,
                      String logoImage,String description,LocalDate createdAt,List<TeamMember> members) {}
 public record Registration(Integer registrationId,Integer tournamentYear,Integer tournamentId,Integer teamId,
                            RegistrationStatus status,LocalDate appliedAt,LocalDate reviewedAt,String notes,List<TeamRoster> roster) {}
}
