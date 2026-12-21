// Local manual das leituras de um QR (regras em qrcodes/{qrId}/location_overrides/{key}).
// Funções puras; a mesma chave é calculada no app (ScanLocation.approxKey).

const KEY_ALL = 'all';
const KEY_NONE = 'none';
const MAX_PLACE_LENGTH = 80;

/** Ponto aproximado da leitura: latitude e longitude arredondadas a 2 casas (cerca de 1 km). */
function approxKey(latitude, longitude) {
  if (typeof latitude !== 'number' || typeof longitude !== 'number' || Number.isNaN(latitude) || Number.isNaN(longitude)) {
    return KEY_NONE;
  }
  // `+ 0` evita "-0" na chave; Math.round arredonda .5 para cima, como o roundToLong do Kotlin.
  return `p_${Math.round(latitude * 100) + 0}_${Math.round(longitude * 100) + 0}`;
}

/** Chaves das regras que podem atingir a leitura, na ordem de prioridade. */
function candidateKeys(log) {
  return [approxKey(log && log.latitude, log && log.longitude), KEY_ALL];
}

/** Regra que vale para a leitura: a do ponto aproximado dela vence a do QR inteiro. */
function pickOverride(log, overridesByKey) {
  for (const key of candidateKeys(log)) {
    const override = overridesByKey && overridesByKey[key];
    if (override && typeof override.latitude === 'number' && typeof override.longitude === 'number') return override;
  }
  return null;
}

/** Texto do lugar para o aviso de acesso: o endereço manual quando existe, senão cidade e país do IP. */
function placeLabel(log, override) {
  const safeLog = log || {};
  if (override) {
    const address = typeof override.address === 'string' ? override.address.trim() : '';
    if (address) return address.length > MAX_PLACE_LENGTH ? `${address.slice(0, MAX_PLACE_LENGTH - 1)}…` : address;
    const manual = [override.city, override.country].filter((part) => typeof part === 'string' && part.trim()).join(', ');
    if (manual) return manual;
  }
  return [safeLog.city, safeLog.country].filter(Boolean).join(', ');
}

module.exports = { KEY_ALL, KEY_NONE, approxKey, candidateKeys, pickOverride, placeLabel };
