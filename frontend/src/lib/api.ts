/** Same-origin JSON client for the LeaveDesk API: CSRF handling, RFC 9457 problems and session-expiry events. */

export interface FieldErrors {
  [field: string]: string;
}

export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fieldErrors: FieldErrors;
  readonly retryAfterSeconds: number | undefined;

  constructor(status: number, code: string, message: string, fieldErrors: FieldErrors = {}, retryAfterSeconds?: number) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.fieldErrors = fieldErrors;
    this.retryAfterSeconds = retryAfterSeconds;
  }
}

export const NETWORK_ERROR = 'NETWORK_ERROR';

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

type QueryValue = string | number | boolean | null | undefined;
export type QueryParams = Record<string, QueryValue | readonly QueryValue[]>;

interface RequestOptions {
  params?: QueryParams;
  body?: unknown;
  signal?: AbortSignal;
}

const SESSION_EVENT = 'leavedesk:session-expired';
const CSRF_COOKIE = 'XSRF-TOKEN';
/** 401s from these endpoints are answers, not an expired session. */
const SESSION_EXEMPT = ['/api/auth/login', '/api/auth/me'];

const sessionEvents = new EventTarget();

export function onSessionExpired(listener: () => void): () => void {
  sessionEvents.addEventListener(SESSION_EVENT, listener);
  return () => sessionEvents.removeEventListener(SESSION_EVENT, listener);
}

function readCsrfToken(): string | undefined {
  const entry = document.cookie.split('; ').find((part) => part.startsWith(`${CSRF_COOKIE}=`));
  return entry ? decodeURIComponent(entry.slice(CSRF_COOKIE.length + 1)) : undefined;
}

function buildUrl(path: string, params?: QueryParams): string {
  if (!params) return path;
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    for (const item of Array.isArray(value) ? value : [value]) {
      if (item !== undefined && item !== null && item !== '') search.append(key, String(item));
    }
  }
  const query = search.toString();
  return query ? `${path}?${query}` : path;
}

const FALLBACK_MESSAGES: Record<number, string> = {
  400: 'The request contains invalid fields.',
  401: 'Sign in to continue.',
  403: 'You do not have permission to perform this action.',
  404: 'The requested resource was not found.',
  409: 'This record was changed by someone else. Reload and try again.',
  429: 'Too many attempts. Try again later.',
};

async function toApiError(response: Response): Promise<ApiError> {
  let problem: Record<string, unknown> = {};
  try {
    const parsed: unknown = await response.json();
    if (parsed && typeof parsed === 'object') problem = parsed as Record<string, unknown>;
  } catch {
    // Not a JSON body (for example a proxy error page); fall back to the status.
  }
  const fieldErrors: FieldErrors = {};
  if (problem.errors && typeof problem.errors === 'object') {
    for (const [field, message] of Object.entries(problem.errors)) {
      if (typeof message === 'string') fieldErrors[field] = message;
    }
  }
  const header = Number(response.headers.get('Retry-After'));
  const retryAfter = typeof problem.retryAfterSeconds === 'number' ? problem.retryAfterSeconds : header || undefined;
  return new ApiError(
    response.status,
    typeof problem.code === 'string' ? problem.code : `HTTP_${response.status}`,
    typeof problem.detail === 'string'
      ? problem.detail
      : (FALLBACK_MESSAGES[response.status] ?? 'Something went wrong on our side. Try again in a moment.'),
    fieldErrors,
    retryAfter,
  );
}

async function send(method: string, path: string, options: RequestOptions): Promise<Response> {
  const headers = new Headers({ Accept: 'application/json, application/problem+json' });
  if (options.body !== undefined) headers.set('Content-Type', 'application/json');
  if (method !== 'GET') {
    const token = readCsrfToken();
    if (token) headers.set('X-XSRF-TOKEN', token);
  }
  try {
    return await fetch(buildUrl(path, options.params), {
      method,
      headers,
      credentials: 'same-origin',
      body: options.body === undefined ? undefined : JSON.stringify(options.body),
      signal: options.signal,
    });
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') throw error;
    throw new ApiError(0, NETWORK_ERROR, 'We could not reach the server. Check your connection and try again.');
  }
}

/** Asks the server for a fresh CSRF cookie. Needed before sign-in and after the token rotates. */
export async function refreshCsrf(): Promise<void> {
  const response = await send('GET', '/api/auth/csrf', {});
  if (!response.ok) throw await toApiError(response);
}

async function execute(method: string, path: string, options: RequestOptions = {}): Promise<Response> {
  let response = await send(method, path, options);
  if (response.status === 403 && method !== 'GET') {
    const error = await toApiError(response.clone());
    if (error.code === 'CSRF_REJECTED') {
      await refreshCsrf();
      response = await send(method, path, options);
    }
  }
  if (response.ok) return response;

  const error = await toApiError(response);
  const pathname = path.split('?')[0] ?? path;
  if (
    error.status === 401 &&
    (error.code === 'SESSION_EXPIRED' || error.code === 'UNAUTHENTICATED') &&
    !SESSION_EXEMPT.includes(pathname)
  ) {
    sessionEvents.dispatchEvent(new Event(SESSION_EVENT));
  }
  throw error;
}

async function json<T>(method: string, path: string, options?: RequestOptions): Promise<T> {
  const response = await execute(method, path, options);
  if (response.status === 204 || response.headers.get('Content-Length') === '0') return undefined as T;
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

export const api = {
  get: <T>(path: string, params?: QueryParams, signal?: AbortSignal) => json<T>('GET', path, { params, signal }),
  post: <T = void>(path: string, body?: unknown) => json<T>('POST', path, { body }),
  put: <T = void>(path: string, body?: unknown) => json<T>('PUT', path, { body }),
  patch: <T = void>(path: string, body?: unknown) => json<T>('PATCH', path, { body }),
  del: <T = void>(path: string) => json<T>('DELETE', path),
};

function filenameFrom(disposition: string | null): string | undefined {
  if (!disposition) return undefined;
  const encoded = /filename\*\s*=\s*UTF-8''([^;]+)/i.exec(disposition);
  if (encoded?.[1]) return decodeURIComponent(encoded[1].trim());
  return /filename\s*=\s*"?([^";]+)"?/i.exec(disposition)?.[1]?.trim();
}

/** Downloads a CSV or PDF export and saves it under the server-provided file name. */
export async function download(path: string, params: QueryParams | undefined, fallbackName: string): Promise<void> {
  const response = await execute('GET', path, { params });
  const url = URL.createObjectURL(await response.blob());
  const link = document.createElement('a');
  link.href = url;
  link.download = filenameFrom(response.headers.get('Content-Disposition')) ?? fallbackName;
  document.body.append(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(url);
}
