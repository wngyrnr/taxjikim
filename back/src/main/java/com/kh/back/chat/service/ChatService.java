package com.kh.back.chat.service;

import com.kh.back.chat.dto.ChatMessageDto;
import com.kh.back.chat.dto.ChatRoomDto;
import com.kh.back.chat.dto.ChatHistoryRoomDto;
import com.kh.back.chat.dto.ChatRoomPageDto;
import com.kh.back.chat.dto.ChatRoomSummaryDto;

import java.util.List;
import java.util.Map;

public interface ChatService {

    // 회원의 열린 방(WAITING/IN_PROGRESS)이 있으면 그 방을, 없거나 종료된 방뿐이면 새 대기 방을 반환
    ChatRoomDto openOrCreateRoom(Long userId);

    // 회원의 열린 방(WAITING/IN_PROGRESS) 조회. 새로 만들지 않으며 없으면 null
    ChatRoomDto findOpenRoom(Long userId);

    List<ChatHistoryRoomDto> getClosedRooms(Long userId);

    // 방에 메시지를 저장. 빈 내용 검증과 방 소유자(회원 또는 배정 관리자) 검증을 거친다
    ChatMessageDto sendMessage(Long roomId, Long senderId, String content);

    // 회원 기준 메시지 전송: 열린 방이 없으면 새로 만들고 그 방에 저장
    ChatMessageDto sendMessageAsMember(Long userId, String content);

    // 본인 방의 메시지 목록 조회. 본인 방이 아니면 거절
    List<ChatMessageDto> getMessages(Long roomId, Long requesterId);

    // 본인 방에서 상대방이 보낸 메시지를 읽음 처리
    void markAsRead(Long roomId, Long requesterId);

    // 본인 방에서 상대방이 보낸 메시지 1건만 읽음 처리. 실시간으로 전달에 성공한 그 메시지만 읽음으로 바꿀 때 쓴다
    void markMessageAsRead(Long roomId, Long messageId, Long requesterId);

    // 본인 방에서 상대방이 보낸 안 읽은 메시지 수 조회
    long getUnreadCount(Long roomId, Long requesterId);

    // 관리자용: 상태별(WAITING/IN_PROGRESS/CLOSED) 상담방 목록 커서 페이징 조회. cursorId·size가 없으면 기본값으로 처음부터 조회한다.
    ChatRoomPageDto getRoomsByStatus(String status, Long cursorId, Integer size);

    // 관리자용: 방 단건 요약 조회. 새로고침 후 선택 상태 복원에 쓰며 없으면 404
    ChatRoomSummaryDto getRoomSummary(Long roomId);

    // 관리자용: 대기 상담방 수 (대시보드)
    long getWaitingCount();

    // 관리자 입장. 대기 방일 때만 성공하고, 담당 관리자로 기록된다
    ChatRoomDto enterRoom(Long roomId, Long adminId);

    // 상담 종료. 담당 관리자 본인의 진행중 방일 때만 성공
    void closeAdminRoom(Long roomId, Long adminId);

    // 상담 종료. 회원 본인의 방일 때만 성공(대기중이어도 취소할 수 있다)
    void closeUserRoom(Long roomId, Long userId);

    // 담당 관리자 본인 방의 메시지 목록 조회
    List<ChatMessageDto> getMessagesForAdmin(Long roomId, Long adminId);

    // 담당 관리자 본인 방에서 회원이 보낸 메시지를 읽음 처리
    void markAsReadForAdmin(Long roomId, Long adminId);

    // 담당 관리자 본인 방에서 회원이 보낸 메시지 1건만 읽음 처리 (markMessageAsRead의 관리자용)
    void markMessageAsReadForAdmin(Long roomId, Long messageId, Long adminId);

    // 담당 관리자 본인 방의 안 읽은 메시지 수 조회
    long getUnreadCountForAdmin(Long roomId, Long adminId);

    // 담당 관리자가 진행중으로 맡고 있는 모든 방의 안 읽은 메시지 수 합계 (대시보드)
    long getTotalUnreadCountForAdmin(Long adminId);

    // 담당 관리자가 진행중으로 맡고 있는 방별 안 읽은 메시지 수 (목록 배지용). 안 읽은 메시지가 없는 방은 포함되지 않는다.
    Map<Long, Long> getUnreadCountsForAdmin(Long adminId);
}
