# 0017. Dashboard settings use the file's rules, and the file comes from the last review

- Status: Accepted
- Date: 2026-12-11

## Context

Admins can change the settings of a repository in the dashboard (FR-17). The `.firstpass.yml` file on the base branch still wins over them (ADR 0008). The settings page must therefore show the value used for each setting and where it comes from: the default, the dashboard or the file.

Two questions follow.

- **Validation.** The file already has rules for each setting: accepted values, number ranges, valid glob patterns, and so on. The dashboard needs the same rules. Writing them again as Jakarta Bean Validation annotations on a request class would give two sets of rules that can drift apart.
- **Reading the file.** To show the file's values, the API would read `.firstpass.yml` from GitHub as the app, with an installation token. That needs the app's private key. Today only the review worker holds that key. The API holds the OAuth client secret and the session signing key, and the user's GitHub token is dropped after sign-in (ADR 0005).

## Decision

1. **The dashboard uses the keys and values of `.firstpass.yml`.** For example, a save sends `{"language": "fr", "max_comments": 5}`. Core reads the request body with the same rules as the file, with these differences:
   - One wrong setting refuses the whole save. The answer is `400 invalid_settings`, with an `errors` list that gives each wrong setting, the problem and what the setting accepts. Nothing is saved.
   - `version` and `enabled` are refused. The repository switch (`PATCH /repos/{repoId}`) enables a repository, and a private repository needs consent.
   - What the dashboard stores has limits. Instructions longer than the model reads (1,000 characters) are refused; for the file, they are only cut. `include` and `exclude` take at most 50 patterns of at most 200 characters each. An answer lists at most 50 errors, and setting names in it are cut to 100 characters.
   - A save replaces all the dashboard settings and records the admin's login and the time.

   There is no Bean Validation.
2. **The review worker keeps a copy of the file it reads.** At each review, it writes what it read to `REPO#{repoId}`, `FILE_SETTINGS`: the branch, the time, the settings and the problems, or the fact that there is no file. The copy keeps neither the invalid values nor the YAML parser's messages, because both are repository content. The instructions in the copy are what the model receives: secrets are redacted and the text is cut to 1,000 characters. The API reads this copy, so it never calls GitHub as the app and never holds the private key.
3. **Each value is explained by the merge order of the review.** The file comes first, then the dashboard, then the default.

## Alternatives considered

- **Bean Validation on a request class.** It is the usual approach in Spring, but it would repeat the file's rules in a second place.
- **The API reads the file from GitHub at each page view.** The value would always be current. But the private key would also be in the API, a public endpoint, and each view would cost one more GitHub call.
- **The API reads the file with the user's token.** The token would have to be stored for the whole session, against ADR 0005.

## Consequences

- Positive: there is one set of rules for the file and for the dashboard; the private key stays in the review worker; the page explains every value.
- Negative: the copy is only as recent as the last review. A change to the file appears after the next review on that repository, and a repository that was never reviewed shows no file. Each review job writes one more small item to the provisioned table.
