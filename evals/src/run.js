// Runs promptfoo, then the whole-run checks. Usage: node src/run.js [output.json] [extra promptfoo arguments]
import { spawnSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { printReport, readRun } from './suite.js';

const args = process.argv.slice(2);
const output = args[0]?.endsWith('.json')
  ? args.shift()
  : `results/${new Date().toISOString().slice(0, 19).replaceAll(':', '-')}.json`;
if (!process.env.GROQ_API_KEY) {
  console.error('GROQ_API_KEY is not set. Nothing was sent.');
  process.exit(2);
}
if (existsSync(output)) {
  console.error(`${output} already exists. Choose another name to keep the earlier run. Nothing was sent.`);
  process.exit(2);
}
const { status } = spawnSync(process.execPath, ['--env-file=promptfoo.env',
  'node_modules/promptfoo/dist/src/entrypoint.js', 'eval', '--no-cache', '--no-share', '-j', '1', '--delay', '25000',
  '-o', output, ...args], { stdio: 'inherit' });
if (!existsSync(output)) {
  console.error('promptfoo wrote no results.');
  process.exit(status || 1);
}
console.log(`Results: ${output}`);
const suitePassed = printReport(readRun(JSON.parse(readFileSync(output, 'utf8'))));
process.exitCode = status || (suitePassed ? 0 : 1);
