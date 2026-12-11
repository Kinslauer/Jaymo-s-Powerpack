# Illager blood plays and looks like an illager
- **Body**: an illager-born player is drawn with the vanilla illager model (pillager or vindicator texture, picked from the UUID), 1.95 tall (a +0.0833 scale modifier; the model is drawn back at its own size), in third person, the first-person arm, MCA villager-look players and the life-story figure. Armour, held items and every pose still apply.
- **Gesture**: "Fold arms" on the Powers ] wheel (gestures) crosses the illager arms until you move 0.35 blocks, swing, use an item, sneak, sprint, get hurt or lie down; an illager mutter every 6-14 s while folded. Hurt and death sounds are the pillager's or vindicator's.
- **Gifts**: the illager tongue is fluent; axes and crossbows hit 15% harder.
- **Flaws**: iron golems attack on sight; realm guards (folk guards and MCA guards) do too unless the realm's standing with you is 100 or more or you are sworn to it. Towns mind the blood as hard as half-orc blood (degree 5); a full mask hides it.
- **Folk**: living illagers (and ravagers, and vexes of a living illager) leave you alone for 2 minutes after you were last struck by or struck one within 24 blocks; the reaped still fight you.
- **Children**: the blood passes on through the existing earned-kind pool; a villager of illager heritage keeps its MCA body.
- Card text in `lang/parts/illager-blood.json`; a `HeritageKits` entry with no move or perk.
- Built; not played. Mixin targets (renderHand, getHurtSound, getDeathSound) are unchecked until launch.
