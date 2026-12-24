package com.tabletennis.app.domain.draw;

import com.tabletennis.app.domain.draw.CompetitionDrawService.PlayerSeed;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;

class TeamAutoFormationUnitTest {

    @Test
    void computeAutoTeamSizesHandlesValidAndInvalidCounts() {
        // Invalid counts (< 8 or cannot partition into 4~5 member teams)
        for (int invalid : List.of(0, 1, 2, 3, 4, 5, 6, 7, 11)) {
            assertThat(CompetitionDrawService.computeAutoTeamSizes(invalid))
                .as("count=%d should not be auto-formable", invalid)
                .isEmpty();
        }

        assertThat(CompetitionDrawService.computeAutoTeamSizes(8)).contains(List.of(4, 4));
        assertThat(CompetitionDrawService.computeAutoTeamSizes(9)).contains(List.of(5, 4));
        assertThat(CompetitionDrawService.computeAutoTeamSizes(10)).contains(List.of(5, 5));
        assertThat(CompetitionDrawService.computeAutoTeamSizes(12)).contains(List.of(4, 4, 4));
        assertThat(CompetitionDrawService.computeAutoTeamSizes(13)).contains(List.of(5, 4, 4));

        // 55 -> 5 x 11
        List<Integer> sizes55 = CompetitionDrawService.computeAutoTeamSizes(55).orElseThrow();
        assertThat(sizes55).hasSize(11);
        assertThat(sizes55).allMatch(s -> s == 5);
        assertThat(sizes55.stream().mapToInt(Integer::intValue).sum()).isEqualTo(55);

        // 53 -> 5 x 9 + 4 x 2
        List<Integer> sizes53 = CompetitionDrawService.computeAutoTeamSizes(53).orElseThrow();
        assertThat(sizes53).hasSize(11);
        assertThat(sizes53.stream().filter(s -> s == 5).count()).isEqualTo(9);
        assertThat(sizes53.stream().filter(s -> s == 4).count()).isEqualTo(2);
        assertThat(sizes53.stream().mapToInt(Integer::intValue).sum()).isEqualTo(53);
    }

    @Test
    void assignAutoTeamsBalancesSkillWithSnakeDraftAndSpreadsClubs() {
        List<PlayerSeed> players = new ArrayList<>();
        // 10 players: skillRank 1..10, alternating clubs so clubs can be evenly spread
        String[] clubs = {"마포클럽", "마포클럽", "서대문클럽", "서대문클럽", "용산클럽", "용산클럽", "강남클럽", "강남클럽", "마포클럽", "마포클럽"};
        for (int i = 0; i < 10; i++) {
            players.add(new PlayerSeed(
                i + 1L,
                i + 1,
                100L + i,
                "선수" + (i + 1),
                i + 1,
                clubs[i],
                "CONFIRMED",
                null
            ));
        }

        List<Integer> sizes = CompetitionDrawService.computeAutoTeamSizes(10).orElseThrow();
        List<List<PlayerSeed>> teams = CompetitionDrawService.assignAutoTeams(players, sizes);

        assertThat(teams).hasSize(2);
        assertThat(teams.get(0)).hasSize(5);
        assertThat(teams.get(1)).hasSize(5);

        // All 10 unique members assigned
        Set<Long> allAssigned = new HashSet<>();
        teams.forEach(t -> t.forEach(p -> allAssigned.add(p.memberId())));
        assertThat(allAssigned).hasSize(10);

        // Skill sum balance: total sum 1..10 = 55 -> teams should be very close (e.g. 27 vs 28)
        int sum0 = teams.get(0).stream().mapToInt(PlayerSeed::skillRank).sum();
        int sum1 = teams.get(1).stream().mapToInt(PlayerSeed::skillRank).sum();
        assertThat(Math.abs(sum0 - sum1)).isLessThanOrEqualTo(3);

        // Same-club spread: 4 마포클럽 players -> 2 in team 0, 2 in team 1
        long mapo0 = teams.get(0).stream().filter(p -> "마포클럽".equals(p.clubName())).count();
        long mapo1 = teams.get(1).stream().filter(p -> "마포클럽".equals(p.clubName())).count();
        assertThat(mapo0).isEqualTo(2);
        assertThat(mapo1).isEqualTo(2);
    }

    @Test
    void assignAutoTeamsHandles53PlayersAcross11Teams() {
        List<PlayerSeed> players = new ArrayList<>();
        String[] clubs = {"A클럽", "B클럽", "C클럽", "D클럽", "E클럽", "F클럽"};
        for (int i = 0; i < 53; i++) {
            players.add(new PlayerSeed(
                i + 1L,
                i + 1,
                1000L + i,
                "P" + (i + 1),
                (i % 10) + 1,
                clubs[i % clubs.length],
                "CONFIRMED",
                null
            ));
        }

        List<Integer> sizes = CompetitionDrawService.computeAutoTeamSizes(53).orElseThrow();
        List<List<PlayerSeed>> teams = CompetitionDrawService.assignAutoTeams(players, sizes);

        assertThat(teams).hasSize(11);
        assertThat(teams.stream().mapToInt(List::size).sum()).isEqualTo(53);
        for (int i = 0; i < 11; i++) {
            assertThat(teams.get(i)).hasSize(sizes.get(i));
        }
        Set<Long> uniqueIds = new HashSet<>();
        teams.forEach(t -> t.forEach(p -> uniqueIds.add(p.memberId())));
        assertThat(uniqueIds).hasSize(53);
    }
}
