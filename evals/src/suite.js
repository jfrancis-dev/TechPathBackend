// Whole-run checks. They read a promptfoo results file and use the raw replies, so they can rescore old runs too.
import { readFileSync } from 'node:fs';
import { pathToFileURL } from 'node:url';
import { catalog } from './assessment.js';
import * as checks from './checks.js';
import { heldOutProfiles, profiles } from './profiles.js';

// Three of nine roles per report averages 33% per role. A picker that uses only the matching activity answers gives
// its most frequent role (Software Engineer) 54% on these profiles, so 60% leaves room for chance but not for a default answer.
export const MAX_ROLE_SHARE = 0.6;
// With fewer valid replies than this, one or two reports can move a role across the limit.
export const MIN_VALID_REPLIES = 16;

const known = new Map([...profiles, ...heldOutProfiles].map((profile) => [profile.id, profile]));
// What AssessmentService.validateAndEnrich() enforces. The app would reject any other reply.
const appRules = [checks.validSchema, checks.threeUniqueRoles, checks.catalogTitlesOnly, checks.integerScores, checks.noBlankText];

const parse = (output) => {
  if (typeof output !== 'string') return output;
  try {
    return JSON.parse(output);
  } catch {
    return undefined;
  }
};

/** Turns a promptfoo results file into one entry per profile. */
export function readRun(file) {
  return file.results.results.toSorted((a, b) => a.testIdx - b.testIdx).map(({ testCase, response, error }) => {
    const metadata = response?.metadata ?? {};
    const report = parse(response?.output);
    const invalidJson = (text) => Boolean(text?.includes('json_validate_failed'));
    return {
      id: testCase.metadata.id,
      report: appRules.every((rule) => rule(report).pass) ? report : null,
      // Runs saved before the retry existed have one attempt, so their error is the first-attempt error.
      firstAttemptFailed: invalidJson(metadata.firstAttemptError) || invalidJson(response?.error ?? error),
      latencyMs: metadata.latencyMs,
    };
  });
}

const validReports = (run) => run.filter((entry) => entry.report);

/** How often each catalog role appears, over valid replies only. */
export function roleShares(run) {
  const valid = validReports(run);
  return catalog.map(({ title }) => {
    const scores = valid.flatMap(({ report }) =>
      checks.rolesOf(report).filter((role) => role.title === title).map((role) => role.matchPercentage));
    return {
      title,
      reports: scores.length,
      share: valid.length ? scores.length / valid.length : 0,
      averageScore: scores.length ? scores.reduce((sum, score) => sum + score, 0) / scores.length : null,
    };
  }).sort((a, b) => b.reports - a.reports);
}

export function roleFrequency(run) {
  const valid = validReports(run).length;
  if (valid < MIN_VALID_REPLIES) {
    return { pass: false, reason: `Only ${valid} valid replies. The check needs at least ${MIN_VALID_REPLIES}.` };
  }
  const over = roleShares(run).filter((role) => role.share > MAX_ROLE_SHARE);
  return {
    pass: over.length === 0,
    reason: over.map((role) => `${role.title} is in ${role.reports} of ${valid} valid reports `
      + `(${Math.round(role.share * 100)}%, limit ${MAX_ROLE_SHARE * 100}%)`).join('; ') || 'OK',
  };
}

/** Passed and total valid replies for one per-profile check, for the profiles that `config` returns settings for. */
export function tally(run, check, config) {
  const cases = validReports(run).filter(({ id }) => config(known.get(id)));
  const failed = cases.filter(({ id, report }) => !check(report, { config: config(known.get(id)) }).pass);
  return { passed: cases.length - failed.length, total: cases.length, failed: failed.map(({ id }) => id) };
}

export function summarize(run) {
  const withRoles = (heldOut) => (profile) =>
    profile.acceptableRoles && heldOutProfiles.includes(profile) === heldOut && { acceptableRoles: profile.acceptableRoles };
  const firstAttemptFailures = run.filter((entry) => entry.firstAttemptFailed);
  const latencies = run.map((entry) => entry.latencyMs).filter(Number.isFinite);
  return {
    profiles: run.length,
    valid: validReports(run).length,
    invalid: run.filter((entry) => !entry.report).map(({ id }) => id),
    firstAttemptFailures: firstAttemptFailures.length,
    recoveredByRetry: firstAttemptFailures.filter((entry) => entry.report).length,
    meanLatencyMs: latencies.length ? Math.round(latencies.reduce((a, b) => a + b) / latencies.length) : null,
    topThree: { clear: tally(run, checks.acceptableRoleInTopThree, withRoles(false)), heldOut: tally(run, checks.acceptableRoleInTopThree, withRoles(true)) },
    topRole: { clear: tally(run, checks.topRoleAcceptable, withRoles(false)), heldOut: tally(run, checks.topRoleAcceptable, withRoles(true)) },
    lowInterest: validReports(run).filter(({ id }) => known.get(id).maxScore !== undefined).map(({ id, report }) => ({
      id, limit: known.get(id).maxScore, scores: checks.rolesOf(report).map((role) => role.matchPercentage).sort((a, b) => b - a),
    })),
  };
}

export function printReport(run) {
  const summary = summarize(run);
  const line = ({ passed, total, failed }) => `${passed} of ${total}${failed.length ? ` (failed: ${failed.join(', ')})` : ''}`;
  console.log(`\nValid reports: ${summary.valid} of ${summary.profiles}${summary.invalid.length ? ` (invalid: ${summary.invalid.join(', ')})` : ''}`);
  console.log(`First attempts with invalid JSON: ${summary.firstAttemptFailures}, recovered by the retry: ${summary.recoveredByRetry}`);
  if (summary.meanLatencyMs !== null) console.log(`Mean latency: ${summary.meanLatencyMs} ms`);
  for (const [name, result] of [['Acceptable role in top three', summary.topThree], ['Top role acceptable', summary.topRole]]) {
    console.log(`${name}: clear ${line(result.clear)}, held-out ${line(result.heldOut)}`);
  }
  for (const { id, limit, scores } of summary.lowInterest) {
    console.log(`Scores for ${id}: ${scores.join(', ')} (limit ${limit}) ${scores[0] <= limit ? 'PASS' : 'FAIL'}`);
  }
  console.table(roleShares(run).map(({ title, reports, share, averageScore }) =>
    ({ role: title, reports, share: `${Math.round(share * 100)}%`, 'average score': averageScore?.toFixed(1) ?? '-' })));
  if (run.length < MIN_VALID_REPLIES) {
    console.log(`Role frequency: SKIPPED, a run of ${run.length} profiles is too small to judge.`);
    return true;
  }
  const frequency = roleFrequency(run);
  console.log(`Role frequency: ${frequency.pass ? 'PASS' : `FAIL. ${frequency.reason}`}`);
  return frequency.pass;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const file = process.argv[2] ?? 'results/latest.json';
  process.exitCode = printReport(readRun(JSON.parse(readFileSync(file, 'utf8')))) ? 0 : 1;
}
