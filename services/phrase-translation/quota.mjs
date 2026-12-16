const dateInPacific = new Intl.DateTimeFormat('en-US', {
    timeZone: 'America/Los_Angeles', day: '2-digit', month: '2-digit', year: 'numeric',
});

// shared: monthly characters for everyone (the budget); daily: characters per Pacific day for everyone;
// freePool / freeDaily: monthly and daily characters all free users share, so many free accounts (Sybils)
// cannot use up paid capacity; plusPool: monthly characters all Plus users share, sized from revenue;
// tester: monthly characters per tester code. free/plus/family: per-user monthly phrases and characters.
// Family limits apply to each member separately (no shared family pool), so one heavy user can't use up the
// family's translations; Plus and Family draw on the same paid pool. Owner decision D4 (25 Nov 2026): free 30,
// Plus 1,500 and Family 1,500 per member, counting only successful Owl phrase translations.
export const betaLimits = Object.freeze({
    shared: 400000, tester: 10000, daily: 15000, freePool: 200000, freeDaily: 8000, plusPool: 400000,
    free: Object.freeze({ phrases: 30, characters: 6000 }),
    plus: Object.freeze({ phrases: 1500, characters: 60000 }),
    family: Object.freeze({ phrases: 1500, characters: 60000 }),
});

export function quotaPeriod(now) {
    const parts = dateInPacific.formatToParts(now);
    const day = parts.find(part => part.type === 'day').value;
    const month = parts.find(part => part.type === 'month').value;
    const year = parts.find(part => part.type === 'year').value;
    const resetOn = new Date(Date.UTC(Number(year), Number(month), 1)).toISOString().slice(0, 10);
    return { month: year + '-' + month, day: year + '-' + month + '-' + day, resetOn };
}

export function firestoreQuota({ project, accessToken, send = fetch, limits: overrides = {} }) {
    const limits = { ...betaLimits, ...overrides };
    const database = 'projects/' + project + '/databases/(default)';
    const api = 'https://firestore.googleapis.com/v1/';
    const collection = database + '/documents/owl-quota/';

    async function read(name, field, options) {
        const response = await send(api + name, options);
        if (response.status === 404) return { count: 0, precondition: { exists: false } };
        if (!response.ok) throw new Error('Quota read failed');
        const doc = await response.json();
        const raw = doc.fields?.[field]?.integerValue;
        const count = Number(raw);
        if (typeof raw !== 'string' || !/^\d+$/.test(raw) || !Number.isSafeInteger(count) ||
            typeof doc.updateTime !== 'string' || !doc.updateTime) throw new Error('Quota state is invalid');
        return { count, precondition: { updateTime: doc.updateTime } };
    }

    function allowance(tier) {
        if (tier === 'tester') return { characters: limits.tester, phrases: Infinity };
        const value = limits[tier];
        if (!value) throw new Error('Unknown tier');
        return value;
    }

    async function options() {
        const signal = AbortSignal.timeout(5000);
        return { headers: { Authorization: 'Bearer ' + await accessToken(signal), 'Content-Type': 'application/json' }, signal, redirect: 'error' };
    }

    // phrase: false for dictionary-note lookups, which count only towards the character limits (D4: only Owl phrase
    // translations count as phrases).
    async function reserve({ tester, tier = 'tester', month, day, characters, phrase = true }) {
        const request = await options();
        const own = allowance(tier);
        // [document, field, amount, limit, outcome when exceeded]
        const counters = [
            [collection + month + '-shared', 'characters', characters, limits.shared, 'monthly'],
            [collection + month + '-tester-' + tester, 'characters', characters, own.characters, 'monthly'],
            [collection + day + '-shared', 'characters', characters, limits.daily, 'daily'],
        ];
        if (phrase && Number.isFinite(own.phrases)) counters.push([collection + month + '-tester-' + tester + '-phrases', 'phrases', 1, own.phrases, 'monthly']);
        if (tier === 'free') {
            counters.push([collection + month + '-free-shared', 'characters', characters, limits.freePool, 'monthly']);
            counters.push([collection + day + '-free-shared', 'characters', characters, limits.freeDaily, 'daily']);
        }
        if (tier === 'plus' || tier === 'family') counters.push([collection + month + '-plus-shared', 'characters', characters, limits.plusPool, 'monthly']);
        for (let attempt = 0; attempt < 5; attempt++) {
            const current = await Promise.all(counters.map(([name, field]) => read(name, field, request)));
            // Report the user's own limit before shared ones, so the app can say when it resets.
            const exceeded = counters.findIndex(([, , amount, limit], index) => amount > limit - current[index].count);
            if (exceeded >= 0) return counters[exceeded][4];
            // Firestore commits all counters together if their preconditions still match.
            const writes = counters.map(([name, field, amount], index) => ({
                update: { name, fields: { [field]: { integerValue: String(current[index].count + amount) } } },
                currentDocument: current[index].precondition,
            }));
            const response = await send(api + database + '/documents:commit', { ...request, method: 'POST', body: JSON.stringify({ writes }) });
            if (response.ok) {
                const phrases = counters.findIndex(([, field]) => field === 'phrases');
                return {
                    status: 'reserved', remaining: phrases < 0 ? null : own.phrases - current[phrases].count - 1,
                    used: phrases < 0 ? null : current[phrases].count + 1,
                };
            }
            const failure = await response.json();
            if (!['ALREADY_EXISTS', 'FAILED_PRECONDITION', 'ABORTED'].includes(failure.error?.status)) {
                throw new Error('Quota reservation failed');
            }
        }
        throw new Error('Quota is busy');
    }

    // Phrases left this month, for the app's counter. Null when the tier has no phrase limit.
    reserve.remaining = async ({ tester, tier, month }) => {
        const own = allowance(tier);
        if (!Number.isFinite(own.phrases)) return null;
        const { count } = await read(collection + month + '-tester-' + tester + '-phrases', 'phrases', await options());
        return Math.max(0, own.phrases - count);
    };
    // Owl phrases this uid has used this month, whatever its tier (the app shows AMK Plus from 30 used, owner 28 Nov 2026).
    reserve.used = async ({ tester, month }) => {
        const { count } = await read(collection + month + '-tester-' + tester + '-phrases', 'phrases', await options());
        return count;
    };
    // D4: a translation that fails after its reservation gives its phrase back. Characters stay counted: the provider
    // may have billed them, and they are the cost safety net. Best effort; never below zero.
    reserve.release = async ({ tester, tier, month }) => {
        if (!Number.isFinite(allowance(tier).phrases)) return;
        const request = await options();
        const name = collection + month + '-tester-' + tester + '-phrases';
        for (let attempt = 0; attempt < 5; attempt++) {
            const { count, precondition } = await read(name, 'phrases', request);
            if (count === 0) return;
            const writes = [{ update: { name, fields: { phrases: { integerValue: String(count - 1) } } }, currentDocument: precondition }];
            const response = await send(api + database + '/documents:commit', { ...request, method: 'POST', body: JSON.stringify({ writes }) });
            if (response.ok) return;
        }
    };
    return reserve;
}
