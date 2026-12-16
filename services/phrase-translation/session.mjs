import { createHash, createHmac, randomBytes, timingSafeEqual } from 'node:crypto';

export const tiers = Object.freeze(['free', 'plus', 'family']);
export const platforms = Object.freeze(['ios', 'android']);
export const uidPattern = /^(?:store|play)-[a-f0-9]{32}$/;
const kidPattern = /^[a-z0-9]{1,16}$/;
const tokenPattern = /^v2\.([A-Za-z0-9_-]{1,400})\.([A-Za-z0-9_-]{43})$/;
const challengePattern = /^([A-Za-z0-9_-]{22})\.(\d{10,13})\.([A-Za-z0-9_-]{43})$/;
const canonical = (text, bytes) => bytes.toString('base64url') === text;

function keyring(keys, activeKid) {
    if (!keys || typeof keys !== 'object' || Array.isArray(keys)) throw new Error('Configure AMK_SESSION_KEYS');
    const secrets = new Map(Object.entries(keys).map(([kid, secret]) => {
        const key = typeof secret === 'string' ? Buffer.from(secret, 'base64url') : Buffer.alloc(0);
        if (!kidPattern.test(kid) || key.length < 32 || !canonical(secret, key)) {
            throw new Error('Configure AMK_SESSION_KEYS as {kid: at least 32 random base64url bytes}');
        }
        return [kid, key];
    }));
    if (!secrets.has(activeKid)) throw new Error('Configure AMK_SESSION_KID as one of the session keys');
    return secrets;
}

/**
 * Short-lived access tokens for /translate: v2.<payload>.<HMAC-SHA256 over the encoded payload>.
 * Payload {v, uid, tier, plat, iat, exp, kid}. kid names the Secret Manager version of the key. During rotation,
 * configure the new and previous versions, make the new one active, and drop the old one after one lifetime.
 */
export function sessionTokens({ keys, activeKid, clock = Date.now, lifetime = 3600000 }) {
    const secrets = keyring(keys, activeKid);
    if (!Number.isSafeInteger(lifetime) || lifetime < 60000 || lifetime > 3600000) throw new Error('Session lifetime must be 1-60 minutes');
    const seconds = lifetime / 1000;
    const mac = (purpose, kid, body) => createHmac('sha256', secrets.get(kid)).update(purpose).update(body).digest();

    return {
        lifetime,
        issue({ uid, tier, plat }) {
            if (!uidPattern.test(uid) || !tiers.includes(tier) || !platforms.includes(plat)) throw new Error('Invalid session');
            const iat = Math.floor(clock() / 1000);
            const claims = { v: 2, uid, tier, plat, iat, exp: iat + Math.floor(seconds), kid: activeKid };
            const body = Buffer.from(JSON.stringify(claims)).toString('base64url');
            return { token: 'v2.' + body + '.' + mac('amk-session-v2:', activeKid, body).toString('base64url'), expiresAt: claims.exp * 1000 };
        },
        verify(token) {
            const match = typeof token === 'string' ? tokenPattern.exec(token) : null;
            if (!match) return null;
            const body = Buffer.from(match[1], 'base64url');
            const supplied = Buffer.from(match[2], 'base64url');
            if (!canonical(match[1], body) || !canonical(match[2], supplied)) return null;
            let claims;
            try { claims = JSON.parse(body.toString('utf8')); } catch { return null; }
            if (!claims || claims.v !== 2 || typeof claims.kid !== 'string' || !secrets.has(claims.kid)) return null;
            if (!timingSafeEqual(supplied, mac('amk-session-v2:', claims.kid, match[1]))) return null;
            const now = clock() / 1000;
            if (!Number.isSafeInteger(claims.iat) || !Number.isSafeInteger(claims.exp) || claims.exp <= now ||
                claims.exp - claims.iat > seconds || claims.iat > now + 60) return null;
            if (!uidPattern.test(claims.uid) || !tiers.includes(claims.tier) || !platforms.includes(claims.plat)) return null;
            return { uid: claims.uid, tier: claims.tier, plat: claims.plat };
        },
        // Stateless Play Integrity challenge: random nonce, issue time, MAC. Valid for maxAge.
        challenge() {
            const nonce = randomBytes(16).toString('base64url');
            const issued = String(clock());
            return nonce + '.' + issued + '.' + mac('amk-challenge-v1:', activeKid, nonce + '.' + issued).toString('base64url');
        },
        // The requestHash the app must have put in its integrity request, or null when the challenge is invalid.
        integrityHash(challenge, installId, maxAge = 120000) {
            const match = typeof challenge === 'string' ? challengePattern.exec(challenge) : null;
            if (!match) return null;
            const age = clock() - Number(match[2]);
            if (!(age >= 0 && age <= maxAge)) return null;
            const supplied = Buffer.from(match[3], 'base64url');
            if (!canonical(match[3], supplied)) return null;
            const valid = [...secrets.keys()].some(kid => timingSafeEqual(supplied, mac('amk-challenge-v1:', kid, match[1] + '.' + match[2])));
            return valid ? createHash('sha256').update(challenge + ':' + installId).digest('hex') : null;
        },
    };
}
