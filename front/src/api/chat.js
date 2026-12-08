import { client } from './client.js';

// 실제 채팅 REST 요청은 기존 공통 client와 Vite /api 프록시를 거친다.
async function requestChat(config) {
  try {
    const response = await client.request(config);
    if (!response.data?.success) {
      const error = new Error(response.data?.error?.message ?? '요청을 처리하지 못했습니다.');
      error.code = response.data?.error?.code;
      throw error;
    }
    return response.data;
  } catch (cause) {
    const detail = cause.response?.data?.error;
    const error = new Error(
      detail?.message ??
        (cause.response
          ? '서버 오류가 발생했습니다.'
          : cause.isAxiosError
            ? '서버에 연결하지 못했습니다. 잠시 후 다시 시도해주세요.'
            : cause.message)
    );
    error.status = cause.response?.status ?? cause.status;
    error.code = detail?.code ?? cause.code;
    throw error;
  }
}

/* ================= 회원 ================= */

// 내 열린 방(WAITING/IN_PROGRESS) 조회. 없으면 data가 null이다.
export function getMyRoom() {
  return requestChat({ url: '/chat/rooms/me' });
}

export function getMyChatHistory() {
  return requestChat({ url: '/chat/rooms/me/history' });
}

// 메시지 전송. 열린 방이 없으면 서버가 대기 방을 새로 만든다.
export function sendMemberMessage(content) {
  return requestChat({ url: '/chat/messages', method: 'POST', data: { content } });
}

export function getMemberMessages(roomId) {
  return requestChat({ url: `/chat/rooms/${roomId}/messages` });
}

export function markMemberRead(roomId) {
  return requestChat({ url: `/chat/rooms/${roomId}/messages/read`, method: 'PATCH' });
}

// 패널을 닫아 둔 동안의 안읽은 메시지 수 배지용
export function getMemberUnreadCount(roomId) {
  return requestChat({ url: `/chat/rooms/${roomId}/unread-count` });
}

// 상담 종료. 본인의 진행중(IN_PROGRESS) 방만 가능. WAITING 방은 취소 대상이 아니며 409
export function closeMemberRoom(roomId) {
  return requestChat({ url: `/chat/rooms/${roomId}/close`, method: 'POST' });
}

/* ================= 관리자 ================= */

// 상태별 상담방 목록 커서 페이징 조회 (무한스크롤). status: WAITING | IN_PROGRESS | CLOSED
// cursorId: 이전 조회 결과의 meta.nextCursor 값. 없으면 처음부터 조회한다.
// size: 한 번에 가져올 개수. 생략하면 서버 기본값(10)을 쓴다.
export function getAdminRooms(status, { cursorId, size } = {}) {
  return requestChat({ url: '/admin/chat/rooms', params: { status, cursorId, size } });
}

// 대기 상담방 수 (대시보드)
export function getAdminWaitingCount() {
  return requestChat({ url: '/admin/chat/rooms/waiting-count' });
}

// 방 단건 요약 조회. 새로고침 후 선택했던 방을 복원할 때 쓴다.
export function getAdminRoom(roomId) {
  return requestChat({ url: `/admin/chat/rooms/${roomId}` });
}

// 입장: 대기 -> 진행중. 대기 상태가 아니면(다른 관리자 입장, 회원 취소 등) 409(ROOM_ALREADY_CLAIMED)
export function enterAdminRoom(roomId) {
  return requestChat({ url: `/admin/chat/rooms/${roomId}/enter`, method: 'POST' });
}

export function closeAdminRoom(roomId) {
  return requestChat({ url: `/admin/chat/rooms/${roomId}/close`, method: 'POST' });
}

export function sendAdminMessage(roomId, content) {
  return requestChat({ url: `/admin/chat/rooms/${roomId}/messages`, method: 'POST', data: { content } });
}

export function getAdminMessages(roomId) {
  return requestChat({ url: `/admin/chat/rooms/${roomId}/messages` });
}

export function markAdminRead(roomId) {
  return requestChat({ url: `/admin/chat/rooms/${roomId}/messages/read`, method: 'PATCH' });
}

// 담당 중인 진행중 방들의 방별 안읽은 메시지 수(roomId -> count 맵, 안읽은 메시지가 없는 방은 빠져 있음).
// 진행 중 목록의 새 메시지 표시에 쓴다. 방 수와 무관하게 한 번의 요청으로 가져온다.
export function getAdminRoomUnreadCounts() {
  return requestChat({ url: '/admin/chat/rooms/unread-counts' });
}
