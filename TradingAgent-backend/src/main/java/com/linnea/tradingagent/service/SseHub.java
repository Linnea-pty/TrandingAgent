package com.linnea.tradingagent.service;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.linnea.tradingagent.entity.AgentLane;
import com.linnea.tradingagent.entity.AgentTask;

@Component
public class SseHub {

    private final Map<String, CopyOnWriteArrayList<SseEmitter>> userEmitters = new ConcurrentHashMap<>();
    private final Map<String, CopyOnWriteArrayList<SseEmitter>> taskEmitters = new ConcurrentHashMap<>();

    public SseEmitter subscribeUser(String userId) {
        return register(userEmitters, userId);
    }

    public SseEmitter subscribeTask(String taskId) {
        return register(taskEmitters, taskId);
    }

    public void publishTask(AgentTask task) {
        if (task == null) {
            return;
        }
        send(userEmitters.get(task.getUserId()), "task.updated", task);
        send(taskEmitters.get(task.getId()), "task.updated", task);
        if (task.getLanes() != null) {
            publishSellerRefresh(task.getLanes().stream().map(AgentLane::getSellerId).toList());
        }
    }

    /** 议价有变化时通知相关卖家刷新自己的议价记录 */
    public void publishSellerRefresh(Collection<String> sellerIds) {
        if (sellerIds == null) {
            return;
        }
        sellerIds.stream()
                .filter(id -> id != null && !id.isBlank())
                .distinct()
                .forEach(sellerId -> send(userEmitters.get(sellerId), "seller.updated",
                        Map.of("refresh", true)));
    }

    public void sendSnapshot(SseEmitter emitter, String taskId, List<AgentTask> tasks) {
        try {
            if (taskId != null) {
                emitter.send(SseEmitter.event().name("snapshot").reconnectTime(3000)
                        .data(Map.of("task", tasks.isEmpty() ? Map.of() : tasks.get(0))));
            } else {
                emitter.send(SseEmitter.event().name("snapshot").reconnectTime(3000)
                        .data(Map.of("tasks", tasks)));
            }
        } catch (IOException ex) {
            emitter.completeWithError(ex);
        }
    }

    @Scheduled(fixedRate = 15000)
    public void heartbeat() {
        ping(userEmitters);
        ping(taskEmitters);
    }

    private SseEmitter register(Map<String, CopyOnWriteArrayList<SseEmitter>> store, String key) {
        SseEmitter emitter = new SseEmitter(30 * 60 * 1000L);
        CopyOnWriteArrayList<SseEmitter> list = store.computeIfAbsent(key,
                k -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        emitter.onCompletion(() -> remove(store, key, emitter));
        emitter.onTimeout(() -> remove(store, key, emitter));
        emitter.onError(e -> remove(store, key, emitter));
        return emitter;
    }

    private void remove(Map<String, CopyOnWriteArrayList<SseEmitter>> store, String key, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = store.get(key);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                store.remove(key);
            }
        }
    }

    private void send(CopyOnWriteArrayList<SseEmitter> list, String event, Object data) {
        if (list == null || list.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name(event).data(data));
            } catch (Exception ex) {
                list.remove(emitter);
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                    // 连接已断开
                }
            }
        }
    }

    private void ping(Map<String, CopyOnWriteArrayList<SseEmitter>> store) {
        for (CopyOnWriteArrayList<SseEmitter> list : store.values()) {
            for (SseEmitter emitter : list) {
                try {
                    emitter.send(SseEmitter.event().name("ping").data("keep-alive"));
                } catch (Exception ex) {
                    list.remove(emitter);
                }
            }
        }
    }
}
