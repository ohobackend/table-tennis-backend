package com.tabletennis.app.domain.match;
import com.tabletennis.app.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Transactional(propagation=Propagation.NOT_SUPPORTED)
class BracketConcurrencyIntegrationTest extends ApiIntegrationTest {
    @Test void concurrentGenerationAndSemifinalCompletionPreserveOneBracketAndBothFinalists() throws Exception {
        var t=tournament(); var entrants=new ArrayList<com.tabletennis.app.domain.user.User>(); var pool=Executors.newFixedThreadPool(2);
        try {
            for(int i=0;i<4;i++) { var u=user("RaceSemi"+i); entrants.add(u); register(t,u); }
            int cid=created(tournamentPath(t)+"/competitions",Map.of("competitionName","Race","competitionType","SINGLE_ELIMINATION","matchFormat","SINGLES","competitionOrder",1,"hasGroups","N","status","SCHEDULED")).path("competitionId").asInt();
            String path="/api/v1/competitions/"+cid+"/bracket"; var start=new CountDownLatch(1);
            Callable<Integer> generate=()->{ start.await(); return mvc.perform(post(path+"/generate").with(admin())).andReturn().getResponse().getStatus(); };
            var first=pool.submit(generate); var second=pool.submit(generate); start.countDown();
            assertThat(List.of(first.get(30,TimeUnit.SECONDS),second.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
            var result=mvc.perform(get(path)).andExpect(status().isOk()).andReturn(); var tree=json.readTree(result.getResponse().getContentAsString()).path("data");
            int finalId=tree.get(1).path("matches").get(0).path("matchId").asInt(); var scoreStart=new CountDownLatch(1); var futures=new ArrayList<Future<Integer>>();
            for(var semi:tree.get(0).path("matches")) {
                int id=semi.path("matchId").asInt();
                futures.add(pool.submit(()->{ scoreStart.await(); return mvc.perform(body(post("/api/v1/matches/"+id+"/sets").with(admin()),winningSets())).andReturn().getResponse().getStatus(); }));
            }
            scoreStart.countDown(); assertThat(List.of(futures.get(0).get(30,TimeUnit.SECONDS),futures.get(1).get(30,TimeUnit.SECONDS))).containsExactly(201,201);
            mvc.perform(get("/api/v1/matches/"+finalId)).andExpect(jsonPath("$.data.participants.length()").value(2));
        } finally {
            pool.shutdownNow(); mvc.perform(delete(tournamentPath(t)).with(admin())).andExpect(status().isOk());
            for(var u:entrants) users.deleteById(u.getUserId());
        }
    }
}