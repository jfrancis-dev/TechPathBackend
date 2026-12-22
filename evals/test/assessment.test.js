import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import config, { toRequest } from '../promptfooconfig.js';
import { catalog, describe, questionnaire, renderPrompt } from '../src/assessment.js';

const javaFixture = (name) =>
  readFileSync(new URL(`../../src/test/resources/prompt/${name}`, import.meta.url), 'utf8').replaceAll('\r\n', '\n');
const profiles = JSON.parse(readFileSync(new URL('../profiles.json', import.meta.url), 'utf8'));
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

test('there are 24 distinct profiles in the agreed mix', () => {
  const count = (category) => profiles.filter((profile) => profile.category === category).length;
  assert.deepEqual(
    [profiles.length, count('clear'), count('mixed'), count('neutral-or-contradictory')], [24, 12, 6, 6]);
  assert.equal(new Set(profiles.map((profile) => profile.id)).size, 24);
  assert.equal(new Set(profiles.map((profile) => profile.optionIds.join())).size, 24);
  assert.equal(config.tests.length, 24);
});

test('every profile selects one valid option for all 37 questions', () => {
  for (const profile of profiles) {
    assert.ok(profile.description, profile.id);
    assert.deepEqual(toRequest(profile).answers.map((answer) => answer.questionId),
      questionnaire.questions.map((question) => question.id), profile.id);
    assert.doesNotThrow(() => describe(toRequest(profile)), profile.id);
  }
});

test('clear profiles cover all nine roles and cite answers they really contain', () => {
  const titles = catalog.map((career) => career.title);
  assert.deepEqual([...new Set(clear.flatMap((profile) => profile.acceptableRoles))].sort(), titles.toSorted());
  for (const profile of clear) {
    const cited = profile.why.match(/\b\d{1,2}[a-e]\b/g);
    assert.ok(cited?.length >= 2, profile.id);
    assert.deepEqual(cited.filter((id) => !profile.optionIds.includes(id)), [], profile.id);
  }
});

test('only clear profiles have expected roles', () => {
  for (const [index, profile] of profiles.entries()) {
    assert.equal(Boolean(profile.acceptableRoles), profile.category === 'clear', profile.id);
    assert.equal(config.tests[index].assert.length, profile.category === 'clear' ? 1 : 0, profile.id);
  }
});
