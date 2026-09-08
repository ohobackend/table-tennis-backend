package com.tabletennis.app.domain.ranking;
import com.tabletennis.app.common.exception.*;
import com.tabletennis.app.domain.user.UserService;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class SeasonStatService {
    private final SeasonStatRepository repository;
    private final UserService users;
    private final EntityManager em;
    public List<SeasonStat> history(int userId,String groupBy,String from,String to) {
        users.require(userId);
        var type=PeriodType.parse(groupBy); type.validateKey(from); type.validateKey(to);
        if(from.compareTo(to)>0) throw new ApiException(ErrorCode.VALIDATION_ERROR,"from은 to 이후일 수 없습니다.");
        return repository.findByUserIdAndPeriodTypeAndPeriodKeyBetweenOrderByPeriodKeyAsc(userId,type,from,to);
    }
    /** Replace all three period snapshots atomically, including corrected/deleted historical matches. */
    @Transactional public boolean rebuild() {
        // Transaction-scoped PostgreSQL lock also prevents overlapping runs on multiple application instances.
        boolean acquired=(Boolean)em.createNativeQuery("select pg_try_advisory_xact_lock(73421004)").getSingleResult();
        if(!acquired) return false;
        em.flush();
        em.createNativeQuery("delete from season_stat").executeUpdate();
        em.createNativeQuery("""
            insert into season_stat(user_id,period_type,period_key,match_count,win_count,win_rate,avg_score,calculated_at)
            select mp.user_id,p.kind,p.key,count(*)::integer,
                sum(case when m.winner_side=mp.side then 1 else 0 end)::integer,
                100.0*sum(case when m.winner_side=mp.side then 1 else 0 end)/count(*),
                coalesce(avg(case when mp.side='SIDE_A' then sc.a_points else sc.b_points end),0),
                current_timestamp
            from "match" m join match_participant mp on mp.match_id=m.match_id
            left join (select match_id,sum(side_a_point) a_points,sum(side_b_point) b_points
                       from set_score group by match_id) sc on sc.match_id=m.match_id
            cross join lateral (values
                ('MONTH',to_char(m.completed_at at time zone 'Asia/Seoul','YYYY-MM')),
                ('QUARTER',to_char(m.completed_at at time zone 'Asia/Seoul','YYYY-"Q"Q')),
                ('YEAR',to_char(m.completed_at at time zone 'Asia/Seoul','YYYY'))
            ) p(kind,key)
            where m.status='COMPLETED' and m.completed_at is not null
            group by mp.user_id,p.kind,p.key
            """).executeUpdate();
        return true;
    }
}
