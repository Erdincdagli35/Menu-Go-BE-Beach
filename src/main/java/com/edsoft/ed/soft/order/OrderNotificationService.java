package com.edsoft.ed.soft.order;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

@Service
public class OrderNotificationService {
    private final JdbcTemplate jdbc;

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
    public List<NotificationDtos.NotificationResponse> list(int requestedLimit, boolean unreadOnly) {
        if (requestedLimit < 1 || requestedLimit > 100) {
            throw new OrderException(HttpStatus.BAD_REQUEST, "limit must be between 1 and 100");
        }
        String sql = """
                SELECT id, event_type, order_id, location_id, preparation_station, status,
                       summary, created_at, read_at
                FROM order_notifications
                """ + (unreadOnly ? " WHERE read_at IS NULL " : "")
                + " ORDER BY created_at DESC, id DESC LIMIT ?";
        return jdbc.query(sql, (rs, row) -> new NotificationDtos.NotificationResponse(
                rs.getLong("id"), rs.getString("event_type"), rs.getLong("order_id"),
                (Long) rs.getObject("location_id"), rs.getString("preparation_station"),
                rs.getString("status"), rs.getString("summary"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("read_at") == null ? null : rs.getTimestamp("read_at").toInstant()
        ), requestedLimit);
    }

    @Transactional
    public void markRead(Long id) {
        int updated = jdbc.update("UPDATE order_notifications SET read_at = COALESCE(read_at, ?) WHERE id = ?",
                Timestamp.from(Instant.now()), id);
        if (updated == 0) throw new OrderException(HttpStatus.NOT_FOUND, "Notification not found");
    }

    @Transactional(readOnly = true)
    public long unreadCount() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM order_notifications WHERE read_at IS NULL", Long.class);
        return count == null ? 0 : count;
    }

    private void insert(String eventType, Long orderId, Long locationId, String station,
                        String status, String summary, Instant createdAt) {
        jdbc.update("""
                INSERT INTO order_notifications
                    (event_type, order_id, location_id, preparation_station, status, summary, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, eventType, orderId, locationId, station, status, summary, Timestamp.from(createdAt));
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
}
