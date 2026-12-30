package com.tabletennis.app.domain.award;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.common.exception.ErrorCode;
import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.common.util.WinnerSide;
import com.tabletennis.app.domain.award.dto.AwardsSaveRequest;
import com.tabletennis.app.domain.award.dto.CompetitionAwardsResponse;
import com.tabletennis.app.domain.competition.Competition;
import com.tabletennis.app.domain.competition.CompetitionGuard;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.entry.CompetitionEntry;
import com.tabletennis.app.domain.entry.CompetitionEntryRepository;
import com.tabletennis.app.domain.entry.CompetitionEntryService;
import com.tabletennis.app.domain.entry.dto.EntryResponse;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CompetitionAwardServiceUnitTest {
    @Mock CompetitionAwardRepository awardRepository;
    @Mock CompetitionRepository competitionRepository;
    @Mock CompetitionGuard competitionGuard;
    @Mock CompetitionEntryRepository entryRepository;
    @Mock CompetitionEntryService entryService;
    @Mock MatchRepository matchRepository;

    @InjectMocks CompetitionAwardService awardService;

    private static Competition competition(int id) {
        Competition c = new Competition();
        c.setCompetitionId(id);
        c.setCompetitionName("남자6부(오픈)");
        c.setAwardsConfirmed(false);
        c.setAwardsManuallyManaged(false);
        return c;
    }

    private static CompetitionEntry entry(long entryId, int competitionId, boolean attended, Integer groupId) {
        CompetitionEntry e = new CompetitionEntry();
        e.setEntryId(entryId);
        e.setCompetitionId(competitionId);
        e.setEntryNo((int) entryId);
        e.setAttended(attended);
        e.setGroupId(groupId);
        return e;
    }

    private static EntryResponse entryResponse(long entryId, String name) {
        return new EntryResponse(
            entryId, (int) entryId, "INDIVIDUAL", "MANUAL", null, null,
            name, List.of(), "6부", "AGOT", "CONFIRMED", null, true, null
        );
    }

    private static Match knockoutMatch(
        int matchId, int round, int matchNumber, String roundLabel,
        Long sideA, Long sideB, Status status, WinnerSide winnerSide, Integer nextMatchId
    ) {
        Match m = new Match();
        m.setMatchId(matchId);
        m.setCompetitionId(1);
        m.setStage("KNOCKOUT");
        m.setMatchRound(round);
        m.setMatchNumber(matchNumber);
        m.setRoundLabel(roundLabel);
        m.setSideAEntryId(sideA);
        m.setSideBEntryId(sideB);
        m.setStatus(status);
        m.setWinnerSide(winnerSide);
        m.setNextMatchId(nextMatchId);
        m.setIsBye("N");
        return m;
    }

    private void stubEntryResponses(Map<Long, String> names) {
        when(entryRepository.findAllById(anyIterable())).thenAnswer(inv -> {
            List<CompetitionEntry> list = new ArrayList<>();
            for (Object idObj : (Iterable<?>) inv.getArgument(0)) {
                long id = (Long) idObj;
                list.add(entry(id, 1, true, 10));
            }
            return list;
        });
        when(entryService.toResponses(anyList())).thenAnswer(inv -> {
            List<CompetitionEntry> entries = inv.getArgument(0);
            return entries.stream()
                .map(e -> entryResponse(e.getEntryId(), names.getOrDefault(e.getEntryId(), "선수" + e.getEntryId())))
                .toList();
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void getAwardsAutoDerivesFromCompletedSemifinalsAndFinal() {
        Competition c = competition(1);
        when(competitionRepository.findById(1)).thenReturn(Optional.of(c));
        when(awardRepository.findByCompetitionIdOrderByPlaceAscAwardIdAsc(1)).thenReturn(List.of());

        Match sf1 = knockoutMatch(101, 1, 1, "4강", 10L, 30L, Status.COMPLETED, WinnerSide.SIDE_A, 103);
        Match sf2 = knockoutMatch(102, 1, 2, "4강", 20L, 40L, Status.WALKOVER, WinnerSide.SIDE_A, 103);
        Match fin = knockoutMatch(103, 2, 1, "결승", 10L, 20L, Status.COMPLETED, WinnerSide.SIDE_A, null);

        when(matchRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(sf1, sf2, fin));
        stubEntryResponses(Map.of(10L, "우승자", 20L, "준우승자", 30L, "4강패자1", 40L, "4강패자2"));

        CompetitionAwardsResponse res = awardService.getAwards(1);

        assertThat(res.confirmed()).isFalse();
        assertThat(res.awards()).hasSize(4);
        assertThat(res.awards().get(0).place()).isEqualTo(1);
        assertThat(res.awards().get(0).placeLabel()).isEqualTo("우승");
        assertThat(res.awards().get(0).entryId()).isEqualTo(10L);
        assertThat(res.awards().get(0).awardId()).isNull();

        assertThat(res.awards().get(1).place()).isEqualTo(2);
        assertThat(res.awards().get(1).placeLabel()).isEqualTo("준우승");
        assertThat(res.awards().get(1).entryId()).isEqualTo(20L);

        assertThat(res.awards().get(2).place()).isEqualTo(3);
        assertThat(res.awards().get(2).placeLabel()).isEqualTo("공동 3위");
        assertThat(res.awards().get(2).entryId()).isEqualTo(30L);

        assertThat(res.awards().get(3).place()).isEqualTo(3);
        assertThat(res.awards().get(3).placeLabel()).isEqualTo("공동 3위");
        assertThat(res.awards().get(3).entryId()).isEqualTo(40L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getAwardsUsesThirdPlaceMatchWinnerWhenPresent() {
        Competition c = competition(1);
        when(competitionRepository.findById(1)).thenReturn(Optional.of(c));
        when(awardRepository.findByCompetitionIdOrderByPlaceAscAwardIdAsc(1)).thenReturn(List.of());

        Match sf1 = knockoutMatch(101, 1, 1, "4강", 10L, 30L, Status.COMPLETED, WinnerSide.SIDE_A, 103);
        Match sf2 = knockoutMatch(102, 1, 2, "4강", 20L, 40L, Status.COMPLETED, WinnerSide.SIDE_A, 103);
        Match fin = knockoutMatch(103, 2, 1, "결승", 10L, 20L, Status.COMPLETED, WinnerSide.SIDE_B, null);
        Match third = knockoutMatch(104, 2, 2, "3/4위전", 30L, 40L, Status.COMPLETED, WinnerSide.SIDE_B, null);

        when(matchRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(sf1, sf2, fin, third));
        stubEntryResponses(Map.of(10L, "선수A", 20L, "선수B", 30L, "선수C", 40L, "선수D"));

        CompetitionAwardsResponse res = awardService.getAwards(1);

        assertThat(res.confirmed()).isFalse();
        assertThat(res.awards()).hasSize(3);
        assertThat(res.awards().get(0).entryId()).isEqualTo(20L);
        assertThat(res.awards().get(1).entryId()).isEqualTo(10L);
        assertThat(res.awards().get(2).place()).isEqualTo(3);
        assertThat(res.awards().get(2).placeLabel()).isEqualTo("3위");
        assertThat(res.awards().get(2).entryId()).isEqualTo(40L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getAwardsReturnsEmptyWhenFinalOrSemifinalNotFinished() {
        Competition c = competition(1);
        when(competitionRepository.findById(1)).thenReturn(Optional.of(c));
        when(awardRepository.findByCompetitionIdOrderByPlaceAscAwardIdAsc(1)).thenReturn(List.of());

        Match sf1 = knockoutMatch(101, 1, 1, "4강", 10L, 30L, Status.COMPLETED, WinnerSide.SIDE_A, 103);
        Match sf2 = knockoutMatch(102, 1, 2, "4강", 20L, 40L, Status.IN_PROGRESS, null, 103);
        Match fin = knockoutMatch(103, 2, 1, "결승", 10L, null, Status.SCHEDULED, null, null);

        when(matchRepository.findAll(any(Specification.class), any(Sort.class))).thenReturn(List.of(sf1, sf2, fin));

        CompetitionAwardsResponse res = awardService.getAwards(1);

        assertThat(res.confirmed()).isFalse();
        assertThat(res.awards()).isEmpty();
    }

    @Test
    void getAwardsRespectsExplicitEmptyUnconfirmedStateWithoutReDeriving() {
        Competition c = competition(1);
        c.setAwardsConfirmed(false);
        c.setAwardsManuallyManaged(true);

        when(competitionRepository.findById(1)).thenReturn(Optional.of(c));
        when(awardRepository.findByCompetitionIdOrderByPlaceAscAwardIdAsc(1)).thenReturn(List.of());

        CompetitionAwardsResponse res = awardService.getAwards(1);

        assertThat(res.confirmed()).isFalse();
        assertThat(res.awards()).isEmpty();
        verifyNoInteractions(matchRepository);
    }

    @Test
    void saveAwardsAllowsEmptyArrayAndUnconfirmedState() {
        Competition c = competition(1);
        c.setAwardsConfirmed(true);
        c.setAwardsManuallyManaged(true);
        when(competitionGuard.lock(1)).thenReturn(c);

        CompetitionAwardsResponse res = awardService.saveAwards(1, new AwardsSaveRequest(List.of(), false));

        assertThat(res.confirmed()).isFalse();
        assertThat(res.awards()).isEmpty();
        assertThat(c.getAwardsConfirmed()).isFalse();
        assertThat(c.getAwardsManuallyManaged()).isTrue();
        verify(awardRepository).deleteByCompetitionId(1);
        verify(competitionRepository).saveAndFlush(c);
        verifyNoInteractions(matchRepository);
    }

    @Test
    @SuppressWarnings("unchecked")
    void saveAwardsRejectsAbsentOrUndrawnEntriesAndAcceptsKnockoutOnlyEntries() {
        Competition c = competition(1);
        when(competitionGuard.lock(1)).thenReturn(c);

        Match fin = knockoutMatch(103, 1, 1, "결승", 10L, 20L, Status.COMPLETED, WinnerSide.SIDE_A, null);
        when(matchRepository.findAll(any(Specification.class))).thenReturn(List.of(fin));

        // 1) Absent entry (attended = false) -> VALIDATION_ERROR
        CompetitionEntry absent = entry(30L, 1, false, 100);
        when(entryRepository.findById(30L)).thenReturn(Optional.of(absent));
        assertThatThrownBy(() -> awardService.saveAwards(
            1, new AwardsSaveRequest(List.of(new AwardsSaveRequest.AwardInputItem(1, 30L)), true)
        ))
            .isInstanceOf(ApiException.class)
            .extracting(ex -> ((ApiException) ex).getCode())
            .isEqualTo(ErrorCode.VALIDATION_ERROR);

        // 2) Attended but not in any group or match -> VALIDATION_ERROR
        CompetitionEntry undrawn = entry(40L, 1, true, null);
        when(entryRepository.findById(40L)).thenReturn(Optional.of(undrawn));
        assertThatThrownBy(() -> awardService.saveAwards(
            1, new AwardsSaveRequest(List.of(new AwardsSaveRequest.AwardInputItem(1, 40L)), true)
        ))
            .isInstanceOf(ApiException.class)
            .extracting(ex -> ((ApiException) ex).getCode())
            .isEqualTo(ErrorCode.VALIDATION_ERROR);

        // 3) Knockout-only entry (groupId == null, but appears in match sideAEntryId) -> succeeds
        CompetitionEntry knockoutOnly = entry(10L, 1, true, null);
        when(entryRepository.findById(10L)).thenReturn(Optional.of(knockoutOnly));
        when(awardRepository.save(any(CompetitionAward.class))).thenAnswer(inv -> {
            CompetitionAward a = inv.getArgument(0);
            a.setAwardId(1L);
            return a;
        });
        stubEntryResponses(Map.of(10L, "우승자"));

        CompetitionAwardsResponse res = awardService.saveAwards(
            1, new AwardsSaveRequest(List.of(new AwardsSaveRequest.AwardInputItem(1, 10L)), true)
        );
        assertThat(res.confirmed()).isTrue();
        assertThat(res.awards()).hasSize(1);
        assertThat(res.awards().get(0).entryId()).isEqualTo(10L);
        assertThat(c.getAwardsManuallyManaged()).isTrue();
    }
}
