import { describe, expect, it } from 'vitest';
import { getTransactionCashAmount, getTaxInputSummary } from './taxInputSummary';

describe('getTransactionCashAmount', () => {
  it('실제 입금액이 있으면 그대로 쓴다', () => {
    expect(getTransactionCashAmount({ actualAmount: '100,000', amt: '999,999' })).toBe(100_000);
  });

  it('실제 입금액이 없고 세전 금액 기준이면 null을 반환한다(세전 금액을 실제 입금액으로 대체하지 않는다)', () => {
    expect(getTransactionCashAmount({ actualAmount: null, amountBasis: 'GROSS', amt: '100,000' })).toBeNull();
  });

  it('실제 입금액이 없고 세전 금액 기준이 아니면 amt를 쓴다', () => {
    expect(getTransactionCashAmount({ actualAmount: null, amountBasis: 'ACTUAL', amt: '100,000' })).toBe(100_000);
  });
});

describe('getTaxInputSummary', () => {
  it('수입·지출을 각각 합산한다', () => {
    const rows = [
      { kind: 'in', amt: '100,000', cat: '프리랜서 용역비' },
      { kind: 'out', amt: '30,000', cat: '장비·소프트웨어' },
    ];
    const summary = getTaxInputSummary(rows);
    expect(summary.income).toBe(100_000);
    expect(summary.expense).toBe(30_000);
    expect(summary.unknown).toBe(0);
    expect(summary.missingAmountCount).toBe(0);
  });

  it('금액을 확인할 수 없는 행은 합계에서 빼고 개수만 센다', () => {
    const rows = [{ kind: 'in', amt: null, cat: '프리랜서 용역비' }];
    const summary = getTaxInputSummary(rows);
    expect(summary.income).toBe(0);
    expect(summary.missingAmountCount).toBe(1);
  });

  it('수입·지출로 분류되지 않으면 unknown으로 합산한다', () => {
    const rows = [{ kind: '', amt: '10,000', cat: '' }];
    const summary = getTaxInputSummary(rows);
    expect(summary.unknown).toBe(10_000);
    expect(summary.income).toBe(0);
    expect(summary.expense).toBe(0);
  });

  it('카테고리가 없거나 미분류 표시면 unclassified에도 더한다', () => {
    const rows = [
      { kind: 'in', amt: '10,000', cat: '' },
      { kind: 'in', amt: '20,000', cat: '미분류' },
      { kind: 'in', amt: '30,000', cat: '프리랜서 용역비' },
    ];
    const summary = getTaxInputSummary(rows);
    expect(summary.unclassified).toBe(30_000);
    expect(summary.income).toBe(60_000);
  });
});
