# Brass implants: six body slots, fitting chair and fitting menu
- **Six slots**: eyes, right arm, left arm, legs, chest (the Reactor) and spine. Arm and leg slots take an implant, or a prosthetic where the limb is gone.
- **Five implants** as items (spring blades, brass eyepiece, wrist mortar, escapement, tuning key), each with its own slot and strain. They show on the body: an eye lens, forearm bracers, a spine column. Their powers come in later PRs.
- **Finishes**: brass, copper (greens over a few days), blackened iron, gilt. Re-finishing costs coin, or the metal when a Tinkerer does it.
- **Fitting menu**: shows the body, what's fitted, what can go in, come out or be re-finished, and the strain bar. Opens from the Fitting Chair (craftable, sit in it), sleeping in a bed near a fitter, talking to the Mad Tinkerer, using an implant item on yourself or on another player who is downed, crawling, sitting, sleeping or crouching, and from the body menu on a downed player.
- **Who fits**: a Tinkerer with the Implant perk fits for free; others pay the Mad Tinkerer (emeralds until the Kingdoms smith fitting lands). Prosthetics can be swapped by anyone. Fitting while awake and standing hurts; in the chair, a bed or downed it doesn't.
- **Kept like the Reactor**: implants stay through death; cut out of a downed or dead body they're gone from the owner for good. An arm implant falls out if the arm is lost.
- Classes: `implant.Implants`, `ImplantSlot`, `ImplantKind`, `Finish`, `Fitting`, `FittingChair`, `ImplantItem`; client `ImplantLayer`, `FittingScreen`.
- Built in CI; not played.
