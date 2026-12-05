package com.edsoft.ed.soft.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:waiterdispatch;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=update",
        "app.security.admin.username=admin",
        "app.security.admin.password=StrongTestPassword123!",
        "server.servlet.session.cookie.secure=false"
})
class WaiterRoundRobinDispatchIntegrationTests {
    @Autowired JdbcTemplate jdbc;
    @Autowired OrderService orders;

    @BeforeEach
    void clean() {
        jdbc.update("UPDATE waiter_assignment_state SET last_staff_id = NULL WHERE id = 1");
        jdbc.update("DELETE FROM customer_orders");
        jdbc.update("DELETE FROM staff_users");
        jdbc.update("INSERT INTO staff_users (username, password_hash, display_name, active, role) VALUES ('waiter.a', 'hash', 'Waiter A', TRUE, 'WAITER')");
        jdbc.update("INSERT INTO staff_users (username, password_hash, display_name, active, role) VALUES ('waiter.b', 'hash', 'Waiter B', TRUE, 'WAITER')");
    }

    @Test
    void readyOrdersAreAssignedInFifoRoundRobinAndWaiterIsReleasedAfterDelivery() {
        long first = readyOrder();
        long second = readyOrder();
        long third = readyOrder();

        orders.assignReadyOrders();

        Long waiterA = staffId("waiter.a");
        Long waiterB = staffId("waiter.b");
        assertEquals(waiterA, assignedWaiter(first));
        assertEquals(waiterB, assignedWaiter(second));
        assertEquals(null, assignedWaiter(third));

        jdbc.update("UPDATE customer_orders SET status = 'DELIVERED', waiter_id = NULL WHERE id = ?", first);
        orders.assignReadyOrders();

        assertEquals(waiterA, assignedWaiter(third));
        assertEquals(waiterB, assignedWaiter(second));
    }

    private long readyOrder() {
        jdbc.update("INSERT INTO customer_orders (status, total_amount, created_at, updated_at) VALUES ('READY', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        return jdbc.queryForObject("SELECT MAX(id) FROM customer_orders", Long.class);
    }

    private Long staffId(String username) {
        return jdbc.queryForObject("SELECT id FROM staff_users WHERE username = ?", Long.class, username);
    }

    private Long assignedWaiter(long orderId) {
        return jdbc.queryForObject("SELECT waiter_id FROM customer_orders WHERE id = ?", Long.class, orderId);
    }
}
