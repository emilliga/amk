import { createServer } from 'node:http';
import { timingSafeEqual } from 'node:crypto';
import { pathToFileURL } from 'node:url';
import { firestoreQuota, quotaPeriod } from './quota.mjs';
import { trialCodes } from './trials.mjs';
import { sessionTokens, uidPattern } from './session.mjs';
import {
    appleKey, appleState, entitlementStore, familyProducts, firestoreDocuments, iosProducts, playDeveloper, playIntegrity, playSync, plusProducts,
} from './entitlements.mjs';
import { appleMemberKey, familyStore } from './family.mjs';
import { providerEndpoint, translationRegions } from './providers.mjs';

// Every pack language the apps offer (owner, 1 Dec 2026: Latin and Chinese failed). The apps send their own codes;
// googleLanguage maps the two Chinese scripts to Google's codes.
export const languages = new Set(['en', 'es', 'de', 'fr', 'it', 'hu', 'pt', 'tr', 'ru', 'pl', 'nl', 'cs', 'el', 'la', 'zh-Hans', 'zh-Hant', 'ja', 'hi', 'sa', 'vi', 'ar', 'sv', 'nb', 'da', 'is', 'ca', 'th', 'nah', 'yua', 'quc', 'id', 'uk', 'qu', 'gn', 'ur', 'ko', 'bn']);
export function googleLanguage(code) {
    return code === 'zh-Hans' ? 'zh-CN' : code === 'zh-Hant' ? 'zh-TW' : code === 'nb' ? 'no' : code === 'nah' ? 'nhe' : code; // Google's Nahuatl is Eastern Huasteca (nhe)
}
const maxPhrase = 1000;
const codePattern = /^[A-Za-z0-9_-]{43}$/;
const idPattern = /^(?:store-[a-f0-9]{32}|[a-z0-9-]{1,40})$/;
const jwsPattern = /^[\w-]+\.[\w-]+\.[\w-]+$/;
const installPattern = /^[A-Za-z0-9_-]{43}$/;
const purchaseTokenPattern = /^[\w.-]{1,1024}$/;
const day = 86400000;
export const defaultRates = Object.freeze({ global: 30, identity: 10, trialGlobal: 30, trialAddress: 5 });
const bodyLimits = {
    '/translate': 8192, '/trial': 16384, '/session': 32768, '/session/challenge': 256, '/session/refresh': 512, '/offers/apple': 1024,
    '/family/status': 256, '/family/invite': 256, '/family/join': 256, '/family/leave': 256, '/family/remove': 256, '/family/invites/cancel': 256,
};
const familyRoutes = new Set(['/family/status', '/family/invite', '/family/join', '/family/leave', '/family/remove', '/family/invites/cancel']);
const memberIdPattern = /^[a-f0-9]{12}$/;

// Fixed one-minute windows keyed by pseudonymous identity or client address. Keys are never logged.
function minuteWindow(limit, maxKeys = 5000) {
    let minute = -1;
    const counts = new Map();
    return (key, now) => {
        const current = Math.floor(now / 60000);
        if (current !== minute) { minute = current; counts.clear(); }
        const used = counts.get(key) ?? 0;
        if (used >= limit || (!used && counts.size >= maxKeys)) return false;
        counts.set(key, used + 1);
        return true;
    };
}

// Cloud Run's front end appends the address it saw, so only the last X-Forwarded-For entry is trustworthy.
// Earlier entries are client-supplied. Behind a load balancer, pass a clientAddress that skips its hops.
export function lastForwardedAddress(req) {
    const forwarded = req.headers['x-forwarded-for'];
    const entries = typeof forwarded === 'string' ? forwarded.split(',').map(part => part.trim()).filter(Boolean) : [];
    return entries.at(-1) ?? req.socket.remoteAddress ?? 'unknown';
}

/**
 * Translation gateway. Store notifications run in the separate webhooks.mjs service.
 * Optional routes exist only when configured:
 * - trials: POST /trial (legacy permanent codes; refused, like the codes themselves, after legacyUntil)
 * - sessions + trials + entitlements: POST /session (iOS with `apple`; Android with `play` + `integrity`,
 *   after POST /session/challenge) returning a 1-hour access token and a rotating refresh credential, and
 *   POST /session/refresh, which renews the token without a new store proof for up to 7 days
 * - appleOffers + sessions + entitlements: POST /offers/apple
 */
export function phraseServer({
    codes, reserve, translate, trials, disabled = false, clock = Date.now,
    revoked = [], rates = {}, clientAddress = lastForwardedAddress,
    sessions, entitlements, apple, play, integrity, appleOffers, promoCampaign = false, legacyUntil = Infinity,
    sandboxPlus = [], family, testerPlusUntil = 0, plusForAllUntil = 0, founderLimit = 0, log = console.log,
}) {
    if (!codes || typeof codes !== 'object' || Array.isArray(codes)) throw new Error('Configure tester codes');
    const testers = Object.entries(codes);
    if (!testers.length || testers.some(([id, code]) => !id || id.length > 40 || /[^a-z0-9-]/.test(id) ||
        typeof code !== 'string' || code.length !== 43 || !codePattern.test(code)) ||
        new Set(testers.map(([, code]) => code)).size !== testers.length) {
        throw new Error('Configure distinct 32-byte base64url codes for the testers');
    }
    if (typeof reserve !== 'function') throw new Error('Configure the quota store');
    const revokedIds = new Set(revoked);
    if ([...revokedIds].some(id => typeof id !== 'string' || !idPattern.test(id))) throw new Error('Configure revoked identities by id');
    const limits = { ...defaultRates, ...rates };
    if (Object.values(limits).some(value => !Number.isSafeInteger(value) || value < 1)) throw new Error('Configure positive rate limits');
    if (typeof legacyUntil !== 'number' || Number.isNaN(legacyUntil)) throw new Error('Configure the legacy code end date');
    if (!Number.isSafeInteger(testerPlusUntil)) throw new Error('Configure the tester Plus end date');
    if (!Number.isSafeInteger(plusForAllUntil)) throw new Error('Configure the Plus-for-all end date');
    if (!Number.isSafeInteger(founderLimit) || founderLimit < 0 || founderLimit > 100000) throw new Error('Configure the founder Plus limit');
    const credentials = testers.map(([id, code]) => [id, Buffer.from('Bearer ' + code)]);
    const allowGlobal = minuteWindow(limits.global, 1);
    const allowIdentity = minuteWindow(limits.identity);
    const allowTrialGlobal = minuteWindow(limits.trialGlobal, 1);
    const allowTrialAddress = minuteWindow(limits.trialAddress);
    const sessionsReady = Boolean(sessions && trials && entitlements);
    // Sandbox and licence-tester purchases are free to make, so they only give Plus to configured tester uids.
    const sandboxTesters = new Set(sandboxPlus);
    const syncPlay = play && entitlements && trials ? playSync({ play, entitlements, accountToken: trials.accountToken, clock }) : null;
    const routes = new Set(['/translate']);
    if (trials) routes.add('/trial');
    if (sessionsReady) { routes.add('/session'); routes.add('/session/refresh'); }
    if (sessionsReady && play && integrity) routes.add('/session/challenge');
    if (sessionsReady && appleOffers) routes.add('/offers/apple');
    // Each route is registered by its literal path so guardrail G2b can list every route the gateway serves.
    if (sessionsReady && family) {
        routes.add('/family/status'); routes.add('/family/invite'); routes.add('/family/join');
        routes.add('/family/leave'); routes.add('/family/remove'); routes.add('/family/invites/cancel');
    }

    // Who is calling: tester code, session token, or a legacy trial code (free tier, same uid and counters).
    function identify(authorization, now) {
        const supplied = Buffer.from(authorization);
        const tester = credentials.find(([, expected]) => supplied.length === expected.length && timingSafeEqual(supplied, expected))?.[0];
        if (tester) return { id: tester, tier: 'tester' };
        if (!authorization.startsWith('Bearer ')) return null;
        const credential = authorization.slice(7);
        const session = sessions?.verify(credential);
        if (session) return { id: session.uid, tier: session.tier };
        if (now < legacyUntil && codePattern.test(credential)) {
            const id = trials?.lookup(credential);
            // App Store 1.0.1 still uses these codes; they share the Plus-for-all period.
            if (id) return { id, tier: now < plusForAllUntil ? 'plus' : 'free' };
        }
        return null;
    }

    // Developer-determined Play offers this user may see. Intro offers are decided by the stores.
    function offersFor(platform, tier, lapsedAt, now) {
        if (platform !== 'android' || tier !== 'free') return [];
        const offers = [];
        if (lapsedAt !== null && now - lapsedAt >= 30 * day) offers.push('winback-199', 'family-winback-399'); // AMK Plus €1.99 and AMK Plus Family €3.99 first month
        if (promoCampaign) offers.push('promo-199', 'family-promo-399');
        return offers;
    }

    async function entitlement(uid) {
        const current = await entitlements.tier(uid);
        if (current.tier !== 'free' && current.environment === 'Sandbox' && !sandboxTesters.has(uid)) return { ...current, tier: 'free' };
        return current;
    }

    // Closed testing: until testerPlusUntil, TestFlight downloads (Sandbox AppTransaction, never Production) and
    // Android installs that passed Play Integrity get Plus without buying it. A real purchase keeps its own tier.
    // Until plusForAllUntil (owner decision, 25 Nov 2026) every session gets Plus, App Store downloads included.
    function testerPlus(plat, environment, now) {
        if (now < plusForAllUntil) return true;
        return now < testerPlusUntil && (plat === 'android' || (plat === 'ios' && environment === 'Sandbox'));
    }

    async function sessionReply(uid, plat, environment, refresh, now) {
        const current = await entitlement(uid);
        let tier = current.tier;
        let founder = current.founder;
        // Founder Plus (owner decision, 26 Nov 2026): the first founderLimit users without a purchase keep Plus for good.
        // TestFlight and App Review downloads (Sandbox) never take a slot. A purchase is used first, so a buyer
        // takes no slot; a founder who later buys and lapses falls back to founder Plus.
        if (tier === 'free' && founder === null && founderLimit > 0 && !(plat === 'ios' && environment === 'Sandbox')) {
            founder = await entitlements.claimFounder(uid, founderLimit);
            if (founder !== null && current.founder === null) log(JSON.stringify({ severity: 'NOTICE', message: 'founder-plus slot', slot: founder, limit: founderLimit }));
        }
        if (tier === 'free' && (founder !== null || testerPlus(plat, environment, now))) tier = 'plus';
        const { lapsedAt } = current;
        const { token, expiresAt } = sessions.issue({ uid, tier, plat });
        const { month, resetOn } = quotaPeriod(now);
        const remaining = reserve.remaining ? await reserve.remaining({ tester: uid, tier, month }) : null;
        // Phrases used this month whatever the tier: the apps show AMK Plus once it reaches 30 (owner, 28 Nov 2026).
        const used = reserve.used ? await reserve.used({ tester: uid, month }) : null;
        return [200, {
            token, tier, expiresAt: new Date(expiresAt).toISOString(), remaining, used, resetOn, refresh,
            accountToken: trials.accountToken(uid), offers: offersFor(plat, tier, lapsedAt, now),
            ...(tier === 'plus' && founder !== null && current.tier === 'free' ? { founder: true } : {}),
        }];
    }

    async function startSession(payload, now) {
        let uid, environment = null;
        if (payload.platform === 'ios') {
            const download = await trials.identifyDownload(payload.appTransaction);
            uid = download?.uid;
            environment = download?.environment ?? null;
            if (!uid || revokedIds.has(uid)) return [401, {}];
            if (payload.transaction) {
                const transaction = await apple.verifyTransaction(payload.transaction);
                if (!transaction) return [401, {}];
                const familyKey = appleKey(transaction.environment, transaction.originalTransactionId);
                if (transaction.productId === plusProducts.iosFamily && transaction.inAppOwnershipType === 'FAMILY_SHARED') {
                    // An Apple Family Sharing member: their own record, keyed by family and member, and a seat counted here.
                    if (family && await family.joinApple(familyKey, uid)) {
                        await entitlements.record(appleMemberKey(familyKey, uid), { ...appleState(transaction, null, now), family: familyKey }, uid, { matches: true });
                    }
                } else if (iosProducts.has(transaction.productId)) {
                    // Ownership follows appAccountToken; a transaction bought under another uid stays with it.
                    const account = typeof transaction.appAccountToken === 'string' ? transaction.appAccountToken.toLowerCase() : null;
                    const owned = await entitlements.record(familyKey, appleState(transaction, null, now), uid,
                        { matches: account ? account === trials.accountToken(uid) : null });
                    if (owned && family && familyProducts.has(transaction.productId)) await family.ensureOwner(familyKey, uid);
                }
            }
        } else {
            const requestHash = sessions.integrityHash(payload.challenge, payload.installId);
            if (!requestHash || !await integrity(payload.integrityToken, requestHash)) return [401, {}];
            uid = trials.install(payload.installId);
            if (revokedIds.has(uid)) return [401, {}];
            if (payload.purchaseToken) {
                const synced = await syncPlay(payload.purchaseToken, uid);
                if (!synced.known) return [401, {}];
                if (synced.owned && family && familyProducts.has(synced.product)) await family.ensureOwner(synced.key, uid);
            }
        }
        return sessionReply(uid, payload.platform, environment, await entitlements.issueRefresh(uid, payload.platform, environment), now);
    }

    async function refreshSession(credential, now) {
        const outcome = await entitlements.useRefresh(credential);
        if (outcome === 'reattest') return [401, { reattest: true }];
        if (outcome === 'race') return [409, {}];
        if (!outcome || revokedIds.has(outcome.uid) || !['ios', 'android'].includes(outcome.plat)) return [401, {}];
        return sessionReply(outcome.uid, outcome.plat, outcome.environment, outcome.refresh, now);
    }

    function validSession(payload) {
        if (payload?.platform === 'ios') {
            const { appTransaction, transaction } = payload;
            return Boolean(apple) && typeof appTransaction === 'string' && jwsPattern.test(appTransaction) &&
                (transaction === undefined || (typeof transaction === 'string' && jwsPattern.test(transaction)));
        }
        if (payload?.platform === 'android') {
            const { installId, challenge, integrityToken, purchaseToken } = payload;
            return Boolean(play && integrity) && typeof installId === 'string' && installPattern.test(installId) &&
                typeof challenge === 'string' && challenge.length <= 128 &&
                typeof integrityToken === 'string' && integrityToken.length > 0 && integrityToken.length <= 8192 &&
                (purchaseToken === undefined || (typeof purchaseToken === 'string' && purchaseTokenPattern.test(purchaseToken)));
        }
        return false;
    }

    return createServer({ requestTimeout: 12000, headersTimeout: 5000 }, async (req, res) => {
        function reply(status, body, headers = {}) {
            res.writeHead(status, { 'Content-Type': 'application/json', 'Cache-Control': 'no-store', ...headers });
            res.end(JSON.stringify(body));
        }

        const route = req.url;
        if (req.method !== 'POST' || !routes.has(route)) return reply(404, {});
        if (disabled) return reply(503, {});
        const now = clock();
        let caller;
        if (route === '/translate' || route === '/offers/apple' || familyRoutes.has(route)) {
            caller = identify(req.headers.authorization ?? '', now);
            if (!caller || revokedIds.has(caller.id)) return reply(401, {});
        }
        if (req.headers['content-type']?.split(';')[0] !== 'application/json') return reply(415, {});
        let payload;
        try {
            const chunks = [];
            let length = 0;
            for await (const chunk of req.iterator({ destroyOnReturn: false })) {
                length += chunk.length;
                if (length > bodyLimits[route]) {
                    res.setHeader('Connection', 'close');
                    return reply(413, {});
                }
                chunks.push(chunk);
            }
            payload = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(Buffer.concat(chunks)));
        } catch {
            return reply(400, {});
        }

        if (route === '/trial') {
            const transaction = payload?.transaction;
            if (typeof transaction !== 'string' || !jwsPattern.test(transaction)) return reply(400, {});
            if (now >= legacyUntil) return reply(410, {});
            if (!allowTrialAddress(clientAddress(req), now) || !allowTrialGlobal('all', now)) return reply(429, {});
            try {
                const code = await trials.issue(transaction);
                return code && !revokedIds.has(trials.lookup(code)) ? reply(200, { code }) : reply(401, {});
            } catch {
                return reply(503, {});
            }
        }

        if (route === '/session/challenge') {
            if (!allowTrialAddress(clientAddress(req), now) || !allowTrialGlobal('all', now)) return reply(429, {});
            return reply(200, { challenge: sessions.challenge() });
        }

        if (route === '/session') {
            if (!validSession(payload)) return reply(400, {});
            // Per address, like /trial, and within the shared issuance ceiling.
            if (!allowTrialAddress(clientAddress(req), now) || !allowTrialGlobal('all', now)) return reply(429, {});
            try {
                return reply(...await startSession(payload, now));
            } catch {
                return reply(503, {});
            }
        }

        if (route === '/session/refresh') {
            if (typeof payload?.refresh !== 'string' || payload.refresh.length > 128) return reply(400, {});
            if (!allowTrialAddress(clientAddress(req), now) || !allowTrialGlobal('all', now)) return reply(429, {});
            try {
                return reply(...await refreshSession(payload.refresh, now));
            } catch {
                return reply(503, {});
            }
        }

        if (familyRoutes.has(route)) {
            if (caller.tier === 'tester') return reply(400, {});
            if (!allowIdentity(caller.id, now)) return reply(429, {});
            // Redeeming is the guessable step, so it is also limited per client address.
            if (route === '/family/join' && (!allowTrialAddress(clientAddress(req), now) || !allowTrialGlobal('all', now))) return reply(429, {});
            try {
                if (route === '/family/status') return reply(200, await family.status(caller.id));
                if (route === '/family/invite') {
                    const outcome = await family.invite(caller.id);
                    if (outcome === 'not-owner') return reply(403, {});
                    if (outcome === 'full' || outcome === 'limit') return reply(409, { reason: outcome });
                    return reply(200, { code: outcome.code, expiresAt: new Date(outcome.expiresAt).toISOString() });
                }
                if (route === '/family/join') {
                    const outcome = await family.redeem(payload?.code, caller.id);
                    // Unknown, used, expired and cancelled codes look the same, so the response reveals nothing.
                    if (outcome === 'invalid') return reply(404, {});
                    if (outcome === 'own' || outcome === 'full') return reply(409, { reason: outcome });
                    return reply(200, { joined: true });
                }
                if (route === '/family/leave') return reply(200, { left: await family.leave(caller.id) });
                if (route === '/family/invites/cancel') {
                    return (await family.cancelInvites(caller.id)) === 'not-owner' ? reply(403, {}) : reply(200, { cancelled: true });
                }
                if (typeof payload?.member !== 'string' || !memberIdPattern.test(payload.member)) return reply(400, {});
                const outcome = await family.remove(caller.id, payload.member);
                if (outcome === 'not-owner') return reply(403, {});
                if (outcome === 'unknown') return reply(404, {});
                if (outcome === 'apple') return reply(409, { reason: 'apple' });
                return reply(200, { removed: true });
            } catch {
                return reply(503, {});
            }
        }

        if (route === '/offers/apple') {
            if (caller.tier === 'tester' || payload?.offer !== appleOffers.offer) return reply(400, {});
            try {
                const { tier, lapsedAt, purchase } = await entitlement(caller.id);
                // Promotional offers go to lapsed subscribers, or to free users during an announced campaign.
                if (tier !== 'free' || (lapsedAt === null && !promoCampaign)) return reply(403, {});
                // Bind the signature to the caller's original transaction, when there is one, so it can't be passed on.
                const transactionId = purchase?.startsWith('ios-production-') ? purchase.slice('ios-production-'.length) : undefined;
                return reply(200, { signature: await appleOffers.sign(plusProducts.ios, appleOffers.offer, transactionId) });
            } catch {
                return reply(503, {});
            }
        }

        const { text, source, target, kind = 'phrase' } = payload ?? {};
        const characters = typeof text === 'string' && text.isWellFormed() ? [...text].length : 0;
        if (!characters || !text.trim() || characters > maxPhrase || !['phrase', 'note'].includes(kind) ||
            !languages.has(source) || !languages.has(target) || source === target) return reply(400, {});
        // D4: only Owl phrase translations count as phrases; dictionary-note lookups count only characters.
        const phrase = kind === 'phrase';

        // A throttled identity is refused before it can spend the shared per-minute ceiling.
        if (!allowIdentity(caller.id, now) || !allowGlobal('all', now)) return reply(429, {});
        const { month, day: today, resetOn } = quotaPeriod(now);
        const headers = caller.tier === 'tester' ? {} : { 'X-AMK-Reset': resetOn };
        try {
            const reservation = await reserve({ tester: caller.id, tier: caller.tier, month, day: today, characters, phrase });
            const status = typeof reservation === 'object' && reservation ? reservation.status : reservation;
            if (status === 'monthly') return reply(429, { resetOn }, caller.tier === 'tester' ? {} : { ...headers, 'X-AMK-Remaining': '0' });
            if (status === 'daily') return reply(429, {});
            if (status !== 'reserved') return reply(503, {});
            if (Number.isSafeInteger(reservation?.remaining)) headers['X-AMK-Remaining'] = String(reservation.remaining);
            if (Number.isSafeInteger(reservation?.used)) headers['X-AMK-Used'] = String(reservation.used);
        } catch {
            // An unknown write outcome may already have reserved the characters. Never translate or refund here.
            return reply(503, {});
        }
        // D4: a failed translation gives its phrase back, so failures and retries never use up the allowance.
        const failed = async () => {
            if (phrase && reserve.release) await reserve.release({ tester: caller.id, tier: caller.tier, month }).catch(() => {});
            return reply(502, {});
        };
        let translation;
        try {
            translation = await translate(text, source, target);
        } catch {
            // Never log request bodies, authorization headers or upstream error payloads.
            return failed();
        }
        if (typeof translation !== 'string' || !translation.trim() || Buffer.byteLength(translation) > 12000) return failed();
        return reply(200, { translation }, headers);
    });
}

function cloudIdentity(scopes) {
    let token;
    let expires = 0;
    const query = scopes ? '?scopes=' + encodeURIComponent(scopes.join(',')) : '';
    return async signal => {
        if (Date.now() >= expires) {
            const response = await fetch(
                'http://metadata.google.internal/computeMetadata/v1/instance/service-accounts/default/token' + query,
                { headers: { 'Metadata-Flavor': 'Google' }, redirect: 'error', signal },
            );
            if (!response.ok) throw new Error('Cloud identity unavailable');
            const data = await response.json();
            token = data.access_token;
            expires = Date.now() + Math.max(0, data.expires_in - 60) * 1000;
        }
        return token;
    };
}

// region: 'global' (default) or 'eu' (translate-eu.googleapis.com, europe-west1). Every URL passes the D2 allow-list.
export function googleTranslator(project, accessToken, send = fetch, region = 'global') {
    const endpointRegion = Object.hasOwn(translationRegions, region) ? translationRegions[region] : null;
    if (!endpointRegion) throw new Error('Configure AMK_TRANSLATION_REGION as global or eu');
    const location = 'projects/' + project + '/locations/' + endpointRegion.location;
    const endpoint = providerEndpoint('https://' + endpointRegion.host + '/v3/' + location + ':translateText');
    return async (text, source, target) => {
        const signal = AbortSignal.timeout(8500);
        const response = await send(endpoint, {
            method: 'POST', signal, redirect: 'error',
            headers: { Authorization: 'Bearer ' + await accessToken(signal), 'Content-Type': 'application/json' },
            body: JSON.stringify({
                contents: [text],
                sourceLanguageCode: googleLanguage(source),
                targetLanguageCode: googleLanguage(target),
                mimeType: 'text/plain',
                model: location + '/models/general/nmt',
            }),
        });
        if (!response.ok) throw new Error('Translation unavailable');
        return (await response.json()).translations?.[0]?.translatedText;
    };
}

// AMK_FOUNDER_PLUS_LIMIT: unset or empty is 0 (off); otherwise a whole number from 0 to 100000.
export function founderLimitFrom(value) {
    if (value === undefined || value === '') return 0;
    const limit = /^\d{1,6}$/.test(value) ? Number(value) : NaN;
    if (!(limit <= 100000)) throw new Error('Configure AMK_FOUNDER_PLUS_LIMIT as a whole number from 0 to 100000');
    return limit;
}

function positiveEnv(name) {
    if (process.env[name] === undefined) return undefined;
    const value = Number(process.env[name]);
    if (!Number.isSafeInteger(value) || value < 1) throw new Error('Configure ' + name + ' as a positive integer');
    return value;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
    const env = process.env;
    const project = env.GOOGLE_CLOUD_PROJECT;
    if (!/^[a-z][a-z0-9-]{4,28}[a-z0-9]$/.test(project ?? '')) throw new Error('Configure GOOGLE_CLOUD_PROJECT');
    const codes = JSON.parse(env.AMK_TESTER_CODES ?? 'null');
    const disabled = env.AMK_TRANSLATION_DISABLED ?? 'false';
    if (disabled !== 'true' && disabled !== 'false') throw new Error('Configure AMK_TRANSLATION_DISABLED as true or false');
    const accessToken = cloudIdentity();
    const limits = Object.fromEntries([
        ['shared', positiveEnv('AMK_MONTHLY_BUDGET_CHARS')], ['daily', positiveEnv('AMK_DAILY_BUDGET_CHARS')],
        ['freePool', positiveEnv('AMK_FREE_POOL_CHARS')], ['freeDaily', positiveEnv('AMK_FREE_DAILY_CHARS')],
        ['plusPool', positiveEnv('AMK_PLUS_POOL_CHARS')],
    ].filter(([, value]) => value !== undefined));
    const reserve = firestoreQuota({ project, accessToken, limits });
    const translate = googleTranslator(project, accessToken, fetch, process.env.AMK_TRANSLATION_REGION ?? 'global');
    const options = { codes, reserve, translate, disabled: disabled === 'true', promoCampaign: env.AMK_PROMO_CAMPAIGN === 'true' };
    if (env.AMK_LEGACY_CODES_UNTIL) {
        // Permanent trial codes stop working at this instant (ISO 8601, e.g. 2027-03-01T00:00:00Z).
        options.legacyUntil = Date.parse(env.AMK_LEGACY_CODES_UNTIL);
        if (Number.isNaN(options.legacyUntil)) throw new Error('Configure AMK_LEGACY_CODES_UNTIL as an ISO 8601 date');
    }
    let verifiers;
    if (env.AMK_TRIAL_KEY) {
        const { appleVerifier } = await import('./apple-download.mjs');
        verifiers = appleVerifier(env.AMK_TRIAL_ALLOW_SANDBOX === 'true');
        options.trials = trialCodes({ secret: env.AMK_TRIAL_KEY, verifyDownload: verifiers.verifyDownload });
    }
    if (env.AMK_SESSION_KEYS) {
        options.sessions = sessionTokens({ keys: JSON.parse(env.AMK_SESSION_KEYS), activeKid: env.AMK_SESSION_KID });
        // Entitlements live in their own named database (AMK_ENTITLEMENTS_DATABASE, e.g. "entitlements").
        const documents = firestoreDocuments({ project, database: env.AMK_ENTITLEMENTS_DATABASE ?? '(default)', accessToken });
        options.entitlements = entitlementStore(documents);
        options.family = familyStore(documents);
        // Uids whose sandbox / licence-tester purchases may give Plus (TestFlight and App Review testers).
        options.sandboxPlus = JSON.parse(env.AMK_SANDBOX_PLUS_IDS ?? '[]');
        if (!Array.isArray(options.sandboxPlus) || options.sandboxPlus.some(id => !uidPattern.test(id))) throw new Error('Configure AMK_SANDBOX_PLUS_IDS as a JSON array of uids');
        options.apple = verifiers;
        if (env.AMK_TESTER_PLUS_UNTIL) {
            // Closed testing: TestFlight and Play-attested Android sessions get Plus until this instant (ISO 8601).
            options.testerPlusUntil = Date.parse(env.AMK_TESTER_PLUS_UNTIL);
            if (Number.isNaN(options.testerPlusUntil) || options.testerPlusUntil > Date.now() + 366 * 86400000) {
                throw new Error('Configure AMK_TESTER_PLUS_UNTIL as an ISO 8601 date within a year');
            }
        }
        if (env.AMK_FOUNDER_PLUS_LIMIT !== undefined) {
            // The first N users who open a session without a purchase get AMK Plus for good (0 turns it off).
            options.founderLimit = founderLimitFrom(env.AMK_FOUNDER_PLUS_LIMIT);
        }
        if (env.AMK_PLUS_FOR_ALL_UNTIL) {
            // Every user (sessions and legacy trial codes, App Store included) gets Plus until this instant (ISO 8601).
            options.plusForAllUntil = Date.parse(env.AMK_PLUS_FOR_ALL_UNTIL);
            if (Number.isNaN(options.plusForAllUntil) || options.plusForAllUntil > Date.now() + 366 * 86400000) {
                throw new Error('Configure AMK_PLUS_FOR_ALL_UNTIL as an ISO 8601 date within a year');
            }
        }
    }
    if (env.AMK_PLAY_PACKAGE) {
        const storeToken = cloudIdentity(['https://www.googleapis.com/auth/androidpublisher', 'https://www.googleapis.com/auth/playintegrity']);
        options.play = playDeveloper({ packageName: env.AMK_PLAY_PACKAGE, accessToken: storeToken });
        options.integrity = playIntegrity({
            packageName: env.AMK_PLAY_PACKAGE, certificates: JSON.parse(env.AMK_PLAY_CERT_DIGESTS ?? 'null'), accessToken: storeToken,
        });
    }
    if (env.AMK_APPLE_IAP_KEY && env.AMK_APPLE_PROMO_OFFER) {
        const { applePromotionalOffers } = await import('./apple-download.mjs');
        options.appleOffers = applePromotionalOffers({
            key: env.AMK_APPLE_IAP_KEY, keyId: env.AMK_APPLE_IAP_KEY_ID, issuerId: env.AMK_APPLE_ISSUER_ID, offer: env.AMK_APPLE_PROMO_OFFER,
        });
    }
    const revoked = JSON.parse(env.AMK_REVOKED_IDS ?? '[]');
    if (!Array.isArray(revoked)) throw new Error('Configure AMK_REVOKED_IDS as a JSON array of identity ids');
    options.revoked = revoked;
    if (env.AMK_RATES) options.rates = JSON.parse(env.AMK_RATES);
    phraseServer(options).listen(Number(env.PORT ?? 8080), '0.0.0.0');
}
