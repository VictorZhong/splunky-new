import { config } from "@/app/config";
import { sessionStore } from "@/features/auth/sessionStore";

const SESSION_HEADER = "X-Splunky-Session-Id";

interface BackendSessionResponse {
  sessionId: string;
  user: {
    userId: string;
    username: string;
    displayName: string;
    email: string | null;
    status: string;
  };
  splunkUsername: string;
  environment: string;
  status: string;
  startedAt: string;
  expiresAt: string;
  lastActivityAt: string;
}

/** Build headers including the session id when one is active. */
export function authHeaders(extra?: HeadersInit): HeadersInit {
  const headers = new Headers(extra);
  headers.set("Content-Type", "application/json");
  const session = sessionStore.get();
  if (session) headers.set(SESSION_HEADER, session.sessionId);
  return headers;
}

export async function login(input: {
  envApiKey: string;
  username: string;
  password: string;
}): Promise<void> {
  const res = await fetch(`${config.apiBaseUrl}/sessions/splunk-login`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      splunkUsername: input.username,
      splunkPassword: input.password,
      environment: input.envApiKey,
    }),
  });
  if (!res.ok) {
    const message = await readErrorMessage(res, "We couldn't sign you in.");
    throw new LoginError(message, res.status);
  }
  const body = (await res.json()) as BackendSessionResponse;
  sessionStore.set({
    sessionId: body.sessionId,
    env: body.environment ?? input.envApiKey,
    username: body.splunkUsername ?? body.user?.username ?? input.username,
    expiresAt: body.expiresAt,
  });
}

export async function logout(): Promise<void> {
  const session = sessionStore.get();
  sessionStore.set(null);
  if (!session) return;
  await fetch(`${config.apiBaseUrl}/sessions/current`, {
    method: "DELETE",
    headers: { [SESSION_HEADER]: session.sessionId },
  }).catch(() => {
    /* ignore network errors on logout */
  });
}

export class LoginError extends Error {
  constructor(message: string, public status: number) {
    super(message);
  }
}

async function readErrorMessage(res: Response, fallback: string): Promise<string> {
  try {
    const data = await res.json();
    if (typeof data?.message === "string") return data.message;
  } catch {
    /* ignore */
  }
  return fallback;
}
