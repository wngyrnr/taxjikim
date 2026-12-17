package com.kh.back.common.sse;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

// 로그인한 회원의 SSE 연결(emitter)을 유저ID 기준으로 들고 있다가, 이벤트가 생기면 그 유저에게 push 하는 역할만 담당한다.
// 이벤트가 "무엇을" 의미하는지는 모르고, 호출하는 기능(NotificationService 등)이 결정해서 이 레지스트리에 위임한다.
// 어떤 기능이든 실시간 push가 필요하면 그대로 재사용할 수 있도록 특정 도메인 지식은 담지 않는다.
@Slf4j
@Component
public class SseEmitterRegistry {

    // SseEmitter 자체 타임아웃(ms). 지정하지 않으면 서블릿 컨테이너 기본 비동기 타임아웃(Tomcat 기준 30초)이 적용돼 너무 빨리 끊긴다.
    private static final long EMITTER_TIMEOUT_MS = 30 * 60 * 1000L; // 30분
    // 하트비트 주기(초). 리버스 프록시·로드밸런서의 idle timeout보다 짧게 유지해서 연결이 끊긴 것처럼 보이지 않게 한다.
    private static final long HEARTBEAT_INTERVAL_SECONDS = 20L;

    // 유저 한 명이 탭을 여러 개 열면 emitter가 여러 개 쌓이므로 리스트로 관리한다.//
    // 개별 HTTP 커넥션 단위이기 때문에 같은 iserId로 들어온 여러 개의 독립된 emitter를 다 들고 있어야함.
    private final Map<Long, List<SseEmitter>> emittersByUserId = new ConcurrentHashMap<>();

    private ScheduledExecutorService heartbeatExecutor;

    @PostConstruct
    void startHeartbeat() {
        heartbeatExecutor = Executors.newSingleThreadScheduledExecutor();
        heartbeatExecutor.scheduleAtFixedRate(
                this::sendHeartbeatToAll, HEARTBEAT_INTERVAL_SECONDS, HEARTBEAT_INTERVAL_SECONDS, TimeUnit.SECONDS);
    }

    @PreDestroy
    void stopHeartbeat() {
        if (heartbeatExecutor != null) {
            heartbeatExecutor.shutdownNow();
        }
    }

    // 로그인한 회원의 구독 연결을 새로 만들어 등록한다. 연결이 끊기는 모든 경로(정상 종료·타임아웃·오류)에서 맵 정리를 보장한다.
    // computeIfAbsent로 리스트를 가져온 뒤 따로 add하면, 그 사이에 다른 스레드의 removeEmitter/closeSessionsForUser가
    // 끼어들어 이 리스트를 맵에서 떼어낼 수 있다 — 그러면 지금 추가하는 emitter는 맵에서 더 이상 찾을 수 없는
    // 리스트에 들어가 고아가 된다(정리되지 않고 타임아웃까지 방치됨). compute로 읽기·쓰기를 한 번에 묶어 막는다.
    public SseEmitter subscribe(Long userId) {
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        emittersByUserId.compute(userId, (key, existing) -> {
            List<SseEmitter> emitters = existing != null ? existing : new CopyOnWriteArrayList<>();
            emitters.add(emitter);
            return emitters;
        });

        // 클라이언트가 탭을 닫거나 응답 스트림이 정상적으로 끝났을 때 호출될 콜백.
        emitter.onCompletion(() -> removeEmitter(userId, emitter));
        // (30분)가 지나 타임아웃됐을 때 호출될 콜백. 맵에서 제거만하지 않고 emitter.complete()도 같이 불러서,
        // 브라우저의 EventSource가 연결 종료를 인지하고 재연결을 시도하게 만든다.
        emitter.onTimeout(() -> {
            // 타임아웃되면 emitter를 완료 처리해야 브라우저 EventSource가 재연결을 시도한다.
            removeEmitter(userId, emitter);
            emitter.complete();
        });
        //네트워크 끊김 등 I/O 에러로 스트림이 깨졌을 때 호출될 콜백.
        emitter.onError(ex -> removeEmitter(userId, emitter));

        log.debug("SSE 구독 등록: userId={}", userId);
        return emitter;
    }

    // 로그아웃 등으로 이 유저의 실시간 연결을 더 유지할 이유가 없을 때, 열려 있는 모든 emitter를 즉시 끊는다.
    // 맵에서 먼저 떼어낸 뒤 완료 처리하므로, complete()가 트리거하는 onCompletion의 removeEmitter는 그냥 아무 일도 안 하고 끝난다.
    public void closeSessionsForUser(Long userId) {
        List<SseEmitter> emitters = emittersByUserId.remove(userId);
        if (emitters == null) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            emitter.complete();
        }
    }

    // 특정 회원에게 연결된 모든 탭(emitter)으로 이벤트를 보낸다. 로그인하지 않았거나 연결이 없으면 조용히 무시한다.
    public void send(Long userId, String eventName, Object data) {
        List<SseEmitter> emitters = emittersByUserId.get(userId);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }
        for (SseEmitter emitter : emitters) {
            sendSafely(userId, emitter, eventName, data);
        }
    }


    // 지금 연결돼 있는 모든 회원에게 같은 이벤트를 보낸다. 전체 브로드캐스트처럼 대상 유저 목록을 따로 조회할 필요가 없을 때 쓴다.
    public void sendToAll(String eventName, Object data) {
        emittersByUserId.forEach((userId, emitters) -> {
            for (SseEmitter emitter : emitters) {
                sendSafely(userId, emitter, eventName, data);
            }
        });
    }

    private void sendSafely(Long userId, SseEmitter emitter, String eventName, Object data) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data));
        } catch (IOException | IllegalStateException e) {
            // 클라이언트가 이미 연결을 끊은 뒤 아직 맵 정리가 안 된 상태일 수 있다. 에러로 처리하지 않고 정리만 한다.
            removeEmitter(userId, emitter);
        }
    }

    private void sendHeartbeatToAll() {
        emittersByUserId.forEach((userId, emitters) -> {
            for (SseEmitter emitter : emitters) {
                try {
                    // 데이터 없는 주석(comment) 라인만 보내서 연결을 살려둔다. 클라이언트의 알림 처리 로직에는 영향이 없다.
                    emitter.send(SseEmitter.event().comment("heartbeat"));
                    log.debug("heartbeatTest");
                } catch (IOException | IllegalStateException e) {
                    removeEmitter(userId, emitter);
                }
            }
        });
    }

    // subscribe()와 같은 이유로, "읽고 나서 지우기"가 아니라 computeIfPresent로 한 번에 처리한다.
    // 같은 userId 키에 대한 compute 계열 호출은 ConcurrentHashMap이 서로 배타적으로 실행하므로,
    // subscribe()의 등록과 이 메서드의 제거가 겹쳐도 한쪽이 끝난 뒤에 다른 쪽이 시작된다.
    private void removeEmitter(Long userId, SseEmitter emitter) {
        emittersByUserId.computeIfPresent(userId, (key, emitters) -> {
            emitters.remove(emitter);
            return emitters.isEmpty() ? null : emitters;
        });
    }
}
