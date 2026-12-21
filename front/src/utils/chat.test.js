import { describe, expect, it } from 'vitest';
import { isBusinessHours, formatClockTime, formatDateTime, formatWaiting } from './chat';

describe('isBusinessHours', () => {
  it('평일 영업시간 안이면 true다', () => {
    // 2026-03-02는 월요일
    expect(isBusinessHours(new Date('2026-03-02T10:00:00'))).toBe(true);
  });

  it('평일이어도 영업시간 밖이면 false다', () => {
    expect(isBusinessHours(new Date('2026-03-02T08:59:00'))).toBe(false);
    expect(isBusinessHours(new Date('2026-03-02T18:00:00'))).toBe(false);
  });

  it('주말이면 false다', () => {
    // 2026-03-01은 일요일
    expect(isBusinessHours(new Date('2026-03-01T10:00:00'))).toBe(false);
  });
});

describe('formatClockTime', () => {
  it('시:분을 2자리로 맞춰 표시한다', () => {
    expect(formatClockTime(new Date('2026-03-02T09:05:00'))).toBe('09:05');
  });
});

describe('formatDateTime', () => {
  it('월-일 시:분으로 표시한다', () => {
    expect(formatDateTime(new Date('2026-03-02T09:05:00'))).toBe('03-02 09:05');
  });
});

describe('formatWaiting', () => {
  const now = new Date('2026-03-02T12:00:00').getTime();

  it('1분 미만이면 방금으로 표시한다', () => {
    expect(formatWaiting(now - 30_000, now)).toBe('방금');
  });

  it('1~59분이면 분 단위로 표시한다', () => {
    expect(formatWaiting(now - 5 * 60_000, now)).toBe('5분');
  });

  it('1시간~24시간 미만이면 시간 단위로 표시한다', () => {
    expect(formatWaiting(now - 3 * 60 * 60_000, now)).toBe('3시간');
  });

  it('24시간 이상이면 일 단위로 표시한다', () => {
    expect(formatWaiting(now - 2 * 24 * 60 * 60_000, now)).toBe('2일');
  });

  it('ISO 문자열로도 같은 결과를 낸다', () => {
    const since = new Date(now - 5 * 60_000).toISOString();
    expect(formatWaiting(since, now)).toBe('5분');
  });
});
