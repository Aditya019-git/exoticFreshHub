package com.exoticfresh.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record OtpRequest(String phone) {}
    public record OtpVerifyRequest(String phone, String otp) {}
    public record UpdateProfileRequest(String fullName, String email) {}

    private final AuthService authService;
    private final JwtTokenService jwtTokenService;
    private final SessionGuard sessionGuard;

    public AuthController(AuthService authService,
                          JwtTokenService jwtTokenService,
                          SessionGuard sessionGuard) {
        this.authService = authService;
        this.jwtTokenService = jwtTokenService;
        this.sessionGuard = sessionGuard;
    }

    @PostMapping("/otp/request")
    public Map<String, Object> requestOtp(@RequestBody OtpRequest req) {
        return authService.requestWhatsAppOtp(req.phone());
    }

    @PostMapping("/otp/verify")
    public AuthService.SessionView verifyOtp(@RequestBody OtpVerifyRequest req, HttpServletResponse response) {
        AppUser user = authService.verifyWhatsAppOtp(req.phone(), req.otp());
        String token = jwtTokenService.createToken(user);
        jwtTokenService.attachSessionCookie(response, token);
        return authService.toSessionView(user);
    }

    @GetMapping("/me")
    public Map<String, Object> currentSession(HttpServletRequest request) {
        return sessionGuard.currentUser(request)
                .<Map<String, Object>>map(u -> Map.of(
                        "authenticated", true,
                        "user", authService.toSessionView(u)
                ))
                .orElseGet(() -> Map.of("authenticated", false));
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(HttpServletResponse response) {
        jwtTokenService.clearSessionCookie(response);
        return Map.of("success", true);
    }

    @PostMapping("/onboarding")
    public AuthService.SessionView completeOnboarding(@RequestBody AuthService.OnboardingRequest req,
                                                      HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        return authService.completeCustomerOnboarding(user, req);
    }

    @PutMapping("/profile")
    public AuthService.SessionView updateProfile(@RequestBody UpdateProfileRequest req,
                                                 HttpServletRequest request) {
        AppUser user = sessionGuard.requireAuthenticated(request);
        return authService.updateProfile(user, req.fullName(), req.email());
    }
}
