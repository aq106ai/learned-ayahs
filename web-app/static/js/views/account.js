// Accounts: sign in / create an account, profile, password, sign out, delete account. On AWS signing in is
// by an emailed code, and there is no password or display name (views/emailAccount.js).
// Without server.py (a static host) the app runs as a single local profile.

import { confirmDialog, dialog, h, icon, toast } from '../lib/dom.js';
import { api } from '../services/api.js';
import { emailAuth } from '../services/emailAuth.js';
import { plusPins } from './common.js';
import { deleteCard, emailSignIn } from './emailAccount.js';

import { tx } from '../core/i18n.js';
const SYNC_LABELS = {
  local: 'Saved in this browser',
  synced: 'Synced to your account',
  saving: 'Saving…',
  offline: 'Offline — changes will sync when the server is reachable',
  error: 'Could not save — will retry',
};

function field(label, input) {
  const id = `f-${Math.random().toString(36).slice(2, 8)}`;
  input.id = id;
  return h('div', { class: 'field' }, h('label', { for: id }, label), input);
}

/** Offers what was marked in this browser before signing in and is not in the account. */
export async function offerGuestList(store, result) {
  const fresh = result.accountIsNew ? [] : [...result.guestLearned].filter((id) => !store.learned.has(id));
  const pins = result.accountIsNew ? [] : store.newPins(result.guestPins);
  if (!fresh.length) {
    if (!pins.length) return;
    const add = await dialog({
      title: tx('Add this browser’s pins?'),
      content: h('p', { class: 'muted' }, tx('Pinned in this browser before signing in, and not in your account: {n}.', { n: pins.length })),
      actions: [{ label: tx('Keep account as is'), value: false }, { label: tx('Add'), value: true, primary: true }],
    });
    if (add) store.addPins(pins);
    return;
  }
  const count = result.guestLearned.size;
  const merge = await dialog({
    title: tx('Add this browser’s ayahs?'),
    content: h('div', { class: 'stack' }, h('p', { class: 'muted' }, count === 1 ? tx('Before signing in you had marked 1 ayah in this browser, which is not in your account. Add it to your account?') : tx('Before signing in you had marked {count} ayahs in this browser; {fresh} of them are not in your account. Add them to your account?', { count, fresh: fresh.length })),
    pins.length ? h('p', { class: 'muted' }, plusPins(pins.length)) : null),
    actions: [{ label: tx('Keep account as is'), value: false }, { label: fresh.length === 1 ? tx('Add 1 ayah') : tx('Add {n} ayahs', { n: fresh.length }), value: true, primary: true }],
  });
  if (!merge) return;
  store.mergeLearned(fresh);
  store.addPins(pins);
}

export function accountView({ store, server, go }) {
  const page = h('div', { class: 'page page-narrow' });

  function render() {
    page.replaceChildren(h('header', { class: 'page-head' }, h('div', {}, h('h1', {}, store.user ? tx('Account') : tx('Sign in')))));
    if (!server.available) page.append(localOnly());
    else if (!store.user) page.append(emailAuth.active ? emailSignIn({ done: async (sent, code) => arrived(await store.signInWithCode(sent, code)) }) : signInForms());
    else page.append(...signedIn());
  }

  function localOnly() {
    return h('section', { class: 'card stack' },
      h('h2', {}, tx('This browser only')),
      h('p', { class: 'muted', style: { margin: 0 } },
        tx('Your learned ayahs, pins and settings are saved in this browser. Accounts — to sync between devices and share a server with family or a class — are available when the app is run with its server (python3 server.py).')),
      h('p', { class: 'small muted', style: { margin: 0 } }, tx('To move your list to another device, use Export and Import in Settings.')),
    );
  }

  async function arrived(result, { registered = false } = {}) {
    toast(registered ? tx('Account created.') : emailAuth.active ? tx('You are signed in.') : tx('Welcome back, {name}.', { name: store.user.displayName }));
    await offerGuestList(store, result);
    go('/player');
  }

  function signInForms() {
    let mode = 'signin';
    const box = h('section', { class: 'card stack' });
    const draw = () => {
      const username = h('input', { class: 'input', autocomplete: 'username', required: true, 'data-testid': 'username' });
      const password = h('input', { class: 'input', type: 'password', autocomplete: mode === 'signin' ? 'current-password' : 'new-password', required: true, 'data-testid': 'password' });
      const display = h('input', { class: 'input', autocomplete: 'name', 'data-testid': 'display-name' });
      const error = h('div', { class: 'notice error', hidden: true, 'data-testid': 'auth-error' });
      const submit = h('button', { class: 'btn primary', type: 'submit', 'data-testid': 'auth-submit' }, mode === 'signin' ? tx('Sign in') : tx('Create account'));
      const form = h('form', { class: 'stack' },
        field(tx('Username'), username),
        mode === 'register' ? field(tx('Display name (optional)'), display) : null,
        field(tx('Password'), password),
        mode === 'register' ? h('p', { class: 'tiny muted', style: { margin: 0 } }, tx('At least 8 characters.')) : null,
        error,
        h('div', { class: 'row' }, submit));
      form.addEventListener('submit', async (e) => {
        e.preventDefault();
        submit.disabled = true;
        error.hidden = true;
        try {
          const result = await store.signIn(username.value.trim(), password.value, {
            register: mode === 'register',
            displayName: display.value.trim(),
          });
          await arrived(result, { registered: mode === 'register' });
        } catch (err) {
          error.textContent = err.message;
          error.hidden = false;
          submit.disabled = false;
        }
      });
      const switcher = server.registrationOpen || mode === 'register'
        ? h('p', { class: 'small muted', style: { margin: 0 } },
          mode === 'signin' ? tx('New here? ') : tx('Already have an account? '),
          h('a', { href: '#', 'data-testid': 'auth-switch', onClick: (e) => { e.preventDefault(); mode = mode === 'signin' ? 'register' : 'signin'; draw(); } },
            mode === 'signin' ? tx('Create an account') : tx('Sign in')))
        : h('p', { class: 'small muted', style: { margin: 0 } }, tx('Registration is closed on this server. Ask its administrator for an account.'));
      box.replaceChildren(
        h('h2', {}, mode === 'signin' ? tx('Sign in') : tx('Create an account')),
        h('p', { class: 'card-sub' }, tx('Sync your learned ayahs, pins and settings across your devices. Without an account everything stays in this browser.')),
        form,
        switcher,
      );
    };
    draw();
    return box;
  }

  function signedIn() {
    const u = store.user;
    const sync = h('span', { class: `badge ${store.syncState === 'synced' ? 'ok' : ''}`, 'data-testid': 'sync-state' }, tx(SYNC_LABELS[store.syncState] ?? store.syncState));

    const displayInput = h('input', { class: 'input', value: u.displayName, maxlength: '64' });
    const profile = h('section', { class: 'card stack' },
      h('div', { class: 'row' }, icon('user'), h('h2', { style: { overflowWrap: 'anywhere', minWidth: 0 } }, u.displayName), h('span', { class: 'spacer' }), u.role === 'admin' ? h('span', { class: 'badge ok' }, tx('Administrator')) : null),
      h('p', { class: 'muted small', style: { margin: 0 } }, `${emailAuth.active ? '' : `${tx('Signed in as {name}', { name: u.username })} · `}${store.learned.size === 1 ? tx('1 learned ayah') : tx('{n} learned ayahs', { n: store.learned.size })} · `, sync),
      emailAuth.active ? null : field(tx('Display name'), displayInput),
      h('div', { class: 'row wrap' },
        emailAuth.active ? null : h('button', {
          class: 'btn', type: 'button',
          onClick: async () => {
            try {
              const res = await api('PATCH', 'account', { displayName: displayInput.value.trim() });
              store.user = res.user;
              store.rememberSession(res.user);
              store.emit('session');
              toast(tx('Saved.'));
            } catch (err) {
              toast(err.message, { error: true });
            }
          },
        }, tx('Save name')),
        u.role === 'admin' ? h('a', { class: 'btn', href: '#/admin' }, icon('shield'), tx('Manage users')) : null,
        h('button', {
          class: 'btn ghost',
          type: 'button',
          'data-testid': 'sign-out',
          onClick: async () => {
            await store.flush();
            if (store.dirty.size && !(await confirmDialog(tx('Sign out with unsaved changes?'), tx('Some changes have not reached the server yet (it may be unreachable). Signing out now loses them.'), { confirm: tx('Sign out'), danger: true }))) return;
            await store.signOut();
            toast(tx('Signed out.'));
          },
        }, icon('logout'), tx('Sign out'))),
    );

    if (emailAuth.active) return [profile, deleteCard({ store })];

    const current = h('input', { class: 'input', type: 'password', autocomplete: 'current-password' });
    const next = h('input', { class: 'input', type: 'password', autocomplete: 'new-password' });
    const pwForm = h('form', { class: 'card stack' },
      h('h2', {}, tx('Change password')),
      h('p', { class: 'card-sub' }, tx('Other devices signed in to this account will be signed out.')),
      field(tx('Current password'), current),
      field(tx('New password (at least 8 characters)'), next),
      h('div', {}, h('button', { class: 'btn', type: 'submit' }, tx('Change password'))));
    pwForm.addEventListener('submit', async (e) => {
      e.preventDefault();
      try {
        await api('POST', 'account/password', { currentPassword: current.value, newPassword: next.value });
        current.value = '';
        next.value = '';
        toast(tx('Password changed.'));
      } catch (err) {
        toast(err.message, { error: true });
      }
    });

    const danger = h('section', { class: 'card stack' },
      h('h2', {}, tx('Delete account')),
      h('p', { class: 'card-sub' }, tx('Removes your account and its learned ayahs, pins and settings from this server. Export first if you want to keep your list.')),
      h('div', {}, h('button', {
        class: 'btn danger', type: 'button',
        onClick: async () => {
          const pw = h('input', { class: 'input', type: 'password', autocomplete: 'current-password' });
          const ok = await dialog({
            title: tx('Delete your account?'),
            content: h('div', { class: 'stack' }, h('p', { class: 'muted' }, tx('This cannot be undone.')), field(tx('Confirm with your password'), pw)),
            actions: [{ label: tx('Cancel'), value: false }, { label: tx('Delete account'), value: true, danger: true }],
          });
          if (!ok) return;
          try {
            await api('DELETE', 'account', { password: pw.value });
            store.forgetSession();
            toast(tx('Account deleted.'));
          } catch (err) {
            toast(err.message, { error: true });
          }
        },
      }, icon('trash'), tx('Delete account'))));

    return [profile, pwForm, danger];
  }

  render();
  const off = store.on((what) => {
    if (what === 'session' || what === 'sync') render();
  });
  return { el: page, destroy: off, title: tx('Account') };
}
