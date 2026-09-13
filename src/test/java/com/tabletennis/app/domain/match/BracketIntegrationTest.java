package com.tabletennis.app.domain.match;
import com.tabletennis.app.ApiIntegrationTest;
import com.tabletennis.app.common.util.*;
import com.tabletennis.app.domain.user.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

class BracketIntegrationTest extends ApiIntegrationTest {
    @Autowired MatchRepository matchRepository;
    @Autowired MatchAdvancementService advancement;
    private com.fasterxml.jackson.databind.JsonNode stage(com.fasterxml.jackson.databind.JsonNode t) throws Exception {
        return created(tournamentPath(t)+"/competitions",Map.of("competitionName","Knockout","competitionType","SINGLE_ELIMINATION",
            "matchFormat","SINGLES","competitionOrder",1,"hasGroups","N","status","SCHEDULED"));
    }
    @Test void bothSemifinalWinnersAdvanceToFinalAndRepeatedCompletionIsIdempotent() throws Exception {
        var t=tournament(); var a=user("SemiA"); var b=user("SemiB"); var c=user("SemiC"); var d=user("SemiD");
        for(var u:List.of(a,b,c,d)) register(t,u);
        var competition=stage(t); String cp="/api/v1/competitions/"+competition.path("competitionId").asInt();
        var tree=created(cp+"/bracket/generate",Map.of("seeds",List.of(List.of(a.getUserId()),List.of(b.getUserId()),List.of(c.getUserId()),List.of(d.getUserId()))));
        var semis=tree.get(0).path("matches"); int finalId=tree.get(1).path("matches").get(0).path("matchId").asInt();
        int first=semis.get(0).path("matchId").asInt(), second=semis.get(1).path("matchId").asInt();
        created("/api/v1/matches/"+first+"/sets",winningSets());
        created("/api/v1/matches/"+second+"/sets",winningSets());
        mvc.perform(get("/api/v1/matches/"+finalId)).andExpect(jsonPath("$.data.participants.length()").value(2))
            .andExpect(jsonPath("$.data.participants[0].userId").value(a.getUserId()))
            .andExpect(jsonPath("$.data.participants[1].userId").value(b.getUserId()));
        mvc.perform(post("/api/v1/matches/"+first+"/finalize").with(admin())).andExpect(status().isOk());
        mvc.perform(get("/api/v1/matches/"+finalId)).andExpect(jsonPath("$.data.participants.length()").value(2));
        mvc.perform(body(post(cp+"/bracket/generate").with(admin()),Map.of())).andExpect(status().isConflict());
        mvc.perform(get(cp+"/bracket")).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(2));
    }
    @Test void generatedByeCompletesImmediatelyAndWalkoverFillsTheOtherFinalSlot() throws Exception {
        var t=tournament(); var a=user("ByeA"); var b=user("ByeB"); var c=user("ByeC"); for(var u:List.of(a,b,c)) register(t,u);
        int cid=stage(t).path("competitionId").asInt();
        var tree=created("/api/v1/competitions/"+cid+"/bracket/generate",Map.of("seeds",List.of(List.of(a.getUserId()),List.of(b.getUserId()),List.of(c.getUserId()))));
        var bye=tree.get(0).path("matches").get(0); var semi=tree.get(0).path("matches").get(1);
        assertThat(bye.path("isBye").asText()).isEqualTo("Y"); assertThat(bye.path("status").asText()).isEqualTo("COMPLETED");
        var finalMatch=tree.get(1).path("matches").get(0); int finalId=finalMatch.path("matchId").asInt();
        assertThat(finalMatch.path("participants").get(0).path("userId").asInt()).isEqualTo(a.getUserId());
        mvc.perform(body(post("/api/v1/matches/"+finalId+"/sets").with(admin()),winningSets())).andExpect(status().isConflict());
        String path="/api/v1/matches/"+semi.path("matchId").asInt()+"/walkover";
        mvc.perform(body(post(path).with(member(b.getUserId())),Map.of("winnerSide","SIDE_B","reason","WO"))).andExpect(status().isForbidden());
        mvc.perform(body(post(path).with(admin()),Map.of("winnerSide","DRAW","reason","WO"))).andExpect(status().isBadRequest());
        mvc.perform(body(post(path).with(admin()),Map.of("winnerSide","SIDE_B","reason","BAD"))).andExpect(status().isBadRequest());
        mvc.perform(body(post(path).with(admin()),Map.of("winnerSide","SIDE_B","reason","WO"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("WALKOVER"));
        mvc.perform(get("/api/v1/matches/"+finalId)).andExpect(jsonPath("$.data.participants[1].userId").value(c.getUserId()));
        mvc.perform(body(post(path).with(admin()),Map.of("winnerSide","SIDE_A","reason","RET"))).andExpect(status().isConflict());
    }
    private Match empty(int cid,boolean bye) {
        Match m=new Match(); m.setCompetitionId(cid); m.setMatchRound(1); m.setStatus(Status.SCHEDULED); m.setIsBye(bye?"Y":"N");
        m.setSideASets(0); m.setSideBSets(0); m.setTotalSets(0); return matchRepository.saveAndFlush(m);
    }
    @Test void byeAdvancementCascadesAndPreservesManuallyOccupiedSlots() throws Exception {
        var t=tournament(); var a=user("CascadeA"); var b=user("ManualB"); register(t,a); register(t,b); int cid=stage(t).path("competitionId").asInt();
        var last=empty(cid,false); var middle=empty(cid,true); var first=empty(cid,true);
        first.setNextMatchId(middle.getMatchId()); first.setNextMatchSlot(Side.SIDE_A);
        middle.setNextMatchId(last.getMatchId()); middle.setNextMatchSlot(Side.SIDE_A);
        advancement.addPlayer(first.getMatchId(),a.getUserId(),Side.SIDE_A,1);
        advancement.completeBye(first); advancement.advance(first);
        assertThat(middle.getStatus()).isEqualTo(Status.COMPLETED);
        assertThat(advancement.lineup(last.getMatchId())).extracting(MatchParticipant::getUserId).containsExactly(a.getUserId());
        var manual=empty(cid,false); advancement.addPlayer(manual.getMatchId(),b.getUserId(),Side.SIDE_A,1);
        middle.setNextMatchId(manual.getMatchId()); matchRepository.flush(); advancement.advance(middle);
        assertThat(advancement.lineup(manual.getMatchId())).extracting(MatchParticipant::getUserId).containsExactly(b.getUserId());
    }
}