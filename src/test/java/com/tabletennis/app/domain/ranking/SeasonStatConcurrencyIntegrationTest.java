package com.tabletennis.app.domain.ranking;
import com.tabletennis.app.ApiIntegrationTest;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
@Transactional(propagation=Propagation.NOT_SUPPORTED)
class SeasonStatConcurrencyIntegrationTest extends ApiIntegrationTest {
    @Autowired SeasonStatService service;
    @Autowired PlatformTransactionManager transactions;
    @Autowired EntityManager em;
    @Test void anotherDatabaseTransactionHoldingBatchLockSkipsRunAndReleasesOnCommit() {
        var pool=Executors.newSingleThreadExecutor();
        try {
            new TransactionTemplate(transactions).executeWithoutResult(status->{
                assertThat(em.createNativeQuery("select pg_try_advisory_xact_lock(73421004)").getSingleResult()).isEqualTo(true);
                try { assertThat(pool.submit(()->service.rebuild()).get(10,TimeUnit.SECONDS)).isFalse(); }
                catch(Exception e) { throw new AssertionError(e); }
            });
            assertThat(service.rebuild()).isTrue();
        } finally { pool.shutdownNow(); }
    }
}
