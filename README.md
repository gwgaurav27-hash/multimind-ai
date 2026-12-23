# MultiMind AI – All AI in One Place

Send one prompt to multiple AI models (OpenAI and Gemini), compare answers
side by side, and let an AI Judge produce one combined answer.

## Tech stack
Java 21 · Spring Boot · Spring Security · Spring Data JPA · MySQL · HTML/CSS/JS

## Run locally
1. Install JDK 21 or newer.
2. In PowerShell, run `Copy-Item .env.example .env`, then open `.env` and add the provider API keys you use.
3. Double-click `start-multimind.cmd` in the project folder. It starts the backend if needed, waits for it to respond, and opens the dashboard. The Maven Wrapper downloads Maven automatically the first time, so a separate Maven install is not needed.

You can also start the backend from PowerShell with `.\mvnw.cmd spring-boot:run`, then
open http://localhost:8080/dashboard.html. Keep the backend console open while using the
app; closing it stops the local server and makes the browser show “site can’t be reached.”
Do not open the HTML file directly; the Java backend must be running for the API integrations to work.

If port 8080 is already in use, run `$env:SERVER_PORT=8081; .\mvnw.cmd spring-boot:run`
in PowerShell and open http://localhost:8081 instead.

The app loads `.env` locally. You can instead set the same variables in your shell or IDE
run configuration. Restart the backend after changing keys. `.env` is ignored by Git;
never commit keys or put them in browser code.

## Provider setup

| Environment variable | Provider | Get a key |
|---|---|---|
| `OPENAI_API_KEY` | OpenAI text and image generation | [OpenAI API keys](https://platform.openai.com/api-keys) |
| `GEMINI_API_KEY` | Google Gemini text | [Google AI Studio](https://aistudio.google.com/app/apikey) |

Only configured providers are enabled in the dashboard; each missing provider has a
**Get key** link. Comparisons call the selected providers concurrently through the
Spring Boot backend. The **Generate image (OpenAI)** button uses OpenAI's image API and
renders the returned image in the dashboard. Provider calls time out with a clear error
rather than leaving the page waiting forever.
Provider accounts may require billing or model access. Missing keys and provider/API
errors are shown as actionable errors; the app does not substitute mock AI answers.
Temporary provider outages are retried twice automatically. HTTP 429 errors cannot be
fixed by the app: wait if rate-limited, or check the provider account's billing and usage
quota if the limit has been exhausted.

Default text models are `gpt-4.1-mini` and `gemini-helium`; image generation uses
`gpt-image-2.5-flare`. If your account does not have access to a default model, set
`OPENAI_TEXT_MODEL`, `GEMINI_MODEL`, or `OPENAI_IMAGE_MODEL` in `.env` to a model
available to your account, then restart.
You can compare with the prompt: “Compare solar and wind power for a small home.
Explain the trade-offs simply.” Use an image description with the image button.

The application backend is local, not a publicly hosted website. Opening
`http://localhost:8080` works only on the computer running the app.

## Current limitations

Login and registration remain placeholders, and conversation history is in memory and
is lost when the server restarts. Do not use the demo authentication for real accounts
or sensitive data. Provider requests are made with your configured provider accounts
and are subject to their terms, availability, and billing.
