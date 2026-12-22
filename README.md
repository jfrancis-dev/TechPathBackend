# TechPath Backend

The Spring Boot API behind TechPath, a career exploration app for Filipino IT students and early-career learners. It turns a 37-question assessment into three career recommendations with estimated fit scores, supporting reasons, and skills to try.

[Live demo](https://green-rock-0f37e8600.4.azurestaticapps.net) · [Sample report](https://github.com/jfrancis-dev/techPath#sample-assessment) · [Frontend repository](https://github.com/jfrancis-dev/techPath) · [Live API readiness](https://ca-techpath-api.proudplant-cc723185.southeastasia.azurecontainerapps.io/actuator/health/readiness)

**Stack** · Java 17, Spring Boot 4.1, Spring Security, Supabase PostgreSQL, Groq, Docker, and Azure Container Apps.

## How the LLM integration works

1. **Validate the answers.** Spring Boot checks the submitted option IDs and maps them to server-owned questionnaire text. The prompt includes those selections, the year level, and the career catalog. It excludes names, emails, and account IDs.
2. **Generate a structured report.** A Java HTTP client calls Groq with a strict JSON schema and a 25-second time limit. If Groq reports that the generated JSON broke the schema, the client retries once within that limit. The default model is `openai/gpt-oss-20b`.
3. **Check and save the result.** The service requires three distinct catalog roles, scores between 0 and 100, and usable explanations and skills. It fills salary and difficulty from the app catalog, sorts by estimated fit, and stores the accepted report as PostgreSQL JSONB.

The API uses BCrypt password hashes and signed JWTs. Report reads are scoped to the authenticated account. Each API instance allows two concurrent generations and applies a two-minute cooldown per account.

## API at a glance

| Method and path | Access | What it does |
| --- | --- | --- |
| `POST /api/auth/register` | Public | Create an account and return a JWT |
| `POST /api/auth/login` | Public | Verify credentials and return a JWT |
| `POST /api/assessments` | Bearer token | Generate and save a report, then return its session ID |
| `GET /api/assessments/{id}` | Report owner | Return the analysis for a saved report |
| `GET /api/assessments/latest` | Bearer token | Return the account's latest report or HTTP 204 |
| `GET /actuator/health/liveness` | Public | Check whether the API process is alive |
| `GET /actuator/health/readiness` | Public | Check whether the API can serve requests and reach PostgreSQL |

## Review the code

| Area | Where to start |
| --- | --- |
| Questionnaire and prompt | [Answer validation](src/main/java/com/techpath/service/AssessmentQuestionnaire.java) · [Assessment service](src/main/java/com/techpath/service/AssessmentService.java) |
| LLM response contract | [Groq client](src/main/java/com/techpath/service/GroqAssessmentClient.java) · [JSON schema](src/main/resources/assessment-response-schema.json) |
| Prompt and LLM evals | [Prompt template](src/main/resources/assessment-prompt.txt) · [Career catalog](src/main/resources/career-catalog.json) · [Eval suite and results](evals/README.md) |
| Auth and persistence | [Spring Security config](src/main/java/com/techpath/config/SecurityConfig.java) · [PostgreSQL schema](src/main/resources/db/migrations/V001__initial_postgresql_schema.sql) |
| Release and infrastructure | [GitHub Actions](.github/workflows/backend.yml) · [Dockerfile](Dockerfile) · [Azure Bicep](infra/main.bicep) |

## Run the checks locally

With Java 17, run the contract tests from PowerShell. They cover questionnaire validation, invalid model reports, catalog enrichment, and JWT verification. They run without a database or a Groq key.

```powershell
.\mvnw.cmd -B -ntp '-Dtest=AssessmentContractTests' test
```

The [local setup guide](docs/deployment/DEPLOYMENT.md#local-development) shows how to start the API and run the PostgreSQL integration test with a mocked model response. It also includes an optional live model evaluation with synthetic inputs.

The [LLM eval suite](evals/README.md) sends 30 synthetic profiles through the production prompt, schema, and model settings, then checks each report with fixed rules.

## Deploy on Azure

GitHub Actions verifies the API against PostgreSQL and publishes a commit-tagged, non-root Docker image to GitHub Container Registry. The release job uses GitHub OIDC to deploy the image and waits for the new Azure revision to pass readiness.

Bicep configures Azure Container Apps Consumption with 0.5 vCPU, 1 GiB of memory, and zero to one replica. The frontend stays available on Azure Static Web Apps while the API is idle. The first API request after idle may take longer while Spring Boot starts.

[Architecture diagram](docs/deployment/ARCHITECTURE.md) · [Azure deployment runbook](docs/deployment/DEPLOYMENT.md#provision-and-deploy) · [Release checklist](docs/deployment/DEPLOYMENT_CHECKLIST.md) · [Cost assumptions](docs/deployment/COST_ANALYSIS.md) · [Architecture decisions](docs/deployment/ADR.md)
