# settler's gear drawn closer to the body
- **Settler's gear** (the Frontier settler set: Kettle Helm, Coat, Trousers, Boots) sits closer to the wearer, the way the
  other Frontier sets do: the coat 0.45 px off the body (was 0.6), the sleeves 0.35 (0.6), the shoulders 0.5 (0.85), the
  trousers 0.3 (0.6), the boots 0.55 (0.85), the guards' steel helm 0.75 (1.0). The cuffs no longer box out past the
  sleeves, the coat's skirt panels are thinner and hang just outside the coat and trousers (the front and back stood up to
  two pixels off), and the boots reach the ground. The coat no longer shares a plane with the trousers' top, so it
  doesn't flicker. The Settler's Hat alone is unchanged.
- `gen_frontier_armour.py`: the fit is `SETTLER_FIT`/`SETTLER_SKIRT`/`settler_fit`; naming models (`... settler`) remakes
  only those sets. Only the settler's baked model and its four item icons changed; its texture is the one already in the
  pack.
- Previewed with an offline render on a plain Steve; not built or played in game.
