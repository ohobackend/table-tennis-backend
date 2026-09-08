package com.tabletennis.app.domain.team;
import org.springframework.data.jpa.repository.*;
import java.util.List;
public interface TeamMemberRepository extends JpaRepository<TeamMember,TeamMemberId> {
 List<TeamMember> findByIdTeamIdOrderByIdUserId(int teamId);
}
