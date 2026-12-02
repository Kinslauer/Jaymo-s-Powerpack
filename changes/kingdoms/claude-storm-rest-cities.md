# Free trade cities: bank, market hall, order boards and the Titansmith (ported from Celestial Ascent)
- **Free cities** (`TradeCityStructure`, `TradeCities`): rare walled cities on open, level land, in five styles with
  Celestial Ascent's own buildings: plains, desert, savanna, taiga and snowy plains. Each has the spire, a bank, a market
  hall, a relic pavilion, a Titansmith's forge, an inn and a plaza with order boards. They keep clear of villages. Each
  city deals only in the coin of its land: silver in the plains, dinars in the desert and savanna, hacksilver in the
  taiga and snowy plains. Never Aster coins.
- **People**: when you first come near, the city fills with our villagers: two bankers at the counter, a Relic Dealer
  in the pavilion, a Titansmith at the anvil, an innkeeper (a cook), a Market Steward in the hall, townsfolk on the
  plaza and guards at the gate. Their trades are priced in the city's coin.
- **The bank** (`CityBank`): one account for you at every free city, in emeralds' worth, paid out in whichever city's
  coin you stand in. Use the counter or ask a banker for Banking: put in all or half of your coin, take out 10, 50 or
  all. It pays 2 in the hundred every 7 days on up to 500 emeralds' worth. Nobody at the counter, no banking. Your
  account passes to your heir with the rest of your bank.
- **Market stalls** (`ShopStalls`, `ShopStallEntity`): eight in each market hall. Rent one for 20 emeralds' worth of
  the city's coin a week, lay out up to nine stacks (the first is what you sell, shown turning on the counter), set the
  price and how many make a bundle. Anyone can buy while the rent is paid, and every sale goes into your bank account.
  If the rent runs out the stall shuts; after 7 more days the steward clears it and sells what's left at half its worth
  into your account. Pay on or give the stall up from its card.
- **Order boards** (`CityOrders`): each board wants three deliveries a day, from Celestial Ascent's list of 22 goods.
  Bring them and it pays in the city's coin on the spot, once per order per day.
- **The Titansmith** (`Titansmiths`): at the titan anvil, beats a titan's core you carry into the weapon in your hand
  (+3 attack damage, and storm: faster swings, frost: +2 armour, tide: quicker in water, magma: burn less long). One core
  per weapon. Or forges a titan's sigil from six Titan Shards. His trades buy Titan Shards and sell iron and netherite
  upgrade templates; the Relic Dealer buys titan cores and sells rare relics.
- New blocks: Bank Counter, Market Stall, Order Board, Relic Pedestal, Celestial Crystal and Titan Anvil (only the
  crystal can be broken; it glows).
- Five new story hints (368-372).
- Not brought over: the order board's deliveries don't show in the quest log (our quests need a settlement to give them,
  and a free city isn't one). The relic pedestal and crystal stand still; Celestial Ascent's floating, turning look isn't
  ported. No letters of credit or loans at the city bank. Celestial Ascent's Aster coins and its JEI pages aren't used.
- Built; not played. The cities, their placement, their people, the bank, the stalls, the boards and the Titansmith
  haven't been seen in game.
