package com.tabletennis.app.domain.match;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.match.dto.*;
import com.tabletennis.app.domain.match.dto.MatchOperationsRequests.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "Match", description = "경기 관리, 순서 조정, 일정/탁 배정, 결과 입력 및 상태 전이 API")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MatchController {
    private final MatchService service;
    private final MatchResultService resultService;

    @Operation(summary = "경기 단계별 경기 목록 조회 (stage, groupId, status 필터 지원)")
    @GetMapping("/competitions/{competitionId}/matches")
    public ApiResponse<List<MatchResponse>> list(
        @PathVariable int competitionId,
        @RequestParam(required = false) com.tabletennis.app.common.util.Status status,
        @RequestParam(required = false) String stage,
        @RequestParam(required = false) Integer groupId,
        @RequestParam(defaultValue = "1") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "matchOrder,asc") String sort
    ) {
        return service.list(competitionId, stage, groupId, status, page, size, sort);
    }

    @Operation(summary = "경기 결과 통합 저장/수정 (세트 승수 필수 + 세트별 점수 선택, 본선 자동 진출 반영)")
    @PutMapping("/matches/{matchId}/result")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MatchResponse> saveResult(
        @PathVariable int matchId,
        @Valid @RequestBody MatchResultRequest request
    ) {
        return ApiResponse.ok(resultService.saveResult(matchId, request));
    }

    @Operation(summary = "경기 상세 조회")
    @GetMapping("/matches/{id}")
    public ApiResponse<MatchResponse> get(@PathVariable int id) {
        return ApiResponse.ok(service.get(id));
    }

    @Operation(summary = "경기 생성")
    @PostMapping("/matches")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<MatchResponse> create(@Valid @RequestBody MatchRequest r) {
        return ApiResponse.ok(service.create(r));
    }

    @Operation(summary = "경기 수정")
    @PutMapping("/matches/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MatchResponse> update(@PathVariable int id, @Valid @RequestBody MatchRequest r) {
        return ApiResponse.ok(service.update(id, r));
    }

    @Operation(summary = "경기 삭제")
    @DeleteMapping("/matches/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(@PathVariable int id) {
        service.delete(id);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "경기 순서 일괄 저장 (진행 중/완료 경기는 변경 불가)")
    @PutMapping("/competitions/{competitionId}/matches/order")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<MatchResponse>> reorder(
        @PathVariable int competitionId,
        @Valid @RequestBody OrderRequest r
    ) {
        return ApiResponse.ok(service.reorder(competitionId, r));
    }

    @Operation(summary = "경기 시간/탁/심판 자동 배정")
    @PostMapping("/competitions/{competitionId}/matches/schedule/auto")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<MatchResponse>> autoSchedule(
        @PathVariable int competitionId,
        @Valid @RequestBody AutoScheduleRequest r
    ) {
        return ApiResponse.ok(service.autoSchedule(competitionId, r));
    }

    @Operation(summary = "경기 일정/탁/심판 일괄 저장 (동시간대 탁/선수 중복 시 409)")
    @PutMapping("/competitions/{competitionId}/matches/schedule/batch")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<MatchResponse>> batchSchedule(
        @PathVariable int competitionId,
        @Valid @RequestBody BatchScheduleRequest r
    ) {
        return ApiResponse.ok(service.batchSchedule(competitionId, r));
    }

    @Operation(summary = "경기 상태 전이 (SCHEDULED -> CALLED -> IN_PROGRESS -> COMPLETED)")
    @PatchMapping("/matches/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<MatchResponse> changeStatus(
        @PathVariable int id,
        @Valid @RequestBody StatusChangeRequest r
    ) {
        return ApiResponse.ok(service.changeStatus(id, r));
    }
}
