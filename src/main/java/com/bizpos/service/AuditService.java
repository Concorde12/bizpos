package com.bizpos.service;

import com.bizpos.repository.AuditRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Writes immutable audit rows.
 * log(...) throws on failure so the calling transaction rolls back.
 * logSafe(...) never throws (used for login/logout events).
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final Pattern SENSITIVE_KEY = Pattern.compile("(?i)(password|hash|token|secret)");

    private final AuditRepository auditRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditRepository auditRepository, ObjectMapper objectMapper) {
        this.auditRepository = auditRepository;
        this.objectMapper = objectMapper;
    }

    public record Entry(Integer userId, String action, String targetTable, String targetId,
                        Object oldValue, Object newValue, String ipAddress) {
    }

    private Object scrub(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> clean = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) {
                String key = String.valueOf(e.getKey());
                if (SENSITIVE_KEY.matcher(key).find()) continue;
                clean.put(key, scrub(e.getValue()));
            }
            return clean;
        }
        if (value instanceof Iterable<?> list) {
            java.util.List<Object> clean = new java.util.ArrayList<>();
            for (Object item : list) clean.add(scrub(item));
            return clean;
        }
        return value;
    }

    private String toJson(Object value) {
        if (value == null) return null;
        try {
            return objectMapper.writeValueAsString(scrub(value));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not serialize audit value", ex);
        }
    }

    public long log(Entry entry) {
        return auditRepository.insert(
                entry.userId(), entry.action(), entry.targetTable(), entry.targetId(),
                toJson(entry.oldValue()), toJson(entry.newValue()), entry.ipAddress());
    }

    public Long logSafe(Entry entry) {
        try {
            return log(entry);
        } catch (Exception ex) {
            log.error("Could not write audit log: {}", ex.getMessage());
            return null;
        }
    }
}
