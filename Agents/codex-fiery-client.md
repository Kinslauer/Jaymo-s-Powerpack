---
status: merged
task: fiery-combat-port (client track)
branch: t3/fiery-combat-feedback
pr: 2909
mods: powers, kingdoms
started: 2026-12-08
owns:
  - Powers and Kingdoms client animation/feedback Java and client mixin configs
  - ports/fiery-combat/convert_animations.py and animation/audio/particle assets
  - licenses/fiery-combat client credits and client change notes
---
# Fiery Combat client implementation
Dependency fast-forwarded to 4332aa61cf. Preserving prior converter/assets from t3-62965fd7-dfc149c8b1e38025, originals untouched.

## Integration
Consumes `FieryCombat.STATE State(long at,int ticks,String action)` through the cached reflective bridge and `FieryCombat.FeedbackEvent(int entity, Feedback feedback)` through the registered client packet receiver. Feedback actions: guard,hurt,slash_soft/medium/hard,blunt_soft/medium/hard,swing,slam. `GUARDING AttachmentType<Boolean>` overrides the ordinary held-block fallback. `FieryCombatClient.clip(LivingEntity)` is the public clip chooser Kingdoms reaches reflectively.

Players use a PAL layer; NPCs use Kingdoms' PalMobAnimator, including illagers' separate arms. First-person body playback stays off; the existing impact_frames setting controls the impact shader/ring. Guard hits never enter the red-flash path. Timing bar is no longer registered. No combat text or Inbox status changes.

The converter now removes Fiery's 1000/10000-second sentinel endpoint and keeps the last held sample before movement, preventing both giant JSON and linear drift. 27 clips regenerate to about 471 KB per mod. `convert_feedback.py` ports 15 OGGs and 18 spark/ring frames. Feedback and pose tracking are independent; every feedback packet is queued whole and drained in arrival order, including simultaneous/co-tick events.

Vault sync remains blocked by powerpack_guard.py's lowercase-cwd/case-sensitive-prefix defect; this note is local only and has not been synced.

## Final client handoff
- Commit `06776129ea4c3f84b22f8c2fc70129bd344f1dcd` on `t3/fiery-combat-feedback`, worktree `C:/Users/toopo/.t3/worktrees/Jaymo-s-Powerpack/t3-ca4551ba-3adc533533d8abc8`; 110 files, no server Java/config/registration changes and no PR/watch.
- Powers `clean build` passed (7 tasks, no test sources); Kingdoms `clean build` passed (8 tasks, no test sources); `python3 tools/pr_checks.py` passed for 110 changed files. `git diff --cached --check` passed before committing.
- PAL's actual AnimationLoader imported all 27 converted clips with non-empty bone tracks. Converter hold/sentinel test passed; both mods' clip sets are 471,032 bytes each. All 15 OGGs passed ffprobe; all 18 particle frames are non-empty and every sound event resolves.
- Integrated into server branch `t3/fiery-combat-server`; particle-path head `c8fc957b2f20bbca41cfe8d738c953572efe0aad`. Combined clean builds and PR checks passed; no client/server was run.
- Combined PR: https://github.com/Kinslauer/Jaymo-s-Powerpack/pull/2909. No check runs reported yet on the new head; no PR review threads; no watch. The 18 particle frames now generate under `textures/particle/fiery/particle/`; all 22 atlas IDs resolve to valid PNGs and the old path has no remaining references.
