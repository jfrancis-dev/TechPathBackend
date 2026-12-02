# Deployment checklist

## Before approval

- [ ] Rotate the Google key exposed in Git history and verify any currently hosted application using it.
- [ ] Confirm both workflows validate without production deployment. Verify frontend lint, production build, backend tests, container startup, and PostgreSQL integration.
- [ ] Run the synthetic provider evaluation with free projects and record results in the README. Check Google's unpaid-service terms before enabling the Gemini key on a public release.
- [ ] Confirm selected regions, SKU availability, container memory and cold-start behavior, subscription eligibility, and budget alerts.
- [ ] Check whether the old MySQL plan needs a separate backup. The approved Supabase launch starts with an empty database. Aiven lists December 21, 2026 as the retirement date for its Free MySQL plan. [Aiven retirement notice](https://aiven.io/docs/products/mysql/howto/mysql-free-tier-migration-options)

## After approval

- [ ] Apply the schema to the new Supabase database. Validate least-privilege runtime access and verified TLS using the downloaded Supabase root certificate.
- [ ] Set GitHub environments, Azure federation, secure runtime settings, and the frontend deployment token.
- [ ] Publish and verify a public SHA-tagged image. Run Bicep validation and what-if, then provision the Azure resources.
- [ ] Confirm readiness and deploy the frontend build configured with the API HTTPS origin.
- [ ] Test sign-up, login, submission, saved result ownership, history, PDF, and one cold start with synthetic data.

## After release

- [ ] Confirm cost and health metrics, a working budget alert, and that the backend scales to zero.
- [ ] Record the tested SHA, rollback image, and frontend commit.
- [ ] Add the verified demo and source links and measured evaluation evidence to the TechPath r?sum? entry.
