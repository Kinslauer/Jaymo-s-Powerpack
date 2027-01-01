package com.jaymoskingdoms.deeptowns;

import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.gear.Relics;
import com.jaymoskingdoms.Spoils;
import com.jaymoskingdoms.oldage.OldAge;
import com.jaymoskingdoms.oldage.People;
import java.util.List;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * (Andy's pick t5, 2026-12-16) The deep towns' chests and pots ({@link DeepTowns}: The Ancient Towns' loot tables, under
 * {@value DeepTowns#NAMESPACE}) through our rules, without touching its files:
 * <ul>
 * <li>No enchanted golden apples: each is a plain golden apple.</li>
 * <li>No Mending (the pack has none in combat, and none to find): it comes off every book and piece of gear; a book left
 * with nothing on it is a plain book.</li>
 * <li>The emeralds stay: they were the old age's money, as in the old cities.</li>
 * <li>Our finds beside theirs: now and then an old relic ({@link Relics#found}, or the Anvil folk's forge token), the
 * Anvil folk's arms (Jaymo's Powers' {@code anvil_fathers_hammer}), a pattern scroll of a delver's shape, likelier in a
 * treasure, vault or armourer's chest. Patron books are rolled by {@code PatronBooks} (the Anvil-Father's and the
 * Lantern Warden's).</li>
 * </ul>
 * Diamond gear is swapped for its steel kin in every chest by Jaymo's Powers ({@code NoDiamondGear}).
 */
public final class DeepTownLoot {
	// ---- tuning ----
	/** The chance of each in a plain chest or barrel, and in a rich one (treasure, vault, armourer's, smith's, tomb or grave). */
	static final float RELIC = 0.03F, RICH_RELIC = 0.15F;
	static final float ARMS = 0.02F, RICH_ARMS = 0.10F;
	static final float PATTERN = 0.04F, RICH_PATTERN = 0.20F;
	/** The share of relics that are the Anvil folk's own (their forge token), not one of the realms'. */
	static final float OWN_RELIC = 0.5F;
	/** The pattern scrolls' shapes: a delver's tools and arms. */
	static final List<String> SHAPES = List.of("weapon/prospector_pick_head", "weapon/spear_tip", "weapon/tongs_jaws", "weapon/kitchen_knife_blade");
	/** The words in a chest's table path that make it a rich one. */
	static final List<String> RICH = List.of("treasure", "vault", "armorer", "smith", "grave", "dungeon", "wither_basement");

	private DeepTownLoot() {
	}

	static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			ResourceKey<LootTable> key = table.unwrapKey().orElse(null);
			if (key == null || !key.identifier().getNamespace().equals(DeepTowns.NAMESPACE)) {
				return;
			}
			// our rules on what they hold
			drops.replaceAll(DeepTownLoot::ours);
			drops.removeIf(ItemStack::isEmpty);
			String path = key.identifier().getPath();
			if (!path.contains("/chests/")) {
				return;
			}
			boolean rich = RICH.stream().anyMatch(path::contains);
			RandomSource random = context.getRandom();
			if (random.nextFloat() < (rich ? RICH_RELIC : RELIC)) {
				ItemStack relic = random.nextFloat() < OWN_RELIC ? new ItemStack(OldAge.relic(People.ANVIL)) : Relics.found(context.getLevel(), random);
				if (!relic.isEmpty() && !relic.is(Items.AIR)) {
					drops.add(relic);
				}
			}
			if (random.nextFloat() < (rich ? RICH_ARMS : ARMS)) {
				ItemStack arms = Spoils.powers(People.ANVIL.arms());
				if (!arms.isEmpty()) {
					drops.add(arms);
				}
			}
			if (random.nextFloat() < (rich ? RICH_PATTERN : PATTERN)) {
				ItemStack pattern = PowersCompat.blueprint(SHAPES.get(random.nextInt(SHAPES.size())));
				if (!pattern.isEmpty()) {
					drops.add(pattern);
				}
			}
		});
	}

	/** {@code stack} as our rules have it: an enchanted golden apple plain, Mending taken off (a bare book left a book). */
	static ItemStack ours(ItemStack stack) {
		if (stack.is(Items.ENCHANTED_GOLDEN_APPLE)) {
			return new ItemStack(Items.GOLDEN_APPLE, stack.getCount());
		}
		ItemEnchantments on = EnchantmentHelper.getEnchantmentsForCrafting(stack);
		if (on.keySet().stream().noneMatch(h -> h.is(Enchantments.MENDING))) {
			return stack;
		}
		EnchantmentHelper.updateEnchantments(stack, e -> e.removeIf(h -> h.is(Enchantments.MENDING)));
		if (stack.is(Items.ENCHANTED_BOOK) && EnchantmentHelper.getEnchantmentsForCrafting(stack).isEmpty()) {
			return new ItemStack(Items.BOOK, stack.getCount());
		}
		return stack;
	}
}
