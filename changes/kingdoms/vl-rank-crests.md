# Ranks you can see: plumes, feathers and crests on soldiers' helms
- **A soldier's rank now shows on their helm**, so a knight or a leader stands out in a line: a militia wears nothing; a
  soldier a short tuft; an archer a long feather tucked in at the side of the hood; a knight a tall plume with its tip in
  a second colour; a veteran a crest running from brow to nape with a tail down the back; a leader a bigger crest with a
  tall plume standing from its front, which reads from across a field (a leader's shows bare-headed too; the rest need a
  helm on).
- **In the realm's colours**: the crest in its field colour, the plume or tip in its charge colour. A soldier of no realm
  wears plain wool by rank (white, red for knights, black for veterans, yellow and white for leaders).
- Works on MCA's villagers (fitted to their head size), our folk and anything humanoid; sits on a harness helm's crown as
  the harness's crests do. Left off a helm that already carries its own raised crest or horns (Armory sets) or the
  harness's crest, past 48 blocks, and in low-end mode.
- Classes: `client/RankCrests` (the layer: our own cubes, tinted vanilla white wool), `Ranks#CREST` (the rank and its two
  colours, kept by the existing 5-second sweep round players, a rise and a lead; synced only when it changes),
  `ArmoryLayer#raisedHead`.
- Built; not played.
