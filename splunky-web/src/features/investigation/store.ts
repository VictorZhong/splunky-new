/** In-memory store for query results + Ask-drawer conversations. Keyed by
 * investigation id. The input page writes fresh results; the results page can
 * also hydrate this store from GET /api/investigations/:id when route state is
 * missing. */
import { useSyncExternalStore } from "react";
import type { InvestigationSnapshot } from "@/features/investigation/api";
import type { ChatMessage, QueryResult } from "@/features/investigation/types";

interface Entry {
  result: QueryResult;
  conversation: ChatMessage[];
}

const store = new Map<string, Entry>();
const listeners = new Set<() => void>();
let revision = 0;

function emit() {
  revision++;
  listeners.forEach((l) => l());
}

export const investigationStore = {
  get(id: string) {
    return store.get(id);
  },
  set(id: string, result: QueryResult) {
    const existing = store.get(id);
    store.set(id, { result, conversation: existing?.conversation ?? [] });
    emit();
  },
  setSnapshot(snapshot: InvestigationSnapshot) {
    store.set(snapshot.investigationId, {
      result: snapshot.result,
      conversation: snapshot.conversation,
    });
    emit();
  },
  appendMessages(id: string, messages: ChatMessage[]) {
    const existing = store.get(id);
    if (!existing) return;
    store.set(id, {
      result: existing.result,
      conversation: [...existing.conversation, ...messages],
    });
    emit();
  },
  replaceResult(id: string, result: QueryResult) {
    const existing = store.get(id);
    store.set(id, { result, conversation: existing?.conversation ?? [] });
    emit();
  },
  delete(id: string) {
    store.delete(id);
    emit();
  },
  subscribe(listener: () => void) {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
  revision: () => revision,
};

/** Subscribe to the entry for a given investigation id and re-render when it
 * mutates. Returns `undefined` until the input page hydrates the store. */
export function useInvestigation(id: string): Entry | undefined {
  return useSyncExternalStore(
    investigationStore.subscribe,
    () => store.get(id),
    () => store.get(id),
  );
}
