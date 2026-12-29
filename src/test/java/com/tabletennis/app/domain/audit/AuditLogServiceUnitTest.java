package com.tabletennis.app.domain.audit;

import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.group.Group;
import com.tabletennis.app.domain.group.GroupRepository;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchRepository;
import com.tabletennis.app.domain.setscore.SetScore;
import com.tabletennis.app.domain.setscore.SetScoreRepository;
import com.tabletennis.app.domain.tournament.Tournament;
import com.tabletennis.app.domain.tournament.TournamentId;
import com.tabletennis.app.domain.tournament.TournamentRepository;
import com.tabletennis.app.domain.user.User;
import com.tabletennis.app.domain.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuditLogServiceUnitTest {
    @Mock AuditLogRepository repository;
    @Mock TournamentRepository tournaments;
    @Mock UserRepository users;
    @Mock CompetitionRepository competitions;
    @Mock GroupRepository groups;
    @Mock MatchRepository matches;
    @Mock SetScoreRepository setScores;

    @InjectMocks AuditLogService auditLogService;

    @Test
    void listResolvesTargetLabelsWhilePreservingOriginalTarget() {
        TournamentId tid = new TournamentId(2026, 1);
        Tournament tournament = new Tournament();
        tournament.setId(tid);
        tournament.setTournamentName("2026 봄 탁구대회");

        Competition singles = new Competition();
        singles.setCompetitionId(10);
        singles.setCompetitionName("남자단식");

        Competition team = new Competition();
        team.setCompetitionId(20);
        team.setCompetitionName("단체전");

        Group groupB = new Group();
        groupB.setGroupId(54);
        groupB.setCompetitionId(10);
        groupB.setGroupName("B조");

        Group teamGroup1 = new Group();
        teamGroup1.setGroupId(55);
        teamGroup1.setCompetitionId(20);
        teamGroup1.setGroupName("1조");

        Match semiFinal = new Match();
        semiFinal.setMatchId(101);
        semiFinal.setCompetitionId(10);
        semiFinal.setRoundLabel("4강");
        semiFinal.setMatchRound(2);
        semiFinal.setMatchNumber(1);

        Match roundOnly = new Match();
        roundOnly.setMatchId(102);
        roundOnly.setCompetitionId(10);
        roundOnly.setMatchRound(1);
        roundOnly.setMatchNumber(2);

        Match groupMatch = new Match();
        groupMatch.setMatchId(103);
        groupMatch.setCompetitionId(10);
        groupMatch.setGroupId(54);
        groupMatch.setMatchNumber(3);

        SetScore set2 = new SetScore();
        set2.setSetId(201);
        set2.setMatchId(101);
        set2.setSetNumber(2);

        User player = new User();
        player.setUserId(7);
        player.setUserName("hong");
        player.setRealName("홍길동");

        User userNameOnly = new User();
        userNameOnly.setUserId(8);
        userNameOnly.setUserName("kim_tt");
        userNameOnly.setRealName("  ");

        List<AuditLog> logs = List.of(
            log(1L, "GROUP_FINALIZE", "group:54"),
            log(2L, "GROUP_UNFINALIZE", "group:55"),
            log(3L, "BRACKET_GENERATE", "competition:10"),
            log(4L, "MATCH_STATUS_CHANGE", "match:101"),
            log(5L, "MATCH_STATUS_CHANGE", "match:102"),
            log(6L, "MATCH_STATUS_CHANGE", "match:103"),
            log(7L, "MATCH_SCORE_UPDATE", "match:101/set:201"),
            log(8L, "MATCH_SCORE_UPDATE", "match:101/set:999"),
            log(9L, "GROUP_MOVE_PARTICIPANT", "user:7"),
            log(10L, "GROUP_MOVE_PARTICIPANT", "user:8"),
            log(11L, "TOURNAMENT_FINALIZE", "tournament:2026/1"),
            log(12L, "GROUP_FINALIZE", "group:9999"),
            log(13L, "CUSTOM", "unknown:abc"),
            log(14L, "CUSTOM", "group:notanumber")
        );

        when(tournaments.findById(tid)).thenReturn(Optional.of(tournament));
        when(repository.findByTournamentYearAndTournamentIdOrderByCreatedAtDescIdDesc(eq(2026), eq(1), any(Pageable.class)))
            .thenReturn(new PageImpl<>(logs));
        when(matches.findAllById(anyIterable())).thenReturn(List.of(semiFinal, roundOnly, groupMatch));
        when(setScores.findAllById(anyIterable())).thenReturn(List.of(set2));
        when(groups.findAllById(anyIterable())).thenReturn(List.of(groupB, teamGroup1));
        when(competitions.findAllById(anyIterable())).thenReturn(List.of(singles, team));
        when(users.findAllById(anyIterable())).thenReturn(List.of(player, userNameOnly));

        var response = auditLogService.list(2026, 1, 1, 20);
        Map<Long, AuditLogService.AuditLogResponse> byId = response.data().stream()
            .collect(Collectors.toMap(AuditLogService.AuditLogResponse::id, Function.identity()));

        assertThat(byId.get(1L).target()).isEqualTo("group:54");
        assertThat(byId.get(1L).targetLabel()).isEqualTo("남자단식 · B조");

        assertThat(byId.get(2L).target()).isEqualTo("group:55");
        assertThat(byId.get(2L).targetLabel()).isEqualTo("단체전 · 1조");

        assertThat(byId.get(3L).target()).isEqualTo("competition:10");
        assertThat(byId.get(3L).targetLabel()).isEqualTo("남자단식");

        assertThat(byId.get(4L).target()).isEqualTo("match:101");
        assertThat(byId.get(4L).targetLabel()).isEqualTo("남자단식 4강 1경기");

        assertThat(byId.get(5L).target()).isEqualTo("match:102");
        assertThat(byId.get(5L).targetLabel()).isEqualTo("남자단식 1R 2경기");

        assertThat(byId.get(6L).target()).isEqualTo("match:103");
        assertThat(byId.get(6L).targetLabel()).isEqualTo("남자단식 · B조 3경기");

        assertThat(byId.get(7L).target()).isEqualTo("match:101/set:201");
        assertThat(byId.get(7L).targetLabel()).isEqualTo("남자단식 4강 1경기 2세트");

        assertThat(byId.get(8L).target()).isEqualTo("match:101/set:999");
        assertThat(byId.get(8L).targetLabel()).isEqualTo("남자단식 4강 1경기");

        assertThat(byId.get(9L).target()).isEqualTo("user:7");
        assertThat(byId.get(9L).targetLabel()).isEqualTo("홍길동");

        assertThat(byId.get(10L).target()).isEqualTo("user:8");
        assertThat(byId.get(10L).targetLabel()).isEqualTo("kim_tt");

        assertThat(byId.get(11L).target()).isEqualTo("tournament:2026/1");
        assertThat(byId.get(11L).targetLabel()).isEqualTo("2026 봄 탁구대회");

        assertThat(byId.get(12L).target()).isEqualTo("group:9999");
        assertThat(byId.get(12L).targetLabel()).isNull();

        assertThat(byId.get(13L).target()).isEqualTo("unknown:abc");
        assertThat(byId.get(13L).targetLabel()).isNull();

        assertThat(byId.get(14L).target()).isEqualTo("group:notanumber");
        assertThat(byId.get(14L).targetLabel()).isNull();

        // Ensure batch queries are executed once per entity type (no N+1)
        verify(matches, times(1)).findAllById(anyIterable());
        verify(setScores, times(1)).findAllById(anyIterable());
        verify(groups, times(1)).findAllById(anyIterable());
        verify(competitions, times(1)).findAllById(anyIterable());
        verify(users, times(1)).findAllById(anyIterable());
    }

    private AuditLog log(Long id, String action, String target) {
        AuditLog a = new AuditLog();
        a.setId(id);
        a.setTournamentYear(2026);
        a.setTournamentId(1);
        a.setCreatedAt(OffsetDateTime.now());
        a.setActorName("관리자");
        a.setAction(action);
        a.setTarget(target);
        return a;
    }
}
