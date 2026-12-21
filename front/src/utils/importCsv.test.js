import { describe, expect, it } from 'vitest';
import { classifyRows, parseCsv } from './importCsv';
import { INCOME_CATEGORIES, EXPENSE_CATEGORIES } from '../data/options';

describe('classifyRows', () => {
  it('날짜·구분·금액·카테고리가 모두 확실하면 confident로 분류한다', () => {
    const { confident, ambiguous } = classifyRows([
      { date: '2026-03-02', kind: '수입', cat: INCOME_CATEGORIES[0], memo: '수익', amt: '10,000' },
    ]);
    expect(ambiguous).toHaveLength(0);
    expect(confident).toEqual([
      { kind: 'in', m: 3, date: '2026-03-02', cat: INCOME_CATEGORIES[0], memo: '수익', amt: 10_000 },
    ]);
  });

  it('연도 생략(MM-DD) 날짜도 올해 연도를 붙여 인식한다', () => {
    const { confident } = classifyRows([
      { date: '3-2', kind: '지출', cat: EXPENSE_CATEGORIES[0], memo: '지출', amt: '5000' },
    ]);
    expect(confident[0].date).toMatch(/^\d{4}-03-02$/);
  });

  it('실제로 존재하지 않는 날짜(13월 등)는 확인 필요로 분류한다', () => {
    const { ambiguous } = classifyRows([
      { date: '2026-13-01', kind: '수입', cat: INCOME_CATEGORIES[0], memo: '메모', amt: '1000' },
    ]);
    expect(ambiguous).toHaveLength(1);
    expect(ambiguous[0].reasons).toContain('날짜 확인 필요');
  });

  it('구분을 알 수 없으면 확인 필요로 분류한다', () => {
    const { ambiguous } = classifyRows([
      { date: '2026-03-02', kind: '모름', cat: '', memo: '메모', amt: '1000' },
    ]);
    expect(ambiguous[0].reasons).toContain('구분(수입/지출) 확인 필요');
  });

  it('금액이 0이거나 없으면 확인 필요로 분류한다', () => {
    const { ambiguous } = classifyRows([
      { date: '2026-03-02', kind: '수입', cat: INCOME_CATEGORIES[0], memo: '메모', amt: '0원' },
    ]);
    expect(ambiguous[0].reasons).toContain('금액 확인 필요');
  });

  it('알 수 없는 카테고리 값이면 그 값을 모르는 값이라고 알려준다', () => {
    const { ambiguous } = classifyRows([
      { date: '2026-03-02', kind: '수입', cat: '없는카테고리', memo: '메모', amt: '1000' },
    ]);
    expect(ambiguous[0].reasons).toContain('카테고리 확인 필요 (알 수 없는 값)');
  });

  it('카테고리가 비어 있으면 내용의 키워드로 추정한다(추정값도 ambiguous로 남긴다)', () => {
    const { ambiguous } = classifyRows([
      { date: '2026-03-02', kind: '지출', cat: '', memo: '노트북 구매', amt: '1000' },
    ]);
    expect(ambiguous[0].cat).toBe('장비·소프트웨어');
    expect(ambiguous[0].reasons).toContain('카테고리 확인 필요');
  });

  it('내용이 비어 있으면 "(내용 없음)"으로 채운다', () => {
    const { confident } = classifyRows([
      { date: '2026-03-02', kind: '수입', cat: INCOME_CATEGORIES[0], memo: '', amt: '1000' },
    ]);
    expect(confident[0].memo).toBe('(내용 없음)');
  });
});

describe('parseCsv', () => {
  it('헤더를 보고 필요한 열만 골라 읽는다', () => {
    const csv = ['날짜,구분,카테고리,내용,금액', `2026-03-02,수입,${INCOME_CATEGORIES[0]},광고 수익,"10,000"`].join('\n');
    const { confident } = parseCsv(csv);
    expect(confident).toEqual([
      { kind: 'in', m: 3, date: '2026-03-02', cat: INCOME_CATEGORIES[0], memo: '광고 수익', amt: 10_000 },
    ]);
  });

  it('빈 CSV는 빈 결과를 돌려준다', () => {
    expect(parseCsv('')).toEqual({ confident: [], ambiguous: [] });
    expect(parseCsv('   \n  \n')).toEqual({ confident: [], ambiguous: [] });
  });

  it('내용에 콤마가 있어도 따옴표로 감쌌으면 하나의 값으로 읽는다', () => {
    const csv = ['날짜,구분,카테고리,내용,금액', `2026-03-02,지출,${EXPENSE_CATEGORIES[0]},"점심, 저녁 식대",15000`].join('\n');
    const { confident } = parseCsv(csv);
    expect(confident[0].memo).toBe('점심, 저녁 식대');
    expect(confident[0].amt).toBe(15_000);
  });

  it('따옴표로 감싼 값 안의 이스케이프된 큰따옴표("")를 하나의 큰따옴표로 되돌린다', () => {
    const csv = ['날짜,구분,카테고리,내용,금액', `2026-03-02,지출,${EXPENSE_CATEGORIES[0]},"""특가"" 구매",1000`].join('\n');
    const { confident } = parseCsv(csv);
    expect(confident[0].memo).toBe('"특가" 구매');
  });

  it('헤더에 없는 열은 무시한다', () => {
    const csv = ['메모,날짜,구분,카테고리,금액', `무시될값,2026-03-02,지출,${EXPENSE_CATEGORIES[0]},1000`].join('\n');
    const { confident } = parseCsv(csv);
    // '메모' 헤더는 매핑 테이블에 없고('내용'·'적요'만 매핑) 그 열은 무시되므로 내용 없음으로 채워진다.
    expect(confident[0].memo).toBe('(내용 없음)');
  });
});
