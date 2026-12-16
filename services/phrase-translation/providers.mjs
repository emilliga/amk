// Egress decision D2 (owner, 25 Nov 2026): typed text goes only to Google Cloud Translation, in the EU where
// Google offers it. DeepSeek's hosted API is excluded. A DeepSeek model may come back later only as a local
// experiment, after review. Every provider URL the gateway calls must pass providerEndpoint().
// Adding a host is an owner decision: record it in docs/egress-decision.md and docs/agent-workflow/guardrails.md.

export const providerHosts = Object.freeze({
    'translate.googleapis.com': 'Google Cloud Translation, global endpoint',
    'translate-eu.googleapis.com': 'Google Cloud Translation, EU multi-regional endpoint (data at rest and ML processing in the EU)',
});

// Never allowed, even if someone adds them to providerHosts.
const excludedHosts = [/(^|\.)deepseek\.com$/, /(^|\.)deepseek\.ai$/];

/** Returns the URL when it is an HTTPS URL on a reviewed provider host, and throws otherwise. */
export function providerEndpoint(url) {
    let parsed;
    try { parsed = new URL(url); } catch { throw new Error('Provider URL is invalid'); }
    const host = parsed.hostname.toLowerCase();
    if (excludedHosts.some(pattern => pattern.test(host))) throw new Error('Provider host is excluded by egress decision D2');
    if (parsed.protocol !== 'https:' || parsed.username || parsed.password || parsed.port) throw new Error('Provider URL must be plain HTTPS');
    if (!Object.hasOwn(providerHosts, host)) throw new Error('Provider host is not on the reviewed list');
    return parsed.href;
}

// Cloud Translation v3 endpoints. With the EU multi-regional endpoint the request path must name a region inside
// the EU; Google's documentation uses europe-west1.
export const translationRegions = Object.freeze({
    global: Object.freeze({ host: 'translate.googleapis.com', location: 'global' }),
    eu: Object.freeze({ host: 'translate-eu.googleapis.com', location: 'europe-west1' }),
});
