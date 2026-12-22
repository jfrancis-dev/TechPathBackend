// Deterministic checks. Each one takes the model output and returns a promptfoo grading result.
import Ajv from 'ajv';
import { catalog, responseSchema } from './assessment.js';

const matchesSchema = new Ajv({ allErrors: true }).compile(responseSchema);
const catalogTitles = new Set(catalog.map((career) => career.title));

const grade = (problems) => ({
  pass: problems.length === 0,
  score: problems.length === 0 ? 1 : 0,
  reason: problems.length === 0 ? 'OK' : problems.join('; '),
});

/** promptfoo passes structured output as an object, or as a string when it could not parse it. */
const check = (findProblems) => (output, context) => {
  let report = output;
  if (typeof output === 'string') {
    try {
      report = JSON.parse(output);
    } catch (error) {
      return grade([`Output is not valid JSON: ${error.message}`]);
    }
  }
  if (report === null || typeof report !== 'object') {
    return grade(['Output is not a JSON object']);
  }
  return grade(findProblems(report, context));
};

/** The same correction as AssessmentService.validateAndEnrich(): lookalike hyphens become plain ones. */
const plainHyphens = (title) =>
  typeof title === 'string' ? title.replace(/[\u2010-\u2015\u2212]/g, '-') : title;

export const rolesOf = (report) =>
  Array.isArray(report.recommendations)
    ? report.recommendations.map((role) => ({ ...role, title: plainHyphens(role?.title) }))
    : [];

export const validSchema = check((report) =>
  matchesSchema(report) ? [] : matchesSchema.errors.map((error) => `${error.instancePath || '/'} ${error.message}`));

export const threeUniqueRoles = check((report) => {
  const titles = rolesOf(report).map((role) => role.title);
  const problems = titles.length === 3 ? [] : [`Expected 3 recommendations, got ${titles.length}`];
  if (new Set(titles).size !== titles.length) {
    problems.push(`Duplicate recommendation in: ${titles.join(', ')}`);
  }
  return problems;
});

export const catalogTitlesOnly = check((report) => {
  const roles = rolesOf(report);
  if (roles.length === 0) return ['No recommendations to check'];
  return roles.filter((role) => !catalogTitles.has(role.title)).map((role) => `Not a catalog title: "${role.title}"`);
});

export const integerScores = check((report) => {
  const roles = rolesOf(report);
  if (roles.length === 0) return ['No recommendations to check'];
  return roles
    .filter(({ matchPercentage: score }) => !Number.isInteger(score) || score < 0 || score > 100)
    .map((role) => `Score for "${role.title}" is not an integer from 0 to 100: ${role.matchPercentage}`);
});

/** Same required fields as AssessmentService.validateAndEnrich(). */
export const noBlankText = check((report) => {
  const required = {
    summary: report.summary,
    'unfairAdvantage.title': report.unfairAdvantage?.title,
    'unfairAdvantage.description': report.unfairAdvantage?.description,
    'roadblockAnalysis.roadblock': report.roadblockAnalysis?.roadblock,
    'roadblockAnalysis.potentialOutcome': report.roadblockAnalysis?.potentialOutcome,
  };
  const problems = [];
  rolesOf(report).forEach((role, index) => {
    for (const field of ['title', 'description', 'reasoning']) {
      required[`recommendations[${index}].${field}`] = role[field];
    }
    const skills = Array.isArray(role.skillsNeeded) ? role.skillsNeeded : [];
    if (skills.length === 0) problems.push(`recommendations[${index}].skillsNeeded is empty`);
    skills.forEach((skill, position) => {
      required[`recommendations[${index}].skillsNeeded[${position}]`] = skill;
    });
  });
  for (const [field, value] of Object.entries(required)) {
    if (typeof value !== 'string' || value.trim() === '') problems.push(`${field} is blank`);
  }
  return problems;
});

// "Large" amounts need a thousands separator, a k suffix, or 4+ digits, so "PHP 8" (the language) is not a salary.
const LARGE = String.raw`(?:\d{1,3}(?:,\d{3})+|\d+(?:\.\d+)?\s?k|\d{4,})\b`;
const SALARY_PATTERNS = [
  /(?:[₱$€£]|\bUS\$)\s?\d/i,
  new RegExp(String.raw`\b(?:PHP|USD|P)\s?${LARGE}`, 'i'),
  /\d\s?k?\s?(?:pesos?|dollars?|PHP|USD)\b/i,
  /\b\d+k?\s?(?:-|–|—|to)\s?\d+k\b/i,
  new RegExp(String.raw`\b(?:salar(?:y|ies)|wages?|pay|pays|paid|compensation|income|earn(?:s|ing|ings)?)\b[^.!?\n]{0,60}?(?<![\w-])(?!(?:19|20)\d\d\b)${LARGE}`, 'i'),
  new RegExp(String.raw`(?<![\w-])${LARGE}\s?(?:\/|per |a |each )\s?(?:month|mo|year|yr|annum)\b`, 'i'),
];

const textsIn = (value) => {
  if (typeof value === 'string') return [value];
  return value !== null && typeof value === 'object' ? Object.values(value).flatMap(textsIn) : [];
};

export const noSalaryFigures = check((report) =>
  textsIn(report).flatMap((text) => {
    const match = SALARY_PATTERNS.map((pattern) => text.match(pattern)).find(Boolean);
    return match ? [`Salary figure "${match[0]}" in: ${text}`] : [];
  }));

/** Only for clear profiles. The acceptable roles come from the assertion's config. */
export const acceptableRoleInTopThree = check((report, context) => {
  const topThree = rolesOf(report)
    .toSorted((a, b) => b.matchPercentage - a.matchPercentage)
    .slice(0, 3)
    .map((role) => role.title);
  const { acceptableRoles } = context.config;
  return topThree.some((title) => acceptableRoles.includes(title))
    ? []
    : [`Expected one of [${acceptableRoles.join(', ')}] but the top three were [${topThree.join(', ')}]`];
});

/** Clear profiles only, and stricter than the check above. Ties break by title, as in validateAndEnrich(). */
export const topRoleAcceptable = check((report, context) => {
  const [top] = rolesOf(report).toSorted((a, b) =>
    b.matchPercentage - a.matchPercentage || (a.title < b.title ? -1 : Number(a.title > b.title)));
  const { acceptableRoles } = context.config;
  return acceptableRoles.includes(top?.title)
    ? []
    : [`Expected the top role to be one of [${acceptableRoles.join(', ')}] but it was "${top?.title}"`];
});

/** Only for profiles that show little interest. The limit comes from the assertion's config. */
export const scoresWithinLimit = check((report, context) => {
  const roles = rolesOf(report);
  if (roles.length === 0) return ['No recommendations to check'];
  const { maxScore } = context.config;
  return roles.filter((role) => !(role.matchPercentage <= maxScore))
    .map((role) => `"${role.title}" scored ${role.matchPercentage}, above the limit of ${maxScore} for this profile`);
});
