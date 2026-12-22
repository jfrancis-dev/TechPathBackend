# TechPath assessment evals

This suite sends 24 synthetic student profiles to the model that writes TechPath's career reports, then checks each reply with fixed rules. It uses [promptfoo](https://www.promptfoo.dev/) 0.126.0. No other LLM grades the output.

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
npm run eval:smoke   # first 3 profiles, about 1 minute
npm run eval         # all 24 profiles, about 10 minutes
Remove-Item Env:GROQ_API_KEY
```

Results are saved in `evals/results/`, which Git ignores. The command exits with code 100 if any profile fails.

Cases run one at a time, 25 seconds apart, with caching off. Each request can use up to about 2,800 tokens, so this stays under 8,000 tokens per minute. Groq [published these limits](https://console.groq.com/docs/rate-limits) for this model on 2026-12-22: 10 requests and 8,000 tokens per minute, and 100 requests and 200,000 tokens per day. Check your [account's limits](https://console.groq.com/settings/limits) too. Groq applies them to the whole organization, so an eval run can use quota that the live app needs.

## Profiles

[`profiles.json`](profiles.json) holds the year level and all 37 answers for each profile.

| Group | Profiles | Expected role |
| --- | --- | --- |
| Clear direction | 12, covering all nine catalog roles | Yes, with the reason and the answers behind it |
| Mixed interests | 6 | No |
| Contradictory or all neutral | 6 | No |

## What each check covers

| Check | Passes when |
| --- | --- |
| valid schema | The reply is JSON that matches the shared response schema |
| three unique roles | There are exactly three recommendations and no duplicates |
| catalog titles | Every title exactly matches a catalog title, after the hyphen correction below |
| integer scores | Every score is a whole number from 0 to 100 |
| no blank text | All required text and every skill has content |
| no salary figures | No text contains a pay amount, because the app adds salaries itself |
| acceptable role | Clear profiles only: at least one acceptable role is in the top three by score |

The model sometimes writes `Entry‑Level` with a non-breaking hyphen (U+2011) in place of the plain one. The API corrects lookalike hyphens before it checks a title, and these checks make the same correction.

## Results

Model: `openai/gpt-oss-20b` on Groq. Date: 2026-12-22. Each row is one run of all 24 profiles.

| Run | Passed | Failed checks | Groq errors | Mean latency |
| --- | --- | --- | --- | --- |
| 1. Original schema, exact title match | 15 | 7 | 2 | 1.1 s |
| 1. Same replies, rescored with the hyphen correction | **22** | 0 | 2 | 1.1 s |
| 2. Experiment: catalog titles listed in the schema | 18 | 0 | 6 | 1.1 s |

- **Hyphens:** run 1 returned a lookalike hyphen all 7 times it recommended Software Engineer or Cybersecurity Analyst. The API rejected those reports with HTTP 502, so it now corrects the hyphen.
- **Schema experiment:** listing the titles in the schema made Groq reject 4 replies that contained the lookalike hyphen. The change was removed.
- **Invalid JSON:** in each run, 2 of 24 replies had the wrong JSON structure and Groq returned error 400. The API now retries this error once.

The rescored row is the current configuration. The suite has not been run live since the hyphen correction and the retry were added.

## Known limitations

- **Invalid JSON will often fail a full run.** The suite counts each raw model failure, without the API's retry. At about 2 in 24 replies, most full runs will have at least one failure.
- **Results vary between runs.** Production sets no temperature, so the suite doesn't either. Small differences between single runs may be chance.
- **The role check is lenient.** Random picks would pass about 5 of the 12 clear profiles. In run 1, Junior QA Tester appeared in 21 of 22 reports, and no check flags that.
- **Explanations aren't compared with the answers.** One smoke-run report called a student neutral about coding when they had chosen "Strongly dislike".
- **Web and mobile can't be told apart.** The questionnaire asks about them together, so those profiles accept either role.
- **Salary detection uses patterns.** It can miss amounts written in words, such as "twenty thousand pesos".
- **Only the listed files trigger the workflow.** Changing the default model in `application.properties` doesn't start it, so run it by hand after that.

## GitHub Actions

[`llm-evals.yml`](../.github/workflows/llm-evals.yml) runs when a pull request to `main` changes the prompt, schema, catalog, questionnaire, related Java code, or this folder. You can also start it by hand. The unit tests run first. If the `GROQ_API_KEY` secret isn't available, the live job shows as **Skipped** and the run summary says that no model output was tested. Results are uploaded as the `llm-eval-results` artifact, including when a profile fails.
