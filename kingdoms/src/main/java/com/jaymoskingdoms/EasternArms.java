package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.RaidingAxes;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ToolMaterial;

/**
 * theblackchimera's arms from Epic Knights that the Java mod hasn't got: the eastern blades and poles, and the arming sword,
 * bardiche and scythe, each in the seven materials he made; his bo staves, the noble arming sword, the yumi and the Saracen
 * bow; and the makings (katana blades, armour patterns, straw, lacquered plate, mountain pattern rows). They fight as plain
 * vanilla items: the pack's own fighting sorts them by name.
 * <p>
 * Iron, gold and steel are hammered on Jaymo's Powers' smithing anvil (its {@code HeraldryForging} finds them by these ids),
 * the blossom blades in folded steel. Wood and stone are made at the bench. A steel arm takes netherite at a smithing table.
 * The diamond ones, like all diamond gear, are never made or found. Art, names, tags and recipes: tools/chimera_eastern.py.
 */
public final class EasternArms {
	/** An arm: its id after the material's, its damage and speed over the material's, and whether it is an axe. */
	private record Arm(String id, float damage, float speed, boolean axe) {
		private Arm(String id, float damage, float speed) {
			this(id, damage, speed, false);
		}
	}

	private record Tier(String prefix, ToolMaterial material) {
	}

	private static final List<Arm> ARMS = List.of(
		new Arm("katana", 3.0F, -2.3F), new Arm("tachi", 3.5F, -2.5F), new Arm("odachi", 5.0F, -2.9F),
		new Arm("wakizashi", 1.5F, -1.8F), new Arm("ninjato", 2.5F, -2.1F), new Arm("naginata", 4.5F, -3.0F),
		new Arm("yari", 3.5F, -2.8F), new Arm("jian", 2.5F, -2.2F), new Arm("dao", 3.0F, -2.4F), new Arm("dadao", 5.0F, -2.9F),
		new Arm("sai", 1.0F, -1.6F), new Arm("scimitar", 3.0F, -2.3F), new Arm("arming_sword", 3.0F, -2.4F),
		new Arm("bardiche", 7.0F, -3.2F, true), new Arm("scythe", 5.0F, -3.0F));
	private static final List<Tier> TIERS = List.of(new Tier("wooden", ToolMaterial.WOOD), new Tier("stone", ToolMaterial.STONE),
		new Tier("iron", ToolMaterial.IRON), new Tier("golden", ToolMaterial.GOLD), new Tier("steel", RaidingAxes.STEEL),
		new Tier("diamond", ToolMaterial.DIAMOND), new Tier("netherite", ToolMaterial.NETHERITE));
	private static final float STAFF_DAMAGE = 2.0F, STAFF_SPEED = -2.0F;
	private static final int YUMI_DURABILITY = 465, SARACEN_BOW_DURABILITY = 420;
	private static final String[] MAKINGS = {"black_dragon_armour_pattern", "black_eagle_armour_pattern", "black_cross_armour_pattern",
		"bundle_of_straw", "lacquered_iron_plate", "mountain_pattern_rows"};

	private EasternArms() {
	}

	static void register() {
		List<Item> arms = new ArrayList<>(), makings = new ArrayList<>();
		for (Arm arm : ARMS) {
			for (Tier tier : TIERS) {
				arms.add(item(tier.prefix() + "_" + arm.id(), Item::new, p -> {
					Item.Properties made = arm.axe() ? p.axe(tier.material(), arm.damage(), arm.speed()) : p.sword(tier.material(), arm.damage(), arm.speed());
					return tier.material() == ToolMaterial.NETHERITE ? made.fireResistant() : made;
				}));
			}
		}
		arms.add(item("noble_arming_sword", Item::new, p -> p.sword(ToolMaterial.IRON, 3.0F, -2.4F)));
		arms.add(item("bo_staff", Item::new, p -> p.sword(ToolMaterial.WOOD, STAFF_DAMAGE, STAFF_SPEED)));
		arms.add(item("iron_bo_staff", Item::new, p -> p.sword(ToolMaterial.IRON, STAFF_DAMAGE, STAFF_SPEED)));
		arms.add(item("yumi", BowItem::new, p -> p.durability(YUMI_DURABILITY).enchantable(1)));
		arms.add(item("saracen_bow", BowItem::new, p -> p.durability(SARACEN_BOW_DURABILITY).enchantable(1)));
		for (Tier tier : TIERS) {
			if (tier.material() != ToolMaterial.NETHERITE) {
				makings.add(item(tier.prefix() + "_katana_blade", Item::new, UnaryOperator.identity()));
			}
		}
		for (String making : MAKINGS) {
			makings.add(item(making, Item::new, UnaryOperator.identity()));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> addAfter(Items.NETHERITE_SWORD, arms, output::insertAfter));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> makings.forEach(output::accept));
	}

	/** One of his arms by its id ({@code iron_katana}, {@code yumi}), or empty where there is none by that name. */
	static ItemStack stack(String name) {
		return BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id(name)).map(ItemStack::new).orElse(ItemStack.EMPTY);
	}

	/** One of his arms by its id, as an item alone, or {@code otherwise}. */
	static Item item(String name, Item otherwise) {
		return BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id(name)).orElse(otherwise);
	}

	private static void addAfter(Item first, List<Item> items, java.util.function.BiConsumer<Item, Item> insert) {
		Item after = first;
		for (Item item : items) {
			insert.accept(after, item);
			after = item;
		}
	}

	private static Item item(String name, Function<Item.Properties, Item> make, UnaryOperator<Item.Properties> properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(properties.apply(new Item.Properties().setId(key))));
	}
}
