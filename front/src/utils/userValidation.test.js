import { describe, expect, it } from 'vitest';
import {
  getLoginIdError,
  getEmailError,
  getPasswordError,
  USER_INPUT_LIMITS,
  LOGIN_ID_MIN_LENGTH,
  PASSWORD_MIN_LENGTH,
  PASSWORD_MAX_LENGTH,
} from './userValidation';

describe('getLoginIdError', () => {
  it('빈 값은 거부한다', () => {
    expect(getLoginIdError('')).not.toBe('');
    expect(getLoginIdError('   ')).not.toBe('');
  });

  it('최소 길이 미만은 거부한다', () => {
    expect(getLoginIdError('a'.repeat(LOGIN_ID_MIN_LENGTH - 1))).not.toBe('');
  });

  it('최소~최대 길이의 영문·숫자·_ 조합은 통과한다', () => {
    expect(getLoginIdError('a'.repeat(LOGIN_ID_MIN_LENGTH))).toBe('');
    expect(getLoginIdError('a'.repeat(USER_INPUT_LIMITS.loginId))).toBe('');
    expect(getLoginIdError('user_01')).toBe('');
  });

  it('최대 길이 초과는 거부한다', () => {
    expect(getLoginIdError('a'.repeat(USER_INPUT_LIMITS.loginId + 1))).not.toBe('');
  });

  it('영문·숫자·_ 이외의 문자는 거부한다', () => {
    expect(getLoginIdError('user-01')).not.toBe('');
    expect(getLoginIdError('유저01')).not.toBe('');
  });
});

describe('getEmailError', () => {
  it('빈 값은 거부한다', () => {
    expect(getEmailError('')).not.toBe('');
  });

  it('정상 형식은 통과한다', () => {
    expect(getEmailError('user@example.com')).toBe('');
  });

  it('한글이 섞이면 거부한다', () => {
    expect(getEmailError('유저@example.com')).not.toBe('');
  });

  it('@나 도메인이 없으면 거부한다', () => {
    expect(getEmailError('userexample.com')).not.toBe('');
    expect(getEmailError('user@examplecom')).not.toBe('');
  });

  it('최대 길이를 초과하면 거부한다', () => {
    const local = 'a'.repeat(USER_INPUT_LIMITS.email);
    expect(getEmailError(`${local}@example.com`)).not.toBe('');
  });
});

describe('getPasswordError', () => {
  it('빈 값은 거부한다', () => {
    expect(getPasswordError('')).not.toBe('');
  });

  it('공백이 섞이면 거부한다', () => {
    expect(getPasswordError('abc 123!')).not.toBe('');
  });

  it('길이 범위를 벗어나면 거부한다', () => {
    expect(getPasswordError('a1!'.repeat(1))).not.toBe('');
    expect(getPasswordError('a1!'.repeat(10))).not.toBe('');
  });

  it('영문·숫자·특수문자를 모두 포함한 길이 범위 내 비밀번호는 통과한다', () => {
    const password = 'a'.repeat(PASSWORD_MIN_LENGTH - 2) + '1!';
    expect(password.length).toBeGreaterThanOrEqual(PASSWORD_MIN_LENGTH);
    expect(password.length).toBeLessThanOrEqual(PASSWORD_MAX_LENGTH);
    expect(getPasswordError(password)).toBe('');
  });

  it('영문·숫자·특수문자 중 하나라도 빠지면 거부한다', () => {
    expect(getPasswordError('abcdefgh')).not.toBe('');
    expect(getPasswordError('12345678')).not.toBe('');
    expect(getPasswordError('abcd1234')).not.toBe('');
  });
});
