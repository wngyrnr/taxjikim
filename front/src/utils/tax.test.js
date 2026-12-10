import { describe, expect, it } from 'vitest';
import { calcSimple, calcTax, findBracket, buildMonthly } from './tax';
import { YEAR, BASIC_DEDUCTION, STANDARD_CREDIT, LOCAL_TAX_RATE, WITHHOLDING_RATE } from '../data/taxConstants';

describe('findBracket', () => {
  it('구간 경계값까지는 낮은 세율을 적용한다', () => {
    const result = findBracket(14_000_000);

    expect(result.rate).toBe(0.06);
    expect(result.tax).toBe(840_000);
  });

  it('구간 경계값을 넘으면 다음 세율·누진공제를 적용한다', () => {
    const result = findBracket(14_000_001);

    expect(result.rate).toBe(0.15);
    expect(result.tax).toBeCloseTo(840_000.15);
  });

  it('과세표준이 음수이면 오류를 던진다', () => {
    expect(() => findBracket(-1)).toThrow('과세표준이 올바르지 않습니다.');
  });
});

describe('calcTax', () => {
  const rows = [
    { amt: 50_000_000, kind: 'in', year: YEAR },
    { amt: 10_000_000, kind: 'out', year: YEAR },
  ];

  it('수입·지출·공제를 반영해 세액을 계산한다 (원천징수 없음)', () => {
    const result = calcTax(rows, false);

    expect(result.income).toBe(50_000_000);
    expect(result.expense).toBe(10_000_000);
    expect(result.biz).toBe(40_000_000);
    expect(result.deduction).toBe(BASIC_DEDUCTION);
    expect(result.taxable).toBe(38_500_000);
    expect(result.tax).toBe(4_515_000);
    expect(result.credit).toBe(STANDARD_CREDIT);
    expect(result.withheld).toBe(0);
    expect(result.net).toBe(4_445_000);
    expect(result.local).toBeCloseTo(444_500);
    expect(result.total).toBeCloseTo(4_889_500);
  });

  it('원천징수를 자동 적용하면 차감세액과 지방세가 함께 줄어든다', () => {
    const result = calcTax(rows, true);

    expect(result.withheld).toBe(50_000_000 * WITHHOLDING_RATE);
    expect(result.net).toBeCloseTo(2_945_000);
    expect(result.localWithheld).toBeCloseTo(1_500_000 * LOCAL_TAX_RATE);
    expect(result.total).toBeCloseTo(3_239_500);
  });

  it('제외 처리된 거래는 계산에서 빠진다', () => {
    const rowsWithExcluded = [...rows, { amt: 1_000_000_000, kind: 'in', year: YEAR, excluded: true }];
    const result = calcTax(rowsWithExcluded, false);

    expect(result.income).toBe(50_000_000);
  });

  it('현재 연도가 아닌 귀속 연도를 요청하면 오류를 던진다', () => {
    expect(() => calcTax(rows, false, { taxYear: YEAR - 1 })).toThrow(
      `${YEAR - 1}년 세액 계산 기준은 아직 제공하지 않습니다. 자료 저장·조회는 가능합니다.`
    );
  });
});

describe('calcSimple', () => {
  it('단순경비율로 비교 세액을 계산한다', () => {
    const rows = [{ amt: 50_000_000, kind: 'in', year: YEAR }];
    const result = calcSimple(rows, false);

    expect(result.tax).toBe(1_207_500);
    expect(result.net).toBe(1_137_500);
    expect(result.total).toBeCloseTo(1_251_250);
  });
});

describe('buildMonthly', () => {
  it('입력 없는 이후 달은 최근 자료의 평균으로 예측한다', () => {
    const rows = Array.from({ length: 9 }, (_, index) => ({
      amt: 100,
      kind: 'in',
      month: `${YEAR}-${String(index + 1).padStart(2, '0')}`,
    }));

    const { inc } = buildMonthly(rows, YEAR);

    expect(inc.slice(0, 9)).toEqual(Array(9).fill(100));
    expect(inc.slice(9)).toEqual([100, 100, 100]);
  });
});
