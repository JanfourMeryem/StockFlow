
package com.stockflow.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockflow.persistence.Model.AuditLog;
import com.stockflow.persistence.Model.Notification;
import com.stockflow.persistence.Repositories.*;
import com.stockflow.security.Actor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class ActivityService {
    public record Notice(UUID id, String type, String message, String link, Instant createdAt, Instant readAt) {}
    private final Notifications notifications;
    private final Audits audits;
    private final Accounts accounts;
    private final ObjectMapper json;

    public ActivityService(Notifications notifications, Audits audits, Accounts accounts, ObjectMapper json) {
        this.notifications = notifications;
        this.audits = audits;
        this.accounts = accounts;
        this.json = json;
    }

    public void notifyPermission(String permission, String type, String message, String link) {
        notifyUsers(accounts.recipients(permission), type, message, link);
    }

    public void notifyDepartment(String permission, Long department, String type, String message, String link) {
        if (department != null) {
            notifyUsers(accounts.departmentalRecipients(permission, department), type, message, link);
        }
    }

    public void notifyUser(Long user, String type, String message, String link) {
        notifyUsers(List.of(user), type, message, link);
    }

    private void notifyUsers(Collection<Long> recipients, String type, String message, String link) {
        Instant now = Instant.now();
        notifications.saveAll(recipients.stream().distinct().map(user -> {
            var notice = new Notification();
            notice.id = UUID.randomUUID();
            notice.userId = user;
            notice.type = type;
            notice.message = message;
            notice.link = link;
            notice.createdAt = now;
            return notice;
        }).toList());
    }

    @Transactional(readOnly = true)
    public Page<Notice> notifications(Actor actor, Pageable page) {
        return notifications.findByUserIdOrderByCreatedAtDesc(actor.id(), page)
                .map(n -> new Notice(n.id, n.type, n.message, n.link, n.createdAt, n.readAt));
    }

    @Transactional(readOnly = true)
    public long unread(Actor actor) {
        return notifications.countByUserIdAndReadAtIsNull(actor.id());
    }

    public void markRead(Actor actor, UUID id) {
        if (notifications.readOne(actor.id(), id, Instant.now()) == 0
                && !notifications.existsByIdAndUserId(id, actor.id())) {
            throw Failure.missing();
        }
    }

    public void markAllRead(Actor actor) {
        notifications.readAll(actor.id(), Instant.now());
    }

    public void audit(Actor actor, String action, String subject, Long id, Object before, Object after) {
        var entry = new AuditLog();
        entry.actorId = actor.id();
        entry.action = action;
        entry.subjectType = subject;
        entry.subjectId = id;
        entry.oldValues = serialize(before);
        entry.newValues = serialize(after);
        entry.createdAt = Instant.now();
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            var request = attributes.getRequest();
            entry.ipAddress = limit(request.getRemoteAddr(), 64);
            entry.userAgent = limit(request.getHeader("User-Agent"), 500);
            entry.requestPath = limit(request.getRequestURI(), 500);
            entry.requestMethod = limit(request.getMethod(), 12);
        }
        audits.save(entry);
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> audits(Actor actor, String subject, Pageable page) {
        actor.require("audit.view");
        return audits.findBySubjectTypeContainingIgnoreCaseOrderByCreatedAtDesc(subject, page);
    }

    private String serialize(Object value) {
        try {
            return value == null ? null : json.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Impossible de journaliser la modification.", exception);
        }
    }

    private static String limit(String value, int length) {
        return value == null || value.length() <= length ? value : value.substring(0, length);
    }
}
