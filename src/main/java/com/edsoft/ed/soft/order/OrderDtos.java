package com.edsoft.ed.soft.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class OrderDtos {
    private OrderDtos() {}

    /**
     * Prices, totals, location ids and any other unknown JSON fields sent by clients are ignored. The umbrella is
     * derived server-side from the customer session (header X-Customer-Session), never from the body.
     */
    public record CreateOrderRequest(String tableCode, String lang, String note, List<Line> items) {}

    public record CreateCustomerSessionRequest(String qrToken) {}
    public record CustomerSessionResponse(String sessionToken, LocationResponse location) {}

    public record Line(Long productId, Integer quantity) {}

    public record StatusUpdateRequest(String status) {}

    public record CreateLocationRequest(String displayName, String locationType) {}
    public record LocationResponse(Long id, String displayName, String locationType) {}
    public record LocationCreatedResponse(Long id, String displayName, String locationType, String qrToken) {}
    public record TrackedOrderResponse(Long id, OrderStatus status, Instant createdAt, Instant updatedAt) {}

    public record ItemResponse(Long id, Long productId, String productName,
                               BigDecimal unitPrice, int quantity, BigDecimal lineTotal,
                               PreparationStation preparationStation, String unit) {}

    public record PreparationTaskResponse(Long id, Long orderId, String locationName,
                                          PreparationStation station, PreparationTaskStatus status,
                                          String note, Instant createdAt, List<ItemResponse> items) {
        static PreparationTaskResponse from(OrderPreparationTask task) {
            CustomerOrder order = task.getOrder();
            List<ItemResponse> lines = order.getItems().stream()
                    .filter(item -> item.getPreparationStation() == task.getStation())
                    .map(item -> new ItemResponse(item.getId(), item.getProductId(), item.getProductName(),
                            item.getUnitPrice(), item.getQuantity(), item.getLineTotal(),
                            item.getPreparationStation(), item.getUnit()))
                    .toList();
            return new PreparationTaskResponse(task.getId(), order.getId(),
                    order.getLocation() == null ? null : order.getLocation().getDisplayName(),
                    task.getStation(), task.getStatus(), order.getNote(), task.getCreatedAt(), lines);
        }
    }

    public record PreparationQueueResponse(List<PreparationTaskResponse> content) {}

    public record OrderResponse(Long id, String tableCode, String locationName, OrderStatus status, String note,
                                BigDecimal totalAmount, Instant createdAt, Instant updatedAt,
                                List<ItemResponse> items, String trackingToken) {
        static OrderResponse from(CustomerOrder o) { return from(o, null); }
        static OrderResponse from(CustomerOrder o, String trackingToken) {
            return new OrderResponse(o.getId(), o.getTableCode(), o.getLocation() == null ? null : o.getLocation().getDisplayName(),
                    o.getStatus(), o.getNote(), o.getTotalAmount(), o.getCreatedAt(), o.getUpdatedAt(),
                    o.getItems().stream().map(i -> new ItemResponse(i.getId(), i.getProductId(),
                            i.getProductName(), i.getUnitPrice(), i.getQuantity(), i.getLineTotal(),
                            i.getPreparationStation(), i.getUnit())).toList(), trackingToken);
        }
    }

    public record PageResponse(List<OrderResponse> content, int page, int size,
                               long totalElements, int totalPages) {}
}