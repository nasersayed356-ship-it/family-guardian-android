import test from 'node:test';
import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
import {createHash,randomUUID} from 'node:crypto';
import {once} from 'node:events';
import net from 'node:net';
import pg from 'pg';

const enabled = process.env.RUN_INTEGRATION_TESTS === 'true' && Boolean(process.env.DATABASE_URL);
test('PostgreSQL API lifecycle: registration, pairing, ownership, reports, revocation and re-pairing', { skip: !enabled, timeout: 120_000 }, async () => {
  const {Pool} = pg;
  const db = new Pool({connectionString: process.env.DATABASE_URL, ssl: process.env.DATABASE_SSL === 'true' ? {rejectUnauthorized:true} : undefined});
  const probe = net.createServer();
  await new Promise((resolve, reject) => probe.listen(0, '127.0.0.1', err => err ? reject(err) : resolve()));
  const port = probe.address().port;
  await new Promise(resolve => probe.close(resolve));

  const child = spawn(process.execPath, ['src/server.js'], {
    cwd: new URL('../', import.meta.url),
    env: {...process.env, PORT:String(port), JWT_SECRET:process.env.JWT_SECRET || 'integration-test-secret-at-least-32-bytes'},
    stdio: ['ignore','pipe','pipe']
  });
  let childOutput = '';
  child.stdout.on('data', chunk => { childOutput += chunk.toString(); });
  child.stderr.on('data', chunk => { childOutput += chunk.toString(); });
  const base = `http://127.0.0.1:${port}`;
  const request = async (path, {method='GET', token, deviceKey, body} = {}) => {
    const response = await fetch(base + path, {
      method,
      headers: {
        ...(body === undefined ? {} : {'content-type':'application/json'}),
        ...(token ? {authorization:`Bearer ${token}`} : {}),
        ...(deviceKey ? {'x-device-key':deviceKey} : {})
      },
      ...(body === undefined ? {} : {body:JSON.stringify(body)})
    });
    let data = {};
    try { data = await response.json(); } catch {}
    return {status:response.status, data};
  };

  try {
    let healthy = false;
    for (let attempt=0; attempt<60; attempt++) {
      if (child.exitCode !== null) throw new Error(`API exited early: ${childOutput}`);
      try {
        const response = await fetch(base + '/health');
        if (response.ok) { healthy = true; break; }
      } catch {}
      await new Promise(resolve => setTimeout(resolve, 250));
    }
    assert.equal(healthy, true, `API did not become healthy. Output: ${childOutput}`);

    const suffix = randomUUID();
    const email = `integration-${suffix}@example.test`;
    const password = 'Strong-Integration-Pass-2026!';
    const registered = await request('/auth/register', {method:'POST', body:{email,password}});
    assert.equal(registered.status, 201, JSON.stringify(registered.data));
    assert.ok(registered.data.accessToken);
    const familyId = registered.data.family.id;
    const ownerToken = registered.data.accessToken;

    const duplicate = await request('/auth/register', {method:'POST', body:{email,password}});
    assert.equal(duplicate.status, 409);

    const login = await request('/auth/login', {method:'POST', body:{email,password}});
    assert.equal(login.status, 200);
    assert.ok(login.data.accessToken);
    const families = await request('/me/families', {token:ownerToken});
    assert.equal(families.status, 200);
    assert.equal(families.data.families.length, 1);

    const expired = await request(`/families/${familyId}/pairing-tokens`, {method:'POST',token:ownerToken});
    assert.equal(expired.status, 201);
    await db.query('UPDATE pairing_tokens SET expires_at=now()-interval \'1 minute\' WHERE token_hash=$1', [createHash('sha256').update(expired.data.pairingCode).digest('hex')]);
    const expiredPair = await request('/devices/pair', {method:'POST',body:{pairingCode:expired.data.pairingCode,deviceName:'Expired device',platform:'android',deviceKey:'a'.repeat(64)}});
    assert.equal(expiredPair.status, 400);

    const concurrentToken = await request(`/families/${familyId}/pairing-tokens`, {method:'POST',token:ownerToken});
    assert.equal(concurrentToken.status, 201);
    const deviceKey = 'b'.repeat(64);
    const pairBody = {pairingCode:concurrentToken.data.pairingCode,deviceName:'Child Android',platform:'android',deviceKey};
    const concurrentPairs = await Promise.all([
      request('/devices/pair',{method:'POST',body:pairBody}),
      request('/devices/pair',{method:'POST',body:{...pairBody,deviceKey:'c'.repeat(64)}})
    ]);
    assert.deepEqual(concurrentPairs.map(x=>x.status).sort((a,b)=>a-b), [201,400]);
    const paired = concurrentPairs.find(x=>x.status===201).data;
    const deviceId = paired.device.id;

    assert.equal((await request('/devices/heartbeat',{method:'POST',deviceKey})).status,200);
    const policy = await request('/families/'+familyId+'/devices/'+deviceId+'/policy',{method:'PUT',token:ownerToken,body:{dailyLimitMinutes:90,quietStart:'22:00',quietEnd:'07:00',blockedPackages:['com.example.game']}});
    assert.equal(policy.status,200);
    assert.equal(policy.data.policy.daily_limit_minutes,90);
    const reportDate = new Date().toISOString().slice(0,10);
    const report = await request('/devices/usage-report',{method:'POST',deviceKey,body:{reportDate,totalMinutes:42}});
    assert.equal(report.status,200);
    for (const invalid of [
      {reportDate:'2026-02-30',totalMinutes:20},
      {reportDate:'2026-2-03',totalMinutes:20},
      {reportDate:'not-a-date',totalMinutes:20},
      {reportDate,totalMinutes:-1},
      {reportDate,totalMinutes:1441},
      {reportDate,totalMinutes:1.5}
    ]) {
      const rejected = await request('/devices/usage-report',{method:'POST',deviceKey,body:invalid});
      assert.equal(rejected.status,400,JSON.stringify(invalid));
    }
    // Retrying the same device/date must update one row, never create duplicates.
    const repeatedReport = await request('/devices/usage-report',{method:'POST',deviceKey,body:{reportDate,totalMinutes:73}});
    assert.equal(repeatedReport.status,200);
    const reports = await request(`/families/${familyId}/devices/${deviceId}/usage`,{token:ownerToken});
    assert.equal(reports.status,200);
    assert.equal(reports.data.reports.length,1);
    assert.equal(reports.data.reports[0].total_minutes,73);

    const other = await request('/auth/register',{method:'POST',body:{email:`other-${suffix}@example.test`,password}});
    assert.equal(other.status,201);
    const crossFamily = await request(`/families/${familyId}/devices`,{token:other.data.accessToken});
    assert.equal(crossFamily.status,404);

    const revoked = await request(`/families/${familyId}/devices/${deviceId}`,{method:'DELETE',token:ownerToken});
    assert.equal(revoked.status,200);
    assert.equal((await request('/devices/heartbeat',{method:'POST',deviceKey})).status,401);
    assert.equal((await request('/devices/policy',{deviceKey})).status,401);
    assert.equal((await request('/devices/usage-report',{method:'POST',deviceKey,body:{reportDate,totalMinutes:10}})).status,401);

    const newToken = await request(`/families/${familyId}/pairing-tokens`,{method:'POST',token:ownerToken});
    assert.equal(newToken.status,201);
    const rePair = await request('/devices/pair',{method:'POST',body:{...pairBody,pairingCode:newToken.data.pairingCode,deviceName:'Child Android Repaired'}});
    assert.equal(rePair.status,201);
    assert.equal(rePair.data.device.id,deviceId);
    assert.equal((await request('/devices/heartbeat',{method:'POST',deviceKey})).status,200);
  } finally {
    child.kill('SIGTERM');
    if (child.exitCode === null) await Promise.race([once(child,'exit'),new Promise(resolve=>setTimeout(resolve,3000))]);
    await db.end();
  }
});
