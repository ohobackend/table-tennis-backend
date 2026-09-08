package com.tabletennis.app.domain.club;
import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.common.util.Queries;
import com.tabletennis.app.domain.team.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.oauth2.jwt.Jwt;
import java.time.*;
import java.util.*;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class ClubService {
 private final ClubScheduleRepository schedules;
 private final AttendanceRepository attendance;
 private final TeamService teams;
 private final TeamMemberRepository members;
 private static final ZoneId SEOUL=ZoneId.of("Asia/Seoul");
 private int member(int teamId,Jwt jwt) {
  if(jwt==null) throw new ApiException(ErrorCode.UNAUTHORIZED);
  int uid=Integer.parseInt(jwt.getSubject());
  if(!members.existsById(new TeamMemberId(teamId,uid))) throw new ApiException(ErrorCode.FORBIDDEN,"팀원만 접근할 수 있습니다.");
  return uid;
 }
 private ClubSchedule require(int id) {
  return schedules.findByScheduleId(id).orElseThrow(()->new ApiException(ErrorCode.NOT_FOUND));
 }
 private ClubSchedule writable(int id) {
  var s=require(id); teams.lock(s.getTeamId());
  return require(id);
 }
 private void owner(ClubSchedule s,int uid) {
  if(s.getCreatedBy()!=uid && teams.require(s.getTeamId()).getCaptainId()!=uid)
   throw new ApiException(ErrorCode.FORBIDDEN,"작성자 또는 팀장만 변경할 수 있습니다.");
 }
 private void assign(ClubSchedule s,ClubRequests.Schedule r) {
  s.setTitle(r.title()); s.setScheduleDate(r.scheduleDate()); s.setStartTime(r.startTime()); s.setLocation(r.location());
 }
 public ApiResponse<?> list(int teamId,int page,int size,Jwt jwt) {
  teams.require(teamId); member(teamId,jwt);
  var p=schedules.findAll(Queries.eq("teamId",teamId),Queries.page(page,size,"scheduleDate,asc","scheduleDate",Set.of("scheduleDate")));
  return ApiResponse.page(p.getContent(),page,size,p.getTotalElements());
 }
 public ClubSchedule get(int id,Jwt jwt) {
  var s=require(id); member(s.getTeamId(),jwt); return s;
 }
 @Transactional public ClubSchedule create(int teamId,ClubRequests.Schedule r,Jwt jwt) {
  teams.lock(teamId); int uid=member(teamId,jwt);
  var s=new ClubSchedule(); s.setTeamId(teamId); s.setCreatedBy(uid); s.setCreatedAt(LocalDate.now(SEOUL)); assign(s,r);
  return schedules.saveAndFlush(s);
 }
 @Transactional public ClubSchedule update(int id,ClubRequests.Schedule r,Jwt jwt) {
  var s=writable(id); int uid=member(s.getTeamId(),jwt); owner(s,uid); assign(s,r); return s;
 }
 @Transactional public void delete(int id,Jwt jwt) {
  var s=writable(id); int uid=member(s.getTeamId(),jwt); owner(s,uid); schedules.delete(s);
 }
 public record AttendanceView(int userId,AttendanceStatus status,OffsetDateTime respondedAt) {}
 public List<AttendanceView> attendance(int id,Jwt jwt) {
  var s=require(id); member(s.getTeamId(),jwt);
  Map<Integer,Attendance> responses=new HashMap<>();
  for(var a:attendance.findByIdScheduleId(id)) responses.put(a.getId().getUserId(),a);
  return members.findByIdTeamIdOrderByIdUserId(s.getTeamId()).stream().map(m->{
   int uid=m.getId().getUserId(); var a=responses.get(uid);
   return new AttendanceView(uid,a==null?AttendanceStatus.UNDECIDED:a.getStatus(),a==null?null:a.getRespondedAt());
  }).toList();
 }
 @Transactional public AttendanceView respond(int id,ClubRequests.Response r,Jwt jwt) {
  var s=writable(id); int uid=member(s.getTeamId(),jwt);
  var key=new AttendanceId(id,uid);
  var a=attendance.findById(key).orElseGet(()->{ var value=new Attendance(); value.setId(key); return value; });
  a.setStatus(r.status()); a.setRespondedAt(OffsetDateTime.now(SEOUL)); attendance.saveAndFlush(a);
  return new AttendanceView(uid,a.getStatus(),a.getRespondedAt());
 }
 @Transactional public void reset(int id,Jwt jwt) {
  var s=writable(id); int uid=member(s.getTeamId(),jwt);
  attendance.findById(new AttendanceId(id,uid)).ifPresent(attendance::delete);
 }
}
