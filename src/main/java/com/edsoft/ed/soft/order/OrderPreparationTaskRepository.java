package com.edsoft.ed.soft.order;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OrderPreparationTaskRepository extends JpaRepository<OrderPreparationTask, Long> {
    List<OrderPreparationTask> findByStationAndStatusOrderByCreatedAtAsc(PreparationStation station, PreparationTaskStatus status);
    List<OrderPreparationTask> findByStationOrderByCreatedAtAsc(PreparationStation station);
    List<OrderPreparationTask> findByStationAndOrder_Location_IdOrderByCreatedAtAsc(PreparationStation station, Long locationId);
    List<OrderPreparationTask> findByStationAndStatusAndOrder_Location_IdOrderByCreatedAtAsc(PreparationStation station, PreparationTaskStatus status, Long locationId);
    List<OrderPreparationTask> findByOrderIdOrderByIdAsc(Long orderId);
}