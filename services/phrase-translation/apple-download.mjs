import { readFileSync } from 'node:fs';
import {
    AppStoreServerAPIClient, Environment, PromotionalOfferV2SignatureCreator, SignedDataVerifier, VerificationException,
    VerificationStatus,
} from '@apple/app-store-server-library';

const bundle = 'com.emili.amk';
const appAppleId = 6824984875;

function verifiersFor(allowSandbox) {
    const roots = [readFileSync(new URL('./AppleRootCA-G3.cer', import.meta.url))];
    const verifiers = [new SignedDataVerifier(roots, true, Environment.PRODUCTION, bundle, appAppleId)];
    if (allowSandbox) verifiers.push(new SignedDataVerifier(roots, true, Environment.SANDBOX, bundle));
    return verifiers;
}

// Tries each environment; null when the data is not Apple-signed for AMK, throws when Apple is unreachable.
async function firstVerified(verifiers, decode) {
    for (const verifier of verifiers) {
        try {
            return await decode(verifier);
        } catch (error) {
            if (!(error instanceof VerificationException) ||
                error.status === VerificationStatus.RETRYABLE_VERIFICATION_FAILURE) throw error;
        }
    }
    return null;
}

export function appleVerifier(allowSandbox) {
    const verifiers = verifiersFor(allowSandbox);
    return {
        async verifyDownload(signedTransaction) {
            const download = await firstVerified(verifiers, verifier => verifier.verifyAndDecodeAppTransaction(signedTransaction));
            const id = download?.appTransactionId;
            return typeof id === 'string' && id.length > 0 && id.length <= 128 ? download.receiptType + ':' + id : null;
        },
        async verifyTransaction(signedTransaction) {
            return firstVerified(verifiers, verifier => verifier.verifyAndDecodeTransaction(signedTransaction));
        },
        async verifyNotification(signedPayload) {
            return firstVerified(verifiers, async verifier => {
                const notification = await verifier.verifyAndDecodeNotification(signedPayload);
                const data = notification.data ?? {};
                return {
                    notificationUUID: notification.notificationUUID,
                    notificationType: notification.notificationType,
                    subtype: notification.subtype,
                    signedDate: notification.signedDate,
                    transaction: data.signedTransactionInfo ? await verifier.verifyAndDecodeTransaction(data.signedTransactionInfo) : null,
                    renewal: data.signedRenewalInfo ? await verifier.verifyAndDecodeRenewalInfo(data.signedRenewalInfo) : null,
                };
            });
        },
    };
}

// Kept for callers of the trial-only verifier.
export function appDownloadVerifier(allowSandbox) {
    return appleVerifier(allowSandbox).verifyDownload;
}

// Re-reads the current subscription status from the App Store Server API (needs an In-App Purchase key).
export function appleStatusClient({ key, keyId, issuerId, allowSandbox = true }) {
    const clients = {
        [Environment.PRODUCTION]: new AppStoreServerAPIClient(key, keyId, issuerId, bundle, Environment.PRODUCTION),
        [Environment.SANDBOX]: new AppStoreServerAPIClient(key, keyId, issuerId, bundle, Environment.SANDBOX),
    };
    const verifiers = verifiersFor(allowSandbox);
    return async (originalTransactionId, environment) => {
        const client = clients[environment === Environment.SANDBOX ? Environment.SANDBOX : Environment.PRODUCTION];
        const status = await client.getAllSubscriptionStatuses(originalTransactionId);
        const last = status.data?.flatMap(group => group.lastTransactions ?? [])
            .find(item => item.originalTransactionId === originalTransactionId);
        if (!last?.signedTransactionInfo) return null;
        const transaction = await firstVerified(verifiers, verifier => verifier.verifyAndDecodeTransaction(last.signedTransactionInfo));
        const renewal = last.signedRenewalInfo
            ? await firstVerified(verifiers, verifier => verifier.verifyAndDecodeRenewalInfo(last.signedRenewalInfo)) : null;
        return transaction ? { transaction, renewal } : null;
    };
}

// Signs promotional offers (JWS, StoreKit `promotionalOffer(_:compactJWS:)`) with the In-App Purchase key.
export function applePromotionalOffers({ key, keyId, issuerId, offer }) {
    if (!keyId || !issuerId || !/^[\w-]{1,64}$/.test(offer ?? '')) throw new Error('Configure the Apple promotional offer key and offer id');
    const creator = new PromotionalOfferV2SignatureCreator(key, keyId, issuerId, bundle);
    return { offer, sign: (productId, offerId, transactionId) => creator.createSignature(productId, offerId, transactionId) };
}
