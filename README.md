# MultiMind AI – All AI in One Place

Send one prompt to multiple AI models (OpenAI, Gemini, Claude), compare answers
side by side, and let an AI Judge produce one combined answer.

## Tech stack
Java 21 · Spring Boot · Spring Security · Spring Data JPA · MySQL · HTML/CSS/JS

## Run locally
1. Install JDK 21 and Maven.
2. Run `Copy-Item .env.example .env` in PowerShell (or copy the file manually), then fill in the provider keys you use.
3. Start the app with `mvn spring-boot:run` (or run `MultiMindApplication` from your IDE).
4. Visit http://localhost:8080.

The app loads `.env` locally. You can instead set the same variables in your shell or IDE
run configuration. Restart the backend after changing keys. `.env` is ignored by Git;
never commit keys or put them in browser code.

## Provider setup

| Environment variable | Provider | Get a key |
|---|---|---|
| `OPENAI_API_KEY` | OpenAI text and image generation | [OpenAI API keys](https://platform.openai.com/api-keys) |
| `GEMINI_API_KEY` | Google Gemini text | [Google AI Studio](https://aistudio.google.com/app/apikey) |
| `ANTHROPIC_API_KEY` | Anthropic Claude text | [Anthropic Console](https://console.anthropic.com/settings/keys) |

Only configured providers are enabled in the dashboard. Each comparison calls the
selected provider's API from the Spring Boot backend. The **Generate image (OpenAI)**
button uses OpenAI's `gpt-image-1` API and renders the returned image in the dashboard.
Provider accounts may require billing or model access. Missing keys and provider/API
errors are shown as actionable errors; the app does not substitute mock AI answers.

The current UI offers `gpt-4.1-mini`, `gemini-2.5-flash`, and
`claude-3-5-haiku-latest` for text. Select one or more configured models to compare.

## Current limitations

Login and registration remain placeholders, and conversation history is in memory and
is lost when the server restarts. Do not use the demo authentication for real accounts
or sensitive data. Provider requests are made with your configured provider accounts
and are subject to their terms, availability, and billing.
