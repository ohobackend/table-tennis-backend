package com.tabletennis.app.domain.club;
import com.tabletennis.app.ApiIntegrationTest;
import com.tabletennis.app.domain.user.User;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
abstract class ClubTestSupport extends ApiIntegrationTest {
 protected int team(User captain,User... others) throws Exception {
  var result=mvc.perform(body(post("/api/v1/teams").with(member(captain.getUserId())),Map.of("teamName","Club","teamType","CLUB")))
   .andExpect(status().isCreated()).andReturn();
  int id=json.readTree(result.getResponse().getContentAsString()).path("data").path("teamId").asInt();
  for(var u:others) mvc.perform(body(post("/api/v1/teams/"+id+"/members").with(member(captain.getUserId())),Map.of("userId",u.getUserId())))
   .andExpect(status().isCreated());
  return id;
 }
 protected Map<String,Object> request(String title) { return Map.of("title",title,"scheduleDate","2026-10-10","startTime","19:30:00","location","체육관"); }
 protected int schedule(int team,User creator) throws Exception {
  var result=mvc.perform(body(post("/api/v1/teams/"+team+"/schedules").with(member(creator.getUserId())),request("연습")))
   .andExpect(status().isCreated()).andExpect(jsonPath("$.data.createdBy").value(creator.getUserId())).andReturn();
  return json.readTree(result.getResponse().getContentAsString()).path("data").path("scheduleId").asInt();
 }
}
