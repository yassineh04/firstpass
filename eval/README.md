# Evaluation cases

Each folder in `cases/` is a pull request with known problems. The `eval` command reviews every case with the same pipeline as the app, matches the findings with the expected problems, writes a report to `results/`, and compares it with the previous report.

```bash
cd backend
./gradlew -q :eval:run --args="eval --provider gemini"   # 30 cases, 2 runs each: about 60 model calls
./gradlew -q :eval:run --args="eval --provider fake"     # checks the harness, no network
```

Without `--provider`, the command uses `FIRSTPASS_LLM_PROVIDER` from the environment or the `.env` file, so name the provider to be sure which one receives the calls.

## The cases

| Group | Cases | Category |
| --- | --- | --- |
| Kotlin and Java bugs | non-null assertion, off-by-one, `==` on Java strings, mutable state shared between requests | bug |
| | unclosed resource, swallowed exception | reliability |
| Vulnerabilities | SQL injection, hard-coded secret, path traversal, missing access control, unsafe deserialization | security |
| Performance | N+1 queries, `in` on a list inside a loop, blocking call in a coroutine, unbounded list | performance |
| TypeScript and Vue | missing `await`, destructured Pinia store, missing `v-for` key | bug |
| | `v-html` on user input | security |
| Risky logic without tests | loyalty discount tiers, money split into installments, proration of a plan change | tests |
| Clean diffs | renames, safe refactorings, documentation, a new test, a computed property | none |

22 cases expect one problem each and 8 clean cases expect none, so each run counts 22 expected problems.

## Case format

```text
cases/<id>/
  diff.patch      output of git diff, one or more files
  expected.json   the problems the review should find
```

```json
{
  "title": "Log user lookups",
  "description": "What the problem is, for humans. Never sent to the model.",
  "expected": [
    { "path": "src/main/kotlin/com/example/users/UserService.kt", "line": 13, "category": "bug", "severity": "major" }
  ]
}
```

- `title` is the pull request title given to the model. Keep it neutral: it must not give the answer away.
- `line` is a line number in the new file, on a line the patch adds. For a missing test, it is the first line of the function that needs one.
- `category` and `severity` use the names of the review output schema: `bug`, `security`, `performance`, `reliability`, `tests`, `readability`, `maintainability`; `critical`, `major`, `minor`, `nit`.
- A case whose id starts with `clean-` has an empty `expected` list: any finding on it is noise.
- Avoid blank context lines in patches (a line holding a single space): editors tend to strip them.
- A fake secret must still be caught by FirstPass's redactor but not by gitleaks, which scans this repository. `kotlin-hardcoded-secret` shows how.

The tests in `backend/eval` check every case: the patch parses, the hunk headers count every line, each expected line is an added line, clean cases expect nothing, and the 22 problems keep their spread over the categories.

## Metrics

- A finding matches an expected problem on the same file, in the same category, at most 3 lines away. Each finding matches at most one problem.
- Precision: matched findings over published findings, inline and summary alike. Recall: problems found over problems expected. Noise: mean number of findings on clean cases.
- Counts are summed over the runs. Reviews that did not complete (provider unavailable, quota) are left out of the metrics. The *Failures* section lists every review with a failed batch or a refused quota, with the provider and the reason (`RATE_LIMITED`, `INVALID_OUTPUT`, ...), never the error text of the provider. In a completed review, the problems of a failed batch count as missed.
- The lists of missed problems and of findings that matched nothing, to judge by hand, only cover the reviews that completed, like the metrics. The report of December 30, 2026 was written before that rule: its list of missed problems also has the two reviews that did not complete.
- The report also compares our input token estimate with the count reported by the provider, to calibrate the batch planner.

Targets: precision of 70 % or more, recall of 60 % or more, noise of 1 or less.

## Comparison with the previous run

Each report `results/<date>-<model>.md` has a summary beside it, `results/<date>-<model>.json`, with the counts of every case. Before any model call, the command reads the latest summary in the folder of the report: file names start with the date, so it is the last one in name order. `--baseline <file>` picks another one.

The comparison only uses the cases both runs have, since a case added or removed changes the numbers without any change in the review. The report shows precision, recall and noise before and after, and lists the cases added and removed. When precision on those cases is lower, by any amount, the command exits with 3: the change being measured should not be merged as it is. It exits with 2 when a review could not be made.

The summary of the first run, `2026-11-08-gemini-3.5-flash-lite.json`, was written later from the per-case table of its report. That is exact: every review of that run completed, and each case expects at most one problem.

The run of December 30, 2026, `2026-12-30-gemini-3.5-flash-lite.md`, is the first one on the 30 cases: precision 77 %, recall 64 %, noise 0. Compared on the first 10 cases, precision went from 100 % to 93 %. One finding explains the drop: the model also reported the fake secret of `kotlin-hardcoded-secret`, which FirstPass already reports itself. Since then, a security finding of the model on the line of a secret found by the redactor is dropped, and that report is the baseline of the next runs.

## On GitHub

The *Evaluation* workflow ([.github/workflows/eval.yml](../.github/workflows/eval.yml)) runs the command on a branch chosen when it is started, from the Actions tab: **Run workflow**, then a provider, a model (empty for the provider's default), the runs of each case and, optionally, the number of a pull request.

- It needs the key of the provider as a repository secret, `GEMINI_API_KEY` or `GROQ_API_KEY` (Settings, Secrets and variables, Actions). A run receives only the key of its provider, so a Gemini run never falls back to Groq.
- The report appears on the page of the run, and the report and its summary are kept 30 days as the `eval-report` artifact. To keep them, add both files to `results/` in the pull request that changes the prompt, the thresholds or the model.
- With a pull request number, a second job posts the metrics and the comparison as a comment on it. Only that job may write, with `issues: write`, and it neither checks out nor builds the code.
- The run fails when precision dropped. The comment is still posted, since that is what the pull request most needs to show.
