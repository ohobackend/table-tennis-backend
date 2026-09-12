package com.tabletennis.app.domain.team;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;

public interface TeamJoinRequestRepository extends JpaRepository<TeamJoinRequest,Integer> {
    boolean existsByTeamIdAndUserIdAndStatus(int teamId,int userId,RegistrationStatus status);
    Optional<TeamJoinRequest> findByRequestIdAndTeamId(int requestId,int teamId);
    List<TeamJoinRequest> findByTeamIdOrderByRequestIdDesc(int teamId);
    List<TeamJoinRequest> findByTeamIdAndStatusOrderByRequestIdDesc(int teamId,RegistrationStatus status);
}
