package com.tabletennis.app.domain.entry;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.entry.dto.EntryCreateRequest;
import com.tabletennis.app.domain.entry.dto.EntryPatchRequest;
import com.tabletennis.app.domain.entry.dto.EntryResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "CompetitionEntry", description = "종목별 참가 엔트리 · 자격 확인 · 출석 API")
@RestController
@RequestMapping("/api/v1/competitions/{competitionId}/entries")
@RequiredArgsConstructor
public class CompetitionEntryController {
    private final CompetitionEntryService service;

    @Operation(summary = "종목별 참가 엔트리 목록 조회")
    @GetMapping
    public ApiResponse<List<EntryResponse>> list(
        @PathVariable int competitionId,
        @RequestParam(required = false) String entryKind,
        @RequestParam(required = false) String teamGenerationType
    ) {
        return ApiResponse.ok(service.list(competitionId, entryKind, teamGenerationType));
    }

    @Operation(summary = "종목별 참가 엔트리 등록 (자격 자동 판정 및 중복 검증)")
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<EntryResponse> create(
        @PathVariable int competitionId,
        @Valid @RequestBody EntryCreateRequest request
    ) {
        return ApiResponse.ok(service.create(competitionId, request));
    }

    @Operation(summary = "참가 엔트리 부분 수정 (출석, 자격 상태, 시드 번호)")
    @PatchMapping("/{entryId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<EntryResponse> patch(
        @PathVariable int competitionId,
        @PathVariable long entryId,
        @Valid @RequestBody EntryPatchRequest request
    ) {
        return ApiResponse.ok(service.patch(competitionId, entryId, request));
    }

    @Operation(summary = "참가 엔트리 삭제")
    @DeleteMapping("/{entryId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> delete(
        @PathVariable int competitionId,
        @PathVariable long entryId
    ) {
        service.delete(competitionId, entryId);
        return ApiResponse.ok(null);
    }
}
