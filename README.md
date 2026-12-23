# MultiMind AI – All AI in One Place

Send one prompt to multiple AI models (OpenAI, Gemini, Claude), compare answers
side by side, and let an AI Judge produce one combined answer.

## Tech stack
Java 21 · Spring Boot · Spring Security · Spring Data JPA · MySQL · HTML/CSS/JS

## Run locally
1. Install JDK 21 or newer.
2. In PowerShell, run `Copy-Item .env.example .env`, then open `.env` and add the provider API keys you use.
3. From the project folder, run `.\mvnw.cmd spring-boot:run`. The Maven Wrapper downloads Maven automatically the first time, so a separate Maven install is not needed.
4. Open http://localhost:8080 in your browser. Do not open the HTML file directly; the Java backend must be running for the API integrations to work.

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
| `ANTHROPIC_API_KEY` | Anthropic Claude text | [Anthropic Console](https://console.anthropic.com/settings/keys) |

Only configured providers are enabled in the dashboard; each missing provider has a
**Get key** link. Comparisons call the selected providers concurrently through the
Spring Boot backend. The **Generate image (OpenAI)** button uses OpenAI's image API and
renders the returned image in the dashboard. Provider calls time out with a clear error
rather than leaving the page waiting forever.
Provider accounts may require billing or model access. Missing keys and provider/API
errors are shown as actionable errors; the app does not substitute mock AI answers.

Default models are `gpt-4.1-mini`, `gemini-helium`, and `claude-haiku-5-5` for text,
and `gpt-image-2.5-flare` for images. If your account does not have access to a default
model, set `OPENAI_TEXT_MODEL`, `GEMINI_MODEL`, `ANTHROPIC_MODEL`, or
`OPENAI_IMAGE_MODEL` in `.env` to a model available to your account, then restart.
You can compare with the prompt: “Compare solar and wind power for a small home.
Explain the trade-offs simply.” Use an image description with the image button.

The application backend is local, not a publicly hosted website. Opening
`http://localhost:8080` works only on the computer running the app.

## Current limitations

Login and registration remain placeholders, and conversation history is in memory and
is lost when the server restarts. Do not use the demo authentication for real accounts
or sensitive data. Provider requests are made with your configured provider accounts
and are subject to their terms, availability, and billing.
