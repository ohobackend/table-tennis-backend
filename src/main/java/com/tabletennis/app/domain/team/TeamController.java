package com.tabletennis.app.domain.team;
import com.tabletennis.app.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;
@RestController @RequestMapping("/api/v1/teams") @RequiredArgsConstructor
public class TeamController {
    private final TeamService service;
    @GetMapping public ApiResponse<?> list(@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size,
        @RequestParam(required=false) String keyword,@RequestParam(required=false) TeamType type) { return service.list(page,size,keyword,type); }
    @GetMapping("/{id}") public ApiResponse<?> get(@PathVariable int id) { return ApiResponse.ok(service.get(id)); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> create(@Valid @RequestBody TeamRequests.Save r,@AuthenticationPrincipal Jwt jwt) { return ApiResponse.ok(service.create(r,jwt)); }
    @PutMapping("/{id}") public ApiResponse<?> update(@PathVariable int id,@Valid @RequestBody TeamRequests.Save r,@AuthenticationPrincipal Jwt jwt) { return ApiResponse.ok(service.update(id,r,jwt)); }
    @DeleteMapping("/{id}") public ApiResponse<?> delete(@PathVariable int id,@AuthenticationPrincipal Jwt jwt) { service.delete(id,jwt); return ApiResponse.ok(null); }
    @PostMapping("/{id}/members") @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> add(@PathVariable int id,@Valid @RequestBody TeamRequests.Member r,@AuthenticationPrincipal Jwt jwt) { return ApiResponse.ok(service.add(id,r.userId(),jwt)); }
    @DeleteMapping("/{id}/members/{userId}") public ApiResponse<?> remove(@PathVariable int id,@PathVariable int userId,@AuthenticationPrincipal Jwt jwt) { service.remove(id,userId,jwt); return ApiResponse.ok(null); }
    @PutMapping("/{id}/captain") public ApiResponse<?> captain(@PathVariable int id,@Valid @RequestBody TeamRequests.Captain r,@AuthenticationPrincipal Jwt jwt) { return ApiResponse.ok(service.captain(id,r.newCaptainUserId(),jwt)); }
}
