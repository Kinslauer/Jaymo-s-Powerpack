# Field battles in wars: two hosts in formation in the open field
Andy's field-battle picks, part 1 of 6 (2026-12-19): "two groups in formation with weapon emplacements and cavalry".
- **When**: every war gets them. The first comes soon after the war starts, then one every 3 in-game days (1.5 in a great
  war). While one is coming or being fought, neither side of that war sends its ordinary war parties: the march is the
  battle's. The side ahead in the war marches (the war's attacker first, or when the score is even).
- **Where**: on the line between the two nearest seats, on the defender's side, never within 96 blocks of a settlement;
  once its land is loaded, moved to the flattest open ground within 40 blocks (no water, no thick wood, not steep).
- **Word**: road word goes out at once ("battle_gathering": who marches on whom, and near where), so it reaches the town
  notice boards, and horns sound at both seats. You can also simply stumble on it.
- **Camps**: at dusk both hosts camp 110 blocks behind their lines (220 apart). With a player near, each camp gets three
  wool tents in its realm's colour, a campfire and a banner (put only into empty air, out of sight), and three sentries
  on the watch. A sentry downed or killed is one fewer in the line next morning. The camps are left standing after.
- **The hosts**: 12-20 a side (a great war 25-40), from the side's army, plus a third more held back as reserves; no cap.
  Each realm pledged to a side in a great war brings its own band and holds its own stretch of the line in its own
  colours; vassals march under their overlord. Archers are about a third; horse by wealth (15% prosperous, 25%
  wealthy; knights on destriers, horse archers on coursers, a wealthy desert realm's war elephant or a snowy one's
  mammoth); a great war's host takes up to 6 sellswords from its war chest; up to 2 court casters come if spare. Ranks
  and guns are the realm's own (militia, soldiers, knights; its gunners by wealth).
- **The commander**: a leader on horseback with the banner, behind the middle of the line. In a great war the ruler rides
  out to lead (when they're about their seat and no player is within 64 blocks to see them go) and is taken home after.
- **Seen (a player within 160 blocks of the field)**: at first light both hosts draw up 70 blocks apart: foot across
  the front in blocks of 10, archers 7 behind, horse on both wings, the commander behind. Horns. Three volleys on the horn
  call, every archer loosing together in a high arc over their own line at the other side's foot (one shot in 10 falls
  short among friends and can hit them; the rest pass over). Then the attacker's foot advance at a walk to the war drums
  (the defender's too if they're being out-shot), volleys still going, close with a roar at 10 blocks, and fight holding
  their places, closing up gaps as men fall. The horse wait on the wings until the lines meet (or the other side's horse
  go, or they've waited long enough), then charge the archers first, then horse, then the commander. Reserves come up
  behind the foot when a host is down to 60% of those in the field. Battle music plays for anyone near.
- **Nerve and rout**: a host breaks at half fallen, a third if its commander is down, and 8% sooner if the other side's
  horse reached its flank. It runs for home (out of sight, they're gone); the winners' horse ride down stragglers within
  32 blocks for 20 seconds; their foot don't chase. Then the winners finish some of the downed by their creed (none for
  Chivalry and Faith, 15% Crown and Coin, 35% Conquest, 60% Blood), take up to 3 captive in chains (always the commander
  if he's down, never a ruler), and leave the rest where they lie. The dead are Kitchen corpses for looters, crows and
  bearers as any are.
- **Unseen**: fought on paper, a round every 5 seconds: two rounds of volleys, then the lines; the side with more horse
  turns the other's flank; commanders can fall. The fallen (up to 24) are left on the field as dead and downed for whoever
  comes by (the A-Life aftermath). Walk up while it's on paper and you find it under way with what's left; walk 256 blocks
  off and it goes back onto paper.
- **After**: the winner's war score jumps (the other side's fallen plus 5, 10 in a great war); a commander brought down
  counts as a leader killed. The loser can't send war parties for 3 days. If the attacker won, its march goes straight on
  to a siege of the seat (when a player is near it, as war parties always have). Word of who won goes round
  ("battle_won", with how many fell).
- Not in this part (coming in parts 2-6): siege engines and field works, wedge charges and set spears, your own part in
  it (herald, sides, orders), battles outside wars, the old battlefield and ransom.
- `FieldBattles` (level attachment `field_battles`), hooks in `WarParties` (villagerStep, loaded, consider), `Workers`
  (a ruler out leading), `ProjectileAlliesMixin` (stray shots), `Skirmishes` (music). Lang part `field-battles.json`.
- Built; not played.
