package com.tabletennis.app.domain.club;
import com.tabletennis.app.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;
@RestController @RequestMapping("/api/v1") @RequiredArgsConstructor @PreAuthorize("isAuthenticated()")
public class ClubController {
 private final ClubService service;
 @PostMapping("/teams/{teamId}/schedules") @ResponseStatus(HttpStatus.CREATED)
 public ApiResponse<?> create(@PathVariable int teamId,@Valid @RequestBody ClubRequests.Schedule r,@AuthenticationPrincipal Jwt jwt) {
  return ApiResponse.ok(service.create(teamId,r,jwt));
 }
 @GetMapping("/teams/{teamId}/schedules")
 public ApiResponse<?> list(@PathVariable int teamId,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size,@AuthenticationPrincipal Jwt jwt) {
  return service.list(teamId,page,size,jwt);
 }
 @GetMapping("/schedules/{id}")
 public ApiResponse<?> get(@PathVariable int id,@AuthenticationPrincipal Jwt jwt) { return ApiResponse.ok(service.get(id,jwt)); }
 @PutMapping("/schedules/{id}")
 public ApiResponse<?> update(@PathVariable int id,@Valid @RequestBody ClubRequests.Schedule r,@AuthenticationPrincipal Jwt jwt) { return ApiResponse.ok(service.update(id,r,jwt)); }
 @DeleteMapping("/schedules/{id}")
 public ApiResponse<?> delete(@PathVariable int id,@AuthenticationPrincipal Jwt jwt) { service.delete(id,jwt); return ApiResponse.ok(null); }
 @GetMapping("/schedules/{id}/attendance")
 public ApiResponse<?> attendance(@PathVariable int id,@AuthenticationPrincipal Jwt jwt) { return ApiResponse.ok(service.attendance(id,jwt)); }
 @PutMapping("/schedules/{id}/attendance")
 public ApiResponse<?> respond(@PathVariable int id,@Valid @RequestBody ClubRequests.Response r,@AuthenticationPrincipal Jwt jwt) { return ApiResponse.ok(service.respond(id,r,jwt)); }
 @DeleteMapping("/schedules/{id}/attendance")
 public ApiResponse<?> reset(@PathVariable int id,@AuthenticationPrincipal Jwt jwt) { service.reset(id,jwt); return ApiResponse.ok(null); }
}
