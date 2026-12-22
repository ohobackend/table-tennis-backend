package com.tabletennis.app.domain.tournament;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.group.GroupRankingService.Reason;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@Tag(name = "TournamentFinalization", description = "대회 최종 확정 및 결과 리포트 API")
@RestController
@RequestMapping("/api/v1/tournaments/{year}/{id}")
@RequiredArgsConstructor
public class TournamentFinalizationController {
    private final TournamentFinalizationService service;

    @Operation(summary = "대회 최종 결과 리포트 조회 (입상자, 통계, 순위표 포함)")
    @GetMapping("/final-report")
    public ApiResponse<TournamentFinalizationService.Report> report(@PathVariable int year, @PathVariable int id) {
        return ApiResponse.ok(service.report(year, id));
    }

    @Operation(summary = "대회 최종 순위 확정")
    @PostMapping("/finalize")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<TournamentFinalizationService.Report> finalizeTournament(@PathVariable int year, @PathVariable int id) {
        return ApiResponse.ok(service.finalizeTournament(year, id));
    }

    @Operation(summary = "대회 최종 확정 해제 (감사로그 기록)")
    @PostMapping("/unfinalize")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> unfinalize(@PathVariable int year, @PathVariable int id,
                                        @Valid @RequestBody Reason request, @AuthenticationPrincipal Jwt jwt) {
        service.unfinalize(year, id, request.reason(), jwt.getSubject());
        return ApiResponse.ok(null);
    }
}
