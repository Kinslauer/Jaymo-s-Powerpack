# baubles kept in Trinkets Updated slots
- **Baubles on Trinkets Updated** (Andy: "move baubles onto Trinkets Updated"; Curios is NeoForge only on 26.3): the eleven bauble slots are now kept in Trinkets Updated's slots (`baubles/BaublesTrinkets`), so accessory mods that read Trinkets see what is worn. Trinkets Updated 4.2.0 (MIT) joins the pack and is required by Jaymo's Powers.
- The worn panel is still the only screen: our slots are hidden from Trinkets' inventory buttons and tooltips, and what fits each is still `Baubles.fits`. Accessories other mods made for a Trinkets slot (`trinkets:<group>/<slot>`) now fit the matching bauble slot.
- Death is unchanged: worn baubles drop where you fall (or stay on the body with Kitchen) unless keepInventory holds.
- Spell Engine reads worn spell rings, necklaces, charms and quivers itself; its own spell book, spell trinket and quiver slots are turned off. `SpellEngineCompat` no longer adds its own source.
- `Baubles.WORN` is now an unsaved copy sent to the wearer only; read what is worn with `Baubles.worn`/`live`. Baubles worn in old worlds don't carry over.
- Worn baubles (and a weapon on the back) can now be mended by XP, as Trinkets does for its slots.
- Built; not played.
