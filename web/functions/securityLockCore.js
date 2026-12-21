// Regras puras do bloqueio remoto do app (sem Firebase), usadas por securityLock.js.

const { randomBytes, scryptSync, timingSafeEqual } = require('crypto');

const MIN_PASSWORD_LENGTH = 6;
const MAX_PASSWORD_LENGTH = 64;

/** Tentativas erradas toleradas antes de começar a exigir espera. */
const FREE_ATTEMPTS = 5;

/** Espera em segundos a partir da 5ª tentativa errada seguida. */
const COOLDOWN_STEPS = [30, 60, 300, 900];

/** Login considerado recente para trocar a senha, liberar ou remover o bloqueio. */
const RECENT_LOGIN_SECONDS = 5 * 60;

/**
 * Para pedir o bloqueio basta um login da última hora. A sessão que fica guardada no celular
 * costuma ser bem mais antiga, então quem está com o aparelho não consegue ficar bloqueando de novo.
 */
const LOCK_REQUEST_LOGIN_SECONDS = 60 * 60;

// Custo do scrypt: ~16 MiB e algumas dezenas de ms por conferência.
const SCRYPT = { N: 16384, r: 8, p: 1, keyLength: 32 };

/** @returns {string|null} mensagem de erro, ou null quando a senha é aceitável. */
function passwordProblem(password) {
  if (typeof password !== 'string') return 'Informe a senha de segurança.';
  if (password.length < MIN_PASSWORD_LENGTH) return `A senha de segurança precisa ter ao menos ${MIN_PASSWORD_LENGTH} caracteres.`;
  if (password.length > MAX_PASSWORD_LENGTH) return `A senha de segurança pode ter no máximo ${MAX_PASSWORD_LENGTH} caracteres.`;
  return null;
}

function derive(password, salt, params) {
  return scryptSync(password.normalize('NFKC'), salt, params.keyLength, { N: params.N, r: params.r, p: params.p });
}

/** Registro gravado no servidor; a senha em si nunca é guardada. */
function hashPassword(password, salt = randomBytes(16)) {
  return {
    hash: derive(password, salt, SCRYPT).toString('base64'),
    salt: salt.toString('base64'),
    params: { ...SCRYPT }
  };
}

function verifyPassword(password, record) {
  if (typeof password !== 'string' || !record || !record.hash || !record.salt || !record.params) return false;
  // Entradas absurdas não chegam ao scrypt.
  if (password.length === 0 || password.length > MAX_PASSWORD_LENGTH * 4) return false;
  const expected = Buffer.from(record.hash, 'base64');
  let actual;
  try {
    actual = derive(password, Buffer.from(record.salt, 'base64'), { ...record.params, keyLength: expected.length });
  } catch (_) {
    return false;
  }
  return actual.length === expected.length && timingSafeEqual(actual, expected);
}

/** Espera exigida depois de `failedAttempts` erros seguidos (0 enquanto ainda há tentativas livres). */
function cooldownSeconds(failedAttempts) {
  if (!(failedAttempts >= FREE_ATTEMPTS)) return 0;
  return COOLDOWN_STEPS[Math.min(failedAttempts - FREE_ATTEMPTS, COOLDOWN_STEPS.length - 1)];
}

function remainingAttempts(failedAttempts) {
  return Math.max(0, FREE_ATTEMPTS - (failedAttempts || 0));
}

/**
 * O token prova que a senha da conta foi digitada há no máximo `maxAgeSeconds`: `auth_time` é o
 * momento do login e o provedor precisa ser e-mail e senha. Um login por outro provedor que venha
 * a ser habilitado (e vinculado à conta por quem está com o aparelho) não vale.
 */
function isRecentPasswordLogin(token, nowMs = Date.now(), maxAgeSeconds = RECENT_LOGIN_SECONDS) {
  if (!token || typeof token !== 'object') return false;
  if (!token.firebase || token.firebase.sign_in_provider !== 'password') return false;
  const authTimeSeconds = token.auth_time;
  if (typeof authTimeSeconds !== 'number' || !Number.isFinite(authTimeSeconds)) return false;
  const age = nowMs / 1000 - authTimeSeconds;
  // Tolera um pequeno adiantamento do relógio de quem emitiu o token.
  return age >= -60 && age <= maxAgeSeconds;
}

/** Tokens de push de todos os aparelhos do usuário (`fcmTokens` ∪ `fcmToken` legado). */
function collectTokens(userData) {
  const data = userData || {};
  return [...new Set([...Object.keys(data.fcmTokens || {}), ...(data.fcmToken ? [data.fcmToken] : [])])].filter(Boolean);
}

module.exports = {
  MIN_PASSWORD_LENGTH,
  MAX_PASSWORD_LENGTH,
  FREE_ATTEMPTS,
  RECENT_LOGIN_SECONDS,
  LOCK_REQUEST_LOGIN_SECONDS,
  passwordProblem,
  hashPassword,
  verifyPassword,
  cooldownSeconds,
  remainingAttempts,
  isRecentPasswordLogin,
  collectTokens
};
