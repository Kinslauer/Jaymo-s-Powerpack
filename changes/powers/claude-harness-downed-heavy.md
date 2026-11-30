# Harness tab opens, downed options show, heavies fire on release, fist stance only in combat mode
- **Harness**: clicking the harness tab beside the baubles opens it in the same panel (the tabs and the hide squares listened for mouse button 0; 26.3's left button is 1). `BaublesScreen`.
- **Downed**: an empty-handed right-click tap on someone downed opens the options whatever else takes the click. `BodyMenu`.
- **Heavy attacks**: in combat mode a held blow stays wound up until let go, 8 seconds at most, and you can walk with it. Holding the button never throws another blow. `ComboClashCompat`, `ComboClashClient`, `ClientCombatMixin`.
- **Fist gear**: gauntlets, bracers and cestus (and boxing's styles) only take up their stance in combat mode, or while guarding or punching; out of it the empty off arm no longer hangs at the screen's edge. New `CombatStance`; `FangGauntletsClient`, `BoxingPoses`.
- Built; not played.
