package com.edsoft.ed.soft.order;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<CustomerOrder, Long> {
    Page<CustomerOrder> findByStatus(OrderStatus status, Pageable pageable);
    Page<CustomerOrder> findByStatusAndWaiterId(OrderStatus status, Long waiterId, Pageable pageable);
    Page<CustomerOrder> findByLocation_Id(Long locationId, Pageable pageable);
    Page<CustomerOrder> findByLocation_IdAndStatus(Long locationId, OrderStatus status, Pageable pageable);
}
