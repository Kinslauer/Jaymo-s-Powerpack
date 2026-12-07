# Power parity shared hooks: Flourish payouts, mode-keeps-string, taunt poses, pair finishers

Shared stylish-combat foundations for every power (Power parity patch 0):

- **Per-power Flourish payout hook (`Power.flourish`, `Flourish`):** Replaced the hardcoded Darktide/Arsenal branch in `Flourish.tick` with `Power.flourish(ServerPlayer, int)` and moved Darktide's Flow gain and Arsenal's cooldown haste into their own `Power` overrides so every power can plug in its own Flourish payout.
- **Mode changes keep the string (`SwapString.modeChanged`):** Changing a power's mode mid-combo — Xenoform alien transforms/swaps/reverts, Z Fighter form changes, Smoke's Vapour Form, Cryo's Snow mode, Gravity's Weightless, and Web Slinger's symbiote forms — now keeps the Combo Clash string alive and readies a fast follow-up blow just like a weapon swap.
- **Per-power taunt poses (`EmotePose`):** Each combat power now has its own taunt pose on `]` (Darktide's one-handed beckon, Wind hovering arms folded, Z Fighter cracking knuckles, Chrono tapping a wrist, Smoke leaning back and beckoning, Web's crouch salute, Cryo's cold brush-off, Gravity's floating press, Resonance cupping an ear, Xenoform tapping the wrist band, and Arsenal's existing wide crouch), while keeping shared quips.
- **Power-pair finishers (`TwinStrike`):** Generalised the Darktide + Arsenal twin strike into an unordered power-pair table triggered when any two allied power users hit the same foe within 3 seconds (melee, launcher, or power moves), with custom finishers for Darktide + Arsenal, Cryo + Smoke, Gravity + Wind, Chrono + Z Fighter, Web + Cryo, Resonance + Gravity, Z Fighter + Wind, and Darktide + Smoke, plus a shared twin-coloured fallback finisher for any other pair.

Built with `./gradlew.bat build --no-daemon`; not played in-game.
