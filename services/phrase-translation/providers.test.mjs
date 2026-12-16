import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { providerEndpoint, providerHosts } from './providers.mjs';
import { googleTranslator } from './server.mjs';

test('only reviewed provider hosts receive text, and DeepSeek hosted APIs never do (D2)', () => {
    assert.equal(providerEndpoint('https://translate.googleapis.com/v3/x'), 'https://translate.googleapis.com/v3/x');
    assert.equal(providerEndpoint('https://translate-eu.googleapis.com/v3/x'), 'https://translate-eu.googleapis.com/v3/x');
    for (const url of [
        'https://api.deepseek.com/v1/chat/completions', 'https://API.DeepSeek.com/', 'https://platform.deepseek.ai/x',
        'https://example.com/v1', 'http://translate.googleapis.com/v3/x', 'https://translate.googleapis.com:8443/v3/x',
        'https://user:pass@translate.googleapis.com/v3/x', 'https://translate.googleapis.com.evil.example/v3/x', 'not a url',
    ]) assert.throws(() => providerEndpoint(url), url);
    assert.deepEqual(Object.keys(providerHosts).sort(), ['translate-eu.googleapis.com', 'translate.googleapis.com']);
});

test('the EU region uses the EU multi-regional endpoint and an EU location', async () => {
    const calls = [];
    const translate = googleTranslator('test-project', async () => 'mock-token', async (...args) => {
        calls.push(args);
        return Response.json({ translations: [{ translatedText: 'hello' }] });
    }, 'eu');
    assert.equal(await translate('hola', 'es', 'en'), 'hello');
    const [url, options] = calls[0];
    assert.equal(url, 'https://translate-eu.googleapis.com/v3/projects/test-project/locations/europe-west1:translateText');
    assert.equal(JSON.parse(options.body).model, 'projects/test-project/locations/europe-west1/models/general/nmt');
    assert.throws(() => googleTranslator('test-project', async () => 't', fetch, 'us'));
    assert.throws(() => googleTranslator('test-project', async () => 't', fetch, '__proto__'));
});

test('the container image ships the provider allow-list', () => {
    const dockerfile = readFileSync(new URL('./Dockerfile', import.meta.url), 'utf8');
    assert.match(dockerfile, /COPY [^\n]*\bproviders\.mjs\b/);
});
