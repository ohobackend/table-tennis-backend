package com.tabletennis.app.domain.club;

import com.fasterxml.jackson.databind.JsonNode;
import com.tabletennis.app.ApiIntegrationTest;
import com.tabletennis.app.common.util.CsvUtils;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ClubManagementIntegrationTest extends ApiIntegrationTest {

    @Test
    void crudLifecycleAndAuthorizationAndDuplicateConflict() throws Exception {
        // Anonymous / non-admin cannot create
        mvc.perform(body(post("/api/v1/clubs"), Map.of("name", "무권한클럽")))
            .andExpect(status().isUnauthorized());
        mvc.perform(body(post("/api/v1/clubs").with(member(1)), Map.of("name", "일반유저클럽")))
            .andExpect(status().isForbidden());

        // Validation error
        mvc.perform(body(post("/api/v1/clubs").with(admin()), Map.of("name", "   ", "memberCount", -1)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));

        // Create two clubs as ADMIN
        JsonNode mapo = created("/api/v1/clubs", Map.of(
            "name", "마포탁구클럽",
            "region", "서울 마포구",
            "representativeName", "홍길동",
            "contact", "010-1234-5678",
            "memberCount", 35,
            "establishedDate", "2020-03-15"
        ));
        long mapoId = mapo.get("clubId").asLong();
        assertThat(mapo.get("name").asText()).isEqualTo("마포탁구클럽");
        assertThat(mapo.get("memberCount").asInt()).isEqualTo(35);
        assertThat(mapo.get("establishedDate").asText()).isEqualTo("2020-03-15");

        JsonNode gangnam = created("/api/v1/clubs", Map.of(
            "name", "강남스매시동호회",
            "region", "서울 강남구"
        ));
        long gangnamId = gangnam.get("clubId").asLong();
        assertThat(gangnam.get("memberCount").asInt()).isEqualTo(0);

        // Duplicate name -> 409 CONFLICT
        mvc.perform(body(post("/api/v1/clubs").with(admin()), Map.of("name", "마포탁구클럽")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error.code").value("CONFLICT"));

        // List with keyword search (public GET)
        mvc.perform(get("/api/v1/clubs").param("keyword", "마포"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.length()").value(1))
            .andExpect(jsonPath("$.data[0].name").value("마포탁구클럽"))
            .andExpect(jsonPath("$.meta.total").value(1));

        // Get single
        mvc.perform(get("/api/v1/clubs/" + mapoId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.representativeName").value("홍길동"));

        // PATCH partial update (only memberCount & contact)
        mvc.perform(body(patch("/api/v1/clubs/" + mapoId).with(admin()), Map.of(
            "memberCount", 42,
            "contact", "010-9999-8888"
        )))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("마포탁구클럽"))
            .andExpect(jsonPath("$.data.region").value("서울 마포구"))
            .andExpect(jsonPath("$.data.memberCount").value(42))
            .andExpect(jsonPath("$.data.contact").value("010-9999-8888"));

        // PATCH duplicate name -> 409 CONFLICT
        mvc.perform(body(patch("/api/v1/clubs/" + gangnamId).with(admin()), Map.of("name", "마포탁구클럽")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error.code").value("CONFLICT"));

        // PUT full update
        mvc.perform(body(put("/api/v1/clubs/" + gangnamId).with(admin()), Map.of(
            "name", "강남탁구협회",
            "region", "서울 강남구",
            "representativeName", "김철수",
            "contact", "02-555-1234",
            "memberCount", 120,
            "establishedDate", "2018-01-10"
        )))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("강남탁구협회"))
            .andExpect(jsonPath("$.data.memberCount").value(120));

        // Non-admin cannot delete
        mvc.perform(delete("/api/v1/clubs/" + gangnamId).with(member(1)))
            .andExpect(status().isForbidden());

        // Delete as ADMIN
        mvc.perform(delete("/api/v1/clubs/" + gangnamId).with(admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        mvc.perform(get("/api/v1/clubs/" + gangnamId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    void templateDownloadAndExportWithUtf8BomAndSearchFilter() throws Exception {
        created("/api/v1/clubs", Map.of(
            "name", "서초,탁구클럽",
            "region", "서울 서초구",
            "representativeName", "이영희",
            "contact", "010-1111-2222",
            "memberCount", 28,
            "establishedDate", "2021-07-01"
        ));
        created("/api/v1/clubs", Map.of(
            "name", "부산탁구회",
            "region", "부산 해운대구",
            "memberCount", 15
        ));

        // Template download
        byte[] templateBytes = mvc.perform(get("/api/v1/clubs/template"))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/csv")))
            .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("clubs_template.csv")))
            .andReturn().getResponse().getContentAsByteArray();

        assertThat(templateBytes[0]).isEqualTo((byte) 0xEF);
        assertThat(templateBytes[1]).isEqualTo((byte) 0xBB);
        assertThat(templateBytes[2]).isEqualTo((byte) 0xBF);
        List<CsvUtils.CsvRow> templateRows = CsvUtils.parse(CsvUtils.decode(templateBytes));
        assertThat(templateRows.get(0).cells())
            .containsExactly("클럽/동호회/단체", "지역", "회장/대표", "연락처", "인원", "설립일자");
        assertThat(templateRows.size()).isGreaterThanOrEqualTo(2);

        // Export filtered by keyword
        byte[] exportBytes = mvc.perform(get("/api/v1/clubs/export").param("keyword", "서초"))
            .andExpect(status().isOk())
            .andExpect(header().string("Content-Type", org.hamcrest.Matchers.startsWith("text/csv")))
            .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("clubs.csv")))
            .andReturn().getResponse().getContentAsByteArray();

        assertThat(exportBytes[0]).isEqualTo((byte) 0xEF);
        List<CsvUtils.CsvRow> exportRows = CsvUtils.parse(CsvUtils.decode(exportBytes));
        assertThat(exportRows).hasSize(2);
        assertThat(exportRows.get(1).cells())
            .containsExactly("서초,탁구클럽", "서울 서초구", "이영희", "010-1111-2222", "28", "2021-07-01");
    }

    @Test
    void csvUploadSupportsUpsertSkipFailAndReportsRowErrors() throws Exception {
        created("/api/v1/clubs", Map.of(
            "name", "기존클럽",
            "region", "서울 마포구",
            "memberCount", 10
        ));

        // 1. Default UPSERT mode with mixed valid, update, blank line, and invalid rows
        String csvContent = String.join("\r\n",
            "클럽/동호회/단체,지역,회장/대표,연락처,인원,설립일자",
            "기존클럽,서울 종로구,박대표,010-2222-3333,50,2019.05.20",
            "신규클럽,경기 성남시,최회장,010-4444-5555,25명,2023/08/01",
            "",
            ",서울 송파구,무명,010-0000-0000,10,2020-01-01",
            "오류인원클럽,서울 강서구,김오류,010-1111-1111,-5,2020-01-01",
            "오류날짜클럽,서울 노원구,이오류,010-2222-2222,12,2020년1월1일"
        );
        MockMultipartFile file = new MockMultipartFile(
            "file", "clubs.csv", "text/csv", csvContent.getBytes(StandardCharsets.UTF_8)
        );

        // Non-admin forbidden
        mvc.perform(multipart("/api/v1/clubs/upload").file(file).with(member(1)))
            .andExpect(status().isForbidden());

        // Admin upload
        mvc.perform(multipart("/api/v1/clubs/upload").file(file).with(admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.data.totalCount").value(5))
            .andExpect(jsonPath("$.data.successCount").value(2))
            .andExpect(jsonPath("$.data.createdCount").value(1))
            .andExpect(jsonPath("$.data.updatedCount").value(1))
            .andExpect(jsonPath("$.data.skippedCount").value(0))
            .andExpect(jsonPath("$.data.failedCount").value(3))
            .andExpect(jsonPath("$.data.errors.length()").value(3))
            .andExpect(jsonPath("$.data.errors[0].rowNumber").value(5))
            .andExpect(jsonPath("$.data.errors[1].rowNumber").value(6))
            .andExpect(jsonPath("$.data.errors[2].rowNumber").value(7));

        // Verify updated & created data
        mvc.perform(get("/api/v1/clubs").param("keyword", "기존클럽"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].region").value("서울 종로구"))
            .andExpect(jsonPath("$.data[0].memberCount").value(50))
            .andExpect(jsonPath("$.data[0].establishedDate").value("2019-05-20"));

        mvc.perform(get("/api/v1/clubs").param("keyword", "신규클럽"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data[0].memberCount").value(25))
            .andExpect(jsonPath("$.data[0].establishedDate").value("2023-08-01"));

        // 2. SKIP & FAIL modes + MS949 encoding
        String ms949Csv = "클럽/동호회/단체,지역,회장/대표,연락처,인원,설립일자\r\n기존클럽,인천,홍,010-0000-0000,99,2020-01-01\r\n안시클럽,대전,김,010-1234-0000,15,2024-02-02\r\n";
        MockMultipartFile ms949File = new MockMultipartFile(
            "file", "ansi.csv", "text/csv", ms949Csv.getBytes(Charset.forName("MS949"))
        );
        mvc.perform(multipart("/api/v1/clubs/upload").file(ms949File).param("onDuplicate", "SKIP").with(admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.createdCount").value(1))
            .andExpect(jsonPath("$.data.skippedCount").value(1))
            .andExpect(jsonPath("$.data.failedCount").value(0));

        mvc.perform(multipart("/api/v1/clubs/upload").file(ms949File).param("onDuplicate", "FAIL").with(admin()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.createdCount").value(0))
            .andExpect(jsonPath("$.data.failedCount").value(2));

        // 3. Reject binary .xlsx with helpful message
        MockMultipartFile xlsxFile = new MockMultipartFile(
            "file", "clubs.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            new byte[]{0x50, 0x4B, 0x03, 0x04, 0x14, 0x00}
        );
        mvc.perform(multipart("/api/v1/clubs/upload").file(xlsxFile).with(admin()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }
}
