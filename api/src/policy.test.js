import test from 'node:test';
import assert from 'node:assert/strict';
import { validatePolicy } from './policy.js';

const valid = { dailyLimitMinutes: 120, quietStart: '22:00', quietEnd: '07:00', blockedPackages: ['com.example.app'] };

test('accepts a valid daily limit and overnight quiet hours', () => {
  assert.equal(validatePolicy(valid).ok, true);
});

test('accepts disabled quiet hours when both values are null', () => {
  assert.equal(validatePolicy({ dailyLimitMinutes: 0, quietStart: null, quietEnd: null }).ok, true);
});

test('rejects daily limits outside 0..1440 and non-integers', () => {
  for (const dailyLimitMinutes of [-1, 1441, 1.5, '120']) {
    assert.equal(validatePolicy({ ...valid, dailyLimitMinutes }).ok, false);
  }
});

test('rejects malformed, incomplete, or identical quiet hours', () => {
  for (const pair of [['22:00', null], ['24:00', '07:00'], ['9:00', '07:00'], ['12:60', '13:00'], ['22:00', '22:00']]) {
    assert.equal(validatePolicy({ ...valid, quietStart: pair[0], quietEnd: pair[1] }).ok, false);
  }
});

test('rejects malformed blocked package lists', () => {
  for (const blockedPackages of [
    'com.example.app',
    [''],
    [' com.example.app'],
    ['x'.repeat(201)],
    ['.com.example'],
    ['com.example.'],
    ['com..example.app'],
    ['com.example.app/Activity'],
    ['com.example.app', 'com.example.app'],
    Array(101).fill('com.example.app')
  ]) {
    assert.equal(validatePolicy({ ...valid, blockedPackages }).ok, false);
  }
});

test('accepts valid Android application IDs with underscore identifiers', () => {
  assert.equal(validatePolicy({ ...valid, blockedPackages: ['com.example_app.reader_2'] }).ok, true);
});

test('does not silently accept an array as a policy object', () => {
  assert.equal(validatePolicy([]).ok, false);
});
