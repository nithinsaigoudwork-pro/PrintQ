package com.printq.service;

import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class SseHubService {

    private static final long SSE_TIMEOUT_MS = 30 * 60 * 1000L; // 30 minutes

    private final Map<String, List<SseEmitter>> customerEmitters = new ConcurrentHashMap<>();
    private final Map<UUID, List<SseEmitter>> shopEmitters = new ConcurrentHashMap<>();

    public SseEmitter subscribeCustomer(String guestToken) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        List<SseEmitter> list = customerEmitters.computeIfAbsent(guestToken, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        emitter.onCompletion(() -> list.remove(emitter));
        emitter.onTimeout(() -> list.remove(emitter));
        emitter.onError(e -> list.remove(emitter));
        sendSafe(emitter, "connected", Map.of("ok", true), list);
        return emitter;
    }

    public SseEmitter subscribeShop(UUID shopId) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        List<SseEmitter> list = shopEmitters.computeIfAbsent(shopId, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        emitter.onCompletion(() -> list.remove(emitter));
        emitter.onTimeout(() -> list.remove(emitter));
        emitter.onError(e -> list.remove(emitter));
        sendSafe(emitter, "connected", Map.of("ok", true), list);
        return emitter;
    }

    public void notifyCustomer(String guestToken, String eventName, Object data) {
        List<SseEmitter> list = customerEmitters.get(guestToken);
        if (list == null || list.isEmpty()) return;
        for (SseEmitter emitter : list) {
            sendSafe(emitter, eventName, data, list);
        }
    }

    public void notifyShop(UUID shopId, String eventName, Object data) {
        List<SseEmitter> list = shopEmitters.get(shopId);
        if (list == null || list.isEmpty()) return;
        for (SseEmitter emitter : list) {
            sendSafe(emitter, eventName, data, list);
        }
    }

    private static void sendSafe(SseEmitter emitter, String eventName, Object data, List<SseEmitter> ownerList) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data));
        } catch (Exception ex) {
            ownerList.remove(emitter);
            try {
                emitter.complete();
            } catch (Exception ignored) {
                // AsyncContext may already be closed/errored
            }
        }
    }
}
