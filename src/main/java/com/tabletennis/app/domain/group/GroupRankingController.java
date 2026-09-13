package com.tabletennis.app.domain.group;
import com.tabletennis.app.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/groups/{id}") @RequiredArgsConstructor
public class GroupRankingController {
    private final GroupRankingService service;
    @GetMapping("/ranking") public ApiResponse<?> ranking(@PathVariable int id) { return ApiResponse.ok(service.ranking(id)); }
    @PostMapping("/ranking/recalculate") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> recalculate(@PathVariable int id) { return ApiResponse.ok(service.recalculate(id)); }
    @PostMapping("/finalize") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> finalizeGroup(@PathVariable int id,@Valid @RequestBody(required=false) GroupRankingService.Finalize request) {
        return ApiResponse.ok(service.finalizeGroup(id,request==null?new GroupRankingService.Finalize(null,null):request));
    }
    @PostMapping("/unfinalize") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> unfinalize(@PathVariable int id,@Valid @RequestBody GroupRankingService.Reason request,@AuthenticationPrincipal Jwt jwt) {
        service.unfinalize(id,request.reason(),jwt.getSubject()); return ApiResponse.ok(null);
    }
}
