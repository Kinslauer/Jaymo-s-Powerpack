---
status: merged
task: Diagnose latest crash and start crash watchdog
branch: codex/opportunity-crash
started: 2026-12-04
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/Opportunity.java
  - changes/kingdoms/opportunity-crash.md
---
# Crash watchdog and opportunity attack crash

Latest server crash: 2026-12-04 05:44:37, Kingdoms 0.16.97. Opportunity.strike calls Mob.doHurtTarget on an entity lacking attack_damage. Server currently healthy. Watch started in exec session 36812; automatic turn wakeup availability is unconfirmed. Investigating historic events separately. No merge or deploy.

## Historic events collected on startup

Reports and corresponding logs were copied under C:/Users/toopo/.jaymos-crash-watch/reports. These are separate from the latest Opportunity crash; preliminary triage only, not all independently resolved:
- Client Dec 2 18:03 and 19:54: recursive GeoBone.hashCode stack overflow; compare merged #2638.
- Client hs_err_pid36424: native malloc failure on Dec 2, PC memory exhaustion; no code fix inferred.
- Server Dec 2 18:00: Provenance structure lookup; existing ledger #2636.
- Server Dec 2 19:34: TownWakes biome lookup; compare #2639/#2644.
- Server Dec 2 21:54: Scout structure storage wait; exact incident addressed by #2655.
- Server Dec 2 22:42: structure lookup watchdog; remains open for detailed triage.
- Server Dec 2 22:48: Enderscape respawn path watchdog; remains open for detailed triage.
- Server Dec 2 23:19: CampfireWard block lookup; compare #2701.
- Server Dec 3 07:46: watchdog sampled Builders.crew during lambda linking; insufficient to establish cause; compare #2706, do not infer cause from top frame.
- Server Dec 3 22:30: Jobs POI storage wait; compare #2775.
- Server Dec 4 04:35: HeritagePaths.onRoad block read; remains open for detailed triage.

## Verification
- Latest incident's Kingdoms 0.16.97 is release commit 8b1f7c7bae, identical Opportunity source to origin/master at diagnosis.
- Minecraft genSources succeeded; inspected Mob.doHurtTarget, AttributeMap.hasAttribute and LivingEntity.getAttributes.
- Fix eligibility before pair tracking; no catch or fabricated damage value. Build in progress. PR checks passed for both changed files.
- Recording sampled every five seconds: chest interaction followed by Server closed. No clip timestamp available; matching to the latest report is probable, not proven.

## Result
- PR: https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2776
- Head: ac5f1ca9dfac3416c26766d357c746e5b5264fed; worktree C:/Users/toopo/jaymos-crash-fix.
- Kingdoms and Powers builds passed on JDK 25, PR checks passed (2 files), diff whitespace check passed. Root warned of an existing Kitchen jar/source version mismatch. Not reproduced in game. No merge or deployment.
- Watch status verified running, last look Dec 4 07:48:53 local; server alive. Automatic wakeup from this exec background process remains unverified, so unattended response is not promised.
- Historic events are preserved and listed above; detailed diagnosis of all older incidents is unfinished. Latest crash diagnosis and fix are complete; CI monitoring follows pr-auto-fix.

- CI update: all five checks passed on ac5f1ca (T3 notification). PR ready for Andy; no merge or deployment. CI watch stopped for handback.

- Review of ac5f1ca: no actionable findings. Confirmed both pair-entry paths pass melee eligibility; AttributeMap.hasAttribute checks both materialized and supplier attributes, matching getValue; players retain eligibility through their default attack attribute. Five live CI checks passed, no unresolved review threads. Exact mob and in-game reproduction remain unknown. No GitHub review posted or merge performed.

- PR #2776 squash-merged on Andy's explicit request; merge tool confirmed merged. All five checks passed on reviewed head ac5f1ca. Not deployed; release version not yet checked.

## Notes
- 2026-12-04 08:37 No sign of work for 30 min: marked stalled (whoever ran it stopped).
- 2026-12-09 00:10 Board cleanup (Claude, Andy: "clean the board up"): PR #2776 merged; moved to Agents/Done.
