// The account page when accounts are by email (services/emailAuth.js): a code to sign in, and one more to
// delete the account. views/account.js shows this or its own forms for server.py.

import { dialog, h, icon, toast } from '../lib/dom.js';
import { api } from '../services/api.js';
import { emailAuth } from '../services/emailAuth.js';

import { tx } from '../core/i18n.js';

function problem(err) {
  // What AWS answers itself, before our code runs, has a status and no code of ours.
  if (err.status === 429) return tx('Too many tries. Wait a little and try again.');
  switch (err.code) {
    case 'offline': return tx('Could not reach the server. Check your connection and try again.');
    case 'invalid_email': return tx('Check the email address and try again.');
    case 'CodeMismatchException': return tx('That code is not right. Check the email and try again.');
    case 'NotAuthorizedException':
    case 'ExpiredCodeException': return tx('That code no longer works. Ask for a new one.');
    case 'too_many':
    case 'LimitExceededException':
    case 'TooManyRequestsException':
    case 'TooManyFailedAttemptsException': return tx('Too many tries. Wait a little and try again.');
    default: return tx('That did not work. Try again in a moment.');
  }
}

function field(label, input) {
  input.id = `f-${input.dataset.testid}`;
  return h('div', { class: 'field' }, h('label', { for: input.id }, label), input);
}

/** For text with an address in it, which may be wider than a phone. */
const BREAKS = { overflowWrap: 'anywhere' };

const errorBox = () => h('div', { class: 'notice error', role: 'alert', hidden: true, 'data-testid': 'auth-error' });

function show(box, message) {
  box.textContent = message;
  box.hidden = !message;
}

const codeInput = () => h('input', {
  class: 'input', inputmode: 'numeric', autocomplete: 'one-time-code', required: true, dir: 'ltr', maxlength: '12', 'data-testid': 'code',
});

/** The two steps. `done(sent, code)` signs in; it may throw. */
export function emailSignIn({ done }) {
  const box = h('section', { class: 'card stack' });
  let sent = null; // what finish() needs, once a code is on its way

  /** Runs one press of a button, once at a time, and says what went wrong. */
  async function attempt(error, buttons, work) {
    if (buttons.some((b) => b.disabled)) return;
    buttons.forEach((b) => { b.disabled = true; });
    show(error, '');
    try {
      await work();
    } catch (err) {
      show(error, problem(err));
    }
    buttons.forEach((b) => { b.disabled = false; });
  }

  function askEmail(typed = '') {
    const email = h('input', { class: 'input', type: 'email', autocomplete: 'email', required: true, dir: 'ltr', maxlength: '254', value: typed, 'data-testid': 'email' });
    const error = errorBox();
    const submit = h('button', { class: 'btn primary', type: 'submit', 'data-testid': 'auth-submit' }, tx('Email me a code'));
    box.replaceChildren(
      h('h2', {}, tx('Sign in or create an account')),
      h('p', { class: 'card-sub' }, tx('Sync your learned ayahs, bookmarks and settings across your devices. Without an account everything stays in this browser.')),
      h('form', {
        class: 'stack',
        onSubmit: (e) => {
          e.preventDefault();
          attempt(error, [submit], async () => {
            sent = await emailAuth.start(email.value);
            askCode();
          });
        },
      }, field(tx('Email'), email), h('p', { class: 'tiny muted', style: { margin: 0 } }, tx('There is no password. We email you a code each time you sign in.')), error, h('div', { class: 'row' }, submit)),
      h('p', { class: 'small muted', style: { margin: 0 } }, tx('Your account keeps your email, learned ayahs, bookmarks, settings and last place. Your voice and your mistakes are never sent.')));
  }

  function askCode() {
    const code = codeInput();
    const error = errorBox();
    const submit = h('button', { class: 'btn primary', type: 'submit', 'data-testid': 'auth-submit' }, tx('Sign in'));
    const again = h('button', {
      class: 'btn', type: 'button', 'data-testid': 'auth-again',
      onClick: () => attempt(error, [submit, again], async () => {
        sent = await emailAuth.start(sent.email);
        code.value = '';
        toast(tx('A new code is on its way.'));
        code.focus();
      }),
    }, tx('Send a new code'));
    box.replaceChildren(
      h('h2', {}, tx('Enter your code')),
      h('p', { class: 'card-sub', role: 'status', style: BREAKS }, tx('We sent a code to {email}. It can take a minute. If it is not there, look in your spam folder.', { email: sent.email })),
      h('form', {
        class: 'stack',
        onSubmit: (e) => {
          e.preventDefault();
          attempt(error, [submit, again], () => done(sent, code.value));
        },
      }, field(tx('Code'), code), error, h('div', { class: 'row wrap' }, submit, again)),
      h('div', {}, h('button', { class: 'btn small ghost', type: 'button', 'data-testid': 'auth-back', onClick: () => askEmail(sent.email) }, tx('Use another email'))));
    code.focus();
  }

  askEmail();
  return box;
}

/** Deleting asks for a new code, as it cannot be undone. */
export function deleteCard({ store }) {
  async function remove(button) {
    button.disabled = true;
    try {
      const sent = await emailAuth.start(store.user.username);
      const code = codeInput();
      const error = errorBox();
      let busy = false;
      const gone = await dialog({
        title: tx('Delete your account?'),
        content: h('div', { class: 'stack' },
          h('p', { class: 'muted' }, tx('This cannot be undone.')),
          h('p', { style: BREAKS }, tx('To delete your account, enter the code we sent to {email}.', { email: sent.email })),
          field(tx('Code'), code), error),
        actions: [
          { label: tx('Cancel'), value: false },
          {
            label: tx('Delete account'), value: true, danger: true,
            onClick: async () => {
              if (busy) return false;
              busy = true;
              show(error, '');
              try {
                await emailAuth.finish(sent, code.value);
                await api('DELETE', 'account');
                return true;
              } catch (err) {
                show(error, problem(err));
                return false; // the dialog stays
              } finally {
                busy = false;
              }
            },
          },
        ],
      });
      if (!gone) return;
      store.forgetSession();
      toast(tx('Account deleted.'));
    } catch (err) {
      toast(problem(err), { error: true });
    } finally {
      button.disabled = false;
    }
  }
  const button = h('button', { class: 'btn danger', type: 'button', 'data-testid': 'delete-account', onClick: () => remove(button) }, icon('trash'), tx('Delete account'));
  return h('section', { class: 'card stack' },
    h('h2', {}, tx('Delete account')),
    h('p', { class: 'card-sub' }, tx('Removes your account, its learned ayahs, bookmarks and settings, for good. Export first if you want to keep your list.')),
    h('div', {}, button));
}
