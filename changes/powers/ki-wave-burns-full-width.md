# Ki Wave vaporizes what it kills
- **Fix**: the Ki Wave (and a lineage's charged wave) is drawn at a quarter of the width it hits with, and it burned only that drawn line, so nearly everything it killed was left whole: a crow almost never, a deer or capybara only now and then. It now burns the whole width it hits with, so most of its kills lose the parts it covered, and small animals it engulfs are unmade to ash.
- `ZFighterWaveBeam.burns`: the vaporizing zone takes the beam's full hit radius instead of its drawn thickness. Other beams through `ZFighterWaveBeam` were already drawn at full width, so they're unchanged.
- Built in CI; not played.
