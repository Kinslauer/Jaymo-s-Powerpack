# the druid and the mage of the Farwatch - Bryony, Cael and their wreaths
- **Two new members of the Farwatch**, sixteen now: **Bryony**, a druid who kept a grove for forty years, and **Cael**, a mage who gave up his tower to
  mend people. They turn up as the others do: out flying, at falling worlds, at your call, and at the station's table. Each has their own talk,
  their own reason to speak for you (Bryony: a world pushed away whole, with a good part of the pushing yours. Cael: people saved), and two who may come after them.
- **They have Verdant Resolve and Azure Hope to begin with.** While they do, no star holds either and neither calls anybody in a dream. If a player already
  has one, or had one, it stays that player's or the stars': it never goes back to Bryony or Cael.
- **How it leaves them.** They die, seen or not, and it's free: it falls in stars and calls by its deeds again. Or they hand it on. Ask about the light they
  wear. Meet one of them four times, and have either helped to stop a world as one of the Farwatch or done enough of the wreath's own deeds, and they offer
  it. You can say no and ask again. They won't give it to somebody who carries a wreath already, nor to one of Solmeri blood.
- **They wear it and use it.** The wreath hangs over their chest where everyone sees it, and the suit comes on when they fight and goes back after. Beside you
  Bryony breaks the ground under a foe every few seconds, and Cael heals you and yours when you're hurt, and puts you out if you burn. Neither harms a player.
- **The station's table is set for sixteen.** One raised before this gets its seats and lamps moved round the next time somebody comes near. Only the station's own
  seats and pillars move; anything a player put there stays.
- Without Jaymo's Kingdoms and MCA nobody meets the Farwatch, so there both wreaths fall in stars and call as before.
- Code: `wreaths/WreathKeepers` (whose they are, handing on, fighting), `client/wreaths/KeeperWreathLayer` (drawn on a villager's body), `Farwatch.Who`,
  `FarwatchTalk` (the offer), `FarwatchStation.reset`. `WreathSuit` and `WreathFx` now take anybody who wears one, not only a player.
- Cost: nothing while neither is about; one check a tick for each who is. Drawn for two people at most.
- Game tests: `WreathKeepersTests`, `FarwatchTests`. Not played: how the wreath and suit sit on an MCA body hasn't been seen in the game.
