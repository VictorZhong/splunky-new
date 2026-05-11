/**
 * In-memory session store. Per handoff §6.1, Splunk credentials must NEVER
 * be persisted to localStorage / sessionStorage / cookies that survive tab
 * close. Session id lives in module state only — closing the tab logs out.
 */
import { useSyncExternalStore } from "react";

export interface Session {
  sessionId: string;
  env: string;
  username: string;
  expiresAt: string | null;
}

let current: Session | null = null;
const listeners = new Set<() => void>();

function emit() {
  listeners.forEach((l) => l());
}

export const sessionStore = {
  get(): Session | null {
    return current;
  },
  set(session: Session | null) {
    current = session;
    emit();
  },
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
};

export function useSession(): Session | null {
  return useSyncExternalStore(sessionStore.subscribe, sessionStore.get, () => null);
}
