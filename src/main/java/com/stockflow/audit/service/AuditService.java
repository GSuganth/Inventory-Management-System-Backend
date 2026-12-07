package com.stockflow.audit.service;

import com.stockflow.audit.dto.AuditLogResponse;
import com.stockflow.audit.entity.AuditLog;
import com.stockflow.audit.repository.AuditLogRepository;
import com.stockflow.common.dto.PageResponse;
import com.stockflow.security.TenantContext;
import com.stockflow.security.UserPrincipal;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    @Transactional
    public void record(String action, String entityType, UUID entityId, String summary, Map<String, Object> metadata) {
        UUID orgId = TenantContext.requireOrganizationId();
        UUID actorId = null;
        String actorEmail = null;

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal) {
            actorId = principal.getUserId();
            actorEmail = principal.getEmail();
        }

        recordForOrg(orgId, actorId, actorEmail, action, entityType, entityId, summary, metadata);
    }

    @Transactional
    public void recordForOrg(
            UUID organizationId,
            UUID actorUserId,
            String actorEmail,
            String action,
            String entityType,
            UUID entityId,
            String summary,
            Map<String, Object> metadata) {
        AuditLog entry = new AuditLog();
        entry.setOrganizationId(organizationId);
        entry.setActorUserId(actorUserId);
        entry.setActorEmail(actorEmail);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setSummary(summary);
        entry.setMetadata(metadata);
        entry.setIpAddress(resolveClientIp());
        auditLogRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> listAuditLogs(
            String entityType, String action, String search, Pageable pageable) {
        UUID orgId = TenantContext.requireOrganizationId();

        Specification<AuditLog> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("organizationId"), orgId));

            if (entityType != null && !entityType.isBlank()) {
                predicates.add(cb.equal(root.get("entityType"), entityType.trim().toUpperCase(Locale.ROOT)));
            }
            if (action != null && !action.isBlank()) {
                predicates.add(cb.equal(root.get("action"), action.trim().toUpperCase(Locale.ROOT)));
            }
            if (search != null && !search.isBlank()) {
                String pattern = "%" + search.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("summary")), pattern),
                        cb.like(cb.lower(cb.coalesce(root.get("actorEmail"), "")), pattern)
                ));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<AuditLogResponse> page = auditLogRepository.findAll(spec, pageable).map(AuditLogResponse::from);
        return PageResponse.from(page);
    }

    private static String resolveClientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            HttpServletRequest request = attrs.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
        return null;
    }
}
