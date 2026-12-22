package com.tabletennis.app.domain.tournament;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.tournament.dto.TournamentRuleRequest;
import com.tabletennis.app.domain.tournament.dto.TournamentRuleResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "TournamentRule", description = "대회 경기 규칙 설정 API")
@RestController
@RequestMapping("/api/v1/tournaments/{year}/{id}/rules")
@RequiredArgsConstructor
public class TournamentRuleController {
    private final TournamentRuleService service;

    @Operation(summary = "대회 경기 규칙 조회")
    @GetMapping
    public ApiResponse<TournamentRuleResponse> get(@PathVariable int year, @PathVariable int id) {
        return ApiResponse.ok(service.get(year, id));
    }

    @Operation(summary = "대회 경기 규칙 저장/수정")
    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<TournamentRuleResponse> update(
        @PathVariable int year,
        @PathVariable int id,
        @Valid @RequestBody TournamentRuleRequest request
    ) {
        return ApiResponse.ok(service.update(year, id, request));
    }
}
