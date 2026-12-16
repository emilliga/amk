import { createHash, randomBytes } from 'node:crypto';
import { familyMembers, familyProducts, familySeats, purchaseTier } from './entitlements.mjs';

const hour = 3600000;
export const inviteLifetime = 72 * hour;
export const invitesPerDay = 10;
const inviteAlphabet = 'ABCDEFGHJKMNPQRSTVWXYZ23456789'; // no 0/O, 1/I/L, U
const invitePattern = /^AMK-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$/;
const hash = value => createHash('sha256').update(value).digest('hex');
/** A short, stable label for a member in the purchaser's list; it is not the uid itself. */
export const memberId = uid => hash('amk-member-v1:' + uid).slice(0, 12);
/** Apple Family Sharing member record: keyed by the family and the member, so it never collides with the purchaser's. */
export const appleMemberKey = (familyKey, uid) => familyKey.replace(/^ios-(sandbox|production)-/, 'ios-$1-shared-') + '-' + uid;

function newInviteCode() {
    // 16 characters from a 30-letter alphabet: about 78 bits, so guessing is hopeless within the redeem rate limit.
    const bytes = randomBytes(16);
    const letters = [...bytes].map(byte => inviteAlphabet[byte % inviteAlphabet.length]).join('');
    return 'AMK-' + letters.match(/.{4}/g).join('-');
}

/**
 * Seats for AMK Plus Family, counted on the server: the purchaser plus up to 5 members.
 * amk-families/{familyKey}: ownerPurchase, owner, members (JSON [{u, via: 'apple'|'invite', at}]),
 * openInvites (JSON [{h, exp}]), inviteDay, invitesToday. familyKey is the family purchase's key.
 * amk-invites/{sha256(code)}: family, expires, used. Codes are single-use and expire after 72 hours.
 */
export function familyStore(documents, clock = Date.now) {
    const familyPath = key => 'amk-families/' + key;
    const userPath = uid => 'amk-users/' + uid;
    const purchasePath = key => 'amk-purchases/' + key;
    const invitePath = digest => 'amk-invites/' + digest;
    const openInvites = family => { try { return JSON.parse(family?.openInvites ?? '[]').filter(invite => invite.exp > clock()); } catch { return []; } };
    const emptyFamily = () => ({ ownerPurchase: null, owner: null, members: '[]', openInvites: '[]', inviteDay: '', invitesToday: 0 });

    // The family the uid purchased, if it owns an entitled family subscription (not a shared member record).
    async function ownedFamily(uid) {
        const user = await documents.get(userPath(uid));
        if (!user?.purchase) return null;
        const purchase = await documents.get(purchasePath(user.purchase));
        if (!purchase || purchase.family || !familyProducts.has(purchase.product) || purchaseTier(purchase, uid, clock()) !== 'plus') return null;
        return user.purchase;
    }

    const store = {
        memberId,
        /** Called when a uid is recorded as owner of a family purchase; keeps existing members. */
        async ensureOwner(familyKey, uid) {
            await documents.update([familyPath(familyKey)], ([family]) => {
                const current = family ?? emptyFamily();
                if (current.owner === uid && current.ownerPurchase === familyKey) return [undefined];
                // A new owner (a restored or re-bound purchase) never inherits the old owner as a member.
                const members = familyMembers(current).filter(member => member.u !== uid);
                return [{ ...current, owner: uid, ownerPurchase: familyKey, members: JSON.stringify(members) }];
            });
        },
        /** An Apple Family Sharing member takes a seat. Returns false when all seats are taken. */
        async joinApple(familyKey, uid) {
            let seated = false;
            await documents.update([familyPath(familyKey)], ([family]) => {
                const current = family ?? emptyFamily();
                const members = familyMembers(current);
                seated = current.owner === uid || members.some(member => member.u === uid);
                if (seated) return [undefined];
                if (members.length >= familySeats) return [undefined];
                seated = true;
                return [{ ...current, members: JSON.stringify([...members, { u: uid, via: 'apple', at: clock() }]) }];
            });
            return seated;
        },
        /** Apple members of a family, for REVOKE and renewal notifications that cannot name the member. */
        async appleMembers(familyKey) {
            return familyMembers(await documents.get(familyPath(familyKey))).filter(member => member.via === 'apple').map(member => member.u);
        },
        /** Creates a single-use invite. Returns {code, expiresAt}, 'not-owner', 'full' or 'limit'. */
        async invite(ownerUid) {
            const familyKey = await ownedFamily(ownerUid);
            if (!familyKey) return 'not-owner';
            const code = newInviteCode();
            const digest = hash(code);
            let outcome = 'full';
            await documents.update([familyPath(familyKey), invitePath(digest)], ([family]) => {
                const now = clock();
                const current = family ?? { ...emptyFamily(), owner: ownerUid, ownerPurchase: familyKey };
                const today = new Date(now).toISOString().slice(0, 10);
                const made = current.inviteDay === today ? current.invitesToday ?? 0 : 0;
                const open = openInvites(current);
                // Open invites hold seats, so the family can never be over-subscribed by outstanding codes.
                if (familyMembers(current).length + open.length >= familySeats) { outcome = 'full'; return [undefined, undefined]; }
                if (made >= invitesPerDay) { outcome = 'limit'; return [undefined, undefined]; }
                outcome = { code, expiresAt: now + inviteLifetime };
                return [
                    { ...current, openInvites: JSON.stringify([...open, { h: digest, exp: now + inviteLifetime }]), inviteDay: today, invitesToday: made + 1 },
                    { family: familyKey, expires: now + inviteLifetime, used: 0 },
                ];
            });
            return outcome;
        },
        /** Redeems an invite. Returns 'joined', 'invalid' (unknown, used, expired or revoked), 'own' or 'full'. */
        async redeem(code, uid) {
            if (typeof code !== 'string' || !invitePattern.test(code.trim().toUpperCase())) return 'invalid';
            const digest = hash(code.trim().toUpperCase());
            const invite = await documents.get(invitePath(digest));
            if (!invite || invite.used || !(invite.expires > clock())) return 'invalid';
            const user = await documents.get(userPath(uid));
            if (user?.family && user.family !== invite.family) await store.leave(uid);
            let outcome = 'invalid';
            await documents.update([invitePath(digest), familyPath(invite.family), userPath(uid)], ([current, family, member]) => {
                const now = clock();
                if (!current || current.used || !(current.expires > now) || !family) { outcome = 'invalid'; return [undefined, undefined, undefined]; }
                const open = openInvites(family);
                if (!open.some(item => item.h === digest)) { outcome = 'invalid'; return [undefined, undefined, undefined]; }
                if (family.owner === uid) { outcome = 'own'; return [undefined, undefined, undefined]; }
                const members = familyMembers(family);
                const remaining = open.filter(item => item.h !== digest);
                if (members.some(item => item.u === uid)) {
                    outcome = 'joined';
                    return [{ ...current, used: 1 }, { ...family, openInvites: JSON.stringify(remaining) }, { ...member, family: current.family }];
                }
                if (members.length >= familySeats) { outcome = 'full'; return [undefined, undefined, undefined]; }
                outcome = 'joined';
                return [
                    { ...current, used: 1 },
                    { ...family, members: JSON.stringify([...members, { u: uid, via: 'invite', at: now }]), openInvites: JSON.stringify(remaining) },
                    { ...member, family: current.family },
                ];
            });
            return outcome;
        },
        /** A member leaves the family they joined with an invite. */
        async leave(uid) {
            const user = await documents.get(userPath(uid));
            if (!user?.family) return false;
            await documents.update([familyPath(user.family), userPath(uid)], ([family, member]) => [
                family ? { ...family, members: JSON.stringify(familyMembers(family).filter(item => item.u !== uid)) } : undefined,
                member ? { ...member, family: null } : undefined,
            ]);
            return true;
        },
        /**
         * The purchaser removes an invited member. Apple Family Sharing members are managed in the purchaser's
         * Apple Family settings (Apple then sends REVOKE); removing them here would only last until they reopen AMK.
         */
        async remove(ownerUid, id) {
            const familyKey = await ownedFamily(ownerUid);
            if (!familyKey) return 'not-owner';
            const family = await documents.get(familyPath(familyKey));
            const target = familyMembers(family).find(member => memberId(member.u) === id);
            if (!target) return 'unknown';
            if (target.via !== 'invite') return 'apple';
            await documents.update([familyPath(familyKey), userPath(target.u)], ([current, member]) => [
                current ? { ...current, members: JSON.stringify(familyMembers(current).filter(item => item.u !== target.u)) } : undefined,
                member && member.family === familyKey ? { ...member, family: null } : undefined,
            ]);
            return 'removed';
        },
        /** The purchaser cancels all open invites. */
        async cancelInvites(ownerUid) {
            const familyKey = await ownedFamily(ownerUid);
            if (!familyKey) return 'not-owner';
            const family = await documents.get(familyPath(familyKey));
            const open = openInvites(family);
            await documents.update([familyPath(familyKey), ...open.map(item => invitePath(item.h))], ([current, ...invites]) => [
                current ? { ...current, openInvites: '[]' } : undefined,
                ...invites.map(invite => invite ? { ...invite, used: 1 } : undefined),
            ]);
            return 'cancelled';
        },
        /** What the app shows: the purchaser sees seats and members; a member sees that they are in a family. */
        async status(uid) {
            const familyKey = await ownedFamily(uid);
            if (familyKey) {
                const family = await documents.get(familyPath(familyKey));
                const members = familyMembers(family);
                const open = openInvites(family).length;
                return {
                    role: 'owner', seats: familySeats, seatsLeft: Math.max(0, familySeats - members.length - open), openInvites: open,
                    members: members.map(member => ({ id: memberId(member.u), via: member.via, since: new Date(member.at).toISOString() })),
                };
            }
            const user = await documents.get(userPath(uid));
            if (user?.family) return { role: 'member', via: 'invite' };
            if (user?.purchase && (await documents.get(purchasePath(user.purchase)))?.family) return { role: 'member', via: 'apple' };
            return { role: null };
        },
    };
    return store;
}
