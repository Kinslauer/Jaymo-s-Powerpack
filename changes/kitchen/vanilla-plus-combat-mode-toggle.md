# Vanilla+ fights as vanilla unless combat mode is on

For players who prefer vanilla combat (Andy's picks, 2026-12-11). Each player goes by their own switch; Reason (with Powers) is untouched.
- **The switch:** only the grave key or the ] wheel's Combat Mode slot turns it on or off. Hits, hostiles in sight and lock-ons no longer do. It starts off the first time and then stays as you left it (`config/jaymoskitchen-views.txt`, `combat_mode`). A blade is heard drawn going on and sheathed going off (new `armed.sheathe` sounds, `tools/gen_sheathe_sounds.py`); nothing on screen.
- **Your blows with it off:** vanilla swings, cooldown, sweep and knockback; no stance poses, no grip, blade style, two blades, hit streak, flourish, clash, blade lock, crit cue or dull edge. Our damage rules still count: the weapon kind's best distance and armour met by cut, thrust or blunt. Falling attacks stay. The lock-on is the camera's only.
- **Right click with it off:** a shield blocks as in vanilla; weapons' right click is vanilla's; F swaps hands.
- **Moves with it off:** no shove, bash, kick, grab, execution, shield bang, shield vault or weapon throw.
- **Hit with it off:** a vanilla hurt (no posture, stagger, hit-stop, camera kick, red edges, armour holes; vanilla armour sums) with a light screen shake.
- **Mobs** keep their own moves against every player (glints, lunges, pounces, crowds, ground strikes). Mobs fighting mobs, golems or wolves fight as vanilla.
- **Looks kept:** a player's blow on a creature still shows its flinch, bone and metal sounds, sparks, thud and white flash. Kitchen's corpses, knock-limp ragdolls, get-ups and gibs stay for everyone.
- Classes: pw/combat/Fights (new: `ours`, `blowsOurs`, `lands`, `damageRules`, `shown`) gates Poise, Stagger, HitStop, Impacts, HitShare, Blows, Guard, GuardKey, Clash and the rest; client CombatModeClient (no rouse), ViewToggles, ArmedPose, HitWeightClient, FinisherClient, ShoveClient.
- Built; not played.
