package com.tabletennis.app.domain.tournament;

import com.tabletennis.app.common.exception.ApiException;
import com.tabletennis.app.domain.tournament.dto.TournamentRuleRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.List;
import java.util.Optional;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TournamentRuleUnitTest {
    @Mock TournamentRuleRepository repository;
    @Mock TournamentService tournaments;
    @InjectMocks TournamentRuleService service;

    @Test
    void returnsDefaultRuleWhenNoneSaved() {
        when(tournaments.require(2026, 1)).thenReturn(new Tournament());
        when(repository.findById(new TournamentId(2026, 1))).thenReturn(Optional.empty());

        var res = service.get(2026, 1);
        assertThat(res.bestOf()).isEqualTo(5);
        assertThat(res.targetScore()).isEqualTo(11);
        assertThat(res.deuceEnabled()).isTrue();
        assertThat(res.timeoutCount()).isEqualTo(1);
        assertThat(res.winPoints()).isEqualTo(2);
        assertThat(res.lossPoints()).isEqualTo(1);
        assertThat(res.tieBreakOrder()).containsExactly("HEAD_TO_HEAD", "SET_DIFF", "POINT_DIFF", "ADMIN");
    }

    @Test
    void rejectsInvalidBestOfValue() {
        when(tournaments.lock(2026, 1)).thenReturn(new Tournament());
        var req = new TournamentRuleRequest(4, 11, true, 1, 2, 1, 0, 0, List.of("HEAD_TO_HEAD"), false);

        assertThatThrownBy(() -> service.update(2026, 1, req))
            .isInstanceOf(ApiException.class)
            .hasMessageContaining("3, 5, 7");
    }

    @Test
    void savesSevenSetRuleSuccessfully() {
        when(tournaments.lock(2026, 1)).thenReturn(new Tournament());
        when(repository.findById(new TournamentId(2026, 1))).thenReturn(Optional.empty());
        when(repository.saveAndFlush(any(TournamentRule.class))).thenAnswer(inv -> inv.getArgument(0));

        var req = new TournamentRuleRequest(7, 21, false, 2, 3, 1, 0, 0, List.of("SET_DIFF", "POINT_DIFF"), true);
        var res = service.update(2026, 1, req);

        assertThat(res.bestOf()).isEqualTo(7);
        assertThat(res.targetScore()).isEqualTo(21);
        assertThat(res.deuceEnabled()).isFalse();
        assertThat(res.timeoutCount()).isEqualTo(2);
        assertThat(res.tieBreakOrder()).containsExactly("SET_DIFF", "POINT_DIFF");
        assertThat(res.includeWalkoverInStats()).isTrue();
    }
}
