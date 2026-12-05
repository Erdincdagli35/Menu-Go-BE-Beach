package com.edsoft.ed.soft.order;

import com.edsoft.ed.soft.model.BeachMenuItems;
import com.edsoft.ed.soft.model.MenuItemTranslation;
import com.edsoft.ed.soft.repository.MenuRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class OrderService {
    public static final int MAX_QUANTITY = 20;
    public static final int MAX_LINES = 50;
    public static final int MAX_NOTE_LENGTH = 500;
    static final int MAX_TABLE_CODE_LENGTH = 32;

    private final OrderRepository orderRepository;
    private final MenuRepository menuRepository;
    private final CustomerSessionService customerSessions;
    private final OrderTrackingTokenRepository trackingTokens;
    private final OrderPreparationTaskRepository preparationTasks;
    private final OrderNotificationService notifications;
    private final JdbcTemplate jdbc;

    public OrderService(OrderRepository orderRepository, MenuRepository menuRepository,
                        CustomerSessionService customerSessions, OrderTrackingTokenRepository trackingTokens,
                        OrderPreparationTaskRepository preparationTasks, OrderNotificationService notifications, JdbcTemplate jdbc) {
        this.orderRepository = orderRepository;
        this.menuRepository = menuRepository;
        this.customerSessions = customerSessions;
        this.trackingTokens = trackingTokens;
        this.preparationTasks = preparationTasks;
        this.notifications = notifications;
        this.jdbc = jdbc;
    }

    @Transactional
    public OrderDtos.OrderResponse create(OrderDtos.CreateOrderRequest req, String customerSessionToken) {
        // Authorization first: no session, no order, and nothing about the cart is revealed to an unverified caller.
        if (customerSessionToken == null || customerSessionToken.isBlank()) {
            throw new OrderException(HttpStatus.UNAUTHORIZED, "Customer session is missing, expired or revoked");
        }
        CustomerSession customerSession = customerSessions.requireActive(customerSessionToken);
        if (req == null) {
            throw new OrderException(HttpStatus.BAD_REQUEST, "Request body is required");
        }
        List<String> errors = new ArrayList<>();
        // tableCode is optional and purely informational: never validated, never blocks an order
        String tableCode = req.tableCode() == null || req.tableCode().isBlank() ? null : req.tableCode().trim();
        if (tableCode != null && tableCode.length() > MAX_TABLE_CODE_LENGTH) {
            tableCode = tableCode.substring(0, MAX_TABLE_CODE_LENGTH);
        }
        String note = req.note() == null || req.note().isBlank() ? null : req.note().trim();
        if (note != null && note.length() > MAX_NOTE_LENGTH) {
            errors.add("note must be at most " + MAX_NOTE_LENGTH + " characters");
        }
        if (req.items() == null || req.items().isEmpty()) {
            errors.add("items must contain at least one product");
        } else if (req.items().size() > MAX_LINES) {
            errors.add("items must contain at most " + MAX_LINES + " lines");
        }

        // merge duplicate products, validating each line
        Map<Long, Integer> quantities = new LinkedHashMap<>();
        if (errors.isEmpty()) {
            for (int i = 0; i < req.items().size(); i++) {
                OrderDtos.Line line = req.items().get(i);
                if (line == null || line.productId() == null || line.productId() <= 0) {
                    errors.add("items[" + i + "].productId is required");
                    continue;
                }
                if (line.quantity() == null || line.quantity() < 1 || line.quantity() > MAX_QUANTITY) {
                    errors.add("items[" + i + "].quantity must be between 1 and " + MAX_QUANTITY);
                    continue;
                }
                quantities.merge(line.productId(), line.quantity(), Integer::sum);
            }
            quantities.forEach((id, q) -> {
                if (q > MAX_QUANTITY) {
                    errors.add("total quantity for product " + id + " must be at most " + MAX_QUANTITY);
                }
            });
        }
        if (!errors.isEmpty()) {
            throw new OrderException(HttpStatus.BAD_REQUEST, errors);
        }

        Map<Long, BeachMenuItems> products = new LinkedHashMap<>();
        menuRepository.findAllById(quantities.keySet()).forEach(p -> products.put(p.getId(), p));
        for (Long id : quantities.keySet()) {
            BeachMenuItems p = products.get(id);
            if (p == null) {
                errors.add("Product " + id + " does not exist");
            } else if (p.isOutOfStock() || p.getPrice() == null || p.getPrice().signum() < 0) {
                errors.add("Product " + id + " is not available");
            }
        }
        if (!errors.isEmpty()) {
            throw new OrderException(HttpStatus.UNPROCESSABLE_ENTITY, errors);
        }

        Instant now = Instant.now();
        CustomerOrder order = new CustomerOrder();
        if (customerSession != null) {
            order.setCustomerSession(customerSession);
            order.setLocation(customerSession.getLocation());
        }
        order.setTableCode(tableCode);
        order.setNote(note);
        order.setStatus(OrderStatus.NEW);
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<Long, Integer> e : quantities.entrySet()) {
            BeachMenuItems p = products.get(e.getKey());
            BigDecimal unit = p.getPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = unit.multiply(BigDecimal.valueOf(e.getValue()));
            CustomerOrderItem item = new CustomerOrderItem();
            item.setOrder(order);
            item.setProductId(p.getId());
            item.setProductName(snapshotName(p, req.lang()));
            item.setUnitLabel(p.getUnitLabel());
            item.setUnitPrice(unit);
            item.setQuantity(e.getValue());
            item.setLineTotal(lineTotal);
            item.setPreparationStation(p.getPreparationStation() == null
                    ? PreparationStation.defaultFor(p.getBeachCategory()) : p.getPreparationStation());
            order.getItems().add(item);
            total = total.add(lineTotal);
        }
        order.setTotalAmount(total);
        CustomerOrder saved = orderRepository.save(order);
        List<OrderPreparationTask> tasks = saved.getItems().stream()
                .map(CustomerOrderItem::getPreparationStation).distinct()
                .map(station -> {
                    OrderPreparationTask task = new OrderPreparationTask();
                    task.setOrder(saved);
                    task.setStation(station);
                    task.setStatus(PreparationTaskStatus.NEW);
                    task.setCreatedAt(now);
                    task.setUpdatedAt(now);
                    return task;
                }).toList();
        preparationTasks.saveAll(tasks);
        notifications.recordOrderAccepted(saved, tasks);
        String rawTrackingToken = OrderTokenSupport.newToken();
        OrderTrackingToken tracking = new OrderTrackingToken();
        tracking.setOrder(saved);
        tracking.setTokenHash(OrderTokenSupport.hash(rawTrackingToken));
        tracking.setCreatedAt(now);
        tracking.setExpiresAt(now.plusSeconds(60L * 60 * 24 * 7));
        trackingTokens.save(tracking);
        return OrderDtos.OrderResponse.from(saved, rawTrackingToken);
    }

    @Transactional(readOnly = true)
    public OrderDtos.TrackedOrderResponse track(Long orderId, String rawToken) {
        if (rawToken == null || rawToken.isBlank() || rawToken.length() > 128)
            throw new OrderException(HttpStatus.NOT_FOUND, "Order tracking credential is invalid");
        OrderTrackingToken token = trackingTokens.findByTokenHashAndRevokedAtIsNullAndExpiresAtAfter(OrderTokenSupport.hash(rawToken), Instant.now())
                .filter(t -> t.getOrder().getId().equals(orderId))
                .orElseThrow(() -> new OrderException(HttpStatus.NOT_FOUND, "Order tracking credential is invalid"));
        CustomerOrder order = token.getOrder();
        return new OrderDtos.TrackedOrderResponse(order.getId(), order.getStatus(), order.getCreatedAt(), order.getUpdatedAt());
    }

    @Transactional(readOnly = true)
    public OrderDtos.PageResponse list(String status, int page, int size) {
        return list(status, page, size, null, false);
    }

    @Transactional(readOnly = true)
    public OrderDtos.PageResponse list(String status, int page, int size, Long locationId, boolean readyOnly) {
        return list(status, page, size, locationId, readyOnly, null);
    }

    @Transactional(readOnly = true)
    public OrderDtos.PageResponse list(String status, int page, int size, Long locationId, boolean readyOnly, Long waiterId) {
        if (page < 0 || size < 1 || size > 100) {
            throw new OrderException(HttpStatus.BAD_REQUEST, "page must be >= 0 and size between 1 and 100");
        }
        PageRequest pr = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<CustomerOrder> result;
        if (readyOnly) {
            result = waiterId == null ? orderRepository.findByStatus(OrderStatus.READY, pr)
                    : orderRepository.findByStatusAndWaiterId(OrderStatus.READY, waiterId, pr);
        } else {
            result = status == null || status.isBlank()
                    ? orderRepository.findAll(pr)
                    : orderRepository.findByStatus(parseStatus(status), pr);
        }
        return new OrderDtos.PageResponse(result.map(OrderDtos.OrderResponse::from).getContent(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @Transactional
    public OrderDtos.OrderResponse updateStatus(Long id, OrderDtos.StatusUpdateRequest req) {
        return updateStatus(id, req, null, false, null);
    }

    @Transactional
    public OrderDtos.OrderResponse updateStatus(Long id, OrderDtos.StatusUpdateRequest req, Long locationId, boolean waiterOnly) {
        return updateStatus(id, req, locationId, waiterOnly, null);
    }

    @Transactional
    public OrderDtos.OrderResponse updateStatus(
            Long id, OrderDtos.StatusUpdateRequest req, Long locationId, boolean waiterOnly, Long waiterId) {
        if (req == null || req.status() == null || req.status().isBlank()) {
            throw new OrderException(HttpStatus.BAD_REQUEST, "status is required");
        }
        OrderStatus next = parseStatus(req.status());
        if (waiterOnly && next != OrderStatus.DELIVERED) {
            throw new OrderException(HttpStatus.FORBIDDEN, "Waiters may only confirm delivery of ready orders");
        }
        CustomerOrder order = orderRepository.findById(id)
                .filter(found -> locationId == null || (found.getLocation() != null
                        && locationId.equals(found.getLocation().getId())))
                .orElseThrow(() -> new OrderException(HttpStatus.NOT_FOUND, "Order " + id + " not found"));
        if (waiterOnly && order.getStatus() != OrderStatus.READY) {
            throw new OrderException(HttpStatus.CONFLICT, "Only READY orders can be delivered by a waiter");
        }
        if (waiterOnly && waiterId != null && !waiterId.equals(order.getWaiterId())) {
            throw new OrderException(HttpStatus.FORBIDDEN, "This order is assigned to another waiter");
        }
        List<OrderPreparationTask> tasks = preparationTasks.findByOrderIdOrderByIdAsc(id);
        if (!tasks.isEmpty()) {
            if (next == OrderStatus.DELIVERED && tasks.stream().anyMatch(t -> t.getStatus() != PreparationTaskStatus.READY)) {
                throw new OrderException(HttpStatus.CONFLICT, "All preparation stations must be READY before delivery");
            }
            if (next != OrderStatus.DELIVERED && next != OrderStatus.CANCELLED) {
                throw new OrderException(HttpStatus.CONFLICT, "Update station preparation tasks instead of the overall order status");
            }
            if (next == OrderStatus.CANCELLED) {
                Instant now = Instant.now();
                tasks.forEach(task -> {
                    if (task.getStatus() != PreparationTaskStatus.CANCELLED) {
                        task.setStatus(PreparationTaskStatus.CANCELLED);
                        task.setUpdatedAt(now);
                    }
                });
                preparationTasks.saveAll(tasks);
            }
        }
        if (!order.getStatus().allowedNext().contains(next)) {
            throw new OrderException(HttpStatus.CONFLICT,
                    "Cannot change status from " + order.getStatus() + " to " + next);
        }
        order.setStatus(next);
        order.setUpdatedAt(Instant.now());
        if (next == OrderStatus.DELIVERED || next == OrderStatus.CANCELLED) {
            order.setWaiterId(null);
            jdbc.update("UPDATE customer_orders SET waiter_id = NULL WHERE id = ?", id);
        }
        notifications.recordOrderStatusChange(order, next);
        if (next == OrderStatus.DELIVERED || next == OrderStatus.CANCELLED) {
            orderRepository.saveAndFlush(order);
            assignReadyOrders();
        }
        return OrderDtos.OrderResponse.from(order);
    }

    @Transactional(readOnly = true)
    public OrderDtos.PreparationQueueResponse listPreparation(PreparationStation station, PreparationTaskStatus status) {
        return listPreparation(station, status, null);
    }

    @Transactional(readOnly = true)
    public OrderDtos.PreparationQueueResponse listPreparation(
            PreparationStation station, PreparationTaskStatus status, Long locationId) {
        List<OrderPreparationTask> tasks;
        tasks = status == null
                ? preparationTasks.findByStationOrderByCreatedAtAsc(station)
                : preparationTasks.findByStationAndStatusOrderByCreatedAtAsc(station, status);
        return new OrderDtos.PreparationQueueResponse(tasks.stream()
                .map(OrderDtos.PreparationTaskResponse::from).toList());
    }

    @Transactional
    public OrderDtos.PreparationTaskResponse updatePreparationStatus(Long orderId, PreparationStation station, String rawStatus) {
        return updatePreparationStatus(orderId, station, rawStatus, null);
    }

    @Transactional
    public OrderDtos.PreparationTaskResponse updatePreparationStatus(
            Long orderId, PreparationStation station, String rawStatus, Long locationId) {
        PreparationTaskStatus next;
        try {
            next = PreparationTaskStatus.valueOf(rawStatus == null ? "" : rawStatus.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new OrderException(HttpStatus.BAD_REQUEST, "status must be one of NEW, PREPARING, READY, CANCELLED");
        }
        OrderPreparationTask task = preparationTasks.findByOrderIdOrderByIdAsc(orderId).stream()
                .filter(candidate -> candidate.getStation() == station)
                .findFirst()
                .orElseThrow(() -> new OrderException(HttpStatus.NOT_FOUND, "Preparation task not found"));
        if (!task.getStatus().allowedNext().contains(next)) {
            throw new OrderException(HttpStatus.CONFLICT,
                    "Cannot change preparation status from " + task.getStatus() + " to " + next);
        }
        Instant now = Instant.now();
        task.setStatus(next);
        task.setUpdatedAt(now);
        preparationTasks.save(task);

        CustomerOrder order = task.getOrder();
        List<OrderPreparationTask> allTasks = preparationTasks.findByOrderIdOrderByIdAsc(orderId);
        if (allTasks.stream().anyMatch(t -> t.getStatus() == PreparationTaskStatus.CANCELLED)) {
            allTasks.stream().filter(t -> t.getStatus() != PreparationTaskStatus.CANCELLED).forEach(t -> {
                t.setStatus(PreparationTaskStatus.CANCELLED);
                t.setUpdatedAt(now);
            });
            preparationTasks.saveAll(allTasks);
            order.setStatus(OrderStatus.CANCELLED);
        } else if (allTasks.stream().allMatch(t -> t.getStatus() == PreparationTaskStatus.READY)) {
            order.setStatus(OrderStatus.READY);
            orderRepository.saveAndFlush(order);
            assignReadyOrders();
        } else if (allTasks.stream().anyMatch(t -> t.getStatus() == PreparationTaskStatus.PREPARING
                || t.getStatus() == PreparationTaskStatus.READY)) {
            order.setStatus(OrderStatus.PREPARING);
        } else {
            order.setStatus(OrderStatus.NEW);
        }
        order.setUpdatedAt(now);
        notifications.recordPreparationStatusChange(order, station, next);
        return OrderDtos.PreparationTaskResponse.from(task);
    }

    /**
     * Assigns READY orders in FIFO order to idle active waiters. The singleton row serializes
     * concurrent assignment attempts; waiter_id is unique per active READY order by selection.
     */
    @Transactional
    public void assignReadyOrders() {
        jdbc.queryForObject("SELECT id FROM waiter_assignment_state WHERE id = 1 FOR UPDATE", Integer.class);
        List<Long> waitingOrders = jdbc.queryForList(
                "SELECT id FROM customer_orders WHERE status = 'READY' AND waiter_id IS NULL ORDER BY created_at, id FOR UPDATE",
                Long.class);
        for (Long orderId : waitingOrders) {
            Long lastStaffId = jdbc.queryForObject(
                    "SELECT last_staff_id FROM waiter_assignment_state WHERE id = 1",
                    (rs, row) -> { Object value = rs.getObject(1); return value == null ? null : ((Number) value).longValue(); });
            List<Long> available = jdbc.queryForList("""
                    SELECT u.id
                    FROM staff_users u
                    WHERE u.active = TRUE AND u.role = 'WAITER'
                      AND NOT EXISTS (
                          SELECT 1 FROM customer_orders o
                          WHERE o.waiter_id = u.id AND o.status = 'READY'
                      )
                    ORDER BY u.id
                    """, Long.class);
            if (available.isEmpty()) return;
            Long selected = available.stream().filter(id -> lastStaffId == null || id > lastStaffId)
                    .findFirst().orElse(available.get(0));
            int changed = jdbc.update("""
                    UPDATE customer_orders SET waiter_id = ?
                    WHERE id = ? AND status = 'READY' AND waiter_id IS NULL
                    """, selected, orderId);
            if (changed == 1) {
                jdbc.update("UPDATE waiter_assignment_state SET last_staff_id = ?, updated_at = CURRENT_TIMESTAMP WHERE id = 1",
                        selected);
            }
        }
    }

    private OrderStatus parseStatus(String value) {
        try {
            return OrderStatus.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new OrderException(HttpStatus.BAD_REQUEST,
                    "status must be one of NEW, PREPARING, READY, DELIVERED, CANCELLED");
        }
    }

    private String snapshotName(BeachMenuItems p, String lang) {
        String wanted = lang == null || lang.isBlank() ? "TR" : lang.trim();
        MenuItemTranslation t = p.getTranslations().stream()
                .filter(x -> x.getLang() != null && x.getLang().equalsIgnoreCase(wanted))
                .findFirst()
                .orElseGet(() -> p.getTranslations().stream().findFirst().orElse(null));
        String name = t == null ? null : t.getName();
        return name == null || name.isBlank() ? "Product " + p.getId() : name;
    }
}
