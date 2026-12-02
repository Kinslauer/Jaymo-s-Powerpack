# Boss stages and the Storm Titan (ported from Celestial Ascent)
- **Boss stages** (`bosses/StagedBoss`, shared by every staged boss from now on): at 66% and 33% health a staged boss stops,
  can't be hurt for two seconds, plays its change, grows a little, shows new parts (bones `stage2_*` / `stage3_*`),
  darkens with glowing veins in its element's colour and learns new moves. A banner slides in naming the new stage. The
  third stage has an ultimate whose way to survive shows on the action bar.
- **Staged boss bar** (`client/bosses/StagedBossBars`): in our HUD look, notches where the stages begin, a pale trail of
  the health just lost, three stage gems and the stage's name; its posture bar stays right under it (posture bars now
  take an id made from their boss's). Other boss bars draw as before.
- **More players, more health; loot by share**: +50% health for each player past the first within 64 blocks as the fight
  starts or they join; loot only for players who dealt at least 5% of its health (`StagedBoss.LOOT_SHARE`), each their
  own roll, dropped at their feet for them alone. One blow takes at most 8% of its health unless it kneels.
- **The Storm Titan** (`titans/StormTitan`): Celestial Ascent's titan, model, animations and stage skins. Called
  lightning, wind gust, thunder clap; **Gathering Storm** (second stage): a thunderstorm gathers over the fight, the sky
  strikes at everyone near, storm dash; **Tempest** (third stage): an expanding ring of lightning with two drifting gaps
  to stand in. Its lightning is lightning damage: it never hurts a Stormborn (and charges a Stormborn player).
  Counts as a boss for boss bars and world tiers, has a posture bar and a boss intro.
- **Storm shrines** on jagged and stony peaks (Celestial Ascent's shrine, `structure/storm_shrine`), with the **Storm
  Shrine Altar** (unbreakable; a ten minute rest between summonings).
- **Storm Sigil**: real lightning striking a lightning rod that stands on a block of amethyst burns the amethyst to
  calcite and throws out a Storm Sigil (`mixin/StormSigilBoltMixin`). No crafting recipe.
- **Drops**: a Storm Titan Core and 3-5 Titan Shards (Titan armour comes later).
- Celestial Ascent (lonitys) treated as GNU GPL v3 per its CurseForge page: `licenses/celestialascent/`.
- Built; not played. The Titan, its animations, the bar, the banner and the shrine's placement haven't been seen in game.
