package com.tabletennis.app.domain.competition;

import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.domain.group.Group;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.tournament.*;
import jakarta.persistence.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** All result mutations lock the tournament before competition, group and match rows. */
@Component @RequiredArgsConstructor
public class CompetitionGuard {
    private final EntityManager em;
    public Competition lock(int id) {
        em.flush();
        Competition c=em.find(Competition.class,id);
        if(c==null) throw new ApiException(ErrorCode.NOT_FOUND);
        Tournament t=em.find(Tournament.class,new TournamentId(c.getTournamentYear(),c.getTournamentId()),LockModeType.PESSIMISTIC_WRITE);
        em.refresh(t);
        if("Y".equals(t.getIsFinalized())) throw new ApiException(ErrorCode.CONFLICT,"Tournament is finalized.");
        em.refresh(c,LockModeType.PESSIMISTIC_WRITE);
        return c;
    }
    public Group group(int id) {
        Group g=em.find(Group.class,id);
        if(g==null) throw new ApiException(ErrorCode.NOT_FOUND);
        lock(g.getCompetitionId()); em.refresh(g,LockModeType.PESSIMISTIC_WRITE);
        if("Y".equals(g.getIsFinalized())) throw new ApiException(ErrorCode.CONFLICT,"Group is finalized.");
        return g;
    }
    public void match(Match m) {
        lock(m.getCompetitionId());
        if(m.getGroupId()!=null) group(m.getGroupId());
    }
}
