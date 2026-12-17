package com.kh.back.common.security;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * validateToken()은 "키는 알아도 서명은 모르는" 위조 토큰까지 포함해 모든 잘못된 토큰에 대해
 * 예외 없이 false만 돌려줘야 한다(Spring Security 필터 체인까지 뚫고 올라가면 안 된다).
 *
 * JWT 헤더는 서명 대상이 아니라 그대로 base64url로만 인코딩되므로, 누구나 alg를 원하는 값으로
 * 바꿔 보낼 수 있다. 서버에 설정된 키가 그 alg가 요구하는 최소 길이보다 짧으면
 * io.jsonwebtoken.security.WeakKeyException이 난다 — 이건 jjwt의
 * io.jsonwebtoken.security.SecurityException 계열이지, java.lang.SecurityException이 아니다.
 */
class JwtTokenProviderTest {

    // HS256(32바이트)은 만족하지만 HS384(48바이트)·HS512(64바이트)는 만족하지 못하는 길이로 고른다.
    // (이 프로젝트의 실제 운영 jwt.secret은 69바이트라 이 시나리오에 걸리지 않지만, 코드 자체의
    // catch 절이 틀린 예외 타입을 잡고 있다는 사실은 키 길이와 무관하게 참이다.)
    private static final String SHORT_SECRET = "a".repeat(40);

    private JwtTokenProvider provider() {
        return new JwtTokenProvider(SHORT_SECRET, 1_800_000L, 1_209_600_000L);
    }

    private String forgeTokenWithAlg(String alg) throws Exception {
        String header = "{\"alg\":\"" + alg + "\",\"typ\":\"JWT\"}";
        String payload = "{\"sub\":\"1\",\"exp\":9999999999}";
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String signingInput = encoder.encodeToString(header.getBytes(StandardCharsets.UTF_8))
                + "." + encoder.encodeToString(payload.getBytes(StandardCharsets.UTF_8));

        // 서명값 자체는 몰라도 된다 — 키 길이 검사가 서명 검증보다 먼저 일어나므로 아무 바이트나 된다.
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SHORT_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] arbitrarySignature = mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));

        return signingInput + "." + encoder.encodeToString(arbitrarySignature);
    }

    @Test
    void 헤더의_alg를_위조해도_예외_없이_false를_반환한다() throws Exception {
        String forged = forgeTokenWithAlg("HS512");

        assertThatCode(() -> assertThat(provider().validateToken(forged)).isFalse())
                .doesNotThrowAnyException();
    }

    @Test
    void 정상_토큰은_그대로_검증된다() {
        JwtTokenProvider provider = provider();
        String token = provider.generateAccessToken(1L, "session-1");

        assertThat(provider.validateToken(token)).isTrue();
    }
}
