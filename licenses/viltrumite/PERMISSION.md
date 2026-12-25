# Viltrumite and Viltrumite Flight (baranhan)

Both mods are All Rights Reserved: https://www.curseforge.com/minecraft/mc-mods/viltrumite and
https://www.curseforge.com/minecraft/mc-mods/viltrumite-flight.

On 2026-12-22 Andy (Kinslauer) asked baranhan, in a CurseForge message, for leave to port Viltrumite to 26.3 "along with any
library it needs" (Viltrumite Flight), promising clear credit (their name and page on the port and in the pack's credits), no
money made from it, nothing that pulls downloads from their page, and to step aside for an official 26.3 version.

baranhan answered on 2026-12-24: "you have my full blessing to port the beast. Just make sure you slap my name in those
credits!", that they'd keep their hands off our code and art, and asked to be told if we port the whole library so they could
take some of it back into their own version. (Andy kept a screenshot of the exchange.)

So: the ported code in Jaymo's Kingdoms (`SolmeriFlight`, `GravitasClient`, `SolmeriSteering`, `SolmeriPose`, `SolmeriRig`,
`SolmeriRings`, `SolmeriView`), the three sounds in `kingdoms/src/main/resources/assets/jaymoskingdoms/sounds/solmeri_flight/` and
the flying poses in `kingdoms/src/main/resources/assets/jaymoskingdoms/solmeri_flight/poses.json` come from Viltrumite Flight 1.7.0 (Fabric 1.20.1),
and baranhan is named in the credits screen (`src/main/resources/assets/jaymospowers/texts/credits.json`) and in
`docs/PackPage-Credits.md`. Tell baranhan once the whole library is ported.

The Gravitas moves in Jaymo's Powers (`src/main/java/com/jaymospowers/mortal/gravitas/`: `GravitasMove`, `GravitasKit`, `GravitasActs`)
follow Viltrumite's abilities (Viltrumite Core 1.12.5, Fabric 1.20.1, `dev.baranhan.viltrumitecore`): their shapes, timings and numbers
(halved, Andy's pick), rewritten on our own systems. No Viltrumite model, animation, texture or sound is used. baranhan is credited for
them in `credits.json` and `docs/PackPage-Credits.md`.

The scourge in Jaymo's Kingdoms (`kingdoms/src/main/java/com/jaymoskingdoms/Scourge.java`, the client's `ScourgeClient`) is ported from
Viltrumite Core 1.12.5's Scourge Virus (`ScourgeVirusEffect`, `ScourgeBrewing`, `ViltrumitePotions`, the scourge culture recipe): its
pulses, slowness, powers failing at random, Viltrumites alone taking it, and its brewing. Three of its textures are used as they are:
`viltrumite_blood_sample.png` (our `solmeri_blood_sample.png`), `scourge_culture.png` (our `scourge_concentrate.png`) and
`mob_effect/scourge_virus.png` (our `mob_effect/scourge.png`). Its post shader view is not used: ours is drawn on the HUD.
