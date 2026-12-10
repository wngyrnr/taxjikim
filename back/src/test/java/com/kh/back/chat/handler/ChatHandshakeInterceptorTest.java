package com.kh.back.chat.handler;

import com.kh.back.auth.security.CustomUserDetails;
import com.kh.back.chat.dto.ChatRoomDto;
import com.kh.back.chat.mapper.ChatMapper;
import com.kh.back.user.dto.UserDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.socket.WebSocketHandler;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * docs/chat-findings.md 3번 항목 회귀 테스트: 종료된(CLOSED) 방은 핸드셰이크 단계에서 거절되어야 한다.
 */
class ChatHandshakeInterceptorTest {

    private final ChatMapper chatMapper = mock(ChatMapper.class);
    private final ChatHandshakeInterceptor interceptor = new ChatHandshakeInterceptor(chatMapper);
    private final WebSocketHandler wsHandler = mock(WebSocketHandler.class);
    private final ServerHttpResponse response = mock(ServerHttpResponse.class);

    @BeforeEach
    void setAuthentication() {
        UserDto userDto = new UserDto();
        userDto.setUserId(1L);
        CustomUserDetails principal = new CustomUserDetails(userDto);
        Authentication auth = new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void closedRoom이면_핸드셰이크를_409로_거절한다() {
        ChatRoomDto closedRoom = ChatRoomDto.builder()
                .roomId(10L).userId(1L).adminId(2L).status("CLOSED")
                .build();
        when(chatMapper.findRoomById(10L)).thenReturn(closedRoom);

        boolean allowed = interceptor.beforeHandshake(request(10L), response, wsHandler, new HashMap<>());

        assertThat(allowed).isFalse();
        verify(response).setStatusCode(HttpStatus.CONFLICT);
    }

    @Test
    void IN_PROGRESS_방의_회원이면_핸드셰이크를_허용한다() {
        ChatRoomDto openRoom = ChatRoomDto.builder()
                .roomId(11L).userId(1L).adminId(2L).status("IN_PROGRESS")
                .build();
        when(chatMapper.findRoomById(11L)).thenReturn(openRoom);
        Map<String, Object> attributes = new HashMap<>();

        boolean allowed = interceptor.beforeHandshake(request(11L), response, wsHandler, attributes);

        assertThat(allowed).isTrue();
        assertThat(attributes).containsEntry("userId", 1L).containsEntry("role", "MEMBER");
        verify(response, never()).setStatusCode(any());
    }

    private ServerHttpRequest request(long roomId) {
        ServerHttpRequest request = mock(ServerHttpRequest.class);
        when(request.getURI()).thenReturn(URI.create("http://localhost/ws/chat/" + roomId));
        return request;
    }
}
