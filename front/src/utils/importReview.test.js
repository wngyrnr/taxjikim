import { describe, expect, it } from 'vitest';
import { getImportCategories, getInitialReviewValues, validateReviewValues } from './importReview';
import { INCOME_CATEGORIES, EXPENSE_CATEGORIES } from '../data/options';

describe('getImportCategories', () => {
  it('수입/지출에 맞는 카테고리 목록을 돌려준다', () => {
    expect(getImportCategories('in')).toBe(INCOME_CATEGORIES);
    expect(getImportCategories('out')).toBe(EXPENSE_CATEGORIES);
  });

  it('수입·지출이 아니면 빈 목록을 돌려준다', () => {
    expect(getImportCategories('')).toEqual([]);
  });
});

describe('getInitialReviewValues', () => {
  it('확정된 카테고리는 그대로 선택해 둔다', () => {
    const category = EXPENSE_CATEGORIES[0];
    const row = { kind: 'out', cat: category, date: '2026-03-02', memo: '점심', amt: 10_000, reasons: [] };
    expect(getInitialReviewValues(row)).toEqual({
      kind: 'out',
      cat: category,
      date: '2026-03-02',
      memo: '점심',
      amt: '10000',
    });
  });

  it('카테고리가 불확실하다는 사유가 있으면 미리 선택해 두지 않는다', () => {
    const category = EXPENSE_CATEGORIES[0];
    const row = { kind: 'out', cat: category, date: '2026-03-02', memo: '점심', amt: 10_000, reasons: ['카테고리 확인 필요'] };
    expect(getInitialReviewValues(row).cat).toBe('');
  });

  it('알 수 없는 카테고리 값은 선택해 두지 않는다', () => {
    const row = { kind: 'out', cat: '알수없음', date: '', memo: '', amt: 0, reasons: [] };
    expect(getInitialReviewValues(row).cat).toBe('');
  });

  it('내용이 기본 문구("내용 없음")면 빈 값으로 보여준다', () => {
    const row = { kind: '', cat: '', date: '', memo: '(내용 없음)', amt: 0, reasons: [] };
    expect(getInitialReviewValues(row).memo).toBe('');
  });
});

describe('validateReviewValues', () => {
  const valid = {
    kind: 'in',
    date: '2026-03-02',
    cat: INCOME_CATEGORIES[0],
    memo: '유튜브 광고 수익',
    amt: '10,000',
  };

  it('모든 값이 올바르면 통과한다', () => {
    expect(validateReviewValues(valid)).toBe('');
  });

  it('수입/지출을 선택하지 않으면 거부한다', () => {
    expect(validateReviewValues({ ...valid, kind: '' })).not.toBe('');
  });

  it('날짜 형식이 아니면 거부한다', () => {
    expect(validateReviewValues({ ...valid, date: '2026/03/02' })).not.toBe('');
  });

  it('실제로 존재하지 않는 날짜(2월 30일 등)는 거부한다', () => {
    expect(validateReviewValues({ ...valid, date: '2026-02-30' })).not.toBe('');
  });

  it('카테고리가 그 구분의 목록에 없으면 거부한다', () => {
    expect(validateReviewValues({ ...valid, cat: EXPENSE_CATEGORIES[0] })).not.toBe('');
  });

  it('내용이 비어 있으면 거부한다', () => {
    expect(validateReviewValues({ ...valid, memo: '   ' })).not.toBe('');
  });

  it('금액이 양의 정수 형식이 아니면 거부한다', () => {
    expect(validateReviewValues({ ...valid, amt: '-1000' })).not.toBe('');
    expect(validateReviewValues({ ...valid, amt: '10.5' })).not.toBe('');
    expect(validateReviewValues({ ...valid, amt: '0' })).not.toBe('');
    expect(validateReviewValues({ ...valid, amt: '12,34' })).not.toBe('');
  });
});
