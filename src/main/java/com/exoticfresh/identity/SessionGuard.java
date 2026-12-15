package com.exoticfresh.identity;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class SessionGuard {

    private final JwtTokenService jwtTokenService;
    private final UserRepository userRepository;

    public SessionGuard(JwtTokenService jwtTokenService, UserRepository userRepository) {
        this.jwtTokenService = jwtTokenService;
        this.userRepository = userRepository;
    }

    public Optional<AppUser> currentUser(HttpServletRequest request) {
        return jwtTokenService.extractTokenFromRequest(request)
                .flatMap(jwtTokenService::parseValidUserId)
                .flatMap(userRepository::findById)
                .filter(AppUser::isActive);
    }

    public AppUser requireAuthenticated(HttpServletRequest request) {
        return currentUser(request)
                .orElseThrow(() -> new UnauthorizedException("Please sign in with your mobile number to continue."));
    }

    public AppUser requireStaff(HttpServletRequest request) {
        AppUser user = requireAuthenticated(request);
        if (!user.getRole().isStaff()) {
            throw new ForbiddenException("Access restricted to ExoticFresh team members.");
        }
        return user;
    }

    public AppUser requireSuperAdmin(HttpServletRequest request) {
        AppUser user = requireAuthenticated(request);
        if (user.getRole() != UserRole.SUPER_ADMIN) {
            throw new ForbiddenException("Only the Super Admin can manage team roles.");
        }
        return user;
    }
}
