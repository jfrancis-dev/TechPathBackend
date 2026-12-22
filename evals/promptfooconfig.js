import { describe, renderPrompt } from './src/assessment.js';
import * as checks from './src/checks.js';
import { groqProvider } from './src/groq.js';
import { heldOutProfiles, profiles } from './src/profiles.js';

export const toRequest = (profile) => ({
  yearLevel: profile.yearLevel,
  answers: profile.optionIds.map((optionId) => ({ questionId: Number.parseInt(optionId, 10), optionId })),
});

const assertion = (metric, value, config) => ({ type: 'javascript', metric, value, ...(config && { config }) });

const toTest = (profile, set) => {
  const { acceptableRoles, maxScore } = profile;
  return {
    description: `${profile.id}: ${profile.description}`,
    metadata: { id: profile.id, category: profile.category, set },
    vars: { answers: describe(toRequest(profile)) },
    assert: [
      ...(acceptableRoles ? [
        assertion('acceptable role', checks.acceptableRoleInTopThree, { acceptableRoles }),
        assertion('top role acceptable', checks.topRoleAcceptable, { acceptableRoles }),
      ] : []),
      ...(maxScore !== undefined ? [assertion('low interest, low scores', checks.scoresWithinLimit, { maxScore })] : []),
    ],
  };
};

export default {
  description: 'TechPath career assessment',
  prompts: [{ label: 'assessment-prompt.txt', raw: 'assessment-prompt.txt', function: ({ vars }) => renderPrompt(vars.answers) }],
  providers: [groqProvider()],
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
  tests: [...profiles.map((profile) => toTest(profile, 'tuning')), ...heldOutProfiles.map((profile) => toTest(profile, 'held-out'))],
  evaluateOptions: { maxConcurrency: 1 },
  sharing: false,
};
