import { describe, expect, it } from 'vitest';
import {
  parseWon,
  parseDeductedTaxRate,
  parseDependentCount,
  taxProfileNumbers,
  calculatePreTaxIncome,
  getMaximumActualIncome,
} from './transactionAmount';

describe('parseWon', () => {
  it('콤마 없는 숫자를 그대로 파싱한다', () => {
    expect(parseWon('12345')).toBe(12345);
  });

  it('천 단위 콤마가 바르게 찍힌 숫자를 파싱한다', () => {
    expect(parseWon('1,234,567')).toBe(1234567);
  });

  it('콤마 위치가 틀리면 거부한다', () => {
    expect(parseWon('12,34')).toBeNull();
    expect(parseWon('1,2345')).toBeNull();
  });

  it('숫자가 아니거나 음수면 거부한다', () => {
    expect(parseWon('abc')).toBeNull();
    expect(parseWon('-1000')).toBeNull();
    expect(parseWon('')).toBeNull();
    expect(parseWon(null)).toBeNull();
  });

  it('최대 한도는 통과하고 그 초과는 거부한다', () => {
    expect(parseWon('9,999,999,999,999')).toBe(9_999_999_999_999);
    expect(parseWon('10,000,000,000,000')).toBeNull();
  });
});

describe('parseDeductedTaxRate', () => {
  it('정수·소수(최대 4자리)를 파싱한다', () => {
    expect(parseDeductedTaxRate('3.3')).toBe(3.3);
    expect(parseDeductedTaxRate('99.9999')).toBe(99.9999);
    expect(parseDeductedTaxRate('0')).toBe(0);
  });

  it('소수점 5자리 이상이면 거부한다', () => {
    expect(parseDeductedTaxRate('1.23456')).toBeNull();
  });

  it('최대값을 넘으면 거부한다', () => {
    expect(parseDeductedTaxRate('100')).toBeNull();
  });

  it('음수나 숫자가 아닌 값은 거부한다', () => {
    expect(parseDeductedTaxRate('-1')).toBeNull();
    expect(parseDeductedTaxRate('abc')).toBeNull();
  });
});

describe('parseDependentCount', () => {
  it('0~100 사이의 정수를 파싱한다', () => {
    expect(parseDependentCount('0')).toBe(0);
    expect(parseDependentCount('100')).toBe(100);
  });

  it('100을 초과하면 거부한다', () => {
    expect(parseDependentCount('101')).toBeNull();
  });

  it('정수가 아니면 거부한다', () => {
    expect(parseDependentCount('1.5')).toBeNull();
    expect(parseDependentCount('-1')).toBeNull();
  });
});

describe('taxProfileNumbers', () => {
  it('미입력 항목은 0으로 채운다', () => {
    const result = taxProfileNumbers({});
    expect(result).toEqual({ dependentCount: 0, generalDonationAmount: 0, specialDonationAmount: 0 });
  });

  it('입력값을 그대로 숫자로 변환한다', () => {
    const result = taxProfileNumbers({
      dependentCount: '2',
      generalDonationAmount: '100,000',
      specialDonationAmount: '50,000',
    });
    expect(result).toEqual({ dependentCount: 2, generalDonationAmount: 100_000, specialDonationAmount: 50_000 });
  });

  it('가족 수가 범위를 벗어나면 오류를 던진다', () => {
    expect(() => taxProfileNumbers({ dependentCount: '101' })).toThrow('공제 대상 가족 수');
  });

  it('일반기부금이 잘못되면 일반기부금이라고 알려준다', () => {
    expect(() => taxProfileNumbers({ generalDonationAmount: '-1' })).toThrow('일반기부금');
  });

  it('특례기부금만 잘못되면 특례기부금이라고 알려준다', () => {
    expect(() => taxProfileNumbers({ specialDonationAmount: '-1' })).toThrow('특례기부금');
  });
});

describe('calculatePreTaxIncome', () => {
  it('공제율을 적용해 세전 금액을 역산한다', () => {
    // 100,000 = actualAmount, rate 10% -> gross = round(100000 / 0.9) = 111111
    expect(calculatePreTaxIncome(100_000, 10)).toBe(111_111);
  });

  it('공제율 0이면 실입금액과 같다', () => {
    expect(calculatePreTaxIncome(100_000, 0)).toBe(100_000);
  });

  it('null 입력은 null을 반환한다', () => {
    expect(calculatePreTaxIncome(null, 10)).toBeNull();
    expect(calculatePreTaxIncome(100_000, null)).toBeNull();
    expect(calculatePreTaxIncome(100_000, '')).toBeNull();
  });

  it('음수·100 이상 공제율·비정수 금액은 거부한다', () => {
    expect(calculatePreTaxIncome(-1, 10)).toBeNull();
    expect(calculatePreTaxIncome(100_000, 100)).toBeNull();
    expect(calculatePreTaxIncome(100_000, -1)).toBeNull();
    expect(calculatePreTaxIncome(1.5, 10)).toBeNull();
  });
});

describe('getMaximumActualIncome', () => {
  it('공제율이 없으면 최대 한도를 그대로 반환한다', () => {
    expect(getMaximumActualIncome(null)).toBe(9_999_999_999_999);
  });

  it('일반적인 공제율에서는 저장 가능한 최대 금액(MAX_WON)으로 고정된다', () => {
    // 공제율이 극단적으로 높지 않으면, 안전 정수 한도보다 저장 한도(MAX_WON)가 먼저 걸린다.
    expect(getMaximumActualIncome(10)).toBe(9_999_999_999_999);
  });

  it('공제율이 매우 높으면 세전 금액이 안전 정수 범위를 넘지 않는 선에서 최대값을 구한다', () => {
    const rate = 99.9999;
    const max = getMaximumActualIncome(rate);
    expect(max).toBeLessThan(9_999_999_999_999);
    expect(calculatePreTaxIncome(max, rate)).not.toBeNull();
  });
});
