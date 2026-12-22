package com.tabletennis.app.domain.group;
import com.tabletennis.app.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class GroupRankingIntegrationTest extends ApiIntegrationTest {
    @Test void finalizationBlocksScoresAndRequiresReasonToUnlock() throws Exception {
        var a=user("RankA"); var b=user("RankB"); var t=tournament(); register(t,a); register(t,b);
        var c=competition(t,true); int cid=c.path("competitionId").asInt();
        int gid=created("/api/v1/competitions/"+cid+"/groups",Map.of("groupName","A")).path("groupId").asInt();
        for(var u:List.of(a,b)) created("/api/v1/groups/"+gid+"/participants",Map.of("userId",u.getUserId()));
        var m=created("/api/v1/matches",Map.of("competitionId",cid,"groupId",gid,"matchRound",0,"participants",List.of(
            Map.of("userId",a.getUserId(),"side","SIDE_A","participantOrder",1),Map.of("userId",b.getUserId(),"side","SIDE_B","participantOrder",1))));
        String gp="/api/v1/groups/"+gid, mp="/api/v1/matches/"+m.path("matchId").asInt();
        mvc.perform(post(gp+"/finalize").with(admin())).andExpect(status().isConflict());
        mvc.perform(get(gp+"/ranking")).andExpect(jsonPath("$.data[0].isTied").value(true));
        var completed=created(mp+"/sets",winningSets()); int set=completed.path("sets").get(0).path("setId").asInt();
        mvc.perform(post(gp+"/ranking/recalculate").with(admin())).andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].userId").value(a.getUserId())).andExpect(jsonPath("$.data[0].isTied").value(false));
        mvc.perform(post(gp+"/finalize").with(member(a.getUserId()))).andExpect(status().isForbidden());
        mvc.perform(post(gp+"/finalize").with(admin())).andExpect(status().isOk());
        var score=Map.of("setNumber",1,"sideAPoint",11,"sideBPoint",7,"reason","Score correction");
        mvc.perform(body(put(mp+"/sets/"+set).with(admin()),score)).andExpect(status().isConflict());
        mvc.perform(delete(mp).with(admin())).andExpect(status().isConflict());
        mvc.perform(post(gp+"/ranking/recalculate").with(admin())).andExpect(status().isConflict());
        mvc.perform(body(post(gp+"/unfinalize").with(admin()),Map.of("reason"," "))).andExpect(status().isBadRequest());
        mvc.perform(body(post(gp+"/unfinalize").with(admin()),Map.of("reason","Correction"))).andExpect(status().isOk());
        mvc.perform(body(put(mp+"/sets/"+set).with(admin()),score)).andExpect(status().isOk());
    }
    private record Fixture(int cid,int gid,List<com.tabletennis.app.domain.user.User> players) {}
    private Fixture fixture(int count) throws Exception {
        var t=tournament(); var list=new ArrayList<com.tabletennis.app.domain.user.User>();
        for(int i=0;i<count;i++) { var u=user("Tie"+i); register(t,u); list.add(u); }
        int cid=competition(t,true).path("competitionId").asInt();
        int gid=created("/api/v1/competitions/"+cid+"/groups",Map.of("groupName","Ties")).path("groupId").asInt();
        for(var u:list) created("/api/v1/groups/"+gid+"/participants",Map.of("userId",u.getUserId()));
        return new Fixture(cid,gid,list);
    }
    private void win(Fixture f,int winner,int loser,int lostSets,int losingPoints) throws Exception {
        var m=created("/api/v1/matches",Map.of("competitionId",f.cid(),"groupId",f.gid(),"matchRound",0,"participants",List.of(
            Map.of("userId",f.players().get(winner).getUserId(),"side","SIDE_A","participantOrder",1),Map.of("userId",f.players().get(loser).getUserId(),"side","SIDE_B","participantOrder",1))));
        var sets=new ArrayList<Map<String,Integer>>(); int number=1;
        for(int i=0;i<lostSets;i++) sets.add(Map.of("setNumber",number++,"sideAPoint",8,"sideBPoint",11));
        for(int i=0;i<3;i++) sets.add(Map.of("setNumber",number++,"sideAPoint",11,"sideBPoint",losingPoints));
        created("/api/v1/matches/"+m.path("matchId").asInt()+"/sets",Map.of("sets",sets));
    }
    @Test void threeWayTieRequiresCompleteUniqueManualOrderAndNote() throws Exception {
        var f=fixture(3); win(f,0,1,0,8); win(f,1,2,0,8); win(f,2,0,0,8); String path="/api/v1/groups/"+f.gid();
        mvc.perform(get(path+"/ranking")).andExpect(jsonPath("$.data[0].isTied").value(true)).andExpect(jsonPath("$.data[2].rank").value(1));
        mvc.perform(post(path+"/finalize").with(admin())).andExpect(status().isBadRequest());
        var order=List.of(Map.of("userId",f.players().get(0).getUserId(),"rank",3),Map.of("userId",f.players().get(1).getUserId(),"rank",1),Map.of("userId",f.players().get(2).getUserId(),"rank",2));
        mvc.perform(body(post(path+"/finalize").with(admin()),Map.of("manualOrder",order))).andExpect(status().isBadRequest());
        mvc.perform(body(post(path+"/finalize").with(admin()),Map.of("manualOrder",order.subList(0,2),"tieBreakNote","Review"))).andExpect(status().isBadRequest());
        mvc.perform(body(post(path+"/finalize").with(admin()),Map.of("manualOrder",order,"tieBreakNote","Reviewed tied results"))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].userId").value(f.players().get(1).getUserId())).andExpect(jsonPath("$.data[0].rank").value(1));
        mvc.perform(get(path+"/participants?sort=groupRank,asc")).andExpect(jsonPath("$.data[0].details.groupRank").value(1));
    }
    @Test void headToHeadPrecedesSetDifference() throws Exception {
        var f=fixture(3); win(f,0,1,2,9); win(f,1,2,0,0);
        mvc.perform(get("/api/v1/groups/"+f.gid()+"/ranking")).andExpect(jsonPath("$.data[0].userId").value(f.players().get(0).getUserId()))
            .andExpect(jsonPath("$.data[0].headToHead").value(1)).andExpect(jsonPath("$.data[1].setDifference").value(2));
    }
    @Test void setDifferenceThenPointDifferenceBreakMiniLeagueTies() throws Exception {
        var f=fixture(3); win(f,0,1,0,8); win(f,1,2,1,8); win(f,2,0,2,8);
        mvc.perform(get("/api/v1/groups/"+f.gid()+"/ranking")).andExpect(jsonPath("$.data[0].userId").value(f.players().get(0).getUserId()))
            .andExpect(jsonPath("$.data[0].setDifference").value(2)).andExpect(jsonPath("$.data[0].isTied").value(false));
        var points=fixture(3); win(points,0,1,0,0); win(points,1,2,0,8); win(points,2,0,0,9);
        mvc.perform(get("/api/v1/groups/"+points.gid()+"/ranking")).andExpect(jsonPath("$.data[0].userId").value(points.players().get(0).getUserId()))
            .andExpect(jsonPath("$.data[0].setDifference").value(0)).andExpect(jsonPath("$.data[0].pointDifference").value(27));
    }}