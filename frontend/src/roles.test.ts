import { describe, expect, it } from 'vitest';
import { canManageFleet, canManageService, isTechnician, rolesOf } from './roles';
import { fakeJwt } from './test/jwt';

describe('rolesOf', () => {
  it('reads the roles claim of the token', () => {
    expect(rolesOf(fakeJwt(['OPERATOR']))).toEqual(['OPERATOR']);
  });

  it.each([
    null,
    '',
    'jwt-123',
    'a.not-base64!.c',
    `a.${btoa('{"sub":"x"}')}.c`,
    `a.${btoa('[1]')}.c`,
  ])('gives no roles for %s', (token) => {
    expect(rolesOf(token)).toEqual([]);
  });

  it('keeps only the string roles', () => {
    expect(rolesOf(`a.${btoa('{"roles":["ADMIN",3,null]}')}.c`)).toEqual(['ADMIN']);
  });
});

describe('canManageFleet', () => {
  it.each([
    [['OPERATOR'], true],
    [['ADMIN'], true],
    [['USER'], false],
    [['TECHNICIAN'], false],
    [[], false],
  ])('%j → %s', (roles, expected) => {
    expect(canManageFleet(roles)).toBe(expected);
  });
});

describe('isTechnician', () => {
  it.each([
    [['TECHNICIAN'], true],
    [['OPERATOR'], false],
    [['ADMIN'], false],
    [['USER'], false],
    [[], false],
  ])('%j → %s', (roles, expected) => {
    expect(isTechnician(roles)).toBe(expected);
  });
});

describe('canManageService', () => {
  it.each([
    [['CLIENT_MANAGER'], true],
    [['ADMIN'], true],
    [['OPERATOR'], false],
    [['TECHNICIAN'], false],
    [['USER'], false],
    [[], false],
  ])('%j → %s', (roles, expected) => {
    expect(canManageService(roles)).toBe(expected);
  });
});
