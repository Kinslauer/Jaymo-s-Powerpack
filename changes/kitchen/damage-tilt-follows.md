# Vanilla+: a blow you take kicks your view only as much as Damage Tilt allows
- **Damage Tilt** (Options, Accessibility): the shake of a blow you take (Impacts) and the flinch kick of your own body (HitReactionsClient) now scale with the game's Damage Tilt slider, so at 0% a hit no longer jerks your view. Shakes from blasts, powers and blows you deal are unchanged.
- Shakes.Shake carries a new hurt flag (sent by Impacts for a blow taken); ScreenShake.damageTilt reads the slider.
- Andy's accessibility picks (2026-12-19). Built; not played.
