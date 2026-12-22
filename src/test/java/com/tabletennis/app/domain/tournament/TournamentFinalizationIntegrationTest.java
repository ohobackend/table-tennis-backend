package com.tabletennis.app.domain.tournament;
import com.tabletennis.app.ApiIntegrationTest;
import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.*;
import org.junit.jupiter.api.extension.ExtendWith;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(OutputCaptureExtension.class)
class TournamentFinalizationIntegrationTest extends ApiIntegrationTest {
    @Autowired CompetitionRepository competitions;
    @Test void finalizedTournamentBlocksAllResultMutationsAndAuditsUnlock(CapturedOutput output) throws Exception {
        var a=user("LockA"); var b=user("LockB"); var t=tournament(); register(t,a); register(t,b);
        String tp=tournamentPath(t); var c=competition(t,true); int cid=c.path("competitionId").asInt();
        int gid=created("/api/v1/competitions/"+cid+"/groups",Map.of("groupName","A")).path("groupId").asInt(); String gp="/api/v1/groups/"+gid;
        for(var u:List.of(a,b)) created(gp+"/participants",Map.of("userId",u.getUserId()));
        var request=Map.of("competitionId",cid,"groupId",gid,"matchRound",0,"participants",List.of(Map.of("userId",a.getUserId(),"side","SIDE_A","participantOrder",1),Map.of("userId",b.getUserId(),"side","SIDE_B","participantOrder",1)));
        var game=created("/api/v1/matches",request); String mp="/api/v1/matches/"+game.path("matchId").asInt();
        mvc.perform(post(tp+"/finalize").with(admin())).andExpect(status().isConflict());
        var scored=created(mp+"/sets",winningSets()); int setId=scored.path("sets").get(0).path("setId").asInt();
        competitions.findById(cid).orElseThrow().setStatus(Status.COMPLETED); competitions.flush();
        mvc.perform(post(tp+"/finalize").with(member(a.getUserId()))).andExpect(status().isForbidden());
        mvc.perform(post(tp+"/finalize").with(admin())).andExpect(status().isOk()).andExpect(jsonPath("$.data.isFinalized").value("Y"));
        mvc.perform(get(tp+"/final-report")).andExpect(status().isOk()).andExpect(jsonPath("$.data.completedMatches").value(1))
            .andExpect(jsonPath("$.data.setCount").value(3)).andExpect(jsonPath("$.data.totalPoints").value(57));
        var score=Map.of("setNumber",1,"sideAPoint",11,"sideBPoint",7,"reason","Score correction");
        mvc.perform(body(put(mp+"/sets/"+setId).with(admin()),score)).andExpect(status().isConflict());
        mvc.perform(body(post(mp+"/sets").with(admin()),winningSets())).andExpect(status().isConflict());
        mvc.perform(post(mp+"/finalize").with(admin())).andExpect(status().isConflict());
        mvc.perform(body(post(mp+"/walkover").with(admin()),Map.of("winnerSide","SIDE_A","reason","WO"))).andExpect(status().isConflict());
        mvc.perform(body(post("/api/v1/matches").with(admin()),request)).andExpect(status().isConflict());
        mvc.perform(body(put(mp).with(admin()),request)).andExpect(status().isConflict());
        mvc.perform(delete(mp).with(admin())).andExpect(status().isConflict());
        mvc.perform(body(put(gp).with(admin()),Map.of("groupName","Changed"))).andExpect(status().isConflict());
        mvc.perform(body(post("/api/v1/competitions/"+cid+"/groups").with(admin()),Map.of("groupName","B"))).andExpect(status().isConflict());
        mvc.perform(body(post("/api/v1/competitions/"+cid+"/groups/auto-assign").with(admin()),Map.of())).andExpect(status().isConflict());
        mvc.perform(body(post(gp+"/participants").with(admin()),Map.of("userId",a.getUserId()))).andExpect(status().isConflict());
        mvc.perform(body(put(gp+"/participants/"+a.getUserId()).with(admin()),Map.of("groupRank",1))).andExpect(status().isConflict());
        mvc.perform(post(gp+"/ranking/recalculate").with(admin())).andExpect(status().isConflict());
        mvc.perform(post(gp+"/finalize").with(admin())).andExpect(status().isConflict());
        mvc.perform(body(post(gp+"/unfinalize").with(admin()),Map.of("reason","Cannot bypass tournament"))).andExpect(status().isConflict());
        mvc.perform(delete(gp).with(admin())).andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/competitions/"+cid).with(admin())).andExpect(status().isConflict());
        mvc.perform(delete(tp).with(admin())).andExpect(status().isConflict());
        mvc.perform(body(post(tp+"/unfinalize").with(admin()),Map.of())).andExpect(status().isBadRequest());
        mvc.perform(body(post(tp+"/unfinalize").with(admin()),Map.of("reason","Correction approved"))).andExpect(status().isOk());
        assertThat(output.getOut()).contains("actor=999", "action=UNFINALIZE", "Correction approved");
        mvc.perform(body(put(mp+"/sets/"+setId).with(admin()),score)).andExpect(status().isOk());
        mvc.perform(get(tp)).andExpect(jsonPath("$.data.isFinalized").value("N"));
    }
    @Test void reportContainsKnockoutChampionAndTiedSemifinalPlacements() throws Exception {
        var t=tournament(); var a=user("ReportA"); var b=user("ReportB"); var c=user("ReportC"); var d=user("ReportD");
        for(var u:List.of(a,b,c,d)) register(t,u);
        var stage=created(tournamentPath(t)+"/competitions",Map.of("competitionName","Final","competitionType","SINGLE_ELIMINATION","matchFormat","SINGLES","competitionOrder",1,"hasGroups","N","status","SCHEDULED"));
        int cid=stage.path("competitionId").asInt();
        var tree=created("/api/v1/competitions/"+cid+"/bracket/generate",Map.of("seeds",List.of(List.of(a.getUserId()),List.of(b.getUserId()),List.of(c.getUserId()),List.of(d.getUserId()))));
        for(var round:tree) for(var m:round.path("matches")) created("/api/v1/matches/"+m.path("matchId").asInt()+"/sets",winningSets());
        competitions.findById(cid).orElseThrow().setStatus(Status.COMPLETED); competitions.flush();
        mvc.perform(post(tournamentPath(t)+"/finalize").with(admin())).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.champions[0]").value(a.getUserId()))
            .andExpect(jsonPath("$.data.competitions[0].standings[0].rank").value(1))
            .andExpect(jsonPath("$.data.competitions[0].standings[1].rank").value(2))
            .andExpect(jsonPath("$.data.competitions[0].standings[2].rank").value(3))
            .andExpect(jsonPath("$.data.competitions[0].standings[3].rank").value(3));
    }
}