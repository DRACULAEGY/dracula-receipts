// Atomicity proof for the deposit confirm path, run against the Firestore
// emulator with the rules mirror beside this file. No real project, no real data.
import fs from 'fs';
import { initializeTestEnvironment, assertSucceeds } from '@firebase/rules-unit-testing';
import {
  doc, collection, getDoc, getDocs, setDoc, runTransaction, increment, query, where,
} from 'firebase/firestore';

const ADMIN = 'admin-uid';
const CUST = 'customer-uid';
const iso = () => new Date().toISOString();
const results = [];
const record = (name, pass, detail) => {
  results.push({ name, pass, detail });
  console.log(`${pass ? 'PASS' : 'FAIL'}  ${name}  ${detail}`);
};

const env = await initializeTestEnvironment({
  projectId: 'demo-dracula',
  firestore: { host: '127.0.0.1', port: 8080, rules: fs.readFileSync('firestore.rules', 'utf8') },
});

// The confirm transaction: the same shape as DepositConfirmer.confirm in the app.
async function confirmDeposit(db, depositId, note) {
  const depositRef = doc(db, 'deposits', depositId);
  return runTransaction(db, async (t) => {
    const deposit = await t.get(depositRef);
    if (!deposit.exists()) return 'MISSING';
    const state = deposit.get('reviewState');
    const open = state == null || state === 'pending' || state === 'cancelled';
    if (!open) return 'ALREADY_DONE';
    const uid = deposit.get('uid');
    const amount = deposit.get('amount');
    const walletRef = deposit.get('ref');
    const guardKey = (!walletRef || String(walletRef).trim() === '')
      ? depositId : String(walletRef).trim();
    const guardRef = doc(db, 'deposit_refs', guardKey);
    const guard = await t.get(guardRef);
    if (guard.exists()) return 'ALREADY_DONE';
    const ledgerRef = doc(collection(db, 'tx'));
    t.set(ledgerRef, { uid, amount, kind: 'deposit_credit', ref: depositId, note, at: iso() });
    t.update(depositRef, {
      reviewState: 'approved', reviewedAt: iso(), reviewedBy: ADMIN, creditId: ledgerRef.id,
    });
    t.update(doc(db, 'users', uid), {
      balance: increment(amount), balanceAt: iso(), updatedAt: iso(),
    });
    t.set(guardRef, { depositId, at: iso() });
    return 'CREDITED';
  });
}

async function cancelDeposit(db, depositId, reason) {
  const depositRef = doc(db, 'deposits', depositId);
  return runTransaction(db, async (t) => {
    const deposit = await t.get(depositRef);
    if (!deposit.exists()) return 'MISSING';
    const state = deposit.get('reviewState');
    if (state != null && state !== 'pending') return 'ALREADY_DONE';
    t.update(depositRef, {
      reviewState: 'cancelled', reviewedAt: iso(), reviewedBy: ADMIN, rejectReason: reason,
    });
    return 'CANCELLED';
  });
}

async function state(db, depositId) {
  const deposit = await getDoc(doc(db, 'deposits', depositId));
  const guard = await getDoc(doc(db, 'deposit_refs', depositId));
  const user = await getDoc(doc(db, 'users', CUST));
  const tx = await getDocs(query(collection(db, 'tx'), where('ref', '==', depositId)));
  return {
    reviewState: deposit.exists() ? deposit.get('reviewState') : null,
    guard: guard.exists(),
    balance: user.exists() ? user.get('balance') : null,
    txCount: tx.size,
  };
}

await env.withSecurityRulesDisabled(async (ctx) => {
  const db = ctx.firestore();
  await setDoc(doc(db, 'admins', ADMIN), { role: 'owner' });
  await setDoc(doc(db, 'users', CUST), { balance: 0 });
  for (const [id, amount] of [['D1', 100], ['D2', 50], ['D3', 25], ['D4', 10], ['D5', 30]]) {
    await setDoc(doc(db, 'deposits', id), {
      uid: CUST, amount, reviewState: 'pending', pending: true, by: 'selftest', at: iso(),
    });
  }
});

const adminDb = env.authenticatedContext(ADMIN).firestore();

// (a) happy path: one commit, four documents
let out = await assertSucceeds(confirmDeposit(adminDb, 'D1', 'test'));
let s = await state(adminDb, 'D1');
record('a happy path', out === 'CREDITED' && s.reviewState === 'approved' && s.guard === true
  && s.balance === 100 && s.txCount === 1, JSON.stringify({ out, ...s }));

// (b) retry the same deposit
out = await assertSucceeds(confirmDeposit(adminDb, 'D1', 'test'));
s = await state(adminDb, 'D1');
record('b retry is a no-op', out === 'ALREADY_DONE' && s.reviewState === 'approved'
  && s.balance === 100 && s.txCount === 1, JSON.stringify({ out, ...s }));

// (c) two sessions confirming the same deposit at the same time
const otherDb = env.authenticatedContext(ADMIN).firestore();
const race = await Promise.allSettled([
  confirmDeposit(adminDb, 'D2', 'test'),
  confirmDeposit(otherDb, 'D2', 'test'),
]);
const settled = race.map((r) => (r.status === 'fulfilled'
  ? r.value : 'ERROR:' + String(r.reason).slice(0, 120)));
s = await state(adminDb, 'D2');
const credited = settled.filter((v) => v === 'CREDITED').length;
record('c two sessions, one credit', credited === 1 && s.balance === 150 && s.txCount === 1,
  JSON.stringify({ settled, ...s }));

// (d) an abort mid-transaction stands in for the process dying before the commit
let aborted = false;
try {
  await runTransaction(adminDb, async (t) => {
    const depositRef = doc(adminDb, 'deposits', 'D3');
    const deposit = await t.get(depositRef);
    const guardRef = doc(adminDb, 'deposit_refs', 'D3');
    await t.get(guardRef);
    const ledgerRef = doc(collection(adminDb, 'tx'));
    t.set(ledgerRef, {
      uid: CUST, amount: deposit.get('amount'), kind: 'deposit_credit',
      ref: 'D3', note: 'abort', at: iso(),
    });
    t.update(depositRef, {
      reviewState: 'approved', reviewedAt: iso(), reviewedBy: ADMIN, creditId: ledgerRef.id,
    });
    t.update(doc(adminDb, 'users', CUST), {
      balance: increment(deposit.get('amount')), balanceAt: iso(), updatedAt: iso(),
    });
    t.set(guardRef, { depositId: 'D3', at: iso() });
    throw new Error('simulated process death before commit');
  });
} catch (e) {
  aborted = true;
}
s = await state(adminDb, 'D3');
record('d abort leaves nothing', aborted && s.reviewState === 'pending' && s.guard === false
  && s.balance === 150 && s.txCount === 0, JSON.stringify({ aborted, ...s }));

// (e) a non-admin cannot run the same transaction
const strangerDb = env.authenticatedContext('stranger-uid').firestore();
let denied = false;
try {
  await confirmDeposit(strangerDb, 'D4', 'test');
} catch (e) {
  denied = true;
}
s = await state(adminDb, 'D4');
record('e non-admin denied', denied && s.reviewState === 'pending' && s.balance === 150,
  JSON.stringify({ denied, ...s }));

// (f) cancel by hand: the state moves, no money moves, no guard is written
let cancelled = await assertSucceeds(cancelDeposit(adminDb, 'D5', 'test cancel'));
s = await state(adminDb, 'D5');
record('f cancel moves no money', cancelled === 'CANCELLED' && s.reviewState === 'cancelled'
  && s.guard === false && s.balance === 150 && s.txCount === 0,
  JSON.stringify({ cancelled, ...s }));

// (g) a cancelled card can still be completed by hand, exactly once
let completed = await assertSucceeds(confirmDeposit(adminDb, 'D5', 'test'));
s = await state(adminDb, 'D5');
const again = await assertSucceeds(confirmDeposit(adminDb, 'D5', 'test'));
const s2 = await state(adminDb, 'D5');
record('g cancelled then completed once', completed === 'CREDITED' && again === 'ALREADY_DONE'
  && s.reviewState === 'approved' && s2.balance === 180 && s2.txCount === 1,
  JSON.stringify({ completed, again, ...s2 }));

// (h) cancelling a credited card is refused and changes nothing
const lateCancel = await assertSucceeds(cancelDeposit(adminDb, 'D5', 'test'));
s = await state(adminDb, 'D5');
record('h cancel after credit is refused', lateCancel === 'ALREADY_DONE'
  && s.reviewState === 'approved' && s.balance === 180 && s.txCount === 1,
  JSON.stringify({ lateCancel, ...s }));

await env.cleanup();
const failed = results.filter((r) => !r.pass);
console.log(JSON.stringify({ total: results.length, failed: failed.length, results }, null, 2));
process.exit(failed.length === 0 ? 0 : 1);
