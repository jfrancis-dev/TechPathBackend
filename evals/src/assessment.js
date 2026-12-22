// JavaScript twin of AssessmentQuestionnaire.describe() and the prompt rendering in AssessmentService.
// It reads the production resource files, so evals/ holds no copy of the prompt, catalog, or schema.
import { readFileSync } from 'node:fs';

const readResource = (name) =>
  readFileSync(new URL(`../../src/main/resources/${name}`, import.meta.url), 'utf8').replaceAll('\r\n', '\n');

export const questionnaire = JSON.parse(readResource('questionnaire.json'));
export const catalog = JSON.parse(readResource('career-catalog.json'));
export const responseSchema = JSON.parse(readResource('assessment-response-schema.json'));

const roleCatalog = catalog
  .map((career) => `- ${career.title} (skills: ${career.coreSkills.join(', ')})`)
  .join('\n');
const promptTemplate = readResource('assessment-prompt.txt');

/** Takes the same request shape as the API: { yearLevel, answers: [{ questionId, optionId }] }. */
export function describe(request) {
  if (!questionnaire.yearLevels.includes(request.yearLevel)) {
    throw new Error(`Unknown year level: ${request.yearLevel}`);
  }
  const selections = new Map(request.answers.map((answer) => [answer.questionId, answer.optionId]));
  if (request.answers.length !== questionnaire.questions.length || selections.size !== request.answers.length) {
    throw new Error('Select one option for each assessment question.');
  }
  return questionnaire.questions.reduce((text, question) => {
    const option = question.options.find((choice) => choice.id === selections.get(question.id));
    if (!option) {
      throw new Error(`Invalid option for question ${question.id}: ${selections.get(question.id)}`);
    }
    return `${text}\n- ${question.text}: ${option.text}`;
  }, `Student status: ${request.yearLevel}`);
}

// Replacement functions keep "$" sequences literal, like String.replace in Java.
export const renderPrompt = (answers) =>
  promptTemplate.replaceAll('{{roleCatalog}}', () => roleCatalog).replaceAll('{{answers}}', () => answers);
