# Tideborn ride the spring tides, and the supermoon
- With Jaymo's Powers (its Pale Moon's tides, `docs/Solar-Day-Plan.md` T4 in Powers):
  - **Tideborn** in sea water hit 10% harder on the spring tides (new and full moon) and 20% at a king tide, grown with
    Knowledge like their other gifts (`Heritage.springTide`).
  - **The supermoon**: the moon is drawn up to 7% bigger as it comes nearest and 7% smaller at its farthest
    (`Moons.superMoon`, `MoonSkyMixin`).
  - **The Super Blood Moon** falls only on a full moon with the moon near (about a third of them), three times as likely
    then, so as often over all (`Moons.roll`).
- Without Powers nothing changes. `PowersCompat.springTide`, `kingTide`, `moonNearness`, `tides`.
- Built; not played.
