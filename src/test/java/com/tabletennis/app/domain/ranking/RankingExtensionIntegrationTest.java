package com.tabletennis.app.domain.ranking;
import com.tabletennis.app.ApiIntegrationTest;
import com.tabletennis.app.domain.match.MatchRepository;
import com.tabletennis.app.common.util.Status;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.OffsetDateTime;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

class RankingExtensionIntegrationTest extends ApiIntegrationTest {
    @Autowired MatchRepository matches;
    @Autowired SeasonStatService seasons;
    @Autowired SeasonStatScheduler scheduler;
    @Autowired SeasonStatRepository snapshots;
    @Test void titlesHaveIndependentWinnersAndUseExistingScoreDefinition() throws Exception {
        var a=user("Frequent"); var b=user("HighScore"); var c=user("Unbeaten");
        int first=match(a,b).get("matchId").asInt();
        created("/api/v1/matches/"+first+"/sets",Map.of("sets",List.of(
            Map.of("setNumber",1,"sideAPoint",22,"sideBPoint",20),
            Map.of("setNumber",2,"sideAPoint",22,"sideBPoint",20),
            Map.of("setNumber",3,"sideAPoint",22,"sideBPoint",20))));
        created("/api/v1/matches/"+match(a,b).get("matchId").asInt()+"/sets",winningSets());
        created("/api/v1/matches/"+match(c,a).get("matchId").asInt()+"/sets",winningSets());
        mvc.perform(get("/api/v1/rankings/titles?period=month")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.winRateKing.userId").value(c.getUserId()))
            .andExpect(jsonPath("$.data.winRateKing.winRate").value(100.0))
            .andExpect(jsonPath("$.data.mostMatchesKing.userId").value(a.getUserId()))
            .andExpect(jsonPath("$.data.mostMatchesKing.matchCount").value(3))
            .andExpect(jsonPath("$.data.avgScoreKing.userId").value(b.getUserId()))
            .andExpect(jsonPath("$.data.avgScoreKing.avgScore").value(41.5));
        mvc.perform(get("/api/v1/rankings/titles?period=quarter")).andExpect(status().isBadRequest());
    }
    @Test void titleTiesAreStableAndEmptyPeriodReturnsNullTitles() throws Exception {
        var a=user("TieFirst"); var b=user("TieSecond"); var c=user("TieLoser");
        int first=match(a,c).get("matchId").asInt(), second=match(b,c).get("matchId").asInt();
        for(int id:List.of(first,second)) {
            created("/api/v1/matches/"+id+"/sets",winningSets());
            matches.findById(id).orElseThrow().setCompletedAt(OffsetDateTime.parse("2020-01-01T00:00:00+09:00"));
        }
        matches.flush();
        mvc.perform(get("/api/v1/rankings/titles?period=all")).andExpect(jsonPath("$.data.winRateKing.userId").value(a.getUserId()))
            .andExpect(jsonPath("$.data.avgScoreKing.userId").value(a.getUserId()));
        var result=mvc.perform(get("/api/v1/rankings/titles?period=month")).andExpect(status().isOk()).andReturn();
        var data=json.readTree(result.getResponse().getContentAsString()).get("data");
        assertThat(data.has("winRateKing")).isTrue(); assertThat(data.get("winRateKing").isNull()).isTrue();
        assertThat(data.get("mostMatchesKing").isNull()).isTrue(); assertThat(data.get("avgScoreKing").isNull()).isTrue();
    }
    @Test void dailyAggregationUsesKoreanPeriodsAndRebuildsCorrectedHistory() throws Exception {
        var a=user("SeasonA"); var b=user("SeasonB");
        int december=match(a,b).get("matchId").asInt(), january=match(b,a).get("matchId").asInt();
        for(int id:List.of(december,january)) created("/api/v1/matches/"+id+"/sets",winningSets());
        matches.findById(december).orElseThrow().setCompletedAt(OffsetDateTime.parse("2025-12-31T14:59:59Z"));
        matches.findById(january).orElseThrow().setCompletedAt(OffsetDateTime.parse("2025-12-31T15:00:00Z"));
        match(a,b); // A scheduled match must not contribute.
        matches.flush(); scheduler.aggregateDaily();
        String base="/api/v1/players/"+a.getUserId()+"/stats/history";
        mvc.perform(get(base+"?groupBy=month&from=2025-12&to=2026-01")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].periodKey").value("2025-12"))
            .andExpect(jsonPath("$.data[0].matchCount").value(1))
            .andExpect(jsonPath("$.data[0].winCount").value(1))
            .andExpect(jsonPath("$.data[0].winRate").value(100.0))
            .andExpect(jsonPath("$.data[0].avgScore").value(34.0))
            .andExpect(jsonPath("$.data[1].periodKey").value("2026-01"))
            .andExpect(jsonPath("$.data[1].winCount").value(0))
            .andExpect(jsonPath("$.data[1].avgScore").value(23.0))
            .andExpect(jsonPath("$.data[1].calculatedAt").exists());
        mvc.perform(get(base+"?groupBy=quarter&from=2025-Q4&to=2026-Q1")).andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[1].periodKey").value("2026-Q1"));
        mvc.perform(get(base+"?groupBy=year&from=2025&to=2026")).andExpect(jsonPath("$.data.length()").value(2));
        long count=snapshots.count(); assertThat(seasons.rebuild()).isTrue(); assertThat(snapshots.count()).isEqualTo(count);
        // Moving a completed match must remove its old period and update the combined denominator.
        matches.findById(december).orElseThrow().setCompletedAt(OffsetDateTime.parse("2026-01-02T00:00:00+09:00"));
        matches.flush(); seasons.rebuild();
        mvc.perform(get(base+"?from=2025-12&to=2026-01")).andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].matchCount").value(2))
            .andExpect(jsonPath("$.data[0].winRate").value(50.0))
            .andExpect(jsonPath("$.data[0].avgScore").value(28.5));
        matches.findById(december).orElseThrow().setStatus(Status.CANCELLED);
        matches.deleteById(january); matches.flush(); seasons.rebuild();
        mvc.perform(get(base+"?from=2025-12&to=2026-01")).andExpect(jsonPath("$.data.length()").value(0));
    }
    @Test void historyValidatesRangesAndReturnsEmptyForNoGames() throws Exception {
        var u=user("NoHistory"); String path="/api/v1/players/"+u.getUserId()+"/stats/history";
        mvc.perform(get(path+"?from=2026-01&to=2026-09")).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
        for(String query:List.of("groupBy=week&from=2026&to=2026","from=2026-13&to=2026-14",
            "from=2026-09&to=2026-01","groupBy=quarter&from=2026-Q0&to=2026-Q5",
            "groupBy=year&from=0000&to=2026","from=2026-1&to=2026-09","from=2026-01"))
            mvc.perform(get(path+"?"+query)).andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/players/2147483647/stats/history?from=2026-01&to=2026-09")).andExpect(status().isNotFound());
    }
}
