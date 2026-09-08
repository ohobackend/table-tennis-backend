package com.tabletennis.app.domain.ranking;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface SeasonStatRepository extends JpaRepository<SeasonStat,Integer> {
    List<SeasonStat> findByUserIdAndPeriodTypeAndPeriodKeyBetweenOrderByPeriodKeyAsc(int userId,PeriodType type,String from,String to);
}
