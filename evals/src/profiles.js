import { readFileSync } from 'node:fs';

const read = (name) => JSON.parse(readFileSync(new URL(`../${name}`, import.meta.url), 'utf8'));

export const profiles = read('profiles.json');
/** For measuring only. Do not read these replies while changing the prompt, or they stop being a fair test. */
export const heldOutProfiles = read('held-out-profiles.json');
