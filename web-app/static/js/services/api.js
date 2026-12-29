// JSON API client for server.py, and for the same API on AWS. Mutations carry the CSRF header server.py
// requires; on AWS the person is known by a token instead of a cookie (services/emailAuth.js).

export class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

let bearer = null;
/** Where the token comes from, for what belongs to a person; null when a cookie does it. */
export function setBearer(source) {
  bearer = source;
}
const PERSONAL = ['data', 'account'];

export async function api(method, path, body, { fresh = false, timeout = 0, leaving = false } = {}) {
  const headers = { 'X-Requested-With': 'learned-ayahs' };
  const personal = bearer && PERSONAL.includes(path);
  if (personal) headers.Authorization = `Bearer ${await bearer({ fresh })}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const text = body === undefined ? undefined : JSON.stringify(body);
  let res;
  try {
    res = await fetch(`api/${path}`, {
      method,
      headers,
      credentials: 'same-origin',
      body: text,
      ...(timeout ? { signal: AbortSignal.timeout?.(timeout) } : {}),
      // So that it still arrives once the page is gone; a browser takes no more than 64 KB that way.
      ...(leaving && text?.length < 60_000 ? { keepalive: true } : {}),
    });
  } catch {
    throw new ApiError(0, 'offline', 'Could not reach the server.');
  }
  // A token can end early, or this device's clock be wrong: only a new one's refusal means signed out.
  if (personal && res.status === 401 && !fresh) return api(method, path, body, { fresh: true, leaving });
  let data = null;
  try {
    data = await res.json();
  } catch {
    // Non-JSON (e.g. a static host with no API): treated as "no server".
  }
  if (!res.ok || data === null) {
    throw new ApiError(res.status, data?.error ?? 'error', data?.message ?? `Request failed (${res.status}).`);
  }
  return data;
}

const SERVER_KEY = 'la:v1:server';
/** The tokens of someone signed in by email (services/emailAuth.js). */
export const TOKENS_KEY = 'la:v1:tokens';

/** The app starts without a server that takes longer than this to say it is there. */
const PROBE_TIMEOUT_MS = 6000;

/** How long a start waits for each answer that it can do without: this device has its own copy of the list. */
const START_WAIT_MS = 1500;

/** What `answer` gives, or `otherwise` when a start has waited long enough for it. */
export function soon(answer, otherwise) {
  let timer;
  const enough = new Promise((resolve) => { timer = setTimeout(resolve, START_WAIT_MS, otherwise); });
  return Promise.race([answer, enough]).finally(() => clearTimeout(timer));
}

function remembered() {
  try {
    const saved = JSON.parse(localStorage.getItem(SERVER_KEY) ?? 'null');
    return { saved, signedIn: Boolean(saved?.accounts && localStorage.getItem(TOKENS_KEY)) };
  } catch {
    return { saved: null, signedIn: false };
  }
}

/**
 * Whether this page has a server behind it (accounts and sync; server.py relays audio too) or a static host.
 * A server that answered before is remembered, so starting offline still uses the account's
 * local copy and the audio saved for offline (reachable: false until it answers again).
 */
export async function probeServer() {
  const { saved, signedIn } = remembered();
  const asking = askServer();
  // Accounts by email are only there to be signed in to. Nobody is, so nothing here waits for the answer:
  // it is for the next visit. Somebody who is signed in waits a little: they have their local copy.
  if (!saved?.accounts) return asking;
  const before = { ...saved, available: true, reachable: true };
  return signedIn ? soon(asking, before) : before;
}

async function askServer() {
  try {
    const health = await api('GET', 'health', undefined, { timeout: PROBE_TIMEOUT_MS });
    try {
      localStorage.setItem(SERVER_KEY, JSON.stringify(health));
    } catch {
      // storage unavailable: nothing to remember
    }
    return { available: true, reachable: true, ...health };
  } catch (err) {
    const { saved, signedIn } = remembered();
    // Out of reach, out of order or too busy (429). A 404 is a host without one, but the site on AWS answers so
    // too while its accounts are disconnected: whoever is signed in there keeps their list, whatever it says.
    if (saved && (err.status === 0 || err.status >= 500 || err.status === 429 || signedIn)) {
      return { ...saved, available: true, reachable: false };
    }
    if (saved?.accounts && err.status === 404) {
      try { localStorage.removeItem(SERVER_KEY); } catch { /* storage unavailable */ }
    }
    return { available: false, reachable: false };
  }
}
