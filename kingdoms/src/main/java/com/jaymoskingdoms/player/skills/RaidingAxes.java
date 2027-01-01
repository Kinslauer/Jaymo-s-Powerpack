package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.fight.combat.CombatArts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

/**
 * The raiding axes (RPG classes patch 3, B8; Andy, 2026-12-02: "I intended for brute to be a berserker type, dual wielding axes
 * too"): light one-handed axes made to be swung two at a time (the Brute's Twin Axes, {@link Berserker}), in the axe family's tags
 * ({@code form_axes}, {@code minecraft:axes}) and the Brute's class tag.
 * <ul>
 * <li>Flint and stone ones are made in the crafting grid (data recipes).</li>
 * <li>Iron and steel ones only come off Jaymo's Tinkering's Smithing Anvil (Andy's rule: iron tools are never grid recipes), as the
 * Knight Armor weapons and the Frontier sets are forged there: one more of its forging lists ({@code Forging.PROVIDERS}, reached by
 * reflection as {@link EarlyGuns} reaches its checks, so Kingdoms runs without Powers). Blueprints, grades and the maker's mark
 * apply as to any forging. A Tinkers tool-station axe of their own would need a new tool kind in Powers; the anvil is the pack's
 * other Tinkers route for a whole weapon.</li>
 * <li>Three named axes are found only now and then in rare chests ({@link #UNIQUES}, loot added as {@link WornRelics} adds its finds):
 * the Ravenmaw (its blows may open a bleeding wound), the Hearthsplitter (a Brute's Rage builds half again as fast with it in either
 * hand) and the Icewake (its blows may slow).</li>
 * </ul>
 * Their pictures, in the style of the Armory's war axes, come from {@code tools/rpg_art/berserker.py}.
 */
public final class RaidingAxes {
	/** Flint's edge: a little sharper than stone, more brittle. Steel's: between iron and the diamond it stands in for. The named axes': steel's, kept keener. */
	static final ToolMaterial FLINT = new ToolMaterial(BlockTags.INCORRECT_FOR_STONE_TOOL, 110, 3.5F, 1.0F, 5, tag("flint_repairs"));
	public static final ToolMaterial STEEL = new ToolMaterial(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1000, 7.0F, 2.5F, 12,
		TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "ingots/steel")));
	static final ToolMaterial NAMED = new ToolMaterial(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1300, 7.0F, 3.0F, 15,
		TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "ingots/steel")));
	/** A raiding axe's attack (added to the material's) and speed: a light axe, quicker than a felling one. */
	static final float AXE_DAMAGE = 4.0F, AXE_SPEED = -2.6F, NAMED_DAMAGE = 4.5F, NAMED_SPEED = -2.5F;
	/** The anvil: the iron or steel ingots a raiding axe takes. */
	static final int INGOTS = 3;
	/** The named axes' chance in each of their chests. */
	static final float RAVENMAW_CHANCE = 0.05F, HEARTHSPLITTER_CHANCE = 0.06F, ICEWAKE_CHANCE = 0.06F;
	/** The Ravenmaw: the chance a blow opens a wound, and its bleed (seconds). The Icewake: the chance a blow slows, and for how long (ticks). */
	static final float RAVENMAW_BLEED_CHANCE = 0.3F, ICEWAKE_SLOW_CHANCE = 0.35F;
	static final int RAVENMAW_BLEED = 4, ICEWAKE_SLOW = 40;
	/** The Hearthsplitter: how many times as fast a Brute's Rage builds with it in hand. */
	static final float HEARTHSPLITTER_FILL = 1.5F;

	public static Item FLINT_AXE, STONE_AXE, IRON_AXE, STEEL_AXE, RAVENMAW, HEARTHSPLITTER, ICEWAKE;

	private RaidingAxes() {
	}

	private static TagKey<Item> tag(String name) {
		return TagKey.create(Registries.ITEM, JaymosKingdoms.id(name));
	}

	public static void register() {
		FLINT_AXE = item("flint_raiding_axe", new Item.Properties().axe(FLINT, AXE_DAMAGE, AXE_SPEED));
		STONE_AXE = item("stone_raiding_axe", new Item.Properties().axe(ToolMaterial.STONE, AXE_DAMAGE, AXE_SPEED));
		IRON_AXE = item("iron_raiding_axe", new Item.Properties().axe(ToolMaterial.IRON, AXE_DAMAGE, AXE_SPEED));
		STEEL_AXE = item("steel_raiding_axe", new Item.Properties().axe(STEEL, AXE_DAMAGE, AXE_SPEED));
		RAVENMAW = item("ravenmaw", new Item.Properties().axe(NAMED, NAMED_DAMAGE, NAMED_SPEED).rarity(Rarity.EPIC));
		HEARTHSPLITTER = item("hearthsplitter", new Item.Properties().axe(NAMED, NAMED_DAMAGE, NAMED_SPEED).rarity(Rarity.EPIC));
		ICEWAKE = item("icewake", new Item.Properties().axe(NAMED, NAMED_DAMAGE, NAMED_SPEED).rarity(Rarity.EPIC));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.IRON_AXE;
			for (Item axe : List.of(FLINT_AXE, STONE_AXE, IRON_AXE, STEEL_AXE, RAVENMAW, HEARTHSPLITTER, ICEWAKE)) {
				output.insertAfter(after, axe);
				after = axe;
			}
		});
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			if (table.value().getParamSet() != LootContextParamSets.CHEST) {
				return;
			}
			ResourceKey<LootTable> key = table.unwrapKey().orElse(null);
			if (key == null) {
				return;
			}
			for (Map.Entry<Item, List<ResourceKey<LootTable>>> e : uniques().entrySet()) {
				if (e.getValue().contains(key) && context.getRandom().nextFloat() < chance(e.getKey())) {
					drops.add(new ItemStack(e.getKey()));
				}
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (taken > 0.0F && victim.isAlive() && source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player
				&& player != victim) {
				struck(player, victim);
			}
		});
		forging();
	}

	private static Item item(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	/** Where each named axe may lie: the raiders' buried plunder and wrecks, the raiders' own holds, the far cold. */
	private static Map<Item, List<ResourceKey<LootTable>>> uniques() {
		return Map.of(RAVENMAW, List.of(BuiltInLootTables.BURIED_TREASURE, BuiltInLootTables.SHIPWRECK_TREASURE),
			HEARTHSPLITTER, List.of(BuiltInLootTables.PILLAGER_OUTPOST, BuiltInLootTables.WOODLAND_MANSION),
			ICEWAKE, List.of(BuiltInLootTables.IGLOO_CHEST, BuiltInLootTables.ANCIENT_CITY));
	}

	private static float chance(Item unique) {
		return unique == RAVENMAW ? RAVENMAW_CHANCE : unique == HEARTHSPLITTER ? HEARTHSPLITTER_CHANCE : ICEWAKE_CHANCE;
	}

	/** A named axe's blow landed: the Ravenmaw may open a wound, the Icewake may slow. */
	private static void struck(ServerPlayer player, LivingEntity victim) {
		ItemStack held = player.getMainHandItem();
		if (held.is(RAVENMAW) && player.getRandom().nextFloat() < RAVENMAW_BLEED_CHANCE) {
			CombatArts.bleed(player.level(), player, victim, RAVENMAW_BLEED);
		} else if (held.is(ICEWAKE) && player.getRandom().nextFloat() < ICEWAKE_SLOW_CHANCE) {
			victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ICEWAKE_SLOW, 1), player);
			player.level().sendParticles(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE, victim.getX(), victim.getY(0.6), victim.getZ(), 10,
				0.3, 0.3, 0.3, 0.02);
		}
	}

	/** The Hearthsplitter: how many times as fast {@code brute}'s Rage builds ({@link Fury#fillRate}). */
	static float rageFill(LivingEntity brute) {
		return HEARTHSPLITTER != null && (brute.getMainHandItem().is(HEARTHSPLITTER) || brute.getOffhandItem().is(HEARTHSPLITTER))
			? HEARTHSPLITTER_FILL : 1.0F;
	}

	// ---- the Smithing Anvil (Jaymo's Tinkering, by reflection) -------------------------------------------------------------

	/** The iron and steel raiding axes onto the anvil's forging lists. */
	@SuppressWarnings("unchecked")
	private static void forging() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> forging = Class.forName("com.jaymospowers.tinkering.smithing.Forging");
			Class<?> option = Class.forName("com.jaymospowers.tinkering.smithing.Forging$Option");
			Class<? extends Enum> molten = (Class<? extends Enum>) Class.forName("com.jaymospowers.tinkering.smeltery.Molten");
			var make = option.getConstructor(String.class, ItemStack.class, molten, int.class, int.class);
			int hits = (int) forging.getMethod("hitsFor", int.class).invoke(null, INGOTS);
			Object iron = Enum.valueOf(molten, "IRON"), steel = Enum.valueOf(molten, "STEEL");
			Supplier<List<Object>> provider = () -> {
				List<Object> out = new ArrayList<>();
				try {
					// (the metal is the id's last part, so the blueprint's shape is "raiding/raiding_axe": Blueprints.shape)
					out.add(make.newInstance("raiding/raiding_axe/iron", new ItemStack(IRON_AXE), iron, INGOTS, hits));
					out.add(make.newInstance("raiding/raiding_axe/steel", new ItemStack(STEEL_AXE), steel, INGOTS, hits));
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("RaidingAxes: couldn't make the anvil's raiding axes", e);
				}
				return out;
			};
			((List<Object>) forging.getField("PROVIDERS").get(null)).add(provider);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("RaidingAxes: couldn't reach Jaymo's Tinkering's forging lists; the iron and steel raiding axes can't be forged", e);
		}
	}
}
