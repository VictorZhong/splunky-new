/** Frontend env config. Vite exposes VITE_* envs to the client. */
export const config = {
  apiBaseUrl: (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? "/api",
};
