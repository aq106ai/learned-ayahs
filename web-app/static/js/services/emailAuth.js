// Sign-in by a code sent by email, for the site on AWS: there api/health names an Amazon Cognito client
// under `accounts`. server.py has accounts of its own, with a username and a password, and never uses this.
//
//   start(email)    makes sure the address has an account, then has Cognito email a code
//   finish(…, code) trades the code for tokens
//   token()         the access token that services/api.js sends, renewed when it runs out
//
// The tokens are in localStorage: no page here is made by a server that could read a cookie, and the
// Content-Security-Policy lets no foreign script run. Signing out ends the long-lived one on the server too.

import { ApiError, TOKENS_KEY as KEY, api, setBearer } from './api.js';

const TIMEOUT_MS = 20_000;
/** Renewed this long before it runs out, so that it does not do so on the way. */
const EARLY_MS = 60_000;

let config = null; // { region, clientId }
let renewing = null;
/** Whose tokens this page may use. Another tab may sign in as somebody else: they are not for this one's list. */
let mine = null;

function read() {
  try {
    return JSON.parse(localStorage.getItem(KEY) ?? 'null');
  } catch {
    return null;
  }
}

function write(tokens) {
  try {
    if (tokens) localStorage.setItem(KEY, JSON.stringify(tokens));
    else localStorage.removeItem(KEY);
  } catch {
    // Storage refused: signing in then fails at the next request, with a message.
  }
}

async function cognito(action, payload, { keepalive = false } = {}) {
  let res;
  let data = {};
  try {
    res = await fetch(`https://cognito-idp.${config.region}.amazonaws.com/`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-amz-json-1.1', 'X-Amz-Target': `AWSCognitoIdentityProviderService.${action}` },
      body: JSON.stringify({ ClientId: config.clientId, ...payload }),
      signal: AbortSignal.timeout(TIMEOUT_MS),
      keepalive,
    });
    const text = await res.text();
    if (text) data = JSON.parse(text);
  } catch {
    if (!res || res.ok) throw new ApiError(0, 'offline', 'Could not reach the server.');
  }
  if (!res.ok) throw new ApiError(res.status, String(data.__type ?? 'error').split('#').pop(), data.message ?? 'Sign-in failed.');
  return data;
}

/** What a token says. Only read for display and for the profile's name: the server checks it, not we. */
function claims(token) {
  const part = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
  return JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(part), (c) => c.charCodeAt(0))));
}

function keep(result, before = {}) {
  const tokens = {
    ...before,
    access: result.AccessToken,
    refresh: result.RefreshToken ?? before.refresh,
    until: Date.now() + (result.ExpiresIn ?? 3600) * 1000,
  };
  write(tokens);
  return tokens;
}

/** These tokens if they are this page's person's. */
const own = (tokens) => (tokens && tokens.id === mine ? tokens : null);

async function renew(tokens) {
  try {
    const { AuthenticationResult } = await cognito('InitiateAuth', {
      AuthFlow: 'REFRESH_TOKEN_AUTH',
      AuthParameters: { REFRESH_TOKEN: tokens.refresh },
    });
    // Signed out, or in again, in another tab meanwhile: that stands.
    const now = read();
    if (now?.refresh !== tokens.refresh) return own(now)?.access ?? null;
    return keep(AuthenticationResult, now).access;
  } catch (err) {
    if (/^(NotAuthorized|UserNotFound)Exception$/.test(err.code)) {
      const now = own(read());
      return now && now.refresh !== tokens.refresh ? now.access : null; // ended on the server, or the account is gone
    }
    throw err.status === 0 || err.status >= 500 || /TooMany|Limit/.test(err.code) ? new ApiError(0, 'offline', err.message) : err;
  }
}

export const emailAuth = {
  /** `accounts` from api/health; anything but an email kind leaves this unused. */
  use(accounts) {
    config = accounts?.kind === 'email' ? accounts : null;
    setBearer(config ? (how) => this.token(how) : null);
  },

  get active() {
    return Boolean(config);
  },

  /** Who is signed in on this device, as server.py describes a user; known without the network. */
  user() {
    const tokens = config && read();
    mine = tokens?.id ?? null;
    return mine ? { id: tokens.id, username: tokens.email, displayName: tokens.email, role: 'user' } : null;
  },

  async token({ fresh = false } = {}) {
    const tokens = own(read());
    let access = null;
    if (tokens) {
      if (!fresh && tokens.until - EARLY_MS > Date.now()) return tokens.access;
      renewing ??= renew(tokens).finally(() => { renewing = null; });
      access = await renewing;
    }
    if (!access) throw new ApiError(401, 'signed_out', 'Sign in again.');
    return access;
  },

  /** Has a code sent. What it returns is for finish(). */
  async start(typed) {
    const { email } = await api('POST', 'account/start', { email: typed.trim() });
    const answer = await cognito('InitiateAuth', {
      AuthFlow: 'USER_AUTH',
      AuthParameters: { USERNAME: email, PREFERRED_CHALLENGE: 'EMAIL_OTP' },
    });
    if (answer.ChallengeName !== 'EMAIL_OTP') throw new ApiError(500, 'no_code', 'No code was sent.');
    return { email, session: answer.Session };
  },

  async finish({ email, session }, code) {
    const { AuthenticationResult: result } = await cognito('RespondToAuthChallenge', {
      ChallengeName: 'EMAIL_OTP',
      Session: session,
      ChallengeResponses: { USERNAME: email, EMAIL_OTP_CODE: code.replace(/\s/g, '') },
    });
    if (!result) throw new ApiError(500, 'no_tokens', 'Sign-in did not finish.');
    const { sub } = claims(result.AccessToken);
    keep(result, { id: sub, email });
    return this.user();
  },

  /** Forgets this page's tokens at once; the server hears of it if it can. */
  signOut() {
    const tokens = own(read());
    mine = null;
    if (!tokens) return;
    write(null);
    if (config && tokens.refresh) cognito('RevokeToken', { Token: tokens.refresh }, { keepalive: true }).catch(() => {});
  },
};
