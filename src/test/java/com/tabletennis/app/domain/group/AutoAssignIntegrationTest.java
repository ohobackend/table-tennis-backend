package com.tabletennis.app.domain.group;
import com.tabletennis.app.ApiIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.tabletennis.app.domain.user.User;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

class AutoAssignIntegrationTest extends ApiIntegrationTest {
    private String path(JsonNode c) { return "/api/v1/competitions/"+c.get("competitionId").asInt()+"/groups/auto-assign"; }
    private List<Integer> ids(JsonNode node) {
        List<Integer> result=new ArrayList<>(); node.forEach(v->result.add(v.asInt())); return result;
    }
    @Test void seedsInSnakeOrderAndAllowsReassignmentAfterGroupDeletion() throws Exception {
        List<User> players=new ArrayList<>();
        for(int i=0;i<8;i++) players.add(user("Seed"+i));
        for(int i=0;i<4;i++) created("/api/v1/matches/"+match(players.get(i+4),players.get(i)).get("matchId").asInt()+"/sets",winningSets());
        var t=tournament(); for(var u:players) register(t,u);
        var c=competition(t,true);
        var assigned=created(path(c),Map.of("groupCount",4,"seedByRanking",true));
        for(int i=0;i<4;i++) {
            assertThat(ids(assigned.get(i).get("userIds"))).containsExactly(players.get(i+4).getUserId(),players.get(3-i).getUserId());
            mvc.perform(get("/api/v1/groups/"+assigned.get(i).get("groupId").asInt()+"/participants"))
                .andExpect(jsonPath("$.meta.total").value(2));
        }
        mvc.perform(body(post(path(c)).with(admin()),Map.of("groupCount",4,"seedByRanking",true))).andExpect(status().isConflict());
        for(var g:assigned) mvc.perform(delete("/api/v1/groups/"+g.get("groupId").asInt()).with(admin())).andExpect(status().isOk());
        assertThat(created(path(c),Map.of("groupCount",4,"seedByRanking",true)).size()).isEqualTo(4);
    }
    @Test void randomAssignmentDerivesGroupCountAndIncludesEachEntrantExactlyOnce() throws Exception {
        var t=tournament(); List<Integer> expected=new ArrayList<>();
        for(int i=0;i<7;i++) { var u=user("Random"+i); register(t,u); expected.add(u.getUserId()); }
        var other=tournament(); register(other,user("OtherTournament"));
        var c=competition(t,true); var assigned=created(path(c),Map.of("seedByRanking",false));
        assertThat(assigned.size()).isEqualTo(2);
        List<Integer> actual=new ArrayList<>();
        for(var g:assigned) { var users=ids(g.get("userIds")); assertThat(users.size()).isBetween(3,4); actual.addAll(users); }
        assertThat(actual).containsExactlyInAnyOrderElementsOf(expected);
    }
    @Test void validationAndPermissionsLeaveNoPartialGroups() throws Exception {
        var t=tournament(); var c=competition(t,true); String path=path(c);
        mvc.perform(body(post(path),Map.of("groupCount",1))).andExpect(status().isUnauthorized());
        var u=user("UnauthorizedSeed");
        mvc.perform(body(post(path).with(member(u.getUserId())),Map.of("groupCount",1))).andExpect(status().isForbidden());
        mvc.perform(body(post(path).with(admin()),Map.of("groupCount",1))).andExpect(status().isConflict());
        for(int n:List.of(0,-1,1001))
            mvc.perform(body(post(path).with(admin()),Map.of("groupCount",n))).andExpect(status().isBadRequest());
        for(int i=0;i<5;i++) register(t,user("CapacitySeed"+i));
        mvc.perform(body(post(path).with(admin()),Map.of("groupCount",1))).andExpect(status().isConflict());
        mvc.perform(body(post(path).with(admin()),Map.of("groupCount",6))).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/competitions/"+c.get("competitionId").asInt()+"/groups")).andExpect(jsonPath("$.meta.total").value(0));
        var without=competition(t,false);
        mvc.perform(body(post(path(without)).with(admin()),Map.of("groupCount",2))).andExpect(status().isConflict());
        mvc.perform(body(post("/api/v1/competitions/2147483647/groups/auto-assign").with(admin()),Map.of("groupCount",2))).andExpect(status().isNotFound());
        created("/api/v1/competitions/"+c.get("competitionId").asInt()+"/groups",Map.of("groupName","Manual"));
        mvc.perform(body(post(path).with(admin()),Map.of("groupCount",2))).andExpect(status().isConflict());
        var ended=created(tournamentPath(t)+"/competitions",Map.of("competitionName","Ended","competitionType","GROUP_STAGE","matchFormat","SINGLES",
            "competitionOrder",3,"hasGroups","Y","playersPerGroup",4,"status","COMPLETED"));
        mvc.perform(body(post(path(ended)).with(admin()),Map.of("groupCount",2))).andExpect(status().isConflict());
    }
    @Test void unrankedPlayersUseStableUserIdOrderAndMatchPreventsGroupDeletion() throws Exception {
        var a=user("NoRankA"); var b=user("NoRankB"); var t=tournament(); register(t,b); register(t,a);
        var c=competition(t,true); var assigned=created(path(c),Map.of("groupCount",1,"seedByRanking",true));
        assertThat(ids(assigned.get(0).get("userIds"))).containsExactly(a.getUserId(),b.getUserId());
        int gid=assigned.get(0).get("groupId").asInt();
        mvc.perform(delete("/api/v1/groups/"+gid).with(member(a.getUserId()))).andExpect(status().isForbidden());
        created("/api/v1/matches",Map.of("competitionId",c.get("competitionId").asInt(),"groupId",gid,"matchRound",0,"participants",List.of(
            Map.of("userId",a.getUserId(),"side","SIDE_A","participantOrder",1),Map.of("userId",b.getUserId(),"side","SIDE_B","participantOrder",1))));
        mvc.perform(delete("/api/v1/groups/"+gid).with(admin())).andExpect(status().isConflict());
    }
    private int team(User captain,User... members) throws Exception {
        var result=mvc.perform(body(post("/api/v1/teams").with(member(captain.getUserId())),Map.of("teamName",captain.getUserName(),"teamType","CLUB")))
            .andExpect(status().isCreated()).andReturn();
        int id=json.readTree(result.getResponse().getContentAsString()).path("data").path("teamId").asInt();
        for(var u:members) mvc.perform(body(post("/api/v1/teams/"+id+"/members").with(member(captain.getUserId())),Map.of("userId",u.getUserId()))).andExpect(status().isCreated());
        return id;
    }
    private int apply(JsonNode t,int team,User captain,List<Integer> roster,String status) throws Exception {
        var result=mvc.perform(body(post(tournamentPath(t)+"/teams").with(member(captain.getUserId())),Map.of("teamId",team,"rosterUserIds",roster)))
            .andExpect(status().isCreated()).andReturn();
        int id=json.readTree(result.getResponse().getContentAsString()).path("data").path("registrationId").asInt();
        if(!status.equals("PENDING")) mvc.perform(body(put(tournamentPath(t)+"/teams/"+id).with(admin()),Map.of("status",status))).andExpect(status().isOk());
        return id;
    }
    @Test void teamAssignmentKeepsApprovedSnapshotTogetherAndExcludesOtherSources() throws Exception {
        var a=user("TeamSeedA"); var b=user("TeamSeedB"); var c=user("TeamSeedC"); var d=user("TeamSeedD");
        var pending=user("PendingSeed"); var rejected=user("RejectedSeed"); var t=tournament();
        int ta=team(a,b,c),td=team(d),tp=team(pending),tr=team(rejected);
        apply(t,ta,a,List.of(a.getUserId(),b.getUserId(),c.getUserId()),"APPROVED");
        apply(t,td,d,List.of(d.getUserId()),"APPROVED");
        apply(t,tp,pending,List.of(pending.getUserId()),"PENDING");
        apply(t,tr,rejected,List.of(rejected.getUserId()),"REJECTED");
        register(t,user("IndividualOnly"));
        mvc.perform(delete("/api/v1/teams/"+ta+"/members/"+b.getUserId()).with(member(a.getUserId()))).andExpect(status().isOk());
        var comp=created(tournamentPath(t)+"/competitions",Map.of("competitionName","Team Seed","competitionType","GROUP_STAGE","matchFormat","TEAM",
            "competitionOrder",1,"hasGroups","Y","playersPerGroup",3,"status","SCHEDULED"));
        mvc.perform(body(post(path(comp)).with(admin()),Map.of("groupCount",1,"seedByRanking",true))).andExpect(status().isConflict());
        var result=created(path(comp),Map.of("groupCount",2,"seedByRanking",true));
        assertThat(ids(result.get(0).get("userIds"))).containsExactly(a.getUserId(),b.getUserId(),c.getUserId());
        assertThat(ids(result.get(0).get("teamIds"))).containsExactly(ta);
        assertThat(ids(result.get(1).get("userIds"))).containsExactly(d.getUserId());
    }
}
