---
status: done
task: Back through the creator, Reason logo, scroll-to-top, spark shard
branch: claude/creator-back-shard
pr: 2864
mods: Kingdoms, Powers
owns:
  - kingdoms/src/client/java/com/jaymoskingdoms/client/SparkCrystalHud.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/McaCreatorReopen.java
  - kingdoms/src/client/java/com/jaymoskingdoms/client/mixin/mca/McaDestinyBackMixin.java
---
# Back through the creator and the spark shard

**Task:** from Andy's character-creation clip: Back on every creation screen, lists start at the top, MCA's banner
becomes the Reason logo; and a spark crystal at the hotbar's centre.

## Done
Merged as PR #2864 (2026-12-06, 7:47 PM). MCA's "Who are you?" has Back into the story (the server untells it,
`LifeStory.Retell`); the road page's Back reopens the creator on its looks. Story pages start at the top, as do K and Z
Fighter training when opened. An amethyst shard replaces the XP number: grey, lit with a spark, dark red with karma,
void purple with a negative outline when corrupted; `SparkCrystalHud.ultimate` is the hook for an ultimate (none yet).
Built and CI green; not played. Going back doesn't undo noble reputation, a devout start's patron book, or an affinity
when the new story has no turn page.
