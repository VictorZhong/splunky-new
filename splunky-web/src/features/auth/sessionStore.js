/**
 * In-memory session store. Per handoff §6.1, Splunk credentials must NEVER
 * be persisted to localStorage / sessionStorage / cookies that survive tab
 * close. Session id lives in module state only — closing the tab logs out.
 */
import { useSyncExternalStore } from "react";
let current = null;
const listeners = new Set();
function emit() {
    listeners.forEach((l) => l());
}
export const sessionStore = {
    get() {
        return current;
    },
    set(session) {
        current = session;
        emit();
    },
    subscribe(listener) {
        listeners.add(listener);
        return () => listeners.delete(listener);
    },
};
export function useSession() {
    return useSyncExternalStore(sessionStore.subscribe, sessionStore.get, () => null);
}
