// JSON API client for server.py. Mutations carry the CSRF header the server requires.

export class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export async function api(method, path, body, { timeout = 0, leaving = false } = {}) {
  const headers = { 'X-Requested-With': 'learned-ayahs' };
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

/**
 * Whether this page is served by server.py (accounts, sync, audio cache) or a static host.
 * A server that answered before is remembered, so starting offline still uses the account's
 * local copy and the audio saved for offline (reachable: false until it answers again).
 */
export async function probeServer() {
  try {
    const health = await api('GET', 'health', undefined, { timeout: PROBE_TIMEOUT_MS });
    try {
      localStorage.setItem(SERVER_KEY, JSON.stringify(health));
    } catch {
      // storage unavailable: nothing to remember
    }
    return { available: true, reachable: true, ...health };
  } catch (err) {
    // Out of reach, out of order or too busy (429). A 404 is a host without one.
    if (err.status === 0 || err.status >= 500 || err.status === 429) {
      try {
        const saved = JSON.parse(localStorage.getItem(SERVER_KEY) ?? 'null');
        if (saved) return { ...saved, available: true, reachable: false };
      } catch {
        // storage unavailable: nothing remembered
      }
    }
    return { available: false, reachable: false };
  }
}
