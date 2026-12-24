package com.tabletennis.app.domain.draw;

import com.fasterxml.jackson.databind.JsonNode;
import com.tabletennis.app.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class TeamIndividualDrawIntegrationTest extends ApiIntegrationTest {

    private long createMember(String name, String division, String clubName) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("name", name);
        req.put("gender", "M");
        req.put("division", division);
        req.put("clubName", clubName);
        req.put("isLocal", true);
        req.put("isHopeEligible", false);
        return created("/api/v1/members", req).path("memberId").asLong();
    }

    private int createTeamCompetition(JsonNode tournament, String name) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("competitionName", name);
        req.put("eventType", "TEAM");
        req.put("competitionType", "GROUP_STAGE");
        req.put("matchFormat", "TEAM");
        req.put("competitionOrder", 1);
        req.put("hasGroups", "Y");
        req.put("playersPerGroup", 4);
        req.put("status", "SCHEDULED");
        return created(tournamentPath(tournament) + "/competitions", req).path("competitionId").asInt();
    }

    @Test
    void teamCompetitionAllowsIndividualPreRegistrationAndPreventsModeMixing() throws Exception {
        JsonNode t = tournament();
        int compIndividualMode = createTeamCompetition(t, "남자 단체전(개인선등록)");
        int compManualTeamMode = createTeamCompetition(t, "남자 단체전(수동팀)");

        long m1 = createMember("김일번", "1부", "마포클럽");
        long m2 = createMember("이이번", "2부", "서대문클럽");
        long m3 = createMember("박삼번", "3부", "용산클럽");

        // 1. Individual pre-registration in TEAM competition -> 201, entryKind=INDIVIDUAL, teamGenerationType=MANUAL
        JsonNode indEntry = created("/api/v1/competitions/" + compIndividualMode + "/entries",
            Map.of("memberIds", List.of(m1), "attended", true));
        assertThat(indEntry.path("entryKind").asText()).isEqualTo("INDIVIDUAL");
        assertThat(indEntry.path("teamGenerationType").asText()).isEqualTo("MANUAL");
        assertThat(indEntry.path("teamNo").isNull()).isTrue();
        assertThat(indEntry.path("teamName").isNull()).isTrue();

        // Duplicate same member in same competition -> 409
        mvc.perform(body(post("/api/v1/competitions/" + compIndividualMode + "/entries").with(admin()),
            Map.of("memberIds", List.of(m1))))
            .andExpect(status().isConflict());

        // Mixing manual team into individual pre-registration competition -> 409
        mvc.perform(body(post("/api/v1/competitions/" + compIndividualMode + "/entries").with(admin()),
            Map.of("memberIds", List.of(m2, m3))))
            .andExpect(status().isConflict());

        // 2. Manual team registration in another TEAM competition -> 201, entryKind=TEAM, teamGenerationType=MANUAL
        JsonNode teamEntry = created("/api/v1/competitions/" + compManualTeamMode + "/entries",
            Map.of("memberIds", List.of(m1, m2), "attended", true));
        assertThat(teamEntry.path("entryKind").asText()).isEqualTo("TEAM");
        assertThat(teamEntry.path("teamGenerationType").asText()).isEqualTo("MANUAL");

        // Mixing individual into manual-team competition -> 409
        mvc.perform(body(post("/api/v1/competitions/" + compManualTeamMode + "/entries").with(admin()),
            Map.of("memberIds", List.of(m3))))
            .andExpect(status().isConflict());
    }

    @Test
    void autoTeamFormationUsesOnlyAttendedIndividualsAndResetPreservesIndividuals() throws Exception {
        JsonNode t = tournament();
        int compId = createTeamCompetition(t, "오픈 단체전(자동편성)");

        String[] divs = {"1부", "2부", "3부", "4부", "5부", "6부", "7부", "8부", "9부", "1부"};
        String[] clubs = {"A클럽", "A클럽", "B클럽", "B클럽", "C클럽", "C클럽", "D클럽", "D클럽", "E클럽", "E클럽"};
        List<Long> memberIds = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            long mid = createMember("선수" + (i + 1), divs[i], clubs[i]);
            memberIds.add(mid);
            boolean attended = i < 9; // 9 attended, 1 absent
            created("/api/v1/competitions/" + compId + "/entries",
                Map.of("memberIds", List.of(mid), "attended", attended));
        }

        // Before draw: GET /draw reports individualTeamMode & expectedAutoTeamCount=2 ([5, 4])
        var preDrawRes = mvc.perform(get("/api/v1/competitions/" + compId + "/draw"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hasDraw").value(false))
            .andExpect(jsonPath("$.data.individualTeamMode").value(true))
            .andExpect(jsonPath("$.data.attendedIndividualCount").value(9))
            .andExpect(jsonPath("$.data.expectedAutoTeamCount").value(2))
            .andExpect(jsonPath("$.data.autoTeamFormationPossible").value(true))
            .andReturn();
        JsonNode preData = json.readTree(preDrawRes.getResponse().getContentAsString()).path("data");
        assertThat(preData.path("expectedAutoTeamSizes").get(0).asInt()).isEqualTo(5);
        assertThat(preData.path("expectedAutoTeamSizes").get(1).asInt()).isEqualTo(4);

        // Generate draw automatically
        var drawRes = mvc.perform(body(post("/api/v1/competitions/" + compId + "/draw").with(admin()),
            Map.of("format", "ROUND_ROBIN", "bestOf", 5, "tableCount", 2)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hasDraw").value(true))
            .andExpect(jsonPath("$.data.individualTeamMode").value(true))
            .andExpect(jsonPath("$.data.attendedIndividualCount").value(9))
            .andExpect(jsonPath("$.data.attendedEntryCount").value(2))
            .andReturn();

        JsonNode drawData = json.readTree(drawRes.getResponse().getContentAsString()).path("data");
        JsonNode groupEntries = drawData.path("groups").get(0).path("entries");
        assertThat(groupEntries.size()).isEqualTo(2);

        Set<Long> assignedMemberIds = new HashSet<>();
        for (int i = 0; i < 2; i++) {
            JsonNode team = groupEntries.get(i);
            assertThat(team.path("entryKind").asText()).isEqualTo("TEAM");
            assertThat(team.path("teamGenerationType").asText()).isEqualTo("AUTO");
            assertThat(team.path("teamNo").asInt()).isEqualTo(i + 1);
            assertThat(team.path("teamName").asText()).isEqualTo((i + 1) + "팀");
            assertThat(team.path("displayName").asText()).startsWith((i + 1) + "팀 (");
            assertThat(team.path("attended").asBoolean()).isTrue();
            for (JsonNode m : team.path("members")) {
                assignedMemberIds.add(m.path("memberId").asLong());
            }
        }
        // Exactly the 9 attended members assigned; absent 10th member excluded
        assertThat(assignedMemberIds).hasSize(9);
        assertThat(assignedMemberIds).doesNotContain(memberIds.get(9));

        // Filter entries by teamGenerationType
        mvc.perform(get("/api/v1/competitions/" + compId + "/entries?teamGenerationType=AUTO"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2));
        mvc.perform(get("/api/v1/competitions/" + compId + "/entries?teamGenerationType=MANUAL"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(10));

        // Reset draw -> AUTO teams removed, all 10 MANUAL individuals preserved
        mvc.perform(delete("/api/v1/competitions/" + compId + "/draw").with(admin()))
            .andExpect(status().isOk());

        mvc.perform(get("/api/v1/competitions/" + compId + "/entries?teamGenerationType=AUTO"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));
        mvc.perform(get("/api/v1/competitions/" + compId + "/entries?teamGenerationType=MANUAL"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(10));
    }

    @Test
    void manualTeamsSupportsSixAttendedIndividualsAndRespectsCompletedMatchProtection() throws Exception {
        JsonNode t = tournament();
        int compId = createTeamCompetition(t, "소규모 단체전(6명 수동편성)");

        List<Long> mids = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            long mid = createMember("회원" + (i + 1), (i + 1) + "부", "클럽" + (i % 2));
            mids.add(mid);
            created("/api/v1/competitions/" + compId + "/entries",
                Map.of("memberIds", List.of(mid), "attended", true));
        }

        // 1. Auto-formation not possible for 6 players
        mvc.perform(get("/api/v1/competitions/" + compId + "/draw"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.individualTeamMode").value(true))
            .andExpect(jsonPath("$.data.attendedIndividualCount").value(6))
            .andExpect(jsonPath("$.data.autoTeamFormationPossible").value(false))
            .andExpect(jsonPath("$.data.expectedAutoTeamCount").isEmpty());

        mvc.perform(body(post("/api/v1/competitions/" + compId + "/draw").with(admin()),
            Map.of("format", "ROUND_ROBIN")))
            .andExpect(status().isUnprocessableEntity());

        // 2. Duplicate member in manualTeams -> 409
        mvc.perform(body(post("/api/v1/competitions/" + compId + "/draw").with(admin()),
            Map.of("format", "ROUND_ROBIN", "manualTeams", List.of(
                List.of(mids.get(0), mids.get(1), mids.get(2)),
                List.of(mids.get(2), mids.get(3), mids.get(4))
            ))))
            .andExpect(status().isConflict());

        // 3. Valid manualTeams: 3명 + 3명 -> 200 OK
        var manualDrawRes = mvc.perform(body(post("/api/v1/competitions/" + compId + "/draw").with(admin()),
            Map.of("format", "ROUND_ROBIN", "bestOf", 5, "manualTeams", List.of(
                List.of(mids.get(0), mids.get(1), mids.get(2)),
                List.of(mids.get(3), mids.get(4), mids.get(5))
            ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hasDraw").value(true))
            .andExpect(jsonPath("$.data.attendedEntryCount").value(2))
            .andReturn();

        JsonNode drawData = json.readTree(manualDrawRes.getResponse().getContentAsString()).path("data");
        int matchId = drawData.path("groups").get(0).path("matches").get(0).path("matchId").asInt();

        // 4. Complete the match -> protect against reset/regenerate without force=true
        mvc.perform(body(put("/api/v1/matches/" + matchId + "/result").with(admin()), winningSets()))
            .andExpect(status().isOk());

        mvc.perform(delete("/api/v1/competitions/" + compId + "/draw").with(admin()))
            .andExpect(status().isConflict());

        mvc.perform(body(post("/api/v1/competitions/" + compId + "/draw").with(admin()),
            Map.of("format", "ROUND_ROBIN", "manualTeams", List.of(
                List.of(mids.get(0), mids.get(1), mids.get(2)),
                List.of(mids.get(3), mids.get(4), mids.get(5))
            ))))
            .andExpect(status().isConflict());

        // 5. Reset with force=true -> deletes AUTO teams & matches, preserves 6 MANUAL individuals
        mvc.perform(delete("/api/v1/competitions/" + compId + "/draw?force=true").with(admin()))
            .andExpect(status().isOk());

        mvc.perform(get("/api/v1/competitions/" + compId + "/entries?teamGenerationType=AUTO"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(0));
        mvc.perform(get("/api/v1/competitions/" + compId + "/entries?teamGenerationType=MANUAL"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(6));
    }
}
