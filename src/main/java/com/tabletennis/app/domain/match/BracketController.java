package com.tabletennis.app.domain.match;
import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.common.util.WinnerSide;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/v1") @RequiredArgsConstructor
public class BracketController {
    private final BracketService brackets; private final MatchService matches;
    public record Walkover(@NotNull WinnerSide winnerSide,@NotBlank @Pattern(regexp="WO|RET|DSQ") String reason) {}
    @GetMapping("/competitions/{id}/bracket") public ApiResponse<?> get(@PathVariable int id) { return ApiResponse.ok(brackets.get(id)); }
    @PostMapping("/competitions/{id}/bracket/generate") @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    public ApiResponse<?> generate(@PathVariable int id,@Valid @RequestBody(required=false) BracketService.Generate request) {
        return ApiResponse.ok(brackets.generate(id,request==null?new BracketService.Generate(null):request));
    }
    @PostMapping("/matches/{id}/walkover") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<?> walkover(@PathVariable int id,@Valid @RequestBody Walkover request) {
        return ApiResponse.ok(matches.walkover(id,request.winnerSide(),request.reason()));
    }
}