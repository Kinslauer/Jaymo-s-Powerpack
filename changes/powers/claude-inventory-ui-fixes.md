# Hold to deconstruct, no stray boxes on the inventory, Character page links and scroll
- **Deconstruct by holding** (`PullApartClient`): Andy: "the deconstruction should play a small animation so you dont
  misclick". In deconstruct mode (and with Ctrl + right-click) a click on something that comes apart no longer pulls it
  apart at once: hold it for under half a second while its slot fills with gold from the bottom, and it comes apart
  with a short white flash. Let go or move off the slot before it's full and it stays whole; holding on pulls only one
  (Shift, the whole stack, as before). The pick's hover text and JEI's Pull Apart page say "hold".
- **No heart box or empty frame on the inventory** (`data/trinkets/slots/charm/charm.json`): Friends & Foes' totem slot
  was showing in Trinkets' own inventory UI, as a heart box beside the player and an empty group frame sticking out
  left of the inventory. It is turned off like Spell Engine's slots; the Totems of Freezing and Illusion are worn in the
  bauble charm slot, where they still fire (`FriendsAndFoesCompat`). A totem already put in that slot stays there and
  still works, but can't be taken out.
- **Character page links** (`CharacterScreen`): with four links (Reincarnate, Weapons: set places, Your hair, Show my
  papers) they ran back over the Record panel's title and out of its box. When they don't fit beside the title they
  now sit on lines of their own under it, inside the box.
- **Character page scroll** (`CharacterScreen`): the page snapped back to the top whenever it was briefly shorter (a
  stamina row coming and going, Kingdoms' rows missing for a frame). The scroll is kept and only the drawn position is
  held to the page's height.
- Built; not played.
