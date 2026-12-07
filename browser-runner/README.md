# AI Automation Hub browser runner

This is a separate Playwright service. Do not run it inside the Cloudflare Worker.

## Run

Generate a unique random token (at least 32 characters), set it as `BROWSER_RUNNER_TOKEN` on both the runner and Cloudflare Worker, and set `BROWSER_RUNNER_URL` on the Worker to the runner's HTTPS URL.

```sh
docker build -t ai-automation-hub-browser-runner browser-runner
docker run --rm --read-only --cap-drop=ALL --security-opt=no-new-privileges \
  --tmpfs /tmp:rw,noexec,nosuid,size=256m \
  -e BROWSER_RUNNER_TOKEN='REPLACE_WITH_RANDOM_SECRET' -p 8080:8080 \
  ai-automation-hub-browser-runner
```

Terminate access to cloud metadata, loopback, private networks, and internal DNS at the deployment firewall as well as in the application. The in-process URL/DNS guard is defense in depth, not a replacement for network egress policy; browser DNS can otherwise change after validation. Keep the runner behind HTTPS and do not expose it publicly without a strong token and rate limits.

The runner is stateful and in-memory: sessions are isolated and expire after 30 minutes, session capacity is clamped to 1–32 (default 8), and page-side JavaScript evaluation is limited to 10 seconds; a timed-out evaluation closes that session. Restart terminates active sessions. Use one runner per trusted deployment and do not reuse this service for arbitrary third-party users without additional quotas and audit controls.
