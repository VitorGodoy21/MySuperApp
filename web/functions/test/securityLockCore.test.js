const test = require('node:test');
const assert = require('node:assert/strict');
const core = require('../securityLockCore');

test('password length limits', () => {
  assert.match(core.passwordProblem(undefined), /Informe/);
  assert.match(core.passwordProblem(12345678), /Informe/);
  assert.match(core.passwordProblem('12345'), /ao menos 6/);
  assert.match(core.passwordProblem('x'.repeat(65)), /no máximo 64/);
  assert.equal(core.passwordProblem('123456'), null);
  assert.equal(core.passwordProblem('x'.repeat(64)), null);
});

test('hash never contains the password and only the right password verifies', () => {
  const record = core.hashPassword('minha senha 123');
  assert.ok(!JSON.stringify(record).includes('minha senha'));
  assert.equal(Buffer.from(record.hash, 'base64').length, 32);
  assert.equal(core.verifyPassword('minha senha 123', record), true);
  assert.equal(core.verifyPassword('minha senha 124', record), false);
  assert.equal(core.verifyPassword('Minha senha 123', record), false);
  assert.equal(core.verifyPassword('', record), false);
  assert.equal(core.verifyPassword(undefined, record), false);
});

test('same password gets a different hash each time and corrupted records never verify', () => {
  const first = core.hashPassword('abcdef');
  const second = core.hashPassword('abcdef');
  assert.notEqual(first.hash, second.hash);
  assert.notEqual(first.salt, second.salt);
  assert.equal(core.verifyPassword('abcdef', { ...first, salt: second.salt }), false);
  assert.equal(core.verifyPassword('abcdef', { ...first, hash: '' }), false);
  assert.equal(core.verifyPassword('abcdef', { hash: first.hash, salt: first.salt }), false);
  assert.equal(core.verifyPassword('abcdef', { ...first, params: { N: 3, r: 8, p: 1 } }), false);
  assert.equal(core.verifyPassword('abcdef', null), false);
});

test('equivalent unicode forms of the same password match', () => {
  const record = core.hashPassword('caf\u00e9 123');
  assert.equal(core.verifyPassword('cafe\u0301 123', record), true);
});

test('wait starts at the fifth wrong attempt and grows to fifteen minutes', () => {
  assert.deepEqual([0, 1, 4].map(core.cooldownSeconds), [0, 0, 0]);
  assert.deepEqual([5, 6, 7, 8, 9, 50].map(core.cooldownSeconds), [30, 60, 300, 900, 900, 900]);
  assert.equal(core.cooldownSeconds(undefined), 0);
  assert.deepEqual([0, 1, 4, 5, 9].map(core.remainingAttempts), [5, 4, 1, 0, 0]);
});

test('only a password login from the last five minutes counts as recent', () => {
  const now = 1_800_000_000_000;
  const seconds = now / 1000;
  const token = (authTime, provider = 'password') => ({ auth_time: authTime, firebase: { sign_in_provider: provider } });
  assert.equal(core.isRecentPasswordLogin(token(seconds), now), true);
  assert.equal(core.isRecentPasswordLogin(token(seconds - 299), now), true);
  assert.equal(core.isRecentPasswordLogin(token(seconds - 301), now), false);
  assert.equal(core.isRecentPasswordLogin(token(seconds - 86_400), now), false);
  assert.equal(core.isRecentPasswordLogin(token(seconds + 30), now), true);
  assert.equal(core.isRecentPasswordLogin(token(seconds + 3_600), now), false);
  assert.equal(core.isRecentPasswordLogin(token(undefined), now), false);
  assert.equal(core.isRecentPasswordLogin(token('1800000000'), now), false);
  assert.equal(core.isRecentPasswordLogin(undefined, now), false);
});

test('a fresh login through any other provider never counts', () => {
  const now = 1_800_000_000_000;
  const seconds = now / 1000;
  for (const provider of ['google.com', 'phone', 'emailLink', 'anonymous', 'custom', undefined]) {
    assert.equal(core.isRecentPasswordLogin({ auth_time: seconds, firebase: { sign_in_provider: provider } }, now), false);
  }
  assert.equal(core.isRecentPasswordLogin({ auth_time: seconds }, now), false);
});

test('requesting a lock accepts a login from the last hour but not an old stored session', () => {
  const now = 1_800_000_000_000;
  const seconds = now / 1000;
  const token = (age) => ({ auth_time: seconds - age, firebase: { sign_in_provider: 'password' } });
  const window = core.LOCK_REQUEST_LOGIN_SECONDS;
  assert.equal(core.isRecentPasswordLogin(token(40 * 60), now, window), true);
  assert.equal(core.isRecentPasswordLogin(token(40 * 60), now), false);
  assert.equal(core.isRecentPasswordLogin(token(61 * 60), now, window), false);
  assert.equal(core.isRecentPasswordLogin(token(30 * 86_400), now, window), false);
});
test('push tokens come from the map and the legacy field without duplicates', () => {
  assert.deepEqual(core.collectTokens({ fcmTokens: { a: 1, b: 2 }, fcmToken: 'a' }), ['a', 'b']);
  assert.deepEqual(core.collectTokens({ fcmToken: 'legacy' }), ['legacy']);
  assert.deepEqual(core.collectTokens(undefined), []);
});
