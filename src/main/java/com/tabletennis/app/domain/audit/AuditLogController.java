package com.tabletennis.app.domain.audit;

import com.tabletennis.app.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "AuditLog", description = "대회 감사로그 조회 API")
@RestController
@RequestMapping("/api/v1/tournaments/{year}/{id}/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {
    private final AuditLogService service;

    @Operation(summary = "대회 감사로그 목록 조회")
    @GetMapping
    public ApiResponse<List<AuditLogService.AuditLogResponse>> list(
        @PathVariable int year,
        @PathVariable int id,
        @RequestParam(defaultValue = "1") int page,
        @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(year, id, page, size);
    }
}
