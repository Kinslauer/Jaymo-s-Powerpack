# Smiths fit brass implants for coin; Steady Nerves perk
- **Smiths fit parts**: an armourer, toolsmith or weaponsmith within 6 blocks fits, takes out and refinishes Jaymo's Powers' brass implants for coin, in the coin of the place (silver: 10 to fit, 4 to take out, 3 to refinish). Their Interact page has **Fit Parts**, which opens the fitting menu; sitting in a fitting chair or lying in a bed with a smith near opens it too.
- **Steady Nerves** (Tinkerer tree, level 16, after Implant, 2 ranks): 2 more strain a rank before gear fever.
- **Implant** perk text now says it also fits brass parts for free.
- Classes: `tinker.ImplantFitting` (Powers calls `fitter`, `price`, `fee`, `nerves`), `InteractActions` (Fit Parts), `trees.TinkererTree`.
- Built in CI; not played.
