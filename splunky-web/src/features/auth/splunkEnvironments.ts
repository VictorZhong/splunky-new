/** Environments shown in the EnvPicker on the login screen.
 *
 * Naming (handoff §10):
 *   - slug (system)  → "dev", "prod-1", "prod-2"
 *   - label (display) → "DEV", "PROD 1", "PROD 2"
 *
 * The backend currently uses uppercase env keys (`DEV`, `PROD_ON_PREM`,
 * `PROD_AWS`) — see splunky-service `SplunkProperties`. We translate at the
 * edge: `slug` → `apiKey` is what we POST to the backend.
 */

export interface SplunkEnvironment {
  slug: "dev" | "prod-1" | "prod-2";
  label: string;
  apiKey: string;
  url: string;
}

export const splunkEnvironments: SplunkEnvironment[] = [
  {
    slug: "dev",
    label: "DEV",
    apiKey: "DEV",
    url: "https://digital-splunk-search.hk.zzzz:8089",
  },
  {
    slug: "prod-1",
    label: "PROD 1",
    apiKey: "PROD_ON_PREM",
    url: "https://splunk-onprem.example.com:8089",
  },
  {
    slug: "prod-2",
    label: "PROD 2",
    apiKey: "PROD_AWS",
    url: "https://splunk-aws.example.com:8089",
  },
];

export function envBySlug(slug: string): SplunkEnvironment | undefined {
  return splunkEnvironments.find((e) => e.slug === slug);
}
