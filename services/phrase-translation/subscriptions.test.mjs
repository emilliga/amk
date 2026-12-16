import { test } from 'node:test';
import assert from 'node:assert/strict';
import { listenForFetch } from './test-listen.mjs';
import { createHash, createHmac, generateKeyPairSync, sign } from 'node:crypto';
import { founderLimitFrom, phraseServer } from './server.mjs';
import { entitlementWebhooks } from './webhooks.mjs';
import { firestoreQuota } from './quota.mjs';
import { trialCodes } from './trials.mjs';
import { sessionTokens } from './session.mjs';
import { entitlementStore, firestoreDocuments, googlePushAuth, playIntegrity, playKey } from './entitlements.mjs';

const tester = 'T'.repeat(43);
const day = 86400000;
const keyA = Buffer.alloc(32, 1).toString('base64url');
const keyB = Buffer.alloc(32, 2).toString('base64url');
const trialSecret = Buffer.alloc(32, 3).toString('base64url');
const installId = Buffer.alloc(32, 9).toString('base64url');

// Firestore REST double: GET by document name, POST :commit with update-time preconditions.
function mockFirestore() {
    const documents = new Map();
    let revision = 0;
    return {
        documents,
        send: async (url, options) => {
            if (options.method === 'POST') {
                const { writes } = JSON.parse(options.body);
                if (writes.some(({ update, currentDocument }) => {
                    const prior = documents.get(update.name);
                    return prior ? prior.updateTime !== currentDocument.updateTime : currentDocument.exists !== false;
                })) return Response.json({ error: { status: 'FAILED_PRECONDITION' } }, { status: 400 });
                revision++;
                for (const { update } of writes) documents.set(update.name, { ...update, updateTime: String(revision) });
                return Response.json({});
            }
            const document = documents.get(url.split('/v1/')[1]);
            return document ? Response.json(document) : new Response(null, { status: 404 });
        },
    };
}

async function listen(t, server) {
    const base = await listenForFetch(t, server);
    return (path, body, headers = {}) => fetch(base + path, {
        method: 'POST', headers: { 'Content-Type': 'application/json', ...headers }, body: JSON.stringify(body),
    });
}

// A gateway with fake Apple and Play verifiers and a shared Firestore double.
function world({ limits = {}, legacyUntil, promoCampaign = false, sandboxPlus = [], testerPlusUntil, plusForAllUntil, founderLimit } = {}) {
    const state = { now: Date.parse('2026-12-10T12:00:00Z'), transactions: new Map(), notifications: new Map(), play: new Map(), acks: [], signed: [], logs: [] };
    const clock = () => state.now;
    const store = mockFirestore();
    const access = async () => 'mock-token';
    const entitlements = entitlementStore(firestoreDocuments({ project: 'test-project', accessToken: access, send: store.send }), clock);
    // apple.download.<id> is an App Store download; apple.testflight.<id> a TestFlight (Sandbox) one.
    const trials = trialCodes({
        secret: trialSecret,
        verifyDownload: async jws => jws.startsWith('apple.download.') ? 'Production:' + jws.slice(15)
            : jws.startsWith('apple.testflight.') ? 'Sandbox:' + jws.slice(17) : null,
    });
    const sessions = sessionTokens({ keys: { v1: keyA }, activeKid: 'v1', clock });
    const apple = {
        verifyTransaction: async jws => state.transactions.get(jws) ?? null,
        verifyNotification: async jws => state.notifications.get(jws) ?? null,
    };
    const play = {
        subscription: async token => state.play.get(token) ?? null,
        acknowledge: async (product, token) => { state.acks.push([product, token]); },
    };
    const integrity = async (token, hash) => token === 'integrity-ok' && hash === state.expectedHash;
    const reserve = firestoreQuota({ project: 'test-project', accessToken: access, send: store.send, limits });
    const translated = [];
    const gateway = phraseServer({
        codes: { tester }, reserve, clock,
        translate: async text => { if (text === 'provider-down') throw new Error('down'); if (text === 'empty-answer') return ' '; translated.push(text); return 'ok'; },
        trials, sessions, entitlements, apple, play, integrity, legacyUntil, promoCampaign, sandboxPlus, testerPlusUntil, plusForAllUntil, founderLimit, log: line => state.logs.push(JSON.parse(line)),
        appleOffers: { offer: 'promo_199', sign: async (...args) => { state.signed.push(args); return 'signed-offer'; } },
        rates: { identity: 1000, global: 1000, trialAddress: 1000, trialGlobal: 1000 },
    });
    const webhooks = entitlementWebhooks({
        entitlements, apple, play, clock, packageName: 'com.emili.adaptivekeyboard',
        pushAuth: async authorization => authorization === 'Bearer push-ok',
    });
    return { state, store, gateway, webhooks, trials, translated };
}

const translate = (post, token, text = 'hola') => post('/translate', { text, source: 'es', target: 'en' }, { Authorization: 'Bearer ' + token });
const plusTransaction = (id, expiresDate, extra = {}) => ({
    originalTransactionId: id, productId: 'amk_plus_monthly', expiresDate, signedDate: expiresDate - 30 * day, environment: 'Production', ...extra,
});

test('session tokens are short-lived, tamper-evident and survive one key rotation', () => {
    let now = Date.parse('2026-12-10T12:00:00Z');
    const clock = () => now;
    const issuer = sessionTokens({ keys: { v1: keyA }, activeKid: 'v1', clock });
    const { token, expiresAt } = issuer.issue({ uid: 'store-' + 'a'.repeat(32), tier: 'plus', plat: 'ios' });
    assert.equal(expiresAt - now, 3600000);
    assert.deepEqual(issuer.verify(token), { uid: 'store-' + 'a'.repeat(32), tier: 'plus', plat: 'ios' });
    const [, body, mac] = token.split('.');
    const claims = JSON.parse(Buffer.from(body, 'base64url'));
    const forged = Buffer.from(JSON.stringify({ ...claims, tier: 'plus', uid: 'store-' + 'b'.repeat(32) })).toString('base64url');
    assert.equal(issuer.verify('v2.' + forged + '.' + mac), null);
    assert.equal(issuer.verify(token.slice(0, -1) + (token.at(-1) === 'A' ? 'B' : 'A')), null);
    // Encode a payload whose lifetime exceeds the configured one, correctly signed with the key.
    const long = Buffer.from(JSON.stringify({ ...claims, exp: claims.iat + 7200 })).toString('base64url');
    const longMac = createHmac('sha256', Buffer.from(keyA, 'base64url')).update('amk-session-v2:').update(long).digest('base64url');
    assert.equal(issuer.verify('v2.' + long + '.' + longMac), null);
    // Rotation: v2 becomes active while v1 is still accepted; dropping v1 ends the old tokens.
    const rotated = sessionTokens({ keys: { v1: keyA, v2: keyB }, activeKid: 'v2', clock });
    assert.ok(rotated.verify(token));
    assert.ok(rotated.verify(rotated.issue({ uid: 'play-' + 'c'.repeat(32), tier: 'free', plat: 'android' }).token));
    assert.equal(sessionTokens({ keys: { v2: keyB }, activeKid: 'v2', clock }).verify(token), null);
    now += 3600000;
    assert.equal(issuer.verify(token), null);
    assert.throws(() => sessionTokens({ keys: { v1: keyA }, activeKid: 'v9' }));
    assert.throws(() => sessionTokens({ keys: { v1: 'short' }, activeKid: 'v1' }));
    assert.throws(() => sessionTokens({ keys: { v1: keyA }, activeKid: 'v1', lifetime: 24 * 3600000 }));
    assert.throws(() => issuer.issue({ uid: 'tester', tier: 'plus', plat: 'ios' }));
});

test('free users get 30 phrases a month, shared with their legacy trial code', async t => {
    const { gateway, trials } = world();
    const post = await listen(t, gateway);
    const session = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.d1' })).json();
    assert.equal(session.tier, 'free');
    assert.equal(session.remaining, 30);
    assert.equal(session.resetOn, '2027-01-01');
    assert.match(session.accountToken, /^[0-9a-f]{8}-[0-9a-f]{4}-5[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/);
    assert.deepEqual(session.offers, []);
    const legacy = await trials.issue('apple.download.d1');
    for (let used = 1; used <= 30; used++) {
        const response = await translate(post, used % 2 ? session.token : legacy);
        assert.equal(response.status, 200);
        assert.equal(response.headers.get('x-amk-remaining'), String(30 - used));
        assert.equal(response.headers.get('x-amk-reset'), '2027-01-01');
    }
    const capped = await translate(post, session.token);
    assert.equal(capped.status, 429);
    assert.deepEqual(await capped.json(), { resetOn: '2027-01-01' });
    assert.equal(capped.headers.get('x-amk-remaining'), '0');
    assert.equal((await translate(post, legacy)).status, 429);
    // Another download has its own allowance.
    const other = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.d2' })).json();
    assert.equal((await translate(post, other.token)).status, 200);
    assert.equal((await translate(post, tester)).status, 200);
});

test('character ceilings and separate free and Plus pools', async t => {
    const { gateway, state } = world({
        limits: { free: { phrases: 30, characters: 10 }, plus: { phrases: 3, characters: 100 }, freePool: 12, plusPool: 100, shared: 1000 },
    });
    const post = await listen(t, gateway);
    const free = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.f1' })).json();
    assert.equal((await translate(post, free.token, '12345678')).status, 200);
    assert.equal((await translate(post, free.token, '123')).status, 429); // own 10-character ceiling
    const second = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.f2' })).json();
    assert.equal((await translate(post, second.token, '12345')).status, 429); // free pool (12) exhausted by others
    state.transactions.set('apple.tx.p1', plusTransaction('3001', state.now + 20 * day));
    const plus = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.p1', transaction: 'apple.tx.p1' })).json();
    assert.equal(plus.tier, 'plus');
    assert.equal(plus.remaining, 3);
    for (const remaining of ['2', '1', '0']) {
        const response = await translate(post, plus.token, '12345');
        assert.equal(response.status, 200); // Plus is not affected by the exhausted free pool
        assert.equal(response.headers.get('x-amk-remaining'), remaining);
    }
    assert.equal((await translate(post, plus.token, '1')).status, 429); // Plus phrase fair-use limit
});

test('an Apple subscription stays with the account that bought it', async t => {
    const { gateway, state, trials } = world();
    const post = await listen(t, gateway);
    const owner = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.r1' })).json();
    assert.equal(owner.accountToken, trials.accountToken(await trials.identify('apple.download.r1')));
    state.transactions.set('apple.tx.r1', plusTransaction('4001', state.now + 2 * day, { appAccountToken: owner.accountToken.toUpperCase() }));
    const first = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.r1', transaction: 'apple.tx.r1' })).json();
    assert.equal(first.tier, 'plus');
    assert.match(first.refresh, /^store-[a-f0-9]{32}\.[A-Za-z0-9_-]{43}$/);
    // Another Apple account presenting the same signed transaction does not get Plus, and the owner keeps it.
    const shared = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.r2', transaction: 'apple.tx.r1' })).json();
    assert.equal(shared.tier, 'free');
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.r1' })).json()).tier, 'plus');
    // A purchase without an account token (e.g. a code redeemed in the App Store) belongs to the first account that shows it.
    state.transactions.set('apple.tx.code', plusTransaction('4002', state.now + 2 * day));
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.c1', transaction: 'apple.tx.code' })).json()).tier, 'plus');
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.c2', transaction: 'apple.tx.code' })).json()).tier, 'free');
    state.now += 3 * day;
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.r1' })).json()).tier, 'free');
    assert.equal((await post('/session', { platform: 'ios', appTransaction: 'apple.download.r2', transaction: 'apple.tx.forged' })).status, 401);
    assert.equal((await post('/session', { platform: 'ios', appTransaction: 'forged.download.x' })).status, 401);
    assert.equal((await post('/session', { platform: 'ios', appTransaction: 'not a jws' })).status, 400);
    assert.equal((await post('/session', { platform: 'web' })).status, 400);
});

test('sandbox purchases give Plus only to configured testers', async t => {
    const testerUid = await world().trials.identify('apple.download.s1');
    const { gateway, state } = world({ sandboxPlus: [testerUid] });
    const post = await listen(t, gateway);
    state.transactions.set('apple.tx.s1', plusTransaction('6001', state.now + day, { environment: 'Sandbox' }));
    state.transactions.set('apple.tx.s2', plusTransaction('6002', state.now + day, { environment: 'Sandbox' }));
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.s1', transaction: 'apple.tx.s1' })).json()).tier, 'plus');
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.s2', transaction: 'apple.tx.s2' })).json()).tier, 'free');
    // Sandbox and production transaction ids never collide.
    state.transactions.set('apple.tx.p', plusTransaction('6002', state.now + day));
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.s3', transaction: 'apple.tx.p' })).json()).tier, 'plus');
});

test('the tester switch gives Plus to TestFlight and Play-attested sessions until its date, never to App Store ones', async t => {
    const until = Date.parse('2026-12-12T00:00:00Z'); // two days after the test clock, inside the 7-day attestation window
    const { gateway, state } = world({ testerPlusUntil: until, limits: { plusPool: 10 ** 9, shared: 10 ** 9, daily: 10 ** 9 } });
    const post = await listen(t, gateway);
    const testflight = await (await post('/session', { platform: 'ios', appTransaction: 'apple.testflight.t1' })).json();
    assert.equal(testflight.tier, 'plus');
    assert.equal(testflight.remaining, 1500);
    assert.deepEqual(testflight.offers, []);
    // App Store 1.0.1 users (Production AppTransaction) stay free.
    const appStore = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.t2' })).json();
    assert.equal(appStore.tier, 'free');
    assert.equal(appStore.remaining, 30);
    // Android: the session itself needs a passing Play Integrity verdict.
    const { challenge } = await (await post('/session/challenge', {})).json();
    state.expectedHash = createHash('sha256').update(challenge + ':' + installId).digest('hex');
    assert.equal((await post('/session', { platform: 'android', installId, challenge, integrityToken: 'integrity-bad' })).status, 401);
    const android = await (await post('/session', { platform: 'android', installId, challenge, integrityToken: 'integrity-ok' })).json();
    assert.equal(android.tier, 'plus');
    // Quota stays at the Plus caps: 1,500 phrases, then 429.
    for (let used = 1; used <= 1500; used++) {
        if (used % 500 === 0) state.now += 61000; // stay under the per-identity minute limit
        assert.equal((await translate(post, testflight.token, 'p' + used)).status, 200);
    }
    const capped = await translate(post, testflight.token);
    assert.equal(capped.status, 429);
    // A refresh keeps the TestFlight environment, so it stays Plus.
    const refreshed = await (await post('/session/refresh', { refresh: testflight.refresh })).json();
    assert.equal(refreshed.tier, 'plus');
    assert.equal((await (await post('/session/refresh', { refresh: appStore.refresh })).json()).tier, 'free');
    // After the date, new and refreshed sessions are back to their real tier.
    state.now = until;
    assert.equal((await (await post('/session/refresh', { refresh: refreshed.refresh })).json()).tier, 'free');
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.testflight.t3' })).json()).tier, 'free');
    const { challenge: later } = await (await post('/session/challenge', {})).json();
    state.expectedHash = createHash('sha256').update(later + ':' + installId).digest('hex');
    assert.equal((await (await post('/session', { platform: 'android', installId, challenge: later, integrityToken: 'integrity-ok' })).json()).tier, 'free');
});

test('Plus for all: App Store, TestFlight, Android and legacy codes get Plus until the date; purchases keep their tier', async t => {
    const until = Date.parse('2026-12-12T00:00:00Z'); // two days after the test clock, inside the 7-day attestation window
    const { gateway, state, trials } = world({ plusForAllUntil: until });
    const post = await listen(t, gateway);
    const appStore = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.a1' })).json();
    assert.equal(appStore.tier, 'plus');
    assert.equal(appStore.remaining, 1500);
    assert.deepEqual(appStore.offers, []);
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.testflight.a2' })).json()).tier, 'plus');
    const { challenge } = await (await post('/session/challenge', {})).json();
    state.expectedHash = createHash('sha256').update(challenge + ':' + installId).digest('hex');
    assert.equal((await (await post('/session', { platform: 'android', installId, challenge, integrityToken: 'integrity-ok' })).json()).tier, 'plus');
    // App Store 1.0.1 calls /translate with its permanent trial code: Plus allowance too (more than the free 30).
    const legacy = await trials.issue('apple.download.a3');
    for (let used = 1; used <= 31; used++) assert.equal((await translate(post, legacy, 'l' + used)).status, 200);
    // A real Family purchase keeps Family.
    state.transactions.set('apple.tx.fam2', { ...plusTransaction('7101', state.now + 10 * day), productId: 'amk_plus_family_monthly' });
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.a4', transaction: 'apple.tx.fam2' })).json()).tier, 'family');
    // The date ends it: refreshed and new sessions and legacy codes are free again.
    state.now = until;
    assert.equal((await (await post('/session/refresh', { refresh: appStore.refresh })).json()).tier, 'free');
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.a5' })).json()).tier, 'free');
    const fresh = await trials.issue('apple.download.a6');
    for (let used = 1; used <= 30; used++) assert.equal((await translate(post, fresh, 'f' + used)).status, 200);
    assert.equal((await translate(post, fresh, 'f31')).status, 429);
});

const iosSession = (post, download, extra = {}) => post('/session', { platform: 'ios', appTransaction: download, ...extra }).then(r => r.json());
const founderCount = store => Number(store.documents.get('projects/test-project/databases/(default)/documents/amk-founders/counter')?.fields.count.integerValue ?? 0);

test('founder Plus: the first N users keep Plus for good, then new users are free; TestFlight takes no slot', async t => {
    const { gateway, state, store } = world({ founderLimit: 3 });
    const post = await listen(t, gateway);
    const first = await iosSession(post, 'apple.download.f1');
    assert.equal(first.tier, 'plus');
    assert.equal(first.founder, true);
    assert.equal(first.remaining, 1500);
    assert.equal((await iosSession(post, 'apple.testflight.f2')).tier, 'free'); // TestFlight / App Review: no slot
    assert.equal(founderCount(store), 1);
    assert.equal((await iosSession(post, 'apple.download.f3')).tier, 'plus');
    const { challenge } = await (await post('/session/challenge', {})).json();
    state.expectedHash = createHash('sha256').update(challenge + ':' + installId).digest('hex');
    assert.equal((await (await post('/session', { platform: 'android', installId, challenge, integrityToken: 'integrity-ok' })).json()).tier, 'plus');
    const fourth = await iosSession(post, 'apple.download.f4');
    assert.equal(fourth.tier, 'free');
    assert.equal(fourth.founder, undefined);
    assert.equal(founderCount(store), 3);
    assert.deepEqual(state.logs.map(entry => [entry.message, entry.slot, entry.limit]), [['founder-plus slot', 1, 3], ['founder-plus slot', 2, 3], ['founder-plus slot', 3, 3]]);
    // Permanent: refreshes, new sessions and later months keep it.
    assert.equal((await (await post('/session/refresh', { refresh: first.refresh })).json()).tier, 'plus');
    state.now += 60 * day;
    assert.equal((await iosSession(post, 'apple.download.f1')).tier, 'plus');
    assert.equal(founderCount(store), 3);
});

test('founder Plus: racing sessions cannot take the last slot twice, and one uid never takes two', async t => {
    const { gateway, store } = world({ founderLimit: 2 });
    const post = await listen(t, gateway);
    const same = await Promise.all([iosSession(post, 'apple.download.r1'), iosSession(post, 'apple.download.r1')]);
    assert.deepEqual(same.map(reply => reply.tier), ['plus', 'plus']);
    assert.equal(founderCount(store), 1);
    const racing = await Promise.all(['r2', 'r3', 'r4', 'r5'].map(id => iosSession(post, 'apple.download.' + id)));
    assert.equal(racing.filter(reply => reply.tier === 'plus').length, 1);
    assert.equal(founderCount(store), 2);
});

test('founder Plus: a buyer takes no slot, and a reinstall keeps the same slot on iOS', async t => {
    const { gateway, state, store } = world({ founderLimit: 1 });
    const post = await listen(t, gateway);
    state.transactions.set('apple.tx.buyer', plusTransaction('8001', state.now + 10 * day));
    const buyer = await iosSession(post, 'apple.download.b1', { transaction: 'apple.tx.buyer' });
    assert.equal(buyer.tier, 'plus');
    assert.equal(buyer.founder, undefined);
    assert.equal(founderCount(store), 0);
    // The iOS uid follows the App Store download (AppTransaction), so a reinstall is the same user and slot.
    assert.equal((await iosSession(post, 'apple.download.b2')).founder, true);
    assert.equal((await iosSession(post, 'apple.download.b2')).founder, true);
    assert.equal(founderCount(store), 1);
    assert.equal((await iosSession(post, 'apple.download.b3')).tier, 'free');
    // Android: a reinstall or cleared app data makes a new random install id, so it is a new user (known gap).
    const { challenge } = await (await post('/session/challenge', {})).json();
    const reinstalled = Buffer.alloc(32, 7).toString('base64url');
    state.expectedHash = createHash('sha256').update(challenge + ':' + reinstalled).digest('hex');
    assert.equal((await (await post('/session', { platform: 'android', installId: reinstalled, challenge, integrityToken: 'integrity-ok' })).json()).tier, 'free');
    // The buyer's subscription lapses: no slot is left, so they are free like anyone else.
    state.now += 11 * day;
    assert.equal((await iosSession(post, 'apple.download.b1')).tier, 'free');
});

test('founder Plus limit comes from AMK_FOUNDER_PLUS_LIMIT; unset or 0 turns it off', async t => {
    assert.equal(founderLimitFrom(undefined), 0);
    assert.equal(founderLimitFrom(''), 0);
    assert.equal(founderLimitFrom('92'), 92);
    assert.equal(founderLimitFrom('0'), 0);
    for (const bad of ['-1', '9.5', 'ninety', '100001', ' 92']) assert.throws(() => founderLimitFrom(bad));
    const { gateway, store } = world({ founderLimit: 0 });
    const post = await listen(t, gateway);
    assert.equal((await iosSession(post, 'apple.download.o1')).tier, 'free');
    assert.equal(founderCount(store), 0);
    assert.throws(() => world({ founderLimit: -1 }));
});

test('used phrases: every user keeps Plus access past 30 under plus-for-all, and the gateway reports the monthly count', async t => {
    // Owner (28 Nov 2026): everyone keeps full access; the apps show AMK Plus once 30 phrases are used this month.
    const { gateway, state } = world({ plusForAllUntil: Date.parse('2027-01-31T23:59:59Z') });
    const post = await listen(t, gateway);
    const session = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.u1' })).json();
    assert.equal(session.tier, 'plus');
    assert.equal(session.used, 0);
    for (let used = 1; used <= 31; used++) {
        const response = await translate(post, session.token, 'u' + used);
        assert.equal(response.status, 200); // nobody is blocked at 30
        assert.equal(response.headers.get('x-amk-used'), String(used));
    }
    // A failed translation gives its phrase back, so it doesn't count.
    assert.equal((await translate(post, session.token, 'provider-down')).status, 502);
    const again = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.u1' })).json();
    assert.equal(again.used, 31);
    // Next month starts from 0.
    state.now = Date.parse('2027-01-02T12:00:00Z');
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.u1' })).json()).used, 0);
    // A free user is counted the same way and is stopped at 30 without plus-for-all.
    const free = world();
    const postFree = await listen(t, free.gateway);
    const freeSession = await (await postFree('/session', { platform: 'ios', appTransaction: 'apple.download.u2' })).json();
    for (let used = 1; used <= 30; used++) assert.equal((await translate(postFree, freeSession.token, 'f' + used)).headers.get('x-amk-used'), String(used));
    assert.equal((await translate(postFree, freeSession.token, 'f31')).status, 429);
    assert.equal((await (await postFree('/session', { platform: 'ios', appTransaction: 'apple.download.u2' })).json()).used, 30);
});

test('real purchases keep their tier under the tester switch, and TestFlight is free without it', async t => {
    const { gateway, state } = world({ testerPlusUntil: Date.parse('2027-01-31T00:00:00Z') });
    const post = await listen(t, gateway);
    state.transactions.set('apple.tx.fam', { ...plusTransaction('7001', state.now + 10 * day), productId: 'amk_plus_family_monthly' });
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.t4', transaction: 'apple.tx.fam' })).json()).tier, 'family');
    const off = world();
    const postOff = await listen(t, off.gateway);
    assert.equal((await (await postOff('/session', { platform: 'ios', appTransaction: 'apple.testflight.t5' })).json()).tier, 'free');
});

test('refresh credentials rotate, detect reuse and expire attestation after 7 days', async t => {
    const { gateway, state } = world();
    const post = await listen(t, gateway);
    const first = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.f1' })).json();
    const renewed = await post('/session/refresh', { refresh: first.refresh });
    assert.equal(renewed.status, 200);
    const second = await renewed.json();
    assert.notEqual(second.refresh, first.refresh);
    assert.equal(second.tier, 'free');
    assert.equal((await translate(post, second.token)).status, 200);
    // The app and the keyboard racing with the same credential: the loser re-reads it instead of revoking.
    assert.equal((await post('/session/refresh', { refresh: first.refresh })).status, 409);
    state.now += 61000;
    // A copied old credential after the race window revokes the whole chain.
    assert.equal((await post('/session/refresh', { refresh: first.refresh })).status, 401);
    assert.equal((await post('/session/refresh', { refresh: second.refresh })).status, 401);
    const again = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.f1' })).json();
    state.now += 8 * day;
    const stale = await post('/session/refresh', { refresh: again.refresh });
    assert.equal(stale.status, 401);
    assert.deepEqual(await stale.json(), { reattest: true });
    assert.equal((await post('/session/refresh', { refresh: 'store-' + 'a'.repeat(32) + '.' + 'b'.repeat(43) })).status, 401);
    assert.equal((await post('/session/refresh', { refresh: 42 })).status, 400);
});

test('promotional offer signatures are bound to the lapsed subscriber', async t => {
    const { gateway, state } = world();
    const post = await listen(t, gateway);
    const owner = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.o1' })).json();
    state.transactions.set('apple.tx.o1', plusTransaction('7001', state.now + day, { appAccountToken: owner.accountToken }));
    const plus = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.o1', transaction: 'apple.tx.o1' })).json();
    const offer = token => post('/offers/apple', { offer: 'promo_199' }, { Authorization: 'Bearer ' + token });
    assert.equal((await offer(plus.token)).status, 403);
    state.now += 2 * day;
    const lapsed = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.o1' })).json();
    assert.deepEqual(await (await offer(lapsed.token)).json(), { signature: 'signed-offer' });
    assert.deepEqual(state.signed, [['amk_plus_monthly', 'promo_199', '7001']]);
    const stranger = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.o2' })).json();
    assert.equal((await offer(stranger.token)).status, 403);
});

test('legacy codes end on the configured date', async t => {
    const until = Date.parse('2027-01-01T00:00:00Z');
    const { gateway, state, trials } = world({ legacyUntil: until });
    const post = await listen(t, gateway);
    const legacy = await trials.issue('apple.download.l1');
    assert.equal((await translate(post, legacy)).status, 200);
    assert.equal((await post('/trial', { transaction: 'apple.download.l2' })).status, 200);
    state.now = until;
    assert.equal((await translate(post, legacy)).status, 401);
    assert.equal((await post('/trial', { transaction: 'apple.download.l2' })).status, 410);
    const session = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.l1' })).json();
    assert.equal((await translate(post, session.token)).status, 200);
});

test('Android sessions need a fresh server challenge bound to the install id', async t => {
    const { gateway, state } = world();
    const post = await listen(t, gateway);
    const { challenge } = await (await post('/session/challenge', {})).json();
    state.expectedHash = createHash('sha256').update(challenge + ':' + installId).digest('hex');
    const request = extra => post('/session', { platform: 'android', installId, challenge, integrityToken: 'integrity-ok', ...extra });
    const free = await (await request()).json();
    assert.equal(free.tier, 'free');
    assert.equal((await request({ installId: Buffer.alloc(32, 8).toString('base64url') })).status, 401);
    assert.equal((await request({ integrityToken: 'integrity-bad' })).status, 401);
    assert.equal((await request({ challenge: challenge.slice(0, -2) + 'AA' })).status, 401);

    state.play.set('play-token-1', {
        subscriptionState: 'SUBSCRIPTION_STATE_ACTIVE', acknowledgementState: 'ACKNOWLEDGEMENT_STATE_PENDING',
        lineItems: [{ productId: 'amk_plus', expiryTime: new Date(state.now + 30 * day).toISOString() }], linkedPurchaseToken: 'play-token-0',
    });
    const plus = await (await request({ purchaseToken: 'play-token-1' })).json();
    assert.equal(plus.tier, 'plus');
    assert.deepEqual(state.acks, [['amk_plus', 'play-token-1']]);
    assert.equal((await translate(post, plus.token)).status, 200);
    assert.equal((await request({ purchaseToken: 'unknown-token' })).status, 401);
    state.now += 121000;
    assert.equal((await request()).status, 401); // challenge older than two minutes
});

test('an Android subscription follows its account token, with one reinstall rebind a week', async t => {
    const { gateway, state, trials } = world();
    const post = await listen(t, gateway);
    const install = fill => Buffer.alloc(32, fill).toString('base64url');
    const start = async (id, purchaseToken) => {
        const { challenge } = await (await post('/session/challenge', {})).json();
        state.expectedHash = createHash('sha256').update(challenge + ':' + id).digest('hex');
        return (await post('/session', { platform: 'android', installId: id, challenge, integrityToken: 'integrity-ok', purchaseToken })).json();
    };
    const buyer = install(1), reinstall = install(2), friend = install(3);
    state.play.set('play-token-a', {
        subscriptionState: 'SUBSCRIPTION_STATE_ACTIVE', acknowledgementState: 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',
        lineItems: [{ productId: 'amk_plus', expiryTime: new Date(state.now + 60 * day).toISOString() }],
        externalAccountIdentifiers: { obfuscatedExternalAccountId: trials.accountToken(trials.install(buyer)) },
    });
    assert.equal((await start(buyer, 'play-token-a')).tier, 'plus');
    // A reinstall (new install id) may take the purchase once; another install within 7 days may not.
    assert.equal((await start(reinstall, 'play-token-a')).tier, 'plus');
    assert.equal((await start(buyer)).tier, 'free');
    assert.equal((await start(friend, 'play-token-a')).tier, 'free');
    assert.equal((await start(reinstall)).tier, 'plus');
    // The install whose account token is on the purchase can always take it back.
    assert.equal((await start(buyer, 'play-token-a')).tier, 'plus');
    state.now += 8 * day;
    assert.equal((await start(friend, 'play-token-a')).tier, 'plus');
    assert.equal((await start(buyer)).tier, 'free');
});

test('Android win-back offers appear 30 days after a lapse', async t => {
    const { gateway, state, webhooks } = world({ promoCampaign: false });
    const post = await listen(t, gateway);
    const hook = await listen(t, webhooks);
    const start = async () => {
        const { challenge } = await (await post('/session/challenge', {})).json();
        state.expectedHash = createHash('sha256').update(challenge + ':' + installId).digest('hex');
        return (await post('/session', { platform: 'android', installId, challenge, integrityToken: 'integrity-ok', purchaseToken: 'play-token-w' })).json();
    };
    state.play.set('play-token-w', {
        subscriptionState: 'SUBSCRIPTION_STATE_ACTIVE', acknowledgementState: 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',
        lineItems: [{ productId: 'amk_plus', expiryTime: new Date(state.now + day).toISOString() }],
    });
    assert.equal((await start()).tier, 'plus');
    state.play.set('play-token-w', { ...state.play.get('play-token-w'), subscriptionState: 'SUBSCRIPTION_STATE_EXPIRED' });
    state.now += 2 * day;
    const data = Buffer.from(JSON.stringify({
        packageName: 'com.emili.adaptivekeyboard', eventTimeMillis: String(state.now),
        subscriptionNotification: { notificationType: 13, purchaseToken: 'play-token-w', subscriptionId: 'amk_plus' },
    })).toString('base64');
    assert.equal((await hook('/google/rtdn', { message: { data, messageId: 'm1' } }, { Authorization: 'Bearer push-ok' })).status, 204);
    const lapsed = await start();
    assert.equal(lapsed.tier, 'free');
    assert.deepEqual(lapsed.offers, []);
    state.now += 30 * day;
    assert.deepEqual((await start()).offers, ['winback-199', 'family-winback-399']);
});

test('store notifications revoke refunds, ignore duplicates and stale events, and need push auth', async t => {
    const { gateway, state, webhooks, store } = world();
    const post = await listen(t, gateway);
    const hook = await listen(t, webhooks);
    state.transactions.set('apple.tx.n1', plusTransaction('5001', state.now + 20 * day));
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.n1', transaction: 'apple.tx.n1' })).json()).tier, 'plus');
    const refund = {
        notificationUUID: 'uuid-refund', notificationType: 'REFUND', signedDate: state.now + 1000,
        transaction: plusTransaction('5001', state.now + 20 * day, { revocationDate: state.now }), renewal: null,
    };
    state.notifications.set('apple.notification.refund', refund);
    assert.equal((await hook('/apple/notifications', { signedPayload: 'apple.notification.refund' })).status, 200);
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.n1' })).json()).tier, 'free');
    // An older renewal notification arriving late does not restore Plus.
    state.notifications.set('apple.notification.old', {
        notificationUUID: 'uuid-old', notificationType: 'DID_RENEW', signedDate: state.now - day,
        transaction: plusTransaction('5001', state.now + 20 * day), renewal: null,
    });
    assert.equal((await hook('/apple/notifications', { signedPayload: 'apple.notification.old' })).status, 200);
    assert.equal((await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.n1' })).json()).tier, 'free');
    // A replayed notification id is acknowledged without being applied again.
    const writes = store.documents.size;
    assert.equal((await hook('/apple/notifications', { signedPayload: 'apple.notification.refund' })).status, 200);
    assert.equal(store.documents.size, writes);
    assert.equal((await hook('/apple/notifications', { signedPayload: 'apple.notification.unsigned' })).status, 401);
    assert.equal((await hook('/apple/notifications', { signedPayload: 'nope' })).status, 400);
    assert.equal((await hook('/google/rtdn', { message: { data: '' } }, { Authorization: 'Bearer forged' })).status, 401);
    // Voided Play purchases are revoked.
    const voided = Buffer.from(JSON.stringify({
        packageName: 'com.emili.adaptivekeyboard', eventTimeMillis: String(state.now), voidedPurchaseNotification: { purchaseToken: 'play-token-v' },
    })).toString('base64');
    assert.equal((await hook('/google/rtdn', { message: { data: voided, messageId: 'm2' } }, { Authorization: 'Bearer push-ok' })).status, 204);
    const doc = store.documents.get('projects/test-project/databases/(default)/documents/amk-purchases/' + playKey('play-token-v'));
    assert.equal(doc.fields.state.stringValue, 'revoked');
    // The translation gateway does not serve webhook routes.
    assert.equal((await post('/apple/notifications', { signedPayload: 'apple.notification.refund' })).status, 404);
});

test('Play Integrity verdicts must match package, certificate, licence, device, hash and time', async () => {
    const now = Date.parse('2026-12-10T12:00:00Z');
    let verdict;
    const check = playIntegrity({
        packageName: 'com.emili.adaptivekeyboard', certificates: ['cert-ok'], accessToken: async () => 'token', clock: () => now,
        send: async () => Response.json({ tokenPayloadExternal: verdict }),
    });
    const good = () => ({
        requestDetails: { requestPackageName: 'com.emili.adaptivekeyboard', requestHash: 'hash', timestampMillis: String(now - 1000) },
        appIntegrity: { appRecognitionVerdict: 'PLAY_RECOGNIZED', packageName: 'com.emili.adaptivekeyboard', certificateSha256Digest: ['cert-ok'] },
        deviceIntegrity: { deviceRecognitionVerdict: ['MEETS_DEVICE_INTEGRITY'] },
        accountDetails: { appLicensingVerdict: 'LICENSED' },
    });
    verdict = good();
    assert.equal(await check('t', 'hash'), true);
    assert.equal(await check('t', 'other-hash'), false);
    for (const change of [
        v => { v.appIntegrity.certificateSha256Digest = ['resigned']; },
        v => { v.appIntegrity.appRecognitionVerdict = 'UNRECOGNIZED_VERSION'; },
        v => { v.accountDetails.appLicensingVerdict = 'UNLICENSED'; },
        v => { v.deviceIntegrity.deviceRecognitionVerdict = []; },
        v => { v.requestDetails.timestampMillis = String(now - 121000); },
        v => { v.requestDetails.requestPackageName = 'com.example.clone'; },
    ]) {
        verdict = good();
        change(verdict);
        assert.equal(await check('t', 'hash'), false);
    }
    assert.throws(() => playIntegrity({ packageName: 'p', certificates: [], accessToken: async () => 't' }));
});

test('Pub/Sub push tokens are verified against Google keys, audience and push account', async () => {
    const { privateKey, publicKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
    const now = Date.parse('2026-12-10T12:00:00Z');
    const jwk = { ...publicKey.export({ format: 'jwk' }), kid: 'k1', alg: 'RS256' };
    const auth = googlePushAuth({
        audience: 'https://hooks.example/google/rtdn', email: 'push@test.iam.gserviceaccount.com', clock: () => now,
        send: async () => Response.json({ keys: [jwk] }),
    });
    const jwt = (claims, kid = 'k1') => {
        const encode = value => Buffer.from(JSON.stringify(value)).toString('base64url');
        const input = encode({ alg: 'RS256', kid, typ: 'JWT' }) + '.' + encode(claims);
        return 'Bearer ' + input + '.' + sign('RSA-SHA256', Buffer.from(input), privateKey).toString('base64url');
    };
    const claims = {
        iss: 'https://accounts.google.com', aud: 'https://hooks.example/google/rtdn', email: 'push@test.iam.gserviceaccount.com',
        email_verified: true, iat: now / 1000 - 10, exp: now / 1000 + 3000,
    };
    assert.equal(await auth(jwt(claims)), true);
    assert.equal(await auth(jwt({ ...claims, aud: 'https://other.example' })), false);
    assert.equal(await auth(jwt({ ...claims, email: 'attacker@example.com' })), false);
    assert.equal(await auth(jwt({ ...claims, exp: now / 1000 - 1 })), false);
    assert.equal(await auth(jwt(claims, 'unknown')), false);
    assert.equal(await auth(jwt(claims).slice(0, -4) + 'AAAA'), false);
    assert.equal(await auth(undefined), false);
});

test('the Apple webhook limits each address but never Apple', async t => {
    const { webhooks } = world();
    const hook = await listen(t, webhooks);
    const from = address => hook('/apple/notifications', { signedPayload: 'apple.notification.unsigned' }, { 'X-Forwarded-For': address });
    for (let i = 0; i < 20; i++) assert.equal((await from('198.51.100.4')).status, 401);
    assert.equal((await from('198.51.100.4')).status, 429);
    assert.equal((await from('203.0.113.9')).status, 401);
    for (let i = 0; i < 25; i++) assert.equal((await from('17.58.0.1')).status, 401);
});

test('D4: only successful Owl phrase translations count; failures, retries and note lookups do not', async t => {
    const { gateway } = world();
    const post = await listen(t, gateway);
    const session = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.d4' })).json();
    assert.equal(session.remaining, 30);
    const send = (text, extra = {}) => post('/translate', { text, source: 'es', target: 'en', ...extra }, { Authorization: 'Bearer ' + session.token });
    // Provider failures and unusable answers give the phrase back, however often they are retried.
    for (let i = 0; i < 3; i++) assert.equal((await send('provider-down')).status, 502);
    assert.equal((await send('empty-answer')).status, 502);
    const ok = await send('hola');
    assert.equal(ok.status, 200);
    assert.equal(ok.headers.get('x-amk-remaining'), '29', 'only the successful translation counted');
    // Dictionary-note lookups count towards the character limits only, never the phrase allowance.
    const note = await send('dictionary note', { kind: 'note' });
    assert.equal(note.status, 200);
    assert.equal(note.headers.get('x-amk-remaining'), null);
    assert.equal((await send('hola', { kind: 'other' })).status, 400);
    const after = await (await post('/session', { platform: 'ios', appTransaction: 'apple.download.d4' })).json();
    assert.equal(after.remaining, 29);
});
