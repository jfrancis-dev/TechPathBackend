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

const root = fileURLToPath(new URL('..', import.meta.url));
const good = JSON.parse(readFileSync(new URL('./fixtures/good.json', import.meta.url), 'utf8'));
const work = mkdtempSync(join(tmpdir(), 'techpath-evals-'));
const requests = [];
let exitCode;
let results;

const reply = (content) => JSON.stringify({
  choices: [{ index: 0, finish_reason: 'stop', message: { role: 'assistant', content, reasoning: 'Fake reasoning.' } }],
  usage: { prompt_tokens: 10, completion_tokens: 5, total_tokens: 15 },
});

before(async () => {
  const server = createServer(async (request, response) => {
    let body = '';
    for await (const chunk of request) body += chunk;
    requests.push(JSON.parse(body));
    response.setHeader('Content-Type', 'application/json');
    // First call: valid report, but without the support role that clear-01 expects. Second call: cut-off JSON.
    response.end(reply(requests.length === 1 ? JSON.stringify(good) : JSON.stringify(good).slice(0, 200)));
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
  results = JSON.parse(readFileSync(output, 'utf8')).results.results;
});

after(() => rmSync(work, { recursive: true, force: true, maxRetries: 5 }));

test('promptfoo sends exactly the production request, with no added temperature', () => {
  assert.equal(requests.length, 2);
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
  ].join(' '), 'The production request changed. Update promptfooconfig.js and this test together.');
  assert.match(read('resources/application.properties'), /^techpath\.groq\.model=\$\{GROQ_MODEL:openai\/gpt-oss-20b\}\r?$/m);
});

test('promptfoo runs every check and reports failures', () => {
  assert.equal(exitCode, 100);
  const failedMetrics = (result) => result.gradingResult.componentResults
    .filter((component) => !component.pass).map((component) => component.assertion.metric).sort();
  const [clear, mixed] = results.toSorted((a, b) => a.testIdx - b.testIdx);
  assert.equal(clear.gradingResult.componentResults.length, 7);
  assert.deepEqual(failedMetrics(clear), ['acceptable role']);
  assert.equal(mixed.gradingResult.componentResults.length, 6);
  assert.equal(failedMetrics(mixed).length, 6);
});
