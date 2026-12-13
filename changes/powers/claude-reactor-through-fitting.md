# The Reactor Implant goes in through the fitting menu
- The Mad Tinkerer's talk no longer has its own "put a Reactor Implant in" choice: his "Fit parts" menu does it, in the chest slot, for his usual Reactor fee (15 silver in the coin of the place, 12 emeralds without Kingdoms). He can take one out there too, for the usual fee to take a part out.
- Using a Reactor Implant opens your fitting menu, like a brass part: a Tinkerer with the Implant perk fits it on themselves, or on another player who holds still (downed, asleep, crawling, sneaking or sat). The old hold-to-implant is gone.
- Smiths fit brass parts but leave the Reactor alone, as before; trying it in their menu says so.
- Cutting a Reactor out of a downed player or a body, and tearing one out with Might, are unchanged.
- Classes: `implant.Fitting` (Reactor fee and who may work one), `rig.RigImplant` (item opens the menu; `payFee`), `power.zfighter.ZFighterAndroid` (talk); client `implant.FittingScreen` (Reactor price).
- Built in CI; not played.
