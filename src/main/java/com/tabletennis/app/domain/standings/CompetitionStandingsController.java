package com.tabletennis.app.domain.standings;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.award.CompetitionAwardService;
import com.tabletennis.app.domain.award.dto.AwardsSaveRequest;
import com.tabletennis.app.domain.award.dto.CompetitionAwardsResponse;
import com.tabletennis.app.domain.standings.dto.StandingsResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "StandingsAndAwards", description = "종목별 조별 순위 및 입상자 관리 API")
@RestController
@RequestMapping("/api/v1/competitions/{competitionId}")
@RequiredArgsConstructor
public class CompetitionStandingsController {
    private final CompetitionStandingsService standingsService;
    private final CompetitionAwardService awardService;

    @Operation(summary = "종목 내 전체 조별 순위 조회 (승수 -> 동률자 승수 -> 세트 득실률 -> 점수 득실률)")
    @GetMapping("/standings")
    public ApiResponse<StandingsResponse> standings(@PathVariable int competitionId) {
        return ApiResponse.ok(standingsService.standings(competitionId));
    }

    @Operation(summary = "종목별 입상자 목록 조회")
    @GetMapping("/awards")
    public ApiResponse<CompetitionAwardsResponse> getAwards(@PathVariable int competitionId) {
        return ApiResponse.ok(awardService.getAwards(competitionId));
    }

    @Operation(summary = "종목별 입상자 저장 및 확정")
    @PutMapping("/awards")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<CompetitionAwardsResponse> saveAwards(
        @PathVariable int competitionId,
        @Valid @RequestBody AwardsSaveRequest request
    ) {
        return ApiResponse.ok(awardService.saveAwards(competitionId, request));
    }
}
