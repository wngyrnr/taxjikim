package com.kh.back.notification.service;

import com.kh.back.common.sse.SseEmitterRegistry;
import com.kh.back.notification.mapper.NotificationMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.Mockito.*;

/**
 * 회원이 새 상담방을 생성했을 때 관리자 전원에게 알림을 보내는지 확인한다.
 * 트랜잭션 동기화가 없는 일반 단위 테스트에서는 pushAfterCommit이 즉시 실행된다.
 */
class NotificationServiceImplTest {

    private final NotificationMapper notificationMapper = mock(NotificationMapper.class);
    private final SseEmitterRegistry sseEmitterRegistry = mock(SseEmitterRegistry.class);
    private final NotificationServiceImpl service = new NotificationServiceImpl(notificationMapper, sseEmitterRegistry);

    @Test
    void 관리자가_없으면_알림을_생성하지_않는다() {
        when(notificationMapper.findAllAdminUserIds()).thenReturn(List.of());

        service.notifyNewChatRoom(10L);

        verify(notificationMapper, never()).insertChatRoomNotifications(any(), anyLong(), anyString());
        verify(sseEmitterRegistry, never()).send(any(), anyString(), any());
    }

    @Test
    void 관리자_전원에게_알림을_생성하고_SSE로_알린다() {
        when(notificationMapper.findAllAdminUserIds()).thenReturn(List.of(100L, 200L));

        service.notifyNewChatRoom(10L);

        verify(notificationMapper).insertChatRoomNotifications(eq(List.of(100L, 200L)), eq(10L), anyString());
        verify(sseEmitterRegistry).send(eq(100L), eq("notification"), any());
        verify(sseEmitterRegistry).send(eq(200L), eq("notification"), any());
    }
}
