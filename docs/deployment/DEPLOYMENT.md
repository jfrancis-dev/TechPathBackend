# Deploy TechPath

## Local development

Use Java 17, Docker, and PowerShell. Run the commands from the backend repository root. Start a disposable PostgreSQL database bound to localhost.

```powershell
docker run --rm -d --name techpath-local-db -p 127.0.0.1:55432:5432 -e POSTGRES_DB=techpath -e POSTGRES_USER=techpath -e POSTGRES_PASSWORD=local_fixture_only postgres:17-alpine
docker exec techpath-local-db pg_isready -h 127.0.0.1 -U techpath -d techpath
```

If PostgreSQL is still starting, repeat `pg_isready` until it reports that it is accepting connections. Apply the schema once, then run the tests with the local database.

```powershell
Get-Content -Raw src/main/resources/db/migrations/V001__initial_postgresql_schema.sql |
    docker exec -i techpath-local-db psql -v ON_ERROR_STOP=1 -U techpath -d techpath

$env:DB_URL = 'jdbc:postgresql://localhost:55432/techpath'
$env:DB_USERNAME = 'techpath'
$env:DB_PASSWORD = 'local_fixture_only'
.\mvnw.cmd -B -ntp verify
```

The integration test uses the real database and a mocked Groq response. It exercises registration, login, assessment submission, history, and report ownership. To start the API in the same shell, generate a signing key and set the local frontend origin.

```powershell
$jwtBytes = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($jwtBytes)
$rng.Dispose()
$env:JWT_SECRET = [Convert]::ToBase64String($jwtBytes)
$env:CORS_ALLOWED_ORIGIN = 'http://localhost:3000'
.\mvnw.cmd -B -ntp spring-boot:run
```

From a second terminal, run `curl.exe --fail --show-error http://localhost:8080/actuator/health/readiness` and expect `{"status":"UP"}`. To generate an assessment through the running app, set `GROQ_API_KEY` before starting the API. The evaluation example below shows how to enter the key without displaying it. Reuse the same local JWT signing key across restarts when you want existing tokens to stay valid.

For the frontend, install Node.js 24, then run `npm ci`, `npm run lint`, and `npm run dev` from its own repository. The dev server expects the API on `http://localhost:8080`. When you finish testing, stop the API with Ctrl+C and run `docker stop techpath-local-db` to remove the disposable database container. To verify the backend image separately, run `docker build -t techpath-api:local .`.

For a production frontend build, set `VITE_BACKEND_URL` to the publicly accessible HTTPS API origin before `npm run build`. Only public values belong in `VITE_` variables. The Static Web Apps config is included in `dist`. Update its CSP `connect-src` if you move the API to a custom domain.

### Optional live model evaluation

Run the optional live model evaluation in the backend repo using a Groq Free project key and synthetic fixtures:

```powershell
$groqKey = Read-Host 'Groq key' -AsSecureString
$env:GROQ_API_KEY = [System.Net.NetworkCredential]::new('', $groqKey).Password
.\mvnw.cmd '-Dtechpath.liveEval=true' '-Dtest=AssessmentLiveEvaluationTest' test
Remove-Item Env:GROQ_API_KEY
```

The test prints each synthetic case's validation outcome and latency, along with the aggregate. Publish measured values after a successful run.

Local verification on December 3, 2026 passed the PostgreSQL integration test, frontend lint and production build, Docker image build, and Bicep compilation. The API reached readiness in approximately 43 to 56 seconds and used 252 to 256 MiB under a 0.5 vCPU and 1 GiB local Docker limit. Liveness, readiness, and the original JWT worked after a container restart. A browser test with the production security headers and a synthetic API verified all 37 answers, a provider-failure retry, the saved report view, history, and PDF download. Measure Azure startup and memory again before updating the portfolio.

## Prepare accounts and secrets

1. In the Azure Portal, verify that the subscription is active and eligible for the intended regions and SKUs. Register `Microsoft.App` and `Microsoft.Web` if needed. Create a monthly budget of USD 3 or the account-currency equivalent. Set actual alerts at 50%, 80%, and 100% and a forecast alert at 100%.
2. In Supabase, create a new Free project, preferably in Singapore. Use its Connect panel to obtain the shared **Session pooler** host, port 5432, database name, and TLS trust instructions. Apply the versioned schema as the database owner with `ON_ERROR_STOP=1`. Use a separate login role for runtime and permit only `CONNECT` on the database, `USAGE` on the `techpath` schema and its sequences, and `SELECT, INSERT` on `techpath.users` and `techpath.assessments`. Keep the schema outside Supabase Data API exposed schemas.
3. Download the root certificate in **Supabase > Database > Settings > SSL Configuration** and save it as `supabase-ca.crt`. For the owner's `psql` connection, use `sslmode=verify-full` and set `sslrootcert` to that file's path. For Azure, load the certificate into `DB_CA_CERT`. Bicep mounts it at `/etc/techpath-db-ca/supabase-ca.crt`. Set `DB_URL` to `jdbc:postgresql://<pooler-host>:5432/<database>?sslmode=verify-full&sslrootcert=/etc/techpath-db-ca/supabase-ca.crt`. Use the exact Session pooler hostname and the runtime username in the `<role>.<project-ref>` format.
4. Rotate the Google API credential previously tracked in the frontend Git history. Set `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `DB_CA_CERT`, `JWT_SECRET`, and `GROQ_API_KEY` as secure Azure deployment inputs. Keep secrets in process environment or a secure store. Avoid printing environment values or compiled parameter JSON. Clear your shell's secret variables after provisioning.
5. In GitHub, create a protected `production` environment in each repository. In Microsoft Entra ID, create an application and a GitHub federated credential for `repo:<owner>/<backend-repo>:environment:production` with audience `api://AzureADTokenExchange`. Assign it the built-in Container Apps Contributor role scoped to the backend resource group. Configure `AZURE_CLIENT_ID`, `AZURE_TENANT_ID`, `AZURE_SUBSCRIPTION_ID`, `AZURE_RESOURCE_GROUP`, and `AZURE_CONTAINER_APP_NAME` as backend environment variables. The workflow uses OIDC for the API release.
6. After approval to publish, run the backend workflow from `main` with deployment unchecked. Make the initial GHCR package public, confirm an anonymous pull, and record the commit-tagged image reference. This is the image used for the first Bicep deployment.

[Azure GitHub federation](https://learn.microsoft.com/azure/developer/github/connect-from-azure-openid-connect) ? [Supabase session pooler](https://supabase.com/docs/guides/database/connecting-to-postgres) ? [pgJDBC SSL](https://jdbc.postgresql.org/documentation/ssl/)

## Provision and deploy

Run only after approval. The commands below assume Azure CLI and Bicep are installed and the process environment contains the verified settings. Set `TECHPATH_OWNER` to your ownership tag, `TECHPATH_DEPLOY_API` to `true`, and `TECHPATH_IMAGE` to the public SHA-tagged image. Override `TECHPATH_API_REGION` and `TECHPATH_SWA_REGION` if the subscription's provider locations require it. Check that Static Web Apps Free and the Consumption workload profile are available in the selected regions.

```powershell
az login
az account set --subscription '<subscription-id>'
az provider show --namespace Microsoft.Web --query "resourceTypes[?resourceType=='staticSites'].locations"
az provider show --namespace Microsoft.App --query "resourceTypes[?resourceType=='managedEnvironments'].locations"
az bicep build --file infra/main.bicep
$env:DB_CA_CERT = Get-Content -LiteralPath "$env:USERPROFILE/Downloads/supabase-ca.crt" -Raw
az group create --name rg-techpath-prod --location southeastasia --tags project=techpath environment=prod "owner=$env:TECHPATH_OWNER"
az deployment group validate --resource-group rg-techpath-prod --parameters infra/prod.bicepparam --output none
az deployment group what-if --resource-group rg-techpath-prod --parameters infra/prod.bicepparam --result-format ResourceIdOnly
az deployment group create --resource-group rg-techpath-prod --name techpath-prod --parameters infra/prod.bicepparam --output none
az deployment group show --resource-group rg-techpath-prod --name techpath-prod --query properties.outputs
```

The parameters file defaults to Static Web Apps only when `TECHPATH_DEPLOY_API` is unset. Bicep uses the generated frontend hostname for backend CORS. Configure the frontend `production` environment variable `VITE_BACKEND_URL` from the API origin output. In the Static Web Apps Overview page select **Manage deployment token**, then store the value as `AZURE_STATIC_WEB_APPS_API_TOKEN` in the frontend GitHub environment. The manually managed Static Web App uses this scoped token to upload the prebuilt files. Trigger the frontend workflow from `main` after confirming those settings. The backend workflow can deploy a later commit when its deploy option is enabled.

Verify the API liveness and readiness URLs, register a test account, complete a synthetic questionnaire, and download a PDF. Repeat after an idle period to measure cold-start latency. Verify another test account receives a 404 for the first account's report, confirm GitHub deployed the expected SHA, and check actual usage in Cost Management.

## Troubleshooting and rollback

- **Frontend cannot reach the API**. Check the built origin, browser CSP console, frontend hostname, and API CORS setting.
- **Readiness fails**. Check the revision status, run `az containerapp logs show` while a replica is running, and verify database TLS, grants, migrations, and Supabase project state. Resume a paused project in Supabase and restart the API revision if needed.
- **Assessment generation fails**. Check Groq project and model quotas, and verify the configured model supports strict structured outputs. The API returns a retryable message and keeps the questionnaire in the UI.
- **Backend rollback**. Use `az containerapp update -g rg-techpath-prod -n ca-techpath-api --image <previous-approved-image>` and verify that the new revision is ready. Retain at least one previously verified SHA in GHCR.
- **Frontend rollback**. Check out the previous verified frontend commit in a detached worktree, build with the current `VITE_BACKEND_URL`, and deploy its `dist` using the SWA CLI and `SWA_CLI_DEPLOYMENT_TOKEN`. Always roll back to a compatible API response and questionnaire pair. Schema changes should remain compatible with both app versions during a rollout.
