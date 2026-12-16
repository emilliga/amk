import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { listenForFetch } from './test-listen.mjs';
import { phraseServer } from './server.mjs';
import { entitlementWebhooks } from './webhooks.mjs';
import { firestoreQuota } from './quota.mjs';
import { trialCodes } from './trials.mjs';
import { sessionTokens } from './session.mjs';
import { entitlementStore, firestoreDocuments } from './entitlements.mjs';
import { familyStore } from './family.mjs';

const day = 86400000;
const hour = 3600000;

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

function world({ limits = {}, rates = {} } = {}) {
    const state = { now: Date.parse('2026-12-10T12:00:00Z'), transactions: new Map(), notifications: new Map(), play: new Map() };
    const clock = () => state.now;
    const store = mockFirestore();
    const access = async () => 'mock-token';
    const documents = firestoreDocuments({ project: 'test-project', accessToken: access, send: store.send });
    const entitlements = entitlementStore(documents, clock);
    const family = familyStore(documents, clock);
    const trials = trialCodes({ secret: Buffer.alloc(32, 3).toString('base64url'), verifyDownload: async jws => jws.startsWith('apple.download.') ? 'Production:' + jws.slice(15) : null });
    const apple = {
        verifyTransaction: async jws => state.transactions.get(jws) ?? null,
        verifyNotification: async jws => state.notifications.get(jws) ?? null,
    };
    const play = { subscription: async token => state.play.get(token) ?? null, acknowledge: async () => {} };
    const integrity = async (token, hash) => token === 'integrity-ok' && hash === state.expectedHash;
    const gateway = phraseServer({
        codes: { tester: 'T'.repeat(43) }, translate: async () => 'ok', clock,
        reserve: firestoreQuota({ project: 'test-project', accessToken: access, send: store.send, limits }),
        trials, sessions: sessionTokens({ keys: { v1: Buffer.alloc(32, 1).toString('base64url') }, activeKid: 'v1', clock }),
        entitlements, family, apple, play, integrity,
        rates: { identity: 1000, global: 1000, trialAddress: 1000, trialGlobal: 1000, ...rates },
    });
    const webhooks = entitlementWebhooks({
        entitlements, family, apple, play, clock, packageName: 'com.emili.adaptivekeyboard',
        pushAuth: async authorization => authorization === 'Bearer push-ok',
    });
    return { state, gateway, webhooks, trials };
}

const familyTransaction = (state, extra = {}) => ({
    originalTransactionId: '9001', productId: 'amk_plus_family_monthly', expiresDate: state.now + 20 * day,
    signedDate: state.now - day, environment: 'Production', inAppOwnershipType: 'PURCHASED', ...extra,
});

// An iOS session; with a transaction id registered in state.transactions.
async function ios(post, download, transaction) {
    const body = { platform: 'ios', appTransaction: 'apple.download.' + download };
    if (transaction) body.transaction = transaction;
    return (await post('/session', body)).json();
}

// The purchaser of an Android family subscription.
async function androidOwner(post, state, trials) {
    const installId = Buffer.alloc(32, 7).toString('base64url');
    state.play.set('family-token', {
        subscriptionState: 'SUBSCRIPTION_STATE_ACTIVE', acknowledgementState: 'ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',
        lineItems: [{ productId: 'amk_plus_family', expiryTime: new Date(state.now + 30 * day).toISOString() }],
        externalAccountIdentifiers: { obfuscatedExternalAccountId: trials.accountToken(trials.install(installId)) },
    });
    const { challenge } = await (await post('/session/challenge', {})).json();
    state.expectedHash = createHash('sha256').update(challenge + ':' + installId).digest('hex');
    return (await post('/session', { platform: 'android', installId, challenge, integrityToken: 'integrity-ok', purchaseToken: 'family-token' })).json();
}

const auth = token => ({ Authorization: 'Bearer ' + token });
const translate = (post, token, text = 'hola') => post('/translate', { text, source: 'es', target: 'en' }, auth(token));

test('Apple Family Sharing: the purchaser plus five members, each with their own quota', async t => {
    const { gateway, state } = world({ limits: { family: { phrases: 2, characters: 1000 } } });
    const post = await listen(t, gateway);
    const organiser = await ios(post, 'organiser');
    state.transactions.set('apple.tx.owner', familyTransaction(state, { appAccountToken: organiser.accountToken }));
    const owner = await ios(post, 'organiser', 'apple.tx.owner');
    assert.equal(owner.tier, 'family');
    assert.equal(owner.remaining, 2);
    const members = [];
    for (let i = 1; i <= 6; i++) {
        state.transactions.set('apple.tx.member' + i, familyTransaction(state, { inAppOwnershipType: 'FAMILY_SHARED', transactionId: 'm' + i }));
        members.push(await ios(post, 'member' + i, 'apple.tx.member' + i));
    }
    assert.deepEqual(members.map(member => member.tier), ['family', 'family', 'family', 'family', 'family', 'free']);
    // Per-member quota: one member using up their phrases doesn't touch anyone else's.
    assert.equal((await translate(post, members[0].token)).status, 200);
    assert.equal((await translate(post, members[0].token)).status, 200);
    assert.equal((await translate(post, members[0].token)).status, 429);
    assert.equal((await translate(post, members[1].token)).status, 200);
    assert.equal((await translate(post, owner.token)).status, 200);
    const status = await (await post('/family/status', {}, auth(owner.token))).json();
    assert.equal(status.role, 'owner');
    assert.equal(status.members.length, 5);
    assert.equal(status.seatsLeft, 0);
    assert.ok(status.members.every(member => /^[a-f0-9]{12}$/.test(member.id) && member.via === 'apple'));
    assert.ok(!JSON.stringify(status).includes('store-'), 'the purchaser never sees member uids');
});

test('Apple REVOKE ends family members\' access; a refund of the purchase ends everyone\'s', async t => {
    const { gateway, webhooks, state } = world();
    const post = await listen(t, gateway);
    const hook = await listen(t, webhooks);
    const organiser = await ios(post, 'organiser');
    state.transactions.set('apple.tx.owner', familyTransaction(state, { appAccountToken: organiser.accountToken }));
    assert.equal((await ios(post, 'organiser', 'apple.tx.owner')).tier, 'family');
    state.transactions.set('apple.tx.member', familyTransaction(state, { inAppOwnershipType: 'FAMILY_SHARED' }));
    assert.equal((await ios(post, 'member', 'apple.tx.member')).tier, 'family');
    state.notifications.set('apple.n.revoke', {
        notificationUUID: 'revoke-1', notificationType: 'REVOKE', signedDate: state.now,
        transaction: familyTransaction(state, { inAppOwnershipType: 'FAMILY_SHARED', revocationDate: state.now }),
    });
    assert.equal((await hook('/apple/notifications', { signedPayload: 'apple.n.revoke' })).status, 200);
    assert.equal((await ios(post, 'member')).tier, 'free');
    assert.equal((await ios(post, 'organiser')).tier, 'family', 'a member losing access never touches the purchaser');
    // The member is shared again (a newer transaction) and reopens AMK.
    state.now += hour;
    state.transactions.set('apple.tx.member2', familyTransaction(state, { inAppOwnershipType: 'FAMILY_SHARED', signedDate: state.now }));
    assert.equal((await ios(post, 'member', 'apple.tx.member2')).tier, 'family');
    state.notifications.set('apple.n.refund', {
        notificationUUID: 'refund-1', notificationType: 'REFUND', signedDate: state.now + 1000,
        transaction: familyTransaction(state, { appAccountToken: organiser.accountToken, revocationDate: state.now }),
    });
    assert.equal((await hook('/apple/notifications', { signedPayload: 'apple.n.refund' })).status, 200);
    assert.equal((await ios(post, 'organiser')).tier, 'free');
    assert.equal((await ios(post, 'member')).tier, 'free');
});

test('Android invite codes: single use, expiring, seat-holding and limited per day', async t => {
    const { gateway, state, trials } = world();
    const post = await listen(t, gateway);
    let owner = await androidOwner(post, state, trials);
    assert.equal(owner.tier, 'family');
    const invite = async () => post('/family/invite', {}, auth(owner.token));
    const first = await (await invite()).json();
    assert.match(first.code, /^AMK-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$/);
    const alice = await ios(post, 'alice');
    assert.equal(alice.tier, 'free');
    assert.equal((await post('/family/join', { code: first.code.toLowerCase() }, auth(alice.token))).status, 200);
    assert.equal((await ios(post, 'alice')).tier, 'family');
    // Reuse by someone else, a malformed code and a made-up code all look the same.
    const bob = await ios(post, 'bob');
    for (const code of [first.code, 'AMK-AAAA', 'AMK-ZZZZ-ZZZZ-ZZZZ-ZZZZ', 42]) {
        assert.equal((await post('/family/join', { code }, auth(bob.token))).status, 404);
    }
    // The purchaser can't use their own invite.
    const own = await (await invite()).json();
    assert.equal((await post('/family/join', { code: own.code }, auth(owner.token))).status, 409);
    // Open invites hold seats: 1 member + 4 open invites = 5, so the next invite is refused.
    for (let i = 0; i < 3; i++) assert.equal((await invite()).status, 200);
    const full = await invite();
    assert.equal(full.status, 409);
    assert.deepEqual(await full.json(), { reason: 'full' });
    // Expired invites free their seats and can't be redeemed.
    state.now += 73 * hour;
    // Tokens last an hour, so both open new sessions after the wait.
    owner = await androidOwner(post, state, trials);
    const bobLater = await ios(post, 'bob');
    assert.equal((await post('/family/join', { code: own.code }, auth(bobLater.token))).status, 404);
    const fresh = await (await invite()).json();
    assert.equal((await post('/family/join', { code: fresh.code }, auth(bobLater.token))).status, 200);
    // At most 10 invites a day, even when they are cancelled in between.
    for (let i = 0; i < 9; i++) {
        assert.equal((await post('/family/invites/cancel', {}, auth(owner.token))).status, 200);
        assert.equal((await invite()).status, 200, 'invite ' + (i + 2) + ' of the day');
    }
    assert.equal((await post('/family/invites/cancel', {}, auth(owner.token))).status, 200);
    assert.deepEqual(await (await invite()).json(), { reason: 'limit' });
    // A cancelled invite can't be redeemed.
    state.now += day;
    owner = await androidOwner(post, state, trials);
    const cancelled = await (await invite()).json();
    await post('/family/invites/cancel', {}, auth(owner.token));
    const carol = await ios(post, 'carol');
    assert.equal((await post('/family/join', { code: cancelled.code }, auth(carol.token))).status, 404);
    // Members and free users can't create invites.
    const aliceLater = await ios(post, 'alice');
    assert.equal((await post('/family/invite', {}, auth(aliceLater.token))).status, 403);
    assert.equal((await post('/family/invite', {}, auth(carol.token))).status, 403);
});

test('guessing invite codes is rate-limited per address', async t => {
    const { gateway } = world({ rates: { trialAddress: 5 } });
    const post = await listen(t, gateway);
    // Sessions share the per-address limiter, so open one before guessing.
    const mallory = await ios(post, 'mallory');
    const guesses = [];
    for (let i = 0; i < 5; i++) guesses.push((await post('/family/join', { code: 'AMK-ABCD-EFGH-JKMN-PQR' + (i + 2) }, auth(mallory.token))).status);
    assert.deepEqual(guesses, [404, 404, 404, 404, 429], 'one /session plus four guesses use the five a minute');
});

test('removing, leaving and moving between families end access at once', async t => {
    const { gateway, state, trials } = world();
    const post = await listen(t, gateway);
    const owner = await androidOwner(post, state, trials);
    const join = async (download, ownerToken) => {
        const member = await ios(post, download);
        const { code } = await (await post('/family/invite', {}, auth(ownerToken))).json();
        assert.equal((await post('/family/join', { code }, auth(member.token))).status, 200);
        return member;
    };
    const dana = await join('dana', owner.token);
    const erin = await join('erin', owner.token);
    assert.equal((await ios(post, 'dana')).tier, 'family');
    const { members } = await (await post('/family/status', {}, auth(owner.token))).json();
    assert.equal(members.length, 2);
    assert.deepEqual(await (await post('/family/status', {}, auth(dana.token))).json(), { role: 'member', via: 'invite' });
    // Only the purchaser removes members, by the id from the status list.
    assert.equal((await post('/family/remove', { member: members[0].id }, auth(erin.token))).status, 403);
    assert.equal((await post('/family/remove', { member: 'not-an-id' }, auth(owner.token))).status, 400);
    assert.equal((await post('/family/remove', { member: members[0].id }, auth(owner.token))).status, 200);
    assert.equal((await ios(post, 'dana')).tier, 'free');
    assert.equal((await post('/family/remove', { member: members[0].id }, auth(owner.token))).status, 404);
    // A member leaves on their own.
    assert.deepEqual(await (await post('/family/leave', {}, auth(erin.token))).json(), { left: true });
    assert.equal((await ios(post, 'erin')).tier, 'free');
    // Joining a second family leaves the first.
    const second = await ios(post, 'organiser');
    state.transactions.set('apple.tx.owner', familyTransaction(state, { appAccountToken: second.accountToken }));
    const appleOwner = await ios(post, 'organiser', 'apple.tx.owner');
    const frank = await join('frank', owner.token);
    await join('frank', appleOwner.token);
    assert.equal((await ios(post, 'frank')).tier, 'family');
    assert.equal((await (await post('/family/status', {}, auth(owner.token))).json()).members.length, 0);
    assert.equal((await (await post('/family/status', {}, auth(appleOwner.token))).json()).members.length, 1);
    assert.ok(frank);
    // Apple Family Sharing members are managed in Apple's settings, not removed here.
    state.transactions.set('apple.tx.shared', familyTransaction(state, { inAppOwnershipType: 'FAMILY_SHARED' }));
    await ios(post, 'grace', 'apple.tx.shared');
    const listed = (await (await post('/family/status', {}, auth(appleOwner.token))).json()).members;
    const appleMember = listed.find(member => member.via === 'apple');
    assert.equal((await post('/family/remove', { member: appleMember.id }, auth(appleOwner.token))).status, 409);
});

test('a refunded or expired Android family subscription ends every member\'s access', async t => {
    const { gateway, webhooks, state, trials } = world();
    const post = await listen(t, gateway);
    const hook = await listen(t, webhooks);
    const owner = await androidOwner(post, state, trials);
    const henry = await ios(post, 'henry');
    const { code } = await (await post('/family/invite', {}, auth(owner.token))).json();
    await post('/family/join', { code }, auth(henry.token));
    const joined = await ios(post, 'henry');
    assert.equal(joined.tier, 'family');
    const voided = Buffer.from(JSON.stringify({
        packageName: 'com.emili.adaptivekeyboard', eventTimeMillis: String(state.now + 1000), voidedPurchaseNotification: { purchaseToken: 'family-token' },
    })).toString('base64');
    assert.equal((await hook('/google/rtdn', { message: { data: voided, messageId: 'v1' } }, { Authorization: 'Bearer push-ok' })).status, 204);
    // The keyboard's refresh (no new store proof) sees the revocation, and so does a full session.
    const refreshed = await (await post('/session/refresh', { refresh: joined.refresh })).json();
    assert.equal(refreshed.tier, 'free');
    assert.equal((await ios(post, 'henry')).tier, 'free');
});

test('an individual AMK Plus subscription cannot be shared as a family', async t => {
    const { gateway, state } = world();
    const post = await listen(t, gateway);
    const single = await ios(post, 'single');
    state.transactions.set('apple.tx.single', {
        originalTransactionId: '9100', productId: 'amk_plus_monthly', expiresDate: state.now + day, signedDate: state.now - day,
        environment: 'Production', appAccountToken: single.accountToken,
    });
    const plus = await ios(post, 'single', 'apple.tx.single');
    assert.equal(plus.tier, 'plus');
    assert.equal((await post('/family/invite', {}, auth(plus.token))).status, 403);
    state.transactions.set('apple.tx.fake-shared', {
        originalTransactionId: '9100', productId: 'amk_plus_monthly', expiresDate: state.now + day, signedDate: state.now - day,
        environment: 'Production', inAppOwnershipType: 'FAMILY_SHARED',
    });
    assert.equal((await ios(post, 'other', 'apple.tx.fake-shared')).tier, 'free');
});

test('D4: family members get the full 1,500 phrases each', async t => {
    const { gateway, state } = world();
    const post = await listen(t, gateway);
    const organiser = await ios(post, 'organiser');
    state.transactions.set('apple.tx.owner', familyTransaction(state, { appAccountToken: organiser.accountToken }));
    const owner = await ios(post, 'organiser', 'apple.tx.owner');
    assert.equal(owner.tier, 'family');
    assert.equal(owner.remaining, 1500);
    state.transactions.set('apple.tx.member', familyTransaction(state, { inAppOwnershipType: 'FAMILY_SHARED' }));
    assert.equal((await ios(post, 'member', 'apple.tx.member')).remaining, 1500);
});
