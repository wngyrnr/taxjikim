package com.kh.back.chat.dto;

import com.fasterxml.jackson.annotation.JsonGetter;
import com.kh.back.common.util.DateTimeUtil;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class ChatMessageDto {
    private Long messageId;
    private Long roomId;
    private Long senderId; // 회원 또는 관리자
    private String content;

    // Lombok이 boolean "isRead" 필드에 만드는 getter 이름은 isRead()인데, Jackson은 boolean getter의
    // "is" 접두사를 항상 떼어내 JSON 키를 "read"로 내보낸다. 프런트가 기대하는 "isRead" 키와 맞추기 위해
    // Lombok 기본 getter 생성을 끄고 @JsonGetter로 키 이름을 직접 지정한다.
    @Getter(AccessLevel.NONE)
    private boolean isRead; // 안 읽은 메시지 배지

    private LocalDateTime createdAt;

    @JsonGetter("isRead")
    public boolean isRead() {
        return isRead;
    }

    @JsonGetter("createdAt")
    public String getCreatedAtJson() {
        return DateTimeUtil.toSeoulString(createdAt);
    }
}
