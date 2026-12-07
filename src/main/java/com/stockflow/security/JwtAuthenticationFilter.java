package com.stockflow.security;

import com.stockflow.organization.entity.Membership;
import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.repository.MembershipRepository;
import com.stockflow.user.entity.User;
import com.stockflow.user.repository.UserRepository;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        try {
            String header = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (header != null && header.startsWith(BEARER_PREFIX)
                    && SecurityContextHolder.getContext().getAuthentication() == null) {
                String token = header.substring(BEARER_PREFIX.length()).trim();
                authenticateToken(token, request);
            }
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private void authenticateToken(String token, HttpServletRequest request) {
        try {
            Claims claims = jwtService.parseClaims(token);
            UUID userId = jwtService.extractUserId(claims);
            UUID orgId = jwtService.extractOrganizationId(claims);

            User user = userRepository.findById(userId).orElse(null);
            if (user == null || !user.isActive()) {
                return;
            }

            Membership membership = membershipRepository
                    .findByUserIdAndOrganizationIdAndStatus(userId, orgId, MembershipStatus.ACTIVE)
                    .orElse(null);
            if (membership == null || !membership.getOrganization().isActive()) {
                return;
            }

            UserPrincipal principal = new UserPrincipal(
                    user.getId(),
                    user.getEmail(),
                    user.getFullName(),
                    user.getPasswordHash(),
                    user.isActive(),
                    orgId,
                    membership.getRole()
            );

            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    principal, null, principal.getAuthorities());
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
            TenantContext.setOrganizationId(orgId);
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Invalid JWT token on {}: {}", request.getRequestURI(), ex.getMessage());
        }
    }
}
