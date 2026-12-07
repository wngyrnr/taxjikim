package com.kh.back.chat.handler;

import com.kh.back.chat.dto.ChatMessageDto;
import com.kh.back.chat.dto.ChatRoomDto;
import com.kh.back.chat.event.ChatMessageSentEvent;
import com.kh.back.chat.event.ChatRoomClosedEvent;
import com.kh.back.chat.service.ChatService;
import com.kh.back.common.exception.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 채팅방 하나(roomId)마다, 그 방에 연결된 WebSocketSession들을 들고 있다가 실시간으로 메시지를 주고받게 해주는 핸들러.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ChatWebSocketHandler extends TextWebSocketHandler {

    // 클라이언트가 보내는 메시지 본문. 발신자는 핸드셰이크에서 인증된 userId를 그대로 쓰므로 클라이언트가 보낼 필요 없다.
    private record IncomingMessage(String content) {}

    private final ChatService chatService;
    //문자열 <-> JSON 전환용 Websocket은 Spring MVC처럼 변환해주는게 없음.
    private final ObjectMapper objectMapper;

    // roomId별로 그 방에 지금 연결돼 있는 세션들을 모아둔다. 메시지를 "같은 방의 누구에게" 보낼지 찾는 용도.
    private final Map<String, Set<WebSocketSession>> rooms = new ConcurrentHashMap<>();

    // 연결이 맺어진 직후 호출된다. 이 시점에 ChatHandshakeInterceptor가 이미 인증/인가를 끝내고
    // attributes에 userId·role을 넣어둔 상태라, 여기서는 그 방의 세션 목록에 등록만 하면 된다.
    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        String roomId = extractRoomId(session);
        // 요청 경로에서 받은 방 번호를 보관해 메시지와 연결 종료 때 재사용한다.
        session.getAttributes().put("roomId", roomId);
        rooms.computeIfAbsent(roomId, key -> ConcurrentHashMap.newKeySet()).add(session);
        log.debug("채팅 연결: sessionId={}, roomId={}, userId={}", session.getId(), roomId,
                session.getAttributes().get("userId"));

        // 연결되는 순간 "그 방을 보고 있다"고 간주해, 접속 전에 상대가 쌓아둔 안읽은 메시지를 바로 읽음 처리한다.
        // 연결 중 새로 오는 메시지는 deliverToCounterpart가 전달 시점에 처리하므로, 여기서는 접속 시점의 backlog만 다룬다.
        Long userId = (Long) session.getAttributes().get("userId");
        String role = (String) session.getAttributes().get("role");
        if (userId != null) {
            markAsReadQuietly(Long.valueOf(roomId), userId, role);
            // 방금 읽음 처리된 메시지들은 상대방이 보낸 것이므로, 상대방이 지금 연결돼 있으면 "내가 보낸 메시지가
            // 읽혔다"는 걸 알려준다.
            notifySenderRead(roomId, userId);
        }
    }

    // 클라이언트가 메시지를 보낼 때마다 호출된다. (연결을 끊고 싶을 때 보내는 "quit", 하트비트용 "ping"만 예외로 처리)
    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        if ("quit".equals(message.getPayload())) {
            closeQuietly(session);
            return;
        }
        if ("ping".equals(message.getPayload())) {
            sendPong(session);
            return;
        }

        // message -> json변환 통해서 객체 만들어서 userId, roomIdList
        // roomIdList 통해서 -> websocket Session 메모리내에 있는것들 제거
        // return.

        // 핸드셰이크 때 넣어둔 값. 둘 중 하나라도 없으면(=인증 안 된 세션) 조용히 무시한다.
        String roomId = (String) session.getAttributes().get("roomId");
        Long senderId = (Long) session.getAttributes().get("userId");
        if (roomId == null || senderId == null) {
            return;
        }

        // 1. 클라이언트가 보낸 JSON을 {"content": "..."} 형태로 해석한다.
        String content;
        try {
            content = objectMapper.readValue(message.getPayload(), IncomingMessage.class).content();
        } catch (RuntimeException e) {
            sendError(session, "INVALID_PAYLOAD", "메시지 형식이 올바르지 않습니다.");
            return;
        }

        // 2. 저장은 REST와 같은 검증 로직(빈 내용 금지, 종료된 방 금지 등)을 그대로 쓴다.
        try {
            chatService.sendMessage(Long.valueOf(roomId), senderId, content);
        } catch (ApiException e) {
            sendError(session, e.getCode(), e.getMessage());
            return;
        }

        // 3. 상대방 전달은 여기서 직접 하지 않는다. 저장이 커밋되면 ChatServiceImpl이 ChatMessageSentEvent를
        //    발행하고 아래 onMessageSent가 전달한다 — REST로 보낸 메시지와 같은 경로를 쓰기 위해서다.
    }

    // 메시지 저장이 커밋된 뒤 상대방에게 전달한다. REST(POST /messages)로 보낸 메시지도 이 경로를 타므로,
    // 소켓이 아직 연결되기 전이거나 재연결을 기다리는 동안 보낸 답변도 상대 화면에 실시간으로 뜬다.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMessageSent(ChatMessageSentEvent event) {
        deliverToCounterpart(String.valueOf(event.roomId()), event.senderId(), event.message());
    }

    // 저장된 메시지를 같은 방의 "상대방"(발신자 본인이 아닌 세션)에게 전달하고, 실제로 전달됐을 때만 읽음 처리한다.
    private void deliverToCounterpart(String roomId, Long senderId, ChatMessageDto saved) {
        Set<WebSocketSession> roomSessions = rooms.get(roomId);
        if (roomSessions == null) {
            return;
        }
        for (WebSocketSession recipient : roomSessions) {
            Long recipientId = (Long) recipient.getAttributes().get("userId");
            if (recipientId == null || recipientId.equals(senderId)) {
                continue; // 발신자 본인 세션(다른 탭 등)에는 다시 보내지 않는다.
            }
            // 전송에 실패하면(끊기는 중인 연결 등) 그 메시지는 읽음 처리하지 않는다 — 상대가 실제로 받지 못했으므로.
            if (sendMessage(recipient, saved)) {
                markDeliveredAsReadQuietly(Long.valueOf(roomId), saved.getMessageId(), recipientId,
                        (String) recipient.getAttributes().get("role"));
                notifySenderRead(roomId, recipientId);
            }
        }
    }

    // 읽음 처리가 일어났을 때, 그 메시지를 보낸 쪽(읽은 사람 본인 제외)에게 알려준다. 1:1 상담이라
    // "읽은 사람이 아닌 세션"은 곧 발신자다. 어떤 메시지인지는 넘기지 않는다 — 프런트는 "내가 보낸 메시지가
    // 지금 다 읽혔다"로만 반영하면 되기 때문이다(가장 최근 메시지에만 읽음 표시를 보여주는 정도로 충분하다).
    private void notifySenderRead(String roomId, Long readerId) {
        Set<WebSocketSession> roomSessions = rooms.get(roomId);
        if (roomSessions == null) {
            return;
        }
        for (WebSocketSession session : roomSessions) {
            Long sessionUserId = (Long) session.getAttributes().get("userId");
            if (sessionUserId == null || sessionUserId.equals(readerId)) {
                continue;
            }
            send(session, Map.of("type", "READ", "roomId", Long.valueOf(roomId)));
        }
    }

    // 상담 종료는 REST로 처리되고, 종료한 쪽 본인은 그 응답으로 바로 화면이 갱신된다. 상대방이 그 방에
    // 연결돼 있으면(패널을 보고만 있어도) 종료 안내를 실시간으로 전달한다. ChatServiceImpl과 서로 직접
    // 참조하면 순환 의존이 생겨서, 트랜잭션 이벤트로 느슨하게 연결했다. 방을 실제로 CLOSED로 바꾸고 안내
    // 메시지를 저장한 트랜잭션이 커밋된 뒤에만 받도록 AFTER_COMMIT으로 구독한다.
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRoomClosed(ChatRoomClosedEvent event) {
        Set<WebSocketSession> roomSessions = rooms.get(String.valueOf(event.roomId()));
        if (roomSessions == null) {
            return;
        }
        for (WebSocketSession recipient : roomSessions) {
            Long recipientId = (Long) recipient.getAttributes().get("userId");
            // 종료한 사람 본인(다른 탭 포함)은 REST 응답으로 이미 반영했으니 건너뛴다.
            if (recipientId == null || recipientId.equals(event.closerId())) {
                continue;
            }
            // roomClosed:true를 더해, 받는 쪽이 메시지를 붙인 뒤 방 상태도 CLOSED로 바꿀 수 있게 한다.
            boolean delivered = send(recipient,
                    Map.of("type", "MESSAGE", "message", event.notice(), "roomClosed", true));
            if (delivered) {
                markDeliveredAsReadQuietly(event.roomId(), event.notice().getMessageId(), recipientId,
                        (String) recipient.getAttributes().get("role"));
            }
        }
    }

    // 방금 전달에 성공한 메시지 1건만 읽음 처리한다. 방 전체를 처리하면(markAsReadQuietly) 아직 상대에게
    // 전달된 적 없는 메시지까지 읽음이 되어, 상대가 배지로 알아챌 기회가 사라진다.
    private void markDeliveredAsReadQuietly(Long roomId, Long messageId, Long recipientId, String recipientRole) {
        try {
            if ("ADMIN".equals(recipientRole)) {
                chatService.markMessageAsReadForAdmin(roomId, messageId, recipientId);
            } else {
                chatService.markMessageAsRead(roomId, messageId, recipientId);
            }
        } catch (ApiException e) {
            log.warn("실시간 읽음 처리 실패: roomId={}, messageId={}, recipientId={}, code={}", roomId, messageId,
                    recipientId, e.getCode());
        }
    }

    // 접속 시점의 backlog처럼 방 전체를 읽음 처리할 때 쓴다. role로 회원용/관리자용 메서드를 가른다.
    // 실시간 알림용 부가 처리라 실패해도 메시지 전달 자체는 막지 않는다.
    private void markAsReadQuietly(Long roomId, Long recipientId, String recipientRole) {
        try {
            if ("ADMIN".equals(recipientRole)) {
                chatService.markAsReadForAdmin(roomId, recipientId);
            } else {
                chatService.markAsRead(roomId, recipientId);
            }
        } catch (ApiException e) {
            log.warn("실시간 읽음 처리 실패: roomId={}, recipientId={}, code={}", roomId, recipientId, e.getCode());
        }
    }

    // 정상적으로 전달된 메시지. 클라이언트는 {"type":"MESSAGE","message":{...ChatMessageDto...}} 형태로 받는다.
    // 실제로 전송됐는지 호출한 쪽(deliverToCounterpart)이 알 수 있도록 성공 여부를 돌려준다.
    private boolean sendMessage(WebSocketSession session, ChatMessageDto message) {
        return send(session, Map.of("type", "MESSAGE", "message", message));
    }

    // 저장이 실패했을 때(종료된 방 등). 상대방에게는 보내지 않고, 보낸 사람 본인에게만 알려준다.
    private void sendError(WebSocketSession session, String code, String errorMessage) {
        send(session, Map.of("type", "ERROR", "code", code, "message", errorMessage));
    }

    // 하트비트 응답. 클라이언트가 보낸 "ping"과 형식을 맞추기 위해 다른 메시지처럼 JSON으로 감싸지 않고 그대로 보낸다.
    private void sendPong(WebSocketSession session) {
        try {
            session.sendMessage(new TextMessage("pong"));
        } catch (IOException e) {
            log.warn("pong 전송 실패: sessionId={}", session.getId(), e);
        }
    }

    // 상대가 연결을 끊었거나 네트워크가 잠깐 끊긴 경우 전송이 실패할 수 있다. 실패하면 로그만 남기고
    // false를 돌려준다(그 세션은 곧 afterConnectionClosed로 정리된다) — 호출한 쪽이 성공 여부로 후속 처리를 판단한다.
    private boolean send(WebSocketSession session, Object payload) {
        try {
            session.sendMessage(new TextMessage(objectMapper.writeValueAsString(payload)));
            return true;
        } catch (IOException e) {
            log.warn("채팅 이벤트 전송 실패: sessionId={}", session.getId(), e);
            return false;
        }
    }

    private void closeQuietly(WebSocketSession session) {
        try {
            session.close();
        } catch (IOException e) {
            log.warn("채팅 연결 종료 실패: sessionId={}", session.getId(), e);
        }
    }

    // 로그아웃한 회원이 열어둔 상담방을 DB에서 먼저 찾고, 그 방에 연결된 해당 유저의 세션만 닫는다.
    // 실제 제거는 session.close()가 트리거하는 afterConnectionClosed가 처리하므로 여기서 Set을 직접 건드리지 않는다.
    public void closeSessionsForUser(Long userId) {
        //해당 방 객체를 찾아서 가져옴
        ChatRoomDto room = chatService.findOpenRoom(userId);
        if (room == null) {
            return;
        }
        // roomSessions는 해당 websocket세션에 있는 방정보를 가져옴
        Set<WebSocketSession> roomSessions = rooms.get(String.valueOf(room.getRoomId()));
        if (roomSessions == null) {
            return;
        }
        // 해당 방의 세션을 손회하면서 각 세션의 userId와 로그아웃한 userId를 대조해 일치하면 session.close호출
        for (WebSocketSession session : roomSessions) {
            if (userId.equals(session.getAttributes().get("userId"))) {
                try {
                    //
                    session.close();
                }catch (IOException e) {
                    // 이 close가 죽은 소켓애 대해 실행돼 서버가 멈추지 않게 하기 위한 장치
                    log.warn("로그아웃 : sessionId={}", session.getId(), e);
                }
            }
        }
    }

    // 연결이 끊길 때(클라이언트가 닫거나, 네트워크가 끊기거나) 호출된다. 더 이상 메시지를 보낼 대상이 아니므로 방 목록에서 뺀다.
    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        String roomId = (String) session.getAttributes().get("roomId");
        Set<WebSocketSession> roomSessions = rooms.get(roomId);
        if (roomSessions == null) {
            return;
        }

        roomSessions.remove(session);
        if (roomSessions.isEmpty()) {
            rooms.remove(roomId); // 그 방에 아무도 없으면 Map에서도 통째로 지워 메모리를 늘리지 않는다.
        }
        log.debug("채팅 종료: sessionId={}, roomId={}", session.getId(), roomId);
    }

    // 연결 경로("/ws/chat/10")에서 맨 끝 숫자만 방 번호로 꺼낸다. (ChatHandshakeInterceptor도 같은 경로에서 독립적으로 roomId를 뽑는다)
    private String extractRoomId(WebSocketSession session) {
        String path = session.getUri().getPath();
        return path.substring(path.lastIndexOf('/') + 1);
    }
}
