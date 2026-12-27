/**
 * A data pack supplies one rule per {@code data/<namespace>/breeding/<name>.json}.
 * The first matching resource ID in sorted order wins. Both {@code entity} and entries in
 * {@code food} accept IDs or tags prefixed with #. Members of a shared entity tag can crossbreed, unless {@code same_kind} is set.
 * The first fed parent supplies the offspring type. Reloading cancels pending pairs.
 *
 * <pre>
 * {
 *   "entity": "minecraft:tropical_fish",
 *   "food": ["minecraft:kelp", "#jaymospowers:fish_food/worm"],
 *   "cooldown_ticks": 6000,
 *   "love_ticks": 600,
 *   "in_water": true,
 *   "same_kind": false,
 *   "offspring_count": {"min": 1, "max": 2},
 *   "traits": [
 *     {"handler": "jaymospowers:scale_baby"},
 *     {"handler": "jaymospowers:tropical_fish", "inherit": "mix",
 *      "mutation_chance": 0.05, "mutation_table": ["pink", "lime"],
 *      "hybrids": {"red+blue": "purple"}}
 *   ]
 * }
 * </pre>
 *
 * Only entity and food are required. Defaults are 6000 ticks of cooldown, 600 ticks of love,
 * no water requirement, one offspring (range 1 through 16) and no traits. Scale baby uses vanilla
 * ages where available and the pack's growing young otherwise. Shark pup starts a shark small, to grow by its weight. Tropical inheritance chooses each
 * trait independently in mix mode, or copies first or second. Each trait rolls for mutation
 * independently (default zero). Colour mutations try an unordered hybrid, then a random table
 * entry, then vanilla dye mixing with a random shift when the dyes have no new mix.
 * Register other handlers through {@link com.jaymospowers.breeding.Breeding#registerTrait}.
 */
package com.jaymospowers.breeding;
