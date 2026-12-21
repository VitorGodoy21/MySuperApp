// ─── Bloqueio remoto do app ──────────────────────────────────────────────────
//
// O dono cadastra uma senha de segurança no portal e, de lá, pede o bloqueio. O app passa a
// mostrar só a tela de senha até `securityLockVerify` aceitar a senha ou o portal liberar.
//
//   security_locks/{uid}          só o servidor: hash da senha, tentativas e espera.
//   users/{uid}/security/lock     o dono lê, ninguém grava pelo cliente: hasPassword, locked.
//
// O estado não fica em users/{uid} porque esse documento é gravável pelo próprio app.
// Trocar a senha, liberar e remover exigem login recente por e-mail e senha (`auth_time` de até
// 5 minutos): a sessão que fica guardada no aparelho não basta, é preciso digitar a senha da
// conta de novo. Pedir o bloqueio aceita um login de até 1 hora.

const { onCall, HttpsError } = require('firebase-functions/v2/https');
const logger = require('firebase-functions/logger');
const admin = require('firebase-admin');
const { createHash } = require('crypto');
const core = require('./securityLockCore');

const REGION = 'us-central1';
const OPTIONS = { region: REGION, timeoutSeconds: 20 };
const SECRETS_COLLECTION = 'security_locks';
const PUSH_TYPE = 'security_lock';

// Limites por conta e por minuto (a conferência da senha tem controle próprio). São contadores
// separados: quem só consegue pedir bloqueios nunca gasta a cota de quem libera, troca ou remove.
const MANAGE_RATE_LIMIT = { scope: 'security_lock_manage', max: 10, windowMs: 60 * 1000 };
const REQUEST_RATE_LIMIT = { scope: 'security_lock_request', max: 5, windowMs: 60 * 1000 };

const secretRef = (db, uid) => db.collection(SECRETS_COLLECTION).doc(uid);
const statusRef = (db, uid) => db.collection('users').doc(uid).collection('security').doc('lock');

function requireUid(request) {
  const uid = request.auth && request.auth.uid;
  if (!uid) throw new HttpsError('unauthenticated', 'Entre na sua conta.');
  return uid;
}

function requireRecentLogin(request, maxAgeSeconds = core.RECENT_LOGIN_SECONDS) {
  const token = request.auth && request.auth.token;
  if (!core.isRecentPasswordLogin(token, Date.now(), maxAgeSeconds)) {
    throw new HttpsError('permission-denied', 'Confirme a senha da sua conta para continuar.', { code: 'RECENT_LOGIN_REQUIRED' });
  }
}

/** Sempre chamado depois de `requireRecentLogin`: só quem provou a senha da conta gasta a cota. */
async function consumeLimit(db, uid, limit) {
  const key = createHash('sha256').update(`${limit.scope}:${uid}`).digest('hex');
  const ref = db.collection('_rate_limits').doc(key);
  const now = Date.now();
  const allowed = await db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists || now - snap.data().windowStart >= limit.windowMs) {
      tx.set(ref, { count: 1, windowStart: now });
      return true;
    }
    if (snap.data().count >= limit.max) return false;
    tx.update(ref, { count: snap.data().count + 1 });
    return true;
  });
  if (!allowed) throw new HttpsError('resource-exhausted', 'Muitas tentativas. Aguarde um minuto.');
}

/** Avisa os aparelhos da conta; o app também acompanha o documento de estado em tempo real. */
async function pushLock(db, uid) {
  const userDoc = await db.collection('users').doc(uid).get();
  const tokens = core.collectTokens(userDoc.data());
  if (tokens.length === 0) return 0;
  const response = await admin.messaging().sendEachForMulticast({
    tokens,
    data: { type: PUSH_TYPE },
    android: { priority: 'high' }
  });
  return response.successCount;
}

/** Portal: cadastra ou troca a senha de segurança. Um bloqueio em andamento continua valendo. */
exports.securityLockSetPassword = onCall(OPTIONS, async (request) => {
  const uid = requireUid(request);
  requireRecentLogin(request);
  const password = request.data && request.data.password;
  const problem = core.passwordProblem(password);
  if (problem) throw new HttpsError('invalid-argument', problem);

  const db = admin.firestore();
  await consumeLimit(db, uid, MANAGE_RATE_LIMIT);
  const batch = db.batch();
  batch.set(secretRef(db, uid), {
    ...core.hashPassword(password),
    failedAttempts: 0,
    cooldownUntil: 0,
    updatedAt: admin.firestore.FieldValue.serverTimestamp()
  });
  batch.set(statusRef(db, uid), {
    hasPassword: true,
    passwordUpdatedAt: admin.firestore.FieldValue.serverTimestamp()
  }, { merge: true });
  await batch.commit();
  logger.info('Security lock password set', { uid });
  return { ok: true };
});

/** Portal: bloqueia o app em todos os aparelhos da conta. Exige login feito na última hora. */
exports.securityLockRequest = onCall(OPTIONS, async (request) => {
  const uid = requireUid(request);
  requireRecentLogin(request, core.LOCK_REQUEST_LOGIN_SECONDS);
  const db = admin.firestore();
  await consumeLimit(db, uid, REQUEST_RATE_LIMIT);
  const secret = await secretRef(db, uid).get();
  if (!secret.exists) {
    throw new HttpsError('failed-precondition', 'Cadastre uma senha de segurança antes de bloquear.', { code: 'NO_PASSWORD' });
  }
  await statusRef(db, uid).set({
    hasPassword: true,
    locked: true,
    requestedAt: admin.firestore.FieldValue.serverTimestamp()
  }, { merge: true });

  let devices = 0;
  try {
    devices = await pushLock(db, uid);
  } catch (error) {
    // O bloqueio já vale; sem o push o app trava ao abrir ou ao reconectar.
    logger.warn('Security lock push failed', { uid, message: error.message });
  }
  logger.info('Security lock requested', { uid, devices });
  return { ok: true, devices };
});

/** App: confere a senha digitada na tela de bloqueio. Nunca informa nada além de certo ou errado. */
exports.securityLockVerify = onCall(OPTIONS, async (request) => {
  const uid = requireUid(request);
  const password = request.data && request.data.password;
  if (typeof password !== 'string' || password.length === 0) {
    throw new HttpsError('invalid-argument', 'Informe a senha de segurança.');
  }

  const db = admin.firestore();
  const secret = secretRef(db, uid);
  const status = statusRef(db, uid);

  // A tentativa é contada antes de conferir: pedidos em paralelo não ganham palpites extras.
  const attempt = await db.runTransaction(async (tx) => {
    const [secretSnap, statusSnap] = await Promise.all([tx.get(secret), tx.get(status)]);
    if (!statusSnap.exists || statusSnap.data().locked !== true) return { unlocked: true };
    if (!secretSnap.exists) return { missing: true };
    const data = secretSnap.data();
    const now = Date.now();
    if ((data.cooldownUntil || 0) > now) {
      return { retryAfterSeconds: Math.ceil((data.cooldownUntil - now) / 1000) };
    }
    const failedAttempts = (data.failedAttempts || 0) + 1;
    const cooldown = core.cooldownSeconds(failedAttempts);
    tx.update(secret, { failedAttempts, cooldownUntil: cooldown > 0 ? now + cooldown * 1000 : 0 });
    return { record: data, failedAttempts, cooldown };
  });

  if (attempt.unlocked) return { ok: true };
  if (attempt.missing) {
    // Bloqueado sem senha cadastrada não tem como ser aberto pelo app; só o portal libera.
    logger.error('Security lock without password', { uid });
    return { ok: false, code: 'NO_PASSWORD' };
  }
  if (attempt.retryAfterSeconds) {
    return { ok: false, code: 'TOO_MANY_ATTEMPTS', retryAfterSeconds: attempt.retryAfterSeconds };
  }

  if (core.verifyPassword(password, attempt.record)) {
    const batch = db.batch();
    batch.update(secret, { failedAttempts: 0, cooldownUntil: 0 });
    batch.set(status, { locked: false, unlockedAt: admin.firestore.FieldValue.serverTimestamp() }, { merge: true });
    await batch.commit();
    logger.info('Security lock opened in the app', { uid });
    return { ok: true };
  }

  logger.warn('Security lock wrong password', { uid, failedAttempts: attempt.failedAttempts });
  return {
    ok: false,
    code: attempt.cooldown > 0 ? 'TOO_MANY_ATTEMPTS' : 'WRONG_PASSWORD',
    remainingAttempts: core.remainingAttempts(attempt.failedAttempts),
    retryAfterSeconds: attempt.cooldown
  };
});

/** Portal: libera o bloqueio sem a senha de segurança (exige a senha da conta). */
exports.securityLockRelease = onCall(OPTIONS, async (request) => {
  const uid = requireUid(request);
  requireRecentLogin(request);
  const db = admin.firestore();
  await consumeLimit(db, uid, MANAGE_RATE_LIMIT);
  const secret = await secretRef(db, uid).get();
  const batch = db.batch();
  if (secret.exists) batch.update(secretRef(db, uid), { failedAttempts: 0, cooldownUntil: 0 });
  batch.set(statusRef(db, uid), {
    locked: false,
    unlockedAt: admin.firestore.FieldValue.serverTimestamp()
  }, { merge: true });
  await batch.commit();
  logger.info('Security lock released from the portal', { uid });
  return { ok: true };
});

/** Portal: remove a senha de segurança e qualquer bloqueio em andamento. */
exports.securityLockRemovePassword = onCall(OPTIONS, async (request) => {
  const uid = requireUid(request);
  requireRecentLogin(request);
  const db = admin.firestore();
  await consumeLimit(db, uid, MANAGE_RATE_LIMIT);
  const batch = db.batch();
  batch.delete(secretRef(db, uid));
  batch.set(statusRef(db, uid), {
    hasPassword: false,
    locked: false,
    unlockedAt: admin.firestore.FieldValue.serverTimestamp()
  }, { merge: true });
  await batch.commit();
  logger.info('Security lock password removed', { uid });
  return { ok: true };
});
