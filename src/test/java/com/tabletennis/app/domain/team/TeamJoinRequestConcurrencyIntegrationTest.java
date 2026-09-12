package com.tabletennis.app.domain.team;

import com.tabletennis.app.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Transactional(propagation=Propagation.NOT_SUPPORTED)
class TeamJoinRequestConcurrencyIntegrationTest extends ApiIntegrationTest {
    private void race(Callable<Integer> action,int success) throws Exception {
        var pool=Executors.newFixedThreadPool(2); var start=new CountDownLatch(1);
        try {
            var results=new ArrayList<Future<Integer>>();
            for(int i=0;i<2;i++) results.add(pool.submit(()->{ start.await(); return action.call(); }));
            start.countDown();
            assertThat(List.of(results.get(0).get(20,TimeUnit.SECONDS),results.get(1).get(20,TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(success,409);
        } finally { pool.shutdownNow(); }
    }
    @Test void concurrentApplicationsAndApprovalsCreateOneRequestAndOneMember() throws Exception {
        var captain=user("RaceCaptain"); var applicant=user("RaceApplicant");
        var result=mvc.perform(body(post("/api/v1/teams").with(member(captain.getUserId())),
            Map.of("teamName","JoinRace","teamType","CLUB"))).andExpect(status().isCreated()).andReturn();
        String team="/api/v1/teams/"+json.readTree(result.getResponse().getContentAsString()).path("data").path("teamId").asInt();
        String path=team+"/join-requests";
        try {
            race(()->mvc.perform(body(post(path).with(member(applicant.getUserId())),Map.of()))
                .andReturn().getResponse().getStatus(),201);
            var list=mvc.perform(get(path).with(admin())).andExpect(jsonPath("$.data.length()").value(1)).andReturn();
            int id=json.readTree(list.getResponse().getContentAsString()).path("data").get(0).path("requestId").asInt();
            race(()->mvc.perform(body(put(path+"/"+id).with(admin()),Map.of("status","APPROVED")))
                .andReturn().getResponse().getStatus(),200);
            mvc.perform(get(team)).andExpect(jsonPath("$.data.members.length()").value(2));
            mvc.perform(get(path).with(admin())).andExpect(jsonPath("$.data[0].status").value("APPROVED"));
        } finally {
            mvc.perform(delete(team).with(admin())).andExpect(status().isOk());
            users.deleteById(applicant.getUserId()); users.deleteById(captain.getUserId());
        }
    }
}
