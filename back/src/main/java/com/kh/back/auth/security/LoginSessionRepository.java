package com.kh.back.auth.security;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class LoginSessionRepository {
    public enum RotationResult {
        SUCCESS,
        // 바로 직전에 다른 요청이 이미 회전시킨 jti로 들어온, 정상적인 동시 요청 레이스.
        // (예: access token이 막 만료된 순간 REST 요청과 채팅 WebSocket 핸드셰이크가 동시에 재발급을 시도하는 경우)
        GRACE_PERIOD_REUSE,
        SESSION_ENDED,
        TOKEN_REUSED
    }

    // 결과 코드와, GRACE_PERIOD_REUSE일 때 재사용할 현재 jti를 함께 담는다.
    public record RotationOutcome(RotationResult result, String currentJti) {
    }

    private final StringRedisTemplate redisTemplate;
    // 회원 고유 번호로 로그인 세션을 구분한다. 로그인 아이디와 혼용하지 않는다.
    private static final String PREFIX = "LOGIN:user-id:";
    // 막 회전되어 나간 jti를 "레이스였을 수 있다"고 봐주는 유예 시간. 실제 토큰 탈취 재사용은 이보다 훨씬 늦게
    // 들어오므로, 몇 초 수준의 유예로도 보안 목적(재사용 감지)은 그대로 유지된다.
    private static final long GRACE_PERIOD_MILLIS = 5000L;
    private static final DefaultRedisScript<String> LOGIN_SCRIPT = new DefaultRedisScript<>("""
            local previousSid = redis.call('HGET', KEYS[1], 'sid')
            redis.call('DEL', KEYS[1])
            redis.call('HSET', KEYS[1], 'sid', ARGV[1], 'jti', ARGV[2])
            redis.call('PEXPIRE', KEYS[1], ARGV[3])
            return previousSid
            """, String.class);
    // 반환: {코드, jti} 쌍. 두 번째 자리는 코드가 1(SUCCESS)·-1(SESSION_ENDED)·0(TOKEN_REUSED)이면 빈 문자열이고,
    // 2(GRACE_PERIOD_REUSE)일 때만 재사용할 현재 jti가 들어간다. Lua 테이블 안의 nil/false는 응답을 끊어버리므로
    // 빈 문자열로 대신한다.
    private static final DefaultRedisScript<List> ROTATE_SCRIPT = new DefaultRedisScript<>("""
            local sid = redis.call('HGET', KEYS[1], 'sid')
            if not sid or sid ~= ARGV[1] then return {-1, ''} end
            local jti = redis.call('HGET', KEYS[1], 'jti')
            if not jti or jti == '' then
                redis.call('DEL', KEYS[1])
                return {0, ''}
            end
            if jti == ARGV[2] then
                redis.call('HSET', KEYS[1], 'jti', ARGV[3], 'prevJti', jti, 'rotatedAt', ARGV[5])
                redis.call('PEXPIRE', KEYS[1], ARGV[4])
                return {1, ''}
            end
            local prevJti = redis.call('HGET', KEYS[1], 'prevJti')
            local rotatedAtRaw = redis.call('HGET', KEYS[1], 'rotatedAt')
            if prevJti and prevJti == ARGV[2] and rotatedAtRaw and rotatedAtRaw ~= ''
                    and (tonumber(ARGV[5]) - tonumber(rotatedAtRaw)) <= tonumber(ARGV[6]) then
                return {2, jti}
            end
            redis.call('DEL', KEYS[1])
            return {0, ''}
            """, List.class);
    private static final DefaultRedisScript<Long> LOGOUT_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'sid') ~= ARGV[1] then return 0 end
            return redis.call('DEL', KEYS[1])
            """, Long.class);

    // 리턴값은 덮어쓰기 전에 저장돼 있던 sid. 최초 로그인 등 이전 세션이 없었으면 null.
    public String replaceCurrentSession(Long userId, String sessionId, String jti, long timeoutMillis) {
        requirePositiveTimeout(timeoutMillis);
        return redisTemplate.execute(LOGIN_SCRIPT, List.of(PREFIX + userId),
                sessionId, jti == null ? "" : jti, Long.toString(timeoutMillis));
    }
    public boolean isCurrentSession(Long userId, String sessionId) {
        return sessionId != null && sessionId.equals(redisTemplate.opsForHash().get(PREFIX + userId, "sid"));
    }
    public RotationOutcome rotateRefreshToken(Long userId, String sessionId, String currentJti,
                                   String newJti, long timeoutMillis) {
        requirePositiveTimeout(timeoutMillis);
        List<Object> result = redisTemplate.execute(ROTATE_SCRIPT, List.of(PREFIX + userId),
                sessionId, currentJti, newJti, Long.toString(timeoutMillis),
                Long.toString(System.currentTimeMillis()), Long.toString(GRACE_PERIOD_MILLIS));
        if (result == null || result.size() != 2) throw new IllegalStateException("Redis 세션 확인에 실패했습니다.");
        long code = ((Number) result.get(0)).longValue();
        String jti = String.valueOf(result.get(1));
        // Lua의 숫자 결과는 저장소 내부에서만 해석합니다.
        return switch ((int) code) {
            case 1 -> new RotationOutcome(RotationResult.SUCCESS, null);
            case 2 -> new RotationOutcome(RotationResult.GRACE_PERIOD_REUSE, jti);
            case -1 -> new RotationOutcome(RotationResult.SESSION_ENDED, null);
            case 0 -> new RotationOutcome(RotationResult.TOKEN_REUSED, null);
            default -> throw new IllegalStateException("알 수 없는 Redis 토큰 교체 결과입니다.");
        };
    }
    public void endSessionIfCurrent(Long userId, String sessionId) {
        if (sessionId != null) redisTemplate.execute(LOGOUT_SCRIPT, List.of(PREFIX + userId), sessionId);
    }
    // 회원 탈퇴 등 계정 전체의 로그인 종료에 사용합니다.
    public void revokeCurrentSession(Long userId) { redisTemplate.delete(PREFIX + userId); }
    private void requirePositiveTimeout(long timeoutMillis) {
        if (timeoutMillis <= 0) throw new IllegalArgumentException("만료 시간은 양수여야 합니다.");
    }
}
