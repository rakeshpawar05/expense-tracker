package com.project.expenseTracker.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class SecurityUtils {

    public Long getAuthenticatedUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof UserInfoDetails details) {
            return details.getUserId();
        }
        return null;
    }

    public void verifyUserAccess(Long resourceUserId) {
        Long authenticatedUserId = getAuthenticatedUserId();
        if (authenticatedUserId != null && (resourceUserId == null || !authenticatedUserId.equals(resourceUserId))) {
            throw new AccessDeniedException("You do not have permission to access this resource");
        }
    }
}
