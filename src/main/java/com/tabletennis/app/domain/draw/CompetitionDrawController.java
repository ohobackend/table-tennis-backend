package com.tabletennis.app.domain.draw;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.draw.dto.DrawGenerateRequest;
import com.tabletennis.app.domain.draw.dto.DrawGroupsUpdateRequest;
import com.tabletennis.app.domain.draw.dto.DrawResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "CompetitionDraw", description = "조 편성 및 대진표 통합 생성 · 조회 · 초기화 API")
@RestController
@RequestMapping("/api/v1/competitions/{competitionId}/draw")
@RequiredArgsConstructor
public class CompetitionDrawController {
    private final CompetitionDrawService service;

    @Operation(summary = "종목 대진표 및 조 편성 조회")
    @GetMapping
    public ApiResponse<DrawResponse> get(@PathVariable int competitionId) {
        return ApiResponse.ok(service.getDraw(competitionId));
    }

    @Operation(summary = "출석 엔트리 대상 조 편성·리그/본선 경기·회전·탁구대 통합 생성")
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<DrawResponse> generate(
        @PathVariable int competitionId,
        @Valid @RequestBody(required = false) DrawGenerateRequest request
    ) {
        return ApiResponse.ok(service.generateDraw(competitionId, request));
    }

    @Operation(summary = "종목 조 편성 수정 및 변경된 조 예선 경기 재구성")
    @PutMapping("/groups")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<DrawResponse> updateGroups(
        @PathVariable int competitionId,
        @Valid @RequestBody DrawGroupsUpdateRequest request
    ) {
        return ApiResponse.ok(service.updateDrawGroups(competitionId, request));
    }

    @Operation(summary = "종목 조·경기·세트 전체 초기화")
    @DeleteMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> reset(
        @PathVariable int competitionId,
        @RequestParam(defaultValue = "false") boolean force
    ) {
        service.resetDraw(competitionId, force);
        return ApiResponse.ok(null);
    }
}
