package com.kh.back.auth.service;

import com.kh.back.auth.dto.RefreshTokenDto;
import com.kh.back.auth.security.CustomAuthenticationProvider;
import com.kh.back.auth.security.LoginSessionRepository;
import com.kh.back.auth.security.LoginSessionRepository.RotationOutcome;
import com.kh.back.auth.security.LoginSessionRepository.RotationResult;
import com.kh.back.chat.handler.ChatWebSocketHandler;
import com.kh.back.common.security.JwtTokenProvider;
import com.kh.back.common.sse.SseEmitterRegistry;
import com.kh.back.user.dto.UserDto;
import com.kh.back.user.mapper.UserMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * access token이 만료된 직후 요청 두 개가 거의 동시에 reissue를 시도하는 레이스 상황을 확인한다.
 * Redis Lua 스크립트(ROTATE_SCRIPT) 자체의 분기(SUCCESS/GRACE_PERIOD_REUSE/TOKEN_REUSED/SESSION_ENDED)는
 * 실제 Redis에 redis-cli로 직접 재현해 확인했다(이 저장소 CI에는 Redis가 없어 단위 테스트로 넣지 않는다).
 * 여기서는 AuthServiceImpl이 각 RotationOutcome을 받았을 때 올바르게 반응하는지만 확인한다.
 */
class AuthServiceImplReissueTest {

    private final UserMapper userMapper = mock(UserMapper.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final EmailVerificationService emailVerificationService = mock(EmailVerificationService.class);
    private final CustomAuthenticationProvider customAuthenticationProvider = mock(CustomAuthenticationProvider.class);
    private final JwtTokenProvider jwtTokenProvider = mock(JwtTokenProvider.class);
    private final LoginSessionRepository loginSessionRepository = mock(LoginSessionRepository.class);
    private final AuthCookieService authCookieService = mock(AuthCookieService.class);
    private final ChatWebSocketHandler chatWebSocketHandler = mock(ChatWebSocketHandler.class);
    private final SseEmitterRegistry sseEmitterRegistry = mock(SseEmitterRegistry.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);

    private static final Long USER_ID = 1L;
    private static final String SESSION_ID = "sid-1";
    private static final String OLD_JTI = "old-jti";

    private AuthServiceImpl service() {
        return new AuthServiceImpl(userMapper, passwordEncoder, emailVerificationService, customAuthenticationProvider,
                jwtTokenProvider, loginSessionRepository, authCookieService, chatWebSocketHandler,
                sseEmitterRegistry);
    }

    private void stubIncomingRefreshToken(String refreshToken) {
        when(jwtTokenProvider.validateToken(refreshToken)).thenReturn(true);
        when(jwtTokenProvider.getUserId(refreshToken)).thenReturn(USER_ID);
        when(jwtTokenProvider.getJtiFromToken(refreshToken)).thenReturn(OLD_JTI);
        when(jwtTokenProvider.getSessionId(refreshToken)).thenReturn(SESSION_ID);
        when(jwtTokenProvider.isTokenType(refreshToken, "refresh")).thenReturn(true);

        UserDto user = new UserDto();
        user.setUserId(USER_ID);
        user.setUserStatus("ACTIVE");
        when(userMapper.findById(USER_ID)).thenReturn(user);

        when(jwtTokenProvider.generateAccessToken(USER_ID, SESSION_ID)).thenReturn("new-access-token");
        when(jwtTokenProvider.generateRefreshToken(USER_ID, SESSION_ID))
                .thenReturn(new RefreshTokenDto("freshly-generated-refresh-token", "freshly-generated-jti"));
    }

    @Test
    void 동시_재발급_레이스로_이미_회전된_jti를_받으면_그_jti로만_새_토큰을_발급하고_세션은_그대로_둔다() {
        stubIncomingRefreshToken("refresh-token");
        when(loginSessionRepository.rotateRefreshToken(eq(USER_ID), eq(SESSION_ID), eq(OLD_JTI),
                eq("freshly-generated-jti"), anyLong()))
                .thenReturn(new RotationOutcome(RotationResult.GRACE_PERIOD_REUSE, "already-rotated-jti"));
        when(jwtTokenProvider.generateRefreshToken(USER_ID, SESSION_ID, "already-rotated-jti"))
                .thenReturn(new RefreshTokenDto("grace-refresh-token", "already-rotated-jti"));

        String accessToken = service().reissue("refresh-token", response);

        assertThat(accessToken).isEqualTo("new-access-token");
        // 레이스가 아니었다면 나왔을 토큰이 아니라, 이미 회전된 jti로 다시 만든 토큰이 쿠키에 들어가야 한다.
        verify(authCookieService).setRefreshToken(response, "grace-refresh-token");
        verify(authCookieService, never()).setRefreshToken(response, "freshly-generated-refresh-token");
    }

    @Test
    void 유예_기간을_넘긴_토큰_재사용은_세션을_끊는다() {
        stubIncomingRefreshToken("refresh-token");
        when(loginSessionRepository.rotateRefreshToken(eq(USER_ID), eq(SESSION_ID), eq(OLD_JTI),
                anyString(), anyLong()))
                .thenReturn(new RotationOutcome(RotationResult.TOKEN_REUSED, null));

        assertThatThrownBy(() -> service().reissue("refresh-token", response))
                .isInstanceOf(BadCredentialsException.class);

        verify(authCookieService, never()).setRefreshToken(any(), any());
    }

    @Test
    void 정상_회전이면_새로_만든_토큰을_그대로_쿠키에_담는다() {
        stubIncomingRefreshToken("refresh-token");
        when(loginSessionRepository.rotateRefreshToken(eq(USER_ID), eq(SESSION_ID), eq(OLD_JTI),
                eq("freshly-generated-jti"), anyLong()))
                .thenReturn(new RotationOutcome(RotationResult.SUCCESS, null));

        service().reissue("refresh-token", response);

        verify(authCookieService).setRefreshToken(response, "freshly-generated-refresh-token");
    }
}
