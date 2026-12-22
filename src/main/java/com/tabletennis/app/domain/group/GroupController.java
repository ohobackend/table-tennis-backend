package com.tabletennis.app.domain.group;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.group.dto.GroupRequests.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Group", description = "조 편성 및 관리 API")
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class GroupController {
    private final GroupService service;
    private final AutoAssignService autoAssign;

    @Operation(summary = "조 자동 편성 (RANDOM/SEED/MANUAL, 소속 분산, 고정 시드 지원)")
    @PostMapping("/competitions/{competitionId}/groups/auto-assign")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> autoAssign(@PathVariable int competitionId, @Valid @RequestBody AutoAssign r) {
        return ApiResponse.ok(autoAssign.assign(competitionId, r));
    }

    @Operation(summary = "조 간 선수 이동 (Drag & Drop 연동, 감사로그 기록)")
    @PutMapping("/competitions/{competitionId}/groups/move-participant")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> moveParticipant(@PathVariable int competitionId, @Valid @RequestBody MoveParticipant r) {
        return ApiResponse.ok(service.moveParticipant(competitionId, r));
    }

    @Operation(summary = "조 삭제")
    @DeleteMapping("/groups/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> delete(@PathVariable int id) {
        service.delete(id);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "경기 단계별 조 목록 조회")
    @GetMapping("/competitions/{competitionId}/groups")
    public ApiResponse<?> list(@PathVariable int competitionId,
                               @RequestParam(defaultValue = "1") int page,
                               @RequestParam(defaultValue = "20") int size,
                               @RequestParam(defaultValue = "reg_date,desc") String sort) {
        return service.list(competitionId, page, size, sort);
    }

    @Operation(summary = "조 수동 생성")
    @PostMapping("/competitions/{competitionId}/groups")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> create(@PathVariable int competitionId, @Valid @RequestBody Create r) {
        return ApiResponse.ok(service.create(competitionId, r));
    }

    @Operation(summary = "조 정보 수정")
    @PutMapping("/groups/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> update(@PathVariable int id, @Valid @RequestBody Create r) {
        return ApiResponse.ok(service.update(id, r));
    }

    @Operation(summary = "조 참가자 목록 조회")
    @GetMapping("/groups/{id}/participants")
    public ApiResponse<?> participants(@PathVariable int id,
                                       @RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "20") int size,
                                       @RequestParam(defaultValue = "reg_date,desc") String sort) {
        return service.participants(id, page, size, sort);
    }

    @Operation(summary = "조 참가자 추가")
    @PostMapping("/groups/{id}/participants")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> add(@PathVariable int id, @Valid @RequestBody Participant r) {
        return ApiResponse.ok(service.add(id, r));
    }

    @Operation(summary = "조 참가자 순위 수정")
    @PutMapping("/groups/{id}/participants/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> rank(@PathVariable int id, @PathVariable int userId, @Valid @RequestBody Rank r) {
        return ApiResponse.ok(service.rank(id, userId, r));
    }
}
