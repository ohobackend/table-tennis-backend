package com.tabletennis.app.domain.participant;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.participant.dto.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "Participant", description = "대회 참가자 관리 API")
@RestController
@RequestMapping("/api/v1/tournaments/{year}/{tournamentId}/participants")
@RequiredArgsConstructor
public class ParticipantController {
    private final ParticipantService service;

    @Operation(summary = "참가자 목록 조회")
    @GetMapping
    public ApiResponse<List<ParticipantResponse>> list(
        @PathVariable int year,
        @PathVariable int tournamentId,
        @RequestParam(defaultValue = "1") int page,
        @RequestParam(defaultValue = "20") int size,
        @RequestParam(defaultValue = "reg_date,desc") String sort,
        @RequestParam(required = false) String keyword
    ) {
        return service.list(year, tournamentId, page, size, sort, keyword);
    }

    @Operation(summary = "참가자 개별 등록")
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ParticipantResponse> create(
        @PathVariable int year,
        @PathVariable int tournamentId,
        @Valid @RequestBody ParticipantRequest r
    ) {
        return ApiResponse.ok(service.create(year, tournamentId, r));
    }

    @Operation(summary = "참가자 일괄 등록 (중복/미존재 회원 등 실패 행 반환)")
    @PostMapping("/bulk")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<BulkParticipantRequest.BulkParticipantResponse> bulkCreate(
        @PathVariable int year,
        @PathVariable int tournamentId,
        @Valid @RequestBody BulkParticipantRequest r
    ) {
        return ApiResponse.ok(service.bulkCreate(year, tournamentId, r));
    }

    @Operation(summary = "참가자 수정 (부수, 시드, 상태 변경 포함)")
    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<ParticipantResponse> update(
        @PathVariable int year,
        @PathVariable int tournamentId,
        @PathVariable int id,
        @Valid @RequestBody ParticipantRequest r
    ) {
        return ApiResponse.ok(service.update(year, tournamentId, id, r));
    }

    @Operation(summary = "참가자 삭제 (생성된 경기가 있으면 400 거부)")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(
        @PathVariable int year,
        @PathVariable int tournamentId,
        @PathVariable int id
    ) {
        service.delete(year, tournamentId, id);
        return ApiResponse.ok(null);
    }
}
