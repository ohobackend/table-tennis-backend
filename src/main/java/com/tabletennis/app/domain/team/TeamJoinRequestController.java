package com.tabletennis.app.domain.team;

import com.tabletennis.app.common.response.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/teams/{teamId}/join-requests")
@RequiredArgsConstructor @PreAuthorize("hasAnyRole('USER','ADMIN')")
public class TeamJoinRequestController {
    private final TeamJoinRequestService service;
    public record Apply(@Size(max=200) String message) {}
    public record Review(@NotNull RegistrationStatus status) {}

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> create(@PathVariable int teamId,@Valid @RequestBody Apply request,@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(service.create(teamId,request.message(),jwt));
    }
    @GetMapping public ApiResponse<?> list(@PathVariable int teamId,@RequestParam(required=false) RegistrationStatus status,@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(service.list(teamId,status,jwt));
    }
    @PutMapping("/{requestId}") public ApiResponse<?> review(@PathVariable int teamId,@PathVariable int requestId,
        @Valid @RequestBody Review request,@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(service.review(teamId,requestId,request.status(),jwt));
    }
    @DeleteMapping("/{requestId}") public ApiResponse<?> cancel(@PathVariable int teamId,@PathVariable int requestId,@AuthenticationPrincipal Jwt jwt) {
        service.cancel(teamId,requestId,jwt); return ApiResponse.ok(null);
    }
}
