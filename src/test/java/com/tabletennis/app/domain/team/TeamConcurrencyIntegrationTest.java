package com.tabletennis.app.domain.team;
import com.tabletennis.app.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.*;
import java.util.*;
import java.util.concurrent.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

@Transactional(propagation=Propagation.NOT_SUPPORTED)
class TeamConcurrencyIntegrationTest extends ApiIntegrationTest {
    @Test void concurrentApplicationsCannotExceedCapacity() throws Exception {
        var a=user("ConcurrentTeamA"); var b=user("ConcurrentTeamB");
        var teamIds=new ArrayList<Integer>();
        var t=created("/api/v1/tournaments",Map.of("tournamentYear",2026,"tournamentName","Capacity",
            "startDate","2026-10-01","endDate","2026-10-02","capacity",1));
        var pool=Executors.newFixedThreadPool(2);
        try {
            for(var u:List.of(a,b)) {
                var result=mvc.perform(body(post("/api/v1/teams").with(member(u.getUserId())),
                    Map.of("teamName",u.getUserName(),"teamType","CLUB"))).andExpect(status().isCreated()).andReturn();
                teamIds.add(json.readTree(result.getResponse().getContentAsString()).path("data").path("teamId").asInt());
            }
            var start=new CountDownLatch(1); var futures=new ArrayList<Future<Integer>>();
            for(int i=0;i<2;i++) {
                int index=i; var u=List.of(a,b).get(i);
                futures.add(pool.submit(()->{
                    start.await();
                    return mvc.perform(body(post(tournamentPath(t)+"/teams").with(member(u.getUserId())),
                        Map.of("teamId",teamIds.get(index),"rosterUserIds",List.of(u.getUserId())))).andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            assertThat(List.of(futures.get(0).get(20,TimeUnit.SECONDS),futures.get(1).get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
            mvc.perform(get(tournamentPath(t)+"/teams")).andExpect(jsonPath("$.data.length()").value(1));
        } finally {
            pool.shutdownNow();
            mvc.perform(delete(tournamentPath(t)).with(admin())).andExpect(status().isOk());
            for(int id:teamIds) mvc.perform(delete("/api/v1/teams/"+id).with(admin())).andExpect(status().isOk());
            users.deleteById(a.getUserId()); users.deleteById(b.getUserId());
        }
    }
}
