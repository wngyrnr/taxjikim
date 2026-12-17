package com.kh.back.common.sse;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * subscribe()가 "리스트를 가져온 뒤 따로 add"하는 식이면, 바로 그 틈에 다른 스레드의
 * removeEmitter가 (해당 유저의 마지막 emitter를 지우면서) 맵에서 그 리스트 자체를 통째로
 * 떼어낼 수 있다 — 그러면 막 add된 emitter는 맵에서 더 이상 찾을 수 없는 리스트에 남아
 * 고아가 된다(정리도 안 되고 하트비트/전송도 못 받음). subscribe/removeEmitter를 같은
 * userId에 대해 반복적으로 동시에 돌려서, 새로 등록한 emitter가 항상 맵에서 실제로
 * 조회되는지 확인한다.
 */
class SseEmitterRegistryTest {

    @Test
    void 마지막_emitter_제거와_새_구독이_겹쳐도_새_emitter를_잃지_않는다() throws Exception {
        SseEmitterRegistry registry = new SseEmitterRegistry();

        Method removeEmitterMethod =
                SseEmitterRegistry.class.getDeclaredMethod("removeEmitter", Long.class, SseEmitter.class);
        removeEmitterMethod.setAccessible(true);

        Field mapField = SseEmitterRegistry.class.getDeclaredField("emittersByUserId");
        mapField.setAccessible(true);
        @SuppressWarnings("unchecked")
        Map<Long, List<SseEmitter>> map = (Map<Long, List<SseEmitter>>) mapField.get(registry);

        int rounds = 1000;
        ExecutorService pool = Executors.newFixedThreadPool(8);
        AtomicInteger orphaned = new AtomicInteger();

        try {
            for (int round = 0; round < rounds; round++) {
                Long userId = (long) round;
                // 유저당 emitter가 정확히 1개인 상태를 만든다 — 이 하나가 지워지는 순간이
                // "리스트가 비어서 맵 엔트리 자체가 삭제되는" 위험한 타이밍이다.
                SseEmitter firstEmitter = registry.subscribe(userId);

                Future<SseEmitter> addNew = pool.submit(() -> registry.subscribe(userId));
                Future<?> removeFirst = pool.submit(() -> {
                    try {
                        removeEmitterMethod.invoke(registry, userId, firstEmitter);
                    } catch (ReflectiveOperationException e) {
                        throw new RuntimeException(e);
                    }
                });

                SseEmitter secondEmitter = addNew.get(5, TimeUnit.SECONDS);
                removeFirst.get(5, TimeUnit.SECONDS);

                List<SseEmitter> remaining = map.get(userId);
                if (remaining == null || !remaining.contains(secondEmitter)) {
                    orphaned.incrementAndGet();
                }
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(orphaned.get())
                .as("동시 등록/제거 레이스로 맵에서 조회되지 않게 된(고아가 된) 구독 횟수")
                .isZero();
    }
}
