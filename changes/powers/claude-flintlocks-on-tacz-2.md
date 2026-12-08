# flintlocks on TaCZ 2 - the flintlock pistol, and four of them in a string
- **The flintlock pistol is a TaCZ gun of ours**, remade from scratch like the musket and blunderbuss
  (`tools/gen_tacz_flintlocks.py`): a short round barrel, the same lock (the cock falls, flint sparks, the frizzen flies
  open, the pan flashes), a walnut half-stock with a raked bird's-head grip and a brass butt cap, a brass trigger guard
  and a short ramrod. Built from the existing gunpack texture; nothing new painted. Held in the right hand alone (the
  left hangs out of sight), TaCZ's pistol movement and third-person pose. Ball of 10 damage (WeaponMod's flintlock:
  the musket's 20 less its 10 offset), fires musket balls, reloads in 2.45 s through the whole drill (the left hand
  half-cocks, bites the cartridge, primes, pours, draws the rod and rams twice, full-cocks). Its own draw and put-away:
  across the body from the holster low on the left, a quarter second up, 0.15 s back.
- **WeaponMod's flintlock pistol is replaced where players have it**: its recipe makes ours, and one crafted, carried,
  in a chest a player opens or on the ground turns into ours (loaded stays loaded). NPCs keep WeaponMod's pistols for
  now (Andy: players first). It's out of the creative tabs and JEI; ours is in the Combat tab.
- **The four-pistol string** (Andy, from a clip of a duellist drawing and firing four pistols at four guards;
  `armory/FlintlockString`), **only in combat mode with a lock-on** (Andy: otherwise the pistol fires as it always
  did, nothing drawn): fire the pistol and, without Q, the spent one goes back to its home on the body and the
  next loaded one comes out, about 0.7 s a pistol. Up to four, from the hotbar and the tool belt's base slots, drawn in
  home order (chest left, chest right, sash left, sash right; `BodyWeapons.pistolSources`). Each click fires; holding
  the button (or pressing it while the next is coming up) fires it as soon as it's up, so holding empties all four
  (`client/armory/FlintlockStringClient`, TaCZ's shoot by reflection). Each new pistol moves the lock onto the nearest
  foe in front within 16 blocks, a different one from the last shot when there is one (the lock's camera turns you;
  if the shot killed the one locked, the lock is taken up on the next), else the lock stays. A
  pistol in each hand: the off hand's comes over to fire next, then two are drawn. Spent pistols hang empty in their
  homes; load them one by one as ever. In third person the hand goes back to the spent pistol's home, across to the
  next one's and up (`ArsenalArmPose`, synced `flintlock_string`; the arm angles per home are first guesses).
- Pose sheet: `art/guns/tacz/flintlock_pistol-poses.png` (hold, fire, reload, draw, put-away).
- Built; not played in game. Unknown until played: whether TaCZ plays our own draw and put-away over its default
  pistol ones, and how the third-person arm looks under TaCZ's pose.
