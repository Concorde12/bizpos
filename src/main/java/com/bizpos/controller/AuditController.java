package com.bizpos.controller;

import com.bizpos.config.AppProperties;
import com.bizpos.model.AuditRow;
import com.bizpos.repository.AuditRepository;
import com.bizpos.repository.AuditRepository.AuditPage;
import com.bizpos.service.SettingsService;
import com.bizpos.security.Permissions;
import com.bizpos.security.RequirePermission;
import com.bizpos.util.ApiException;
import com.bizpos.util.DateRange;
import com.bizpos.util.Maps;
import com.bizpos.util.Web;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Admin or Staff with audit.view, read-only. Audit logs cannot be changed or deleted. */
@RestController
@RequestMapping("/api/audit-logs")
@RequirePermission(Permissions.AUDIT_VIEW)
public class AuditController {

    private final AuditRepository auditRepository;
    private final AppProperties props;
    private final SettingsService settings;
    private final ObjectMapper objectMapper;

    public AuditController(AuditRepository auditRepository, AppProperties props,
                           SettingsService settings, ObjectMapper objectMapper) {
        this.auditRepository = auditRepository;
        this.props = props;
        this.settings = settings;
        this.objectMapper = objectMapper;
    }

    private Object parseJson(String text) {
        if (text == null) return null;
        try {
            return objectMapper.readTree(text);
        } catch (Exception ex) {
            return text;
        }
    }

    @GetMapping
    public Map<String, Object> list(@RequestParam(required = false) String from,
                                    @RequestParam(required = false) String to,
                                    @RequestParam(required = false) String action,
                                    @RequestParam(name = "user_id", required = false) String userId,
                                    @RequestParam(required = false) String page,
                                    @RequestParam(required = false) String limit) {
        String fromDate = from == null || from.isBlank() ? null : DateRange.parseDate(from, "From date").toString();
        String toDate = to == null || to.isBlank() ? null : DateRange.parseDate(to, "To date").toString();
        if (fromDate != null && toDate != null && fromDate.compareTo(toDate) > 0) {
            throw new ApiException(422, "The \"from\" date must be on or before the \"to\" date.", "INVALID_RANGE");
        }

        String actionFilter = action == null ? null : action.trim();
        if (actionFilter != null && actionFilter.length() > 60) actionFilter = actionFilter.substring(0, 60);
        if (actionFilter != null && actionFilter.isEmpty()) actionFilter = null;

        int userIdValue = Web.parseInt(userId, 0);
        Integer userFilter = userIdValue > 0 ? userIdValue : null;
        int pageValue = Math.max(1, Web.parseInt(page, 1));
        int limitValue = Math.min(Math.max(1, Web.parseInt(limit, 25)), 100);

        AuditPage result = auditRepository.list(fromDate, toDate, actionFilter, userFilter,
                settings.timezone(), pageValue, limitValue);

        List<Map<String, Object>> logs = new ArrayList<>();
        for (AuditRow row : result.rows()) {
            logs.add(Maps.of(
                    "id", row.id(),
                    "created_at", row.createdAt() == null ? null : row.createdAt().toInstant().toString(),
                    "user_id", row.userId(),
                    "user_name", row.userName() == null ? "System" : row.userName(),
                    "user_email", row.userEmail(),
                    "action", row.action(),
                    "target_table", row.targetTable(),
                    "target_id", row.targetId(),
                    "old_value", parseJson(row.oldValue()),
                    "new_value", parseJson(row.newValue()),
                    "ip_address", row.ipAddress()));
        }

        return Maps.of(
                "logs", logs,
                "pagination", Maps.of(
                        "page", pageValue,
                        "limit", limitValue,
                        "total", result.total(),
                        "total_pages", Math.max(1, (int) Math.ceil(result.total() / (double) limitValue))),
                "timezone", settings.timezone());
    }
}
