package com.tabletennis.app.domain.auth;

import com.tabletennis.app.common.response.ApiResponse;
import com.tabletennis.app.domain.auth.dto.AuthRequests.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Auth", description = "인증 및 회원가입 API")
@Validated
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService service;

    @Operation(summary = "이메일 중복 사전 확인")
    @GetMapping("/check-email")
    public ApiResponse<AuthService.EmailAvailability> checkEmail(@RequestParam @NotBlank @Email String email) {
        return ApiResponse.ok(service.checkEmail(email));
    }

    @Operation(summary = "회원가입")
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<?> signup(@Valid @RequestBody Signup r) {
        return ApiResponse.ok(service.signup(r));
    }

    @Operation(summary = "로그인")
    @PostMapping("/login")
    public ApiResponse<?> login(@Valid @RequestBody Login r) {
        return ApiResponse.ok(service.login(r));
    }

    @Operation(summary = "토큰 재발급 (Refresh Token Rotation)")
    @PostMapping("/refresh")
    public ApiResponse<?> refresh(@Valid @RequestBody Refresh r) {
        return ApiResponse.ok(service.refresh(r.refreshToken()));
    }

    @Operation(summary = "로그아웃")
    @PostMapping("/logout")
    public ApiResponse<?> logout(@AuthenticationPrincipal Jwt jwt) {
        service.logout(jwt);
        return ApiResponse.ok(null);
    }
}
