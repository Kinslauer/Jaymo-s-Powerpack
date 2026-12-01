# Web's V on organic web: Snatch, Snare, Dressing and weblines
- With no shooter web loaded and no suit, V is now your own web's key instead of a dry click, laid out like the shooter V (tap, hold, Sneak):
- **Tap: Web Snatch.** Pulls the weapon (blade, axe, bow, crossbow, shield, mace) out of the hand of whoever you aim at, into your empty hand or to land at your feet. Players keep hold more often. 2 s wait.
- **Hold, let go: Web Snare.** Throws a net in an 8-block cone: up to 6 foes or wild animals get a layer of web and fliers are dragged down; past half charge they're pinned to the ground. Starts half spun right after a parry, like the Web Shot.
- **Sneak + hold: Web Dressing.** 3 s on yourself or someone hurt or downed within 4 blocks: the worst cut stops bleeding and is dressed like a clean rag, and the worst broken limb gets a web splint. 20 s wait.
- **Weblines** move from B to V on organic web (from level 1, as before); B keeps only its moves on creatures. With shooter web or the suit, weblines stay on B.
- Each costs some hunger; none works on an empty food bar. The V chip is no longer shaded out on organic web, and the key guide (H) shows the organic lines for V and B (new `Power.keyVariant` hook).
- Classes: `WebOrganic` (new), `WebPower`, `WebPowerClient`, `Treatment` (`webDress`, `webDressable`), `DroppedArms` (`weapon` public), `Power`, `KeyGuide`.
- Built; not played.
