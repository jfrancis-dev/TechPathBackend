import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import * as checks from '../src/checks.js';

const goodText = readFileSync(new URL('./fixtures/good.json', import.meta.url), 'utf8');
const context = { config: { acceptableRoles: ['Junior Data Analyst'], maxScore: 95 } };
const checkNames = Object.keys(checks).filter((name) => name !== 'rolesOf');
const failing = (output) =>
  checkNames.filter((name) => !checks[name](output, context).pass).sort();
const broken = (change) => {
  const report = JSON.parse(goodText);
  change(report);
  return report;
};

test('the good fixture passes every check as an object and as a string', () => {
  assert.deepEqual(failing(JSON.parse(goodText)), []);
  assert.deepEqual(failing(goodText), []);
});

// Each bad fixture breaks one rule. The list names every check that should notice, and no other check may fail.
const badFixtures = {
  'a missing required field': [(r) => { delete r.summary; }, ['noBlankText', 'validSchema']],
  'an extra field': [(r) => { r.salary = 'not provided'; }, ['validSchema']],
  'two recommendations': [(r) => { r.recommendations.pop(); }, ['threeUniqueRoles']],
  'four recommendations': [
    (r) => { r.recommendations.push({ ...r.recommendations[0], title: 'Junior Mobile Developer' }); }, ['threeUniqueRoles']],
  'a duplicate role': [(r) => { r.recommendations[2].title = r.recommendations[1].title; }, ['threeUniqueRoles']],
  'a title that is not in the catalog': [(r) => { r.recommendations[0].title = 'QA Engineer'; }, ['catalogTitlesOnly']],
  'a title with different capitalization': [
    (r) => { r.recommendations[0].title = 'Junior QA Tester / QA engineer'; }, ['catalogTitlesOnly']],
  'a wrong title that also has a lookalike hyphen': [
    (r) => { r.recommendations[0].title = 'Software Engineer (Mid\u2011Level)'; }, ['catalogTitlesOnly']],
  'a duplicate role that differs only by hyphen': [(r) => {
    r.recommendations[0].title = 'Software Engineer (Entry-Level)';
    r.recommendations[2].title = 'Software Engineer (Entry\u2011Level)';
  }, ['threeUniqueRoles']],
  'a score above 100': [(r) => { r.recommendations[0].matchPercentage = 101; }, ['integerScores', 'scoresWithinLimit', 'topRoleAcceptable']],
  'a negative score': [(r) => { r.recommendations[0].matchPercentage = -1; }, ['integerScores']],
  'a decimal score': [(r) => { r.recommendations[0].matchPercentage = 74.5; }, ['integerScores', 'validSchema']],
  'blank text': [(r) => { r.roadblockAnalysis.roadblock = '  '; }, ['noBlankText']],
  'a blank skill': [(r) => { r.recommendations[0].skillsNeeded[1] = ''; }, ['noBlankText']],
  'no skills': [(r) => { r.recommendations[0].skillsNeeded = []; }, ['noBlankText']],
  'a salary figure': [(r) => { r.recommendations[0].description += ' Expect ₱25,000 a month.'; }, ['noSalaryFigures']],
  'no acceptable role': [
    (r) => { r.recommendations[1].title = 'Junior Mobile Developer'; }, ['acceptableRoleInTopThree', 'topRoleAcceptable']],
  'an acceptable role that is not the top role': [
    (r) => { r.recommendations[0].matchPercentage = 92; }, ['topRoleAcceptable']],
  'a score above the limit for a low-interest profile': [
    (r) => { r.recommendations[1].matchPercentage = 96; }, ['scoresWithinLimit']],
};

for (const [name, [change, expected]] of Object.entries(badFixtures)) {
  test(`rejects ${name}`, () => assert.deepEqual(failing(broken(change)), expected));
}

test('accepts a lookalike hyphen in a catalog title, as the app does', () => {
  const report = broken((r) => { r.recommendations[1].title = 'Software Engineer (Entry\u2011Level)'; });
  const acceptable = { config: { acceptableRoles: ['Software Engineer (Entry-Level)'] } };
  assert.equal(checks.catalogTitlesOnly(report).pass, true);
  assert.equal(checks.acceptableRoleInTopThree(report, acceptable).pass, true);
  const java = readFileSync(
    new URL('../../src/main/java/com/techpath/service/AssessmentService.java', import.meta.url), 'utf8');
  assert.ok(java.includes(String.raw`replaceAll("[\\u2010-\\u2015\\u2212]", "-")`), 'Java and JavaScript must correct the same hyphens.');
});

test('an acceptable role outside the top three by score does not count', () => {
  const report = broken((r) => {
    r.recommendations[1].matchPercentage = 10;
    r.recommendations.push({ ...r.recommendations[0], title: 'Junior Mobile Developer', matchPercentage: 50 });
  });
  assert.equal(checks.acceptableRoleInTopThree(report, context).pass, false);
});

test('a tie for the top role breaks by title, as in the app', () => {
  const tie = broken((r) => { r.recommendations[0].matchPercentage = r.recommendations[1].matchPercentage; });
  const pass = (title) => checks.topRoleAcceptable(tie, { config: { acceptableRoles: [title] } }).pass;
  assert.equal(pass('Junior Data Analyst'), true);
  assert.equal(pass('Junior QA Tester / QA Engineer'), false);
});

test('every check rejects output that is not a JSON object', () => {
  for (const output of ['', 'Sorry, I cannot help.', goodText.slice(0, -20), 'null', '42', null, undefined]) {
    assert.deepEqual(failing(output), checkNames.toSorted(), `Output: ${output}`);
  }
});

test('salary check separates pay figures from ordinary numbers', () => {
  const flagged = (text) => !checks.noSalaryFigures({ text }).pass;
  for (const text of ['₱25k', 'PHP 25,000', 'Php30000', 'P20k to start', '$1200', '20k–30k', '25,000 pesos',
    'Salaries start around 25,000.', 'You could earn 30k.', 'around 25,000 per month', '25,000/month']) {
    assert.ok(flagged(text), `Should flag: ${text}`);
  }
  for (const text of ['PHP 8', 'Office 365', '24/7 support', '3 years', 'a 90% fit', 'Web 3.0', 'in 2027',
    'earn CompTIA A+ 220-1101', 'earn a certificate in 2027', 'IPv4 and port 8080', 'Good pay matters to you.',
    'You rated high salary as very important.', 'Practice 30 minutes per day', 'step 5 of 10']) {
    assert.ok(!flagged(text), `Should not flag: ${text}`);
  }
});
