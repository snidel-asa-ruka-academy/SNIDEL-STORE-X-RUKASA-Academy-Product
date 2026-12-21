package com.snidel.store.shared.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class LockedAccountFilter extends OncePerRequestFilter {

    private final ObjectProvider<UserAuthorityProvider> authorityProvider;
    private final JsonMapper jsonMapper;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
                && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof Jwt jwt) {
            String firebaseUid = jwt.getSubject();
            if (firebaseUid != null && !firebaseUid.isBlank()) {
                UserAuthorityProvider provider = authorityProvider.getIfAvailable();
                if (provider != null
                        && provider.findByFirebaseUid(firebaseUid)
                                .map(UserAuthSnapshot::locked)
                                .orElse(false)) {
                    writeLockedProblem(request, response);
                    return;
                }
            }
        }
        filterChain.doFilter(request, response);
    }

    private void writeLockedProblem(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.LOCKED.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE + ";charset=UTF-8");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "about:blank");
        body.put("title", "Tài khoản đang bị khóa");
        body.put("status", HttpStatus.LOCKED.value());
        body.put("detail", "Tài khoản của bạn đang bị khóa. Vui lòng liên hệ quản trị viên.");
        body.put("instance", request.getRequestURI());
        body.put("code", "ACCOUNT_LOCKED");
        body.put("field", null);
        jsonMapper.writeValue(response.getOutputStream(), body);
    }
}
