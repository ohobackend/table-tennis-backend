package com.tabletennis.app.domain.setscore;

import org.springframework.data.jpa.repository.*;
import java.util.Collection;

public interface SetScoreRepository extends JpaRepository<SetScore, Integer>, JpaSpecificationExecutor<SetScore> {
    boolean existsByMatchIdIn(Collection<Integer> matchIds);
}
