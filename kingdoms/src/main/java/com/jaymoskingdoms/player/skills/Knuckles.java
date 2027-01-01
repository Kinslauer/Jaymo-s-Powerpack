package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ToolMaterial;

/**
 * Fighting knuckles (RPG classes patch 4, F8; Andy, 2026-12-02: the Forcemaster "should extend out of monk"): a bar gripped in the
 * fist with a ridge over the knuckles, wood to netherite, swung with Better Combat's fist moves. In their own tag
 * ({@link #KNUCKLES}), the fist family's ({@code form_fists}) and the Monk's class tag.
 * <ul>
 * <li>They count as bare hands for the Monk ({@link Monks#fists}): the Monk's fist harm and speed, the stun, the Flurry, Deflect and
 * the Way of Force all take them. Catch an Arrow doesn't ({@link Monks#openHands}): the hand is shut on the bar.</li>
 * <li>Wood and stone ones are made in the crafting grid (data recipes). Iron and steel ones only come off Jaymo's Tinkering's
 * Smithing Anvil (Andy's rule: iron is never a grid recipe), one more of its forging lists ({@code Forging.PROVIDERS}, reached by
 * reflection as {@link RaidingAxes} reaches it, so Kingdoms runs without Powers). Netherite ones are steel ones upgraded at a
 * smithing table, as the pack's steel plate is. No gold or diamond: the pack has no diamond gear, and steel stands in for it.</li>
 * </ul>
 * Their pictures and the shapes they have on the fist come from {@code tools/rpg_art/force.py}.
 */
public final class Knuckles {
	/** Steel: between iron and the diamond it stands in for. */
	static final ToolMaterial STEEL = new ToolMaterial(BlockTags.INCORRECT_FOR_IRON_TOOL, 600, 6.0F, 2.5F, 14,
		TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "ingots/steel")));
	/** A knuckle's harm (added to the material's and a bare hand's 1) and its speed (4 is a bare hand's): a little slower than a bare fist. */
	static final float DAMAGE = 1.0F, SPEED = -0.6F;
	/** The anvil: the iron or steel ingots a pair takes. */
	static final int INGOTS = 2;

	/** Every fighting knuckle. */
	public static final TagKey<Item> KNUCKLES = TagKey.create(Registries.ITEM, JaymosKingdoms.id("knuckles"));

	public static Item WOODEN, STONE, IRON, STEEL_KNUCKLES, NETHERITE;

	private Knuckles() {
	}

	public static void register() {
		WOODEN = item("wooden_knuckles", new Item.Properties().sword(ToolMaterial.WOOD, DAMAGE, SPEED));
		STONE = item("stone_knuckles", new Item.Properties().sword(ToolMaterial.STONE, DAMAGE, SPEED));
		IRON = item("iron_knuckles", new Item.Properties().sword(ToolMaterial.IRON, DAMAGE, SPEED));
		STEEL_KNUCKLES = item("steel_knuckles", new Item.Properties().sword(STEEL, DAMAGE, SPEED));
		NETHERITE = item("netherite_knuckles", new Item.Properties().sword(ToolMaterial.NETHERITE, DAMAGE, SPEED).fireResistant());
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.NETHERITE_SWORD;
			for (Item knuckles : List.of(WOODEN, STONE, IRON, STEEL_KNUCKLES, NETHERITE)) {
				output.insertAfter(after, knuckles);
				after = knuckles;
			}
		});
		forging();
	}

	private static Item item(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	// ---- the Smithing Anvil (Jaymo's Tinkering, by reflection) -------------------------------------------------------------

	/** The iron and steel knuckles onto the anvil's forging lists. */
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
					// (the metal is the id's last part, so the blueprint's shape is "fist/fighting_knuckles": Blueprints.shape)
					out.add(make.newInstance("fist/fighting_knuckles/iron", new ItemStack(IRON), iron, INGOTS, hits));
					out.add(make.newInstance("fist/fighting_knuckles/steel", new ItemStack(STEEL_KNUCKLES), steel, INGOTS, hits));
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("Knuckles: couldn't make the anvil's knuckles", e);
				}
				return out;
			};
			((List<Object>) forging.getField("PROVIDERS").get(null)).add(provider);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Knuckles: couldn't reach Jaymo's Tinkering's forging lists; the iron and steel knuckles can't be forged", e);
		}
	}
}
