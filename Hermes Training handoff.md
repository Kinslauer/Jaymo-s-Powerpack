# Hermes Training: handoff to Claude Code on Andy's PC

Paste this into Claude Code on the PC (or say "read Hermes Training handoff.md in the vault and take over").
Written Nov 11, 2026 by the cloud Claude in the "Hermes Training" project; compacted Dec 3, 2026 for the new PC
(the dated Nov 12-17 sections are word for word in [[Hermes Training handoff archive]]).

**Read [[Memory]] first**: short dated lines from every agent report, newest last.

## Your job

You take over training **Hermes**, Andy's bot setup in `C:/Users/toopo/AppData/Local/hermes`: **YOUTH** (the default
profile, his Discord assistant) and the worker bots. Watch what they do, find where they go wrong, fix their rules,
config and scripts, and keep Andy's asks moving. You can reach the Hermes folder, the repo
(`C:/Users/toopo/OneDrive/Desktop/Jaymo-s-Powerpack`) and Discord (with YOUTH's token).

## Andy's standing rules

- **Merge only on Andy's word** ("merge"). Never merge from a question, and never push to master: every change goes
  through a PR. The Release workflow bumps versions. PRs never touch `version=`, MODLOGs or `docs/codemap/`
  (read `CLAUDE.md` and `changes/README.md`).
- **Never print, log or paste a token or key**, not in a command, a file or a chat.
- Short, plain reports ("ready to merge as PR #N"). Times on a 12-hour clock, Eastern.
- Every decision Andy makes: append it to the vault's `Decisions.md`.
- Ask before anything that can't be undone (deleting data, posting in a public Discord channel, spending API credit).
  Andy is out of Anthropic Console credit, so **no cloud-agent runs** (`tools/cloud-agent`) unless he says so.
- Codex and Gemini are retired (Dec 2026). Coding guidelines (Karpathy) apply to every Claude and bot.

## How Hermes is set up

- The new PC has only a C: drive. Hermes home `C:/Users/toopo/AppData/Local/hermes` (was `E:/hermes`); profiles in
  `profiles/<name>`. YOUTH's rules: `SOUL.md` (keep the "Hard rules" section from Nov 10).
- Talk to Hermes from its home, in the background, with no short timeout:
  `HERMES_HOME=C:/Users/toopo/AppData/Local/hermes tools/python-3.14.9+20261021-win32-x64/python.exe -I bin/hermes.exe chat -q "<msg>" --oneshot -Q`
- Restart the gateway only with `schtasks /run /tn Hermes_Gateway` (or the watchdog), **never**
  `hermes gateway restart`. `schtasks /run` does nothing while the gateway is up; to make sessions pick up a new
  SOUL.md, run `hermes sessions refresh-prompts`.
- Bots (vault labels): Apollo `hermes-a`, Bacchus `hermes-b`, Hephaestus `hermes-fixer`, Prometheus
  `hermes-modeller`, Quill `hermes-writer` (the only writer since Nov 10). The `dispatch-bots` cron fires them.
  Cap: 2 counted bots at once, never two builders; Prometheus counts. Logic: `powerpack/vault.py`,
  `scripts/dispatch_bots.py`, `scripts/bot_health.py`. Quill never pushes to `claude/*` branches (PR #1702).
- Models in `config.yaml`: YOUTH on NVIDIA first (Andy's call), then free fallbacks. Keep ONE `providers:` block;
  check with `hermes fallback list`. Ollama Cloud (Kimi) hit its monthly limit again Dec 2, so the bots fall back to
  NVIDIA Nemotron; check `profiles/<bot>/logs/agent.log` for "Fallback activated" before judging a bot.
  Local Ollama (RTX 5070, 12 GB) runs `huihui_ai/qwen3.5-abliterated:9b`, used only for [[Memory]].
- Python: pip installs into Python 3.12 (`py -3`), Hermes runs its own 3.14.9. Install tools for YOUTH's terminal
  with `py -3 -m pip`.
- Work flows through the vault: tasks in `Inbox/`, agent reports in `Agents/`, board in `Kanban.md`, decisions in
  `Decisions.md`, memory lines in `Memory.md`. Two checkouts of branch `vault-live`: this one
  (`C:/Users/toopo/OneDrive/Desktop/Jaymo-s-Powerpack/docs/vault/Live`, synced by `python tools/vault_sync.py`) and
  Hermes's `C:/Users/toopo/Jaymo Vault Live` (synced by `py -3 C:/Users/toopo/AppData/Local/hermes/powerpack/vault.py`;
  it falls behind, so sync it before trusting it). After a PR passes review: `vault_sync.py --note`, then `--send`;
  YOUTH posts it in Discord Hotspot > parthenon > PR Merges (link, what the player sees, what wasn't tested, verdict).
- Discord board: `scripts/discord_kanban.py` (scheduled task `Discord_Kanban`; one markdown message plus a Move menu in
  parthenon > Kanban). Env `KANBAN_BOT_TOKEN` (YOUTH's token) and `KANBAN_MOVERS` (Andy's id) are set. Read aloud:
  `tools/discord_read_aloud.py` (see `Read aloud setup.md`).

## Read these first (vault)

- `Memory.md`: what every agent did lately, one dated line each.
- `YOUTH report.md`, `YOUTH report 2.md`, `YOUTH report 3.md`: audits of YOUTH's bad habits (merging when asked a
  question, pushing to master, dropped asks, false status, Discord noise) and what changed.
- `Fix YOUTH.md`, `Fix Hermes stalls.md`, `Logs/hermes-stall.md`, `Fix gateway watchdog.md`: past fixes.

## Still open (as of Nov 17; check before working on one)

1. **Gateway watchdog loop**: `Fix gateway watchdog.md`.
2. **Dropped Discord messages** (~120 on Nov 8-9): check whether `missed.py` caught them up, and why YOUTH misses
   messages at all.
3. **Prometheus**: needs a provider while Ollama Cloud is over its limit. `bot_health.py` should flag it.
4. **Waterskins (#1266, merged)**: load an old world (from before Kitchen 0.5.98) once before the next server
   deploy, and check the waterskins come through as Leather Waterskins.
5. Page file move script (`scripts/move_pagefile_to_ssd.ps1`): Andy runs it himself; remind him once.
6. The archive's sections still have unticked boxes (Discord threads, Obscura browser, model backups, Minecraft
   server bot, Karpathy guidelines, wisp listener, Quill branches; PRs #1568 and #1702 are merged). Check one there
   before redoing it.

## When you finish something

Write the result into the vault (a note, or a line under the task), run `python tools/vault_sync.py`, and tell Andy
in one short Discord post or here. The local model adds a dated line about it to [[Memory]] on its own; don't edit
`Memory.md` by hand.
