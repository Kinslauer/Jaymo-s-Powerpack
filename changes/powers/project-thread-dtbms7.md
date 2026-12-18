# players twice as hard to bring down
- **Twice as tough** (Andy's picks): every hit on a player on their feet lands at half once armour and enchantments have taken their share, after the Hearth tier's cap and Kingdoms' Toughness, so it takes twice the hits to bring you down. Hearts look the same and heal the same. Player against player too.
- **The whole body**: the halved hit is what lands on the struck part, so breaks, the head or body blacking out, severing, cuts opening, being cut in half and blast gibs all need blows twice as hard. Realistic mode's limb breaks too.
- **Harm on its own clock keeps its pace**: bleeding, hunger, thirst, drowning, cold, heat, parasites, old age and being crushed in a wall (tag `jaymospowers:keeps_pace`), plus the void and `/kill`. Falls, fire, lava, poison, blasts and powers are halved.
- **Once you're down nothing changes**: downed health, the 3-heart killing blow, the third blow, executions and burning are as before.
- **Server setting** `player_toughness` in `config/jaymospowers-server.properties` (default 2.0; 1.0 = as before; 0.25 to 10), added to existing files on the next start.
- Classes: `core/wounds/PlayerToughness`, `PlayerToughnessMixin` (Player.actuallyHurt, after getDamageAfterMagicAbsorb); Wounds, Dismember.halvable, BlastGore.gibs, ZFighterRealism.
- Built; not played.
