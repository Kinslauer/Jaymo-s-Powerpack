# Strings and Styles tab - fist strings, every weapon held, styles menu
- **Strings and Styles** is a new tab in the H menu (beside Forms), replacing the String slot on the ] wheel. It opens once you know Weapon Forms, a boxing style or a fighting style; pages you can't use yet are greyed with how to unlock them.
- **Fist strings**: each boxing style has its own 4-blow string, set from the punches that style throws (Arrow Slit: jab, lead hook, cross, uppercut; Long Guard: jab, cross, straight; Bastion: jab, cross). Default throws the style's own punch. Switching style switches string.
- **Z Fighters** set their bare-handed string from the moves their training has brought in; the extra blows of a form stay his own, and armless he still kicks.
- **Weapon strings** for every kind of weapon held this life, set without holding it (Weapon Forms still needed).
- **Boxing styles page**: your level in each, click to box in one. F + scroll still steps between them in a fight.
- **Punches now animate in first person** for a bare-fisted boxer (since fist gear stopped being needed, they only showed the plain fists guard).
- Classes: client/combat/StringsStylesScreen (StringPickScreen removed), combat/StringPicks (HELD, fist and Z strings), boxing/Boxing (Style.pool, UseStyle), ZFighterCombo.pickableMoves, FangGauntletsClient.up.
- Built; not played.
