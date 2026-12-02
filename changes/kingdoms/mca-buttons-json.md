# Resource packs stay on: a stray brace in the talk menu's buttons
- The talk menu's extra buttons (Quests, the tailor's, the barber's) were written with one `}` too many after Tailor
  Wear, so they couldn't be read. That stopped every resource load at MCA's menu (`McaScreensMixin`): the game took all
  resource packs off ("Caught error loading resourcepacks", options.txt `resourcePacks:[]`), and whatever loads after
  MCA's menu never loaded, Jade's themes among them (its panel then failed every tick: "Failed to apply theme").
  Fixed; the buttons are back on the talk menu. Resource packs taken off by it have to be ticked again once.
- Compiled; the button list parses as JSON. Not played.
