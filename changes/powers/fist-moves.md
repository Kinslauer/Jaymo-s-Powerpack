# fists: four new moves, fuller punches, fist inspect
- **New moves** (Andy's fist picks): elbow strike, spinning backfist, superman punch (a hop off the rear foot into the cross) and hammer fist, in the styles' pick lists on the Fists pages. Arrow Slit: elbow, hammer fist. Long Guard: superman punch, spinning backfist. Bastion: elbow, spinning backfist. Movement-key steering reaches them last, so default strings are unchanged.
- **Spinning backfist turns the camera** right round in first person with the body (Andy: "any turning attacks need to really turn the player camera too"). Aim and facing are not changed.
- **Fuller punches**: the existing 16 punches turn the hips and lean further and pivot harder (cross, hooks, jab, uppercut). Same timing and effects. They were already whole-body in code; this strengthens them.
- **Fist inspect**: from the ] wheel's Inspect, or after standing still out of a fight in combat mode with a style. The fists come together and press with three jolts (no fingers), the wrists roll while the neck rolls, then the guard comes back up with a bounce. Shown in first person too.
- No trail on punches.
- Classes: Boxing.Punch (ELBOW, SPINNING_BACKFIST, SUPERMAN, HAMMER_FIST), Style.pool, Steer.punch, client BoxingPoses (poses, spin, applyCamera, inspect, firstPerson), WeaponShow.inspectable, within_moves boxing_*.json, lang.
- Built; not played.
