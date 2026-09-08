package com.tabletennis.app.domain.team;
import com.tabletennis.app.ApiIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.tabletennis.app.domain.user.User;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

class TeamIntegrationTest extends ApiIntegrationTest {
    private JsonNode team(User captain,User... others) throws Exception {
        var result=mvc.perform(body(post("/api/v1/teams").with(member(captain.getUserId())),
            Map.of("teamName",captain.getUserName(),"teamType","CLUB"))).andExpect(status().isCreated()).andReturn();
        var t=json.readTree(result.getResponse().getContentAsString()).get("data");
        for(User u:others) mvc.perform(body(post("/api/v1/teams/"+t.get("teamId").asInt()+"/members").with(member(captain.getUserId())),
            Map.of("userId",u.getUserId()))).andExpect(status().isCreated());
        return t;
    }
    private Map<String,Object> settings(Map<String,Object> extra) {
        var map=new HashMap<String,Object>(Map.of("tournamentYear",2026,"tournamentName","Teams","startDate","2026-10-01","endDate","2026-10-02"));
        map.putAll(extra); return map;
    }
    private Map<String,Object> application(JsonNode team,User... roster) {
        return Map.of("teamId",team.get("teamId").asInt(),"rosterUserIds",Arrays.stream(roster).map(User::getUserId).toList());
    }
    private JsonNode apply(JsonNode tournament,JsonNode team,User captain,User... roster) throws Exception {
        var result=mvc.perform(body(post(tournamentPath(tournament)+"/teams").with(member(captain.getUserId())),application(team,roster)))
            .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("data");
    }
    @Test void teamCrudMembershipAndCaptainAuthorization() throws Exception {
        var a=user("Captain"); var b=user("Member"); var outsider=user("Outsider");
        mvc.perform(body(post("/api/v1/teams"),Map.of("teamName","X","teamType","CLUB"))).andExpect(status().isUnauthorized());
        var t=team(a,b); String path="/api/v1/teams/"+t.get("teamId").asInt();
        mvc.perform(get(path)).andExpect(jsonPath("$.data.members.length()").value(2));
        mvc.perform(get("/api/v1/teams?keyword=Captain&type=CLUB")).andExpect(jsonPath("$.meta.total").value(1));
        mvc.perform(get("/api/v1/teams?type=COMPANY")).andExpect(jsonPath("$.meta.total").value(0));
        mvc.perform(body(put(path).with(member(outsider.getUserId())),Map.of("teamName","No","teamType","CLUB"))).andExpect(status().isForbidden());
        mvc.perform(body(post(path+"/members").with(member(a.getUserId())),Map.of("userId",b.getUserId()))).andExpect(status().isConflict());
        mvc.perform(delete(path+"/members/"+a.getUserId()).with(admin())).andExpect(status().isConflict());
        mvc.perform(body(put(path+"/captain").with(member(a.getUserId())),Map.of("newCaptainUserId",outsider.getUserId()))).andExpect(status().isConflict());
        mvc.perform(body(put(path+"/captain").with(member(a.getUserId())),Map.of("newCaptainUserId",b.getUserId())))
            .andExpect(status().isOk()).andExpect(jsonPath("$.data.captainId").value(b.getUserId()));
        mvc.perform(delete(path).with(member(a.getUserId()))).andExpect(status().isForbidden());
        mvc.perform(body(put(path).with(member(b.getUserId())),Map.of("teamName","Updated","teamType","PUBLIC"))).andExpect(status().isOk());
        mvc.perform(delete(path+"/members/"+a.getUserId()).with(member(b.getUserId()))).andExpect(status().isOk());
        mvc.perform(delete(path).with(admin())).andExpect(status().isOk());
        mvc.perform(get(path)).andExpect(status().isNotFound());
    }
    @Test void registrationLifecycleAndSnapshotSurviveMembershipChanges() throws Exception {
        var a=user("SnapshotA"); var b=user("SnapshotB"); var t=team(a,b); var tournament=tournament();
        var r=apply(tournament,t,a,a,b); String path=tournamentPath(tournament)+"/teams/"+r.get("registrationId").asInt();
        assertThat(r.get("status").asText()).isEqualTo("PENDING");
        mvc.perform(delete("/api/v1/teams/"+t.get("teamId").asInt()+"/members/"+b.getUserId()).with(member(a.getUserId()))).andExpect(status().isOk());
        mvc.perform(get(tournamentPath(tournament)+"/teams")).andExpect(jsonPath("$.data[0].roster.length()").value(2))
            .andExpect(jsonPath("$.data[0].roster[0].isCaptain").value("Y"));
        mvc.perform(delete("/api/v1/teams/"+t.get("teamId").asInt()).with(admin())).andExpect(status().isConflict());
        mvc.perform(body(put(path).with(member(a.getUserId())),Map.of("status","APPROVED"))).andExpect(status().isForbidden());
        mvc.perform(body(put(path).with(admin()),Map.of("status","PENDING"))).andExpect(status().isBadRequest());
        mvc.perform(body(put(path).with(admin()),Map.of("status","APPROVED"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.reviewedAt").exists());
        mvc.perform(delete(path).with(member(a.getUserId()))).andExpect(status().isForbidden());
        mvc.perform(delete(path).with(admin())).andExpect(status().isOk());
        mvc.perform(get(tournamentPath(tournament)+"/teams")).andExpect(jsonPath("$.data.length()").value(0));
    }
    @Test void duplicateTeamAndCrossTeamPlayersAreRejected() throws Exception {
        var a=user("DupA"); var b=user("DupB"); var shared=user("Shared");
        var ta=team(a,shared); var tb=team(b,shared); var tournament=tournament();
        var r=apply(tournament,ta,a,a,shared);
        mvc.perform(body(post(tournamentPath(tournament)+"/teams").with(member(a.getUserId())),application(ta,a))).andExpect(status().isConflict());
        mvc.perform(body(post(tournamentPath(tournament)+"/teams").with(member(b.getUserId())),application(tb,b,shared))).andExpect(status().isConflict());
        String path=tournamentPath(tournament)+"/teams/"+r.get("registrationId").asInt();
        mvc.perform(body(put(path).with(admin()),Map.of("status","REJECTED"))).andExpect(status().isOk());
        apply(tournament,tb,b,b,shared);
        mvc.perform(body(put(path).with(admin()),Map.of("status","APPROVED"))).andExpect(status().isConflict());
        var other=tournament();
        mvc.perform(delete(tournamentPath(other)+"/teams/"+r.get("registrationId").asInt()).with(admin())).andExpect(status().isNotFound());
        mvc.perform(delete(path).with(member(a.getUserId()))).andExpect(status().isOk());
    }
    @Test void teamGroupsUseApprovedRosterAndPreventCancellation() throws Exception {
        var a=user("GroupTeamA"); var t=team(a); var tournament=tournament();
        var registration=apply(tournament,t,a,a);
        var c=created(tournamentPath(tournament)+"/competitions",Map.of("competitionName","Team Group","competitionType","GROUP_STAGE",
            "matchFormat","TEAM","competitionOrder",1,"hasGroups","Y","playersPerGroup",4,"status","SCHEDULED"));
        var g=created("/api/v1/competitions/"+c.get("competitionId").asInt()+"/groups",Map.of("groupName","A"));
        String participants="/api/v1/groups/"+g.get("groupId").asInt()+"/participants";
        mvc.perform(body(post(participants).with(admin()),Map.of("userId",a.getUserId()))).andExpect(status().isConflict());
        String path=tournamentPath(tournament)+"/teams/"+registration.get("registrationId").asInt();
        mvc.perform(body(put(path).with(admin()),Map.of("status","APPROVED"))).andExpect(status().isOk());
        created(participants,Map.of("userId",a.getUserId()));
        mvc.perform(delete(path).with(admin())).andExpect(status().isConflict());
    }
    @Test void validatesRosterAndCaptain() throws Exception {
        var a=user("RosterA"); var b=user("RosterB"); var outsider=user("RosterC");
        var t=team(a,b); var tournament=tournament(); String path=tournamentPath(tournament)+"/teams";
        mvc.perform(body(post(path).with(member(b.getUserId())),application(t,a,b))).andExpect(status().isForbidden());
        mvc.perform(body(post(path).with(admin()),application(t,a,b))).andExpect(status().isForbidden());
        mvc.perform(body(post(path).with(member(a.getUserId())),application(t,a,outsider))).andExpect(status().isConflict());
        mvc.perform(body(post(path).with(member(a.getUserId())),application(t,b))).andExpect(status().isBadRequest());
        mvc.perform(body(post(path).with(member(a.getUserId())),application(t,a,a))).andExpect(status().isBadRequest());
        mvc.perform(body(post(path).with(member(a.getUserId())),application(t))).andExpect(status().isBadRequest());
    }
    @Test void registrationDatesClosureAndCapacityForBothApis() throws Exception {
        var a=user("LimitA"); var b=user("LimitB"); var ta=team(a); var tb=team(b);
        var today=LocalDate.now(ZoneId.of("Asia/Seoul"));
        for(var config:List.<Map<String,Object>>of(Map.of("isClosed","Y"),Map.of("registrationEnd",today.minusDays(1).toString()),Map.of("registrationStart",today.plusDays(1).toString()))) {
            var t=created("/api/v1/tournaments",settings(config));
            mvc.perform(body(post(tournamentPath(t)+"/teams").with(member(a.getUserId())),application(ta,a))).andExpect(status().isConflict());
            mvc.perform(body(post(tournamentPath(t)+"/participants").with(admin()),Map.of("userId",a.getUserId()))).andExpect(status().isConflict());
        }
        var t=created("/api/v1/tournaments",settings(Map.of("capacity",1,"registrationStart",today.toString(),"registrationEnd",today.toString())));
        var r=apply(t,ta,a,a);
        mvc.perform(body(post(tournamentPath(t)+"/teams").with(member(b.getUserId())),application(tb,b))).andExpect(status().isConflict());
        mvc.perform(body(put(tournamentPath(t)+"/teams/"+r.get("registrationId").asInt()).with(admin()),Map.of("status","REJECTED"))).andExpect(status().isOk());
        apply(t,tb,b,b);
        register(t,a);
        mvc.perform(body(post(tournamentPath(t)+"/participants").with(admin()),Map.of("userId",b.getUserId()))).andExpect(status().isConflict());
        mvc.perform(body(post("/api/v1/tournaments").with(admin()),settings(Map.of("capacity",0)))).andExpect(status().isBadRequest());
        mvc.perform(body(post("/api/v1/tournaments").with(admin()),settings(Map.of("registrationStart","2026-10-02","registrationEnd","2026-10-01")))).andExpect(status().isBadRequest());
    }
    @Test void teamMatchRequiresApprovedRosterAndConsistentSides() throws Exception {
        var a=user("MatchA"); var b=user("MatchB"); var c=user("MatchC");
        var d=user("MatchD"); var e=user("MatchE"); var f=user("MatchF");
        var ta=team(a,b,c); var tb=team(d,e,f); var t=tournament();
        var ra=apply(t,ta,a,a,b,c); var rb=apply(t,tb,d,d,e,f);
        var competition=created(tournamentPath(t)+"/competitions",Map.of("competitionName","Team Final","competitionType","ROUND_ROBIN",
            "matchFormat","TEAM","competitionOrder",1,"hasGroups","N","status","SCHEDULED"));
        List<Map<String,Object>> players=new ArrayList<>();
        User[] all={a,b,c,d,e,f};
        for(int i=0;i<all.length;i++) players.add(Map.of("userId",all[i].getUserId(),"side",i<3?"SIDE_A":"SIDE_B","participantOrder",i%3+1));
        var request=Map.of("competitionId",competition.get("competitionId").asInt(),"matchRound",0,"participants",players);
        mvc.perform(body(post("/api/v1/matches").with(admin()),request)).andExpect(status().isConflict());
        for(var r:List.of(ra,rb)) mvc.perform(body(put(tournamentPath(t)+"/teams/"+r.get("registrationId").asInt()).with(admin()),Map.of("status","APPROVED"))).andExpect(status().isOk());
        var m=created("/api/v1/matches",request);
        mvc.perform(delete(tournamentPath(t)+"/teams/"+ra.get("registrationId").asInt()).with(admin())).andExpect(status().isConflict());
        mvc.perform(body(put(tournamentPath(t)+"/teams/"+ra.get("registrationId").asInt()).with(admin()),Map.of("status","REJECTED"))).andExpect(status().isConflict());
        players.set(0,Map.of("userId",d.getUserId(),"side","SIDE_A","participantOrder",1));
        players.set(3,Map.of("userId",a.getUserId(),"side","SIDE_B","participantOrder",1));
        mvc.perform(body(put("/api/v1/matches/"+m.get("matchId").asInt()).with(admin()),request)).andExpect(status().isConflict());
    }
}
