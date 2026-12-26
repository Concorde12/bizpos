package com.bizpos.service;

import com.bizpos.dto.UserDtos.ApproveRequest;
import com.bizpos.dto.UserDtos.UpdateAccessRequest;
import com.bizpos.model.UserRow;
import com.bizpos.repository.UserRepository;
import com.bizpos.security.Permissions;
import com.bizpos.util.ApiException;
import com.bizpos.util.Maps;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class UserService {

    private static final Set<String> ROLES = Set.of("Admin", "Staff");
    private static final Set<String> STATUSES = Set.of("PENDING", "ACTIVE", "REJECTED");

    private final UserRepository users;
    private final AuditService audit;

    public UserService(UserRepository users, AuditService audit) {
        this.users = users;
        this.audit = audit;
    }

    public List<Map<String, Object>> listUsers(String statusInput) {
        String filter = statusInput == null || statusInput.isBlank() ? null : statusInput.trim().toUpperCase();
        if (filter != null && !STATUSES.contains(filter)) {
            throw new ApiException(422, "Status must be PENDING, ACTIVE, or REJECTED.", "INVALID_STATUS");
        }
        return users.list(filter).stream().map(Serializers::user).toList();
    }

    private static String cleanTitle(String title) {
        if (title == null) return null;
        String text = title.trim().replaceAll("\\s+", " ");
        if (text.length() > 80) text = text.substring(0, 80);
        return text;
    }

    private static List<String> cleanPermissions(List<String> input) {
        if (input == null) return null;
        Set<String> out = new LinkedHashSet<>();
        for (String raw : input) {
            if (raw == null) continue;
            String key = raw.trim();
            if (!key.isEmpty() && !Permissions.isKnown(key)) {
                throw new ApiException(422, "Unknown permission: " + key, "INVALID_PERMISSION");
            }
            if (!key.isEmpty()) out.add(key);
        }
        // Rights that need the product list always include it
        if (out.contains(Permissions.PRODUCTS_MANAGE) || out.contains(Permissions.PURCHASES_CREATE)
                || out.contains(Permissions.TRANSACTIONS_VOID)) {
            out.add(Permissions.PRODUCTS_VIEW);
        }
        // Keep the catalog order stable
        List<String> ordered = new ArrayList<>();
        for (String key : Permissions.ALL) if (out.contains(key)) ordered.add(key);
        return ordered;
    }

    @Transactional
    public Map<String, Object> approveUser(int adminId, int targetId, ApproveRequest req, String ip) {
        String role = req.role();
        if (role == null || !ROLES.contains(role)) {
            throw new ApiException(422, "Role must be Admin or Staff.", "INVALID_ROLE");
        }
        if (targetId == adminId) {
            throw new ApiException(403, "You cannot approve or change your own account.", "SELF_ACTION_FORBIDDEN");
        }

        users.lockById(targetId);
        UserRow target = users.findById(targetId)
                .orElseThrow(() -> new ApiException(404, "User not found.", "NOT_FOUND"));
        if ("ACTIVE".equals(target.status())) {
            throw new ApiException(409, "This account is already active.", "ALREADY_ACTIVE");
        }

        UserRow updated = users.approve(targetId, role, adminId);
        String title = cleanTitle(req.jobTitle());
        List<String> perms = cleanPermissions(req.permissions());
        if (title != null || perms != null) {
            updated = users.updateAccess(targetId, title, null,
                    perms == null ? null : Permissions.serialize(perms));
        }
        audit.log(new AuditService.Entry(adminId, "USER_APPROVED", "users", String.valueOf(targetId),
                Maps.of("email", target.email(), "status", target.status(), "role", target.role()),
                Maps.of("email", updated.email(), "status", updated.status(), "role", updated.role(),
                        "job_title", updated.jobTitle() == null ? "" : updated.jobTitle(),
                        "permissions", Permissions.effective(updated.role(), updated.permissions())),
                ip));

        return Maps.of("user", Serializers.user(updated), "message", "Account approved as " + role + ".");
    }

    @Transactional
    public Map<String, Object> rejectUser(int adminId, int targetId, String reasonInput, String ip) {
        if (targetId == adminId) {
            throw new ApiException(403, "You cannot reject or change your own account.", "SELF_ACTION_FORBIDDEN");
        }
        String reason = reasonInput == null || reasonInput.isBlank() ? null : reasonInput.trim();
        if (reason != null && reason.length() > 255) reason = reason.substring(0, 255);

        users.lockById(targetId);
        UserRow target = users.findById(targetId)
                .orElseThrow(() -> new ApiException(404, "User not found.", "NOT_FOUND"));
        if ("ACTIVE".equals(target.status())) {
            throw new ApiException(409, "Active accounts cannot be rejected.", "ALREADY_ACTIVE");
        }
        if ("REJECTED".equals(target.status())) {
            throw new ApiException(409, "This account is already rejected.", "ALREADY_REJECTED");
        }

        UserRow updated = users.reject(targetId, adminId, reason);
        audit.log(new AuditService.Entry(adminId, "USER_REJECTED", "users", String.valueOf(targetId),
                Maps.of("email", target.email(), "status", target.status(), "role", target.role()),
                Maps.of("email", updated.email(), "status", updated.status(), "reason", reason),
                ip));

        return Maps.of("user", Serializers.user(updated), "message", "Account rejected.");
    }

    /** Admin edits the job title, role and Staff permissions of an account. */
    @Transactional
    public Map<String, Object> updateAccess(int adminId, int targetId, UpdateAccessRequest req, String ip) {
        users.lockById(targetId);
        UserRow target = users.findById(targetId)
                .orElseThrow(() -> new ApiException(404, "User not found.", "NOT_FOUND"));
        if (!"ACTIVE".equals(target.status())) {
            throw new ApiException(409, "Only active accounts can be edited. Approve the account first.", "NOT_ACTIVE");
        }

        String title = req.jobTitle() == null ? null : cleanTitle(req.jobTitle());
        String role = req.role();
        if (role != null && !ROLES.contains(role)) {
            throw new ApiException(422, "Role must be Admin or Staff.", "INVALID_ROLE");
        }
        List<String> perms = cleanPermissions(req.permissions());

        if (targetId == adminId) {
            boolean roleChange = role != null && !role.equals(target.role());
            boolean permChange = perms != null
                    && !perms.equals(Permissions.effective(target.role(), target.permissions()));
            if (roleChange || permChange) {
                throw new ApiException(403, "You cannot change your own role or permissions.",
                        "SELF_ACTION_FORBIDDEN");
            }
        }

        boolean noChange = (title == null || java.util.Objects.equals(title.isEmpty() ? null : title, target.jobTitle()))
                && (role == null || role.equals(target.role()))
                && (perms == null || perms.equals(Permissions.effective(target.role(), target.permissions())));
        if (noChange) {
            throw new ApiException(400, "No changes were supplied.", "NO_CHANGES");
        }

        UserRow updated = users.updateAccess(targetId, title, role,
                perms == null ? null : Permissions.serialize(perms));

        Map<String, Object> oldValues = new LinkedHashMap<>();
        oldValues.put("job_title", target.jobTitle() == null ? "" : target.jobTitle());
        oldValues.put("role", target.role());
        oldValues.put("permissions", Permissions.effective(target.role(), target.permissions()));
        Map<String, Object> newValues = new LinkedHashMap<>();
        newValues.put("job_title", updated.jobTitle() == null ? "" : updated.jobTitle());
        newValues.put("role", updated.role());
        newValues.put("permissions", Permissions.effective(updated.role(), updated.permissions()));
        audit.log(new AuditService.Entry(adminId, "USER_UPDATED", "users", String.valueOf(targetId),
                oldValues, newValues, ip));

        return Maps.of("user", Serializers.user(updated), "message", "User access updated.");
    }
}
