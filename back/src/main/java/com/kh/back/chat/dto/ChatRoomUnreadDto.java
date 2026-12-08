package com.kh.back.chat.dto;

import lombok.Getter;
import lombok.Setter;

// 관리자 담당 방 목록의 방별 안 읽은 메시지 수 (단건 쿼리 결과 매핑용)
@Getter
@Setter
public class ChatRoomUnreadDto {
    private Long roomId;
    private Long unreadCount;
}
