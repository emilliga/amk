import { createServer } from 'node:http';
import { pathToFileURL } from 'node:url';
import { appleMemberKey, familyStore } from './family.mjs';
import {
    androidProducts, appleKey, appleState, entitlementStore, firestoreDocuments, googlePushAuth, iosProducts, playDeveloper, playKey, playSync,
    plusProducts,
} from './entitlements.mjs';

const jwsPattern = /^[\w-]+\.[\w-]+\.[\w-]+$/;
const purchaseTokenPattern = /^[\w.-]{1,1024}$/;
const notificationIdPattern = /^[A-Za-z0-9-]{1,64}$/;
const bodyLimits = { '/apple/notifications': 65536, '/google/rtdn': 16384 };

/**
 * Store notifications, run as their own Cloud Run service (amk-entitlements) with a service account that only
 * writes entitlement documents. It holds no translation, quota or session-key access.
 * - POST /apple/notifications: public; App Store Server Notifications v2, JWS-verified, deduplicated on
 *   notificationUUID. With `appleStatus` configured, the current status is re-read from the App Store Server API
 *   instead of trusting notification order.
 * - POST /google/rtdn: IAM-authenticated Pub/Sub push; the OIDC token's audience and email are checked as well.
 */
// Apple delivers notifications from 17.0.0.0/8; those addresses are never throttled per address.
const fromApple = address => /^(?:::ffff:)?17\.\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(address);
export function lastForwardedAddress(req) {
    const forwarded = req.headers['x-forwarded-for'];
    const entries = typeof forwarded === 'string' ? forwarded.split(',').map(part => part.trim()).filter(Boolean) : [];
    return entries.at(-1) ?? req.socket.remoteAddress ?? 'unknown';
}

export function entitlementWebhooks({
    entitlements, family, apple, appleStatus, play, pushAuth, packageName, clock = Date.now, perMinute = 120, perAddress = 20,
    clientAddress = lastForwardedAddress,
}) {
    if (!entitlements) throw new Error('Configure the entitlement store');
    const routes = new Set();
    if (apple) routes.add('/apple/notifications');
    if (play && pushAuth && packageName) routes.add('/google/rtdn');
    // Notifications never move ownership, so no account token function is needed here.
    const syncPlay = play ? playSync({ play, entitlements, accountToken: () => null, clock }) : null;
    let minute = -1;
    let requests = 0;
    const addresses = new Map();

    async function appleNotification(signedPayload, now) {
        const notification = await apple.verifyNotification(signedPayload);
        if (!notification) return 401;
        const id = notification.notificationUUID;
        if (typeof id !== 'string' || !notificationIdPattern.test(id)) return 400;
        if (await entitlements.seen('apple-' + id)) return 200;
        let { transaction, renewal } = notification;
        if (transaction?.productId === plusProducts.iosFamily && transaction.inAppOwnershipType === 'FAMILY_SHARED') {
            // A family member's transaction. Apple doesn't say which member it is, so apply it to every Apple member
            // of the family: REVOKE ends their access, renewals extend it. A member who still has access gets it
            // back at their next full session. The purchaser's own record is never touched from here.
            const familyKey = appleKey(transaction.environment, transaction.originalTransactionId);
            let state = { ...appleState(transaction, renewal, now, notification.signedDate), family: familyKey };
            if (['REFUND', 'REVOKE'].includes(notification.notificationType)) state = { ...state, state: 'revoked' };
            for (const uid of family ? await family.appleMembers(familyKey) : []) {
                await entitlements.record(appleMemberKey(familyKey, uid), state);
            }
        } else if (transaction && iosProducts.has(transaction.productId)) {
            const current = appleStatus ? await appleStatus(transaction.originalTransactionId, transaction.environment) : null;
            if (current?.transaction) ({ transaction, renewal } = current);
            let state = appleState(transaction, renewal, now, current ? now : notification.signedDate);
            if (!current && ['REFUND', 'REVOKE'].includes(notification.notificationType)) state = { ...state, state: 'revoked' };
            await entitlements.record(appleKey(transaction.environment, transaction.originalTransactionId), state);
        }
        await entitlements.markSeen('apple-' + id);
        return 200;
    }

    async function playNotification(message, now) {
        const data = typeof message?.data === 'string' ? JSON.parse(Buffer.from(message.data, 'base64').toString('utf8')) : null;
        if (!data || data.packageName !== packageName) return 204;
        const id = typeof message.messageId === 'string' && notificationIdPattern.test(message.messageId) ? 'play-' + message.messageId : null;
        if (id && await entitlements.seen(id)) return 204;
        const eventTime = Number(data.eventTimeMillis) || now;
        const voided = data.voidedPurchaseNotification;
        const subscription = data.subscriptionNotification;
        if (typeof voided?.purchaseToken === 'string' && purchaseTokenPattern.test(voided.purchaseToken)) {
            await entitlements.record(playKey(voided.purchaseToken),
                { platform: 'android', product: plusProducts.android, state: 'revoked', expiresAt: 0, updatedAt: eventTime });
        } else if (androidProducts.has(subscription?.subscriptionId) && typeof subscription.purchaseToken === 'string' &&
            purchaseTokenPattern.test(subscription.purchaseToken)) {
            // Binding to a uid happens only when the app presents the token at /session.
            await syncPlay(subscription.purchaseToken, undefined, eventTime);
        }
        if (id) await entitlements.markSeen(id);
        return 204;
    }

    return createServer({ requestTimeout: 15000, headersTimeout: 5000 }, async (req, res) => {
        function reply(status) {
            res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' });
            res.end(status === 204 ? undefined : '{}');
        }
        const route = req.url;
        if (req.method !== 'POST' || !routes.has(route)) return reply(404);
        const now = clock();
        const current = Math.floor(now / 60000);
        if (current !== minute) { minute = current; requests = 0; addresses.clear(); }
        // Per address first (replayed genuine notifications from one host), then the overall ceiling.
        if (route === '/apple/notifications') {
            const address = clientAddress(req);
            if (!fromApple(address)) {
                const used = addresses.get(address) ?? 0;
                if (used >= perAddress || (!used && addresses.size >= 5000)) return reply(429);
                addresses.set(address, used + 1);
            }
        }
        if (++requests > perMinute) return reply(429);
        if (req.headers['content-type']?.split(';')[0] !== 'application/json') return reply(415);
        try {
            // Check the push identity before reading the body.
            if (route === '/google/rtdn' && !await pushAuth(req.headers.authorization)) return reply(401);
        } catch {
            return reply(503);
        }
        let payload;
        try {
            const chunks = [];
            let length = 0;
            for await (const chunk of req.iterator({ destroyOnReturn: false })) {
                length += chunk.length;
                if (length > bodyLimits[route]) {
                    res.setHeader('Connection', 'close');
                    return reply(413);
                }
                chunks.push(chunk);
            }
            payload = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(Buffer.concat(chunks)));
        } catch {
            return reply(400);
        }
        try {
            if (route === '/apple/notifications') {
                const signedPayload = payload?.signedPayload;
                if (typeof signedPayload !== 'string' || !jwsPattern.test(signedPayload)) return reply(400);
                return reply(await appleNotification(signedPayload, now));
            }
            return reply(await playNotification(payload?.message, now));
        } catch {
            // Never log payloads. Apple and Pub/Sub both redeliver after a failure.
            return reply(503);
        }
    });
}

function cloudIdentity(scopes) {
    let token;
    let expires = 0;
    const query = scopes ? '?scopes=' + encodeURIComponent(scopes.join(',')) : '';
    return async signal => {
        if (Date.now() >= expires) {
            const response = await fetch('http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token' + query,
                { headers: { 'Metadata-Flavor': 'Google' }, redirect: 'error', signal });
            if (!response.ok) throw new Error('Cloud identity unavailable');
            const data = await response.json();
            token = data.access_token;
            expires = Date.now() + Math.max(0, data.expires_in - 60) * 1000;
        }
        return token;
    };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
    const env = process.env;
    const project = env.GOOGLE_CLOUD_PROJECT;
    if (!/^[a-z][a-z0-9-]{4,28}[a-z0-9]$/.test(project ?? '')) throw new Error('Configure GOOGLE_CLOUD_PROJECT');
    // One route per service: the Apple one is public, the Play one is IAM-authenticated.
    if (env.AMK_WEBHOOK !== 'apple' && env.AMK_WEBHOOK !== 'play') throw new Error('Configure AMK_WEBHOOK as apple or play');
    const documents = firestoreDocuments({ project, database: env.AMK_ENTITLEMENTS_DATABASE ?? '(default)', accessToken: cloudIdentity() });
    const options = { entitlements: entitlementStore(documents), family: familyStore(documents) };
    if (env.AMK_WEBHOOK === 'apple') {
        const { appleVerifier, appleStatusClient } = await import('./apple-download.mjs');
        options.apple = appleVerifier(env.AMK_ALLOW_SANDBOX === 'true');
        if (env.AMK_APPLE_IAP_KEY) {
            options.appleStatus = appleStatusClient({ key: env.AMK_APPLE_IAP_KEY, keyId: env.AMK_APPLE_IAP_KEY_ID, issuerId: env.AMK_APPLE_ISSUER_ID });
        }
    } else {
        if (!env.AMK_PLAY_PACKAGE || !env.AMK_RTDN_AUDIENCE || !env.AMK_RTDN_PUSH_EMAIL) throw new Error('Configure AMK_PLAY_PACKAGE, AMK_RTDN_AUDIENCE and AMK_RTDN_PUSH_EMAIL');
        options.packageName = env.AMK_PLAY_PACKAGE;
        options.play = playDeveloper({ packageName: env.AMK_PLAY_PACKAGE, accessToken: cloudIdentity(['https://www.googleapis.com/auth/androidpublisher']) });
        options.pushAuth = googlePushAuth({ audience: env.AMK_RTDN_AUDIENCE, email: env.AMK_RTDN_PUSH_EMAIL });
    }
    entitlementWebhooks(options).listen(Number(env.PORT ?? 8080), '0.0.0.0');
}
