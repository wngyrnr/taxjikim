package com.kh.back.notification.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lombok이 boolean "isRead"에 만드는 getter(isRead())를 Jackson이 그대로 직렬화하면
 * "is" 접두사가 벗겨져 JSON 키가 "read"로 나간다(ChatMessageDto와 같은 패턴). 프런트가
 * 기대하는 "isRead" 키로 나가는지 확인한다.
 */
class NotificationDtoTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void isRead_필드는_JSON에서_isRead_키로_나간다() throws Exception {
        NotificationDto notification = new NotificationDto();
        notification.setNotificationId(1L);
        notification.setUserId(2L);
        notification.setType("COMMENT");
        notification.setRead(false);

        String json = objectMapper.writeValueAsString(notification);

        assertThat(json).contains("\"isRead\":false");
        assertThat(json).doesNotContain("\"read\":");
    }
}
