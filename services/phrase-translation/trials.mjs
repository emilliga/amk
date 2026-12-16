import { createHmac, timingSafeEqual } from 'node:crypto';

export function trialCodes({ secret, verifyDownload }) {
    const key = Buffer.from(secret, 'base64url');
    if (key.length !== 32 || key.toString('base64url') !== secret) {
        throw new Error('Configure AMK_TRIAL_KEY as 32 random base64url bytes');
    }
    function digest(purpose, value) {
        return createHmac('sha256', key).update(purpose).update(value).digest().subarray(0, 16);
    }
    return {
        // The uid of an Apple download equals the id inside its trial code, so trial counters carry over.
        async identify(signedAppTransaction) {
            return (await this.identifyDownload(signedAppTransaction))?.uid ?? null;
        },
        // The uid plus the download's App Store environment ('Sandbox' for TestFlight, 'Production' for the App Store).
        async identifyDownload(signedAppTransaction) {
            const download = await verifyDownload(signedAppTransaction);
            if (!download) return null;
            return { uid: 'store-' + digest('amk-download-v1:', download).toString('hex'), environment: download.split(':')[0] };
        },
        // Android installs are identified by a random install id that the caller has attested with Play Integrity.
        install(installId) {
            return 'play-' + digest('amk-install-v1:', installId).toString('hex');
        },
        // One-way, stable store account token (UUID form) for appAccountToken / obfuscatedAccountId,
        // so store data cannot be linked back to the download or install id.
        accountToken(uid) {
            const hex = createHmac('sha256', key).update('amk-account-v1:').update(uid).digest('hex');
            const variant = ((parseInt(hex[16], 16) & 0x3) | 0x8).toString(16);
            return hex.slice(0, 8) + '-' + hex.slice(8, 12) + '-5' + hex.slice(13, 16) + '-' + variant + hex.slice(17, 20) + '-' + hex.slice(20, 32);
        },
        async issue(signedTransaction) {
            const download = await verifyDownload(signedTransaction);
            if (!download) return null;
            const id = digest('amk-download-v1:', download);
            return Buffer.concat([id, digest('amk-trial-v1:', id)]).toString('base64url');
        },
        lookup(code) {
            const bytes = Buffer.from(code, 'base64url');
            if (bytes.length !== 32 || bytes.toString('base64url') !== code) return null;
            const id = bytes.subarray(0, 16);
            if (!timingSafeEqual(bytes.subarray(16), digest('amk-trial-v1:', id))) return null;
            return 'store-' + id.toString('hex');
        },
    };
}
