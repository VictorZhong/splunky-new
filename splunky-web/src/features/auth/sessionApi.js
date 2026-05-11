import { config } from "@/app/config";
import { sessionStore } from "@/features/auth/sessionStore";
const SESSION_HEADER = "X-Splunky-Session-Id";
/** Build headers including the session id when one is active. */
export function authHeaders(extra) {
    const headers = new Headers(extra);
    headers.set("Content-Type", "application/json");
    const session = sessionStore.get();
    if (session)
        headers.set(SESSION_HEADER, session.sessionId);
    return headers;
}
export async function login(input) {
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
    const body = (await res.json());
    sessionStore.set({
        sessionId: body.sessionId,
        env: body.environment,
        username: body.username,
        expiresAt: body.expiresAt,
    });
}
export async function logout() {
    const session = sessionStore.get();
    sessionStore.set(null);
    if (!session)
        return;
    await fetch(`${config.apiBaseUrl}/sessions/current`, {
        method: "DELETE",
        headers: { [SESSION_HEADER]: session.sessionId },
    }).catch(() => {
        /* ignore network errors on logout */
    });
}
export class LoginError extends Error {
    status;
    constructor(message, status) {
        super(message);
        this.status = status;
    }
}
async function readErrorMessage(res, fallback) {
    try {
        const data = await res.json();
        if (typeof data?.message === "string")
            return data.message;
    }
    catch {
        /* ignore */
    }
    return fallback;
}
