package com.jaymospowers.tinkering;

import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.ArmorType;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;
import slimeknights.tconstruct.library.tools.part.ToolPartItem;
import slimeknights.tconstruct.tools.TinkerToolParts;

/** A tinkers' tool part, by the name our forging and weapon heads know it by. All are the port's but the crossguard. */
public enum PartType {
	PICK_HEAD("pick_head", 2, TinkerToolParts.pickHead),
	SMALL_AXE_HEAD("small_axe_head", 2, TinkerToolParts.smallAxeHead),
	ADZE_HEAD("adze_head", 2, TinkerToolParts.adzeHead),
	SMALL_BLADE("small_blade", 2, TinkerToolParts.smallBlade),
	HAMMER_HEAD("hammer_head", 8, TinkerToolParts.hammerHead),
	BROAD_BLADE("broad_blade", 8, TinkerToolParts.broadBlade),
	BROAD_AXE_HEAD("broad_axe_head", 8, TinkerToolParts.broadAxeHead),
	LARGE_PLATE("large_plate", 4, TinkerToolParts.largePlate),
	TOOL_HANDLE("tool_handle", 1, TinkerToolParts.toolHandle),
	TOUGH_HANDLE("tough_handle", 3, TinkerToolParts.toughHandle),
	TOOL_BINDING("tool_binding", 1, TinkerToolParts.toolBinding),
	TOUGH_BINDING("tough_binding", 3, TinkerToolParts.toughBinding),
	/** Swords' guards, for weapon heads ({@link WeaponParts}): ours, no tinkers' tool uses it. */
	CROSSGUARD("crossguard", 1, () -> Tinkering.CROSSGUARD),
	BOW_LIMB("bow_limb", 2, TinkerToolParts.bowLimb),
	BOW_GRIP("bow_grip", 2, TinkerToolParts.bowGrip),
	BOWSTRING("bowstring", 1, TinkerToolParts.bowstring),
	ARROW_HEAD("arrow_head", 1, TinkerToolParts.arrowHead),
	ARROW_SHAFT("arrow_shaft", 1, TinkerToolParts.arrowShaft),
	FLETCHING("fletching", 1, TinkerToolParts.fletching),
	HELMET_PLATING("helmet_plating", 3, () -> TinkerToolParts.plating.get(ArmorType.HELMET)),
	CHESTPLATE_PLATING("chestplate_plating", 6, () -> TinkerToolParts.plating.get(ArmorType.CHESTPLATE)),
	LEGGINGS_PLATING("leggings_plating", 5, () -> TinkerToolParts.plating.get(ArmorType.LEGGINGS)),
	BOOTS_PLATING("boots_plating", 2, () -> TinkerToolParts.plating.get(ArmorType.BOOTS)),
	MAILLE("maille", 2, TinkerToolParts.maille);

	public final String id;
	/** Units of material it takes (an ingot each), as Tinkers' part builder and casting table have it. */
	public final int cost;
	private final Supplier<? extends ToolPartItem> item;

	PartType(String id, int cost, Supplier<? extends ToolPartItem> item) {
		this.id = id;
		this.cost = cost;
		this.item = item;
	}

	/** What a tool strikes with: heads, blades and the great plate. Our forging makes, grades and quenches these. */
	public boolean head() {
		return ordinal() <= LARGE_PLATE.ordinal();
	}

	/** A plate of Tinkers' armour, beaten out at the anvil as heads are. */
	public boolean plating() {
		return ordinal() >= HELMET_PLATING.ordinal() && ordinal() <= BOOTS_PLATING.ordinal();
	}

	public ToolPartItem item() {
		return item.get();
	}

	/** One of these parts, of {@code material}. */
	public ItemStack of(TinkerMaterial material, int count) {
		ItemStack stack = item().withMaterialForDisplay(material.variant);
		stack.setCount(count);
		return stack;
	}

	public Component displayName() {
		return item().getDefaultInstance().getItemName();
	}

	/** Which part {@code stack} is, or null if it isn't one of these. */
	public static @Nullable PartType of(ItemStack stack) {
		return of(stack.getItem());
	}

	public static @Nullable PartType of(Item item) {
		if (item instanceof ToolPartItem) {
			for (PartType part : values()) {
				if (part.item() == item) {
					return part;
				}
			}
		}
		return null;
	}

	/** What a part (one of these or any other of the port's) is made of, or null. */
	public static @Nullable TinkerMaterial material(ItemStack stack) {
		return stack.getItem() instanceof IMaterialItem part ? TinkerMaterial.of(part.getMaterial(stack)) : null;
	}
}
