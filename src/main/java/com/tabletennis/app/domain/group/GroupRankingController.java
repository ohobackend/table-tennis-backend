package com.tabletennis.app.domain.group;
import com.tabletennis.app.common.response.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@Tag(name = "GroupRanking", description = "조별 순위 조회 및 확정 API")
@RestController @RequestMapping("/api/v1/groups/{id}") @RequiredArgsConstructor
public class GroupRankingController {
    private final GroupRankingService service;

    @Operation(summary = "조별 순위 조회 (세트 득실률/무실세트 ∞ 표기 및 동률 산정 포함)")
    @GetMapping("/ranking")
    public ApiResponse<List<GroupRankingService.Row>> ranking(@PathVariable int id) {
        return ApiResponse.ok(service.ranking(id));
    }

    @Operation(summary = "조별 순위 재계산")
    @PostMapping("/ranking/recalculate") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<GroupRankingService.Row>> recalculate(@PathVariable int id) {
        return ApiResponse.ok(service.recalculate(id));
    }

    @Operation(summary = "조별 순위 확정")
    @PostMapping("/finalize") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<GroupRankingService.Row>> finalizeGroup(@PathVariable int id,@Valid @RequestBody(required=false) GroupRankingService.Finalize request) {
        return ApiResponse.ok(service.finalizeGroup(id,request==null?new GroupRankingService.Finalize(null,null):request));
    }

    @Operation(summary = "조별 순위 확정 해제")
    @PostMapping("/unfinalize") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Void> unfinalize(@PathVariable int id,@Valid @RequestBody GroupRankingService.Reason request,@AuthenticationPrincipal Jwt jwt) {
        service.unfinalize(id,request.reason(),jwt.getSubject()); return ApiResponse.ok(null);
    }
}
