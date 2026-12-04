package com.edsoft.ed.soft.order;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "order_preparation_tasks",
        uniqueConstraints = @UniqueConstraint(name = "uk_order_preparation_station", columnNames = {"order_id", "station"}),
        indexes = @Index(name = "idx_preparation_station_status_created", columnList = "station,status,created_at"))
@Getter
@Setter
public class OrderPreparationTask {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private CustomerOrder order;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private PreparationStation station;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private PreparationTaskStatus status = PreparationTaskStatus.NEW;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}