package com.edsoft.ed.soft.order;

import jakarta.annotation.PreDestroy;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Service
public class OrderNotificationStreamService {
    private final Set<SseEmitter> clients = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "notification-sse-heartbeat");
        thread.setDaemon(true);
        return thread;
    });

    public OrderNotificationStreamService() {
        heartbeat.scheduleAtFixedRate(this::sendHeartbeat, 20, 20, TimeUnit.SECONDS);
    }

    public SseEmitter subscribe() {
        SseEmitter emitter = new SseEmitter(0L);
        clients.add(emitter);
        emitter.onCompletion(() -> clients.remove(emitter));
        emitter.onTimeout(() -> clients.remove(emitter));
        emitter.onError(error -> clients.remove(emitter));
        try {
            emitter.send(SseEmitter.event().name("connected").data("ready"));
        } catch (IOException error) {
            clients.remove(emitter);
            emitter.completeWithError(error);
        }
        return emitter;
    }

    @EventListener
    public void onNotificationChanged(NotificationChangedEvent event) {
        for (SseEmitter client : clients) {
            try {
                // Send only an invalidation signal. The client reloads its role-scoped inbox over the authenticated API.
                client.send(SseEmitter.event().name("notification").data("refresh"));
            } catch (IOException | IllegalStateException error) {
                clients.remove(client);
                client.completeWithError(error);
            }
        }
    }

    private void sendHeartbeat() {
        for (SseEmitter client : clients) {
            try {
                client.send(SseEmitter.event().comment("keepalive"));
            } catch (IOException | IllegalStateException error) {
                clients.remove(client);
                client.completeWithError(error);
            }
        }
    }

    @PreDestroy
    void shutdown() {
        heartbeat.shutdownNow();
        clients.forEach(SseEmitter::complete);
        clients.clear();
    }
}
