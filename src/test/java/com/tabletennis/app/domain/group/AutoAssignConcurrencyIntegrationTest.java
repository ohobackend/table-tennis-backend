package com.tabletennis.app.domain.group;
import com.tabletennis.app.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.*;
import java.util.*;
import java.util.concurrent.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class AutoAssignConcurrencyIntegrationTest extends ApiIntegrationTest {
    @Test void simultaneousRequestsCreateOnlyOneAssignment() throws Exception {
        var a=user("ConcurrentGroupA"); var b=user("ConcurrentGroupB"); var t=tournament();
        var pool=Executors.newFixedThreadPool(2);
        try {
            register(t,a); register(t,b); var c=competition(t,true);
            var start=new CountDownLatch(1);
            Callable<Integer> attempt=()->{
                start.await();
                return mvc.perform(body(post("/api/v1/competitions/"+c.get("competitionId").asInt()+"/groups/auto-assign").with(admin()),
                    Map.of("groupCount",1,"seedByRanking",true))).andReturn().getResponse().getStatus();
            };
            var first=pool.submit(attempt); var second=pool.submit(attempt); start.countDown();
            assertThat(List.of(first.get(20,TimeUnit.SECONDS),second.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(201,409);
            mvc.perform(get("/api/v1/competitions/"+c.get("competitionId").asInt()+"/groups")).andExpect(jsonPath("$.meta.total").value(1));
        } finally {
            pool.shutdownNow(); mvc.perform(delete(tournamentPath(t)).with(admin())).andExpect(status().isOk());
            users.deleteById(a.getUserId()); users.deleteById(b.getUserId());
        }
    }
}
