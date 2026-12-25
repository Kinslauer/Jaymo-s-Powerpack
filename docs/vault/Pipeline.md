# Pipeline: Inbox to Andy

How work flows without Andy watching each step. He's asked only once, at the end.

1. **Coordinator** (the Claude project thread in the Claude app) turns Andy's request into a task in `Live/Inbox/`
   (`status: open`).
2. **Hermes** checks the Inbox on a schedule, claims the oldest task, does it in its own worktree, opens a PR, then
   sets `status: in-review` and `pr:`.
3. **Quill** (the writer bot, `hermes-writer`) gives every `in-review` PR a text pass before anyone reviews it:
   it goes through every word a player will see that the PR adds or changes (lang entries, dialogue, hints, item and
   ability text, chat lines, screens) and rewrites it on the PR's branch. It sets `status: writing` while it works,
   then `status: in-review` with `text_pass: done` (or `text_pass: none` when the PR has no player-visible text).
   Builders don't change anything: they still set `in-review` when their PR is up.
4. **Claude Code on the PC** runs `/loop 15m /vault-review` (`.claude/skills/vault-review`) and reviews each
   `in-review` PR that has had its text pass (`vault_sync.py --review-queue`). A failing one goes back to Hermes (`status: changes`, with the review notes in the task). For a
   passing one it runs `vault_sync.py --send`, **the step that asks Andy**. Saying yes sets `status: ready`.
5. **Coordinator** checks the vault every 15 minutes (also reviewing `in-review` tasks itself when the reviewer is
   away, below), posts each `ready` PR to Andy with a link and the review, and sets
   `status: sent`. Andy says "merge" there. The coordinator merges, sets `status: done` and moves the task to
   `Inbox/Done/`.

`blocked` at any step means it needs Andy: the coordinator asks him.

**When the reviewer is away.** Every reviewer round starts with `vault_sync.py --reviewer-seen`. If it hasn't run for
30 minutes (PC off, loop stopped), `vault_sync.py --reviewer-away` lists the `in-review` tasks and the coordinator
reviews them itself, the same way (`.claude/skills/vault-review`), then posts passing ones to Andy or sends them back.

**Merged work tidies itself.** Every sync marks an agent note or Inbox task whose `pr:` is merged into master as
`done` and moves it to `Agents/Done/` or `Inbox/Done/`, whoever merged it, so the Board never shows merged work.

## Statuses

`open` → `claimed` → `in-review` → `writing` (text pass) → `in-review` + `text_pass: done` → (`changes` → `claimed` →
`in-review` → `writing` → …) → `ready` → `sent` → `done`

Sending a task back (`status=changes`) clears `text_pass`, so the fixes get their own text pass before the next review.

## Commands (each syncs before and after)

```bash
python tools/vault_sync.py --next hermes-a           # resume your claim or take the next task, print it + the steps
python tools/vault_sync.py --claim hermes-a          # take a task (exit 3 = none waiting), prints it
python tools/vault_sync.py --claim hermes-fixer --fixes   # take the oldest sent-back task from anyone
python tools/vault_sync.py --claim hermes-writer --writes   # writer: take the oldest PR waiting for its text pass
python tools/vault_sync.py --review-queue            # in-review tasks that have had their text pass (reviewers)
python tools/vault_sync.py --tasks in-review         # list tasks by status
python tools/vault_sync.py --show <task>
python tools/vault_sync.py --set <task> status=in-review pr=1234
python tools/vault_sync.py --note <task> "text"
python tools/vault_sync.py --send <task>             # reviewer only, after Andy says yes
python tools/vault_sync.py --health                  # what's wrong in the live notes (also Live/Health.md)
python tools/vault_sync.py --weekly [days]           # a review of the last 7 (or N) days
```

**Reports the sync writes** (`tools/vault_reports.py`, after the Kanban): `Live/Dashboard.md` (what waits on Andy,
what's stuck, merged work not played yet: Andy ticks what he's played and the next sync moves it to `Live/Played.md`),
`Live/Health.md` (problems only, never fixed by itself: the coordinator's hourly check reads it and fixes what it can)
and once a week `Live/Weekly/<year>-W<week>.md` (what merged, Andy's decisions, the asks still open).

## Setting it up on the PC

**Claude Code (reviewer):** open a session in the repo and type `/loop 15m /vault-review`. Leave that window open.
For it to ask only at `--send`, the session needs these in its permissions (Andy adds them: `/permissions`, or
`.claude/settings.local.json`):

- allow: `Bash(python tools/vault_sync.py:*)`, `Bash(gh pr view:*)`, `Bash(gh pr diff:*)`, `Bash(git fetch origin:*)`,
  `Bash(git show origin/:*)`
- ask: `Bash(python tools/vault_sync.py --send:*)` (ask beats allow, so this one always prompts)

**Hermes:** give it a scheduled job (every 15 minutes) with this prompt:

> In the Jaymo's Powerpack repo, run `python tools/vault_sync.py --next hermes`. If it says "No task waiting", stop.
> Otherwise it printed your task (one you'd already claimed comes first) and the numbered steps for it: follow
> them, and `AGENTS.md` and `docs/vault/How agents use this vault.md`. Check, don't assume: prove each part works
> with a build, a grep or a test, never invent a class or a number, and search before deciding something doesn't
> exist; go through the ask line by line before you say it's done, and name anything you couldn't do. If the task
> has review notes (it was sent back), fix every point on the same branch and PR. Push, open or update the PR, then
> run `python tools/vault_sync.py --set <task> status=in-review pr=<number>` and stop. If you need an answer from
> Andy, run `python tools/vault_sync.py --note <task> "Question: ..."` and `python tools/vault_sync.py --set <task>
> status=blocked` instead. Never merge.

(`--next` is `--claim` plus the steps: it resumes your own claimed task first, then takes the next one meant for you.
`--next hermes-fixer` takes sent-back tasks like `--claim --fixes`, and `--next hermes-writer` is the writer's
`--claim --writes`.)

If Hermes has no scheduler, paste the same prompt whenever you want it to take the next task.

## More Hermes bots

Each Hermes bot (the + on Hermes's Bots screen) is its own profile: name, persona, model, skills and schedule. Its
name is what it passes to `--claim`, so every bot needs a different one. A task with `for: hermes` goes to any bot
named `hermes-<something>`; `for: hermes-a` goes to that bot only; `for: any` to everyone, Claude sessions included.
The modeller and the writer are specialists: they skip `for: hermes` and `for: any` tasks and take only their own.

| Bot | `--claim` | Schedule | What it does |
|---|---|---|---|
| Default | `hermes` | as now | Keeps the tasks it already claimed (its send-backs come back to it). |
| Builder A | `hermes-a` | every 15 min | The prompt above with `hermes` swapped for `hermes-a` (`--next hermes-a`). |
| Builder B | `hermes-b` | every 15 min, 7 min after A | Same, as `hermes-b`. Two builders take two tracks at once (ParCool A and B). |
| Fixer | `hermes-fixer --fixes` | every 15 min | Takes the oldest task the reviewer sent back, from whichever bot, so a busy or rate-limited builder doesn't hold it up. |
| Modeller (Prometheus) | `hermes-modeller` | every 15 min | GeckoLib/Blockbench models, textures and animations, made with the art agent (`tools/art-agent`, below). Takes only tasks with `for: hermes-modeller` or `for: prometheus`. |
| Writer (Quill) | `hermes-writer` | every 15 min | Lore, dialogue, quest and item text, hints, lang entries, patch notes. Takes only tasks with `for: hermes-writer` or `for: quill`. |

Keep it to **two builders**, plus the fixer if you want one: the vault allows three agents editing at once (the
Claude reviewer only reads, so it doesn't count). NVIDIA's rate limits already stopped one Hermes run today, so add
a third builder only once two have run for a day without hitting them.

**Persona for every bot** (paste it in, changing the name):

> You are hermes-a, a builder on Jaymo's Powerpack (Minecraft 26.3 Fabric mods). Follow `AGENTS.md`, the skills in `.agents/skills/` and
> `docs/vault/How agents use this vault.md`, and the `.claude/rules/*.md` whose `paths:` match the files you edit.
> Check, don't assume (`AGENTS.md`): prove it with a check, never invent, search before saying something's missing. Always work in your own git worktree on your own branch; never touch
> the main checkout, never force-push, never merge. Before opening a PR, go through the "Before you open a PR"
> checklist in `docs/AI-HANDBOOK.md` and run `python tools/pr_checks.py`. Never change versions, MODLOGs or
> codemaps: add a change note per mod (`changes/<mod>/<branch-name>.md`).

**Quill's scheduled prompt** (every 15 minutes; its persona is its SOUL.md):

> Run `python tools/vault_sync.py --claim hermes-writer --writes` (it hands back a pass you left unfinished first). If it printed a task, make a worktree from its
> PR's head branch (read it with `gh pr view <pr> --json headRefName`; `git fetch` first, then
> `git worktree add C:/Users/toopo/wt/<task>-text origin/<head>`) and go through every player-visible string the PR adds or changes,
> and only those (`git diff origin/master...HEAD`): lang parts, dialogue, hints, item and ability text, chat lines,
> screens, change notes. Leave text the PR didn't touch alone, even if you'd word it better. Rewrite what needs it in
> the speaker's voice, keep the lang keys and format codes, build the mod you touched, commit, and push to the PR's own
> branch: `git push origin HEAD:<head>` (never a new `-text` branch: a pass on another branch never reaches the PR;
> never force-push: it is another bot's branch). Check the PR's commit list shows your commit. Add a `--note` listing
> what you rewrote, then
> `python tools/vault_sync.py --set <task> status=in-review text_pass=done` (`text_pass=none` if there was nothing to
> read). If it said "No task waiting", run `python tools/vault_sync.py --claim hermes-writer` for a writing task of
> your own, and do that one as a normal task.

**Prometheus's scheduled prompt** (every 15 minutes). Prometheus does its art through the art agent in
`tools/art-agent` (a Google agents CLI agent on Gemini: it paints the textures, builds and animates the Blockbench
model, previews it and fixes it, and exports the GeckoLib files). One-time setup on the PC is in
`tools/art-agent/README.md` ("On Andy's PC").

> Run `python tools/vault_sync.py --claim hermes-modeller`. If it says "No task waiting", stop. Otherwise make your
> worktree and branch as usual, then `cd tools/art-agent` and give the art agent the brief:
> `uv run python -m app.ask "<what to make, its size in blocks, which mod (jaymospowers, jaymoskingdoms or
> jaymoskitchen), the model and animation names>"` (add `--file <picture>` for each reference picture in the task). It
> prints each step and has no time limit. Look at what it made in `out/previews/` and run it again with the fixes until
> it looks right. If Gemini is rate-limited or
> down, call the same tools yourself: `python -m app.cli tools` lists them, `python -m app.cli <tool> <args.json>`
> runs one. Then `python -m app.cli install <name> <mod>` copies the files into the mod, and you wire up anything else
> the task asks for (entity, renderer, item), following `AGENTS.md` and its skills. Build the mod, open the PR,
> attach the preview PNG to it, and `python tools/vault_sync.py --set <task> status=in-review`.

**The Fixer's scheduled prompt:**

> Run `python tools/vault_sync.py --claim hermes-fixer --fixes`. If it says "No task waiting", stop. Otherwise read
> the newest `Review (head ...)` note in the task it printed: fix every numbered point on the PR's own branch (make a
> worktree from it, `git pull` first, commit and push normally; never force-push or rebase, it may be another
> bot's branch). Then run `python tools/vault_sync.py --set <task> status=in-review` and stop.

**Skills and models.** Give the builders the repo skills they need (Git, shell, file editing, Python, Gradle/Java)
and turn off anything that posts outside (social, email). The fixer works from precise review notes, so a cheaper
model is fine there. The builders are where a stronger model pays off.

**Models through T3.** YOUTH runs as a Hermes bot inside T3 Code on Andy's PC, so its model can be any provider T3 has (Andy, 2026-12-25): for now local models, Claude, Gemini (through Antigravity) and GPT (through Codex). Andy picks the model in T3; nothing in the repo sets it, and the claim names and board labels above stay the same whichever model runs a bot.

## Tale drafts (overnight)

New tales written from a brief by a Hermes bot, offline: `tools/tale_draft.py` and [docs/Tale-Drafting.md](../Tale-Drafting.md).
The task is an ordinary Inbox task (`tale-<slug>`). The PR holds only `docs/tale-drafts/<slug>/`. Quill and review
work as usual. Andy approves any new names (`tale_draft.py approve`, only on his word) before `ship` moves it into the game.
