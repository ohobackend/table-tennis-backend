package com.tabletennis.app.domain.standings;

import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.common.util.WinnerSide;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.entry.CompetitionEntry;
import com.tabletennis.app.domain.entry.CompetitionEntryRepository;
import com.tabletennis.app.domain.entry.CompetitionEntryService;
import com.tabletennis.app.domain.group.Group;
import com.tabletennis.app.domain.group.GroupRepository;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchRepository;
import com.tabletennis.app.domain.setscore.SetScoreRepository;
import com.tabletennis.app.domain.standings.dto.StandingsResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CompetitionStandingsServiceUnitTest {
    @Mock CompetitionRepository competitionRepository;
    @Mock GroupRepository groupRepository;
    @Mock CompetitionEntryRepository entryRepository;
    @Mock CompetitionEntryService entryService;
    @Mock MatchRepository matchRepository;
    @Mock SetScoreRepository setScoreRepository;

    @InjectMocks CompetitionStandingsService standingsService;

    private static Group group(int id, String name) {
        Group g = new Group();
        g.setGroupId(id);
        g.setCompetitionId(1);
        g.setGroupName(name);
        g.setIsFinalized("N");
        return g;
    }

    private static CompetitionEntry entry(long entryId, int groupId, int entryNo) {
        CompetitionEntry e = new CompetitionEntry();
        e.setEntryId(entryId);
        e.setCompetitionId(1);
        e.setGroupId(groupId);
        e.setEntryNo(entryNo);
        e.setGroupOrder(entryNo);
        return e;
    }

    private static Match match(int matchId, int groupId, long sideA, long sideB, int aSets, int bSets, Status status) {
        Match m = new Match();
        m.setMatchId(matchId);
        m.setCompetitionId(1);
        m.setGroupId(groupId);
        m.setStage("GROUP");
        m.setSideAEntryId(sideA);
        m.setSideBEntryId(sideB);
        m.setSideASets(aSets);
        m.setSideBSets(bSets);
        m.setTotalSets(aSets + bSets);
        m.setStatus(status);
        if (status == Status.COMPLETED || status == Status.WALKOVER) {
            if (aSets > bSets) m.setWinnerSide(WinnerSide.SIDE_A);
            else if (bSets > aSets) m.setWinnerSide(WinnerSide.SIDE_B);
            else m.setWinnerSide(WinnerSide.DRAW);
        }
        return m;
    }

    @SuppressWarnings("unchecked")
    private StandingsResponse.GroupStanding compute(Group g, List<CompetitionEntry> entries, Map<Long, String> names, List<Match> matches) {
        when(entryRepository.findByGroupIdOrderByGroupOrderAscEntryNoAsc(g.getGroupId())).thenReturn(entries);
        when(entryService.displayNamesById(anyList())).thenReturn(names);
        when(matchRepository.findAll(any(Specification.class))).thenReturn(matches);
        when(setScoreRepository.findAll(any(Specification.class))).thenReturn(List.of());
        return standingsService.computeGroupStanding(g);
    }

    private List<Match> buildGroupAScenarioMatches(int groupId, Status l07Status) {
        // Teams: 101(Top1), 102(Top2), 1(1팀), 13(13팀), 5(5팀), 106(Bot1), 107(Bot2)
        // Mini-league among {1팀, 13팀, 5팀}:
        //   L-07: 1팀 3 : 4 13팀 (13팀 win)
        //   1팀 5 : 2 5팀 (1팀 win)
        //   5팀 4 : 3 13팀 (5팀 win)
        //   -> 3-way sub-match set ratios: 1팀 8/6 (1.33) > 13팀 7/7 (1.00) > 5팀 6/8 (0.75)
        // Overall totals when all completed:
        //   1팀:  3W 3L, 22:20 (1.10)
        //   13팀: 3W 3L, 22:20 (1.10)
        //   5팀:  3W 3L, 21:21 (1.00)
        int id = 1;
        List<Match> ms = new ArrayList<>();
        // Mini-league among 1, 13, 5
        ms.add(match(id++, groupId, 1L, 13L, 3, 4, l07Status)); // L-07
        ms.add(match(id++, groupId, 1L, 5L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 5L, 13L, 4, 3, Status.COMPLETED));

        // 1팀 vs others (+14/-14 => total 22:20)
        ms.add(match(id++, groupId, 101L, 1L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 102L, 1L, 4, 3, Status.COMPLETED));
        ms.add(match(id++, groupId, 1L, 106L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 1L, 107L, 4, 3, Status.COMPLETED));

        // 13팀 vs others (+15/-13 => total 22:20)
        ms.add(match(id++, groupId, 101L, 13L, 4, 3, Status.COMPLETED));
        ms.add(match(id++, groupId, 102L, 13L, 4, 3, Status.COMPLETED));
        ms.add(match(id++, groupId, 13L, 106L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 13L, 107L, 4, 3, Status.COMPLETED));

        // 5팀 vs others (+15/-13 => total 21:21)
        ms.add(match(id++, groupId, 101L, 5L, 4, 3, Status.COMPLETED));
        ms.add(match(id++, groupId, 102L, 5L, 4, 3, Status.COMPLETED));
        ms.add(match(id++, groupId, 5L, 106L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 5L, 107L, 4, 3, Status.COMPLETED));

        // Remaining matches among Top1, Top2, Bot1, Bot2
        ms.add(match(id++, groupId, 101L, 102L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 101L, 106L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 101L, 107L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 102L, 106L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 102L, 107L, 5, 2, Status.COMPLETED));
        ms.add(match(id++, groupId, 106L, 107L, 4, 3, Status.COMPLETED));
        return ms;
    }

    @Test
    void groupAScenario_identicalOverallRecordUsesDirectHeadToHead() {
        Group g = group(10, "A조");
        List<CompetitionEntry> entries = List.of(
            entry(101L, 10, 1),
            entry(102L, 10, 2),
            entry(1L, 10, 3),
            entry(13L, 10, 4),
            entry(5L, 10, 5),
            entry(106L, 10, 6),
            entry(107L, 10, 7)
        );
        Map<Long, String> names = new LinkedHashMap<>();
        names.put(101L, "Top1");
        names.put(102L, "Top2");
        names.put(1L, "1팀");
        names.put(13L, "13팀");
        names.put(5L, "5팀");
        names.put(106L, "Bot1");
        names.put(107L, "Bot2");

        StandingsResponse.GroupStanding gs = compute(g, entries, names, buildGroupAScenarioMatches(10, Status.COMPLETED));

        assertThat(gs.tieUnresolved()).isFalse();
        assertThat(gs.rows()).hasSize(7);

        // 3위 13팀, 4위 1팀, 5위 5팀
        assertThat(gs.rows().get(2).rank()).isEqualTo(3);
        assertThat(gs.rows().get(2).entryId()).isEqualTo(13L);
        assertThat(gs.rows().get(2).wins()).isEqualTo(3);
        assertThat(gs.rows().get(2).losses()).isEqualTo(3);
        assertThat(gs.rows().get(2).setsWon()).isEqualTo(22);
        assertThat(gs.rows().get(2).setsLost()).isEqualTo(20);
        assertThat(gs.rows().get(2).setRatio()).isEqualTo(1.10);

        assertThat(gs.rows().get(3).rank()).isEqualTo(4);
        assertThat(gs.rows().get(3).entryId()).isEqualTo(1L);
        assertThat(gs.rows().get(3).wins()).isEqualTo(3);
        assertThat(gs.rows().get(3).losses()).isEqualTo(3);
        assertThat(gs.rows().get(3).setsWon()).isEqualTo(22);
        assertThat(gs.rows().get(3).setsLost()).isEqualTo(20);
        assertThat(gs.rows().get(3).setRatio()).isEqualTo(1.10);

        assertThat(gs.rows().get(4).rank()).isEqualTo(5);
        assertThat(gs.rows().get(4).entryId()).isEqualTo(5L);
        assertThat(gs.rows().get(4).wins()).isEqualTo(3);
        assertThat(gs.rows().get(4).losses()).isEqualTo(3);
        assertThat(gs.rows().get(4).setsWon()).isEqualTo(21);
        assertThat(gs.rows().get(4).setsLost()).isEqualTo(21);
        assertThat(gs.rows().get(4).setRatio()).isEqualTo(1.00);
    }

    @Test
    void groupAScenario_walkoverDirectMatchAlsoResolvesIdenticalRecord() {
        Group g = group(11, "A조-기권승");
        List<CompetitionEntry> entries = List.of(
            entry(101L, 11, 1),
            entry(102L, 11, 2),
            entry(1L, 11, 3),
            entry(13L, 11, 4),
            entry(5L, 11, 5),
            entry(106L, 11, 6),
            entry(107L, 11, 7)
        );
        Map<Long, String> names = Map.of(
            101L, "Top1", 102L, "Top2", 1L, "1팀", 13L, "13팀", 5L, "5팀", 106L, "Bot1", 107L, "Bot2"
        );

        StandingsResponse.GroupStanding gs = compute(g, entries, names, buildGroupAScenarioMatches(11, Status.WALKOVER));

        assertThat(gs.tieUnresolved()).isFalse();
        assertThat(gs.rows().get(2).entryId()).isEqualTo(13L);
        assertThat(gs.rows().get(2).rank()).isEqualTo(3);
        assertThat(gs.rows().get(3).entryId()).isEqualTo(1L);
        assertThat(gs.rows().get(3).rank()).isEqualTo(4);
        assertThat(gs.rows().get(4).entryId()).isEqualTo(5L);
        assertThat(gs.rows().get(4).rank()).isEqualTo(5);
    }

    @Test
    void groupBScenario_differentOverallSetRecordsKeepExistingMiniLeagueRule() {
        // 3 teams tied at 2W 2L:
        //   4팀 (id=4): overall 19:16 (1.19)
        //   8팀 (id=8): overall 20:15 (1.33)
        //   9팀 (id=9): overall 18:17 (1.06)
        // Mini-league among {4, 8, 9}:
        //   4팀 3 : 4 8팀 (8팀 wins direct match)
        //   4팀 6 : 1 9팀 (4팀 wins)
        //   9팀 5 : 2 8팀 (9팀 wins)
        //   -> Sub-match set ratios: 4팀 9/5 (1.80) > 8팀 6/8 (0.75) = 9팀 6/8 (0.75)
        // Because 4팀 (19:16) and 8팀 (20:15) have DIFFERENT overall setsWon/setsLost/setRatio,
        // existing mini-league tie-break must be preserved (4팀 stays ahead of 8팀).
        Group g = group(20, "B조");
        List<CompetitionEntry> entries = List.of(
            entry(201L, 20, 1),
            entry(4L, 20, 2),
            entry(8L, 20, 3),
            entry(9L, 20, 4),
            entry(205L, 20, 5)
        );
        Map<Long, String> names = Map.of(201L, "Top", 4L, "4팀", 8L, "8팀", 9L, "9팀", 205L, "Bot");

        int id = 1;
        List<Match> ms = List.of(
            // Mini-league among 4, 8, 9
            match(id++, 20, 4L, 8L, 3, 4, Status.COMPLETED),
            match(id++, 20, 4L, 9L, 6, 1, Status.COMPLETED),
            match(id++, 20, 9L, 8L, 5, 2, Status.COMPLETED),
            // 4팀 vs Top/Bot -> +10/-11 => total 19:16? Wait: 9+10=19, 5+11=16?
            // Let's make Top beat 4팀 (3:4 -> 4팀 +3/-4) and 4팀 beat Bot (7:0? or 7+3=10, 4+0=4 -> 19:9).
            // Use 10-set-like or valid scores:
            // Top vs 4팀: 5:2 (+2/-5), 4팀 vs Bot: 8:6? Wait: keep normal scores:
            // Actually 4팀 mini-league is 9:5. Against Top (loss 3:7? -> 12:12), against Bot (win 7:4 -> 19:16).
            match(id++, 20, 201L, 4L, 7, 3, Status.COMPLETED),
            match(id++, 20, 4L, 205L, 7, 4, Status.COMPLETED),
            // 8팀 mini-league is 6:8. Against Top (loss 4:5 -> 10:13), against Bot (win 10:2 -> 20:15).
            match(id++, 20, 201L, 8L, 5, 4, Status.COMPLETED),
            match(id++, 20, 8L, 205L, 10, 2, Status.COMPLETED),
            // 9팀 mini-league is 6:8. Against Top (loss 4:5 -> 10:13), against Bot (win 8:4 -> 18:17).
            match(id++, 20, 201L, 9L, 5, 4, Status.COMPLETED),
            match(id++, 20, 9L, 205L, 8, 4, Status.COMPLETED),
            // Top vs Bot
            match(id++, 20, 201L, 205L, 5, 0, Status.COMPLETED)
        );

        StandingsResponse.GroupStanding gs = compute(g, entries, names, ms);

        // Rank 1: Top (4W), Rank 2: 4팀 (19:16, mini-league 9/5), Ranks 3-4: 8팀 (20:15) & 9팀 (18:17)
        assertThat(gs.rows().get(0).entryId()).isEqualTo(201L);
        assertThat(gs.rows().get(1).entryId()).isEqualTo(4L);
        assertThat(gs.rows().get(1).rank()).isEqualTo(2);
        assertThat(gs.rows().get(1).setsWon()).isEqualTo(19);
        assertThat(gs.rows().get(1).setsLost()).isEqualTo(16);
        assertThat(gs.rows().get(2).entryId()).isEqualTo(8L);
        assertThat(gs.rows().get(2).setsWon()).isEqualTo(20);
        assertThat(gs.rows().get(2).setsLost()).isEqualTo(15);
    }

    @Test
    void unfinishedDirectMatch_preservesExistingRankingAndTieHandling() {
        // 1팀 and 13팀 have identical overall record (2W 1L, 11:8) and are tied/adjacent in the 2W bucket,
        // while their direct match (1팀 vs 13팀) is still SCHEDULED.
        // 1팀 beat 5팀 5:2, 13팀 beat 5팀 4:3 -> existing sub-match ratio puts 1팀 (5/2) > 13팀 (4/3).
        Group g = group(30, "미완료조");
        List<CompetitionEntry> entries = List.of(
            entry(1L, 30, 1),
            entry(13L, 30, 2),
            entry(5L, 30, 3),
            entry(301L, 30, 4),
            entry(302L, 30, 5)
        );
        Map<Long, String> names = Map.of(1L, "1팀", 13L, "13팀", 5L, "5팀", 301L, "Top", 302L, "Bot");

        int id = 1;
        List<Match> ms = List.of(
            // Direct match between 1팀 and 13팀 is NOT completed yet
            match(id++, 30, 1L, 13L, 0, 0, Status.SCHEDULED),
            // Both beat 5팀 (who is in a different wins bucket: 0W) — wait, put 5팀 in SAME 2W bucket!
            // 1팀 beats 5팀 5:2, 5팀 beats 13팀 4:3? Then 13팀 has 0 sub-wins.
            // Better: 1팀 beats 5팀 5:2 (1 sub-win), 13팀 beats 5팀 4:3 (1 sub-win), 5팀 beats Top & Bot (2W total)!
            match(id++, 30, 1L, 5L, 5, 2, Status.COMPLETED),
            match(id++, 30, 13L, 5L, 4, 3, Status.COMPLETED),
            // 1팀 vs Top/Bot: loses to Top 2:5, beats Bot 4:1 -> total 2W 1L, 11:8
            match(id++, 30, 301L, 1L, 5, 2, Status.COMPLETED),
            match(id++, 30, 1L, 302L, 4, 1, Status.COMPLETED),
            // 13팀 vs Top/Bot: loses to Top 3:4, beats Bot 4:1 -> total 2W 1L, 11:8
            match(id++, 30, 301L, 13L, 4, 3, Status.COMPLETED),
            match(id++, 30, 13L, 302L, 4, 1, Status.COMPLETED),
            // 5팀 beats Top & Bot -> total 2W 2L, 13:13
            match(id++, 30, 5L, 301L, 4, 2, Status.COMPLETED),
            match(id++, 30, 5L, 302L, 4, 2, Status.COMPLETED),
            // Top beats Bot -> Top has 3W 1L (rank 1, separate bucket)
            match(id++, 30, 301L, 302L, 5, 0, Status.COMPLETED)
        );

        StandingsResponse.GroupStanding gs = compute(g, entries, names, ms);

        // Top is rank 1 (3W). In 2W bucket, 1팀 and 13팀 both have 2W 1L (11:8),
        // but their direct match is SCHEDULED -> existing mini-league order kept (1팀 rank 2 > 13팀 rank 3)
        assertThat(gs.rows().get(0).entryId()).isEqualTo(301L);
        assertThat(gs.rows().get(0).rank()).isEqualTo(1);
        assertThat(gs.rows().get(1).entryId()).isEqualTo(1L);
        assertThat(gs.rows().get(1).rank()).isEqualTo(2);
        assertThat(gs.rows().get(2).entryId()).isEqualTo(13L);
        assertThat(gs.rows().get(2).rank()).isEqualTo(3);
    }

    @Test
    void threeWayCyclicIdenticalTie_remainsUnresolved() {
        Group g = group(40, "3자순환동률");
        List<CompetitionEntry> entries = List.of(
            entry(1L, 40, 1),
            entry(2L, 40, 2),
            entry(3L, 40, 3)
        );
        Map<Long, String> names = Map.of(1L, "A", 2L, "B", 3L, "C");

        List<Match> ms = List.of(
            match(1, 40, 1L, 2L, 3, 0, Status.COMPLETED),
            match(2, 40, 2L, 3L, 3, 0, Status.COMPLETED),
            match(3, 40, 3L, 1L, 3, 0, Status.COMPLETED)
        );

        StandingsResponse.GroupStanding gs = compute(g, entries, names, ms);

        assertThat(gs.tieUnresolved()).isTrue();
        assertThat(gs.rows()).allMatch(r -> r.rank() == 1);
    }
}
