import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { catalog } from '../src/assessment.js';
import { MAX_ROLE_SHARE, MIN_VALID_REPLIES, readRun, roleFrequency, roleShares, summarize } from '../src/suite.js';

const fixture = (name) => JSON.parse(readFileSync(new URL(`./fixtures/${name}`, import.meta.url), 'utf8'));
const good = fixture('good.json');
const titles = catalog.map((career) => career.title);
const QA = 'Junior QA Tester / QA Engineer';

/** A full reply that differs from the good fixture only in its roles and scores. */
const reply = (roles) => ({
  ...good,
  recommendations: roles.map(([title, matchPercentage]) => ({ ...good.recommendations[0], title, matchPercentage })),
});
const resultsFile = (entries) => ({
  results: {
    results: entries.map(({ id = 'mixed-06-broad', roles, response }, testIdx) => ({
      testIdx, testCase: { metadata: { id } }, response: response ?? (roles ? { output: reply(roles) } : { error: '400 json_validate_failed' }),
    })),
  },
});
const run = (entries) => readRun(resultsFile(entries));

/** Rotates through the catalog, so every role gets an equal share. */
const balanced = (count) => Array.from({ length: count }, (_, index) =>
  ({ roles: [0, 1, 2].map((offset) => [titles[(index * 3 + offset) % 9], 70]) }));
/** `count` replies in which `title` appears `times` times. */
const withRole = (title, times, count) => {
  const others = titles.filter((other) => other !== title);
  return Array.from({ length: count }, (_, index) => {
    const picks = [0, 1, 2].map((offset) => others[(index * 3 + offset) % 8]);
    return { roles: (index < times ? [title, ...picks.slice(1)] : picks).map((name) => [name, 70]) };
  });
};

test('role frequency passes a balanced run', () => {
  assert.deepEqual(roleFrequency(run(balanced(27))), { pass: true, reason: 'OK' });
});

test('role frequency applies the same limit to every role', () => {
  for (const title of titles) {
    assert.equal(roleFrequency(run(withRole(title, 12, 20))).pass, true, `${title} at the limit`);
    const over = roleFrequency(run(withRole(title, 13, 20)));
    assert.equal(over.pass, false, `${title} over the limit`);
    assert.ok(over.reason.includes(`${title} is in 13 of 20 valid reports (65%, limit 60%)`), over.reason);
  }
  assert.equal(MAX_ROLE_SHARE, 0.6);
});

test('role frequency ignores invalid replies', () => {
  const duplicateRole = { roles: [[QA, 70], [QA, 60], [titles[0], 50]] };
  const wrongTitle = { roles: [[QA, 70], ['Game Designer', 60], [titles[0], 50]] };
  const notJson = { response: { output: '{"summary":' } };
  // 13 of 20 valid replies is over the limit. Counting the ten invalid ones as reports would hide it.
  const mixed = run([...withRole(QA, 13, 20), ...Array(4).fill({}), ...Array(2).fill(notJson),
    ...Array(2).fill(duplicateRole), ...Array(2).fill(wrongTitle)]);
  assert.equal(mixed.length, 30);
  assert.equal(roleShares(mixed)[0].reports, 13);
  assert.equal(roleFrequency(mixed).pass, false);
});

test('role frequency fails when too few replies are valid', () => {
  const result = roleFrequency(run([...balanced(MIN_VALID_REPLIES - 1), ...Array(15).fill({})]));
  assert.equal(result.pass, false);
  assert.match(result.reason, /Only 15 valid replies/);
  assert.equal(roleFrequency(run(balanced(MIN_VALID_REPLIES))).pass, true);
});

test('invalid JSON on the first attempt is reported apart from the final result', () => {
  const firstAttemptError = '{"error":{"code":"json_validate_failed"}}';
  const summary = summarize(run([
    balanced(1)[0],
    { response: { output: reply(balanced(1)[0].roles), metadata: { attempts: 2, firstAttemptError } } },
    { response: { error: 'API error: 400 json_validate_failed', metadata: { attempts: 2, firstAttemptError } } },
    { response: { error: 'API error: 429' } },
  ]));
  assert.deepEqual([summary.profiles, summary.valid, summary.firstAttemptFailures, summary.recoveredByRetry], [4, 2, 2, 1]);
});

// first-run.json holds the roles and scores from the first full live run on 2026-12-22, copied from its results file.
test('the saved first run fails the new checks', () => {
  const firstRun = run(fixture('first-run.json'));
  assert.deepEqual(roleFrequency(firstRun), { pass: false, reason: `${QA} is in 21 of 22 valid reports (95%, limit 60%)` });

  const summary = summarize(firstRun);
  assert.deepEqual([summary.valid, summary.firstAttemptFailures], [22, 2]);
  assert.deepEqual(summary.topThree.clear, { passed: 10, total: 10, failed: [] });
  assert.deepEqual(summary.topRole.clear, { passed: 9, total: 10, failed: ['clear-05-software-logic'] });
  assert.deepEqual(summary.lowInterest, [
    { id: 'neutral-01-all-neutral', limit: 60, scores: [78, 65, 60] },
    { id: 'neutral-03-dislikes-everything', limit: 30, scores: [85, 75, 70] },
  ]);
});
