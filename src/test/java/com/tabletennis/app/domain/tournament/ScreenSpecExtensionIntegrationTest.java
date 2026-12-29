package com.tabletennis.app.domain.tournament;

import com.tabletennis.app.ApiIntegrationTest;
import com.tabletennis.app.common.util.Status;
import com.tabletennis.app.domain.competition.CompetitionRepository;
import com.tabletennis.app.domain.user.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ScreenSpecExtensionIntegrationTest extends ApiIntegrationTest {
    @Autowired CompetitionRepository competitions;

    @Test
    void tournamentListFiltersCopyAndInProgressDeleteGuard() throws Exception {
        var t1 = created("/api/v1/tournaments", Map.of(
            "tournamentYear", 2026,
            "tournamentName", "Spring Open",
            "location", "Seoul",
            "startDate", "2026-03-10",
            "endDate", "2026-03-12",
            "courtCount", 12,
            "allowPublicResults", false,
            "defaultCompetitionType", "SINGLE_ELIMINATION",
            "status", "IN_PROGRESS"
        ));
        String t1Path = "/api/v1/tournaments/2026/" + t1.path("tournamentId").asInt();

        assertThat(t1.path("courtCount").asInt()).isEqualTo(12);
        assertThat(t1.path("allowPublicResults").asBoolean()).isFalse();
        assertThat(t1.path("defaultCompetitionType").asText()).isEqualTo("SINGLE_ELIMINATION");
        assertThat(t1.path("status").asText()).isEqualTo("IN_PROGRESS");

        // Set rules on t1
        mvc.perform(body(put(t1Path + "/rules").with(admin()), Map.of(
            "bestOf", 7,
            "targetScore", 11,
            "deuceEnabled", true,
            "timeoutCount", 2,
            "winPoints", 3,
            "lossPoints", 1,
            "walkoverLossPoints", 0,
            "forfeitLossPoints", 0,
            "tieBreakOrder", List.of("HEAD_TO_HEAD", "SET_DIFF", "POINT_DIFF", "ADMIN"),
            "includeWalkoverInStats", true
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.bestOf").value(7))
            .andExpect(jsonPath("$.data.winPoints").value(3));

        // Filter by status & date range + progress fields
        mvc.perform(get("/api/v1/tournaments?status=IN_PROGRESS&fromDate=2026-03-01&toDate=2026-03-31"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].tournamentId").value(t1.path("tournamentId").asInt()))
            .andExpect(jsonPath("$.data[0].currentParticipants").value(0))
            .andExpect(jsonPath("$.data[0].totalMatches").value(0))
            .andExpect(jsonPath("$.data[0].completedMatches").value(0));

        // Copy tournament (basic info + rules)
        var copied = created(t1Path + "/copy", Map.of());
        String copiedPath = "/api/v1/tournaments/2026/" + copied.path("tournamentId").asInt();
        assertThat(copied.path("tournamentName").asText()).contains("Spring Open");
        assertThat(copied.path("courtCount").asInt()).isEqualTo(12);
        assertThat(copied.path("status").asText()).isEqualTo("SCHEDULED");
        mvc.perform(get(copiedPath + "/rules"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.bestOf").value(7))
            .andExpect(jsonPath("$.data.winPoints").value(3))
            .andExpect(jsonPath("$.data.includeWalkoverInStats").value(true));

        // DELETE IN_PROGRESS tournament must return 400
        mvc.perform(delete(t1Path).with(admin())).andExpect(status().isBadRequest());
        // Copied tournament (SCHEDULED) can be deleted
        mvc.perform(delete(copiedPath).with(admin())).andExpect(status().isOk());
    }

    @Test
    void participantFieldsBulkRegistrationAndDeleteGuardWithMatches() throws Exception {
        var t = tournament();
        String tp = tournamentPath(t);
        var u1 = user("BulkA");
        var u2 = user("BulkB");

        // Bulk register with valid + duplicate + non-existent user
        var bulk = created(tp + "/participants/bulk", Map.of("participants", List.of(
            Map.of("userId", u1.getUserId(), "division", "3부", "isSeed", true, "seedNumber", 1),
            Map.of("userId", u1.getUserId(), "division", "3부"), // duplicate
            Map.of("userId", 99999999, "division", "4부"), // non-existent
            Map.of("userId", u2.getUserId(), "division", "2부", "isSeed", false)
        )));
        assertThat(bulk.path("totalCount").asInt()).isEqualTo(4);
        assertThat(bulk.path("successCount").asInt()).isEqualTo(2);
        assertThat(bulk.path("failureCount").asInt()).isEqualTo(2);
        assertThat(bulk.path("failures").get(0).path("rowNumber").asInt()).isEqualTo(2);
        assertThat(bulk.path("failures").get(1).path("rowNumber").asInt()).isEqualTo(3);

        int p1Id = bulk.path("created").get(0).path("participantId").asInt();
        assertThat(bulk.path("created").get(0).path("division").asText()).isEqualTo("3부");
        assertThat(bulk.path("created").get(0).path("isSeed").asBoolean()).isTrue();
        assertThat(bulk.path("created").get(0).path("seedNumber").asInt()).isEqualTo(1);
        assertThat(bulk.path("created").get(0).path("status").asText()).isEqualTo("ACTIVE");

        // Create a match in this tournament
        var c = competition(t, false);
        created("/api/v1/matches", Map.of(
            "competitionId", c.path("competitionId").asInt(),
            "matchRound", 1,
            "participants", List.of(
                Map.of("userId", u1.getUserId(), "side", "SIDE_A", "participantOrder", 1),
                Map.of("userId", u2.getUserId(), "side", "SIDE_B", "participantOrder", 1)
            )
        ));

        // Delete participant must be rejected with 400 when tournament already has matches
        mvc.perform(delete(tp + "/participants/" + p1Id).with(admin())).andExpect(status().isBadRequest());

        // Cancel via PUT status=CANCELLED is allowed
        mvc.perform(body(put(tp + "/participants/" + p1Id).with(admin()), Map.of(
            "userId", u1.getUserId(),
            "division", "3부",
            "status", "CANCELLED"
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELLED"));
    }

    @Test
    void sevenSetMatchAndRuleValidation() throws Exception {
        var t = tournament();
        String tp = tournamentPath(t);
        var a = user("SevenA");
        var b = user("SevenB");
        register(t, a);
        register(t, b);

        // Configure 7-set rule with deuce disabled and targetScore 11
        mvc.perform(body(put(tp + "/rules").with(admin()), Map.of(
            "bestOf", 7,
            "targetScore", 11,
            "deuceEnabled", false,
            "timeoutCount", 1
        ))).andExpect(status().isOk());

        var c = competition(t, false);
        var m = created("/api/v1/matches", Map.of(
            "competitionId", c.path("competitionId").asInt(),
            "matchRound", 1,
            "participants", List.of(
                Map.of("userId", a.getUserId(), "side", "SIDE_A", "participantOrder", 1),
                Map.of("userId", b.getUserId(), "side", "SIDE_B", "participantOrder", 1)
            )
        ));
        int mid = m.path("matchId").asInt();

        // Play full 7 sets (4-3), including 11-10 which is valid because deuceEnabled=false
        var res = created("/api/v1/matches/" + mid + "/sets", Map.of("sets", List.of(
            Map.of("setNumber", 1, "sideAPoint", 11, "sideBPoint", 10),
            Map.of("setNumber", 2, "sideAPoint", 9, "sideBPoint", 11),
            Map.of("setNumber", 3, "sideAPoint", 11, "sideBPoint", 8),
            Map.of("setNumber", 4, "sideAPoint", 7, "sideBPoint", 11),
            Map.of("setNumber", 5, "sideAPoint", 11, "sideBPoint", 9),
            Map.of("setNumber", 6, "sideAPoint", 10, "sideBPoint", 11),
            Map.of("setNumber", 7, "sideAPoint", 11, "sideBPoint", 10)
        )));
        assertThat(res.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(res.path("winnerSide").asText()).isEqualTo("SIDE_A");
        assertThat(res.path("sideASets").asInt()).isEqualTo(4);
        assertThat(res.path("sideBSets").asInt()).isEqualTo(3);
        assertThat(res.path("totalSets").asInt()).isEqualTo(7);
    }

    @Test
    void groupAutoAssignClubSpreadFixedSeedsMoveParticipantAndAuditLog() throws Exception {
        var t = tournament();
        String tp = tournamentPath(t);
        List<User> clubA = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            var u = user("ClubA" + i);
            u.setClubName("AlphaClub");
            users.saveAndFlush(u);
            clubA.add(u);
            created(tp + "/participants", Map.of(
                "userId", u.getUserId(),
                "isSeed", i < 2,
                "seedNumber", i < 2 ? i + 1 : 99
            ));
        }
        var c = competition(t, true);
        int cid = c.path("competitionId").asInt();

        var assigned = created("/api/v1/competitions/" + cid + "/groups/auto-assign", Map.of(
            "groupCount", 2,
            "assignMode", "SEED",
            "spreadSameClub", true,
            "keepFixedSeeds", true
        ));
        assertThat(assigned.size()).isEqualTo(2);
        int g1 = assigned.get(0).path("groupId").asInt();
        int g2 = assigned.get(1).path("groupId").asInt();
        int movingUser = assigned.get(0).path("userIds").get(0).asInt();

        // Move participant from g1 to g2 (Drag & Drop)
        mvc.perform(body(put("/api/v1/competitions/" + cid + "/groups/move-participant").with(admin()), Map.of(
            "userId", movingUser,
            "fromGroupId", g1,
            "toGroupId", g2,
            "reason", "밸런스 조정"
        ))).andExpect(status().isOk());

        // Verify audit logs recorded
        mvc.perform(get(tp + "/audit-logs?page=1&size=10"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.meta.total").value(2))
            .andExpect(jsonPath("$.data[0].action").value("GROUP_MOVE_PARTICIPANT"))
            .andExpect(jsonPath("$.data[0].target").value("user:" + movingUser))
            .andExpect(jsonPath("$.data[0].targetLabel").isNotEmpty())
            .andExpect(jsonPath("$.data[0].reason").value("밸런스 조정"))
            .andExpect(jsonPath("$.data[1].action").value("GROUP_AUTO_ASSIGN"))
            .andExpect(jsonPath("$.data[1].target").value("competition:" + cid))
            .andExpect(jsonPath("$.data[1].targetLabel").value(c.path("competitionName").asText()));
    }

    @Test
    void bracketOptionsRegenerateReasonAndCompletedMatchRecalculation() throws Exception {
        var t = tournament();
        String tp = tournamentPath(t);
        var a = user("BrA"); var b = user("BrB"); var cUser = user("BrC"); var d = user("BrD");
        for (var u : List.of(a, b, cUser, d)) register(t, u);

        var comp = created(tp + "/competitions", Map.of(
            "competitionName", "Knockout",
            "competitionType", "SINGLE_ELIMINATION",
            "matchFormat", "SINGLES",
            "competitionOrder", 1,
            "hasGroups", "N",
            "status", "SCHEDULED"
        ));
        int cid = comp.path("competitionId").asInt();

        var tree = created("/api/v1/competitions/" + cid + "/bracket/generate", Map.of(
            "seeds", List.of(List.of(a.getUserId()), List.of(b.getUserId()), List.of(cUser.getUserId()), List.of(d.getUserId())),
            "bracketType", "SINGLE_ELIMINATION",
            "knockoutSize", 4,
            "byePolicy", "AUTO"
        ));
        int semi1 = tree.get(0).path("matches").get(0).path("matchId").asInt();
        int finalId = tree.get(1).path("matches").get(0).path("matchId").asInt();

        // Complete semi1 with A winning 3-0 -> A advances to final
        var scored = created("/api/v1/matches/" + semi1 + "/sets", winningSets());
        mvc.perform(get("/api/v1/matches/" + finalId))
            .andExpect(jsonPath("$.data.participants[0].userId").value(a.getUserId()));

        // Editing completed match without reason must fail with 400
        int set3Id = scored.path("sets").get(2).path("setId").asInt();
        mvc.perform(body(put("/api/v1/matches/" + semi1 + "/sets/" + set3Id).with(admin()),
            Map.of("setNumber", 3, "sideAPoint", 8, "sideBPoint", 11)))
            .andExpect(status().isBadRequest());

        // Edit completed match WITH reason -> flips winner to B? First flip set 1, 2, 3 so B wins!
        int set1Id = scored.path("sets").get(0).path("setId").asInt();
        int set2Id = scored.path("sets").get(1).path("setId").asInt();
        mvc.perform(body(put("/api/v1/matches/" + semi1 + "/sets/" + set3Id).with(admin()),
            Map.of("setNumber", 3, "sideAPoint", 8, "sideBPoint", 11, "reason", "오입력 정정")))
            .andExpect(status().isOk());
        mvc.perform(body(put("/api/v1/matches/" + semi1 + "/sets/" + set2Id).with(admin()),
            Map.of("setNumber", 2, "sideAPoint", 8, "sideBPoint", 11)))
            .andExpect(status().isOk());
        mvc.perform(body(put("/api/v1/matches/" + semi1 + "/sets/" + set1Id).with(admin()),
            Map.of("setNumber", 1, "sideAPoint", 8, "sideBPoint", 11)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.winnerSide").value("SIDE_B"));

        // Downstream final must automatically have D (the SIDE_B opponent of seed 1 in 4-bracket: 1 vs 4)
        mvc.perform(get("/api/v1/matches/" + finalId))
            .andExpect(jsonPath("$.data.participants[0].userId").value(d.getUserId()));

        // Regenerate bracket with completed match without reason -> 400
        mvc.perform(body(post("/api/v1/competitions/" + cid + "/bracket/generate").with(admin()), Map.of(
            "regenerate", true
        ))).andExpect(status().isBadRequest());

        // Regenerate bracket WITH reason -> 201 Created
        created("/api/v1/competitions/" + cid + "/bracket/generate", Map.of(
            "regenerate", true,
            "reason", "대진 재추첨"
        ));
    }

    @Test
    void matchOrderAutoScheduleBatchConflictAndStatusTransitions() throws Exception {
        var t = tournament();
        String tp = tournamentPath(t);
        var a = user("SchA"); var b = user("SchB"); var c = user("SchC"); var d = user("SchD");
        for (var u : List.of(a, b, c, d)) register(t, u);
        var comp = competition(t, false);
        int cid = comp.path("competitionId").asInt();

        var m1 = created("/api/v1/matches", Map.of("competitionId", cid, "matchRound", 1,
            "participants", List.of(Map.of("userId", a.getUserId(), "side", "SIDE_A", "participantOrder", 1),
                Map.of("userId", b.getUserId(), "side", "SIDE_B", "participantOrder", 1))));
        var m2 = created("/api/v1/matches", Map.of("competitionId", cid, "matchRound", 1,
            "participants", List.of(Map.of("userId", c.getUserId(), "side", "SIDE_A", "participantOrder", 1),
                Map.of("userId", d.getUserId(), "side", "SIDE_B", "participantOrder", 1))));
        int id1 = m1.path("matchId").asInt();
        int id2 = m2.path("matchId").asInt();

        // Reorder matches
        mvc.perform(body(put("/api/v1/competitions/" + cid + "/matches/order").with(admin()),
            Map.of("matchIds", List.of(id2, id1))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].matchId").value(id2))
            .andExpect(jsonPath("$.data[0].matchOrder").value(1))
            .andExpect(jsonPath("$.data[1].matchId").value(id1))
            .andExpect(jsonPath("$.data[1].matchOrder").value(2));

        // Auto schedule
        OffsetDateTime start = OffsetDateTime.of(2026, 4, 10, 9, 0, 0, 0, ZoneId.of("Asia/Seoul").getRules().getOffset(java.time.Instant.now()));
        mvc.perform(body(post("/api/v1/competitions/" + cid + "/matches/schedule/auto").with(admin()), Map.of(
            "startTime", start.toString(),
            "avgMinutes", 20,
            "courtCount", 2,
            "minRestMinutes", 10,
            "autoReferee", true
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].courtNumber").value(1))
            .andExpect(jsonPath("$.data[0].refereeName").value("심판 1"))
            .andExpect(jsonPath("$.data[1].courtNumber").value(2));

        // Batch schedule conflict: same time & same court -> 409
        mvc.perform(body(put("/api/v1/competitions/" + cid + "/matches/schedule/batch").with(admin()), Map.of(
            "items", List.of(
                Map.of("matchId", id1, "scheduledAt", start.toString(), "courtNumber", 1, "refereeName", "김심판"),
                Map.of("matchId", id2, "scheduledAt", start.toString(), "courtNumber", 1, "refereeName", "이심판")
            )
        ))).andExpect(status().isConflict());

        // Valid batch schedule
        mvc.perform(body(put("/api/v1/competitions/" + cid + "/matches/schedule/batch").with(admin()), Map.of(
            "items", List.of(
                Map.of("matchId", id1, "scheduledAt", start.toString(), "courtNumber", 1, "refereeName", "김심판"),
                Map.of("matchId", id2, "scheduledAt", start.toString(), "courtNumber", 2, "refereeName", "이심판")
            )
        ))).andExpect(status().isOk());

        // Status transitions: SCHEDULED -> CALLED -> CALLED (re-call) -> IN_PROGRESS -> COMPLETED
        mvc.perform(body(patch("/api/v1/matches/" + id1 + "/status").with(admin()), Map.of("status", "IN_PROGRESS")))
            .andExpect(status().isBadRequest()); // Cannot skip CALLED
        mvc.perform(body(patch("/api/v1/matches/" + id1 + "/status").with(admin()), Map.of("status", "CALLED")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CALLED"))
            .andExpect(jsonPath("$.data.calledAt").exists());
        mvc.perform(body(patch("/api/v1/matches/" + id1 + "/status").with(admin()), Map.of("status", "CALLED", "reason", "재호출")))
            .andExpect(status().isOk());
        mvc.perform(body(patch("/api/v1/matches/" + id1 + "/status").with(admin()), Map.of("status", "IN_PROGRESS")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("IN_PROGRESS"))
            .andExpect(jsonPath("$.data.startedAt").exists());

        // Reorder must fail with 400 because id1 is IN_PROGRESS
        mvc.perform(body(put("/api/v1/competitions/" + cid + "/matches/order").with(admin()),
            Map.of("matchIds", List.of(id1, id2)))).andExpect(status().isBadRequest());

        // COMPLETED without valid scores must fail with 400
        mvc.perform(body(patch("/api/v1/matches/" + id1 + "/status").with(admin()), Map.of("status", "COMPLETED")))
            .andExpect(status().isBadRequest());

        // Enter 2 sets (not enough to win best-of-5) -> still fails COMPLETED with 400
        created("/api/v1/matches/" + id1 + "/sets", Map.of("sets", List.of(
            Map.of("setNumber", 1, "sideAPoint", 11, "sideBPoint", 5),
            Map.of("setNumber", 2, "sideAPoint", 11, "sideBPoint", 6)
        )));
        mvc.perform(body(patch("/api/v1/matches/" + id1 + "/status").with(admin()), Map.of("status", "COMPLETED")))
            .andExpect(status().isBadRequest());

        // Verify final-report enhanced fields & OpenAPI docs endpoint
        created("/api/v1/matches/" + id1 + "/sets", Map.of("sets", List.of(
            Map.of("setNumber", 3, "sideAPoint", 11, "sideBPoint", 4)
        )));
        created("/api/v1/matches/" + id2 + "/sets", winningSets());
        competitions.findById(cid).orElseThrow().setStatus(Status.COMPLETED);
        competitions.flush();

        mvc.perform(get(tp + "/final-report"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.finalized").value(false))
            .andExpect(jsonPath("$.data.totalMatches").value(2))
            .andExpect(jsonPath("$.data.completedMatches").value(2))
            .andExpect(jsonPath("$.data.cancelledMatches").value(0))
            .andExpect(jsonPath("$.data.averageDurationSeconds").isNumber())
            .andExpect(jsonPath("$.data.mostWins.wins").value(1))
            .andExpect(jsonPath("$.data.mostSets.sets").value(3))
            .andExpect(jsonPath("$.data.standings").isArray());

        // Verify OpenAPI spec includes new endpoints
        mvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.paths['/api/v1/tournaments/{year}/{id}/copy']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/tournaments/{year}/{id}/rules']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/tournaments/{year}/{id}/audit-logs']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/tournaments/{year}/{tournamentId}/participants/bulk']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/competitions/{competitionId}/groups/move-participant']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/competitions/{competitionId}/matches/order']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/competitions/{competitionId}/matches/schedule/auto']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/competitions/{competitionId}/matches/schedule/batch']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/matches/{id}/status']").exists());
    }
}
