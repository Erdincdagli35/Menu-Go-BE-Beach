package com.edsoft.ed.soft.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.User;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderNotificationAuthorizationTests {
    @Mock JdbcTemplate jdbc;
    private OrderNotificationService service;

    @BeforeEach
    void setUp() {
        service = new OrderNotificationService(jdbc);
    }

    @Test
    void managerInboxIsGlobalAndReadStateUsesItsOwnPrincipal() {
        Authentication manager = staff(71L, 12L, "MANAGER");
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<NotificationDtos.NotificationResponse>>any(),
                any(Object[].class))).thenReturn(List.of());

        service.list(30, false, manager);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).query(sql.capture(),
                org.mockito.ArgumentMatchers.<RowMapper<NotificationDtos.NotificationResponse>>any(), args.capture());
        assertTrue(!sql.getValue().contains("n.location_id = ?"));
        assertTrue(!sql.getValue().contains("preparation_station = ?"));
        assertTrue(List.of(args.getValue()).contains("STAFF:71"));
        assertTrue(!List.of(args.getValue()).contains(12L));
    }

    @Test
    void barAndKitchenInboxesAreRestrictedToTheirOwnStation() {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<NotificationDtos.NotificationResponse>>any(),
                any(Object[].class))).thenReturn(List.of());

        service.list(30, false, staff(72L, 12L, "BAR"));
        ArgumentCaptor<String> barSql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(barSql.capture(),
                org.mockito.ArgumentMatchers.<RowMapper<NotificationDtos.NotificationResponse>>any(), any(Object[].class));
        assertTrue(barSql.getValue().contains("n.preparation_station = ?"));
        assertTrue(!barSql.getValue().contains("n.location_id = ?"));

        clearInvocations(jdbc);
        service.list(30, false, staff(73L, 12L, "KITCHEN"));
        ArgumentCaptor<String> kitchenSql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(kitchenSql.capture(),
                org.mockito.ArgumentMatchers.<RowMapper<NotificationDtos.NotificationResponse>>any(), any(Object[].class));
        assertTrue(kitchenSql.getValue().contains("n.preparation_station = ?"));
        assertTrue(!kitchenSql.getValue().contains("n.location_id = ?"));
    }

    @Test
    void waiterInboxContainsOnlyReadyOrCancelledOrderEventsAcrossLocations() {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<NotificationDtos.NotificationResponse>>any(),
                any(Object[].class))).thenReturn(List.of());

        service.list(30, false, staff(74L, 12L, "WAITER"));

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(),
                org.mockito.ArgumentMatchers.<RowMapper<NotificationDtos.NotificationResponse>>any(), any(Object[].class));
        assertTrue(sql.getValue().contains("n.status IN ('READY', 'CANCELLED')"));
        assertTrue(!sql.getValue().contains("n.location_id = ?"));
    }

    @Test
    void adminInboxIsGlobalButReadStateIsStillPerAdminPrincipal() {
        Authentication admin = new UsernamePasswordAuthenticationToken(
                User.withUsername("admin.one").password("n/a").roles("ADMIN").build(), "n/a",
                User.withUsername("admin.one").password("n/a").roles("ADMIN").build().getAuthorities());
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<NotificationDtos.NotificationResponse>>any(),
                any(Object[].class))).thenReturn(List.of());

        service.list(30, false, admin);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbc).query(sql.capture(),
                org.mockito.ArgumentMatchers.<RowMapper<NotificationDtos.NotificationResponse>>any(), args.capture());
        assertTrue(!sql.getValue().contains("n.location_id = ?"));
        assertTrue(List.of(args.getValue()).contains("ADMIN:admin.one"));
    }

    @Test
    void markingReadChecksVisibilityAndWritesPrincipalSpecificReadState() {
        Authentication bar = staff(75L, 12L, "BAR");
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.update(contains("UPDATE order_notification_reads"), any(), anyLong(), anyString())).thenReturn(1);

        service.markRead(900L, bar);

        verify(jdbc).queryForObject(contains("n.preparation_station = ?"), eq(Integer.class), any(Object[].class));
        verify(jdbc).update(contains("UPDATE order_notification_reads"), any(), eq(900L), eq("STAFF:75"));
    }

    private Authentication staff(Long staffId, Long locationId, String role) {
        StaffPrincipal principal = new StaffPrincipal(staffId, "staff-" + staffId, "Staff",
                locationId, "Location", role);
        return new UsernamePasswordAuthenticationToken(principal, "n/a", principal.getAuthorities());
    }
}
