import { beforeEach, describe, expect, it } from 'vitest';
import { rememberPath, takeReturnTo } from './returnTo';

// returnPath는 모듈 전역 상태라 테스트 간 누수되지 않도록 매번 비운다.
beforeEach(() => {
  takeReturnTo();
});

describe('rememberPath / takeReturnTo', () => {
  it('기억해 둔 적 없으면 메인으로 돌려보낸다', () => {
    expect(takeReturnTo()).toBe('/');
  });

  it('기억한 경로를 그대로 돌려주고, 한 번 꺼내면 지운다', () => {
    rememberPath('/mypage');
    expect(takeReturnTo()).toBe('/mypage');
    expect(takeReturnTo()).toBe('/');
  });

  it('로그인·회원가입·계정 찾기·계산 대기 화면은 기억하지 않는다', () => {
    rememberPath('/login');
    expect(takeReturnTo()).toBe('/');

    rememberPath('/signup');
    expect(takeReturnTo()).toBe('/');

    rememberPath('/find-account');
    expect(takeReturnTo()).toBe('/');

    rememberPath('/calculator/loading');
    expect(takeReturnTo()).toBe('/');
  });

  it('쿼리스트링이 붙은 제외 경로도 기억하지 않는다', () => {
    rememberPath('/login?redirect=/mypage');
    expect(takeReturnTo()).toBe('/');
  });

  it('제외 경로로 시작만 하고 실제로는 다른 경로면 정상적으로 기억한다', () => {
    rememberPath('/login-history');
    expect(takeReturnTo()).toBe('/login-history');
  });
});
