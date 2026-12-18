# 0021. Incremental review sends the pull request's hunks that changed since the last review

- Status: Accepted
- Date: 2026-12-17

## Context

Before this decision, each push to a pull request was reviewed in full. The fingerprints of the comments already published kept FirstPass from repeating itself, but each push still sent the whole diff to the model again. That spent the free token allowances and gave the model more room for new false positives on code it had already seen.

The pull request state keeps `lastReviewedSha`, the last commit FirstPass reviewed. GitHub can show what changed since then with [Compare two commits](https://docs.github.com/en/rest/commits/commits#compare-two-commits) (`GET /repos/{owner}/{repo}/compare/{base}...{head}`, Contents read). Four facts from its documentation shape the design:

- The diff of a three-dot comparison starts from the merge base. Only `status: ahead` means that the head comes after the reviewed commit, so that the diff starts from that commit. After a force-push, the status is `diverged` or `behind`, or the old commit may be gone.
- The list of changed files "includes up to 300 changed files for the entire comparison", and it comes with the first page of results.
- The endpoint answers 404 or 422 when it cannot compare, without saying which case gives which code.
- A review comment must target a line of the pull request's diff. A line changed since the last review is not always in that diff: if it was changed back to what the base branch has, the pull request no longer shows it.

## Decision

On a `synchronize` event, when the pull request has a last reviewed commit, the worker asks GitHub for the files changed from that commit to the head. It then keeps, from the pull request's own diff, the hunks that touch a changed line. A line counts as touched when it was added since the last review, or when lines were removed right next to it. Only these hunks are sent to the model, with the line numbers of the pull request's diff.

The worker reviews the whole pull request instead in these cases:

- on `opened`, `reopened` and `ready_for_review`;
- when the comparison is not `ahead`;
- when GitHub answers 404 or 422;
- when the comparison lists 300 files, since the list may then be incomplete.

A file of the comparison without a patch (binary, or too large for GitHub) keeps its whole pull request diff. The review summary says "changed since `<short id>` (the last reviewed commit)", in English or in French.

## Alternatives considered

- **Send the comparison's patch itself.** It is smaller, but its line numbers belong to another diff. A comment on a line the pull request no longer shows would make GitHub refuse the whole review (HTTP 422), and every inline comment would move to the summary.
- **Keep whole files, not hunks.** It is simpler, but a one-line fix in a large file would send the whole file again, which is what the incremental review is meant to avoid.
- **Keep reviewing everything on each push, with fingerprints only.** No comment is repeated, but the model reads the same code again on each push, which spends the free allowances fastest.

## Consequences

- Positive: a push after a review sends only the hunks it touched. When the pull request shows nothing that changed, no model is called, and the check run concludes with success.
- Positive: every comment targets a line of the pull request's diff, as before.
- Positive: the property tests check that narrowing only ever removes whole hunks of the pull request, and never renumbers a line.
- Negative: the model no longer sees the hunks of the pull request that did not change since the last review. A problem that spans an old hunk and a new one may be missed until a full review. `/firstpass review` will force a full review once commands exist.
- Negative: one more GitHub call per push. The answer asks for one commit per page, so it stays small.
