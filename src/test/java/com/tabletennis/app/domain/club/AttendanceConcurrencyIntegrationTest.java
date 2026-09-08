package com.tabletennis.app.domain.club;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.*;
import java.util.*;
import java.util.concurrent.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class AttendanceConcurrencyIntegrationTest extends ClubTestSupport {
 @Autowired AttendanceRepository repository;
 @Test void simultaneousFirstResponsesUpdateOneRowWithoutConflict() throws Exception {
  var a=user("ConcurrentAttend"); int tid=team(a);
  var pool=Executors.newFixedThreadPool(2);
  try {
   int id=schedule(tid,a); var start=new CountDownLatch(1); List<Future<Integer>> results=new ArrayList<>();
   for(String value:List.of("ATTEND","ABSENT")) results.add(pool.submit(()->{
    start.await();
    return mvc.perform(body(put("/api/v1/schedules/"+id+"/attendance").with(member(a.getUserId())),Map.of("status",value))).andReturn().getResponse().getStatus();
   }));
   start.countDown();
   assertThat(List.of(results.get(0).get(20,TimeUnit.SECONDS),results.get(1).get(20,TimeUnit.SECONDS))).containsExactly(200,200);
   var rows=repository.findByIdScheduleId(id); assertThat(rows).hasSize(1);
   assertThat(rows.get(0).getStatus()).isIn(AttendanceStatus.ATTEND,AttendanceStatus.ABSENT);
  } finally {
   pool.shutdownNow(); mvc.perform(delete("/api/v1/teams/"+tid).with(member(a.getUserId()))).andExpect(status().isOk()); users.deleteById(a.getUserId());
  }
 }
}
