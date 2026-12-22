# MultiMind AI – All AI in One Place

Send one prompt to multiple AI models (OpenAI, Gemini, Claude), compare answers
side by side, and let an AI Judge produce one combined answer.

## Tech stack
Java 21 · Spring Boot · Spring Security · Spring Data JPA · MySQL · HTML/CSS/JS

## Run
1. Install JDK 21
2. Open this folder in VS Code (with "Extension Pack for Java")
3. Open `MultiMindApplication.java` and click **Run**
4. Visit http://localhost:8080

## Demo backend
The current backend is an in-memory demo: login and registration accept any input,
provider answers and judging are mock responses, and chat history is lost when the
app restarts. It does not call external AI services or require API keys or MySQL.
Do not use this demo authentication for real accounts or sensitive data.

## Security
Real API key storage and encryption are not implemented yet.

## Status
Frontend and demo API are available. Persistent storage, real authentication,
and AI provider integrations are not implemented yet.
