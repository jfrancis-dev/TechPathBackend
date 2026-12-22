# TechPath assessment evals

This suite sends 30 synthetic student profiles to the model that writes TechPath's career reports, then checks each reply, and the run as a whole, with fixed rules. It uses [promptfoo](https://www.promptfoo.dev/) 0.126.0. No other LLM grades the output.

The suite reads the prompt, career catalog, questionnaire, and JSON schema from [`src/main/resources`](../src/main/resources), the same files the API uses. Tests fail if the rendered prompt or the Groq request settings stop matching the Java code.

## Setup

You need Node.js 22.22 or later. Run these commands in PowerShell from the repository root.

```powershell
cd evals
npm ci
npm test
```

`npm test` checks the rules, the profiles, and the outgoing request against a local fake server. It needs no key and never calls Groq.

## Run the live evals

First, enter your Groq key. Run this line by itself, because the prompt would read the next pasted line as the key.

```powershell
$groqKey = Read-Host 'Groq key' -AsSecureString
```

Then load it for this PowerShell window and choose a run.

```powershell
$env:GROQ_API_KEY = [System.Net.NetworkCredential]::new('', $groqKey).Password
npm run eval:smoke    # first 3 profiles, about 1 minute
npm run eval:tuning   # the 24 tuning profiles, about 12 minutes
npm run eval          # all 30 profiles, about 15 minutes
Remove-Item Env:GROQ_API_KEY
```

Each run is saved to its own dated file in `evals/results/`, which Git ignores. The command exits with a non-zero code if any check fails. To print the whole-run report for a saved file again, without calling Groq:

```powershell
npm run report results/<file>.json
```

Cases run one at a time, 25 seconds apart, with caching off. If Groq rejects the model's JSON (`json_validate_failed`), the suite retries once, as the API does. It waits 25 seconds first to stay under 8,000 tokens per minute. The API retries at once.

**A full run can use up the daily limit.** Groq [published these limits](https://console.groq.com/docs/rate-limits) for this model on 2026-12-22: 10 requests and 8,000 tokens per minute, and 100 requests and 200,000 tokens per day. A full run uses 30 to 60 requests and about 55,000 tokens. Groq applies the limits to the whole organization, so the live app shares them. Before a run, count every request from the last 24 hours, not only today's, and check your [account's limits](https://console.groq.com/settings/limits).

## Profiles

[`profiles.json`](profiles.json) holds the 24 tuning profiles, and [`held-out-profiles.json`](held-out-profiles.json) holds 6 more. Each has the year level and all 37 answers.

| Group | Profiles | Expected role |
| --- | --- | --- |
| Clear direction | 12, covering all nine catalog roles | Yes, with the reason and the answers behind it |
| Mixed interests | 6 | No |
| Contradictory or all neutral | 6 | No |
| Held-out, clear direction | 6, five of them dislike testing software | Yes, with the reason and the answers behind it |

Use the held-out profiles only to measure a prompt, never to tune it. They were written by the same author as the tuning profiles, so they are not independent.

## What each check covers

| Check | Passes when |
| --- | --- |
| valid schema | The reply is JSON that matches the shared response schema |
| three unique roles | There are exactly three recommendations and no duplicates |
| catalog titles | Every title exactly matches a catalog title, after the hyphen correction below |
| integer scores | Every score is a whole number from 0 to 100 |
| no blank text | All required text and every skill has content |
| no salary figures | No text contains a pay amount, because the app adds salaries itself |
| acceptable role | Clear and held-out profiles: at least one acceptable role is in the top three by score |
| top role acceptable | Clear and held-out profiles: the role with the highest score is acceptable. Ties break by title, as in the API |
| low interest, low scores | No score is above 60 for the all-neutral profile, or above 30 for the profile that dislikes everything |
| role frequency (whole run) | No role is in more than 60% of valid reports, and at least 16 replies are valid |

**Why 60%:** each report names three of nine roles, so the average is 33% per role. The profiles aren't evenly spread, though. A simple picker that uses only the matching activity answers gives its most frequent role 54%. The limit is the same for every role. Invalid replies aren't counted.

The model sometimes writes `Entry‑Level` with a non-breaking hyphen (U+2011) in place of the plain one. The API corrects lookalike hyphens before it checks a title, and these checks make the same correction.

## Results

Model: `openai/gpt-oss-20b` on Groq. Every row and column below is a single run.

### Recommendation variety, 2026-12-23

In the first full run, Junior QA Tester was in 21 of 22 valid reports. It was mostly filler: in 15 of those reports the student was neutral or negative about testing, and the reasons cited general preferences such as structure and routine. The old prompt never said how to weigh answers, how to fill the third place, or what a score means. The new one does, without naming any role.

| Measure | Old prompt | New prompt |
| --- | --- | --- |
| Junior QA Tester share, all 30 profiles | 19 of 27 (70%) | 14 of 29 (48%) |
| Junior QA Tester share, 24 tuning profiles | 18 of 21 (86%) | 14 of 24 (58%) |
| Junior QA Tester picked without interest in testing | 13 | 8 |
| Role frequency check | Fail | Pass |
| Top role acceptable, clear | 7 of 10 | 10 of 12 |
| Top role acceptable, held-out | 5 of 6 | 4 of 5 |
| Acceptable role in top three, clear and held-out | 16 of 16 | 17 of 17 |
| All-neutral scores (limit 60) | 78, 71, 68 | 52, 50, 48 |
| All-dislike scores (limit 30) | 80, 70, 60 | 32, 31, 30 |
| Invalid model replies | 3 | 0 |
| First attempts with invalid JSON | 1, not recovered | 0 |
| Lost to Groq's daily limit | 0 | 1 |
| Profiles passing every check | 21 of 30 | 25 of 30 |

| Role | Old share | New share |
| --- | --- | --- |
| Junior QA Tester / QA Engineer | 70% | 48% |
| Junior Web Developer | 52% | 45% |
| Technical Support (BPO / SaaS Support) | 41% | 38% |
| Junior Network Technician / Infrastructure Technician | 33% | 34% |
| Junior Data Analyst | 30% | 31% |
| IT Support Specialist / Helpdesk | 26% | 31% |
| Software Engineer (Entry-Level) | 22% | 34% |
| Cybersecurity Analyst / SOC Analyst (Entry-Level) | 15% | 17% |
| Junior Mobile Developer | 11% | 21% |

**This is a partial improvement, not a fix.** On the 26 profiles that were valid in both runs, Junior QA Tester went from 18 reports to 12 (exact McNemar test, p = 0.07), so chance could still explain it. On those same profiles, the top role was acceptable for 7 and then 8 of 10 clear profiles, and for 4 of 5 held-out profiles both times.

What got worse or stayed wrong:

- **Software students get Web Developer first.** This went from two to all three of the software profiles, although they dislike design. Held-out accuracy dropped because of it.
- **The all-dislike profile still fails**, by 2 points.
- **The score bands aren't always followed.** Some activities rated "Not sure" still scored 61 to 70.
- **Structure is still used as a reason** in at least four of the eight Junior QA Tester picks without interest in testing.
- **The held-out QA profile has no result for the new prompt**, because that request hit the daily limit.
- **Requests use more tokens**, about 1,900 per reply instead of 1,600.

The prompt states the same 60 and 30 boundaries as the score check, so passing that check shows that the model follows instructions, not that it judges fit better.

### Reply validity, 2026-12-22

These runs used the 24 tuning profiles and the old prompt, before the retry and the newer checks were added.

| Run | Passed | Failed checks | Groq errors | Mean latency |
| --- | --- | --- | --- | --- |
| 1. Original schema, exact title match | 15 | 7 | 2 | 1.1 s |
| 1. Same replies, rescored with the hyphen correction | **22** | 0 | 2 | 1.1 s |
| 2. Experiment: catalog titles listed in the schema | 18 | 0 | 6 | 1.1 s |

- **Hyphens:** run 1 returned a lookalike hyphen all 7 times it recommended Software Engineer or Cybersecurity Analyst. The API rejected those reports with HTTP 502, so it now corrects the hyphen.
- **Schema experiment:** listing the titles in the schema made Groq reject 4 replies that contained the lookalike hyphen. The change was removed.
- **Invalid JSON:** in each run, 2 of 24 replies had the wrong JSON structure and Groq returned error 400. The API and this suite now retry this error once.

## Known limitations

- **Results vary between runs.** Production sets no temperature, so the suite doesn't either. Small differences between single runs may be chance. The old prompt put Junior QA Tester in 95% of reports in one run and 86% in another, on the same 24 profiles.
- **Variety depends on the profiles.** Only 2 of the 24 tuning profiles dislike testing software, while five of the six held-out ones do. Compare the role shares of runs only when they used the same profiles.
- **The top-three role check is lenient.** Random picks would pass about 5 of the 12 clear profiles. The top-role check is stricter.
- **Explanations aren't compared with the answers.** The new prompt asks the model to quote ratings, but no check confirms that the quotes are right.
- **Web and mobile can't be told apart.** The questionnaire asks about them together, so those profiles accept either role.
- **Salary detection uses patterns.** It can miss amounts written in words, such as "twenty thousand pesos".
- **Only the listed files trigger the workflow.** Changing the default model in `application.properties` doesn't start it, so run it by hand after that.

## GitHub Actions

[`llm-evals.yml`](../.github/workflows/llm-evals.yml) runs when a pull request to `main` changes the prompt, schema, catalog, questionnaire, related Java code, or this folder. You can also start it by hand. The unit tests run first. If the `GROQ_API_KEY` secret isn't available, the live job shows as **Skipped** and the run summary says that no model output was tested. Results are uploaded as the `llm-eval-results` artifact, including when a profile fails.
