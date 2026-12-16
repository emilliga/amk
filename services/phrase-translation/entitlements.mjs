import { createHash, createPublicKey, randomBytes, timingSafeEqual, verify as verifySignature } from 'node:crypto';

// One product on both stores. Apple's product id; Google's subscription id (base plan `monthly`).
export const plusProducts = Object.freeze({
    ios: 'amk_plus_monthly', android: 'amk_plus',
    // AMK Plus Family: Apple Family Sharing is on for this product only; Android shares through AMK invite codes.
    iosFamily: 'amk_plus_family_monthly', androidFamily: 'amk_plus_family',
});
export const familyProducts = new Set([plusProducts.iosFamily, plusProducts.androidFamily]);
export const iosProducts = new Set([plusProducts.ios, plusProducts.iosFamily]);
export const androidProducts = new Set([plusProducts.android, plusProducts.androidFamily]);
export const familySeats = 5; // members besides the purchaser, as Apple Family Sharing allows
const entitled = new Set(['active', 'grace']);
const day = 86400000;
export const rebindInterval = 7 * day;
export const attestationInterval = 7 * day;
export const refreshLifetime = 30 * day;
const refreshPattern = /^((?:store|play)-[a-f0-9]{32})\.([A-Za-z0-9_-]{43})$/;

export const playKey = purchaseToken => 'android-' + createHash('sha256').update(purchaseToken).digest('hex');
// Sandbox and production transaction ids are separate key spaces.
export const appleKey = (environment, originalTransactionId) =>
    'ios-' + (environment === 'Sandbox' ? 'sandbox' : 'production') + '-' + originalTransactionId;
const sha256 = value => createHash('sha256').update(value).digest();

export function purchaseTier(purchase, uid, now) {
    return purchase && purchase.uid === uid && entitled.has(purchase.state) && purchase.expiresAt > now ? 'plus' : 'free';
}
export function familyMembers(family) {
    try { const list = JSON.parse(family?.members ?? '[]'); return Array.isArray(list) ? list : []; } catch { return []; }
}

// Apple's signed transaction plus, from notifications, its signed renewal info.
export function appleState(transaction, renewal, now, signedDate = transaction.signedDate) {
    let expiresAt = Number(transaction.expiresDate) || 0;
    let state = expiresAt > now ? 'active' : 'expired';
    if (transaction.revocationDate) state = 'revoked';
    else if (state === 'expired' && Number(renewal?.gracePeriodExpiresDate) > now) {
        state = 'grace';
        expiresAt = Number(renewal.gracePeriodExpiresDate);
    } else if (state === 'expired' && renewal?.isInBillingRetryPeriod) state = 'hold';
    return {
        platform: 'ios', product: transaction.productId, state, expiresAt, updatedAt: Number(signedDate) || now,
        environment: transaction.environment === 'Sandbox' ? 'Sandbox' : 'Production',
    };
}

const playStates = {
    SUBSCRIPTION_STATE_ACTIVE: 'active',
    SUBSCRIPTION_STATE_CANCELED: 'active', // Cancelled subscriptions stay entitled until expiryTime.
    SUBSCRIPTION_STATE_IN_GRACE_PERIOD: 'grace',
    SUBSCRIPTION_STATE_ON_HOLD: 'hold',
    SUBSCRIPTION_STATE_PAUSED: 'hold',
    SUBSCRIPTION_STATE_PENDING: 'pending',
    SUBSCRIPTION_STATE_EXPIRED: 'expired',
    SUBSCRIPTION_STATE_PENDING_PURCHASE_CANCELED: 'expired',
};

// A Play Developer API SubscriptionPurchaseV2 resource. Licence-tester purchases (testPurchase) count as Sandbox.
export function playState(purchase, now, eventTime = now) {
    const item = purchase.lineItems?.find(line => androidProducts.has(line.productId));
    let expiresAt = Date.parse(item?.expiryTime ?? '') || 0;
    const state = item ? playStates[purchase.subscriptionState] ?? 'expired' : 'expired';
    // Grace lasts at most 7 days; RTDN reports recovery or hold. Never cut a user off mid-grace.
    if (state === 'grace') expiresAt = Math.max(expiresAt, now + day);
    return {
        platform: 'android', product: item?.productId ?? plusProducts.android, state, expiresAt, updatedAt: Number(eventTime) || now,
        environment: purchase.testPurchase ? 'Sandbox' : 'Production',
    };
}

function encode(value) {
    return Object.fromEntries(Object.entries(value).map(([key, field]) => [key,
        field === null || field === undefined ? { nullValue: null }
            : typeof field === 'number' ? { integerValue: String(Math.trunc(field)) } : { stringValue: String(field) }]));
}

function decode(fields = {}) {
    return Object.fromEntries(Object.entries(fields).map(([key, field]) => [key,
        'integerValue' in field ? Number(field.integerValue) : 'stringValue' in field ? field.stringValue : null]));
}

/**
 * Small Firestore REST client: reads, and atomic read-modify-write across documents. Entitlements use their own
 * named database (e.g. `entitlements`), so the webhook services' IAM condition can exclude the quota counters.
 */
export function firestoreDocuments({ project, database: databaseId = '(default)', accessToken, send = fetch }) {
    if (!/^(?:\(default\)|[a-z][a-z0-9-]{2,62})$/.test(databaseId)) throw new Error('Configure a valid Firestore database id');
    const database = 'projects/' + project + '/databases/' + databaseId;
    const api = 'https://firestore.googleapis.com/v1/';
    async function options() {
        const signal = AbortSignal.timeout(5000);
        return { signal, redirect: 'error', headers: { Authorization: 'Bearer ' + await accessToken(signal), 'Content-Type': 'application/json' } };
    }
    async function read(name, request) {
        const response = await send(api + name, request);
        if (response.status === 404) return { value: null, precondition: { exists: false } };
        if (!response.ok) throw new Error('Document read failed');
        const doc = await response.json();
        if (typeof doc.updateTime !== 'string' || !doc.updateTime) throw new Error('Document state is invalid');
        return { value: decode(doc.fields), precondition: { updateTime: doc.updateTime } };
    }
    const name = path => database + '/documents/' + path;
    return {
        async get(path) {
            return (await read(name(path), await options())).value;
        },
        // change(values) returns the new value per path, or undefined to leave that document alone.
        async update(paths, change) {
            const request = await options();
            for (let attempt = 0; attempt < 5; attempt++) {
                const current = await Promise.all(paths.map(path => read(name(path), request)));
                const next = change(current.map(({ value }) => value));
                const writes = paths.flatMap((path, index) => next[index] === undefined ? [] : [{
                    update: { name: name(path), fields: encode(next[index]) },
                    currentDocument: current[index].precondition,
                }]);
                if (!writes.length) return false;
                const response = await send(api + database + '/documents:commit', { ...request, method: 'POST', body: JSON.stringify({ writes }) });
                if (response.ok) return true;
                const failure = await response.json();
                if (!['ALREADY_EXISTS', 'FAILED_PRECONDITION', 'ABORTED'].includes(failure.error?.status)) throw new Error('Document write failed');
            }
            throw new Error('Documents are busy');
        },
    };
}

/**
 * amk-purchases/{key}: verified store state, owned by at most one uid at a time.
 * amk-users/{uid}: the purchase that entitles the uid, plus its refresh credential (hash only) and founder slot.
 * amk-founders/counter: {count}, the founder Plus slots given so far.
 */
export function entitlementStore(documents, clock = Date.now) {
    const purchasePath = key => 'amk-purchases/' + key;
    const userPath = uid => 'amk-users/' + uid;
    const familyPath = key => 'amk-families/' + key;
    return {
        /**
         * The uid's tier: 'plus' (individual), 'family' (family purchaser, an Apple Family Sharing member holding a seat,
         * or an invited member of a family whose purchase is entitled) or 'free'. Family members are re-checked against
         * the family's seat list and the purchaser's record on every call, so removal or a refund ends access at the
         * next token (at most one hour).
         */
        async tier(uid) {
            const now = clock();
            const user = await documents.get(userPath(uid));
            const result = { tier: 'free', lapsedAt: null, purchase: user?.purchase ?? null, environment: null, family: null, founder: user?.founder ?? null };
            if (user?.purchase) {
                const purchase = await documents.get(purchasePath(user.purchase));
                const own = purchaseTier(purchase, uid, now);
                if (own === 'plus' && purchase.family) {
                    // An Apple Family Sharing member record: needs a seat, and the purchaser's record must not be refunded.
                    const family = await documents.get(familyPath(purchase.family));
                    const owner = family?.ownerPurchase ? await documents.get(purchasePath(family.ownerPurchase)) : null;
                    if (familyMembers(family).some(member => member.u === uid) && !['revoked', 'replaced'].includes(owner?.state)) {
                        return { ...result, tier: 'family', environment: purchase.environment ?? null, family: purchase.family };
                    }
                } else if (own === 'plus') {
                    const isFamily = familyProducts.has(purchase.product);
                    return { ...result, tier: isFamily ? 'family' : 'plus', environment: purchase.environment ?? null, family: isFamily ? user.purchase : null };
                }
                // Lapsed: owned and no longer entitled (expired, on hold, or past expiry), but not refunded or replaced.
                const lapsed = own === 'free' && purchase?.uid === uid && !purchase.family && !['revoked', 'replaced', 'pending'].includes(purchase.state);
                result.lapsedAt = lapsed ? purchase.expiresAt : null;
                result.environment = purchase?.environment ?? null;
            }
            if (user?.family) {
                const family = await documents.get(familyPath(user.family));
                const owner = family?.ownerPurchase ? await documents.get(purchasePath(family.ownerPurchase)) : null;
                if (familyMembers(family).some(member => member.u === uid) && owner && familyProducts.has(owner.product) &&
                    purchaseTier(owner, owner.uid, now) === 'plus') {
                    return { ...result, tier: 'family', environment: owner.environment ?? null, family: user.family };
                }
            }
            return result;
        },
        /**
         * Records store state and, with a uid, tries to give the purchase to that uid. Ownership moves only when
         * the store account token on the purchase matches the uid's (`matches === true`), when an unowned purchase
         * carries no account token (`matches === null`, e.g. a code redeemed in the store), or, with `rebindAfter`
         * (Android reinstalls get a new uid), at most once per interval. Returns whether the uid owns it.
         */
        async record(key, state, uid, { matches = null, rebindAfter = null } = {}) {
            const paths = uid ? [purchasePath(key), userPath(uid)] : [purchasePath(key)];
            let owned = false;
            await documents.update(paths, ([purchase, user]) => {
                const now = clock();
                const owner = purchase?.uid ?? null;
                let nextOwner = owner;
                let reboundAt = purchase?.reboundAt ?? 0;
                let generation = purchase?.generation ?? 0;
                if (uid && owner !== uid) {
                    const rebind = owner && rebindAfter !== null && now - reboundAt >= rebindAfter;
                    if (matches === true || (!owner && matches === null) || rebind) {
                        nextOwner = uid;
                        generation++;
                        if (owner && matches !== true) reboundAt = now;
                    }
                }
                owned = Boolean(uid) && nextOwner === uid;
                const stale = purchase && purchase.updatedAt > state.updatedAt;
                const base = stale ? purchase : state;
                const changed = !stale || nextOwner !== owner;
                const nextPurchase = changed ? { ...base, uid: nextOwner, reboundAt, generation } : undefined;
                if (!uid) return [nextPurchase];
                const result = nextPurchase ?? purchase;
                const point = owned && user?.purchase !== key && (!user?.purchase || purchaseTier(result, uid, now) === 'plus');
                return [nextPurchase, point ? { ...user, purchase: key } : undefined];
            });
            return owned;
        },
        /**
         * Gives the uid founder Plus slot n (1..limit) for good, or returns its existing slot; null when the slots
         * are gone. The counter and the user record change in one commit with update-time preconditions, so two
         * sessions racing for the last slot cannot both take it, and one uid never takes two.
         */
        async claimFounder(uid, limit) {
            let slot = null;
            await documents.update(['amk-founders/counter', userPath(uid)], ([counter, user]) => {
                slot = user?.founder ?? null;
                const used = counter?.count ?? 0;
                if (slot !== null || used >= limit) return [undefined, undefined];
                slot = used + 1;
                const now = clock();
                return [{ count: slot, updatedAt: now }, { ...user, founder: slot, founderAt: now }];
            });
            return slot;
        },
        /** A new refresh credential `<uid>.<secret>`; only its hash is stored. `attested` marks a store proof check. */
        // environment: the iOS download's App Store environment, kept so a refresh still knows a TestFlight session.
        async issueRefresh(uid, plat, environment = null) {
            const secret = randomBytes(32).toString('base64url');
            const now = clock();
            await documents.update([userPath(uid)], ([user]) => [{
                ...user, plat, downloadEnvironment: environment, refreshHash: sha256(secret).toString('hex'), refreshPrev: null, rotatedAt: now,
                refreshExpires: now + refreshLifetime, attestedAt: now,
            }]);
            return uid + '.' + secret;
        },
        /**
         * Rotates a refresh credential. Returns {uid, plat, environment, refresh}, 'reattest' (store proof older than 7 days),
         * 'race' (another process of the same app rotated it a moment ago), or null. Reusing an older credential
         * revokes the chain, so a copied credential stops working for everyone.
         */
        async useRefresh(credential) {
            const match = typeof credential === 'string' ? refreshPattern.exec(credential) : null;
            if (!match || Buffer.from(match[2], 'base64url').toString('base64url') !== match[2]) return null;
            const [, uid, secret] = match;
            const presented = sha256(secret);
            const fresh = randomBytes(32).toString('base64url');
            let outcome = null;
            await documents.update([userPath(uid)], ([user]) => {
                const now = clock();
                const same = hex => typeof hex === 'string' && hex.length === 64 && timingSafeEqual(Buffer.from(hex, 'hex'), presented);
                outcome = null;
                if (!user) return [undefined];
                if (same(user.refreshHash)) {
                    if (!(user.refreshExpires > now)) return [undefined];
                    if (now - (user.attestedAt ?? 0) > attestationInterval) { outcome = 'reattest'; return [undefined]; }
                    outcome = { uid, plat: user.plat, environment: user.downloadEnvironment ?? null, refresh: uid + '.' + fresh };
                    return [{ ...user, refreshPrev: user.refreshHash, refreshHash: sha256(fresh).toString('hex'), rotatedAt: now, refreshExpires: now + refreshLifetime }];
                }
                if (same(user.refreshPrev)) {
                    if (now - (user.rotatedAt ?? 0) < 60000) { outcome = 'race'; return [undefined]; }
                    return [{ ...user, refreshHash: null, refreshPrev: null }];
                }
                return [undefined];
            });
            return outcome;
        },
        // Store notification ids already processed (Apple notificationUUID, Pub/Sub messageId).
        async seen(id) {
            return Boolean(await documents.get('amk-notifications/' + id));
        },
        async markSeen(id) {
            await documents.update(['amk-notifications/' + id], ([prior]) => [prior ? undefined : { at: clock() }]);
        },
    };
}

/**
 * Reads a Play subscription, acknowledges a new purchase, marks an upgraded-from token replaced and records the
 * state. With a uid, ownership follows obfuscatedExternalAccountId == accountToken(uid), or a reinstall rebind at
 * most once per 7 days. Returns {known, owned}; known is false when the token is not an AMK Plus purchase.
 */
export function playSync({ play, entitlements, accountToken, clock = Date.now }) {
    return async (purchaseToken, uid, eventTime) => {
        const purchase = await play.subscription(purchaseToken);
        const item = purchase?.lineItems?.find(line => androidProducts.has(line.productId));
        if (!item) return { known: false, owned: false };
        const now = clock();
        const state = playState(purchase, now, eventTime);
        if (purchase.acknowledgementState === 'ACKNOWLEDGEMENT_STATE_PENDING' && entitled.has(state.state)) {
            await play.acknowledge(item.productId, purchaseToken);
        }
        if (typeof purchase.linkedPurchaseToken === 'string' && purchase.linkedPurchaseToken) {
            await entitlements.record(playKey(purchase.linkedPurchaseToken),
                { platform: 'android', product: item.productId, state: 'replaced', expiresAt: 0, updatedAt: state.updatedAt, environment: state.environment });
        }
        const account = purchase.externalAccountIdentifiers?.obfuscatedExternalAccountId;
        const matches = !uid || typeof account !== 'string' || !account ? null : account === accountToken(uid);
        const owned = await entitlements.record(playKey(purchaseToken), state, uid, { matches, rebindAfter: rebindInterval });
        return { known: true, owned, product: item.productId, key: playKey(purchaseToken) };
    };
}

export function playDeveloper({ packageName, accessToken, send = fetch }) {
    const base = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications/' + encodeURIComponent(packageName) + '/purchases/';
    async function call(url, method = 'GET') {
        const signal = AbortSignal.timeout(8000);
        return send(url, {
            method, signal, redirect: 'error',
            headers: { Authorization: 'Bearer ' + await accessToken(signal), 'Content-Type': 'application/json' },
            ...(method === 'POST' ? { body: '{}' } : {}),
        });
    }
    return {
        async subscription(purchaseToken) {
            const response = await call(base + 'subscriptionsv2/tokens/' + encodeURIComponent(purchaseToken));
            if ([400, 404, 410].includes(response.status)) return null;
            if (!response.ok) throw new Error('Play subscription unavailable');
            return response.json();
        },
        async acknowledge(productId, purchaseToken) {
            const response = await call(base + 'subscriptions/' + encodeURIComponent(productId) + '/tokens/' +
                encodeURIComponent(purchaseToken) + ':acknowledge', 'POST');
            if (!response.ok) throw new Error('Play acknowledgement failed');
        },
    };
}

// Standard Play Integrity request. The app sets requestHash to SHA-256(server challenge + ":" + install id),
// so a verdict cannot be replayed later or moved to another install id. certificates: the release
// signing certificate SHA-256 digests (base64url, as Play reports them).
export function playIntegrity({ packageName, certificates, accessToken, send = fetch, clock = Date.now, maxAge = 120000 }) {
    if (!Array.isArray(certificates) || !certificates.length || certificates.some(value => typeof value !== 'string' || !value)) {
        throw new Error('Configure AMK_PLAY_CERT_DIGESTS');
    }
    const url = 'https://playintegrity.googleapis.com/v1/' + encodeURIComponent(packageName) + ':decodeIntegrityToken';
    return async (integrityToken, requestHash) => {
        const signal = AbortSignal.timeout(8000);
        const response = await send(url, {
            method: 'POST', signal, redirect: 'error',
            headers: { Authorization: 'Bearer ' + await accessToken(signal), 'Content-Type': 'application/json' },
            body: JSON.stringify({ integrity_token: integrityToken }),
        });
        if (response.status === 400) return false;
        if (!response.ok) throw new Error('Play Integrity unavailable');
        const verdict = (await response.json()).tokenPayloadExternal;
        const details = verdict?.requestDetails;
        return details?.requestPackageName === packageName && details.requestHash === requestHash &&
            Math.abs(clock() - Number(details.timestampMillis)) <= maxAge &&
            verdict.appIntegrity?.appRecognitionVerdict === 'PLAY_RECOGNIZED' &&
            verdict.appIntegrity.packageName === packageName &&
            Array.isArray(verdict.appIntegrity.certificateSha256Digest) &&
            verdict.appIntegrity.certificateSha256Digest.some(digest => certificates.includes(digest)) &&
            Array.isArray(verdict.deviceIntegrity?.deviceRecognitionVerdict) &&
            verdict.deviceIntegrity.deviceRecognitionVerdict.includes('MEETS_DEVICE_INTEGRITY') &&
            verdict.accountDetails?.appLicensingVerdict === 'LICENSED';
    };
}

// Pub/Sub push requests carry a Google-signed OIDC token for the configured push service account.
export function googlePushAuth({ audience, email, send = fetch, clock = Date.now }) {
    let keys = new Map();
    let fetchedAt = -Infinity;
    async function key(kid) {
        if (!keys.has(kid) && clock() - fetchedAt > 60000) {
            fetchedAt = clock();
            const response = await send('https://www.googleapis.com/oauth2/v3/certs', { redirect: 'error', signal: AbortSignal.timeout(5000) });
            if (!response.ok) throw new Error('Google keys unavailable');
            const { keys: list } = await response.json();
            keys = new Map(list.filter(jwk => jwk.kty === 'RSA').map(jwk => [jwk.kid, createPublicKey({ key: jwk, format: 'jwk' })]));
        }
        return keys.get(kid);
    }
    return async authorization => {
        const parts = typeof authorization === 'string' && authorization.startsWith('Bearer ') ? authorization.slice(7).split('.') : [];
        if (parts.length !== 3) return false;
        let header, claims;
        try {
            header = JSON.parse(Buffer.from(parts[0], 'base64url').toString('utf8'));
            claims = JSON.parse(Buffer.from(parts[1], 'base64url').toString('utf8'));
        } catch {
            return false;
        }
        if (header?.alg !== 'RS256' || typeof header.kid !== 'string') return false;
        const publicKey = await key(header.kid);
        if (!publicKey || !verifySignature('RSA-SHA256', Buffer.from(parts[0] + '.' + parts[1]), publicKey, Buffer.from(parts[2], 'base64url'))) return false;
        const now = clock() / 1000;
        return ['accounts.google.com', 'https://accounts.google.com'].includes(claims.iss) && claims.aud === audience &&
            claims.email === email && claims.email_verified === true && claims.exp > now && claims.iat <= now + 300;
    };
}
