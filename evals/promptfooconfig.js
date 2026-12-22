// Mirrors the request built by GroqAssessmentClient. test/request.test.js fails if the two drift apart.
import { readFileSync } from 'node:fs';
import { describe, renderPrompt, responseSchema } from './src/assessment.js';
import * as checks from './src/checks.js';

const profiles = JSON.parse(readFileSync(new URL('./profiles.json', import.meta.url), 'utf8'));

export const toRequest = (profile) => ({
  yearLevel: profile.yearLevel,
  answers: profile.optionIds.map((optionId) => ({ questionId: Number.parseInt(optionId, 10), optionId })),
});

const assertion = (metric, value, config) => ({ type: 'javascript', metric, value, ...(config && { config }) });

export default {
  description: 'TechPath career assessment',
  prompts: [{ label: 'assessment-prompt.txt', raw: 'assessment-prompt.txt', function: ({ vars }) => renderPrompt(vars.answers) }],
  providers: [
    {
      id: 'groq:openai/gpt-oss-20b',
      config: {
        reasoning_effort: 'low',
        max_completion_tokens: 1700,
        response_format: {
          type: 'json_schema',
          json_schema: { name: 'techpath_assessment', strict: true, schema: responseSchema },
        },
        omitDefaults: true, // Without this, promptfoo sends temperature 0, which production does not.
        showThinking: false, // Keep reasoning text out of the output that the checks read.
        maxRetries: 0, // Show every raw failure, including the invalid JSON that production retries once.
      },
    },
  ],
  defaultTest: {
    assert: [
      assertion('valid schema', checks.validSchema),
      assertion('three unique roles', checks.threeUniqueRoles),
      assertion('catalog titles', checks.catalogTitlesOnly),
      assertion('integer scores', checks.integerScores),
      assertion('no blank text', checks.noBlankText),
      assertion('no salary figures', checks.noSalaryFigures),
    ],
  },
  tests: profiles.map((profile) => ({
    description: `${profile.id}: ${profile.description}`,
    metadata: { id: profile.id, category: profile.category },
    vars: { answers: describe(toRequest(profile)) },
    assert: profile.acceptableRoles
      ? [assertion('acceptable role', checks.acceptableRoleInTopThree, { acceptableRoles: profile.acceptableRoles })]
      : [],
  })),
  evaluateOptions: { maxConcurrency: 1 },
  sharing: false,
};
