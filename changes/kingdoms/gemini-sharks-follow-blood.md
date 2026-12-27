# Sharks that follow blood

- **Blood scent (`seas/BloodScent`):** wound damage in water (not drowning, not bloodless mobs like skeletons) sends a slow red wisp (paired with bubbles so it stays readable with gore off) toward the nearest wild shark within 32 blocks. Only when the wisp arrives does the shark hunt.
- **Limbs and viscera in water:** severed limbs (`SeveredPart`) and soft viscera (`Gib`) in water also give off high-priority scent; sharks swim over, bite/eat them, and calm down once fed.
- **Prey ranks (never stepping down):** undead and guardians (`LOW`), most mobs and players (`MID`), fish/sea life and limbs/viscera (`HIGH`). Hitting a fish or dropping a limb in the water draws a shark off you; wounding a drowned can turn a shark onto it.
- **Neutral until blood:** wild sharks (`naturalist:great_white_shark`, `cubeanimals:shark`, `alexsmobs:hammerhead_shark`, `alexsmobs:frilled_shark`) have their unprovoked player-hunting goals stripped on load while keeping self-defence (`HurtByTargetGoal`) and ship wake packs (`SharkWake`).
- **Bite-and-retreat & chainmail:** sharks without their own retreat AI (Cube Animals' shark and Alex's Mobs' frilled shark) peel away briefly after a bite and circle back. Each piece of worn chainmail cuts shark bite damage by 15% (up to 60%).
