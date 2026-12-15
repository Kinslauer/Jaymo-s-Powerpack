# wind bar: hunger holds back less, and the bar says what holds it back
- **Hunger** (Andy's picks, 2026-12-15): nothing of the wind bar is held back until the food bar is under half
  (5 drumsticks); from there it grows to three quarters at empty. At 3 drumsticks it's 30% instead of 70%. Hunger no
  longer halves the refill (cold still does). `Feathers.hungerHeld`, `HUNGER_FROM`; `HUNGRY_FOOD`/`HUNGRY_REGEN` gone.
- **What holds it back, by name** (`FeathersHud`): while anything holds the bar back, a small picture sits right of it
  (a drumstick for hunger, a drop for drowned lungs, a flame for Nether heat, a snowflake while cold), and each time one
  starts its word ("Hungry", "Drowned lungs", "Nether heat", "Cold") shows under the bar for 5 s. The piece grows by a
  line in the focus band while a word shows, so nothing overlaps it.
- The bar stays up while a quarter or more of it is held back; it fades as before otherwise.
- The character menu's hunger line says it starts under half full.
- Built; not played.
