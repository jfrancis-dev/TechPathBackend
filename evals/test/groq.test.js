// Runs the client against a local fake server. Nothing here can reach Groq.
import assert from 'node:assert/strict';
import { createServer } from 'node:http';
import { after, before, beforeEach, test } from 'node:test';
import { groqProvider } from '../src/groq.js';

const invalidJson = [400, '{"error":{"code":"json_validate_failed"}}'];
const success = [200, JSON.stringify({ choices: [{ finish_reason: 'stop', message: { content: '{}' } }] })];
let server;
let provider;
let replies;
let requests;

before(async () => {
  server = createServer(async (request, response) => {
    let body = '';
    for await (const chunk of request) body += chunk;
    requests.push(body);
    const [status, reply] = replies.shift();
    response.writeHead(status).end(reply);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  provider = groqProvider({ endpoint: `http://127.0.0.1:${server.address().port}`, apiKey: 'fake-key', retryPauseMs: 0 });
});
beforeEach(() => { requests = []; });
after(() => server.close());

test('retries invalid JSON once with the same request and keeps the first error', async () => {
  replies = [invalidJson, success];
  const result = await provider('prompt');
  assert.equal(result.output, '{}');
  assert.equal(result.metadata.attempts, 2);
  assert.equal(result.metadata.firstAttemptError, invalidJson[1]);
  assert.equal(requests.length, 2);
  assert.equal(requests[0], requests[1]);
});

test('gives up after one retry', async () => {
  replies = [invalidJson, invalidJson, success];
  assert.match((await provider('prompt')).error, /json_validate_failed/);
  assert.equal(requests.length, 2);
});

test('does not retry other errors or unusable replies', async () => {
  const cutOff = [200, JSON.stringify({ choices: [{ finish_reason: 'length', message: { content: '{' } }] })];
  for (const reply of [[400, '{"error":{"code":"invalid_api_key"}}'], [400, 'not json'], [429, '{}'], [500, '{}'], [200, 'not json'], cutOff]) {
    requests = [];
    replies = [reply, success];
    const result = await provider('prompt');
    assert.ok(result.error, reply.join(' '));
    assert.equal(result.metadata.firstAttemptError, undefined);
    assert.equal(requests.length, 1, reply.join(' '));
  }
});
