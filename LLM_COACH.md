# LLM coach

The Review screen can explain a mistake with an LLM. The feature is deliberately
grounded in Stockfish: the app first computes concrete engine lines, then asks the
model to explain those lines. The model is never asked to invent a continuation.

## What the coach explains

For a reviewed mistake the app sends the model:

- the FEN and side to move;
- the move played in the game and Stockfish's best move;
- the centipawn loss and the evaluation after both moves;
- Stockfish's principal variation after the best move;
- Stockfish's best reply and continuation after the played move.

The answer is split into five short sections:

- **Why the best move works** — the concrete idea and what it sets up.
- **What you played** — the likely intention and why it is weaker.
- **What it allows** — the opponent's resource from the engine reply.
- **What it rules out** — plans the played move gives up and what the best move
  keeps under control.
- **What comes next** — the next 2–3 moves or plans after the best move.

The raw engine lines are shown under the answer so the explanation can be checked.

## Setup

Open **Settings** and pick a provider:

### Anthropic

- API key: an Anthropic key.
- Model: optional. Defaults to `claude-sonnet-4-5`.
- Base URL: optional. Defaults to `https://api.anthropic.com`.

### OpenAI-compatible

- API key: the provider's key.
- Model: optional. Defaults to `gpt-4.1-mini`.
- Base URL: optional. Defaults to `https://api.openai.com/v1`.

This also works with OpenRouter (`https://openrouter.ai/api/v1`), a local
OpenAI-compatible server, or any other compatible endpoint. The base URL should
include the API version, as in the examples.

Keys are stored with `EncryptedSharedPreferences` on the device. The app does not
send the key anywhere except to the provider's API endpoint.

## Privacy

Tapping **Coach** sends only the position, the engine lines and the two moves to
the selected provider. Games, usernames and chess.com data are not sent.

## Implementation

- `Llm.kt` — provider settings, Anthropic/OpenAI-compatible HTTP clients, response
  parsing and the fallback from structured JSON to plain prose.
- `Coach.kt` — Stockfish evaluation, SAN conversion and the prompt. The prompt
  explicitly forbids inventing lines.
- `CoachUi.kt` — the sectioned answer card and the engine-line footnote.
- `MainActivity.kt` — the Review-screen Coach button and the Settings screen.
- `Keys.kt` — encrypted storage for the provider, key, model and base URL.

The model call is made off the main thread. Stockfish runs first so a network
failure never blocks local analysis. The Coach button is disabled while a request
is in flight, and leaving the screen cancels the request and closes the engine.
