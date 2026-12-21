# sculptor and statues
- **Sculptor's Yard**: a town of 32 people or more (any wealth) now lays out a sculptor's yard: a paved yard behind a
  low wall with a gap for a gate, and at the back an open-fronted workshop with a stonecutter, blocks of calcite and
  stone, a chest and lanterns. The yard brings a **Sculptor** (an MCA villager, like the painter: taken on by the town,
  never a player's pick) who chisels at the stonecutter by day and finishes a statue every two days, stood for sale
  against the yard's walls, up to 4.
- **Statues**: five placeable stone figures, each on its own plinth, all original cube models in vanilla stone: a
  **Statue of a Saint** at prayer with a halo, a **Statue of a Knight** on his sword, a couchant **Stone Lion**, a
  **Stone Urn**, and a **Bust** of the realm's ruler on a pedestal, crowned (named "Bust of <ruler>"). The saint, the
  knight and the bust stand about 1.75 blocks tall (they need the room over them; they block no higher than a fence).
  A statue faces whoever sets it down and drops itself when broken, work and all.
- **One of a kind**: each statue a sculptor carves is a work of art like the paintings: its sculptor, its grade (60% a
  rough carving, 30% a fine carving, 10% a masterwork), the day and the realm it was carved in ("Carved in <realm>" on
  the item). The grade shows in the stone: rough carvings in plain stone on cobblestone, fine ones in smooth stone on
  polished andesite, masterworks in white calcite on quartz, in the world and in the hand.
- **Buying**: use a statue in a yard to hear its price, and again to buy it, in the town's own coin. Prices are a
  painting's of the same grade (15, 50, 150 coins before fame); every sale makes the sculptor better known, and a dead
  sculptor's statues are worth more (the town crier tells of it).
- **Selling, courts, theft**: a statue can be offered to a king, lord, steward or relic dealer like a painting (the
  Interact buttons now read "Offer a Work of Art" and "Sell the Work of Art"); the court stands it indoors in its seat.
  A castle (two) and now and then a lord's hall (one) also get old statues standing indoors the first time a player
  comes near. Breaking a court's or a yard's statue is theft, as heavy as its grade, and it carries the realm's stolen
  mark; a stolen masterwork statue is cried in every realm. Fences buy and clean marked statues; a sculptor who sees
  their stolen statue in a player's hand cries thief.
- Classes: `Statue` (block and block entity), `Statues`, `Sculptors`; `Artworks.work` reads statues, `ArtDealing`,
  `HungWorks`, `PaintingTheft#takenStatue`, `Painters` (knows), `Professions`, `Jobs`, `TownTrades`, `Buildings`,
  `McaBridge`, `ProvenanceTooltips`. Lang in `lang/parts/sculptor.json`.
- Built; not played.
