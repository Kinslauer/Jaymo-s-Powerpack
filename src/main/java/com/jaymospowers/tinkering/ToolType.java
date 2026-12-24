package com.jaymospowers.tinkering;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.ArmorType;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolMaterialHook;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.tools.TinkerTools;

/**
 * A tinkers' tool, by the name our code and Jaymo's Kingdoms' know it by. All are Tinkers' own (Jaymo's Tinkering) but
 * the pike and the box crossbow, which are ours; their parts, numbers and traits are in each one's tool definition
 * ({@code data/<namespace>/tinkering/tool_definitions}).
 */
public enum ToolType {
	PICKAXE("pickaxe", TinkerTools.pickaxe),
	HAND_AXE("hand_axe", TinkerTools.handAxe),
	MATTOCK("mattock", TinkerTools.mattock),
	SWORD("sword", TinkerTools.sword),
	SLEDGE_HAMMER("sledge_hammer", TinkerTools.sledgeHammer),
	CLEAVER("cleaver", TinkerTools.cleaver),
	DAGGER("dagger", TinkerTools.dagger),
	KAMA("kama", TinkerTools.kama),
	SCYTHE("scythe", TinkerTools.scythe),
	BROAD_AXE("broad_axe", TinkerTools.broadAxe),
	EXCAVATOR("excavator", TinkerTools.excavator),
	VEIN_HAMMER("vein_hammer", TinkerTools.veinHammer),
	PICKADZE("pickadze", TinkerTools.pickadze),
	WAR_PICK("war_pick", TinkerTools.warPick),
	MINOTAUR_AXE("minotaur_axe", () -> TinkerTools.minotaurAxe.get()),
	BATTLESIGN("battlesign", TinkerTools.battlesign),
	/** (Mythos p3) A blade on two tough handles, held long: set against a charge it impales what runs onto it ({@link PikeBrace}). */
	PIKE("pike", () -> PikeBrace.PIKE),
	LONGBOW("longbow", TinkerTools.longbow),
	CROSSBOW("crossbow", TinkerTools.crossbow),
	/** (Mercenaries and Artificers) A crossbow with a box of bolts on top ({@code ranged/BoxCrossbowItem}). */
	BOX_CROSSBOW("box_crossbow", () -> com.jaymospowers.tinkering.ranged.BoxCrossbow.ITEM),
	JAVELIN("javelin", TinkerTools.javelin),
	ARROW("arrow", TinkerTools.arrow),
	THROWING_AXE("throwing_axe", TinkerTools.throwingAxe),
	SHURIKEN("shuriken", TinkerTools.shuriken),
	FISHING_ROD("fishing_rod", TinkerTools.fishingRod),
	HELMET("helmet", () -> TinkerTools.plateArmor.get(ArmorType.HELMET)),
	CHESTPLATE("chestplate", () -> TinkerTools.plateArmor.get(ArmorType.CHESTPLATE)),
	LEGGINGS("leggings", () -> TinkerTools.plateArmor.get(ArmorType.LEGGINGS)),
	BOOTS("boots", () -> TinkerTools.plateArmor.get(ArmorType.BOOTS));

	public final String id;
	private final Supplier<? extends Item> item;
	/** Something to swing, whose right click is free for a guard (not a battlesign, which blocks, or a war pick, which shoots). */
	public final boolean swung;

	ToolType(String id, Supplier<? extends Item> item) {
		this.id = id;
		this.item = item;
		this.swung = ordinal() <= 16 && !id.equals("war_pick") && !id.equals("battlesign");
	}

	public Item item() {
		return item.get();
	}

	/** What each of its parts counts as (head, handle, binding...), in order. */
	public List<MaterialStatsId> stats() {
		return ToolMaterialHook.stats(((IModifiable) item()).getToolDefinition());
	}

	/** Which of these {@code stack} is, or null (not a tinkers' tool, or one with no name here). */
	public static @Nullable ToolType of(ItemStack stack) {
		return of(stack.getItem());
	}

	public static @Nullable ToolType of(Item item) {
		if (item instanceof IModifiable) {
			for (ToolType type : values()) {
				if (type.item() == item) {
					return type;
				}
			}
		}
		return null;
	}
}
