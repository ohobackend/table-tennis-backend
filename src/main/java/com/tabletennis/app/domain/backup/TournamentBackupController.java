package com.tabletennis.app.domain.backup;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.backup.dto.TournamentBackupPayload;
import com.tabletennis.app.domain.backup.dto.TournamentRestoreResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "TournamentBackup", description = "대회 데이터 백업 및 트랜잭션 복원 API (agot-1.0)")
@RestController
@RequestMapping("/api/v1/tournaments")
@RequiredArgsConstructor
public class TournamentBackupController {
    private final TournamentBackupService service;

    @Operation(summary = "대회 전체 데이터 백업 JSON 조회 (schemaVersion: agot-1.0)")
    @GetMapping("/{year}/{id}/backup")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<TournamentBackupPayload> backup(@PathVariable int year, @PathVariable int id) {
        return ApiResponse.ok(service.backup(year, id));
    }

    @Operation(summary = "대회 백업 JSON 복원 (mode=copy|overwrite)")
    @PostMapping("/restore")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<TournamentRestoreResponse> restore(
        @RequestParam(defaultValue = "copy") String mode,
        @Valid @RequestBody TournamentBackupPayload payload
    ) {
        return ApiResponse.ok(service.restore(mode, payload));
    }
}
