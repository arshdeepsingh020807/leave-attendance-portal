/** A controllable `prefers-color-scheme` for theme tests. */
let dark = false;
const listeners = new Set<() => void>();

export function installMatchMedia() {
  window.matchMedia = (query: string) =>
    ({
      get matches() {
        return query.includes('dark') ? dark : false;
      },
      media: query,
      onchange: null,
      addEventListener: (_type: string, listener: () => void) => listeners.add(listener),
      removeEventListener: (_type: string, listener: () => void) => listeners.delete(listener),
      addListener: () => undefined,
      removeListener: () => undefined,
      dispatchEvent: () => true,
    }) as unknown as MediaQueryList;
}

export function setSystemDark(value: boolean) {
  dark = value;
  listeners.forEach((listener) => listener());
}

export function resetSystemTheme() {
  dark = false;
  listeners.clear();
}
