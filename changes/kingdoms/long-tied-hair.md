# our own tied 3D hair: long hair keeps its length in ponytails and buns

- **Long hair stays long when it's tied**: Andy, of the long loose hair: "can you tie them all up too? in the different
  styles?" Immersive Hair Growth ties no hair longer than its length 5, so waist or hip length hair was drawn much shorter
  the moment it was tied. Lengths 6 to 8 now have every tie at their own length: one or two ponytails or buns, worn at the
  top, middle or bottom of the head, for straight, wavy and afro hair. A ponytail reaches about as far down as the same hair
  worn loose, less what the tie takes up, and a bun is bigger the longer the hair. Players and villagers both wear them, and
  the hair editor's preview shows them (`HairLooks.appearance`, `HairEditorScreen.picked`).
- **No more stand-ins at lengths 4 and 5**: the ties the mod only had flat placeholders for are ours too, and two low
  ponytails on straight length 5 hair are two (the mod's own model has one). Its other finished ties stay.
- **They sway** as the mod's ponytails do, afros too; buns sit still. A comb's fringe on tied hair longer than 5 is the one
  made for 5 (`IhgLongTieMixin`: the mod has none for longer hair).
- `tools/gen_tied_hair.py` makes the 157 models, on `gen_long_hair.py`'s parts.
- Not done here: the comb's styles on loose hair and the fringes the mod has only stand-ins for.
- Built; not played. Drawn in every tie at length 8, and some at every length, by running the mod's own model code and
  `HairFit` on posed bodies (standing, walking, running, a fight stance). With two tails, an arm swung far back at a run can
  still pass through the tail on its side.
