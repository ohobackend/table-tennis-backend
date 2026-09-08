package com.tabletennis.app.domain.club;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;
class ClubIntegrationTest extends ClubTestSupport {
 @Autowired AttendanceRepository attendance;
 @Autowired ClubScheduleRepository schedules;
 @Test void scheduleCrudAndOwnerCaptainPermissions() throws Exception {
  var captain=user("ClubCaptain"); var author=user("ClubAuthor"); var other=user("ClubOther"); int tid=team(captain,author,other);
  int id=schedule(tid,author); String path="/api/v1/schedules/"+id;
  mvc.perform(get("/api/v1/teams/"+tid+"/schedules").with(member(other.getUserId()))).andExpect(status().isOk()).andExpect(jsonPath("$.meta.total").value(1));
  mvc.perform(get(path).with(member(other.getUserId()))).andExpect(jsonPath("$.data.title").value("연습"));
  mvc.perform(body(put(path).with(member(other.getUserId())),request("불가"))).andExpect(status().isForbidden());
  mvc.perform(delete(path).with(member(other.getUserId()))).andExpect(status().isForbidden());
  mvc.perform(body(put(path).with(member(author.getUserId())),request("수정"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.title").value("수정"));
  mvc.perform(body(put(path).with(member(captain.getUserId())),request("팀장 수정"))).andExpect(status().isOk()).andExpect(jsonPath("$.data.createdBy").value(author.getUserId()));
  mvc.perform(delete(path).with(member(captain.getUserId()))).andExpect(status().isOk());
  mvc.perform(get(path).with(member(author.getUserId()))).andExpect(status().isNotFound());
  int own=schedule(tid,author);
  mvc.perform(delete("/api/v1/schedules/"+own).with(member(author.getUserId()))).andExpect(status().isOk());
 }
 @Test void privateReadsAndWritesRejectAnonymousOutsiderAndUnrelatedAdmin() throws Exception {
  var captain=user("PrivateCaptain"); var outsider=user("PrivateOutsider"); int tid=team(captain), id=schedule(tid,captain);
  String path="/api/v1/schedules/"+id;
  for(String url:List.of("/api/v1/teams/"+tid+"/schedules",path,path+"/attendance")) {
   mvc.perform(get(url)).andExpect(status().isUnauthorized());
   mvc.perform(get(url).with(member(outsider.getUserId()))).andExpect(status().isForbidden());
   mvc.perform(get(url).with(admin())).andExpect(status().isForbidden());
  }
  mvc.perform(body(post("/api/v1/teams/"+tid+"/schedules").with(member(outsider.getUserId())),request("No"))).andExpect(status().isForbidden());
  mvc.perform(body(put(path+"/attendance").with(member(outsider.getUserId())),Map.of("status","ATTEND"))).andExpect(status().isForbidden());
  mvc.perform(delete(path).with(admin())).andExpect(status().isForbidden());
  mvc.perform(get("/api/v1/teams/"+tid)).andExpect(status().isOk());
 }
 @Test void attendanceDefaultsUpsertsOnlySelfAndResets() throws Exception {
  var a=user("AttendA"); var b=user("AttendB"); int tid=team(a,b), id=schedule(tid,a); String path="/api/v1/schedules/"+id+"/attendance";
  mvc.perform(get(path).with(member(a.getUserId()))).andExpect(jsonPath("$.data.length()").value(2))
   .andExpect(jsonPath("$.data[0].status").value("UNDECIDED"));
  for(String value:List.of("ATTEND","ABSENT","UNDECIDED","ATTEND"))
   mvc.perform(body(put(path).with(member(b.getUserId())),Map.of("status",value,"userId",a.getUserId())))
    .andExpect(status().isOk()).andExpect(jsonPath("$.data.userId").value(b.getUserId()))
    .andExpect(jsonPath("$.data.status").value(value)).andExpect(jsonPath("$.data.respondedAt").exists());
  assertThat(attendance.findByIdScheduleId(id)).hasSize(1);
  assertThat(attendance.existsById(new AttendanceId(id,a.getUserId()))).isFalse();
  mvc.perform(delete(path).with(member(b.getUserId()))).andExpect(status().isOk());
  mvc.perform(delete(path).with(member(b.getUserId()))).andExpect(status().isOk());
  assertThat(attendance.findByIdScheduleId(id)).isEmpty();
  mvc.perform(get(path).with(member(a.getUserId()))).andExpect(jsonPath("$.data[1].status").value("UNDECIDED"));
 }
 @Test void removedMembersLoseAccessAndNewMembersAppearUndecided() throws Exception {
  var a=user("MemberCaptain"); var b=user("RemovedAuthor"); var c=user("NewMember"); int tid=team(a,b), id=schedule(tid,b);
  String path="/api/v1/schedules/"+id;
  mvc.perform(body(put(path+"/attendance").with(member(b.getUserId())),Map.of("status","ATTEND"))).andExpect(status().isOk());
  mvc.perform(delete("/api/v1/teams/"+tid+"/members/"+b.getUserId()).with(member(a.getUserId()))).andExpect(status().isOk());
  mvc.perform(get(path).with(member(b.getUserId()))).andExpect(status().isForbidden());
  mvc.perform(delete(path).with(member(b.getUserId()))).andExpect(status().isForbidden());
  mvc.perform(body(put(path+"/attendance").with(member(b.getUserId())),Map.of("status","ABSENT"))).andExpect(status().isForbidden());
  mvc.perform(body(post("/api/v1/teams/"+tid+"/members").with(member(a.getUserId())),Map.of("userId",c.getUserId()))).andExpect(status().isCreated());
  mvc.perform(get(path+"/attendance").with(member(c.getUserId()))).andExpect(jsonPath("$.data.length()").value(2))
   .andExpect(jsonPath("$.data[1].userId").value(c.getUserId())).andExpect(jsonPath("$.data[1].status").value("UNDECIDED"));
  mvc.perform(body(put("/api/v1/teams/"+tid+"/captain").with(member(a.getUserId())),Map.of("newCaptainUserId",c.getUserId()))).andExpect(status().isOk());
  mvc.perform(delete(path).with(member(a.getUserId()))).andExpect(status().isForbidden());
  mvc.perform(delete(path).with(member(c.getUserId()))).andExpect(status().isOk());
 }
 @Test void validationScopingAndCascadingDeletion() throws Exception {
  var a=user("CascadeCaptain"); int tid=team(a); String list="/api/v1/teams/"+tid+"/schedules";
  mvc.perform(body(post(list).with(member(a.getUserId())),Map.of("title"," "))).andExpect(status().isBadRequest());
  mvc.perform(body(post(list).with(member(a.getUserId())),request("x".repeat(101)))).andExpect(status().isBadRequest());
  mvc.perform(get(list+"?size=101").with(member(a.getUserId()))).andExpect(status().isBadRequest());
  mvc.perform(get("/api/v1/schedules/2147483647").with(member(a.getUserId()))).andExpect(status().isNotFound());
  int id=schedule(tid,a); String path="/api/v1/schedules/"+id+"/attendance";
  mvc.perform(body(put(path).with(member(a.getUserId())),Map.of("status","INVALID"))).andExpect(status().isBadRequest());
  mvc.perform(body(put(path).with(member(a.getUserId())),Map.of())).andExpect(status().isBadRequest());
  mvc.perform(body(put(path).with(member(a.getUserId())),Map.of("status","ATTEND"))).andExpect(status().isOk());
  int other=team(a); mvc.perform(get("/api/v1/teams/"+other+"/schedules").with(member(a.getUserId()))).andExpect(jsonPath("$.meta.total").value(0));
  mvc.perform(delete("/api/v1/schedules/"+id).with(member(a.getUserId()))).andExpect(status().isOk());
  schedules.flush(); assertThat(attendance.findByIdScheduleId(id)).isEmpty();
  int second=schedule(tid,a);
  mvc.perform(body(put("/api/v1/schedules/"+second+"/attendance").with(member(a.getUserId())),Map.of("status","ATTEND"))).andExpect(status().isOk());
  mvc.perform(delete("/api/v1/teams/"+tid).with(member(a.getUserId()))).andExpect(status().isOk());
  schedules.flush(); assertThat(schedules.findByScheduleId(second)).isEmpty(); assertThat(attendance.findByIdScheduleId(second)).isEmpty();
 }
}
