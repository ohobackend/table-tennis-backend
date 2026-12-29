package com.tabletennis.app.domain.group;

import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.common.util.WinnerSide;
import com.tabletennis.app.domain.audit.AuditLogService;
import com.tabletennis.app.domain.competition.CompetitionGuard;
import com.tabletennis.app.domain.entry.CompetitionEntry;
import com.tabletennis.app.domain.entry.CompetitionEntryRepository;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchParticipantRepository;
import com.tabletennis.app.domain.match.MatchRepository;
import com.tabletennis.app.domain.setscore.SetScoreRepository;
import com.tabletennis.app.domain.standings.CompetitionStandingsService;
import com.tabletennis.app.domain.standings.dto.StandingsResponse;
import com.tabletennis.app.domain.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.jpa.domain.Specification;
import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GroupRankingServiceUnitTest {
    @Mock GroupRepository groups;
    @Mock GroupParticipantRepository participants;
    @Mock MatchRepository matches;
    @Mock MatchParticipantRepository players;
    @Mock SetScoreRepository scores;
    @Mock CompetitionGuard guard;
    @Mock EntityManager em;
    @Mock AuditLogService auditLogs;
    @Mock CompetitionStandingsService standingsService;
    @Mock CompetitionEntryRepository entries;
    @Mock UserRepository userRepository;

    @InjectMocks GroupRankingService groupRankingService;

    @SuppressWarnings("unchecked")
    @Test
    void finalizeGroupForEntryBasedGroupPersistsHeadToHeadResolvedRanks() {
        Group g = new Group();
        g.setGroupId(10);
        g.setCompetitionId(1);
        g.setGroupName("A조");
        g.setIsFinalized("N");

        CompetitionEntry e13 = new CompetitionEntry();
        e13.setEntryId(13L);
        e13.setGroupId(10);
        CompetitionEntry e1 = new CompetitionEntry();
        e1.setEntryId(1L);
        e1.setGroupId(10);
        CompetitionEntry e5 = new CompetitionEntry();
        e5.setEntryId(5L);
        e5.setGroupId(10);

        Match completed = new Match();
        completed.setMatchId(1);
        completed.setGroupId(10);
        completed.setStatus(Status.COMPLETED);
        completed.setWinnerSide(WinnerSide.SIDE_B);

        StandingsResponse.GroupStanding standing = new StandingsResponse.GroupStanding(
            10, "A조", false, false,
            List.of(
                new StandingsResponse.StandingRow(1, 13L, "13팀", 6, 3, 0, 3, 22, 20, 1.10, "1.10", "CONFIRMED"),
                new StandingsResponse.StandingRow(2, 1L, "1팀", 6, 3, 0, 3, 22, 20, 1.10, "1.10", "CONFIRMED"),
                new StandingsResponse.StandingRow(3, 5L, "5팀", 6, 3, 0, 3, 21, 21, 1.00, "1.00", "CONFIRMED")
            )
        );

        when(guard.group(10)).thenReturn(g);
        when(groups.findById(10)).thenReturn(Optional.of(g));
        when(matches.findAll(any(Specification.class))).thenReturn(List.of(completed));
        when(participants.findAll(any(Specification.class))).thenReturn(List.of());
        when(standingsService.computeGroupStanding(g)).thenReturn(standing);
        when(entries.findByGroupIdOrderByGroupOrderAscEntryNoAsc(10)).thenReturn(List.of(e13, e1, e5));

        List<GroupRankingService.Row> finalized = groupRankingService.finalizeGroup(
            10, new GroupRankingService.Finalize(null, null)
        );

        assertThat(g.getIsFinalized()).isEqualTo("Y");
        assertThat(e13.getGroupRank()).isEqualTo(1);
        assertThat(e1.getGroupRank()).isEqualTo(2);
        assertThat(e5.getGroupRank()).isEqualTo(3);
        assertThat(finalized).extracting(GroupRankingService.Row::entryId).containsExactly(13L, 1L, 5L);
        assertThat(finalized).extracting(GroupRankingService.Row::isTied).containsOnly(false);
    }
}
