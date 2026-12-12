# Vanilla+ guard: blows at the edge of the guard cost wind too
- **Edge blows pay wind.** The guard stops blows from up to 90 degrees either side of where you face, but only charged wind for blows within 75 degrees, so a blow from the side of the guard was stopped for free. Every blow the guard stops now costs wind. Blows past 75 degrees still can't be parried (as before), only blocked.
- Classes: pw/combat/Guard (`met`: wind checked out to `GUARD_ANGLE`, parry only inside `PARRY_ANGLE`).
- Built by the PR checks; not played.
