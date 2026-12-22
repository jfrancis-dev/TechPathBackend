import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import config, { toRequest } from '../promptfooconfig.js';
import { catalog, describe, questionnaire, renderPrompt } from '../src/assessment.js';
import { heldOutProfiles, profiles } from '../src/profiles.js';

const javaFixture = (name) =>
  readFileSync(new URL(`../../src/test/resources/prompt/${name}`, import.meta.url), 'utf8').replaceAll('\r\n', '\n');
const all = [...profiles, ...heldOutProfiles];
const clear = profiles.filter((profile) => profile.category === 'clear');

test('renders the same prompt as Java', () => {
  // AssessmentPromptTests holds the Java service to this same expected file.
  const request = JSON.parse(javaFixture('fixed-questionnaire.json'));
  assert.equal(renderPrompt(describe(request)), javaFixture('fixed-questionnaire.prompt.txt'));
});

test('describe rejects selections the API would reject', () => {
  const valid = toRequest(profiles[0]);
  const withFirst = (answer) => ({ ...valid, answers: [answer, ...valid.answers.slice(1)] });
  for (const request of [
    { ...valid, yearLevel: '5th Year College' },
    { ...valid, answers: valid.answers.slice(1) },
    withFirst({ questionId: 1, optionId: '2a' }),
    withFirst({ questionId: 99, optionId: '1a' }),
    withFirst({ questionId: 2, optionId: '2a' }),
  ]) {
    assert.throws(() => describe(request));
  }
});

test('there are 24 tuning profiles and 6 held-out ones, all distinct', () => {
  const count = (category) => profiles.filter((profile) => profile.category === category).length;
  assert.deepEqual(
    [profiles.length, count('clear'), count('mixed'), count('neutral-or-contradictory')], [24, 12, 6, 6]);
  assert.equal(heldOutProfiles.length, 6);
  assert.equal(new Set(all.map((profile) => profile.id)).size, 30);
  assert.equal(new Set(all.map((profile) => profile.optionIds.join())).size, 30);
  assert.deepEqual(config.tests.map((item) => [item.metadata.id, item.metadata.set]),
    [...profiles.map(({ id }) => [id, 'tuning']), ...heldOutProfiles.map(({ id }) => [id, 'held-out'])]);
});

test('every profile selects one valid option for all 37 questions', () => {
  for (const profile of all) {
    assert.ok(profile.description, profile.id);
    assert.deepEqual(toRequest(profile).answers.map((answer) => answer.questionId),
      questionnaire.questions.map((question) => question.id), profile.id);
    assert.doesNotThrow(() => describe(toRequest(profile)), profile.id);
  }
});

test('clear profiles cover all nine roles and cite answers they really contain', () => {
  const titles = catalog.map((career) => career.title);
  assert.deepEqual([...new Set(clear.flatMap((profile) => profile.acceptableRoles))].sort(), titles.toSorted());
  for (const profile of [...clear, ...heldOutProfiles]) {
    const cited = profile.why.match(/\b\d{1,2}[a-e]\b/g);
    assert.ok(cited?.length >= 2, profile.id);
    assert.deepEqual(cited.filter((id) => !profile.optionIds.includes(id)), [], profile.id);
  }
});

test('each profile gets the checks that fit its group', () => {
  for (const [index, profile] of all.entries()) {
    const metrics = config.tests[index].assert.map((item) => item.metric);
    assert.equal(Boolean(profile.acceptableRoles), profile.category === 'clear', profile.id);
    assert.deepEqual(metrics.filter((metric) => metric.includes('role')),
      profile.category === 'clear' ? ['acceptable role', 'top role acceptable'] : [], profile.id);
    assert.equal(metrics.includes('low interest, low scores'), profile.maxScore !== undefined, profile.id);
  }
  assert.deepEqual(all.filter((profile) => profile.maxScore !== undefined).map((profile) => [profile.id, profile.maxScore]),
    [['neutral-01-all-neutral', 60], ['neutral-03-dislikes-everything', 30]]);
});
