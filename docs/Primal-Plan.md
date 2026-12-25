# Primal plan (eagles, deer and other animals)

Source: Primal 1.1.6 (NeoForge 1.21.1), MIT: code, models, sounds and art may be ported with the notice
(`licenses/primal/`). Nothing of it is repainted.

Pick page: https://claude.ai/artifact/TQjQXChsidYUM1zsSe8FZs (Andy saved all 26 rows, 2026-12-23).

## Andy's answers (2026-12-23)

- Eagles: no new eagle; the behaviours go on the two we have (Cube Animals' eagle, Alex's Mobs' bald eagle). The harpy
  and Philippine eagles he also picked are the one exception ("Bring in just those two").
- Deer: Primal's four, as breeds in their own lands, by our shy deer's rules; "they should be indentifiable as different
  breeds in game".
- All shy deer watch you at 10 blocks and run at 6. An apple by hand wins one over; one punch loses it.
- Eagles lift anything small enough, a shrunken player too. Wild ones go for people only near the nest, over an egg or
  when hit. Tamed only as a chick, with raw chicken. Nests are rare: about one on a mountain, 1 to 3 birds.
- Harpy in jungles, Philippine in bamboo jungle, Cube's golden eagle on peaks and savanna, Alex's bald eagle on cold
  peaks and by lakes.

## Patches

1. **The deer**: `de_leap`, `de_antler`, `de_shed`, `de_hear`, `de_graze`, `de_use`, the four breeds, trust and the 10 and
   6 block rule. `primal/`, `ShyDeer`, `WildYear`.
2. **Harpy and Philippine eagles**, with the eagle's ways written so any eagle can have them: `ea_snatch`, `ea_swoop`,
   `ea_nest`, `ea_rob`, `ea_warn`, `ea_rest`.
3. **The two eagles we have** get the same ways, and `ea_tame`, `ea_farm`.
4. **Bears, lions, snakes, sharks, walrus**: `ot_honey`, `ot_worn`, `ot_pride`, `ot_maul`, `ot_music`, `ot_chest`,
   `ot_eggs`, `ot_shark`, `ot_conduit`, `ot_walrus`, on the animals we have.
5. **`po_casso`** (cassowary) and **`po_snake`** (Primal's snake). New: `Cassowary`, `CassowaryGrounds`,
   `OddFruits`; `LogSnake` ("Log Snake", as Naturalist has a Snake), `HollowLog`, `HollowTrees`, `NeckSnake`.

Left out of patch 5: young born inside a log, the petrified fruit's sixteen facings (it has four), the flakes a shedding
snake drops as it goes, and the rare "weird apple" among the cassowary's seeds.
