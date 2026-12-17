# out cold, your keys twitch your body; nothing moves on its own
- **Knocked out lies limp too**: a knocked-out player (a rock, too much poppy) no longer breathes hard and tries to push
  up every ten seconds or so; like being passed out, the body only breathes, lying or sat against a wall.
- **Your keys twitch it**: out cold, forward jerks the head up, back draws both knees up, left and right that leg, Jump
  hunches the shoulders, attack and use jerk the left and right hand. Everyone who can see you sees it (at most one
  passed on every 2 ticks). Sneak still mashes you round as before; the mouse still orbits the camera.
- `core/wounds/OutColdTwitch` (payloads, server check), `client/wounds/OutColdTwitchClient` (knobs, pose),
  `OutColdTwitchKeysMixin` (KeyMapping.click), `CrawlPose` and `WallSit` out = passed out or knocked out.
- Costs nothing until a key is pressed out cold; a few slot adds per frame on a twitching body.
- Reaches MCA villager-look players too: MCA's body layers are posed through the same ModelFeatureRenderer pass
  (setupAnim, then CrawlPose), as the downed crawl already is.
- Built; not played.
