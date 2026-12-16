import { test } from 'node:test';
import assert from 'node:assert/strict';
import { listenForFetch } from './test-listen.mjs';
import { googleTranslator, lastForwardedAddress, phraseServer } from './server.mjs';
import { firestoreQuota, quotaPeriod } from './quota.mjs';
import { trialCodes } from './trials.mjs';

const codeA = 'A'.repeat(43);
const codeB = 'B'.repeat(43);

async function startGateway(t, options) {
    const url = await listenForFetch(t, phraseServer({ codes: { a: codeA, b: codeB }, ...options })) + '/translate';
    const request = (source, target, text = 'Árvíztűrő tükörfúrógép', token = codeA) => fetch(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + token },
        body: JSON.stringify({ source, target, text }),
    });
    request.trial = transaction => fetch(new URL('/trial', url), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ transaction }),
    });
    return request;
}

test('verified app downloads automatically receive stable, distinct translation codes', async t => {
    const approved = new Map([
        ['apple.signed.first', 'Production:download-1'],
        ['apple.signed.redownload', 'Production:download-1'],
        ['apple.signed.second', 'Production:download-2'],
        ['apple.signed.sandbox', 'Sandbox:download-1'],
    ]);
    const reservations = [];
    const secret = Buffer.alloc(32, 24).toString('base64url');
    const makeGateway = () => startGateway(t, {
        trials: trialCodes({
            secret,
            verifyDownload: async transaction => {
                if (transaction === 'apple.signed.outage') throw new Error('Verification unavailable');
                return approved.get(transaction);
            },
        }),
        reserve: async usage => { reservations.push(usage); return 'reserved'; },
        translate: async () => 'translated',
    });
    const request = await makeGateway();
    assert.equal((await request.trial('malformed')).status, 400);
    assert.equal((await request.trial('apple.signed.unverified')).status, 401);
    assert.equal((await request.trial('apple.signed.outage')).status, 503);
    const issued = await request.trial('apple.signed.first');
    assert.equal(issued.status, 200);
    assert.equal(issued.headers.get('cache-control'), 'no-store');
    const { code } = await issued.json();
    assert.match(code, /^[A-Za-z0-9_-]{43}$/);
    const restarted = await makeGateway();
    assert.deepEqual(await (await restarted.trial('apple.signed.redownload')).json(), { code });
    assert.notEqual((await (await restarted.trial('apple.signed.second')).json()).code, code);
    assert.notEqual((await (await restarted.trial('apple.signed.sandbox')).json()).code, code);
    assert.equal(reservations.length, 0);
    const tampered = (code[0] === 'A' ? 'B' : 'A') + code.slice(1);
    assert.equal((await restarted('it', 'en', 'prova', tampered)).status, 401);
    assert.equal((await request('it', 'en', 'prova', code)).status, 200);
    assert.equal((await restarted('it', 'en', 'prova', code)).status, 200);
    assert.match(reservations[0].tester, /^store-[a-f0-9]{32}$/);
    assert.deepEqual(reservations[0], reservations[1]);
    assert.equal((await restarted('it', 'en')).status, 200);
});

test('all 342 authenticated language routes reach the provider', async (t) => {
    const calls = [];
    let minute = 0;
    const request = await startGateway(t, {
        clock: () => minute, reserve: async () => 'reserved', rates: { identity: 20 },
        translate: async (...args) => {
            calls.push(args);
            return 'translated';
        },
    });
    assert.equal((await request('hu', 'es', 'test', 'invalid')).status, 401);
    assert.equal((await request('hu', 'hu')).status, 400);
    assert.equal((await request('hu', 'xx')).status, 400);
    assert.equal((await request('hu', 'es', 'á'.repeat(1001))).status, 400);
    assert.equal((await request('hu', 'es', String.fromCharCode(0xd800))).status, 400);
    assert.equal((await request('hu', 'es', '🙂'.repeat(5000))).status, 413);
    assert.equal(calls.length, 0);
    const languages = ['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la', 'zh-Hans', 'zh-Hant', 'ja', 'hi', 'sa', 'vi', 'ar', 'sv', 'nb', 'da', 'is', 'ca', 'th', 'nah', 'yua', 'quc', 'id', 'uk', 'qu', 'gn', 'ur', 'ko', 'bn'];
    for (const source of languages) {
        for (const target of languages.filter((language) => language !== source)) {
            minute += 60000;
            const response = await request(source, target);
            assert.equal(response.status, 200);
            assert.equal(response.headers.get('cache-control'), 'no-store');
            assert.deepEqual(await response.json(), { translation: 'translated' });
            assert.deepEqual(calls.at(-1), ['Árvíztűrő tükörfúrógép', source, target]);
        }
    }
    assert.equal(calls.length, languages.length * (languages.length - 1));
    minute += 60000;
    for (let i = 0; i < 20; i++) assert.equal((await request('hu', 'en')).status, 200);
    // The identity cap refuses the 21st request without spending the shared ceiling.
    assert.equal((await request('hu', 'en')).status, 429);
    for (let i = 0; i < 10; i++) assert.equal((await request('hu', 'en', 'x', codeB)).status, 200);
    assert.equal((await request('hu', 'en', 'x', codeB)).status, 429);
    assert.equal(calls.length, languages.length * (languages.length - 1) + 30);
});

test('one identity cannot starve another and revoked identities are refused', async t => {
    let minute = 0;
    let translations = 0;
    const request = await startGateway(t, {
        clock: () => minute, reserve: async () => 'reserved', revoked: ['b'],
        translate: async () => { translations++; return 'translated'; },
    });
    const secondTester = await startGateway(t, {
        codes: { a: codeA, b: codeB }, clock: () => minute, reserve: async () => 'reserved',
        translate: async () => { translations++; return 'translated'; },
    });
    for (let i = 0; i < 10; i++) assert.equal((await request('es', 'en')).status, 200);
    assert.equal((await request('es', 'en')).status, 429);
    assert.equal((await request('es', 'en', 'hola', codeB)).status, 401);
    assert.equal((await secondTester('es', 'en', 'hola', codeB)).status, 200);
    minute += 60000;
    assert.equal((await request('es', 'en')).status, 200);
    assert.equal(translations, 12);
    assert.throws(() => phraseServer({ codes: { a: codeA }, reserve: async () => 'reserved', revoked: ['Bad id'] }));
    assert.throws(() => phraseServer({ codes: { a: codeA }, reserve: async () => 'reserved', rates: { identity: 0 } }));
});

test('trial issuance is capped per client address and refuses revoked downloads', async t => {
    const secret = Buffer.alloc(32, 7).toString('base64url');
    const trials = trialCodes({ secret, verifyDownload: async transaction => 'Production:' + transaction });
    const blocked = trials.lookup(await trials.issue('apple.signed.blocked'));
    let address = '203.0.113.1';
    const request = await startGateway(t, {
        // A fixed clock: a minute boundary mid-test would reset the per-minute window.
        trials, revoked: [blocked], clientAddress: () => address, clock: () => 0,
        reserve: async () => 'reserved', translate: async () => 'translated',
    });
    assert.equal((await request.trial('apple.signed.blocked')).status, 401);
    for (let i = 0; i < 4; i++) assert.equal((await request.trial('apple.signed.download' + i)).status, 200);
    assert.equal((await request.trial('apple.signed.next')).status, 429);
    address = '203.0.113.2';
    assert.equal((await request.trial('apple.signed.next')).status, 200);
});

test('only the address appended by the Cloud Run front end is trusted', () => {
    const forwarded = header => lastForwardedAddress({ headers: { 'x-forwarded-for': header }, socket: { remoteAddress: '10.0.0.1' } });
    assert.equal(forwarded('198.51.100.9, 203.0.113.7'), '203.0.113.7');
    assert.equal(forwarded('203.0.113.7'), '203.0.113.7');
    assert.equal(forwarded(undefined), '10.0.0.1');
});

function mockFirestore({ contend = false } = {}) {
    const documents = new Map();
    let revision = 0;
    let conflictCount = 0;
    let down = false;
    let unblockFirstCommit;
    let pendingCommit = contend;
    const contendersReady = new Promise(resolve => { unblockFirstCommit = resolve; });
    return {
        pause: () => { down = true; },
        conflicts: () => conflictCount,
        send: async (url, options) => {
            if (down) return new Response(null, { status: 503 });
            if (options.method === 'POST') {
                const { writes } = JSON.parse(options.body);
                if (pendingCommit) {
                    pendingCommit = false;
                    await contendersReady;
                } else {
                    unblockFirstCommit();
                }
                if (writes.some(({ update, currentDocument }) => {
                    const prior = documents.get(update.name);
                    return prior ? prior.updateTime !== currentDocument.updateTime : currentDocument.exists !== false;
                })) {
                    conflictCount++;
                    return Response.json({ error: { status: 'FAILED_PRECONDITION' } }, { status: 400 });
                }
                revision++;
                for (const { update } of writes) documents.set(update.name, { ...update, updateTime: String(revision) });
                return Response.json({});
            }
            const document = documents.get(url.split('/v1/')[1]);
            return document ? Response.json(document) : new Response(null, { status: 404 });
        },
    };
}

test('both quotas survive a gateway restart and reset at the Pacific month boundary', async t => {
    const store = mockFirestore();
    let now = Date.parse('2026-12-01T07:59:59Z');
    let translations = 0;
    const start = () => startGateway(t, {
        clock: () => now,
        reserve: firestoreQuota({
            project: 'test-project', accessToken: async () => 'mock-token', send: store.send,
            limits: { shared: 9, tester: 5, daily: 20 },
        }),
        translate: async () => { translations++; return 'translated'; },
    });
    const first = await start();
    // One emoji plus two letters and two spaces is five billable Unicode code points.
    assert.equal((await first('es', 'en', 'a 🙂 b')).status, 200);
    const restarted = await start();
    const testerLimit = await restarted('es', 'en', 'x');
    assert.equal(testerLimit.status, 429);
    assert.deepEqual(await testerLimit.json(), { resetOn: '2026-12-01' });
    assert.equal((await restarted('es', 'en', 'test', codeB)).status, 200);
    const sharedLimit = await restarted('es', 'en', 'x', codeB);
    assert.equal(sharedLimit.status, 429);
    assert.deepEqual(await sharedLimit.json(), { resetOn: '2026-12-01' });
    assert.equal(translations, 2);
    now = Date.parse('2026-12-01T08:00:00Z');
    assert.deepEqual(quotaPeriod(now), { month: '2026-12', day: '2026-12-01', resetOn: '2027-01-01' });
    assert.equal((await restarted('es', 'en', 'x')).status, 200);
    store.pause();
    assert.equal((await restarted('es', 'en', 'x')).status, 503);
    assert.equal(translations, 3);
});

test('concurrent requests cannot spend the same shared allowance twice', { timeout: 5000 }, async t => {
    const store = mockFirestore({ contend: true });
    let translations = 0;
    const options = {
        reserve: firestoreQuota({
            project: 'test-project', accessToken: async () => 'mock-token', send: store.send,
            limits: { shared: 9, tester: 5, daily: 20 },
        }),
        translate: async () => { translations++; return 'translated'; },
    };
    const request = await startGateway(t, options);
    const otherRequest = await startGateway(t, options);
    const responses = await Promise.all([
        request('es', 'en', 'first', codeA),
        otherRequest('es', 'en', 'other', codeB),
    ]);
    assert.deepEqual(responses.map(response => response.status).sort(), [200, 429]);
    assert.ok(store.conflicts() > 0);
    assert.equal(translations, 1);
});

test('concurrent instances share the daily cap until the next Pacific day', { timeout: 5000 }, async t => {
    const store = mockFirestore({ contend: true });
    let now = Date.parse('2026-07-02T06:59:59Z');
    let translations = 0;
    const options = {
        clock: () => now,
        reserve: firestoreQuota({
            project: 'test-project', accessToken: async () => 'mock-token', send: store.send,
            limits: { shared: 10, tester: 10, daily: 9 },
        }),
        translate: async () => { translations++; return 'translated'; },
    };
    const first = await startGateway(t, options);
    const second = await startGateway(t, options);
    const responses = await Promise.all([
        first('es', 'en', 'first', codeA),
        second('es', 'en', 'other', codeB),
    ]);
    assert.deepEqual(responses.map(response => response.status).sort(), [200, 429]);
    assert.deepEqual(await responses.find(response => response.status === 429).json(), {});
    assert.ok(store.conflicts() > 0);
    assert.equal(translations, 1);

    now = Date.parse('2026-07-02T07:00:00Z');
    assert.equal((await second('es', 'en', 'again', codeB)).status, 200);
    const sharedLimit = await first('es', 'en', 'x', codeA);
    assert.equal(sharedLimit.status, 429);
    assert.deepEqual(await sharedLimit.json(), { resetOn: '2026-08-01' });
    assert.equal(translations, 2);
});

test('the kill switch returns before reserving quota or calling Google', async t => {
    let reserves = 0;
    let translations = 0;
    const request = await startGateway(t, {
        disabled: true,
        reserve: async () => { reserves++; return 'reserved'; },
        translate: async () => { translations++; return 'translated'; },
    });
    assert.equal((await request('es', 'en', 'hola')).status, 503);
    assert.equal(reserves, 0);
    assert.equal(translations, 0);
});

test('Chinese scripts reach Google as zh-CN and zh-TW; Latin passes through', async () => {
    const calls = [];
    const request = googleTranslator('test-project', async () => 'mock-token', async (...args) => {
        calls.push(JSON.parse(args[1].body));
        return Response.json({ translations: [{ translatedText: 'x' }] });
    });
    await request('hello', 'en', 'zh-Hans');
    await request('你好', 'zh-Hant', 'la');
    await request('ātl', 'nah', 'es');
    assert.deepEqual(calls.map((body) => [body.sourceLanguageCode, body.targetLanguageCode]), [['en', 'zh-CN'], ['zh-TW', 'la'], ['nhe', 'es']]);
});

test('Google is called once with the project NMT model and unchanged Unicode text', async () => {
    const calls = [];
    const request = googleTranslator('test-project', async () => 'mock-token', async (...args) => {
        calls.push(args);
        return Response.json({ translations: [{ translatedText: 'hello' }] });
    });
    const text = ' İ ő 🙂  ';
    assert.equal(await request(text, 'tr', 'en'), 'hello');
    assert.equal(calls.length, 1);
    const [url, options] = calls[0];
    assert.equal(url, 'https://translate.googleapis.com/v3/projects/test-project/locations/global:translateText');
    assert.equal(options.method, 'POST');
    assert.deepEqual(JSON.parse(options.body), {
        contents: [text],
        sourceLanguageCode: 'tr',
        targetLanguageCode: 'en',
        mimeType: 'text/plain',
        model: 'projects/test-project/locations/global/models/general/nmt',
    });
});
