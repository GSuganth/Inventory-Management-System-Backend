package com.stockflow.auth.service;

import com.stockflow.auth.dto.AuthResponse;
import com.stockflow.auth.dto.LoginRequest;
import com.stockflow.auth.dto.OrganizationMembershipSummary;
import com.stockflow.auth.dto.RefreshTokenRequest;
import com.stockflow.auth.dto.RegisterRequest;
import com.stockflow.auth.dto.SwitchOrganizationRequest;
import com.stockflow.auth.dto.UserProfileResponse;
import com.stockflow.auth.dto.UserSummary;
import com.stockflow.auth.entity.RefreshToken;
import com.stockflow.auth.repository.RefreshTokenRepository;
import com.stockflow.common.exception.ConflictException;
import com.stockflow.common.exception.ForbiddenException;
import com.stockflow.common.exception.UnauthorizedException;
import com.stockflow.organization.entity.Membership;
import com.stockflow.organization.entity.MembershipStatus;
import com.stockflow.organization.entity.Organization;
import com.stockflow.organization.entity.Role;
import com.stockflow.organization.repository.MembershipRepository;
import com.stockflow.organization.repository.OrganizationRepository;
import com.stockflow.security.JwtProperties;
import com.stockflow.security.JwtService;
import com.stockflow.security.UserPrincipal;
import com.stockflow.user.entity.User;
import com.stockflow.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final UserRepository userRepository;
    private final OrganizationRepository organizationRepository;
    private final MembershipRepository membershipRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;

    @Transactional
    public AuthResponse register(RegisterRequest request, String userAgent, String ipAddress) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ConflictException("An account with this email already exists");
        }

        User user = new User();
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setActive(true);
        user.setLastLoginAt(Instant.now());
        user = userRepository.save(user);

        Organization organization = new Organization();
        organization.setName(request.organizationName().trim());
        organization.setSlug(generateUniqueSlug(request.organizationName()));
        organization.setBaseCurrency(
                request.baseCurrency() != null && !request.baseCurrency().isBlank()
                        ? request.baseCurrency().trim().toUpperCase(Locale.ROOT)
                        : "USD");
        organization.setTimezone(
                request.timezone() != null && !request.timezone().isBlank()
                        ? request.timezone().trim()
                        : "UTC");
        organization.setActive(true);
        organization = organizationRepository.save(organization);

        Membership membership = new Membership();
        membership.setOrganization(organization);
        membership.setUser(user);
        membership.setRole(Role.OWNER);
        membership.setStatus(MembershipStatus.ACTIVE);
        membership = membershipRepository.save(membership);

        log.info("Registered user {} with organization {} ({})", user.getId(), organization.getId(), organization.getSlug());
        return issueAuthResponse(user, membership, List.of(membership), userAgent, ipAddress);
    }

    @Transactional
    public AuthResponse login(LoginRequest request, String userAgent, String ipAddress) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));

        if (!user.isActive() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw new UnauthorizedException("Invalid email or password");
        }

        List<Membership> activeMemberships = loadActiveMemberships(user.getId());
        Membership activeMembership = selectMembership(activeMemberships, request.organizationId());

        user.setLastLoginAt(Instant.now());
        userRepository.save(user);

        return issueAuthResponse(user, activeMembership, activeMemberships, userAgent, ipAddress);
    }

    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthResponse refresh(RefreshTokenRequest request, String userAgent, String ipAddress) {
        Instant now = Instant.now();
        String incomingHash = sha256Hex(request.refreshToken().trim());
        RefreshToken existingToken = refreshTokenRepository.findByTokenHash(incomingHash)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token"));

        if (existingToken.isRevoked()) {
            log.warn("Refresh token reuse detected for user {}", existingToken.getUser().getId());
            refreshTokenRepository.revokeAllActiveByUserId(existingToken.getUser().getId(), now);
            throw new UnauthorizedException("Refresh token has already been used. Please log in again.");
        }

        if (existingToken.isExpired(now)) {
            existingToken.setRevokedAt(now);
            refreshTokenRepository.save(existingToken);
            throw new UnauthorizedException("Refresh token has expired");
        }

        User user = existingToken.getUser();
        if (!user.isActive()) {
            throw new UnauthorizedException("User account is disabled");
        }

        List<Membership> activeMemberships = loadActiveMemberships(user.getId());
        UUID scopedOrgId = existingToken.getOrganization() != null ? existingToken.getOrganization().getId() : null;
        Membership activeMembership = selectMembership(activeMemberships, scopedOrgId);

        TokenPair pair = createAndStoreRefreshToken(user, activeMembership.getOrganization(), userAgent, ipAddress);
        existingToken.setRevokedAt(now);
        existingToken.setReplacedByTokenId(pair.entity().getId());
        refreshTokenRepository.save(existingToken);

        return buildAuthResponse(user, activeMembership, activeMemberships, pair.rawToken());
    }

    @Transactional
    public void logout(RefreshTokenRequest request) {
        String hash = sha256Hex(request.refreshToken().trim());
        refreshTokenRepository.findByTokenHash(hash).ifPresent(token -> {
            if (!token.isRevoked()) {
                token.setRevokedAt(Instant.now());
                refreshTokenRepository.save(token);
            }
        });
    }

    @Transactional
    public AuthResponse switchOrganization(
            UserPrincipal principal, SwitchOrganizationRequest request, String userAgent, String ipAddress) {
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));
        List<Membership> activeMemberships = loadActiveMemberships(user.getId());
        Membership targetMembership = selectMembership(activeMemberships, request.organizationId());
        return issueAuthResponse(user, targetMembership, activeMemberships, userAgent, ipAddress);
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUserProfile(UserPrincipal principal) {
        User user = userRepository.findById(principal.getUserId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));
        List<Membership> activeMemberships = loadActiveMemberships(user.getId());
        Membership activeMembership = selectMembership(activeMemberships, principal.getOrganizationId());

        return new UserProfileResponse(
                toUserSummary(user),
                toOrgSummary(activeMembership),
                activeMemberships.stream().map(this::toOrgSummary).toList()
        );
    }

    private List<Membership> loadActiveMemberships(UUID userId) {
        List<Membership> memberships = membershipRepository
                .findAllByUserIdAndStatusOrderByCreatedAtAsc(userId, MembershipStatus.ACTIVE)
                .stream()
                .filter(m -> m.getOrganization().isActive())
                .toList();
        if (memberships.isEmpty()) {
            throw new ForbiddenException("No active organization membership found for this account");
        }
        return memberships;
    }

    private Membership selectMembership(List<Membership> memberships, UUID requestedOrgId) {
        if (requestedOrgId == null) {
            return memberships.getFirst();
        }
        return memberships.stream()
                .filter(m -> m.getOrganization().getId().equals(requestedOrgId))
                .findFirst()
                .orElseThrow(() -> new ForbiddenException("You do not have active access to the requested organization"));
    }

    private AuthResponse issueAuthResponse(
            User user,
            Membership activeMembership,
            List<Membership> allMemberships,
            String userAgent,
            String ipAddress) {
        TokenPair pair = createAndStoreRefreshToken(user, activeMembership.getOrganization(), userAgent, ipAddress);
        return buildAuthResponse(user, activeMembership, allMemberships, pair.rawToken());
    }

    private AuthResponse buildAuthResponse(
            User user,
            Membership activeMembership,
            List<Membership> allMemberships,
            String rawRefreshToken) {
        UserPrincipal principal = new UserPrincipal(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getPasswordHash(),
                user.isActive(),
                activeMembership.getOrganization().getId(),
                activeMembership.getRole()
        );
        String accessToken = jwtService.generateAccessToken(principal);

        return new AuthResponse(
                accessToken,
                rawRefreshToken,
                "Bearer",
                jwtService.getAccessExpirationSeconds(),
                toUserSummary(user),
                toOrgSummary(activeMembership),
                allMemberships.stream().map(this::toOrgSummary).toList()
        );
    }

    private TokenPair createAndStoreRefreshToken(
            User user, Organization organization, String userAgent, String ipAddress) {
        byte[] bytes = new byte[48];
        SECURE_RANDOM.nextBytes(bytes);
        String rawToken = URL_ENCODER.encodeToString(bytes);

        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setOrganization(organization);
        entity.setTokenHash(sha256Hex(rawToken));
        entity.setExpiresAt(Instant.now().plus(jwtProperties.getRefreshExpirationDays(), ChronoUnit.DAYS));
        entity.setUserAgent(truncate(userAgent, 255));
        entity.setIpAddress(truncate(ipAddress, 45));
        entity = refreshTokenRepository.save(entity);

        return new TokenPair(rawToken, entity);
    }

    private String generateUniqueSlug(String organizationName) {
        String base = organizationName.trim().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (base.isEmpty()) {
            base = "org";
        }
        if (base.length() > 85) {
            base = base.substring(0, 85);
        }
        String candidate = base;
        int attempt = 0;
        while (organizationRepository.existsBySlug(candidate)) {
            attempt++;
            String suffix = UUID.randomUUID().toString().substring(0, 6);
            candidate = base + "-" + suffix;
            if (attempt > 10) {
                candidate = "org-" + UUID.randomUUID().toString().substring(0, 12);
            }
        }
        return candidate;
    }

    private UserSummary toUserSummary(User user) {
        return new UserSummary(user.getId(), user.getEmail(), user.getFullName(), user.getPhone());
    }

    private OrganizationMembershipSummary toOrgSummary(Membership membership) {
        Organization org = membership.getOrganization();
        return new OrganizationMembershipSummary(
                org.getId(),
                org.getName(),
                org.getSlug(),
                org.getBaseCurrency(),
                org.getTimezone(),
                membership.getRole()
        );
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }

    private static String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record TokenPair(String rawToken, RefreshToken entity) {
    }
}
