package com.kh.back.chat.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * docs/chat-findings.md 4번 항목 회귀 테스트: Lombok이 boolean "isRead"에 만드는 getter(isRead())를
 * Jackson이 그대로 직렬화하면 "is" 접두사가 벗겨져 JSON 키가 "read"로 나간다. 프런트가 기대하는
 * "isRead" 키로 나가는지 확인한다.
 */
class ChatMessageDtoTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void isRead_필드는_JSON에서_isRead_키로_나간다() throws Exception {
        ChatMessageDto message = new ChatMessageDto();
        message.setMessageId(1344L);
        message.setRoomId(1L);
        message.setSenderId(2L);
        message.setContent("내용");
        message.setRead(false);

        String json = objectMapper.writeValueAsString(message);

        assertThat(json).contains("\"isRead\":false");
        assertThat(json).doesNotContain("\"read\":");
    }
}
