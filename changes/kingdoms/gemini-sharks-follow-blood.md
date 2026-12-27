# Sharks that follow blood

- **Blood scent (`seas/BloodScent`):** wound damage in water (not drowning, not bloodless mobs like skeletons) sends a slow red wisp (paired with bubbles so it stays readable with gore off) toward the nearest wild shark within 32 blocks. Only when the wisp arrives does the shark hunt.
- **Limbs and viscera in water:** severed limbs (`SeveredPart`) and soft viscera (`Gib`) in water also give off high-priority scent; sharks swim over, bite/eat them, and calm down once fed.
- **Prey ranks (never stepping down):** undead and guardians (`LOW`), most mobs and players (`MID`), fish/sea life and limbs/viscera (`HIGH`). Hitting a fish or dropping a limb in the water draws a shark off you; wounding a drowned can turn a shark onto it.
- **Neutral until blood:** wild sharks (`naturalist:great_white_shark`, `cubeanimals:shark`, `alexsmobs:hammerhead_shark`, `alexsmobs:frilled_shark`) no longer hunt players unprovoked, nor anything for merely being hurt (that part of `SharkWays` gives way to the scent). They still hunt fish, fight back and trail ships.
- **Ship packs:** a pack in a frenzy follows the same prey ranks, and only wounds set it off, so a bleeding or dead fish draws it off a swimmer.
- **Bite-and-retreat & chainmail:** Alex's Mobs' frilled shark, which had no rhythm of its own, peels away briefly after a bite and circles back. Each piece of worn chainmail cuts shark bite damage by 15% (up to 60%).
