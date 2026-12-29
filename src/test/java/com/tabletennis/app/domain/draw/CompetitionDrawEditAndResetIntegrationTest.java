package com.tabletennis.app.domain.draw;

import com.fasterxml.jackson.databind.JsonNode;
import com.tabletennis.app.ApiIntegrationTest;
import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.domain.group.Group;
import com.tabletennis.app.domain.group.GroupRepository;
import com.tabletennis.app.domain.match.Match;
import com.tabletennis.app.domain.match.MatchRepository;
import com.tabletennis.app.domain.setscore.SetScore;
import com.tabletennis.app.domain.setscore.SetScoreRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CompetitionDrawEditAndResetIntegrationTest extends ApiIntegrationTest {

    @Autowired private MatchRepository matchRepository;
    @Autowired private SetScoreRepository setScoreRepository;
    @Autowired private GroupRepository groupRepository;

    private long createMember(String name, String clubName) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("name", name);
        req.put("gender", "M");
        req.put("division", "3부");
        req.put("clubName", clubName);
        req.put("isLocal", true);
        req.put("isHopeEligible", false);
        return created("/api/v1/members", req).path("memberId").asLong();
    }

    private int createSinglesCompetition(JsonNode tournament, String name) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("competitionName", name);
        req.put("eventType", "SINGLES");
        req.put("competitionType", "GROUP_STAGE");
        req.put("matchFormat", "SINGLES");
        req.put("competitionOrder", 1);
        req.put("hasGroups", "Y");
        req.put("playersPerGroup", 3);
        req.put("status", "SCHEDULED");
        return created(tournamentPath(tournament) + "/competitions", req).path("competitionId").asInt();
    }

    private List<Long> createEntries(int compId, int count) throws Exception {
        List<Long> entryIds = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            long memberId = createMember("참가자" + i, "클럽" + i);
            JsonNode entry = created("/api/v1/competitions/" + compId + "/entries",
                Map.of("memberIds", List.of(memberId), "attended", true));
            entryIds.add(entry.path("entryId").asLong());
        }
        return entryIds;
    }

    private JsonNode generateGroupKnockoutDraw(int compId, int groupCount) throws Exception {
        var res = mvc.perform(body(post("/api/v1/competitions/" + compId + "/draw").with(admin()),
            Map.of(
                "format", "GROUP_THEN_KNOCKOUT",
                "groupCount", groupCount,
                "qualifyPerGroup", 2,
                "bestOf", 5,
                "tableCount", 2
            )))
            .andExpect(status().isOk())
            .andReturn();
        return json.readTree(res.getResponse().getContentAsString()).path("data");
    }

    @Test
    void deleteDrawSucceedsWhenNoGroupMatchRecordsExist() throws Exception {
        JsonNode t = tournament();
        int compId = createSinglesCompetition(t, "초기화 정상 테스트");
        createEntries(compId, 4);
        generateGroupKnockoutDraw(compId, 2);

        mvc.perform(delete("/api/v1/competitions/" + compId + "/draw").with(admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mvc.perform(get("/api/v1/competitions/" + compId + "/draw"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hasDraw").value(false))
            .andExpect(jsonPath("$.data.groups.length()").value(0))
            .andExpect(jsonPath("$.data.knockout.length()").value(0));
    }

    @Test
    void deleteDrawBlockedWith409WhenGroupMatchRecordsExistEvenWithForceTrue() throws Exception {
        JsonNode t = tournament();

        // Case 1: COMPLETED group match -> 409 for both force=false and force=true
        int compCompleted = createSinglesCompetition(t, "예선완료 초기화차단");
        createEntries(compCompleted, 4);
        JsonNode draw1 = generateGroupKnockoutDraw(compCompleted, 2);
        int groupMatch1 = draw1.path("groups").get(0).path("matches").get(0).path("matchId").asInt();

        mvc.perform(body(put("/api/v1/matches/" + groupMatch1 + "/result").with(admin()),
            Map.of("sideASets", 3, "sideBSets", 1)))
            .andExpect(status().isOk());

        mvc.perform(delete("/api/v1/competitions/" + compCompleted + "/draw").with(admin()))
            .andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/competitions/" + compCompleted + "/draw?force=true").with(admin()))
            .andExpect(status().isConflict());

        // Case 2: IN_PROGRESS group match -> 409 even with force=true
        int compInProgress = createSinglesCompetition(t, "예선진행중 초기화차단");
        createEntries(compInProgress, 4);
        JsonNode draw2 = generateGroupKnockoutDraw(compInProgress, 2);
        int groupMatch2 = draw2.path("groups").get(0).path("matches").get(0).path("matchId").asInt();

        Match m2 = matchRepository.findById(groupMatch2).orElseThrow();
        m2.setStatus(Status.IN_PROGRESS);
        matchRepository.saveAndFlush(m2);

        mvc.perform(delete("/api/v1/competitions/" + compInProgress + "/draw?force=true").with(admin()))
            .andExpect(status().isConflict());

        // Case 3: WALKOVER group match -> 409 even with force=true
        int compWalkover = createSinglesCompetition(t, "예선기권 초기화차단");
        createEntries(compWalkover, 4);
        JsonNode draw3 = generateGroupKnockoutDraw(compWalkover, 2);
        int groupMatch3 = draw3.path("groups").get(0).path("matches").get(0).path("matchId").asInt();

        Match m3 = matchRepository.findById(groupMatch3).orElseThrow();
        m3.setStatus(Status.WALKOVER);
        matchRepository.saveAndFlush(m3);

        mvc.perform(delete("/api/v1/competitions/" + compWalkover + "/draw?force=true").with(admin()))
            .andExpect(status().isConflict());

        // Case 4: SetScore exists on a SCHEDULED group match -> 409 even with force=true
        int compSetScore = createSinglesCompetition(t, "예선세트점수 초기화차단");
        createEntries(compSetScore, 4);
        JsonNode draw4 = generateGroupKnockoutDraw(compSetScore, 2);
        int groupMatch4 = draw4.path("groups").get(0).path("matches").get(0).path("matchId").asInt();

        SetScore ss = new SetScore();
        ss.setMatchId(groupMatch4);
        ss.setSetNumber(1);
        ss.setSideAPoint(11);
        ss.setSideBPoint(7);
        setScoreRepository.saveAndFlush(ss);

        mvc.perform(delete("/api/v1/competitions/" + compSetScore + "/draw?force=true").with(admin()))
            .andExpect(status().isConflict());
    }

    @Test
    void updateDrawGroupsBlockedWith409WhenKnockoutInProgress() throws Exception {
        JsonNode t = tournament();
        int compId = createSinglesCompetition(t, "본선진행중 조편성수정차단");
        createEntries(compId, 4);
        JsonNode draw = generateGroupKnockoutDraw(compId, 2);

        int groupAId = draw.path("groups").get(0).path("groupId").asInt();
        int groupBId = draw.path("groups").get(1).path("groupId").asInt();
        List<Long> aEntries = extractEntryIds(draw.path("groups").get(0).path("entries"));
        List<Long> bEntries = extractEntryIds(draw.path("groups").get(1).path("entries"));

        // Complete all group matches so knockout round 1 is populated
        for (JsonNode g : draw.path("groups")) {
            for (JsonNode m : g.path("matches")) {
                mvc.perform(body(put("/api/v1/matches/" + m.path("matchId").asInt() + "/result").with(admin()),
                    Map.of("sideASets", 3, "sideBSets", 0)))
                    .andExpect(status().isOk());
            }
        }

        // Fetch updated draw to get knockout match ID
        var afterGroupsRes = mvc.perform(get("/api/v1/competitions/" + compId + "/draw"))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode afterGroups = json.readTree(afterGroupsRes.getResponse().getContentAsString()).path("data");
        int koMatchId = afterGroups.path("knockout").get(0).path("matches").get(0).path("matchId").asInt();

        // Mark knockout match as CALLED -> PUT /draw/groups must return 409 with exact message
        Match koMatch = matchRepository.findById(koMatchId).orElseThrow();
        koMatch.setStatus(Status.CALLED);
        matchRepository.saveAndFlush(koMatch);

        Map<String, Object> swapBody = Map.of("groups", List.of(
            Map.of("groupId", groupAId, "entryIds", List.of(aEntries.get(0), bEntries.get(0))),
            Map.of("groupId", groupBId, "entryIds", List.of(bEntries.get(1), aEntries.get(1)))
        ));

        mvc.perform(body(put("/api/v1/competitions/" + compId + "/draw/groups").with(admin()), swapBody))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error.message").value("본선 토너먼트 대진이 진행 중이어서 대진표를 수정할 수 없습니다."));

        // Also verify when knockout match is COMPLETED
        koMatch.setStatus(Status.SCHEDULED);
        matchRepository.saveAndFlush(koMatch);
        mvc.perform(body(put("/api/v1/matches/" + koMatchId + "/result").with(admin()),
            Map.of("sideASets", 3, "sideBSets", 1)))
            .andExpect(status().isOk());

        mvc.perform(body(put("/api/v1/competitions/" + compId + "/draw/groups").with(admin()), swapBody))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error.message").value("본선 토너먼트 대진이 진행 중이어서 대진표를 수정할 수 없습니다."));
    }

    @Test
    void updateDrawGroupsSwapsTeamsAndReordersWithinGroupsAndRebuildsMatches() throws Exception {
        JsonNode t = tournament();
        int compId = createSinglesCompetition(t, "조편성 수정 및 순서변경 테스트");
        createEntries(compId, 6);
        JsonNode initialDraw = generateGroupKnockoutDraw(compId, 2);

        int groupAId = initialDraw.path("groups").get(0).path("groupId").asInt();
        int groupBId = initialDraw.path("groups").get(1).path("groupId").asInt();
        List<Long> aEntries = extractEntryIds(initialDraw.path("groups").get(0).path("entries"));
        List<Long> bEntries = extractEntryIds(initialDraw.path("groups").get(1).path("entries"));
        assertThat(aEntries).hasSize(3);
        assertThat(bEntries).hasSize(3);

        // Mark Group A as finalized to verify it gets unfinalized after edit
        Group groupA = groupRepository.findById(groupAId).orElseThrow();
        groupA.setIsFinalized("Y");
        groupRepository.saveAndFlush(groupA);

        // Non-admin user -> 403 Forbidden
        mvc.perform(body(put("/api/v1/competitions/" + compId + "/draw/groups").with(member(1)),
            Map.of("groups", List.of(
                Map.of("groupId", groupAId, "entryIds", aEntries),
                Map.of("groupId", groupBId, "entryIds", bEntries)
            ))))
            .andExpect(status().isForbidden());

        // Invalid: group with fewer than 2 entries -> 400 Bad Request
        mvc.perform(body(put("/api/v1/competitions/" + compId + "/draw/groups").with(admin()),
            Map.of("groups", List.of(
                Map.of("groupId", groupAId, "entryIds", List.of(aEntries.get(0))),
                Map.of("groupId", groupBId, "entryIds", List.of(aEntries.get(1), aEntries.get(2), bEntries.get(0), bEntries.get(1), bEntries.get(2)))
            ))))
            .andExpect(status().isBadRequest());

        // Invalid: duplicate entryId -> 400 Bad Request
        mvc.perform(body(put("/api/v1/competitions/" + compId + "/draw/groups").with(admin()),
            Map.of("groups", List.of(
                Map.of("groupId", groupAId, "entryIds", List.of(aEntries.get(0), aEntries.get(0), aEntries.get(2))),
                Map.of("groupId", groupBId, "entryIds", bEntries)
            ))))
            .andExpect(status().isBadRequest());

        // Invalid: missing entryId -> 400 Bad Request
        mvc.perform(body(put("/api/v1/competitions/" + compId + "/draw/groups").with(admin()),
            Map.of("groups", List.of(
                Map.of("groupId", groupAId, "entryIds", List.of(aEntries.get(0), aEntries.get(1))),
                Map.of("groupId", groupBId, "entryIds", bEntries)
            ))))
            .andExpect(status().isBadRequest());

        // Valid: Move A[2] <-> B[0] AND reorder within both groups
        List<Long> newA = List.of(bEntries.get(0), aEntries.get(1), aEntries.get(0));
        List<Long> newB = List.of(bEntries.get(2), aEntries.get(2), bEntries.get(1));

        var updateRes = mvc.perform(body(put("/api/v1/competitions/" + compId + "/draw/groups").with(admin()),
            Map.of("groups", List.of(
                Map.of("groupId", groupAId, "entryIds", newA),
                Map.of("groupId", groupBId, "entryIds", newB)
            ))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andReturn();

        JsonNode updatedDraw = json.readTree(updateRes.getResponse().getContentAsString()).path("data");
        assertGroupDrawMatches(updatedDraw, groupAId, newA, groupBId, newB);

        // Verify group finalization was cleared
        Group reloadedA = groupRepository.findById(groupAId).orElseThrow();
        assertThat(reloadedA.getIsFinalized()).isEqualTo("N");
        assertThat(reloadedA.getFinalizedAt()).isNull();

        // Verify GET /draw returns the exact same updated draw
        var getRes = mvc.perform(get("/api/v1/competitions/" + compId + "/draw"))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode fetchedDraw = json.readTree(getRes.getResponse().getContentAsString()).path("data");
        assertGroupDrawMatches(fetchedDraw, groupAId, newA, groupBId, newB);
    }

    private void assertGroupDrawMatches(JsonNode draw, int groupAId, List<Long> expectedA, int groupBId, List<Long> expectedB) {
        JsonNode groupsNode = draw.path("groups");
        assertThat(groupsNode.size()).isEqualTo(2);

        JsonNode gA = groupsNode.get(0);
        JsonNode gB = groupsNode.get(1);
        assertThat(gA.path("groupId").asInt()).isEqualTo(groupAId);
        assertThat(gB.path("groupId").asInt()).isEqualTo(groupBId);

        assertThat(extractEntryIds(gA.path("entries"))).containsExactlyElementsOf(expectedA);
        assertThat(extractEntryIds(gB.path("entries"))).containsExactlyElementsOf(expectedB);

        // Verify groupOrder is 1, 2, 3
        for (int i = 0; i < expectedA.size(); i++) {
            assertThat(gA.path("entries").get(i).path("groupOrder").asInt()).isEqualTo(i + 1);
            assertThat(gB.path("entries").get(i).path("groupOrder").asInt()).isEqualTo(i + 1);
        }

        // Verify round-robin matches rebuilt for new group memberships (3 teams -> 3 matches each)
        assertRoundRobinPairs(gA.path("matches"), expectedA);
        assertRoundRobinPairs(gB.path("matches"), expectedB);
    }

    private void assertRoundRobinPairs(JsonNode matchesNode, List<Long> entryIds) {
        int expectedMatchCount = entryIds.size() * (entryIds.size() - 1) / 2;
        assertThat(matchesNode.size()).isEqualTo(expectedMatchCount);

        Set<Set<Long>> actualPairs = new HashSet<>();
        for (JsonNode m : matchesNode) {
            assertThat(m.path("status").asText()).isEqualTo("SCHEDULED");
            assertThat(m.path("stage").asText()).isEqualTo("GROUP");
            assertThat(m.path("rotation").asInt()).isGreaterThan(0);
            assertThat(m.path("courtNumber").asInt()).isGreaterThan(0);
            long sideA = m.path("sideAEntryId").asLong();
            long sideB = m.path("sideBEntryId").asLong();
            assertThat(entryIds).contains(sideA, sideB);
            assertThat(sideA).isNotEqualTo(sideB);
            actualPairs.add(Set.of(sideA, sideB));
        }
        assertThat(actualPairs).hasSize(expectedMatchCount);
    }

    private List<Long> extractEntryIds(JsonNode entriesNode) {
        List<Long> ids = new ArrayList<>();
        for (JsonNode e : entriesNode) {
            ids.add(e.path("entryId").asLong());
        }
        return ids;
    }
}
