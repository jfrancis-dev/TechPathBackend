# Architecture decisions

| Decision | Rationale and trade-off |
| --- | --- |
| Azure Container Apps Consumption | Runs the existing non-root Docker image, supports zero replicas, and lets TechPath test its actual deployable artifact. App Service F1 offers a predictable free shared tier, with daily CPU quotas and less control over the scale-to-zero lifecycle. |
| Static Web Apps Free | The existing Vite output is static. Hosting it independently keeps career pages available while the API is asleep and allows the current SPA routes to work directly. |
| Fresh Supabase PostgreSQL Free | Keeps durable data outside ephemeral compute. The IPv4 session pooler works with standard JDBC sessions and allows verified TLS without an IPv4 add-on. The free plan can pause during inactivity and requires manual recovery. |
| Public GHCR image | GitHub Actions can publish commit-tagged images that Azure pulls anonymously. This avoids a paid registry and registry credentials. The image contains compiled application code and public catalog data. |
| Scale to zero | Portfolio usage is intermittent. The first API call can incur a cold start. One replica and a lightweight connection pool keep the starting footprint small. |
| Preserve the two applications | The SPA, Spring MVC endpoints, and repository design already match TechPath's needs. The release focuses on ownership, model contract checks, deployment, and verification. |
| Gemini first with Groq fallback | Gemini Flash-Lite provides the primary generation path when configured. Groq GPT-OSS 120B handles provider errors and invalid reports. Both use the same structured output schema and catalog validation. |

[App Service tiers](https://learn.microsoft.com/azure/app-service/overview-hosting-plans) ? [Supabase pricing](https://supabase.com/pricing) ? [Groq structured output](https://console.groq.com/docs/structured-outputs) · [Gemini structured output](https://ai.google.dev/gemini-api/docs/structured-output)
