const test = require('node:test');
const assert = require('node:assert/strict');
const location = require('../scanLocation');

test('approximate key matches the one computed by the app', () => {
  assert.equal(location.approxKey(-23.5475, -46.6361), 'p_-2355_-4664');
  assert.equal(location.approxKey(-23.5489, -46.6388), 'p_-2355_-4664');
  assert.equal(location.approxKey(-22.9068, -43.1729), 'p_-2291_-4317');
  assert.equal(location.approxKey(0.001, -0.004), 'p_0_0');
  assert.equal(location.approxKey(0.005, -0.006), 'p_1_-1');
  assert.equal(location.approxKey(null, null), 'none');
  assert.equal(location.approxKey(NaN, 1), 'none');
  assert.equal(location.approxKey('-23.5', -46.6), 'none');
});

test('the rule for the scan point wins over the fixed place, and broken rules are ignored', () => {
  const log = { latitude: -23.5475, longitude: -46.6361, city: 'São Paulo', country: 'Brazil' };
  const point = { latitude: -23.56, longitude: -46.65, address: 'Quiosque' };
  const fixed = { latitude: -23.6, longitude: -46.7, address: 'Loja' };
  assert.deepEqual(location.candidateKeys(log), ['p_-2355_-4664', 'all']);
  assert.equal(location.pickOverride(log, { 'p_-2355_-4664': point, all: fixed }), point);
  assert.equal(location.pickOverride(log, { all: fixed }), fixed);
  assert.equal(location.pickOverride({ latitude: null, longitude: null }, { none: point }), point);
  assert.equal(location.pickOverride(log, { 'p_-2291_-4317': point }), null);
  assert.equal(location.pickOverride(log, { 'p_-2355_-4664': { address: 'sem posição' }, all: fixed }), fixed);
  assert.equal(location.pickOverride(log, undefined), null);
});

test('notification place uses the manual address, then the manual city, then the IP city', () => {
  const log = { city: 'São Paulo', country: 'Brazil' };
  assert.equal(location.placeLabel(log, null), 'São Paulo, Brazil');
  assert.equal(location.placeLabel(log, { address: ' Av. Paulista, 1000 ' }), 'Av. Paulista, 1000');
  assert.equal(location.placeLabel(log, { address: '', city: 'Campinas', country: 'Brasil' }), 'Campinas, Brasil');
  assert.equal(location.placeLabel(log, { address: '  ' }), 'São Paulo, Brazil');
  assert.equal(location.placeLabel({}, null), '');
  assert.equal(location.placeLabel(undefined, undefined), '');
  const long = location.placeLabel(log, { address: 'x'.repeat(200) });
  assert.equal(long.length, 80);
  assert.ok(long.endsWith('…'));
});
