package com.jaymoskingdoms.storm;

import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import org.jspecify.annotations.Nullable;

/**
 * Where the storm's found things are found: the Stormborn Tomb's chests and the Storm Titan
 * ({@code loot_table/chests/stormborn_tomb_*}, {@code loot_table/entities/storm_titan}). Added in code rather than in the
 * tables, as the things exist only with Spell Engine and a table naming a missing item would fail whole.
 * <ul>
 * <li><b>The Stormbringer Staff</b>, one a world: the first of the Tomb's deepest room (its boss chest) or the Storm Titan
 * to be looted gives it, and the world remembers ({@link #GIVEN}, on the overworld, saved).</li>
 * <li><b>The Stormbringer's crystals and upgrade template</b>, for the Fulgurite and Stormweave robes: the Tomb's upper and
 * end chests now and then, its boss chest and the Titan always (the template, and a crystal of either kind).</li>
 * <li><b>Jewellery and relics</b>: rings and amulets in the higher chests, the boss chest and the Titan; the relics by
 * tier, the Static Lodestone (1) low, the Storm Orb (2) higher, the Caged Ball Lightning (3) in the end and boss chests
 * and from the Titan.</li>
 * <li><b>Energize books</b> (Spell Power's lightning and healing spell power enchantment, which goes on the robes): read one to learn
 * it for the enchanting table.</li>
 * </ul>
 */
public final class StormLoot {
	/** On the overworld: the Stormbringer Staff has been given. Saved. */
	static final AttachmentType<Boolean> GIVEN = AttachmentRegistry.create(StormSpells.id("stormbringer_given"),
		builder -> builder.persistent(Codec.BOOL));
	static final ResourceKey<Enchantment> ENERGIZE = ResourceKey.create(Registries.ENCHANTMENT,
		net.minecraft.resources.Identifier.fromNamespaceAndPath("spell_power", "energize"));
	static final String TOMB = "chests/stormborn_tomb_", TITAN = "entities/storm_titan";

	private StormLoot() {
	}

	static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			String path = table.unwrapKey().filter(key -> key.identifier().getNamespace().equals(com.jaymoskingdoms.JaymosKingdoms.MOD_ID))
				.map(key -> key.identifier().getPath()).orElse("");
			if (path.startsWith(TOMB) || path.equals(TITAN)) {
				add(context.getLevel(), context.getRandom(), path, drops);
			}
		});
	}

	private static void add(ServerLevel level, RandomSource random, String path, List<ItemStack> drops) {
		switch (path) {
			case TOMB + "low_chest_loot" -> {
				chance(random, drops, 0.05F, StormJewels.relics(1));
			}
			case TOMB + "mid_chest_loot" -> {
				chance(random, drops, 0.06F, random.nextBoolean() ? StormJewels.relics(1) : StormJewels.relics(2));
				book(level, random, drops, 0.05F, 1);
			}
			case TOMB + "high_chest_loot" -> {
				crystal(random, drops, 0.1F);
				chance(random, drops, 0.08F, template());
				chance(random, drops, 0.05F, StormJewels.jewels());
				chance(random, drops, 0.06F, StormJewels.relics(2));
				book(level, random, drops, 0.08F, 2);
			}
			case TOMB + "end_chest_loot" -> {
				crystal(random, drops, 0.15F);
				chance(random, drops, 0.1F, template());
				chance(random, drops, 0.08F, StormJewels.jewels());
				chance(random, drops, 0.08F, random.nextBoolean() ? StormJewels.relics(2) : StormJewels.relics(3));
				book(level, random, drops, 0.1F, 3);
			}
			case TOMB + "boss_loot", TITAN -> {
				stormbringer(level, drops);
				crystal(random, drops, 1.0F);
				chance(random, drops, 1.0F, template());
				chance(random, drops, path.equals(TITAN) ? 0.3F : 0.25F, StormJewels.jewels());
				chance(random, drops, path.equals(TITAN) ? 0.2F : 0.15F, StormJewels.relics(3));
				book(level, random, drops, 0.5F, 3);
			}
			default -> {
			}
		}
	}

	/** The Stormbringer Staff, if no one in this world has had it yet. */
	private static void stormbringer(ServerLevel level, List<ItemStack> drops) {
		Item staff = StormGear.staff(StormGear.STORMBRINGER);
		ServerLevel overworld = level.getServer().overworld();
		if (staff == null || Boolean.TRUE.equals(overworld.getAttached(GIVEN))) {
			return;
		}
		overworld.setAttached(GIVEN, true);
		drops.add(new ItemStack(staff));
	}

	/** Now and then one of the two crystals. */
	private static void crystal(RandomSource random, List<ItemStack> drops, float chance) {
		Item crystal = random.nextBoolean() ? StormGear.LOST_CRYSTAL : StormGear.FORGOTTEN_CRYSTAL;
		if (crystal != null && random.nextFloat() < chance) {
			drops.add(new ItemStack(crystal));
		}
	}

	private static List<Item> template() {
		return StormGear.TEMPLATE == null ? List.of() : List.of(StormGear.TEMPLATE);
	}

	/** With {@code chance}, one of {@code items}. */
	private static void chance(RandomSource random, List<ItemStack> drops, float chance, List<Item> items) {
		if (!items.isEmpty() && random.nextFloat() < chance) {
			drops.add(new ItemStack(items.get(random.nextInt(items.size()))));
		}
	}

	/** With {@code chance}, a book of Energize, level 1 to {@code max} (none without Spell Power). */
	private static void book(ServerLevel level, RandomSource random, List<ItemStack> drops, float chance, int max) {
		if (random.nextFloat() >= chance) {
			return;
		}
		Holder<Enchantment> energize = energize(level);
		if (energize != null) {
			drops.add(EnchantmentHelper.createBook(new EnchantmentInstance(energize, 1 + random.nextInt(Math.min(max, energize.value().getMaxLevel())))));
		}
	}

	private static @Nullable Holder<Enchantment> energize(ServerLevel level) {
		return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(ENERGIZE).map(h -> (Holder<Enchantment>)h).orElse(null);
	}
}
