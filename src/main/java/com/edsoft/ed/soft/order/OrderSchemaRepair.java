package com.edsoft.ed.soft.order;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Makes {@code customer_orders.table_code} nullable on databases created before tableCode became optional.
 *
 * <p>The project has no migration tool and {@code ddl-auto=update} never drops an existing NOT NULL, so
 * a database first created by the original order feature rejects every order without a tableCode
 * (see docs/ORDER_API.md and db/migrations/V2). This runs the same idempotent statement as V2 once per
 * startup, after Hibernate has created/updated the tables. A failure is logged, never fatal.
 */
@Component
public class OrderSchemaRepair implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(OrderSchemaRepair.class);
    static final String SQL = "ALTER TABLE customer_orders ALTER COLUMN table_code DROP NOT NULL";

    private final JdbcTemplate jdbc;
    private final boolean enabled;

    public OrderSchemaRepair(JdbcTemplate jdbc,
                             @Value("${app.schema.relax-table-code:true}") boolean enabled) {
        this.jdbc = jdbc;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            return;
        }
        try {
            jdbc.execute(SQL);
            log.info("customer_orders.table_code is nullable");
        } catch (RuntimeException ex) {
            log.warn("Could not relax customer_orders.table_code NOT NULL; run V2__customer_orders_table_code_optional.sql manually: {}",
                    ex.getMessage());
        }
    }
}
