import { describe, expect, it } from 'vitest';
import { won, man, maskId, maskEmail, signedMan, toDateLabel } from './format';

describe('won', () => {
  it('천 단위 구분자와 원 단위를 붙인다', () => {
    expect(won(1234567)).toBe('1,234,567원');
  });

  it('소수점은 반올림한다', () => {
    expect(won(1234.6)).toBe('1,235원');
  });
});

describe('man', () => {
  it('만원 단위로 반올림해 표시한다', () => {
    expect(man(12_340_000)).toBe('1,234만원');
  });

  it('음수는 부호를 앞에 붙인다', () => {
    expect(man(-12_340_000)).toBe('-1,234만원');
  });
});

describe('maskId', () => {
  it('4자 이상이면 앞 3자만 남긴다', () => {
    expect(maskId('minjun')).toBe('min***');
  });

  it('3자 이하이면 앞 1자만 남긴다', () => {
    expect(maskId('ab')).toBe('a***');
  });
});

describe('maskEmail', () => {
  it('아이디 앞 2자만 남기고 가린다', () => {
    expect(maskEmail('minjun@example.com')).toBe('mi***@example.com');
  });
});

describe('signedMan', () => {
  it('양수에는 +를 붙인다', () => {
    expect(signedMan(12_340_000)).toBe('+1,234만원');
  });

  it('음수에는 마이너스 기호를 붙인다', () => {
    expect(signedMan(-12_340_000)).toBe('−1,234만원');
  });

  it('0에는 부호를 붙이지 않는다', () => {
    expect(signedMan(0)).toBe('0만원');
  });
});

describe('toDateLabel', () => {
  it('ISO 문자열을 YYYY-MM-DD로 바꾼다', () => {
    expect(toDateLabel('2026-03-05T12:34:56Z')).toBe('2026-03-05');
  });

  it('빈 값은 빈 문자열을 반환한다', () => {
    expect(toDateLabel('')).toBe('');
    expect(toDateLabel(null)).toBe('');
  });

  it('날짜로 해석할 수 없으면 원본을 그대로 돌려준다', () => {
    expect(toDateLabel('이상한값')).toBe('이상한값');
  });
});
