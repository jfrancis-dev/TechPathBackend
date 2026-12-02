# TechPath architecture

TechPath uses a React and TypeScript SPA with a Java 17 and Spring Boot REST API. The SPA contains the questionnaire, the Philippine career and resource pages, the report view, and PDF rendering. The backend authenticates users, validates each assessment, calls the model, and persists reports. The catalog supplies salary and difficulty values. Generated fit scores are estimates based on questionnaire responses.

```mermaid
flowchart LR
  Browser["Browser and PDF rendering"] -->|"HTTPS: Vite build"| SWA["Azure Static Web Apps Free"]
  Browser -->|"HTTPS: JSON and bearer token"| API["Spring Boot on Azure Container Apps"]
  API -->|"TLS: authenticated SQL"| DB["Supabase PostgreSQL"]
  API -->|"Primary: fixed questionnaire selections"| Gemini["Gemini structured output"]
  API -->|"Fallback: fixed questionnaire selections"| Groq["Groq structured output"]
  FE["Frontend GitHub Actions"] -->|"Prebuilt static files"| SWA
  BE["Backend GitHub Actions"] -->|"Commit-tagged image"| GHCR["GitHub Container Registry"]
  GHCR -->|"Image pull"| API
  BE -->|"Azure workload identity"| API
```

The API derives ownership from the signed JWT subject. It accepts only the configured browser origin via CORS and validates option IDs against the server's questionnaire snapshot. It sends the corresponding questions, answers, and student status to Gemini when its key is configured. If Gemini is unavailable or its report fails validation, the API tries Groq. Provider requests omit names, emails, and account IDs. A shared JSON schema constrains the shape, and the Java service checks role uniqueness, catalog membership, required fields, and score bounds before saving the result. The API returns an error the user can retry when generation fails.

Users and assessments live in a dedicated PostgreSQL schema. The service role can read and insert rows. The database stores validated reports as JSONB and indexes recent assessments by owner. Supabase supplies PostgreSQL only. Application login and authorization stay in Spring Boot.

The two repositories remain independently testable. The frontend refreshes the questionnaire snapshot via `node scripts/export-questionnaire.mjs <backend-path>/src/main/resources/questionnaire.json` when question wording or options change. Synchronize questionnaire changes in both releases. PDFs are produced in the browser, and assessment work runs on demand during requests.

The API scales to zero when idle. A first request can wait for a JVM startup and database connection. In-process submission limits reset on restart. Azure platform metrics supply basic monitoring, and console logs can be inspected while the app is running. Default infrastructure omits persistent log ingestion.
