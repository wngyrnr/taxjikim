package com.kh.back.notification.dto;

import com.fasterxml.jackson.annotation.JsonGetter;
import com.kh.back.common.util.DateTimeUtil;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class NotificationDto {
    private Long notificationId;
    private Long userId;
    private String type;        // 알림 종류, 예: NOTICE
    private String targetType;  // 알림이 가리키는 대상 종류, 예: POST
    private Long targetId;      // 대상 ID (공지사항 게시글 ID)
    private String title;       // 제목
    private String message;     // 본문 (예: 댓글 알림의 "닉네임: 내용 미리보기")

    // Lombok이 boolean "isRead" 필드에 만드는 getter 이름은 isRead()인데, Jackson은 boolean getter의
    // "is" 접두사를 항상 떼어내 JSON 키를 "read"로 내보낸다. 프런트가 기대하는 "isRead" 키와 맞추기 위해
    // Lombok 기본 getter 생성을 끄고 @JsonGetter로 키 이름을 직접 지정한다.
    @Getter(AccessLevel.NONE)
    private boolean isRead;      // 읽음 여부 (Y/N)
    private LocalDateTime createdAt;
    private LocalDateTime deletedAt;

    @JsonGetter("isRead")
    public boolean isRead() {
        return isRead;
    }

    // Jackson 기본 직렬화 대신 한국 시간대(Asia/Seoul) 문자열로 고정 출력
    // (getCreatedAt()은 내부 로직용 LocalDateTime 그대로 유지)
    @JsonGetter("createdAt")
    public String getCreatedAtJson() {
        return DateTimeUtil.toSeoulString(createdAt);
    }

    // deletedAt도 동일하게 한국 시간대 문자열로 응답
    @JsonGetter("deletedAt")
    public String getDeletedAtJson() {
        return DateTimeUtil.toSeoulString(deletedAt);
    }
}
