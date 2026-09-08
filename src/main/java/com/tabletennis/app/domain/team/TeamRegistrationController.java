package com.tabletennis.app.domain.team;
import com.tabletennis.app.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;
@RestController @RequestMapping("/api/v1/tournaments/{year}/{id}/teams") @RequiredArgsConstructor
public class TeamRegistrationController {
    private final TeamRegistrationService service;
    @GetMapping public ApiResponse<?> list(@PathVariable int year,@PathVariable int id) { return ApiResponse.ok(service.list(year,id)); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> apply(@PathVariable int year,@PathVariable int id,@Valid @RequestBody TeamRequests.Apply r,@AuthenticationPrincipal Jwt jwt) { return ApiResponse.ok(service.apply(year,id,r,jwt)); }
    @PutMapping("/{registrationId}") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> review(@PathVariable int year,@PathVariable int id,@PathVariable int registrationId,@Valid @RequestBody TeamRequests.Review r) { return ApiResponse.ok(service.review(year,id,registrationId,r)); }
    @DeleteMapping("/{registrationId}")
    public ApiResponse<?> cancel(@PathVariable int year,@PathVariable int id,@PathVariable int registrationId,@AuthenticationPrincipal Jwt jwt) { service.cancel(year,id,registrationId,jwt); return ApiResponse.ok(null); }
}
