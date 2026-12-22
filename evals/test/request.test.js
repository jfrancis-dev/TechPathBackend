// Runs the real promptfoo CLI against a local fake server. Nothing here can reach Groq.
import assert from 'node:assert/strict';
import { execFile } from 'node:child_process';
import { mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { createServer } from 'node:http';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { after, before, test } from 'node:test';
import { fileURLToPath } from 'node:url';
import config from '../promptfooconfig.js';
import { renderPrompt, responseSchema } from '../src/assessment.js';
import { readRun, summarize } from '../src/suite.js';

const root = fileURLToPath(new URL('..', import.meta.url));
const good = JSON.parse(readFileSync(new URL('./fixtures/good.json', import.meta.url), 'utf8'));
const work = mkdtempSync(join(tmpdir(), 'techpath-evals-'));
const requests = [];
let exitCode;
let results;
let resultsText;

const reply = (content) => [200, JSON.stringify({
  choices: [{ index: 0, finish_reason: 'stop', message: { role: 'assistant', content, reasoning: 'Fake reasoning.' } }],
  usage: { prompt_tokens: 10, completion_tokens: 5, total_tokens: 15 },
})];
const goodReply = reply(JSON.stringify(good));
const invalidJson = [400, '{"error":{"code":"json_validate_failed"}}'];
// One entry per request, in the order of the profiles in stub.config.js.
const replies = [
  goodReply, // clear-01: valid, but without the support role it expects.
  invalidJson, goodReply, // mixed-01: recovers on the retry.
  goodReply, // neutral-01: valid, but its scores are too high for a neutral profile.
  invalidJson, invalidJson, // mixed-02: the retry fails too.
  reply(JSON.stringify(good).slice(0, 200)), // mixed-03: cut-off JSON.
];

before(async () => {
  const server = createServer(async (request, response) => {
    let body = '';
    for await (const chunk of request) body += chunk;
    requests.push(JSON.parse(body));
    response.setHeader('Content-Type', 'application/json');
    const [status, content] = replies[requests.length - 1] ?? [500, 'Unexpected request'];
    response.writeHead(status).end(content);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));

  const env = { ...process.env, STUB_URL: `http://127.0.0.1:${server.address().port}`, PROMPTFOO_CONFIG_DIR: work };
  delete env.GROQ_API_KEY;
  const output = join(work, 'results.json');
  exitCode = await new Promise((resolve) => {
    execFile(process.execPath, ['--env-file=promptfoo.env', 'node_modules/promptfoo/dist/src/entrypoint.js', 'eval',
      '-c', 'test/stub.config.js', '--no-cache', '--no-share', '--no-write', '--no-table', '-o', output],
    { cwd: root, env, timeout: 90_000 }, (error) => resolve(error ? error.code : 0));
  });
  server.close();
  resultsText = readFileSync(output, 'utf8');
  results = JSON.parse(resultsText).results.results;
});

after(() => rmSync(work, { recursive: true, force: true, maxRetries: 5 }));

test('promptfoo sends exactly the production request, with no added temperature', () => {
  assert.equal(requests.length, replies.length);
  assert.deepEqual(requests[0], {
    model: 'openai/gpt-oss-20b',
    messages: [{ role: 'user', content: renderPrompt(config.tests[0].vars.answers) }],
    reasoning_effort: 'low',
    max_completion_tokens: 1700,
    response_format: {
      type: 'json_schema',
      json_schema: { name: 'techpath_assessment', strict: true, schema: responseSchema },
    },
  });
});

test('the settings above are still the ones in GroqAssessmentClient', () => {
  const read = (path) => readFileSync(new URL(`../../src/main/${path}`, import.meta.url), 'utf8');
  const body = read('java/com/techpath/service/GroqAssessmentClient.java').match(/var body = Map\.of\(([\s\S]*?)\n\s*\);/);
  assert.equal(body?.[1].replace(/\s+/g, ' ').trim(), [
    '"model", model,',
    '"messages", List.of(Map.of("role", "user", "content", prompt)),',
    '"reasoning_effort", "low",',
    '"max_completion_tokens", 1700,',
    '"response_format", Map.of("type", "json_schema", "json_schema",',
    'Map.of("name", "techpath_assessment", "strict", true, "schema", schema))',
  ].join(' '), 'The production request changed. Update src/groq.js and this test together.');
  assert.match(read('resources/application.properties'), /^techpath\.groq\.model=\$\{GROQ_MODEL:openai\/gpt-oss-20b\}\r?$/m);
});

test('promptfoo runs every check and reports failures', () => {
  assert.equal(exitCode, 100);
  const byId = Object.fromEntries(results.map((result) => [result.testCase.metadata.id, result]));
  const outcome = (id) => byId[id].gradingResult.componentResults
    .map((component) => [component.assertion.metric, component.pass]);
  const failed = (id) => outcome(id).filter(([, pass]) => !pass).map(([metric]) => metric).sort();
  assert.equal(outcome('clear-01-helpdesk').length, 8);
  assert.deepEqual(failed('clear-01-helpdesk'), ['acceptable role', 'top role acceptable']);
  assert.deepEqual(failed('mixed-01-code-and-people'), []);
  assert.deepEqual(failed('neutral-01-all-neutral'), ['low interest, low scores']);
  assert.match(byId['mixed-02-data-and-security'].error, /json_validate_failed/);
  assert.equal(failed('mixed-03-design-and-testing').length, 6);
});

test('the whole-run report reads a real promptfoo results file', () => {
  const summary = summarize(readRun({ results: { results } }));
  assert.deepEqual([summary.profiles, summary.valid, summary.firstAttemptFailures, summary.recoveredByRetry], [5, 3, 2, 1]);
  assert.ok(!resultsText.includes('fake-key'), 'The results file must not hold the API key.');
});
