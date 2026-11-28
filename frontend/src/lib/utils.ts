import { useCallback, useEffect, useRef, useState } from 'react';
import { extendTailwindMerge } from 'tailwind-merge';

/** Knows the design-system scales from index.css so overrides replace, rather than fight, the defaults. */
const merge = extendTailwindMerge({
  extend: {
    theme: {
      shadow: ['1', '2'],
      animate: ['fade-in', 'pop-in', 'slide-in-right', 'slide-in-left'],
    },
  },
});

/** Joins class names; later classes win over conflicting earlier ones. */
export function cn(...parts: (string | false | null | undefined)[]): string {
  return merge(parts.filter(Boolean).join(' '));
}

/** localStorage that never throws (private mode, blocked storage). */
export const storage = {
  get(key: string): string | null {
    try {
      return window.localStorage.getItem(key);
    } catch {
      return null;
    }
  },
  set(key: string, value: string): void {
    try {
      window.localStorage.setItem(key, value);
    } catch {
      // Preference is kept for this page view only.
    }
  },
};

export function useDebouncedValue<T>(value: T, delayMs: number): T {
  const [debounced, setDebounced] = useState(value);
  useEffect(() => {
    const timer = window.setTimeout(() => setDebounced(value), delayMs);
    return () => window.clearTimeout(timer);
  }, [value, delayMs]);
  return debounced;
}

/**
 * Wraps an async handler so repeated calls while one is running are ignored.
 * Prevents duplicate submissions from double clicks before the button re-renders as disabled.
 */
export function useSingleFlight<A extends unknown[]>(handler: (...args: A) => Promise<unknown>) {
  const running = useRef(false);
  const latest = useRef(handler);
  useEffect(() => {
    latest.current = handler;
  });
  return useCallback(async (...args: A) => {
    if (running.current) return;
    running.current = true;
    try {
      await latest.current(...args);
    } finally {
      running.current = false;
    }
  }, []);
}

/** Accepts only same-origin relative paths, so `next` and notification links cannot redirect off-site. */
export function safeInternalPath(path: string | null | undefined): string | undefined {
  return path && path.startsWith('/') && !path.startsWith('//') && !path.startsWith('/\\') ? path : undefined;
}
