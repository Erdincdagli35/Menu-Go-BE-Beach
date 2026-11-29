package com.edsoft.ed.soft.order;

import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.ResultSetMetaData;

final class SchemaAssertions {
    private SchemaAssertions() {}

    /** Database-neutral (H2 and PostgreSQL): reads the column nullability from the live schema. */
    static boolean tableCodeNullable(JdbcTemplate jdbc) {
        return jdbc.query("SELECT table_code FROM customer_orders WHERE 1 = 0", rs -> {
            ResultSetMetaData md = rs.getMetaData();
            return md.isNullable(1) != ResultSetMetaData.columnNoNulls;
        });
    }
}
