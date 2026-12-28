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

export async function api(method, path, body, { fresh = false } = {}) {
  const headers = { 'X-Requested-With': 'learned-ayahs' };
  const personal = bearer && PERSONAL.includes(path);
  if (personal) headers.Authorization = `Bearer ${await bearer({ fresh })}`;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  let res;
  try {
    res = await fetch(`api/${path}`, {
      method,
      headers,
      credentials: 'same-origin',
      body: body === undefined ? undefined : JSON.stringify(body),
    });
  } catch {
    throw new ApiError(0, 'offline', 'Could not reach the server.');
  }
  // A token can end early, or this device's clock be wrong: only a new one's refusal means signed out.
  if (personal && res.status === 401 && !fresh) return api(method, path, body, { fresh: true });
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

/**
 * Whether this page has a server behind it (accounts and sync; server.py relays audio too) or a static host.
 * A server that answered before is remembered, so starting offline still uses the account's
 * local copy and the audio saved for offline (reachable: false until it answers again).
 */
export async function probeServer() {
  try {
    const health = await api('GET', 'health');
    try {
      localStorage.setItem(SERVER_KEY, JSON.stringify(health));
    } catch {
      // storage unavailable: nothing to remember
    }
    return { available: true, reachable: true, ...health };
  } catch (err) {
    let saved = null;
    let signedIn = false;
    try {
      saved = JSON.parse(localStorage.getItem(SERVER_KEY) ?? 'null');
      signedIn = Boolean(saved?.accounts && localStorage.getItem(TOKENS_KEY));
    } catch {
      saved = null;
    }
    // Out of reach or out of order. A 404 is a host without one, but the site on AWS answers so too while its
    // accounts are disconnected: whoever is signed in there keeps their list.
    if (saved && (err.status === 0 || err.status >= 500 || (err.status === 404 && signedIn))) {
      return { ...saved, available: true, reachable: false };
    }
    return { available: false, reachable: false };
  }
}
