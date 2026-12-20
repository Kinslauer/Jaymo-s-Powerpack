# Twelve new banner patterns for sale
- **New banner patterns**: twelve old-heraldry devices of our own for the loom, three to a pattern item: the **Court**
  pattern (crown, key, chequer), the **Field** pattern (lion, boar, oak), the **Town** pattern (tower, bridge, cog) and
  the **Pilgrim** pattern (sun in splendour, mullet, scallop). Each works on banners and shields like a vanilla pattern.
- **Sold for coin**: a trade city's market steward now trades, selling all four pattern items; a cartographer may offer
  them at expert level. Prices are in emeralds and asked in the coin of the town or city (`Currencies#localize`).
- **In realms' arms**: one realm in four (and every realm whose arms already have a bordure or an indented chief and
  base) bears one of the new devices in the middle of its field, framed by a bordure or an indented chief and base, on
  its banners, shields and keep. Some existing realms' arms change with this; their keeps repaint to the new arms
  (`KeepColours`), but tabards and banners already handed out keep the old arms.
- Classes: `HeraldPatterns` (items, steward wares, the device list), `Outfits.Heraldry#device`, `Titansmiths.restock`
  (the steward's stock), `McaBridge` (the steward can trade). Art and data from `tools/gen_herald_patterns.py`.
- Built; not played.
