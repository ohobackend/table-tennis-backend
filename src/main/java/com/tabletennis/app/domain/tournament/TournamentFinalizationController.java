package com.tabletennis.app.domain.tournament;
import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.group.GroupRankingService.Reason;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1/tournaments/{year}/{id}") @RequiredArgsConstructor
public class TournamentFinalizationController {
    private final TournamentFinalizationService service;
    @GetMapping("/final-report") public ApiResponse<?> report(@PathVariable int year,@PathVariable int id) { return ApiResponse.ok(service.report(year,id)); }
    @PostMapping("/finalize") @PreAuthorize("hasRole('ADMIN')") public ApiResponse<?> finalizeTournament(@PathVariable int year,@PathVariable int id) { return ApiResponse.ok(service.finalizeTournament(year,id)); }
    @PostMapping("/unfinalize") @PreAuthorize("hasRole('ADMIN')") public ApiResponse<?> unfinalize(@PathVariable int year,@PathVariable int id,@Valid @RequestBody Reason request,@AuthenticationPrincipal Jwt jwt) {
        service.unfinalize(year,id,request.reason(),jwt.getSubject()); return ApiResponse.ok(null);
    }
}