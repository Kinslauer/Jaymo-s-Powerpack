# Grapple blows animate; held players strain against the hold
- **Blows from a grab now play their own motion**, as in Vanilla+: a jab snaps the main fist out at the held foe and back, a punch drives the main arm straight through as the other hand lets go and comes back to the chest, and a slam heaves both arms over the head and drives them down with the body bent into it. The punch and the slam play on after the foe leaves your hands. Seen by everyone in third person, and in your own first-person hands.
- **Held yourself** (in another player's grab, or locked under an execution): your first-person hands brace and shove against the hold, and each Sneak press is a hard shove out.
- `Seize.BLOW` (synced, kept after the hold ends), `GrapplePose` (blows and their follow-through), `FirstPersonArms` (blows, the struggle, `heaved`), heaves from `GrappleClient` and `FinisherClient`. Ported from Kitchen's copy (#3111).
- Built in CI only; not played.
