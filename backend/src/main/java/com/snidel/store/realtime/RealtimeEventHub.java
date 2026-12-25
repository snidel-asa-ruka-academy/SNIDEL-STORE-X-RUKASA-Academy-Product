package com.snidel.store.realtime;

import com.snidel.store.shared.exception.TooManyRequestsException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Slf4j
@Component
public class RealtimeEventHub {

    private static final int MAX_ORDER_EMITTERS_PER_ORDER = 5;
    private static final int MAX_ADMIN_EMITTERS = 50;
    private static final long ORDER_TIMEOUT_MS = 300_000L;
    private static final long ADMIN_TIMEOUT_MS = 900_000L;

    private final ConcurrentHashMap<String, CopyOnWriteArrayList<SseEmitter>> orderEmitters = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Object> orderLocks = new ConcurrentHashMap<>();
    private final CopyOnWriteArrayList<SseEmitter> adminEmitters = new CopyOnWriteArrayList<>();
    private final Object adminLock = new Object();

    public SseEmitter subscribeOrder(String orderCode) {
        Object lock = orderLocks.computeIfAbsent(orderCode, ignored -> new Object());
        synchronized (lock) {
            CopyOnWriteArrayList<SseEmitter> list =
                    orderEmitters.computeIfAbsent(orderCode, ignored -> new CopyOnWriteArrayList<>());
            if (list.size() >= MAX_ORDER_EMITTERS_PER_ORDER) {
                throw new TooManyRequestsException(30, "Quá nhiều kết nối realtime cho đơn hàng này.");
            }
            SseEmitter emitter = new SseEmitter(ORDER_TIMEOUT_MS);
            list.add(emitter);
            registerCallbacks(emitter, () -> removeOrderEmitter(orderCode, emitter));
            sendConnected(emitter);
            return emitter;
        }
    }

    public SseEmitter subscribeAdmin() {
        synchronized (adminLock) {
            if (adminEmitters.size() >= MAX_ADMIN_EMITTERS) {
                throw new TooManyRequestsException(30, "Quá nhiều kết nối realtime cho quản trị viên.");
            }
            SseEmitter emitter = new SseEmitter(ADMIN_TIMEOUT_MS);
            adminEmitters.add(emitter);
            registerCallbacks(emitter, () -> adminEmitters.remove(emitter));
            sendConnected(emitter);
            return emitter;
        }
    }

    public void sendOrderEvent(String orderCode, String eventName, Object payload) {
        CopyOnWriteArrayList<SseEmitter> list = orderEmitters.get(orderCode);
        if (list == null) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(payload));
            } catch (Exception ex) {
                removeOrderEmitter(orderCode, emitter);
                safeCompleteWithError(emitter, ex);
            }
        }
    }

    public void sendAdminEvent(String eventName, Object payload) {
        for (SseEmitter emitter : adminEmitters) {
            try {
                emitter.send(SseEmitter.event().name(eventName).data(payload));
            } catch (Exception ex) {
                adminEmitters.remove(emitter);
                safeCompleteWithError(emitter, ex);
            }
        }
    }

    @Scheduled(fixedRate = 25000)
    public void heartbeat() {
        for (Map.Entry<String, CopyOnWriteArrayList<SseEmitter>> entry : orderEmitters.entrySet()) {
            String orderCode = entry.getKey();
            for (SseEmitter emitter : entry.getValue()) {
                try {
                    emitter.send(SseEmitter.event().comment("heartbeat"));
                } catch (Exception ex) {
                    removeOrderEmitter(orderCode, emitter);
                    safeCompleteWithError(emitter, ex);
                }
            }
        }
        for (SseEmitter emitter : adminEmitters) {
            try {
                emitter.send(SseEmitter.event().comment("heartbeat"));
            } catch (Exception ex) {
                adminEmitters.remove(emitter);
                safeCompleteWithError(emitter, ex);
            }
        }
    }

    int orderEmitterCount(String orderCode) {
        List<SseEmitter> list = orderEmitters.get(orderCode);
        return list == null ? 0 : list.size();
    }

    int adminEmitterCount() {
        return adminEmitters.size();
    }

    private void sendConnected(SseEmitter emitter) {
        try {
            emitter.send(SseEmitter.event().name("connected").data(Map.of("status", "connected")));
        } catch (Exception ex) {
            log.debug("Không thể gửi sự kiện connected: {}", ex.getMessage());
        }
    }

    private void registerCallbacks(SseEmitter emitter, Runnable cleanup) {
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ex -> cleanup.run());
    }

    private void removeOrderEmitter(String orderCode, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = orderEmitters.get(orderCode);
        if (list == null) {
            return;
        }
        list.remove(emitter);
        if (list.isEmpty()) {
            orderEmitters.remove(orderCode, list);
        }
    }

    private static void safeCompleteWithError(SseEmitter emitter, Exception ex) {
        try {
            emitter.completeWithError(ex);
        } catch (Exception ignored) {
            // emitter already closed
        }
    }
}
