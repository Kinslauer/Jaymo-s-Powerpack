# Stellarity's End-animal check no longer saves every farm animal every tick
- **Less server lag where animals are loaded.** Twenty times a second, Stellarity's tick function asks of every loaded cat,
  chicken, cow, frog, pig and wolf whether it is one of its End animals, with an NBT check (`{variant:"stellarity:end"}`).
  An NBT check saves the whole mob, with every mod's attached data, just to read that one string back. On the Deck on
  12-26 the datapack functions went from about 1% to 8% of the server's time once Andy was out exploring (from about
  2:37 PM ET), most of it `stellarity:main` (1 s per 5 minutes before, 9 to 14 s after).
- Such a check is now answered from the animal's variant itself (`core/VariantNbtMatch`, `VariantNbtPredicateMixin` for
  an entity predicate's `nbt` field, `VariantEntityNbtPredicateMixin` for its `"minecraft:nbt"` entry). The answer is the
  same: those six animals save `variant` as their variant's id, from the same variant the check now reads. Only those six
  vanilla animals, and only a check of the variant alone, take the short way; everything else is still saved and compared.
- Game test `VariantNbtMatchTests`: for each of the six, the short answer equals the full save's for its own variant,
  Stellarity's End variant and a made-up one, through both kinds of predicate; checks of more than the variant, and other
  animals, are left to the full save.
- The build now fetches Incendium from its renamed Modrinth page (`incendium-legacy`); the old address answers 404, so a
  build without the jar already saved failed.
- Not measured in game yet: the size of the saving shows in the `[functions]` lines and in the next spark profile.
