package com.tabletennis.app.domain.tournament;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.tabletennis.app.ApiIntegrationTest;
import com.tabletennis.app.domain.entry.CompetitionEntryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import jakarta.persistence.EntityManager;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AgotExtensionIntegrationTest extends ApiIntegrationTest {

    @Autowired
    private EntityManager em;

    private long createMember(String name, String gender, String division, String clubName, boolean isLocal, Integer birthYear) throws Exception {
        return createMember(name, gender, division, null, clubName, isLocal, birthYear);
    }

    private long createMember(String name, String gender, String division, String openDivision, String clubName, boolean isLocal, Integer birthYear) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("name", name);
        req.put("gender", gender);
        req.put("division", division);
        req.put("openDivision", openDivision);
        req.put("clubName", clubName);
        req.put("birthYear", birthYear);
        req.put("isLocal", isLocal);
        req.put("isHopeEligible", "희망부".equals(division) || "희망부".equals(openDivision));
        req.put("notes", name + " 메모");
        req.put("userId", null);
        JsonNode data = created("/api/v1/members", req);
        return data.path("memberId").asLong();
    }

    @Test
    void eventCriteriaSeedsAll25StandardCategoriesAndFilters() throws Exception {
        // PermitAll without auth
        var allRes = mvc.perform(get("/api/v1/event-criteria"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.length()").value(25))
            .andReturn();
        JsonNode all = json.readTree(allRes.getResponse().getContentAsString()).path("data");
        assertThat(all.get(0).path("displayOrder").asInt()).isEqualTo(1);
        assertThat(all.get(0).path("name").asText()).isEqualTo("남자ACE~3부(오픈)");
        assertThat(all.get(8).path("displayOrder").asInt()).isEqualTo(9);
        assertThat(all.get(8).path("name").asText()).isEqualTo("여자1~3부(오픈)");
        assertThat(all.get(24).path("displayOrder").asInt()).isEqualTo(25);
        assertThat(all.get(24).path("name").asText()).isEqualTo("실버혼성복식(오픈)");

        mvc.perform(get("/api/v1/event-criteria?category=SINGLES"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(16));
        mvc.perform(get("/api/v1/event-criteria?category=DOUBLES"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(6))
            .andExpect(jsonPath("$.data[0].maxHandicap").value(3));
        mvc.perform(get("/api/v1/event-criteria?category=MIXED_DOUBLES"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(3))
            .andExpect(jsonPath("$.data[0].maxHandicap").value(3));

        // Invalid category -> 400
        mvc.perform(get("/api/v1/event-criteria?category=INVALID"))
            .andExpect(status().isBadRequest());

        // Single criteria #3 exact fields including nullable keys
        mvc.perform(get("/api/v1/event-criteria/3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.criteriaId").value(3))
            .andExpect(jsonPath("$.data.category").value("SINGLES"))
            .andExpect(jsonPath("$.data.categoryLabel").value("개인단식"))
            .andExpect(jsonPath("$.data.name").value("남자6부(오픈)"))
            .andExpect(jsonPath("$.data.gender").value("M"))
            .andExpect(jsonPath("$.data.regionScope").value("OPEN"))
            .andExpect(jsonPath("$.data.divisionRange").value("6부"))
            .andExpect(jsonPath("$.data.handicapSumMin").value(nullValue()))
            .andExpect(jsonPath("$.data.handicapSumMax").value(nullValue()))
            .andExpect(jsonPath("$.data.maxHandicap").value(nullValue()))
            .andExpect(jsonPath("$.data.displayOrder").value(3));
    }

    @Test
    void membersCrudFilteringPermissionsAndEntryDeleteConflict() throws Exception {
        var normalUser = user("Normal");

        // Auth checks: POST requires ADMIN
        mvc.perform(body(post("/api/v1/members"), Map.of("name", "홍길동", "gender", "M", "division", "6부")))
            .andExpect(status().isUnauthorized());
        mvc.perform(body(post("/api/v1/members").with(member(normalUser.getUserId())), Map.of("name", "홍길동", "gender", "M", "division", "6부")))
            .andExpect(status().isForbidden());

        // Validation error returns 400 + fieldErrors
        mvc.perform(body(post("/api/v1/members").with(admin()), Map.of("name", "", "gender", "X", "division", "14부")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error.fieldErrors.name").exists())
            .andExpect(jsonPath("$.error.fieldErrors.gender").exists())
            .andExpect(jsonPath("$.error.fieldErrors.division").exists());

        long m1 = createMember("김민준", "M", "6부", "AGOT", true, 1965);
        long m2 = createMember("이서연", "F", "4부", "마포탁구", false, 1988);
        long m3 = createMember("박희망", "M", "13부", "희망부", "AGOT", true, 1995);

        // PermitAll GET list (0-based page) + filters + keyword search
        mvc.perform(get("/api/v1/members?keyword=AGOT&page=0&size=50&sort=name,asc"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.meta.page").value(0))
            .andExpect(jsonPath("$.meta.total").value(2))
            .andExpect(jsonPath("$.data[0].name").value("김민준"))
            .andExpect(jsonPath("$.data[1].name").value("박희망"));

        mvc.perform(get("/api/v1/members?division=4부&gender=F&isLocal=false"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.meta.total").value(1))
            .andExpect(jsonPath("$.data[0].memberId").value(m2));

        // Disallowed sort field -> safe 400 (never 500)
        mvc.perform(get("/api/v1/members?sort=notExistingField,asc"))
            .andExpect(status().isBadRequest());

        // Single GET & PUT update
        mvc.perform(get("/api/v1/members/" + m1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.userId").value(nullValue()));

        mvc.perform(body(put("/api/v1/members/" + m3).with(admin()), Map.of(
            "name", "박희망수정",
            "gender", "M",
            "division", "8부",
            "clubName", "AGOT",
            "isLocal", true
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("박희망수정"))
            .andExpect(jsonPath("$.data.division").value("8부"));

        // Register m1 into an entry -> DELETE m1 must return 409 CONFLICT; unused m3 can be deleted
        var t = created("/api/v1/tournaments", Map.of(
            "tournamentYear", 2026,
            "tournamentName", "AGOT 테스트 대회",
            "region", "마포구",
            "hostName", "AGOT",
            "startDate", "2026-12-22",
            "endDate", "2026-12-22"
        ));
        var comp = created(tournamentPath(t) + "/competitions", Map.of("criteriaId", 3));
        int cid = comp.path("competitionId").asInt();
        created("/api/v1/competitions/" + cid + "/entries", Map.of("memberIds", List.of(m1)));

        mvc.perform(delete("/api/v1/members/" + m1).with(admin()))
            .andExpect(status().isConflict());

        mvc.perform(delete("/api/v1/members/" + m3).with(admin()))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/members/" + m3))
            .andExpect(status().isNotFound());
    }

    @Test
    void entriesEligibilityDuplicatesDoublesCrossCheckAndPatch() throws Exception {
        var t = created("/api/v1/tournaments", Map.of(
            "tournamentYear", 2026,
            "tournamentName", "자격검증 대회",
            "region", "마포구",
            "hostName", "AGOT",
            "startDate", "2026-12-22",
            "endDate", "2026-12-23"
        ));
        String tp = tournamentPath(t);

        // Criteria auto-setup & duplicate competition name 409
        var singlesLocal = created(tp + "/competitions", Map.of("criteriaId", 4)); // 남자6부(관내)
        assertThat(singlesLocal.path("competitionName").asText()).isEqualTo("남자6부(관내)");
        assertThat(singlesLocal.path("eventType").asText()).isEqualTo("SINGLES");
        mvc.perform(body(post(tp + "/competitions").with(admin()), Map.of("criteriaId", 4)))
            .andExpect(status().isConflict());

        var menDoubles = created(tp + "/competitions", Map.of("criteriaId", 17)); // 남자오픈복식 부수합 5~12(오픈)
        var mixedDoubles = created(tp + "/competitions", Map.of("criteriaId", 23)); // 혼합복식 부수합 4~12(오픈)

        long mLocal6 = createMember("김관내", "M", "6부", "AGOT", true, 1980);
        long mOutsider6 = createMember("박관외", "M", "6부", "강남탁구", false, 1982);
        long mAce = createMember("최에이스", "M", "-1부", "ACE", "AGOT", true, 1990);
        long fFive = createMember("정오부", "F", "5부", "AGOT", true, 1992);

        int singlesCid = singlesLocal.path("competitionId").asInt();
        var e1 = created("/api/v1/competitions/" + singlesCid + "/entries", Map.of("memberIds", List.of(mLocal6)));
        assertThat(e1.path("eligibilityStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(e1.path("eligibilityMessage").isNull()).isTrue();

        // Duplicate player in same competition -> 409
        mvc.perform(body(post("/api/v1/competitions/" + singlesCid + "/entries").with(admin()), Map.of("memberIds", List.of(mLocal6))))
            .andExpect(status().isConflict());

        // Non-local player in LOCAL event -> WARNING with message
        var e2 = created("/api/v1/competitions/" + singlesCid + "/entries", Map.of("memberIds", List.of(mOutsider6)));
        assertThat(e2.path("eligibilityStatus").asText()).isEqualTo("WARNING");
        assertThat(e2.path("eligibilityMessage").asText()).contains("관내");

        // Admin overrides WARNING -> CONFIRMED and sets seedNumber via PATCH
        long e2Id = e2.path("entryId").asLong();
        mvc.perform(body(patch("/api/v1/competitions/" + singlesCid + "/entries/" + e2Id).with(admin()),
            Map.of("attended", true, "eligibilityStatus", "CONFIRMED", "seedNumber", 1)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.eligibilityStatus").value("CONFIRMED"))
            .andExpect(jsonPath("$.data.seedNumber").value(1));

        // Doubles entry: ACE(-1) + 6부(6) = 5 -> CONFIRMED for 5~12
        int doublesCid = menDoubles.path("competitionId").asInt();
        var dEntry = created("/api/v1/competitions/" + doublesCid + "/entries",
            Map.of("memberIds", List.of(mAce, mLocal6)));
        assertThat(dEntry.path("displayName").asText()).isEqualTo("최에이스 / 김관내");
        assertThat(dEntry.path("eligibilityStatus").asText()).isEqualTo("CONFIRMED");

        // Cross-duplicate: mAce already in DOUBLES cannot enter MIXED_DOUBLES in same tournament -> 409
        int mixedCid = mixedDoubles.path("competitionId").asInt();
        mvc.perform(body(post("/api/v1/competitions/" + mixedCid + "/entries").with(admin()),
            Map.of("memberIds", List.of(mAce, fFive))))
            .andExpect(status().isConflict());
    }

    @Test
    void fullWorkflowDrawMatchResultStandingsAwardsSummaryAndBackupRestore() throws Exception {
        // 1. Create tournament with region & hostName
        var t = created("/api/v1/tournaments", Map.of(
            "tournamentYear", 2026,
            "tournamentName", "AGOT 친선 탁구대회",
            "region", "마포구",
            "hostName", "AGOT",
            "location", "AGOT 탁구장",
            "startDate", "2026-12-22",
            "endDate", "2026-12-22"
        ));
        int tid = t.path("tournamentId").asInt();
        String tp = "/api/v1/tournaments/2026/" + tid;
        assertThat(t.path("region").asText()).isEqualTo("마포구");
        assertThat(t.path("hostName").asText()).isEqualTo("AGOT");
        assertThat(t.path("competitionCount").asInt()).isEqualTo(0);
        assertThat(t.path("progressRate").asDouble()).isEqualTo(0.0);

        // 2. Create competition via criteriaId=3 (남자6부(오픈))
        var comp = created(tp + "/competitions", Map.of("criteriaId", 3));
        int cid = comp.path("competitionId").asInt();

        // 3. Create 5 members; 4 attended=true, 1 attended=false
        long m1 = createMember("김민준", "M", "6부", "AGOT", true, 1980);
        long m2 = createMember("박성호", "M", "6부", "마포클", true, 1981);
        long m3 = createMember("이준영", "M", "6부", "서교클", true, 1982);
        long m4 = createMember("최동현", "M", "6부", "합정클", true, 1983);
        long m5 = createMember("정불참", "M", "6부", "망원클", true, 1984);

        var e1 = created("/api/v1/competitions/" + cid + "/entries", Map.of("memberIds", List.of(m1), "seedNumber", 1));
        var e2 = created("/api/v1/competitions/" + cid + "/entries", Map.of("memberIds", List.of(m2), "seedNumber", 2));
        var e3 = created("/api/v1/competitions/" + cid + "/entries", Map.of("memberIds", List.of(m3)));
        var e4 = created("/api/v1/competitions/" + cid + "/entries", Map.of("memberIds", List.of(m4)));
        var e5 = created("/api/v1/competitions/" + cid + "/entries", Map.of("memberIds", List.of(m5)));

        // Mark e2..e5 absent -> only 1 attended -> POST /draw must return 422 UNPROCESSABLE_ENTITY
        for (var en : List.of(e2, e3, e4, e5)) {
            mvc.perform(body(patch("/api/v1/competitions/" + cid + "/entries/" + en.path("entryId").asLong()).with(admin()),
                Map.of("attended", false))).andExpect(status().isOk());
        }
        mvc.perform(body(post("/api/v1/competitions/" + cid + "/draw").with(admin()), Map.of("groupCount", 2)))
            .andExpect(status().isUnprocessableEntity());

        // Restore attendance for e2, e3, e4 (keep e5 absent -> 4 attended entries)
        for (var en : List.of(e2, e3, e4)) {
            mvc.perform(body(patch("/api/v1/competitions/" + cid + "/entries/" + en.path("entryId").asLong()).with(admin()),
                Map.of("attended", true))).andExpect(status().isOk());
        }

        // 4. Generate draw: 2 groups (2 entries each -> L-01, L-02) + knockout (4강 T-01, T-02 + 결승 T-03) = 5 matches
        var drawRes = mvc.perform(body(post("/api/v1/competitions/" + cid + "/draw").with(admin()), Map.of(
            "format", "GROUP_THEN_KNOCKOUT",
            "groupCount", 2,
            "qualifyPerGroup", 2,
            "bestOf", 5,
            "tableCount", 2,
            "spreadSameClub", true,
            "regenerate", true,
            "force", false
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.attendedEntryCount").value(4))
            .andExpect(jsonPath("$.data.groups.length()").value(2))
            .andExpect(jsonPath("$.data.groups[0].groupName").value("A조"))
            .andExpect(jsonPath("$.data.groups[1].groupName").value("B조"))
            .andExpect(jsonPath("$.data.knockout.length()").value(2))
            .andReturn();
        JsonNode draw = json.readTree(drawRes.getResponse().getContentAsString()).path("data");
        int gAId = draw.path("groups").get(0).path("groupId").asInt();
        int l01Id = draw.path("groups").get(0).path("matches").get(0).path("matchId").asInt();
        int l02Id = draw.path("groups").get(1).path("matches").get(0).path("matchId").asInt();
        assertThat(draw.path("groups").get(0).path("matches").get(0).path("matchCode").asText()).isEqualTo("L-01");
        assertThat(draw.path("groups").get(0).path("matches").get(0).path("rotation").asInt()).isEqualTo(1);
        assertThat(draw.path("knockout").get(0).path("matches").get(0).path("matchCode").asText()).isEqualTo("T-01");

        // 5. Filter matches by stage/groupId/status
        mvc.perform(get("/api/v1/competitions/" + cid + "/matches?stage=GROUP&groupId=" + gAId + "&status=SCHEDULED"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.meta.total").value(1))
            .andExpect(jsonPath("$.data[0].matchCode").value("L-01"))
            .andExpect(jsonPath("$.data[0].groupName").value("A조"));

        // 6. Save match result for L-01 WITHOUT sets (sets-only 3:0!)
        mvc.perform(body(put("/api/v1/matches/" + l01Id + "/result").with(admin()), Map.of(
            "sideASets", 3,
            "sideBSets", 0,
            "sets", List.of()
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"))
            .andExpect(jsonPath("$.data.winnerSide").value("SIDE_A"))
            .andExpect(jsonPath("$.data.winnerName").exists());

        // Check standings after 1 match: winner has setsLost=0, setsWon=3 -> setRatio=null, setRatioDisplay="∞"
        mvc.perform(get("/api/v1/competitions/" + cid + "/standings"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groups[0].rows[0].rank").value(1))
            .andExpect(jsonPath("$.data.groups[0].rows[0].setsWon").value(3))
            .andExpect(jsonPath("$.data.groups[0].rows[0].setsLost").value(0))
            .andExpect(jsonPath("$.data.groups[0].rows[0].setRatio").value(nullValue()))
            .andExpect(jsonPath("$.data.groups[0].rows[0].setRatioDisplay").value("∞"));

        // Also check /api/v1/groups/{id}/ranking returns explicit rows for entry-based group
        mvc.perform(get("/api/v1/groups/" + gAId + "/ranking"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].setRatio").value(nullValue()))
            .andExpect(jsonPath("$.data[0].setRatioDisplay").value("∞"));

        // Dashboard summary reflects 5 total matches, 1 completed = 20.0%
        mvc.perform(get(tp + "/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.region").value("마포구"))
            .andExpect(jsonPath("$.data.hostName").value("AGOT"))
            .andExpect(jsonPath("$.data.entryCount").value(5))
            .andExpect(jsonPath("$.data.competitionCount").value(1))
            .andExpect(jsonPath("$.data.totalMatches").value(5))
            .andExpect(jsonPath("$.data.completedMatches").value(1))
            .andExpect(jsonPath("$.data.progressRate").value(20.0))
            .andExpect(jsonPath("$.data.pipeline.drawsGenerated").value(1))
            .andExpect(jsonPath("$.data.pipeline.resultsCompleted").value(1));

        // Regenerate or reset draw with force=false when COMPLETED match exists -> 409 CONFLICT
        mvc.perform(body(post("/api/v1/competitions/" + cid + "/draw").with(admin()), Map.of("force", false)))
            .andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/competitions/" + cid + "/draw?force=false").with(admin()))
            .andExpect(status().isConflict());

        // Invalid result checks: 2:1 in bestOf=5 -> 400; invalid deuce 11:10 -> 400
        mvc.perform(body(put("/api/v1/matches/" + l02Id + "/result").with(admin()), Map.of(
            "sideASets", 2, "sideBSets", 1
        ))).andExpect(status().isBadRequest());
        mvc.perform(body(put("/api/v1/matches/" + l02Id + "/result").with(admin()), Map.of(
            "sideASets", 3, "sideBSets", 0,
            "sets", List.of(
                Map.of("setNumber", 1, "sideAPoint", 11, "sideBPoint", 10),
                Map.of("setNumber", 2, "sideAPoint", 11, "sideBPoint", 5),
                Map.of("setNumber", 3, "sideAPoint", 11, "sideBPoint", 6)
            )
        ))).andExpect(status().isBadRequest());

        // Complete L-02 WITH valid detailed sets (including 12:10 deuce) -> triggers knockout seeding!
        mvc.perform(body(put("/api/v1/matches/" + l02Id + "/result").with(admin()), Map.of(
            "sideASets", 3,
            "sideBSets", 1,
            "sets", List.of(
                Map.of("setNumber", 1, "sideAPoint", 11, "sideBPoint", 7),
                Map.of("setNumber", 2, "sideAPoint", 8, "sideBPoint", 11),
                Map.of("setNumber", 3, "sideAPoint", 11, "sideBPoint", 9),
                Map.of("setNumber", 4, "sideAPoint", 12, "sideBPoint", 10)
            )
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // Fetch knockout matches T-01, T-02, T-03 and complete them -> verify automatic winner advancement to Final T-03
        var updatedDrawRes = mvc.perform(get("/api/v1/competitions/" + cid + "/draw")).andExpect(status().isOk()).andReturn();
        JsonNode updatedDraw = json.readTree(updatedDrawRes.getResponse().getContentAsString()).path("data");
        int t01Id = updatedDraw.path("knockout").get(0).path("matches").get(0).path("matchId").asInt();
        int t02Id = updatedDraw.path("knockout").get(0).path("matches").get(1).path("matchId").asInt();
        int t03Id = updatedDraw.path("knockout").get(1).path("matches").get(0).path("matchId").asInt();

        var t01Done = mvc.perform(body(put("/api/v1/matches/" + t01Id + "/result").with(admin()), Map.of("sideASets", 3, "sideBSets", 1)))
            .andExpect(status().isOk()).andReturn();
        JsonNode t01Data = json.readTree(t01Done.getResponse().getContentAsString()).path("data");
        long finalistA = t01Data.path("sideAEntryId").asLong();
        long sf1Loser = t01Data.path("sideBEntryId").asLong();

        var t02Done = mvc.perform(body(put("/api/v1/matches/" + t02Id + "/result").with(admin()), Map.of("sideASets", 2, "sideBSets", 3)))
            .andExpect(status().isOk()).andReturn();
        JsonNode t02Data = json.readTree(t02Done.getResponse().getContentAsString()).path("data");
        long finalistB = t02Data.path("sideBEntryId").asLong();
        long sf2Loser = t02Data.path("sideAEntryId").asLong();

        // Final T-03 now has finalistA vs finalistB automatically populated!
        mvc.perform(get("/api/v1/matches/" + t03Id))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sideAEntryId").value(finalistA))
            .andExpect(jsonPath("$.data.sideBEntryId").value(finalistB));

        mvc.perform(body(put("/api/v1/matches/" + t03Id + "/result").with(admin()), Map.of("sideASets", 3, "sideBSets", 2)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // 7a. Auto-derived awards from completed knockout semifinals & final (confirmed=false)
        mvc.perform(get("/api/v1/competitions/" + cid + "/awards"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.confirmed").value(false))
            .andExpect(jsonPath("$.data.awards.length()").value(4))
            .andExpect(jsonPath("$.data.awards[0].place").value(1))
            .andExpect(jsonPath("$.data.awards[0].entryId").value(finalistA))
            .andExpect(jsonPath("$.data.awards[1].place").value(2))
            .andExpect(jsonPath("$.data.awards[1].entryId").value(finalistB))
            .andExpect(jsonPath("$.data.awards[2].place").value(3))
            .andExpect(jsonPath("$.data.awards[2].placeLabel").value("공동 3위"))
            .andExpect(jsonPath("$.data.awards[2].entryId").value(sf1Loser))
            .andExpect(jsonPath("$.data.awards[3].place").value(3))
            .andExpect(jsonPath("$.data.awards[3].placeLabel").value("공동 3위"))
            .andExpect(jsonPath("$.data.awards[3].entryId").value(sf2Loser));

        // 7b. Absent entry (e5) rejected in PUT /awards -> 400
        long e5Id = e5.path("entryId").asLong();
        mvc.perform(body(put("/api/v1/competitions/" + cid + "/awards").with(admin()), Map.of(
            "awards", List.of(Map.of("place", 1, "entryId", e5Id)),
            "confirmed", true
        ))).andExpect(status().isBadRequest());

        // 7c. Explicit empty + unconfirmed save clears awards and prevents auto-re-derivation on GET
        mvc.perform(body(put("/api/v1/competitions/" + cid + "/awards").with(admin()), Map.of(
            "awards", List.of(),
            "confirmed", false
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.confirmed").value(false))
            .andExpect(jsonPath("$.data.awards.length()").value(0));

        mvc.perform(get("/api/v1/competitions/" + cid + "/awards"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.confirmed").value(false))
            .andExpect(jsonPath("$.data.awards.length()").value(0));

        // 7d. Save & confirm awards (1st, 2nd, joint 3rd x2)
        long e1Id = e1.path("entryId").asLong();
        long e2Id = e2.path("entryId").asLong();
        long e3Id = e3.path("entryId").asLong();
        long e4Id = e4.path("entryId").asLong();

        mvc.perform(body(put("/api/v1/competitions/" + cid + "/awards").with(admin()), Map.of(
            "awards", List.of(
                Map.of("place", 1, "entryId", e1Id),
                Map.of("place", 2, "entryId", e2Id),
                Map.of("place", 3, "entryId", e3Id),
                Map.of("place", 3, "entryId", e4Id)
            ),
            "confirmed", true
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.confirmed").value(true))
            .andExpect(jsonPath("$.data.awards.length()").value(4))
            .andExpect(jsonPath("$.data.awards[2].placeLabel").value("공동 3위"));

        mvc.perform(get("/api/v1/competitions/" + cid + "/awards"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.confirmed").value(true))
            .andExpect(jsonPath("$.data.awards.length()").value(4));

        // 8. Backup & Restore (copy + overwrite)
        mvc.perform(get(tp + "/backup")).andExpect(status().isUnauthorized());
        var backupRes = mvc.perform(get(tp + "/backup").with(admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.schemaVersion").value("agot-1.0"))
            .andExpect(jsonPath("$.data.competitions.length()").value(1))
            .andExpect(jsonPath("$.data.entries.length()").value(5))
            .andExpect(jsonPath("$.data.matches.length()").value(5))
            .andExpect(jsonPath("$.data.awards.length()").value(4))
            .andReturn();
        JsonNode backupPayload = json.readTree(backupRes.getResponse().getContentAsString()).path("data");

        // Restore mode=copy -> new tournamentId with all competitions/entries/matches/awards intact
        var copyRestoreRes = mvc.perform(body(post("/api/v1/tournaments/restore?mode=copy").with(admin()), backupPayload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.mode").value("copy"))
            .andExpect(jsonPath("$.data.restoredCompetitions").value(1))
            .andExpect(jsonPath("$.data.restoredEntries").value(5))
            .andExpect(jsonPath("$.data.restoredMatches").value(5))
            .andExpect(jsonPath("$.data.restoredAwards").value(4))
            .andReturn();
        int copiedTid = json.readTree(copyRestoreRes.getResponse().getContentAsString()).path("data").path("tournamentId").asInt();
        assertThat(copiedTid).isNotEqualTo(tid);
        mvc.perform(get("/api/v1/tournaments/2026/" + copiedTid + "/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalMatches").value(5))
            .andExpect(jsonPath("$.data.completedMatches").value(5))
            .andExpect(jsonPath("$.data.progressRate").value(100.0));

        // Reset original competition draw with force=true -> blocked (409) because group match records exist
        mvc.perform(delete("/api/v1/competitions/" + cid + "/draw?force=true").with(admin()))
            .andExpect(status().isConflict());

        // Restore mode=overwrite brings everything back cleanly
        mvc.perform(body(post("/api/v1/tournaments/restore?mode=overwrite").with(admin()), backupPayload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.mode").value("overwrite"))
            .andExpect(jsonPath("$.data.tournamentId").value(tid))
            .andExpect(jsonPath("$.data.restoredMatches").value(5));
        mvc.perform(get(tp + "/summary"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalMatches").value(5))
            .andExpect(jsonPath("$.data.completedMatches").value(5));
    }

    @Test
    void threeWayTieBreakBySetRatioAndUnresolvedWhenSetsOnlyEqual() throws Exception {
        var t = created("/api/v1/tournaments", Map.of(
            "tournamentYear", 2026, "tournamentName", "동률산정 테스트",
            "startDate", "2026-12-22", "endDate", "2026-12-22"
        ));
        var comp = created(tournamentPath(t) + "/competitions", Map.of("criteriaId", 3));
        int cid = comp.path("competitionId").asInt();

        long m1 = createMember("선수A", "M", "6부", "클럽1", true, 1980);
        long m2 = createMember("선수B", "M", "6부", "클럽2", true, 1981);
        long m3 = createMember("선수C", "M", "6부", "클럽3", true, 1982);
        long eA = created("/api/v1/competitions/" + cid + "/entries", Map.of("memberIds", List.of(m1))).path("entryId").asLong();
        long eB = created("/api/v1/competitions/" + cid + "/entries", Map.of("memberIds", List.of(m2))).path("entryId").asLong();
        long eC = created("/api/v1/competitions/" + cid + "/entries", Map.of("memberIds", List.of(m3))).path("entryId").asLong();

        var drawRes = mvc.perform(body(post("/api/v1/competitions/" + cid + "/draw").with(admin()), Map.of(
            "format", "ROUND_ROBIN", "groupCount", 1, "bestOf", 5, "tableCount", 1
        ))).andExpect(status().isOk()).andReturn();
        JsonNode matches = json.readTree(drawRes.getResponse().getContentAsString()).path("data").path("groups").get(0).path("matches");

        // First make all three 1W 1L with identical 3:0 wins (sets-only, no points) -> tieUnresolved = true, all rank 1
        for (JsonNode m : matches) {
            long sideA = m.path("sideAEntryId").asLong();
            long sideB = m.path("sideBEntryId").asLong();
            int mid = m.path("matchId").asInt();
            // Cycle: eA > eB, eB > eC, eC > eA
            boolean aWins = (sideA == eA && sideB == eB) || (sideA == eB && sideB == eC) || (sideA == eC && sideB == eA);
            mvc.perform(body(put("/api/v1/matches/" + mid + "/result").with(admin()), Map.of(
                "sideASets", aWins ? 3 : 0,
                "sideBSets", aWins ? 0 : 3
            ))).andExpect(status().isOk());
        }

        mvc.perform(get("/api/v1/competitions/" + cid + "/standings"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groups[0].tieUnresolved").value(true))
            .andExpect(jsonPath("$.data.groups[0].rows[0].rank").value(1))
            .andExpect(jsonPath("$.data.groups[0].rows[1].rank").value(1))
            .andExpect(jsonPath("$.data.groups[0].rows[2].rank").value(1));

        // Update scores so set ratios separate them: eA beats eB 3:0, eB beats eC 3:1, eC beats eA 3:2
        // eA: 5/3 (1.67) > eC: 4/5 (0.80) > eB: 3/4 (0.75) -> tieUnresolved = false!
        for (JsonNode m : matches) {
            long sideA = m.path("sideAEntryId").asLong();
            long sideB = m.path("sideBEntryId").asLong();
            int mid = m.path("matchId").asInt();
            int aSets, bSets;
            if ((sideA == eA && sideB == eB) || (sideA == eB && sideB == eA)) {
                aSets = sideA == eA ? 3 : 0; bSets = sideA == eA ? 0 : 3;
            } else if ((sideA == eB && sideB == eC) || (sideA == eC && sideB == eB)) {
                aSets = sideA == eB ? 3 : 1; bSets = sideA == eB ? 1 : 3;
            } else {
                aSets = sideA == eC ? 3 : 2; bSets = sideA == eC ? 2 : 3;
            }
            mvc.perform(body(put("/api/v1/matches/" + mid + "/result").with(admin()), Map.of(
                "sideASets", aSets, "sideBSets", bSets
            ))).andExpect(status().isOk());
        }

        mvc.perform(get("/api/v1/competitions/" + cid + "/standings"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groups[0].tieUnresolved").value(false))
            .andExpect(jsonPath("$.data.groups[0].rows[0].entryId").value(eA))
            .andExpect(jsonPath("$.data.groups[0].rows[0].rank").value(1))
            .andExpect(jsonPath("$.data.groups[0].rows[1].entryId").value(eC))
            .andExpect(jsonPath("$.data.groups[0].rows[1].rank").value(2))
            .andExpect(jsonPath("$.data.groups[0].rows[2].entryId").value(eB))
            .andExpect(jsonPath("$.data.groups[0].rows[2].rank").value(3));
    }

    @Test
    void openApiDocsExposesAllNewEndpointsWithConcreteTypedResponseSchemas() throws Exception {
        var res = mvc.perform(get("/v3/api-docs"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.paths['/api/v1/tournaments/{year}/{id}/summary']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/members']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/members/bulk']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/members/{memberId}']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/event-criteria']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/event-criteria'].post").exists())
            .andExpect(jsonPath("$.paths['/api/v1/event-criteria/{criteriaId}']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/event-criteria/{criteriaId}'].put").exists())
            .andExpect(jsonPath("$.paths['/api/v1/event-criteria/{criteriaId}'].delete").exists())
            .andExpect(jsonPath("$.paths['/api/v1/competitions/{competitionId}/entries']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/competitions/{competitionId}/entries/{entryId}']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/competitions/{competitionId}/draw']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/matches/{matchId}/result']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/competitions/{competitionId}/standings']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/competitions/{competitionId}/awards']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/tournaments/{year}/{id}/backup']").exists())
            .andExpect(jsonPath("$.paths['/api/v1/tournaments/restore']").exists())
            .andExpect(jsonPath("$.components.schemas.MemberResponse").exists())
            .andExpect(jsonPath("$.components.schemas.MemberBulkRequest").exists())
            .andExpect(jsonPath("$.components.schemas.MemberBulkResponse").exists())
            .andExpect(jsonPath("$.components.schemas.EventCriteriaRequest").exists())
            .andExpect(jsonPath("$.components.schemas.EventCriteriaResponse").exists())
            .andExpect(jsonPath("$.components.schemas.TournamentSummaryResponse").exists())
            .andExpect(jsonPath("$.components.schemas.EntryResponse").exists())
            .andExpect(jsonPath("$.components.schemas.DrawResponse").exists())
            .andExpect(jsonPath("$.components.schemas.MatchResponse").exists())
            .andExpect(jsonPath("$.components.schemas.StandingsResponse").exists())
            .andExpect(jsonPath("$.components.schemas.CompetitionAwardsResponse").exists())
            .andExpect(jsonPath("$.components.schemas.TournamentBackupPayload").exists())
            .andExpect(jsonPath("$.components.schemas.TournamentRestoreResponse").exists())
            .andReturn();

        JsonNode doc = json.readTree(res.getResponse().getContentAsString());
        List<String> targetPaths = List.of(
            "/api/v1/tournaments",
            "/api/v1/tournaments/{year}/{id}",
            "/api/v1/tournaments/{year}/{id}/summary",
            "/api/v1/tournaments/{year}/{tournamentId}/competitions",
            "/api/v1/members",
            "/api/v1/members/bulk",
            "/api/v1/members/{memberId}",
            "/api/v1/event-criteria",
            "/api/v1/event-criteria/{criteriaId}",
            "/api/v1/competitions/{competitionId}/entries",
            "/api/v1/competitions/{competitionId}/entries/{entryId}",
            "/api/v1/competitions/{competitionId}/draw",
            "/api/v1/competitions/{competitionId}/matches",
            "/api/v1/matches/{matchId}/result",
            "/api/v1/competitions/{competitionId}/standings",
            "/api/v1/groups/{id}/ranking",
            "/api/v1/competitions/{competitionId}/awards",
            "/api/v1/tournaments/{year}/{id}/backup",
            "/api/v1/tournaments/restore"
        );
        for (String p : targetPaths) {
            String pathJson = doc.path("paths").path(p).toString();
            assertThat(pathJson).as("Path " + p + " must not erase schema to ApiResponseObject")
                .doesNotContain("ApiResponseObject");
        }

        // Verify MemberRequest.division pattern & openDivision field across all required schemas
        JsonNode schemas = doc.path("components").path("schemas");
        JsonNode memberReqSchema = schemas.path("MemberRequest");
        assertThat(memberReqSchema.path("properties").path("division").path("pattern").asText())
            .isEqualTo("^(-3|-2|-1|0|[1-9]|1[0-3])부$");
        assertThat(memberReqSchema.path("properties").has("openDivision")).isTrue();
        assertThat(memberReqSchema.path("properties").path("openDivision").path("pattern").asText())
            .isEqualTo("^(ACE|[1-9]부|희망부)$");
        List<String> reqFields = new ArrayList<>();
        memberReqSchema.path("required").forEach(n -> reqFields.add(n.asText()));
        assertThat(reqFields).contains("division").doesNotContain("openDivision");

        assertThat(schemas.path("MemberResponse").path("properties").has("openDivision")).isTrue();
        assertThat(schemas.path("EntryMemberItem").path("properties").has("openDivision")).isTrue();
        assertThat(schemas.path("MemberSnapshot").path("properties").has("openDivision")).isTrue();

        JsonNode bulkReqSchema = schemas.path("MemberBulkRequest");
        assertThat(bulkReqSchema.path("properties").has("members")).isTrue();
        assertThat(bulkReqSchema.path("properties").has("onDuplicate")).isTrue();
        assertThat(bulkReqSchema.path("properties").path("members").path("maxItems").asInt()).isEqualTo(500);
        JsonNode bulkResSchema = schemas.path("MemberBulkResponse");
        assertThat(bulkResSchema.path("properties").has("totalCount")).isTrue();
        assertThat(bulkResSchema.path("properties").has("createdCount")).isTrue();
        assertThat(bulkResSchema.path("properties").has("skippedCount")).isTrue();
        assertThat(bulkResSchema.path("properties").has("failedCount")).isTrue();
        assertThat(bulkResSchema.path("properties").has("created")).isTrue();
        assertThat(bulkResSchema.path("properties").has("errors")).isTrue();

        JsonNode criteriaReqSchema = schemas.path("EventCriteriaRequest");
        assertThat(criteriaReqSchema.path("properties").path("category").path("pattern").asText())
            .isEqualTo("^(SINGLES|DOUBLES|MIXED_DOUBLES|TEAM)$");
        assertThat(criteriaReqSchema.path("properties").path("regionScope").path("pattern").asText())
            .isEqualTo("^(OPEN|LOCAL)$");
        assertThat(criteriaReqSchema.path("properties").path("gender").path("pattern").asText())
            .isEqualTo("^(M|F|MIXED|ANY)$");
        assertThat(criteriaReqSchema.path("properties").has("divisionRange")).isTrue();
        assertThat(criteriaReqSchema.path("properties").has("handicapSumMin")).isTrue();
        assertThat(criteriaReqSchema.path("properties").has("handicapSumMax")).isTrue();
        assertThat(criteriaReqSchema.path("properties").has("maxHandicap")).isTrue();
        assertThat(criteriaReqSchema.path("properties").has("description")).isTrue();
        assertThat(criteriaReqSchema.path("properties").has("displayOrder")).isTrue();

        // Verify 7/8/9-set OpenAPI schema constraints (bestOf 3..9, setNumber 1..9, maxItems 9, DRAW enum)
        JsonNode drawReqSchema = schemas.path("DrawGenerateRequest");
        assertThat(drawReqSchema.path("properties").path("bestOf").path("minimum").asInt()).isEqualTo(3);
        assertThat(drawReqSchema.path("properties").path("bestOf").path("maximum").asInt()).isEqualTo(9);
        assertThat(drawReqSchema.path("properties").has("playAllSets")).isTrue();

        JsonNode setPointSchema = schemas.path("SetPointItem");
        assertThat(setPointSchema.path("properties").path("setNumber").path("minimum").asInt()).isEqualTo(1);
        assertThat(setPointSchema.path("properties").path("setNumber").path("maximum").asInt()).isEqualTo(9);
        assertThat(schemas.path("MatchResultRequest").path("properties").path("sets").path("maxItems").asInt()).isEqualTo(9);

        JsonNode scoreSchema = schemas.path("Score");
        assertThat(scoreSchema.path("properties").path("setNumber").path("minimum").asInt()).isEqualTo(1);
        assertThat(scoreSchema.path("properties").path("setNumber").path("maximum").asInt()).isEqualTo(9);
        assertThat(schemas.path("Batch").path("properties").path("sets").path("maxItems").asInt()).isEqualTo(9);

        List<String> winnerEnums = new ArrayList<>();
        schemas.path("MatchResponse").path("properties").path("winnerSide").path("enum")
            .forEach(n -> winnerEnums.add(n.asText()));
        if (winnerEnums.isEmpty()) {
            schemas.path("WinnerSide").path("enum").forEach(n -> winnerEnums.add(n.asText()));
        }
        assertThat(winnerEnums).contains("SIDE_A", "SIDE_B", "DRAW");
    }

    @Test
    void memberDivisionAndOpenDivisionValidationNormalizationAndLegacyCompatibility() throws Exception {
        // 1) Valid local divisions (-3부, 0부, 13부) & openDivision = null / "" / "ACE" / "6부" / "희망부"
        Map<String, Object> reqNeg3 = new LinkedHashMap<>();
        reqNeg3.put("name", "선수마삼");
        reqNeg3.put("gender", "M");
        reqNeg3.put("division", "-3부");
        reqNeg3.put("openDivision", null);
        JsonNode createdNeg3 = created("/api/v1/members", reqNeg3);
        long idNeg3 = createdNeg3.path("memberId").asLong();
        assertThat(createdNeg3.path("division").asText()).isEqualTo("-3부");
        assertThat(createdNeg3.has("openDivision")).isTrue();
        assertThat(createdNeg3.path("openDivision").isNull()).isTrue();

        // Empty string "" in openDivision normalized to null on create
        JsonNode createdZero = created("/api/v1/members", Map.of(
            "name", "선수영부",
            "gender", "M",
            "division", "0부",
            "openDivision", ""
        ));
        long idZero = createdZero.path("memberId").asLong();
        assertThat(createdZero.path("division").asText()).isEqualTo("0부");
        assertThat(createdZero.path("openDivision").isNull()).isTrue();

        // division = "13부", openDivision = "희망부"
        JsonNode created13 = created("/api/v1/members", Map.of(
            "name", "선수십삼",
            "gender", "F",
            "division", "13부",
            "openDivision", "희망부"
        ));
        long id13 = created13.path("memberId").asLong();
        assertThat(created13.path("division").asText()).isEqualTo("13부");
        assertThat(created13.path("openDivision").asText()).isEqualTo("희망부");

        // Update tests with "ACE", "6부", and "" -> null
        mvc.perform(body(put("/api/v1/members/" + idNeg3).with(admin()), Map.of(
            "name", "선수마삼",
            "gender", "M",
            "division", "-2부",
            "openDivision", "ACE"
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.division").value("-2부"))
            .andExpect(jsonPath("$.data.openDivision").value("ACE"));

        mvc.perform(body(put("/api/v1/members/" + idZero).with(admin()), Map.of(
            "name", "선수영부",
            "gender", "M",
            "division", "10부",
            "openDivision", "6부"
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.division").value("10부"))
            .andExpect(jsonPath("$.data.openDivision").value("6부"));

        mvc.perform(body(put("/api/v1/members/" + id13).with(admin()), Map.of(
            "name", "선수십삼",
            "gender", "F",
            "division", "13부",
            "openDivision", ""
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.division").value("13부"))
            .andExpect(jsonPath("$.data.openDivision").value(nullValue()));

        // 2) Invalid division ("ACE", "14부", "-4부", "희망부") -> 400
        for (String badDiv : List.of("ACE", "14부", "-4부", "희망부")) {
            mvc.perform(body(post("/api/v1/members").with(admin()), Map.of(
                "name", "검증실패",
                "gender", "M",
                "division", badDiv
            ))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors.division").exists());
        }

        // 3) Invalid openDivision ("-1부", "0부", "10부", "INVALID") -> 400
        for (String badOpenDiv : List.of("-1부", "0부", "10부", "INVALID")) {
            mvc.perform(body(post("/api/v1/members").with(admin()), Map.of(
                "name", "검증실패",
                "gender", "M",
                "division", "5부",
                "openDivision", badOpenDiv
            ))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors.openDivision").exists());
        }

        // 4) Legacy DB row compatibility: existing member rows with division="ACE" or "희망부" read cleanly
        em.createNativeQuery("""
            INSERT INTO member (name, gender, division, open_division, is_local, is_hope_eligible, created_at, updated_at)
            VALUES ('레거시에이스', 'M', 'ACE', NULL, true, false, NOW(), NOW()),
                   ('레거시희망', 'F', '희망부', NULL, true, true, NOW(), NOW())
            """).executeUpdate();
        em.flush();

        mvc.perform(get("/api/v1/members?keyword=레거시"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.meta.total").value(2));
    }

    @Test
    void openVsLocalDivisionPriorityFallbackParsingAndLegacyBackupRestore() throws Exception {
        // 1) Unit check on divisionNumeric parsing for all values
        assertThat(CompetitionEntryService.divisionNumeric("-3부")).isEqualTo(-3);
        assertThat(CompetitionEntryService.divisionNumeric("-2부")).isEqualTo(-2);
        assertThat(CompetitionEntryService.divisionNumeric("-1부")).isEqualTo(-1);
        assertThat(CompetitionEntryService.divisionNumeric("0부")).isEqualTo(0);
        assertThat(CompetitionEntryService.divisionNumeric("1부")).isEqualTo(1);
        assertThat(CompetitionEntryService.divisionNumeric("9부")).isEqualTo(9);
        assertThat(CompetitionEntryService.divisionNumeric("10부")).isEqualTo(10);
        assertThat(CompetitionEntryService.divisionNumeric("11부")).isEqualTo(11);
        assertThat(CompetitionEntryService.divisionNumeric("12부")).isEqualTo(12);
        assertThat(CompetitionEntryService.divisionNumeric("13부")).isEqualTo(13);
        assertThat(CompetitionEntryService.divisionNumeric("ACE")).isEqualTo(-1);
        assertThat(CompetitionEntryService.divisionNumeric("희망부")).isEqualTo(10);

        // 2) Setup tournament & OPEN / LOCAL competitions
        var t = created("/api/v1/tournaments", Map.of(
            "tournamentYear", 2026,
            "tournamentName", "부수분리 검증 대회",
            "region", "마포구",
            "hostName", "AGOT",
            "startDate", "2026-12-23",
            "endDate", "2026-12-23"
        ));
        String tp = tournamentPath(t);

        int openSingles6 = created(tp + "/competitions", Map.of("criteriaId", 3)).path("competitionId").asInt();  // 남자6부(오픈)
        int openSinglesAce3 = created(tp + "/competitions", Map.of("criteriaId", 1)).path("competitionId").asInt(); // 남자ACE~3부(오픈)
        int localSingles6 = created(tp + "/competitions", Map.of("criteriaId", 4)).path("competitionId").asInt(); // 남자6부(관내)
        int localSingles7 = created(tp + "/competitions", Map.of("criteriaId", 5)).path("competitionId").asInt(); // 남자7부(관내)
        int openDoubles = created(tp + "/competitions", Map.of("criteriaId", 17)).path("competitionId").asInt();  // 남자오픈복식 부수합 5~12(오픈)
        int localDoubles = created(tp + "/competitions", Map.of("criteriaId", 18)).path("competitionId").asInt(); // 남자 상위부 부수합 10~15(관내)

        // Player A: 관내 7부, 오픈 6부
        long pA = createMember("선수A", "M", "7부", "6부", "AGOT", true, 1985);
        // Player B: 관내 6부, 오픈 미등록(null) -> 오픈 종목에서 관내 6부 fallback!
        long pB = createMember("선수B", "M", "6부", null, "마포클", true, 1986);
        // Player C: 관내 7부, 오픈 ACE -> 오픈 종목에서 ACE(-1), 관내 종목에서 7부(7)!
        long pC = createMember("선수C", "M", "7부", "ACE", "서교클", true, 1987);
        // Player D: 관내 -3부, 오픈 미등록(null) -> 오픈 ACE~3부에서 -3부 fallback!
        long pD = createMember("선수D", "M", "-3부", null, "합정클", true, 1988);

        // OPEN singles 6부: pA uses openDivision="6부" -> CONFIRMED, divisionLabel="6부"
        JsonNode eOpenA = created("/api/v1/competitions/" + openSingles6 + "/entries", Map.of("memberIds", List.of(pA)));
        assertThat(eOpenA.path("eligibilityStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(eOpenA.path("divisionLabel").asText()).isEqualTo("6부");
        assertThat(eOpenA.path("members").get(0).path("division").asText()).isEqualTo("7부");
        assertThat(eOpenA.path("members").get(0).path("openDivision").asText()).isEqualTo("6부");

        // OPEN singles 6부: pB has openDivision=null -> fallback to division="6부" -> CONFIRMED, divisionLabel="6부"
        JsonNode eOpenB = created("/api/v1/competitions/" + openSingles6 + "/entries", Map.of("memberIds", List.of(pB)));
        assertThat(eOpenB.path("eligibilityStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(eOpenB.path("divisionLabel").asText()).isEqualTo("6부");
        assertThat(eOpenB.path("members").get(0).path("openDivision").isNull()).isTrue();

        // OPEN singles ACE~3부: pD has division="-3부", openDivision=null -> fallback "-3부" -> CONFIRMED
        JsonNode eOpenD = created("/api/v1/competitions/" + openSinglesAce3 + "/entries", Map.of("memberIds", List.of(pD)));
        assertThat(eOpenD.path("eligibilityStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(eOpenD.path("divisionLabel").asText()).isEqualTo("-3부");

        // LOCAL singles: pA (관내 7부, 오픈 6부) -> 남자6부(관내)에서는 관내 7부가 적용되어 WARNING & divisionLabel="7부"
        JsonNode eLocal6A = created("/api/v1/competitions/" + localSingles6 + "/entries", Map.of("memberIds", List.of(pA)));
        assertThat(eLocal6A.path("eligibilityStatus").asText()).isEqualTo("WARNING");
        assertThat(eLocal6A.path("eligibilityMessage").asText()).contains("7부");
        assertThat(eLocal6A.path("divisionLabel").asText()).isEqualTo("7부");

        // LOCAL singles 7부: pA -> 관내 7부 적용되어 CONFIRMED & divisionLabel="7부"
        JsonNode eLocal7A = created("/api/v1/competitions/" + localSingles7 + "/entries", Map.of("memberIds", List.of(pA)));
        assertThat(eLocal7A.path("eligibilityStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(eLocal7A.path("divisionLabel").asText()).isEqualTo("7부");

        // OPEN doubles (합 5~12): pC(오픈 ACE = -1) + pB(오픈 null -> 관내 6부 = 6) => 합 5 -> CONFIRMED, divisionLabel="ACE / 6부"
        JsonNode eOpenDoubles = created("/api/v1/competitions/" + openDoubles + "/entries", Map.of("memberIds", List.of(pC, pB)));
        assertThat(eOpenDoubles.path("eligibilityStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(eOpenDoubles.path("divisionLabel").asText()).isEqualTo("ACE / 6부");

        // GET entries also preserves regionScope-based divisionLabel & members[].openDivision
        mvc.perform(get("/api/v1/competitions/" + openDoubles + "/entries"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].divisionLabel").value("ACE / 6부"))
            .andExpect(jsonPath("$.data[0].members[0].division").value("7부"))
            .andExpect(jsonPath("$.data[0].members[0].openDivision").value("ACE"))
            .andExpect(jsonPath("$.data[0].members[1].division").value("6부"))
            .andExpect(jsonPath("$.data[0].members[1].openDivision").value(nullValue()));

        // LOCAL doubles (합 10~15, 개인 5~9부): pA(관내 7부, 오픈 6부) + create partner pE(관내 8부, 오픈 1부)
        // If openDivision were used (6 + 1 = 7), it would fail 10~15; using LOCAL division (7 + 8 = 15) -> CONFIRMED, divisionLabel="7부 / 8부"!
        long pE = createMember("선수E", "M", "8부", "1부", "망원클", true, 1989);
        JsonNode eLocalDoubles = created("/api/v1/competitions/" + localDoubles + "/entries", Map.of("memberIds", List.of(pA, pE)));
        assertThat(eLocalDoubles.path("eligibilityStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(eLocalDoubles.path("divisionLabel").asText()).isEqualTo("7부 / 8부");

        // 3) Backup includes openDivision, and legacy backup JSON without openDivision key restores with openDivision=null
        var backupRes = mvc.perform(get(tp + "/backup").with(admin()))
            .andExpect(status().isOk())
            .andReturn();
        ObjectNode backupData = (ObjectNode) json.readTree(backupRes.getResponse().getContentAsString()).path("data");
        assertThat(backupData.path("members").get(0).has("openDivision")).isTrue();

        // Simulate legacy backup JSON where openDivision key did not exist at all, and memberId doesn't match existing DB
        for (JsonNode mNode : backupData.path("members")) {
            ObjectNode obj = (ObjectNode) mNode;
            obj.remove("openDivision");
            obj.put("name", obj.path("name").asText() + "_복원");
        }
        var restoreRes = mvc.perform(body(post("/api/v1/tournaments/restore?mode=copy").with(admin()), backupData))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.mode").value("copy"))
            .andReturn();
        assertThat(json.readTree(restoreRes.getResponse().getContentAsString()).path("data").path("restoredEntries").asInt())
            .isGreaterThan(0);

        mvc.perform(get("/api/v1/members?keyword=선수A_복원"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].name").value("선수A_복원"))
            .andExpect(jsonPath("$.data[0].openDivision").value(nullValue()));
    }

    @Test
    void memberBulkRegistrationPermissionsPartialSuccessAndDuplicatePolicies() throws Exception {
        var normalUser = user("BulkNonAdmin");

        Map<String, Object> validRow1 = Map.of("name", "일괄김", "gender", "M", "division", "-3부", "openDivision", "ACE", "clubName", "AGOT", "isLocal", true);
        Map<String, Object> validRow2 = Map.of("name", "일괄이", "gender", "F", "division", "6부", "openDivision", "", "clubName", "MapoClub", "isLocal", true);
        Map<String, Object> validRow3 = Map.of("name", "일괄박", "gender", "M", "division", "13부", "openDivision", "희망부", "clubName", "Seogyo", "isLocal", false);
        Map<String, Object> invalidRow = Map.of("name", "홍길동", "gender", "M", "division", "14부", "clubName", "AGOT");

        // 1) Auth checks: unauthenticated -> 401, non-ADMIN -> 403
        mvc.perform(body(post("/api/v1/members/bulk"), Map.of("members", List.of(validRow1))))
            .andExpect(status().isUnauthorized());
        mvc.perform(body(post("/api/v1/members/bulk").with(member(normalUser.getUserId())), Map.of("members", List.of(validRow1))))
            .andExpect(status().isForbidden());

        // 2) Size constraints: empty -> 400, >500 -> 400, invalid onDuplicate -> 400
        mvc.perform(body(post("/api/v1/members/bulk").with(admin()), Map.of("members", List.of())))
            .andExpect(status().isBadRequest());
        List<Map<String, Object>> over500 = Collections.nCopies(501, validRow1);
        mvc.perform(body(post("/api/v1/members/bulk").with(admin()), Map.of("members", over500)))
            .andExpect(status().isBadRequest());
        mvc.perform(body(post("/api/v1/members/bulk").with(admin()), Map.of("members", List.of(validRow1), "onDuplicate", "UPDATE")))
            .andExpect(status().isBadRequest());

        // 3) 3 valid + 1 invalid mixed request -> partial success (createdCount=3, failedCount=1, index=3)
        var mixedRes = mvc.perform(body(post("/api/v1/members/bulk").with(admin()), Map.of(
            "members", List.of(validRow1, validRow2, validRow3, invalidRow)
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.totalCount").value(4))
            .andExpect(jsonPath("$.data.createdCount").value(3))
            .andExpect(jsonPath("$.data.skippedCount").value(0))
            .andExpect(jsonPath("$.data.failedCount").value(1))
            .andExpect(jsonPath("$.data.created.length()").value(3))
            .andExpect(jsonPath("$.data.created[0].division").value("-3부"))
            .andExpect(jsonPath("$.data.created[0].openDivision").value("ACE"))
            .andExpect(jsonPath("$.data.created[1].openDivision").value(nullValue()))
            .andExpect(jsonPath("$.data.created[2].division").value("13부"))
            .andExpect(jsonPath("$.data.created[2].openDivision").value("희망부"))
            .andExpect(jsonPath("$.data.errors.length()").value(1))
            .andExpect(jsonPath("$.data.errors[0].index").value(3))
            .andExpect(jsonPath("$.data.errors[0].name").value("홍길동"))
            .andExpect(jsonPath("$.data.errors[0].message").isNotEmpty())
            .andReturn();
        assertThat(json.readTree(mixedRes.getResponse().getContentAsString()).path("data").path("errors").get(0).path("message").asText())
            .contains("관내부수");

        // 4) Duplicate policy tests (name + clubName trimmed & case-insensitive)
        // 4a) Default onDuplicate = ALLOW -> duplicate (" 일괄김 ", "agot ") is created
        mvc.perform(body(post("/api/v1/members/bulk").with(admin()), Map.of(
            "members", List.of(Map.of("name", " 일괄김 ", "gender", "M", "division", "5부", "clubName", "agot "))
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalCount").value(1))
            .andExpect(jsonPath("$.data.createdCount").value(1))
            .andExpect(jsonPath("$.data.skippedCount").value(0))
            .andExpect(jsonPath("$.data.failedCount").value(0));

        // 4b) onDuplicate = SKIP -> existing (" 일괄김 ", "AGOT ") skipped, new player created
        mvc.perform(body(post("/api/v1/members/bulk").with(admin()), Map.of(
            "onDuplicate", "SKIP",
            "members", List.of(
                Map.of("name", " 일괄김 ", "gender", "M", "division", "5부", "clubName", "AGOT "),
                Map.of("name", "신규최", "gender", "F", "division", "2부", "openDivision", "3부", "clubName", "AGOT")
            )
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalCount").value(2))
            .andExpect(jsonPath("$.data.createdCount").value(1))
            .andExpect(jsonPath("$.data.skippedCount").value(1))
            .andExpect(jsonPath("$.data.failedCount").value(0))
            .andExpect(jsonPath("$.data.created[0].name").value("신규최"));

        // 4c) onDuplicate = FAIL -> existing ("신규최", "agot") fails with error at index 0, another new player at index 1 succeeds
        mvc.perform(body(post("/api/v1/members/bulk").with(admin()), Map.of(
            "onDuplicate", "FAIL",
            "members", List.of(
                Map.of("name", "신규최", "gender", "F", "division", "2부", "clubName", "agot"),
                Map.of("name", "신규정", "gender", "M", "division", "0부", "clubName", "AGOT")
            )
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalCount").value(2))
            .andExpect(jsonPath("$.data.createdCount").value(1))
            .andExpect(jsonPath("$.data.skippedCount").value(0))
            .andExpect(jsonPath("$.data.failedCount").value(1))
            .andExpect(jsonPath("$.data.errors[0].index").value(0))
            .andExpect(jsonPath("$.data.errors[0].name").value("신규최"));
    }

    @Test
    void eventCriteriaCrudTeamCategoryPermissionsOrderingAndDeleteInUseConflict() throws Exception {
        var normalUser = user("CriteriaNonAdmin");

        Map<String, Object> validTeamReq = new LinkedHashMap<>();
        validTeamReq.put("category", "TEAM");
        validTeamReq.put("name", "남자 단체전(오픈)");
        validTeamReq.put("gender", null); // omitted/null -> defaults to ANY
        validTeamReq.put("regionScope", "OPEN");
        validTeamReq.put("divisionRange", "부수합 15 이하");
        validTeamReq.put("handicapSumMin", null);
        validTeamReq.put("handicapSumMax", 15);
        validTeamReq.put("maxHandicap", 3);
        validTeamReq.put("description", "3인 단체전 오픈 종목 기준");
        // displayOrder omitted -> auto max(25) + 1 = 26

        // 1) Auth checks: unauthenticated -> 401, non-ADMIN USER -> 403 for POST/PUT/DELETE
        mvc.perform(body(post("/api/v1/event-criteria"), validTeamReq))
            .andExpect(status().isUnauthorized());
        mvc.perform(body(post("/api/v1/event-criteria").with(member(normalUser.getUserId())), validTeamReq))
            .andExpect(status().isForbidden());
        mvc.perform(body(put("/api/v1/event-criteria/1").with(member(normalUser.getUserId())), validTeamReq))
            .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v1/event-criteria/1").with(member(normalUser.getUserId())))
            .andExpect(status().isForbidden());

        // 2) Validation failures -> 400 Bad Request
        // 2a) handicapSumMin > handicapSumMax
        mvc.perform(body(post("/api/v1/event-criteria").with(admin()), Map.of(
            "category", "TEAM",
            "name", "잘못된 부수합 단체전",
            "regionScope", "OPEN",
            "divisionRange", "15 ~ 10",
            "handicapSumMin", 15,
            "handicapSumMax", 10
        ))).andExpect(status().isBadRequest());

        // 2b) Invalid category / regionScope / gender
        mvc.perform(body(post("/api/v1/event-criteria").with(admin()), Map.of(
            "category", "QUAD",
            "name", "잘못된유형",
            "regionScope", "OPEN",
            "divisionRange", "1~3부"
        ))).andExpect(status().isBadRequest());

        mvc.perform(body(post("/api/v1/event-criteria").with(admin()), Map.of(
            "category", "TEAM",
            "name", "잘못된지역",
            "regionScope", "NATIONAL",
            "divisionRange", "1~3부"
        ))).andExpect(status().isBadRequest());

        mvc.perform(body(post("/api/v1/event-criteria").with(admin()), Map.of(
            "category", "TEAM",
            "name", "잘못된성별",
            "gender", "X",
            "regionScope", "OPEN",
            "divisionRange", "1~3부"
        ))).andExpect(status().isBadRequest());

        validTeamReq.put("gender", "");
        mvc.perform(body(post("/api/v1/event-criteria").with(admin()), validTeamReq))
            .andExpect(status().isBadRequest());
        validTeamReq.remove("gender");

        // 3) Create TEAM criteria (201 Created, categoryLabel="단체전", default gender="ANY", auto displayOrder=26)
        JsonNode created1 = created("/api/v1/event-criteria", validTeamReq);
        int teamId1 = created1.path("criteriaId").asInt();
        assertThat(created1.path("category").asText()).isEqualTo("TEAM");
        assertThat(created1.path("categoryLabel").asText()).isEqualTo("단체전");
        assertThat(created1.path("gender").asText()).isEqualTo("ANY");
        assertThat(created1.path("displayOrder").asInt()).isEqualTo(26);

        // Create second TEAM criteria with explicit displayOrder=10 -> should sort BEFORE displayOrder=26
        JsonNode created2 = created("/api/v1/event-criteria", Map.of(
            "category", "TEAM",
            "name", "관내 클럽 단체전",
            "gender", "MIXED",
            "regionScope", "LOCAL",
            "divisionRange", "부수합 20 이하",
            "handicapSumMax", 20,
            "maxHandicap", 4,
            "displayOrder", 10
        ));
        int teamId2 = created2.path("criteriaId").asInt();
        assertThat(created2.path("categoryLabel").asText()).isEqualTo("단체전");
        assertThat(created2.path("displayOrder").asInt()).isEqualTo(10);

        // GET /api/v1/event-criteria?category=TEAM returns both sorted by displayOrder asc (10 -> 26)
        mvc.perform(get("/api/v1/event-criteria?category=TEAM"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(2))
            .andExpect(jsonPath("$.data[0].criteriaId").value(teamId2))
            .andExpect(jsonPath("$.data[0].displayOrder").value(10))
            .andExpect(jsonPath("$.data[1].criteriaId").value(teamId1))
            .andExpect(jsonPath("$.data[1].displayOrder").value(26));

        mvc.perform(body(put("/api/v1/event-criteria/" + teamId1).with(admin()), validTeamReq))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.displayOrder").value(27));

        // 4) PUT update criteria & verify displayOrder / fields reflection
        mvc.perform(body(put("/api/v1/event-criteria/" + teamId1).with(admin()), Map.of(
            "category", "TEAM",
            "name", "남자 3인 단체전(오픈)",
            "gender", "M",
            "regionScope", "OPEN",
            "divisionRange", "부수합 15 이하",
            "handicapSumMax", 15,
            "maxHandicap", 3,
            "description", "수정된 3인 단체전 기준",
            "displayOrder", 5
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("남자 3인 단체전(오픈)"))
            .andExpect(jsonPath("$.data.gender").value("M"))
            .andExpect(jsonPath("$.data.categoryLabel").value("단체전"))
            .andExpect(jsonPath("$.data.displayOrder").value(5));

        // Verify order flipped after displayOrder updated to 5 (5 -> 10)
        mvc.perform(get("/api/v1/event-criteria?category=TEAM"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].criteriaId").value(teamId1))
            .andExpect(jsonPath("$.data[1].criteriaId").value(teamId2));

        // 5) Create Competition linked to TEAM criteriaId -> eventType="TEAM", matchFormat="TEAM"
        var t = created("/api/v1/tournaments", Map.of(
            "tournamentYear", 2026,
            "tournamentName", "단체전 기준 연동 대회",
            "region", "마포구",
            "hostName", "AGOT",
            "startDate", "2026-12-23",
            "endDate", "2026-12-23"
        ));
        JsonNode teamComp = created(tournamentPath(t) + "/competitions", Map.of("criteriaId", teamId1));
        int teamCompId = teamComp.path("competitionId").asInt();
        assertThat(teamComp.path("competitionName").asText()).isEqualTo("남자 3인 단체전(오픈)");
        assertThat(teamComp.path("eventType").asText()).isEqualTo("TEAM");
        assertThat(teamComp.path("matchFormat").asText()).isEqualTo("TEAM");

        // Register a 3-player team entry into the TEAM competition and verify handicapSumMax=15 check (4+5+6=15 -> CONFIRMED)
        long tm1 = createMember("단체김", "M", "4부", "4부", "AGOT", true, 1985);
        long tm2 = createMember("단체이", "M", "5부", "5부", "AGOT", true, 1986);
        long tm3 = createMember("단체박", "M", "6부", "6부", "AGOT", true, 1987);
        JsonNode teamEntry = created("/api/v1/competitions/" + teamCompId + "/entries", Map.of("memberIds", List.of(tm1, tm2, tm3)));
        assertThat(teamEntry.path("eligibilityStatus").asText()).isEqualTo("CONFIRMED");
        assertThat(teamEntry.path("displayName").asText()).isEqualTo("단체김 / 단체이 / 단체박");

        // 6) DELETE referenced criteria -> 409 Conflict ("사용 중인 종목 기준은 삭제할 수 없습니다.")
        mvc.perform(delete("/api/v1/event-criteria/" + teamId1).with(admin()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error.message").value("사용 중인 종목 기준은 삭제할 수 없습니다."));

        // 7) DELETE unreferenced criteria -> 200 OK & subsequent GET -> 404 Not Found
        mvc.perform(delete("/api/v1/event-criteria/" + teamId2).with(admin()))
            .andExpect(status().isOk());
        mvc.perform(get("/api/v1/event-criteria/" + teamId2))
            .andExpect(status().isNotFound());
    }

    private List<Map<String, Object>> buildSetItems(int aWins, int bWins) {
        List<Map<String, Object>> items = new ArrayList<>(aWins + bWins);
        int seq = 1;
        // Put ALL of Side A's wins first so post-majority sets are exercised directly
        for (int i = 0; i < aWins; i++) {
            items.add(Map.of("setNumber", seq++, "sideAPoint", 11, "sideBPoint", 7));
        }
        for (int i = 0; i < bWins; i++) {
            items.add(Map.of("setNumber", seq++, "sideAPoint", 7, "sideBPoint", 11));
        }
        return items;
    }

    @Test
    void teamSevenEightNineSetDrawsFullSetsDraw44StandingsSetEndpointsAndBackupRestore() throws Exception {
        var t = created("/api/v1/tournaments", Map.of(
            "tournamentYear", 2026,
            "tournamentName", "7·8·9세트 단체전 검증 대회",
            "region", "마포구",
            "hostName", "AGOT",
            "startDate", "2026-12-25",
            "endDate", "2026-12-25"
        ));
        String tp = tournamentPath(t);

        long p1 = createMember("단체선수1", "M", "3부", "3부", "클럽A", true, 1985);
        long p2 = createMember("단체선수2", "M", "4부", "4부", "클럽A", true, 1986);
        long p3 = createMember("단체선수3", "M", "4부", "4부", "클럽B", true, 1987);
        long p4 = createMember("단체선수4", "M", "5부", "5부", "클럽B", true, 1988);
        long p5 = createMember("단체선수5", "M", "5부", "5부", "클럽C", true, 1989);
        long p6 = createMember("단체선수6", "M", "6부", "6부", "클럽C", true, 1990);

        // Competition 1: test bestOf = 7, 8, 9 draw generation, bestOf = 10 & 6 rejection, and 8-set 4:4 GROUP vs KNOCKOUT
        int teamCriteriaId = created("/api/v1/event-criteria", Map.of(
            "category", "TEAM",
            "name", "8세트 오픈 단체전",
            "regionScope", "OPEN",
            "divisionRange", "부수합 제한 없음"
        )).path("criteriaId").asInt();
        int comp8 = created(tp + "/competitions", Map.of("criteriaId", teamCriteriaId)).path("competitionId").asInt();
        long e1 = created("/api/v1/competitions/" + comp8 + "/entries", Map.of("memberIds", List.of(p1, p2))).path("entryId").asLong();
        long e2 = created("/api/v1/competitions/" + comp8 + "/entries", Map.of("memberIds", List.of(p3, p4))).path("entryId").asLong();
        long e3 = created("/api/v1/competitions/" + comp8 + "/entries", Map.of("memberIds", List.of(p5, p6))).path("entryId").asLong();

        // Reject bestOf = 10 and bestOf = 6 -> 400
        mvc.perform(body(post("/api/v1/competitions/" + comp8 + "/draw").with(admin()), Map.of("bestOf", 10)))
            .andExpect(status().isBadRequest());
        mvc.perform(body(post("/api/v1/competitions/" + comp8 + "/draw").with(admin()), Map.of("bestOf", 6)))
            .andExpect(status().isBadRequest());

        // Accept bestOf = 7 -> regenerate with bestOf = 9 -> regenerate with bestOf = 8 (1 group of 3 + knockout final)
        mvc.perform(body(post("/api/v1/competitions/" + comp8 + "/draw").with(admin()), Map.of(
            "format", "ROUND_ROBIN", "bestOf", 7, "playAllSets", true
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.settings.bestOf").value(7))
            .andExpect(jsonPath("$.data.settings.playAllSets").value(true));

        mvc.perform(body(post("/api/v1/competitions/" + comp8 + "/draw").with(admin()), Map.of(
            "format", "ROUND_ROBIN", "bestOf", 9, "playAllSets", true, "regenerate", true
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.settings.bestOf").value(9));

        var draw8Res = mvc.perform(body(post("/api/v1/competitions/" + comp8 + "/draw").with(admin()), Map.of(
            "format", "GROUP_THEN_KNOCKOUT",
            "groupCount", 1,
            "qualifyPerGroup", 2,
            "bestOf", 8,
            "playAllSets", true,
            "regenerate", true
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.settings.bestOf").value(8))
            .andReturn();
        JsonNode draw8 = json.readTree(draw8Res.getResponse().getContentAsString()).path("data");
        JsonNode gMatches = draw8.path("groups").get(0).path("matches");
        int koFinalId = draw8.path("knockout").get(0).path("matches").get(0).path("matchId").asInt();

        // Complete the 3 group matches in 8-set mode:
        // e1 vs e2 -> 4:4 DRAW (with 8 detailed sets!)
        // e1 vs e3 -> e1 wins 6:2
        // e2 vs e3 -> e2 wins 5:3
        int drawMatchId = -1;
        for (JsonNode gm : gMatches) {
            int mid = gm.path("matchId").asInt();
            long sa = gm.path("sideAEntryId").asLong();
            long sb = gm.path("sideBEntryId").asLong();
            if ((sa == e1 && sb == e2) || (sa == e2 && sb == e1)) {
                drawMatchId = mid;
                mvc.perform(body(put("/api/v1/matches/" + mid + "/result").with(admin()), Map.of(
                    "sideASets", 4,
                    "sideBSets", 4,
                    "sets", buildSetItems(4, 4)
                ))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.data.winnerSide").value("DRAW"))
                    .andExpect(jsonPath("$.data.winnerName").value("무승부"))
                    .andExpect(jsonPath("$.data.bestOf").value(8))
                    .andExpect(jsonPath("$.data.totalSets").value(8))
                    .andExpect(jsonPath("$.data.sets.length()").value(8));
            } else if (sa == e1 || sb == e1) {
                int aWins = sa == e1 ? 6 : 2;
                int bWins = sa == e1 ? 2 : 6;
                mvc.perform(body(put("/api/v1/matches/" + mid + "/result").with(admin()), Map.of(
                    "sideASets", aWins,
                    "sideBSets", bWins,
                    "sets", buildSetItems(aWins, bWins)
                ))).andExpect(status().isOk());
            } else {
                int aWins = sa == e2 ? 5 : 3;
                int bWins = sa == e2 ? 3 : 5;
                mvc.perform(body(put("/api/v1/matches/" + mid + "/result").with(admin()), Map.of(
                    "sideASets", aWins,
                    "sideBSets", bWins,
                    "sets", buildSetItems(aWins, bWins)
                ))).andExpect(status().isOk());
            }
        }
        assertThat(drawMatchId).isPositive();

        // Verify standings reflect 4:4 draw properly:
        // e1: 1W 1D 0L (10:6) -> rank 1, e2: 1W 1D 0L (9:7) -> rank 2, e3: 0W 0D 2L (5:11) -> rank 3
        mvc.perform(get("/api/v1/competitions/" + comp8 + "/standings"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.groups[0].tieUnresolved").value(false))
            .andExpect(jsonPath("$.data.groups[0].rows[0].entryId").value(e1))
            .andExpect(jsonPath("$.data.groups[0].rows[0].rank").value(1))
            .andExpect(jsonPath("$.data.groups[0].rows[0].played").value(2))
            .andExpect(jsonPath("$.data.groups[0].rows[0].wins").value(1))
            .andExpect(jsonPath("$.data.groups[0].rows[0].draws").value(1))
            .andExpect(jsonPath("$.data.groups[0].rows[0].losses").value(0))
            .andExpect(jsonPath("$.data.groups[0].rows[0].setsWon").value(10))
            .andExpect(jsonPath("$.data.groups[0].rows[0].setsLost").value(6))
            .andExpect(jsonPath("$.data.groups[0].rows[1].entryId").value(e2))
            .andExpect(jsonPath("$.data.groups[0].rows[1].rank").value(2))
            .andExpect(jsonPath("$.data.groups[0].rows[1].draws").value(1))
            .andExpect(jsonPath("$.data.groups[0].rows[2].entryId").value(e3))
            .andExpect(jsonPath("$.data.groups[0].rows[2].rank").value(3))
            .andExpect(jsonPath("$.data.groups[0].rows[2].losses").value(2));

        // Knockout final T-01 is now seeded with e1 & e2 -> 4:4 draw MUST be rejected with 400 in KNOCKOUT!
        mvc.perform(body(put("/api/v1/matches/" + koFinalId + "/result").with(admin()), Map.of(
            "sideASets", 4,
            "sideBSets", 4,
            "sets", buildSetItems(4, 4)
        ))).andExpect(status().isBadRequest());

        // Decisive 5:3 result in 8-set knockout final succeeds!
        mvc.perform(body(put("/api/v1/matches/" + koFinalId + "/result").with(admin()), Map.of(
            "sideASets", 5,
            "sideBSets", 3,
            "sets", buildSetItems(5, 3)
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        // Competition 2: created with bestOf = 5 (default singles), verify extended 7-set (5:2) & 9-set (6:3) input,
        // POST /sets (9 sets) + PUT /sets/{setId} on set 8 & 9, and 10-set rejection!
        int compExt = created(tp + "/competitions", Map.of("criteriaId", 3)).path("competitionId").asInt();
        for (long pid : List.of(p1, p2, p3, p4)) {
            created("/api/v1/competitions/" + compExt + "/entries", Map.of("memberIds", List.of(pid)));
        }
        var extDrawRes = mvc.perform(body(post("/api/v1/competitions/" + compExt + "/draw").with(admin()), Map.of(
            "format", "ROUND_ROBIN", "bestOf", 5
        ))).andExpect(status().isOk()).andReturn();
        JsonNode extMatches = json.readTree(extDrawRes.getResponse().getContentAsString()).path("data").path("groups").get(0).path("matches");
        int extM1 = extMatches.get(0).path("matchId").asInt();
        int extM2 = extMatches.get(1).path("matchId").asInt();
        int extM3 = extMatches.get(2).path("matchId").asInt();

        // 10-set rejection tests (PUT /result & POST /sets) -> 400
        mvc.perform(body(put("/api/v1/matches/" + extM1 + "/result").with(admin()), Map.of(
            "sideASets", 6, "sideBSets", 4
        ))).andExpect(status().isBadRequest());
        mvc.perform(body(put("/api/v1/matches/" + extM1 + "/result").with(admin()), Map.of(
            "sideASets", 6, "sideBSets", 4, "sets", buildSetItems(6, 4)
        ))).andExpect(status().isBadRequest());
        mvc.perform(body(post("/api/v1/matches/" + extM3 + "/sets").with(admin()), Map.of(
            "sets", buildSetItems(6, 4)
        ))).andExpect(status().isBadRequest());

        var invalidDeuce = buildSetItems(5, 2);
        invalidDeuce.set(6, Map.of("setNumber", 7, "sideAPoint", 10, "sideBPoint", 11));
        var duplicateNumber = buildSetItems(5, 2);
        duplicateNumber.set(6, duplicateNumber.get(5));
        for (var invalid : List.of(invalidDeuce, duplicateNumber, buildSetItems(6, 1))) {
            mvc.perform(body(put("/api/v1/matches/" + extM1 + "/result").with(admin()), Map.of(
                "sideASets", 5, "sideBSets", 2, "sets", invalid
            ))).andExpect(status().isBadRequest());
        }

        // Extended 7-set full-set (5:2, sets 1..5 won by A first) on a bestOf=5 match -> updates bestOf=7 & totalSets=7
        mvc.perform(body(put("/api/v1/matches/" + extM1 + "/result").with(admin()), Map.of(
            "sideASets", 5,
            "sideBSets", 2,
            "sets", buildSetItems(5, 2)
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.bestOf").value(7))
            .andExpect(jsonPath("$.data.totalSets").value(7))
            .andExpect(jsonPath("$.data.sets.length()").value(7));

        // Extended 9-set full-set (6:3, sets 1..6 won by A first) on a bestOf=5 match -> updates bestOf=9 & totalSets=9
        mvc.perform(body(put("/api/v1/matches/" + extM2 + "/result").with(admin()), Map.of(
            "sideASets", 6,
            "sideBSets", 3,
            "sets", buildSetItems(6, 3)
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.bestOf").value(9))
            .andExpect(jsonPath("$.data.totalSets").value(9))
            .andExpect(jsonPath("$.data.sets[8].setNumber").value(9));

        mvc.perform(body(put("/api/v1/matches/" + extM2 + "/result").with(admin()), Map.of(
            "sideASets", 4, "sideBSets", 3
        ))).andExpect(status().isBadRequest());

        // POST /api/v1/matches/{id}/sets with 9 sets & PUT /api/v1/matches/{id}/sets/{setId} on setNumber 8 & 9
        JsonNode batch9Res = created("/api/v1/matches/" + extM3 + "/sets", Map.of("sets", buildSetItems(7, 2)));
        assertThat(batch9Res.path("bestOf").asInt()).isEqualTo(9);
        assertThat(batch9Res.path("totalSets").asInt()).isEqualTo(9);
        assertThat(batch9Res.path("sideASets").asInt()).isEqualTo(7);
        assertThat(batch9Res.path("sideBSets").asInt()).isEqualTo(2);
        int set8Id = batch9Res.path("sets").get(7).path("setId").asInt();
        int set9Id = batch9Res.path("sets").get(8).path("setId").asInt();

        mvc.perform(body(put("/api/v1/matches/" + extM3 + "/sets/" + set8Id).with(admin()), Map.of(
            "setNumber", 8, "sideAPoint", 11, "sideBPoint", 9, "reason", "8세트 점수 정정"
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sideASets").value(8))
            .andExpect(jsonPath("$.data.sideBSets").value(1));

        mvc.perform(body(put("/api/v1/matches/" + extM3 + "/sets/" + set9Id).with(admin()), Map.of(
            "setNumber", 9, "sideAPoint", 11, "sideBPoint", 5, "reason", "9세트 점수 정정"
        ))).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sideASets").value(9))
            .andExpect(jsonPath("$.data.sideBSets").value(0));

        // Backup & Restore round-trip check for bestOf 8/9, setNumber 8/9, and DRAW
        var backupRes = mvc.perform(get(tp + "/backup").with(admin()))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode backupPayload = json.readTree(backupRes.getResponse().getContentAsString()).path("data");

        var copyRes = mvc.perform(body(post("/api/v1/tournaments/restore?mode=copy").with(admin()), backupPayload))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.mode").value("copy"))
            .andReturn();
        int copiedTid = json.readTree(copyRes.getResponse().getContentAsString()).path("data").path("tournamentId").asInt();

        var copiedCompsRes = mvc.perform(get("/api/v1/tournaments/2026/" + copiedTid + "/competitions"))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode copiedComps = json.readTree(copiedCompsRes.getResponse().getContentAsString()).path("data");
        int copiedComp8 = copiedComps.get(0).path("competitionId").asInt();
        int copiedCompExt = copiedComps.get(1).path("competitionId").asInt();

        var copiedDraw8Res = mvc.perform(get("/api/v1/competitions/" + copiedComp8 + "/draw"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.settings.bestOf").value(8))
            .andExpect(jsonPath("$.data.settings.playAllSets").value(true))
            .andReturn();
        JsonNode copiedGroupMatches = json.readTree(copiedDraw8Res.getResponse().getContentAsString())
            .path("data").path("groups").get(0).path("matches");
        boolean foundRestoredDraw = false;
        for (JsonNode cm : copiedGroupMatches) {
            if ("DRAW".equals(cm.path("winnerSide").asText())) {
                foundRestoredDraw = true;
                assertThat(cm.path("winnerName").asText()).isEqualTo("무승부");
                assertThat(cm.path("bestOf").asInt()).isEqualTo(8);
                assertThat(cm.path("sets").size()).isEqualTo(8);
                assertThat(cm.path("sets").get(7).path("setNumber").asInt()).isEqualTo(8);
            }
        }
        assertThat(foundRestoredDraw).isTrue();

        var copiedExtMatchesRes = mvc.perform(get("/api/v1/competitions/" + copiedCompExt + "/matches"))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode copiedExtMatches = json.readTree(copiedExtMatchesRes.getResponse().getContentAsString()).path("data");
        boolean foundRestored9Sets = false;
        for (JsonNode cm : copiedExtMatches) {
            if (cm.path("bestOf").asInt() == 9 && cm.path("sets").size() == 9) {
                foundRestored9Sets = true;
                assertThat(cm.path("sets").get(8).path("setNumber").asInt()).isEqualTo(9);
            }
        }
        assertThat(foundRestored9Sets).isTrue();
    }
}
