# GitHub App setup

FirstPass uses two GitHub Apps:

- a **development app**, whose webhooks are relayed to your machine by [smee.io](https://smee.io);
- a **production app**, whose webhooks go to the AWS Lambda function URL. It is only needed to deploy FirstPass to your own AWS account ([docs/deploy.md](deploy.md)); this project runs locally instead ([ADR 0016](adr/0016-deployment-ready-without-a-cloud-account.md)).

This guide covers the development app. Never commit the private key, the secrets or the `.env` file; `.gitignore` already excludes `.env` and `*.pem`.

## 1. Create a smee channel

Open <https://smee.io/new> and copy the channel URL. Anyone who knows this URL can read the payloads relayed through it, so keep it private and install the app only on a test repository.

## 2. Generate a webhook secret

A random 32-byte value, in hexadecimal. In Git Bash:

```bash
openssl rand -hex 32
```

Or in Windows PowerShell:

```powershell
$bytes = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
-join ($bytes | ForEach-Object { $_.ToString('x2') })
```

## 3. Register the app

On GitHub: **Settings → Developer settings → GitHub Apps → New GitHub App** ([GitHub docs](https://docs.github.com/en/apps/creating-github-apps/registering-a-github-app/registering-a-github-app)).

| Field | Value |
| --- | --- |
| GitHub App name | Unique across GitHub, 34 characters at most, for example `FirstPass Dev <your-username>` |
| Homepage URL | The repository URL |
| Callback URL | `http://127.0.0.1:8081/api/v1/auth/callback` (used by the dashboard sign-in, step 8) |
| Expire user authorization tokens | Keep selected (GitHub recommends it) |
| Request user authorization (OAuth) during installation | Not selected |
| Enable Device Flow | Not selected |
| Webhook: Active | Selected |
| Webhook URL | Your smee channel URL |
| Webhook secret | The value from step 2 |
| SSL verification | Enabled |
| Where can this GitHub App be installed? | Only on this account |

**Repository permissions.** Grant only these; leave everything else on *No access*:

| Permission | Access | Used for |
| --- | --- | --- |
| Pull requests | Read and write | Read pull requests and their files, post reviews and comments |
| Contents | Read-only | Read `.firstpass.yml` from the base branch, compare commits |
| Checks | Read and write | Create and complete the FirstPass check run |
| Issues | Read-only | Receive the comments that hold `/firstpass` commands |
| Metadata | Read-only | Mandatory; repository information, and whether a commenter can push |

**Subscribe to events:** Pull request, Issue comment.

Why these and no more:

- `/firstpass` commands use the **Issue comment** event, which requires at least read access to the **Issues** permission ([webhook events](https://docs.github.com/en/webhooks/webhook-events-and-payloads#issue_comment)). Adding an emoji reaction to a comment would require write access to **Issues**, while a reply comment on a pull request only needs **Pull requests** write ([permissions for GitHub Apps](https://docs.github.com/en/rest/authentication/permissions-required-for-github-apps)). FirstPass therefore answers commands with a comment, never a reaction ([ADR 0022](adr/0022-pull-request-commands.md)).
- The dashboard sign-in needs a **client secret**, generated in the app settings (step 8).

**Updating an app registered before the commands.** In the app settings, open **Permissions & events**, set **Issues** to *Read-only*, select the **Issue comment** event, then **Save changes**. GitHub then asks the owner of each account where the app is installed to approve the new permission: until then, the installation keeps its current permissions ([modifying a GitHub App registration](https://docs.github.com/en/apps/maintaining-github-apps/modifying-a-github-app-registration), [approving updated permissions](https://docs.github.com/en/apps/using-github-apps/approving-updated-permissions-for-a-github-app)). Accept it for the sandbox installation; commands do nothing before that.

## 4. Generate the private key

In the app settings, under **Private keys**, select **Generate a private key**. GitHub downloads a PEM file in PKCS#1 format ([GitHub docs](https://docs.github.com/en/apps/creating-github-apps/authenticating-with-a-github-app/managing-private-keys-for-github-apps)).

1. Move the file **outside the repository folder**.
2. The backend reads keys in PKCS#8, the format that Java's `KeyFactory` supports natively. Convert the key once:

   ```bash
   openssl pkcs8 -topk8 -inform PEM -outform PEM -nocrypt -in firstpass-dev.pem -out firstpass-dev.pkcs8.pem
   ```

3. Private keys do not expire. If one leaks, delete it in the app settings and generate a new one.

## 5. Fill in `.env`

Copy `.env.example` to `.env` at the repository root, then set:

- `GITHUB_APP_ID` and `GITHUB_CLIENT_ID`, shown on the app's **General** page;
- `GITHUB_APP_PRIVATE_KEY_PATH`, the absolute path of the PKCS#8 key;
- `GITHUB_WEBHOOK_SECRET`, the value from step 2;
- `SMEE_URL`, the channel URL from step 1.

## 6. Install the app on a sandbox repository

Create a public test repository, for example `firstpass-sandbox`. On the app page, select **Install App**, choose your account, then **Only select repositories** and pick the sandbox.

## 7. Run FirstPass locally and relay webhooks to it

For a real review, set `FIRSTPASS_LLM_PROVIDER=gemini` and `GEMINI_API_KEY` in `.env`. With `fake`, the review only says that nothing was found.

In a first terminal, start DynamoDB Local and the local server:

```bash
docker compose up -d
cd backend
./gradlew :local-dev:run
```

On start, the server creates the table in DynamoDB Local, which keeps nothing between restarts, and records the app's installations and repositories from GitHub. It then listens on `http://127.0.0.1:8080/webhook` and logs each delivery and each job, without any code or secret.

In a second terminal, relay the webhooks of your smee channel to it:

```bash
npx smee-client@5.0.0 --url https://smee.io/<your-channel> --target http://localhost:8080/webhook
```

Open a pull request on the sandbox repository. The app settings list recent deliveries under **Advanced**, where you can also redeliver one from the last three days.

**Signatures through smee.** smee.io and smee-client read the JSON payload and encode it again before they forward it. The local server still checks GitHub's signature over the bytes it receives, so a delivery whose JSON changes on the way is refused with 401, and the server log says so. Escaped characters and non-ASCII text are the usual cause, so keep the titles and descriptions of test pull requests to plain text. If deliveries keep failing, use a tunnel that forwards the original bytes instead of smee, such as a Cloudflare quick tunnel (`cloudflared tunnel --url http://localhost:8080`), and set the app's webhook URL to the tunnel address followed by `/webhook`. That address changes each time the tunnel starts.

## 8. Sign in to the dashboard API

The dashboard API signs users in with the app's own user authorization ([ADR 0005](adr/0005-github-app-user-authorization.md)). It needs three more settings.

1. In the app settings, on the **General** page, set the **Callback URL** to `http://127.0.0.1:8081/api/v1/auth/callback`, then save. GitHub compares it with the URL the API sends, port included, so replace an older value such as `http://localhost:8080/...` ([GitHub docs](https://docs.github.com/en/apps/creating-github-apps/registering-a-github-app/about-the-user-authorization-callback-url)).
2. On the same page, under **Client secrets**, select **Generate a new client secret**. GitHub shows it only once: put it in `.env` as `GITHUB_CLIENT_SECRET`.
3. Generate the signing key of the session tokens and put it in `.env` as `FIRSTPASS_JWT_SIGNING_KEY`. In Git Bash:

   ```bash
   openssl rand -base64 32
   ```

   Or in Windows PowerShell:

   ```powershell
   $bytes = New-Object byte[] 32
   [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
   [Convert]::ToBase64String($bytes)
   ```

Start DynamoDB Local and the API:

```bash
docker compose up -d
cd backend
./gradlew :api:bootRun
```

Then start the dashboard in another terminal:

```bash
cd frontend
npm run dev
```

Open `http://localhost:5173` and select **Sign in with GitHub**. GitHub asks you to authorize the app the first time, then sends you back to the API, which redirects to the dashboard at `http://localhost:5173/#/auth?code=...`. The dashboard trades the code for the session token and opens **My repositories**, with **Signed in as** and your login in the header. If something goes wrong, the page explains it in your language and offers to sign in again.

To show the **Install the GitHub App** button on the home page, copy `frontend/.env.example` to `frontend/.env.local` and set `VITE_GITHUB_APP_SLUG` to the name in your app's public page address, `https://github.com/apps/<name>` (app settings, **Public page**). Then restart `npm run dev`.

To call the API by hand instead, stop the dashboard first and open `http://127.0.0.1:8081/api/v1/auth/login`: the browser cannot open the dashboard page, so the code stays in the address bar. An address ending in `error=...` names what went wrong (`invalid_state`, `denied`, `missing_code` or `github_unavailable`).

The code works once, within 60 seconds. Trade it for the session token in Windows PowerShell; the token stays in a variable and is never printed:

```powershell
$api = 'http://127.0.0.1:8081/api/v1'
$signedIn = Invoke-RestMethod -Method Post -Uri "$api/auth/exchange" -ContentType 'application/json' -Body (@{ code = '<code>' } | ConvertTo-Json)
$auth = @{ Authorization = "Bearer $($signedIn.token)" }
Invoke-RestMethod -Uri "$api/me" -Headers $auth
Invoke-RestMethod -Uri "$api/installations" -Headers $auth
Invoke-RestMethod -Uri "$api/usage" -Headers $auth
```

The API only lists the installations FirstPass has recorded. Running FirstPass locally (step 7) records them when it starts, and both read the same DynamoDB Local table. With the `id` of an installation from the list, read its repositories, then disable one of yours with the `id` of the repository:

```powershell
Invoke-RestMethod -Uri "$api/installations/<installation id>/repos" -Headers $auth
Invoke-RestMethod -Method Patch -Uri "$api/repos/<repository id>" -Headers $auth -ContentType 'application/json' -Body (@{ enabled = $false } | ConvertTo-Json)
```

Enabling it again takes `@{ enabled = $true }`, and for a private repository `@{ enabled = $true; consent = $true }`. Only an admin of the repository may change it.

Read the settings of a repository, each with its source (`DEFAULT`, `DASHBOARD` or `FILE`), then save dashboard settings with the keys and values of `.firstpass.yml`. A save replaces every dashboard setting, and `@{}` clears them:

```powershell
(Invoke-RestMethod -Uri "$api/repos/<repository id>/settings" -Headers $auth).settings
Invoke-RestMethod -Method Put -Uri "$api/repos/<repository id>/settings" -Headers $auth -ContentType 'application/json' -Body (@{ language = 'fr'; max_comments = 5 } | ConvertTo-Json)
```

The `file` member stays empty until FirstPass has reviewed a pull request of that repository: the review worker keeps a copy of the file it reads at each review. A wrong setting answers 400 with the code `invalid_settings`.

Once FirstPass has reviewed a pull request of the repository, list its reviews, then open one with its `runId`. Each finding has a `url` to its line in the reviewed commit:

```powershell
$page = Invoke-RestMethod -Uri "$api/repos/<repository id>/reviews" -Headers $auth
$page.reviews | Select-Object runId, pullRequest, status, findingsPosted
(Invoke-RestMethod -Uri "$api/reviews/<run id>" -Headers $auth).findings | Select-Object severity, title, url
```

When `$page.next` is not empty, the next page is `"$api/repos/<repository id>/reviews?cursor=$($page.next)"`. To end the session:

```powershell
Invoke-RestMethod -Method Post -Uri "$api/auth/logout" -Headers $auth
```

After the logout, the same token is refused with 401.
