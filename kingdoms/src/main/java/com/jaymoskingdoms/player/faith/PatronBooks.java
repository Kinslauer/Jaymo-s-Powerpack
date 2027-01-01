package com.jaymoskingdoms.player.faith;

import com.jaymoskingdoms.LoreBooks;
import com.jaymoskingdoms.oldage.People;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-12): "Patron books should no longer spawn player. They should spawn on NPCs as well. NPCs that are followers
 * of Patron. And you should find those Patron books out in the world as loot." A patron's books (its book of commandments,
 * {@link Commandments#book}, and now and then its lore book, {@code lore/patron_<key>}) are no longer handed to a player on
 * swearing, on a devout start or at a shrine. They are found:
 * <ul>
 * <li><b>On the faithful</b> ({@link #carried}): a villager or townsperson who holds a faith ({@link Faiths}) may carry their
 * patron's book in their pockets ({@link NpcPockets}): a priest or a devout one always, anyone else now and then. It is
 * decided once, the first time their pockets are rolled, and the book stays in their pocket through every new roll
 * ({@link #keeps}), so it can be picked from them, found when they're searched, or taken from their body.</li>
 * <li><b>In chests</b> ({@link #CHESTS}), by whose the place is: the village temple (the Truth), the smiths' chests (the
 * Anvil-Father), wrecks and sunken ruins (the Deep Mother), the deserts' and jungles' temples (the Crowned Sun), dungeons and
 * the deep dark (the Lantern Warden), mansions and smugglers' caches (the Ash Whisperer), the stronghold's library (anyone's),
 * and the old age's houses and tombs (the people's own patron, {@link People#patron}).</li>
 * </ul>
 */
public final class PatronBooks {
	// ---- tuning ----
	/** The chance a follower who is neither a priest nor devout carries their patron's book. */
	static final float FOLLOWER_BOOK = 0.15F;
	/** The chance one who carries a book of commandments carries the patron's lore book beside it. */
	static final float FOLLOWER_LORE = 0.25F;
	/** The share of patron books found in chests that are the lore book rather than the commandments. */
	static final float CHEST_LORE = 0.33F;
	/** The old age's chests: a house's chance, a tomb's. */
	static final float OLD_HOUSE = 0.10F, OLD_TOMB = 0.30F;
	/** On an NPC whose book has been decided (it's never decided twice). */
	static final String TAG = "jaymoskingdoms.patron_book";

	/** A chest's chance of a patron book, and whose it may be. */
	record Find(float chance, List<Patron> patrons) {
	}

	private static Find find(float chance, Patron... patrons) {
		return new Find(chance, List.of(patrons));
	}

	/** Loot tables by id: a table that isn't loaded (a structure from a mod that's missing) simply never rolls. */
	static final Map<String, Find> CHESTS = Map.ofEntries(
		// the villages: the temple keeps the Truth's; a home now and then the Hearthkeeper's or the Truth's; each trade its own patron's
		Map.entry("minecraft:chests/village/village_temple", find(0.40F, Patron.TRUTH)),
		Map.entry("minecraft:chests/village/village_plains_house", find(0.05F, Patron.TRUTH, Patron.HEARTHKEEPER)),
		Map.entry("minecraft:chests/village/village_taiga_house", find(0.05F, Patron.HEARTHKEEPER, Patron.GREEN_HUNTSMAN)),
		Map.entry("minecraft:chests/village/village_savanna_house", find(0.05F, Patron.TRUTH, Patron.CROWNED_SUN)),
		Map.entry("minecraft:chests/village/village_desert_house", find(0.05F, Patron.TRUTH, Patron.CROWNED_SUN)),
		Map.entry("minecraft:chests/village/village_snowy_house", find(0.05F, Patron.HEARTHKEEPER, Patron.LANTERN_WARDEN)),
		Map.entry("minecraft:chests/village/village_toolsmith", find(0.08F, Patron.ANVIL_FATHER)),
		Map.entry("minecraft:chests/village/village_weaponsmith", find(0.08F, Patron.ANVIL_FATHER)),
		Map.entry("minecraft:chests/village/village_armorer", find(0.08F, Patron.ANVIL_FATHER)),
		Map.entry("minecraft:chests/village/village_fletcher", find(0.08F, Patron.GREEN_HUNTSMAN)),
		Map.entry("minecraft:chests/village/village_butcher", find(0.08F, Patron.GREEN_HUNTSMAN)),
		Map.entry("minecraft:chests/village/village_fisher", find(0.08F, Patron.DEEP_MOTHER)),
		// the sea
		Map.entry("minecraft:chests/shipwreck_map", find(0.10F, Patron.DEEP_MOTHER)),
		Map.entry("minecraft:chests/shipwreck_supply", find(0.10F, Patron.DEEP_MOTHER)),
		Map.entry("minecraft:chests/shipwreck_treasure", find(0.12F, Patron.DEEP_MOTHER)),
		Map.entry("minecraft:chests/buried_treasure", find(0.12F, Patron.DEEP_MOTHER)),
		Map.entry("minecraft:chests/underwater_ruin_small", find(0.10F, Patron.DEEP_MOTHER)),
		Map.entry("minecraft:chests/underwater_ruin_big", find(0.15F, Patron.DEEP_MOTHER)),
		// under the ground
		Map.entry("minecraft:chests/abandoned_mineshaft", find(0.06F, Patron.ANVIL_FATHER, Patron.LANTERN_WARDEN)),
		Map.entry("minecraft:chests/simple_dungeon", find(0.08F, Patron.LANTERN_WARDEN)),
		Map.entry("minecraft:chests/ancient_city", find(0.10F, Patron.LANTERN_WARDEN)),
		Map.entry("minecraft:chests/stronghold_library", find(0.30F, Patron.values())),
		// the old temples and the great houses
		Map.entry("minecraft:chests/desert_pyramid", find(0.12F, Patron.CROWNED_SUN)),
		Map.entry("minecraft:chests/jungle_temple", find(0.12F, Patron.CROWNED_SUN)),
		Map.entry("minecraft:chests/igloo_chest", find(0.10F, Patron.HEARTHKEEPER)),
		Map.entry("minecraft:chests/woodland_mansion", find(0.15F, Patron.ASH_WHISPERER)),
		Map.entry("minecraft:chests/ruined_portal", find(0.06F, Patron.ASH_WHISPERER)),
		// Kingdoms' own places
		Map.entry("jaymoskingdoms:chests/catacomb_niche", find(0.10F, Patron.LANTERN_WARDEN)),
		Map.entry("jaymoskingdoms:chests/catacomb_ossuary", find(0.10F, Patron.LANTERN_WARDEN)),
		Map.entry("jaymoskingdoms:chests/catacomb_vault", find(0.20F, Patron.LANTERN_WARDEN)),
		Map.entry("jaymoskingdoms:chests/smugglers_cache", find(0.12F, Patron.ASH_WHISPERER)),
		Map.entry("jaymoskingdoms:chests/sunken_palace", find(0.15F, Patron.DEEP_MOTHER)),
		Map.entry("jaymoskingdoms:chests/vent_forge", find(0.12F, Patron.ANVIL_FATHER)),
		Map.entry("jaymoskingdoms:chests/hollow_oak", find(0.10F, Patron.GREEN_HUNTSMAN)),
		// the deep towns (The Ancient Towns, deeptowns/DeepTowns): the first delvers kept the Anvil-Father's books, and their dead the Warden's
		Map.entry("the_ancients:structures/deepslate_town/chests/library_chest", find(0.30F, Patron.ANVIL_FATHER, Patron.LANTERN_WARDEN)),
		Map.entry("the_ancients:structures/deepslate_town/chests/graveyard_chest", find(0.15F, Patron.LANTERN_WARDEN)),
		Map.entry("the_ancients:structures/deepslate_town/chests/treasure_chest", find(0.15F, Patron.ANVIL_FATHER)),
		Map.entry("the_ancients:structures/dripstone_town/chests/library_chest", find(0.25F, Patron.ANVIL_FATHER)),
		Map.entry("the_ancients:structures/dripstone_town/chests/treasure_chest", find(0.12F, Patron.ANVIL_FATHER)),
		Map.entry("the_ancients:structures/lush_town/chests/grave_chest", find(0.15F, Patron.LANTERN_WARDEN)),
		Map.entry("the_ancients:structures/lush_town/chests/treasure_chest", find(0.12F, Patron.ANVIL_FATHER, Patron.GREEN_HUNTSMAN)));
	/** The old age's chests ({@code chests/old_age/<people>_house} and {@code _tomb}). */
	static final String OLD_AGE = "jaymoskingdoms:chests/old_age/";

	private PatronBooks() {
	}

	public static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			ResourceKey<LootTable> key = table.unwrapKey().orElse(null);
			if (key == null) {
				return;
			}
			String id = key.identifier().toString();
			RandomSource random = context.getRandom();
			@Nullable Find find = CHESTS.get(id);
			if (find == null && id.startsWith(OLD_AGE)) {
				find = oldAge(id.substring(OLD_AGE.length()));
			}
			if (find == null || find.patrons.isEmpty() || random.nextFloat() >= find.chance) {
				return;
			}
			Patron p = find.patrons.get(random.nextInt(find.patrons.size()));
			ItemStack lore = random.nextFloat() < CHEST_LORE ? lore(p) : ItemStack.EMPTY;
			drops.add(lore.isEmpty() ? Commandments.book(p) : lore);
		});
	}

	/** An old-age chest's find: its people's patron, a house's chance or a tomb's; null for anything else there. */
	private static @Nullable Find oldAge(String path) {
		int cut = path.lastIndexOf('_');
		if (cut <= 0) {
			return null;
		}
		String what = path.substring(cut + 1), people = path.substring(0, cut);
		if (!what.equals("house") && !what.equals("tomb")) {
			return null;
		}
		for (People p : People.values()) {
			if (p.id.equals(people)) {
				return find(what.equals("tomb") ? OLD_TOMB : OLD_HOUSE, p.patron);
			}
		}
		return null;
	}

	/** {@code p}'s lore book (empty if its data book isn't loaded). */
	static ItemStack lore(Patron p) {
		return LoreBooks.book("patron_" + p.key);
	}

	// ---- on the faithful ---------------------------------------------------------------------------------------------------

	/**
	 * From {@link NpcPockets#fill}: the first time {@code mob}'s pockets are rolled, whether they carry their patron's book (a
	 * priest or a devout follower always, anyone else at {@link #FOLLOWER_BOOK}), added to {@code out} at {@code at}. Decided
	 * once, either way.
	 */
	public static void carried(Mob mob, List<ItemStack> out, int at, RandomSource random) {
		if (mob.entityTags().contains(TAG) || !Faiths.holds(mob)) {
			return;
		}
		Patron p = Faiths.of(mob);
		mob.addTag(TAG);
		if (p == null || !CastOut.devout(mob) && random.nextFloat() >= FOLLOWER_BOOK) {
			return;
		}
		int i = Math.min(at, out.size());
		out.add(i, Commandments.book(p));
		if (random.nextFloat() < FOLLOWER_LORE) {
			ItemStack lore = lore(p);
			if (!lore.isEmpty()) {
				out.add(i + 1, lore);
			}
		}
	}

	/** A patron's book in a pocket stays there through a new roll ({@link NpcPockets#keeps}). */
	public static boolean keeps(ItemStack stack) {
		return Commandments.patronOf(stack) != null || LoreBooks.idOf(stack).startsWith("jaymoskingdoms:patron_");
	}
}
