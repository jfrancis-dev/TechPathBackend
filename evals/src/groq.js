// JavaScript twin of GroqAssessmentClient: same request, same 25-second limit, same single retry.
// test/request.test.js fails if the two drift apart.
import { setTimeout as sleep } from 'node:timers/promises';
import { responseSchema } from './assessment.js';

export const MODEL = 'openai/gpt-oss-20b';
const ENDPOINT = 'https://api.groq.com/openai/v1/chat/completions';
const TIMEOUT_MS = 25_000;

const errorCode = (body) => {
  try {
    return JSON.parse(body)?.error?.code;
  } catch {
    return undefined;
  }
};

/**
 * Returns a promptfoo provider function.
 * The app retries at once. Here the retry waits, only to stay under Groq's per-minute token limit.
 * The wait counts toward neither the 25-second limit nor the reported latency.
 */
export function groqProvider({ endpoint = ENDPOINT, apiKey, retryPauseMs = 25_000 } = {}) {
  const provider = async (prompt) => {
    const key = apiKey ?? process.env.GROQ_API_KEY;
    if (!key) return { error: 'GROQ_API_KEY is not set.' };
    const payload = JSON.stringify({
      model: MODEL,
      messages: [{ role: 'user', content: prompt }],
      reasoning_effort: 'low',
      max_completion_tokens: 1700,
      response_format: {
        type: 'json_schema',
        json_schema: { name: 'techpath_assessment', strict: true, schema: responseSchema },
      },
    });

    const metadata = { attempts: 0, latencyMs: 0 };
    const send = async () => {
      metadata.attempts += 1;
      const started = performance.now();
      try {
        const response = await fetch(endpoint, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${key}` },
          body: payload,
          signal: AbortSignal.timeout(Math.max(1, Math.round(TIMEOUT_MS - metadata.latencyMs))),
        });
        return { status: response.status, body: await response.text() };
      } finally {
        metadata.latencyMs += Math.round(performance.now() - started);
      }
    };

    try {
      let response = await send();
      if (response.status === 400 && errorCode(response.body) === 'json_validate_failed') {
        metadata.firstAttemptError = response.body;
        await sleep(retryPauseMs);
        response = await send();
      }
      if (response.status !== 200) {
        return { error: `API error: ${response.status}\n${response.body}`, metadata };
      }
      const { choices, usage } = JSON.parse(response.body);
      const choice = choices?.[0];
      if (choice?.finish_reason !== 'stop' || typeof choice.message?.content !== 'string') {
        return { error: `Unusable reply, finish_reason: ${choice?.finish_reason}`, metadata };
      }
      return {
        output: choice.message.content,
        tokenUsage: { prompt: usage?.prompt_tokens, completion: usage?.completion_tokens, total: usage?.total_tokens },
        metadata,
      };
    } catch (error) {
      return { error: `Request failed: ${error.message}`, metadata };
    }
  };
  provider.label = `groq:${MODEL}`;
  return provider;
}
