package com.tabletennis.app.domain.team;
import org.springframework.data.jpa.repository.*;
public interface TeamRepository extends JpaRepository<Team,Integer>, JpaSpecificationExecutor<Team> {}
