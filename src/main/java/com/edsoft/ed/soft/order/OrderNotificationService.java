package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
public class OrderNotificationService {
    private final JdbcTemplate jdbc;

    @Autowired
    private ApplicationEventPublisher eventPublisher;

    public OrderNotificationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void recordOrderAccepted(CustomerOrder order, List<OrderPreparationTask> tasks) {
        for (OrderPreparationTask task : tasks) {
            String label = task.getStation() == PreparationStation.BAR ? "Bar" : "Mutfak";
            insert("ORDER_ACCEPTED", order.getId(), locationId(order), task.getStation().name(), "NEW",
                    "Yeni sipariş #" + order.getId() + " · " + label, order.getCreatedAt());
        }
    }

    @Transactional
    public void recordOrderStatusChange(CustomerOrder order, OrderStatus status) {
        String type = status == OrderStatus.CANCELLED ? "ORDER_CANCELLED" : "ORDER_STATUS_CHANGED";
        insert(type, order.getId(), locationId(order), null, status.name(),
                "Sipariş #" + order.getId() + " · " + statusLabel(status.name()), order.getUpdatedAt());
    }

    @Transactional
    public void recordPreparationStatusChange(CustomerOrder order, PreparationStation station, PreparationTaskStatus status) {
        String label = station == PreparationStation.BAR ? "Bar" : "Mutfak";
        insert("PREPARATION_UPDATED", order.getId(), locationId(order), station.name(), status.name(),
                "Sipariş #" + order.getId() + " · " + label + ": " + statusLabel(status.name()), order.getUpdatedAt());
    }

    @Transactional(readOnly = true)
    public List<NotificationDtos.NotificationResponse> list(int requestedLimit, boolean unreadOnly,
                                                             Authentication authentication) {
        if (requestedLimit < 1 || requestedLimit > 100) {
            throw new OrderException(HttpStatus.BAD_REQUEST, "limit must be between 1 and 100");
        }
        AccessScope scope = scope(authentication);
        StringBuilder sql = new StringBuilder("""
                SELECT n.id, n.event_type, n.order_id, n.location_id, n.preparation_station, n.status,
                       n.summary, n.created_at, r.read_at
                FROM order_notifications n
                LEFT JOIN order_notification_reads r
                  ON r.notification_id = n.id AND r.principal_key = ?
                WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        args.add(scope.principalKey());
        appendScope(sql, args, scope);
        if (unreadOnly) sql.append(" AND r.read_at IS NULL ");
        sql.append(" ORDER BY n.created_at DESC, n.id DESC LIMIT ?");
        args.add(requestedLimit);
        return jdbc.query(sql.toString(), (rs, row) -> new NotificationDtos.NotificationResponse(
                rs.getLong("id"), rs.getString("event_type"), rs.getLong("order_id"),
                (Long) rs.getObject("location_id"), rs.getString("preparation_station"),
                rs.getString("status"), rs.getString("summary"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("read_at") == null ? null : rs.getTimestamp("read_at").toInstant()
        ), args.toArray());
    }

    @Transactional
    public void markRead(Long id, Authentication authentication) {
        AccessScope scope = scope(authentication);
        StringBuilder visible = new StringBuilder("SELECT COUNT(*) FROM order_notifications n WHERE n.id = ?");
        List<Object> visibleArgs = new ArrayList<>();
        visibleArgs.add(id);
        appendScope(visible, visibleArgs, scope);
        Integer count = jdbc.queryForObject(visible.toString(), Integer.class, visibleArgs.toArray());
        if (count == null || count == 0) {
            // Do not disclose whether a notification exists outside this user's scope.
            throw new OrderException(HttpStatus.NOT_FOUND, "Notification not found");
        }
        Timestamp now = Timestamp.from(Instant.now());
        int updated = jdbc.update("""
                UPDATE order_notification_reads SET read_at = COALESCE(read_at, ?)
                WHERE notification_id = ? AND principal_key = ?
                """, now, id, scope.principalKey());
        if (updated == 0) {
            jdbc.update("""
                    INSERT INTO order_notification_reads (notification_id, principal_key, read_at)
                    VALUES (?, ?, ?)
                    """, id, scope.principalKey(), now);
        }
    }

    @Transactional(readOnly = true)
    public long unreadCount(Authentication authentication) {
        AccessScope scope = scope(authentication);
        StringBuilder sql = new StringBuilder("""
                SELECT COUNT(*) FROM order_notifications n
                LEFT JOIN order_notification_reads r
                  ON r.notification_id = n.id AND r.principal_key = ?
                WHERE r.read_at IS NULL
                """);
        List<Object> args = new ArrayList<>();
        args.add(scope.principalKey());
        appendScope(sql, args, scope);
        Long count = jdbc.queryForObject(sql.toString(), Long.class, args.toArray());
        return count == null ? 0 : count;
    }

    private AccessScope scope(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new OrderException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof StaffPrincipal staff) {
            String role = staff.role();
            if (staff.staffId() == null) {
                throw new OrderException(HttpStatus.FORBIDDEN, "Staff notification scope is incomplete");
            }
            if (!List.of("MANAGER", "WAITER", "KITCHEN", "BAR").contains(role)) {
                throw new OrderException(HttpStatus.FORBIDDEN, "Unsupported staff role");
            }
            return new AccessScope("STAFF:" + staff.staffId(), role, null);
        }
        boolean admin = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        if (!admin) throw new OrderException(HttpStatus.FORBIDDEN, "Notification access denied");
        return new AccessScope("ADMIN:" + authentication.getName(), "ADMIN", null);
    }

    private void appendScope(StringBuilder sql, List<Object> args, AccessScope scope) {
        switch (scope.role()) {
            case "ADMIN" -> { }
            case "MANAGER" -> { }
            case "BAR", "KITCHEN" -> {
                sql.append(" AND n.preparation_station = ? ");
                args.add(scope.role());
            }
            case "WAITER" -> sql.append(" AND n.event_type IN ('ORDER_STATUS_CHANGED', 'ORDER_CANCELLED') ")
                    .append("AND n.status IN ('READY', 'CANCELLED') ");
            default -> throw new OrderException(HttpStatus.FORBIDDEN, "Notification access denied");
        }
    }

    private void insert(String eventType, Long orderId, Long locationId, String station,
                        String status, String summary, Instant createdAt) {
        jdbc.update("""
                INSERT INTO order_notifications
                    (event_type, order_id, location_id, preparation_station, status, summary, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, eventType, orderId, locationId, station, status, summary, Timestamp.from(createdAt));
        Runnable publish = () -> eventPublisher.publishEvent(new NotificationChangedEvent());
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() { publish.run(); }
            });
        } else {
            publish.run();
        }
    }

    private Long locationId(CustomerOrder order) {
        return order.getLocation() == null ? null : order.getLocation().getId();
    }

    private String statusLabel(String status) {
        return switch (status) {
            case "NEW" -> "Yeni";
            case "PREPARING" -> "Hazırlanıyor";
            case "READY" -> "Hazır";
            case "DELIVERED" -> "Teslim edildi";
            case "CANCELLED" -> "İptal edildi";
            default -> status;
        };
    }

    private record AccessScope(String principalKey, String role, Long locationId) {}
}
