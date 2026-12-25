package com.tabletennis.app.domain.setscore;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.match.dto.MatchResponse;
import com.tabletennis.app.domain.setscore.dto.SetRequests.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "SetScore", description = "경기 세트 점수 입력/수정 및 확정 API (최대 9세트 지원)")
@RestController
@RequestMapping("/api/v1/matches/{matchId}")
@RequiredArgsConstructor
public class SetScoreController {
    private final SetScoreService service;

    @Operation(summary = "경기 세트 점수 목록 조회")
    @GetMapping("/sets")
    public ApiResponse<List<SetScore>> list(@PathVariable int matchId) {
        return ApiResponse.ok(service.list(matchId));
    }

    @Operation(summary = "경기 세트 점수 일괄 등록 (대회 규칙 기반 검증)")
    @PostMapping("/sets")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MatchResponse> add(@PathVariable int matchId, @Valid @RequestBody Batch r) {
        return ApiResponse.ok(service.add(matchId, r));
    }

    @Operation(summary = "세트 점수 수정 (완료 경기 수정 시 reason 필수, 감사로그 및 순위/후속 대진 자동 재계산)")
    @PutMapping("/sets/{setId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MatchResponse> update(
        @PathVariable int matchId,
        @PathVariable int setId,
        @RequestParam(required = false) String reason,
        @Valid @RequestBody Score r
    ) {
        return ApiResponse.ok(service.update(matchId, setId, r, reason));
    }

    @Operation(summary = "경기 결과 확정")
    @PostMapping("/finalize")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MatchResponse> finalizeMatch(@PathVariable int matchId) {
        return ApiResponse.ok(service.finalizeMatch(matchId));
    }
}
