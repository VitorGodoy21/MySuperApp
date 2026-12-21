const { onRequest, onCall, HttpsError } = require('firebase-functions/v2/https');
const { onDocumentCreated } = require('firebase-functions/v2/firestore');
const { onSchedule } = require('firebase-functions/v2/scheduler');
const { defineSecret } = require('firebase-functions/params');
const logger = require('firebase-functions/logger');
const admin = require('firebase-admin');
const { createHash } = require('crypto');

admin.initializeApp();
const messaging = admin.messaging();

// Smart Tag SPOTIFY (OAuth, biblioteca e disparo /api/play-spotify)
const spotify = require('./spotify');
exports.spotifyAuthStart = spotify.spotifyAuthStart;
exports.spotifyAuthCallback = spotify.spotifyAuthCallback;
exports.spotifyDisconnect = spotify.spotifyDisconnect;
exports.spotifyMyPlaylists = spotify.spotifyMyPlaylists;
exports.spotifySearch = spotify.spotifySearch;
exports.spotifyDevices = spotify.spotifyDevices;
exports.playSpotify = spotify.playSpotify;

// Bloqueio remoto do app por senha de segurança (pedido pelo portal)
const securityLock = require('./securityLock');
exports.securityLockSetPassword = securityLock.securityLockSetPassword;
exports.securityLockRequest = securityLock.securityLockRequest;
exports.securityLockVerify = securityLock.securityLockVerify;
exports.securityLockRelease = securityLock.securityLockRelease;
exports.securityLockRemovePassword = securityLock.securityLockRemovePassword;


function getClientIp(req) {
  const forwardedFor = req.headers['x-forwarded-for'];
  if (forwardedFor && typeof forwardedFor === 'string') {
    const firstIp = forwardedFor.split(',')[0].trim();
    if (firstIp) return firstIp;
  }

  if (req.ip) return req.ip;
  if (req.socket && req.socket.remoteAddress) return req.socket.remoteAddress;

  return null;
}

function normalizePayload(req) {
  const body = req.body;

  if (body && typeof body === 'object') {
    return body;
  }

  if (typeof body === 'string') {
    try {
      return JSON.parse(body);
    } catch (error) {
      logger.warn('Invalid JSON string payload', error);
    }
  }

  // Fallback for text/plain (sendBeacon) — Express não parseia este content-type
  if (req.rawBody) {
    try {
      return JSON.parse(req.rawBody.toString());
    } catch (error) {
      logger.warn('Invalid raw body payload', error);
    }
  }

  return {};
}

async function resolveGeoByIp(ipAddress, key) {
  if (!ipAddress) {
    return {
      city: null,
      region: null,
      country: null,
      latitude: null,
      longitude: null,
      method: 'IPAPI_UNAVAILABLE'
    };
  }

  const fields = 'status,message,country,city,regionName,lat,lon';
  const url = key
    ? `https://pro.ip-api.com/json/${encodeURIComponent(ipAddress)}?key=${key}&fields=${fields}`
    : `http://ip-api.com/json/${encodeURIComponent(ipAddress)}?fields=${fields}`;

  try {
    const response = await fetch(url, { signal: AbortSignal.timeout(5000) });

    if (!response.ok) {
      throw new Error(`ip-api.com returned ${response.status}`);
    }

    const data = await response.json();

    if (data.status !== 'success') {
      throw new Error(`ip-api.com: ${data.message || data.status}`);
    }

    return {
      city: data.city || null,
      region: data.regionName || null,
      country: data.country || null,
      latitude: typeof data.lat === 'number' ? data.lat : null,
      longitude: typeof data.lon === 'number' ? data.lon : null,
      method: key ? 'IPAPI_PRO' : 'IPAPI_FREE'
    };
  } catch (error) {
    logger.error('ip-api.com lookup failed', error);
    return {
      city: null,
      region: null,
      country: null,
      latitude: null,
      longitude: null,
      method: 'IPAPI_ERROR'
    };
  }
}

exports.logQrScan = onRequest(
  {
    region: 'us-central1',
    timeoutSeconds: 10,
    invoker: 'public'
  },
  async (req, res) => {
    res.set('Access-Control-Allow-Origin', '*');
    res.set('Access-Control-Allow-Methods', 'POST, OPTIONS');
    res.set('Access-Control-Allow-Headers', 'Content-Type');

    if (req.method === 'OPTIONS') {
      res.status(204).send('');
      return;
    }

    if (req.method !== 'POST') {
      res.status(405).json({ error: 'Method not allowed' });
      return;
    }

    const payload = normalizePayload(req);
    const qrCodeId = payload.qrCodeId;

    if (!qrCodeId || typeof qrCodeId !== 'string') {
      res.status(400).json({ error: 'qrCodeId is required' });
      return;
    }

    const ipAddress = getClientIp(req);
    const geo = await resolveGeoByIp(ipAddress, null);

    const scanId = typeof payload.scanId === 'string' ? payload.scanId : null;
    const sessionId = typeof payload.sessionId === 'string' ? payload.sessionId : null;
    const source = payload.source === 'nfc' ? 'nfc' : 'qr';

    const accessLog = {
      scanId,
      sessionId,
      qrCodeId,
      timestamp: admin.firestore.FieldValue.serverTimestamp(),
      loggedAt: payload.loggedAt || null,
      pageUrl: payload.pageUrl || null,
      pagePath: payload.pagePath || null,
      referrer: payload.referrer || null,
      userAgent: payload.userAgent || req.headers['user-agent'] || null,
      language: payload.language || null,
      platform: payload.platform || null,
      screenWidth: payload.screenWidth || null,
      screenHeight: payload.screenHeight || null,
      timeZone: payload.timeZone || null,
      utmSource: payload.utmSource || null,
      utmMedium: payload.utmMedium || null,
      utmCampaign: payload.utmCampaign || null,
      source,
      city: geo.city,
      region: geo.region,
      country: geo.country,
      latitude: geo.latitude,
      longitude: geo.longitude,
      method: geo.method,
      status: 'completed'
    };

    try {
      const logsRef = admin
        .firestore()
        .collection('qrcodes')
        .doc(qrCodeId)
        .collection('access_logs');

      if (scanId) {
        await logsRef.doc(scanId).set(
          {
            ...accessLog,
            ipAddress: admin.firestore.FieldValue.delete()
          },
          { merge: true }
        );
      } else {
        await logsRef.add(accessLog);
      }

      res.status(200).json({ ok: true });
    } catch (error) {
      logger.error('Failed to save qr access log', error);
      res.status(500).json({ error: 'Failed to persist log' });
    }
  }
);

// ─── addMuralComment ──────────────────────────────────────────────────────────

const MURAL_RL_MAX = 5;
const MURAL_RL_WINDOW_MS = 10 * 60 * 1000; // 10 minutes
const ALLOWED_ORIGIN = 'https://baila.space';

function sanitizeField(value, maxLen) {
  if (typeof value !== 'string') return '';
  // Remove C0/C1 control characters except tab (\t), newline (\n) and carriage return (\r)
  return value.replace(/[\x00-\x08\x0B\x0C\x0E-\x1F\x7F-\x9F]/g, '').slice(0, maxLen);
}

exports.addMuralComment = onRequest(
  {
    region: 'us-central1',
    timeoutSeconds: 15,
    invoker: 'public'
  },
  async (req, res) => {
    const origin = req.headers['origin'];
    if (origin === ALLOWED_ORIGIN) {
      res.set('Access-Control-Allow-Origin', ALLOWED_ORIGIN);
    }
    res.set('Vary', 'Origin');
    res.set('Access-Control-Allow-Methods', 'POST, OPTIONS');
    res.set('Access-Control-Allow-Headers', 'Content-Type');

    if (req.method === 'OPTIONS') {
      res.status(204).send('');
      return;
    }

    if (req.method !== 'POST') {
      res.status(405).json({ error: 'Method not allowed' });
      return;
    }

    // ── Parse body ──────────────────────────────────────────────────────────
    let body = req.body;
    if (typeof body === 'string') {
      try { body = JSON.parse(body); } catch { body = {}; }
    } else if (!body || typeof body !== 'object') {
      body = {};
    }

    // ── Validate inputs ─────────────────────────────────────────────────────
    const rawQrCodeId = body.qrCodeId;
    const rawText = body.text;
    const rawAuthor = body.author;

    if (!rawQrCodeId || typeof rawQrCodeId !== 'string' || rawQrCodeId.length > 128) {
      res.status(400).json({ error: 'qrCodeId inválido.' });
      return;
    }

    const text = sanitizeField(typeof rawText === 'string' ? rawText.trim() : '', 500);
    if (!text) {
      res.status(400).json({ error: 'O comentário não pode estar vazio.' });
      return;
    }

    const author = sanitizeField(typeof rawAuthor === 'string' ? rawAuthor.trim() : '', 60);

    // ── Verify QR code exists and is type MURAL ──────────────────────────────
    const db = admin.firestore();
    let qrDoc;
    try {
      qrDoc = await db.collection('qrcodes').doc(rawQrCodeId).get();
    } catch (error) {
      logger.error('Failed to fetch qrcode doc', error);
      res.status(500).json({ error: 'Erro interno.' });
      return;
    }

    if (!qrDoc.exists || qrDoc.data().type !== 'MURAL') {
      res.status(404).json({ error: 'Mural não encontrado.' });
      return;
    }

    // ── Rate limiting by IP ──────────────────────────────────────────────────
    const ipAddress = getClientIp(req);
    if (ipAddress) {
      const ipHash = createHash('sha256').update(`${ipAddress}:mural`).digest('hex');
      const rlRef = db.collection('_rate_limits').doc(ipHash);
      try {
        const now = Date.now();
        const allowed = await db.runTransaction(async (tx) => {
          const rlDoc = await tx.get(rlRef);
          if (!rlDoc.exists) {
            tx.set(rlRef, { count: 1, windowStart: now });
            return true;
          }
          const { count, windowStart } = rlDoc.data();
          if (now - windowStart >= MURAL_RL_WINDOW_MS) {
            tx.set(rlRef, { count: 1, windowStart: now });
            return true;
          }
          if (count >= MURAL_RL_MAX) {
            return false;
          }
          tx.update(rlRef, { count: count + 1 });
          return true;
        });

        if (!allowed) {
          res.status(429).json({ error: 'Muitos comentários. Aguarde alguns minutos.' });
          return;
        }
      } catch (error) {
        // Fail-open: do not block the user if rate limit check itself fails
        logger.error('Rate limit check failed, allowing request', error);
      }
    }

    // ── Write comment via Admin SDK (bypasses Firestore Security Rules) ──────
    // Highlighted flag: set server-side only via App Check — never trusted from req.body
    let highlighted = false;
    const appCheckToken = req.headers['x-firebase-appcheck'];
    if (appCheckToken && typeof appCheckToken === 'string') {
      try {
        await admin.appCheck().verifyToken(appCheckToken);
        highlighted = true;
      } catch (error) {
        // Invalid or expired token — treat as regular (non-highlighted) comment
        logger.warn('App Check token invalid, comment will not be highlighted', { error: error.message });
      }
    }

    try {
      await db.collection('qrcodes').doc(rawQrCodeId).collection('comments').add({
        text,
        author,
        highlighted,
        timestamp: admin.firestore.FieldValue.serverTimestamp()
      });
      res.status(201).json({ ok: true });
    } catch (error) {
      logger.error('Failed to save mural comment', error);
      res.status(500).json({ error: 'Erro ao salvar comentário.' });
    }
  }
);

// ─── FCM Notifications ───────────────────────────────────────────────────────

const scanLocation = require('./scanLocation');

const NOTIFICATION_TYPE_ACCESS = 'access';
const NOTIFICATION_TYPE_MURAL_COMMENT = 'mural_comment';
const NOTIFICATION_TYPE_FINANCIAL_REPORT = 'financial_report';

/**
 * Envia um push para todos os dispositivos de `userId` (`fcmTokens` ∪ `fcmToken` legado),
 * removendo tokens inválidos. Retorna false quando o usuário não tem token.
 */
async function sendToUser({ userId, title, body, data }) {
  const db = admin.firestore();
  const userRef = db.collection('users').doc(userId);
  const userDoc = await userRef.get();
  const userData = userDoc.data() || {};
  // Multi-dispositivo: `fcmTokens` (mapa token -> updatedAt) + `fcmToken` legado.
  const tokens = [...new Set([
    ...Object.keys(userData.fcmTokens || {}),
    ...(userData.fcmToken ? [userData.fcmToken] : [])
  ])].filter(Boolean);

  if (tokens.length === 0) {
    logger.warn('User without fcmTokens', { userId });
    return false;
  }

  const response = await messaging.sendEachForMulticast({
    tokens,
    notification: { title, body },
    data
  });

  const invalidTokens = [];
  response.responses.forEach((res, index) => {
    if (res.success) return;
    const code = res.error && res.error.code;
    logger.warn('FCM send failed', { userId, code });
    if (
      code === 'messaging/registration-token-not-registered' ||
      code === 'messaging/invalid-registration-token' ||
      code === 'messaging/invalid-argument'
    ) {
      invalidTokens.push(tokens[index]);
    }
  });

  if (invalidTokens.length > 0) {
    const batchUpdate = [];
    for (const token of invalidTokens) {
      batchUpdate.push(new admin.firestore.FieldPath('fcmTokens', token), admin.firestore.FieldValue.delete());
    }
    if (invalidTokens.includes(userData.fcmToken)) {
      batchUpdate.push(new admin.firestore.FieldPath('fcmToken'), admin.firestore.FieldValue.delete());
    }
    try {
      await userRef.update(...batchUpdate);
      logger.info('Pruned invalid FCM tokens', { userId, count: invalidTokens.length });
    } catch (err) {
      logger.warn('Failed to prune invalid FCM tokens', { userId, message: err.message });
    }
  }
  return true;
}

async function sendToQrOwner({ qrCodeId, title, body, type, data }) {
  const db = admin.firestore();

  const qrDoc = await db.collection('qrcodes').doc(qrCodeId).get();
  if (!qrDoc.exists) {
    logger.warn('QRCode not found', { qrCodeId });
    return;
  }

  const ownerUserId = (qrDoc.data() || {}).userId;
  if (!ownerUserId) {
    logger.warn('QRCode without userId', { qrCodeId });
    return;
  }

  await sendToUser({ userId: ownerUserId, title, body, data: { type, qrCodeId, ...data } });
}

exports.notifyQrCodeAccess = onDocumentCreated(
  {
    document: 'qrcodes/{qrCodeId}/access_logs/{logId}',
    region: 'us-central1',
    timeoutSeconds: 30,
    minInstances: 1,
    maxInstances: 10
  },
  async (event) => {
    const qrCodeId = event.params.qrCodeId;
    const log = event.data?.data() || {};

    // Se o dono definiu um local manual para estas leituras, o aviso cita esse endereço.
    let override = null;
    try {
      const overrides = admin.firestore().collection('qrcodes').doc(qrCodeId).collection('location_overrides');
      const keys = scanLocation.candidateKeys(log);
      const snapshots = await admin.firestore().getAll(...keys.map((key) => overrides.doc(key)));
      const byKey = {};
      snapshots.forEach((snapshot) => { if (snapshot.exists) byKey[snapshot.id] = snapshot.data(); });
      override = scanLocation.pickOverride(log, byKey);
    } catch (error) {
      logger.warn('Location override lookup failed', { qrCodeId, message: error.message });
    }

    const place = scanLocation.placeLabel(log, override);
    const suffix = place ? ` (${place})` : '';
    const source = log.source === 'nfc' ? 'nfc' : 'qr';
    const originLabel = source === 'nfc' ? 'via NFC' : 'via QR Code';

    await sendToQrOwner({
      qrCodeId,
      title: 'Registro de acesso',
      body: `Acesso ${originLabel} seu${suffix}`,
      type: NOTIFICATION_TYPE_ACCESS,
      data: { source }
    });
  }
);

exports.notifyMuralComment = onDocumentCreated(
  {
    document: 'qrcodes/{qrCodeId}/comments/{commentId}',
    region: 'us-central1',
    timeoutSeconds: 30,
    minInstances: 1,
    maxInstances: 10
  },
  async (event) => {
    const qrCodeId = event.params.qrCodeId;
    const comment = event.data?.data() || {};

    const author = comment.author || 'Anônimo';
    const text = comment.text || '';

    await sendToQrOwner({
      qrCodeId,
      title: `Mural: ${author}`,
      body: `${text}`,
      type: NOTIFICATION_TYPE_MURAL_COMMENT
    });
  }
);

// ─── Relatório financeiro mensal ─────────────────────────────────────────────
//
// Gerado no backend (Admin SDK) e gravado em `users/{uid}/financial_reports/{yyyy-MM}`;
// as regras só permitem leitura pelo próprio dono e nenhuma escrita do cliente. O push não
// carrega valores — apenas `type` + `reportMonth` para o deep link no app.

const financialReport = require('./financialReport');
const { buildNarrative } = require('./financialNarrative');

const MONTH_NAMES_PT = ['janeiro', 'fevereiro', 'março', 'abril', 'maio', 'junho', 'julho', 'agosto', 'setembro', 'outubro', 'novembro', 'dezembro'];

function monthLabelPt(month) {
  const [year, m] = month.split('-').map(Number);
  return `${MONTH_NAMES_PT[m - 1]} de ${year}`;
}

async function loadFinancialData(db, uid) {
  const col = async (name) => (await db.collection(name).where('userId', '==', uid).get())
    .docs.map((doc) => ({ id: doc.id, ...doc.data() }));
  const [transactions, cards, categories] = await Promise.all([
    col('transactions'), col('cards'), col('transactions_category')
  ]);
  return { transactions, cards, categories };
}

/**
 * Gera e grava o relatório de `month` para `uid`. Retorna null quando o usuário não tem
 * nenhuma transação (nada é gravado).
 */
async function generateReportFor(db, uid, month, { partial, trigger }) {
  const data = await loadFinancialData(db, uid);
  if (data.transactions.length === 0) return null;
  const report = financialReport.buildReport({ ...data, month, partial });
  // `set` sem merge: um texto de IA anterior fica obsoleto quando os números mudam.
  await db.collection('users').doc(uid).collection('financial_reports').doc(month).set({
    ...report,
    narrative: buildNarrative(report),
    trigger,
    generatedAt: admin.firestore.FieldValue.serverTimestamp()
  });
  return report;
}

exports.generateMonthlyFinancialReports = onSchedule(
  {
    schedule: '0 6 1 * *',
    timeZone: 'America/Sao_Paulo',
    region: 'us-central1',
    timeoutSeconds: 540,
    memory: '512MiB'
  },
  async () => {
    const db = admin.firestore();
    const month = financialReport.addMonths(financialReport.currentMonth(), -1);
    const users = await db.collection('users').select().get();
    let generated = 0, skipped = 0, failed = 0;

    for (const userDoc of users.docs) {
      const uid = userDoc.id;
      try {
        const report = await generateReportFor(db, uid, month, { partial: false, trigger: 'scheduled' });
        if (!report) { skipped += 1; continue; }
        generated += 1;
        await sendToUser({
          userId: uid,
          title: 'Relatório financeiro pronto',
          body: `Seu resumo de ${monthLabelPt(month)} já está disponível.`,
          data: { type: NOTIFICATION_TYPE_FINANCIAL_REPORT, reportMonth: month }
        });
      } catch (error) {
        failed += 1;
        logger.error('Monthly financial report failed', { uid, month, message: error.message });
      }
    }
    logger.info('Monthly financial reports done', { month, generated, skipped, failed });
  }
);

const REPORT_RATE_LIMIT = { max: 3, windowMs: 60 * 1000 };
const REPORT_AI_RATE_LIMIT = { max: 2, windowMs: 60 * 60 * 1000 };

async function consumeReportRateLimit(db, uid, scope = 'financial_report', limit = REPORT_RATE_LIMIT) {
  const key = createHash('sha256').update(`${scope}:${uid}`).digest('hex');
  const ref = db.collection('_rate_limits').doc(key);
  const now = Date.now();
  return db.runTransaction(async (tx) => {
    const snap = await tx.get(ref);
    if (!snap.exists || now - snap.data().windowStart >= limit.windowMs) {
      tx.set(ref, { count: 1, windowStart: now });
      return true;
    }
    if (snap.data().count >= limit.max) return false;
    tx.update(ref, { count: snap.data().count + 1 });
    return true;
  });
}

/** Callable do app: gera/regera o relatório de `{month}` (default: mês atual, parcial). */
exports.generateFinancialReport = onCall(
  { region: 'us-central1', timeoutSeconds: 60, memory: '512MiB' },
  async (request) => {
    const uid = request.auth && request.auth.uid;
    if (!uid) throw new HttpsError('unauthenticated', 'Entre na sua conta.');

    const db = admin.firestore();
    const current = financialReport.currentMonth();
    const month = request.data && request.data.month != null ? request.data.month : current;
    if (!financialReport.isMonthKey(month)) throw new HttpsError('invalid-argument', 'Mês inválido (use yyyy-MM).');
    if (month > current) throw new HttpsError('invalid-argument', 'Não é possível gerar relatório de um mês futuro.');

    if (!(await consumeReportRateLimit(db, uid))) {
      throw new HttpsError('resource-exhausted', 'Aguarde um instante antes de gerar outro relatório.');
    }

    const report = await generateReportFor(db, uid, month, { partial: month === current, trigger: 'manual' });
    if (!report) throw new HttpsError('failed-precondition', 'Nenhuma transação encontrada para gerar o relatório.');
    logger.info('Financial report generated on demand', { uid, month });
    return { ok: true, month, partial: report.partial };
  }
);

// ─── Análise com IA (opcional, sob demanda) ──────────────────────────────────
// Ver inancialAi.js (Gemini via Vertex AI no próprio projeto, sem API key de terceiros).

const financialAi = require('./financialAi');

/** Callable do app: gera a análise com IA do relatório já existente de `{month}`. */
exports.generateFinancialReportAi = onCall(
  { region: 'us-central1', timeoutSeconds: 120, memory: '512MiB' },
  async (request) => {
    const uid = request.auth && request.auth.uid;
    if (!uid) throw new HttpsError('unauthenticated', 'Entre na sua conta.');

    const month = request.data && request.data.month;
    if (!financialReport.isMonthKey(month)) throw new HttpsError('invalid-argument', 'Mês inválido (use yyyy-MM).');

    const db = admin.firestore();
    const ref = db.collection('users').doc(uid).collection('financial_reports').doc(month);
    const snap = await ref.get();
    if (!snap.exists) throw new HttpsError('failed-precondition', 'Gere o relatório do mês antes de pedir a análise.');

    if (!(await consumeReportRateLimit(db, uid, 'financial_report_ai', REPORT_AI_RATE_LIMIT))) {
      throw new HttpsError('resource-exhausted', 'Limite de análises por hora atingido. Tente novamente mais tarde.');
    }

    let aiNarrative;
    try {
      aiNarrative = await financialAi.generateAiNarrative(snap.data(), { project: process.env.GCLOUD_PROJECT || admin.app().options.projectId });
    } catch (error) {
      logger.error('AI narrative failed', { uid, month, message: error.message, status: error.status });
      throw new HttpsError('unavailable', 'A análise com IA não está disponível agora. O relatório padrão continua válido.');
    }

    await ref.set({
      aiNarrative,
      aiModel: financialAi.AI_MODEL,
      aiGeneratedAt: admin.firestore.FieldValue.serverTimestamp()
    }, { merge: true });
    logger.info('AI narrative generated', { uid, month, chars: aiNarrative.length });
    return { ok: true, month };
  }
);
