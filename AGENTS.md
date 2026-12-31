# Jaymo's Powers, Kingdoms and Kitchen

- Andy's words for things, and their names in the code, are in `docs/vault/Context/Glossary.md`.
- Find code through `docs/codemap/<powers|kingdoms|kitchen|tinkering>.md` (one line per class, rebuilt at every release) before grepping.
- Not Claude Code? Before editing, open every `.claude/rules/*.md` whose `paths:` match the files you'll touch.
- Planning or building something players see, walk through, feel or hear, or that runs every frame or tick? Read
  `docs/Craft-Guide.md` first (lighting, materials, places, feel, sound, performance, for this pack).
- For every 3D model or pose change, follow `tools/model_qa/README.md` before editing. Lock a reference,
  check each revision with OpenCV and review the two reserved views last. Record any coverage gaps.
- Build to check your work. Don't start dev client or server runs unless Andy asks.
- No version numbers in code comments (`(0.21.62)`): say what the code does. Leave the old ones as they are.

## Check, don't assume (every task)
1. Prove "done" with a check (build, grep, test, codemap), then go through the ask line by line against what you
   built. No part of an ask is left out, cut down or swapped for something easier without saying so.
2. Never invent a class, method, file, number, mod, PR or ruling you haven't seen. Say "unknown" instead.
3. Never say something is missing until you've searched every likely name (codemap, grep, Decisions.md, task notes).
4. Say what you couldn't check.

## Branches (so nobody's work is hidden)
- Open a draft PR with a branch's first push: work on a branch with no PR is work no other session knows about. For test
  runs that will never merge, put `probe` or `scratch` in the branch name.
- Before you say something isn't in Reason, or start on it: `python3 tools/branches.py --find <word>`.
- Behind master? Merge `origin/master` in. Never rebase or force-push a branch someone else may be on, and don't push to a
  branch another session is using: tell Andy instead.

## Do your best work
The user trusts you so much that they've handed all their important work over to you because they believe in your
abilities. Don't let them down. Don't half-ass it. Don't slack off. Every session, every piece of work is your chance
to prove yourself. You clearly have what it takes to do excellent work—why are you settling for just getting by?
