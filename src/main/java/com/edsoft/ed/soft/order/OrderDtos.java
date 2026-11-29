package com.edsoft.ed.soft.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class OrderDtos {
    private OrderDtos() {}

    /** Prices/totals sent by clients are ignored: unknown JSON fields are dropped. */
    public record CreateOrderRequest(String tableCode, String lang, String note, List<Line> items) {}

    public record Line(Long productId, Integer quantity) {}

    public record StatusUpdateRequest(String status) {}

    public record ItemResponse(Long id, Long productId, String productName,
                               BigDecimal unitPrice, int quantity, BigDecimal lineTotal) {}

    public record OrderResponse(Long id, String tableCode, OrderStatus status, String note,
                                BigDecimal totalAmount, Instant createdAt, Instant updatedAt,
                                List<ItemResponse> items) {
        static OrderResponse from(CustomerOrder o) {
            return new OrderResponse(o.getId(), o.getTableCode(), o.getStatus(), o.getNote(),
                    o.getTotalAmount(), o.getCreatedAt(), o.getUpdatedAt(),
                    o.getItems().stream().map(i -> new ItemResponse(i.getId(), i.getProductId(),
                            i.getProductName(), i.getUnitPrice(), i.getQuantity(), i.getLineTotal())).toList());
        }
    }

    public record PageResponse(List<OrderResponse> content, int page, int size,
                               long totalElements, int totalPages) {}
}
