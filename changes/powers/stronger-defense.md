# stronger guards, and players keep their feet
- Andy: "give the solmeri all of that, im trying to increase defense's effectiveness across the board, and I was playing as
  a max rank solmeri and couldnt not get knocked down. I'd also like player knockdowns to happen 80% less".
- **Knockdowns** (`fight.Footing`): whatever knocks a player down does so 80% less. A broken guard, a finisher, a violet blow
  or a power's knock-down, which always did, do 1 time in 5; sweeps, leg blows, throws and wall slams, 1 in 25. Kept on your
  feet by a knock-down you stumble under half a second; with a broken guard you reel, standing. Might takes off up to half
  again. Mobs and people go down as before.
- **Solmeri**: the further up the arm the plates reach, the seldomer they fall: at the shoulder 1 in 20 of what's left (1 in
  100 for a broken guard). Plates cracked in a fight don't take that away.
- **Everyone's guard**: a weapon meets blades, claws and arrows from a fifth further off, and bare arms claws and
  arrows (blades only just: wider, and the low guard kept the head too, so it no longer mattered which you chose); a stance takes half again as much before it
  breaks, recovers sooner and faster; a block costs a third less stamina; a broken guard is back in 1.5 s (was 2). A guard
  raised at an explosion or a ki blast takes a fifth of it and strains for it (a shield still does its own).
- **The Solmeri's guard**, by reach (hands to shoulder): bare forearms cover much more, blocks cost 25% to 65% less stance
  and stamina, and blasts from the front lose 40% to 75%. Solmeri people have it too.
- Not changed: violet and fully held blows still go through a held guard. Being thrown out of someone's hands, executions,
  fainting, and the starts that begin on the ground still put you down.
- Per tick nothing new: it's all asked when a blow or a blast lands.
- Game tests: `FootingTests`, and `SolmeriTests.platesToTheShoulderKeepTheirFeet` in Kingdoms. Not played.
