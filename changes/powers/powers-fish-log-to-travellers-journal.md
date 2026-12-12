# The fish log moves into the Traveller's Journal
- **Fisher's Journal gone**: the item, its recipe and its own screen are removed. Your catches, bests, scraps, legends and contests were always kept on you (FishLog), so nothing is lost.
- **Read it in the Traveller's Journal**: Kingdoms' journal shows the log on its new Bestiary tab, which asks Powers for it as pages (`FishLog.journalNotes`): the fish a scrap told of but not yet caught first (newest scrap first), then a page on your fishing (kinds caught, legends, contests), then each kind caught with its count, best, bait, water, hours and any scrap's hint.
- **No Angler needed** to read it (Andy's pick: Angler still unlocks proper rods and selling by weight).
- Reading a torn scrap now says it goes into your journal's Bestiary.
- Classes: FishLog, FishingReal, FishingRealClient (client JournalScreen removed); tools/gen_fishing_species.py no longer draws the old book.
- Built in CI; not played.
