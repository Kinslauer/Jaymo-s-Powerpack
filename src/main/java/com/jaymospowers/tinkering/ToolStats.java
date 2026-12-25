package com.jaymospowers.tinkering;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.library.materials.MaterialRegistry;
import slimeknights.tconstruct.library.materials.MaterialVariant;
import slimeknights.tconstruct.library.materials.stats.MaterialStatsId;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.component.ToolMaterials;
import slimeknights.tconstruct.library.tools.helper.ToolBuildHandler;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.stack.ToolStack;

/**
 * Reading and building Tinkers' tools for the rest of the mod: what one is made of, whether it's broken, what traits and
 * marks it bears. Their numbers are Tinkers' own ({@link ToolStack}); what our forging does to them (a grade, honing, a
 * lashing) goes on as modifiers of ours ({@code data/jaymospowers/tinkering/modifiers}), so Tinkers' works them in.
 */
public final class ToolStats {
	/** What a crude tool is lashed with, and the modifier that draws it (string when it's anything else). */
	private static final Map<String, ModifierId> LASHINGS = Map.of("string", modifier("lashed_string"), "vine", modifier("lashed_vine"),
		"leather", modifier("lashed_leather"));

	private ToolStats() {
	}

	/** A modifier of ours. */
	public static ModifierId modifier(String name) {
		return ModifierId.create(com.jaymospowers.JaymosPowers.MOD_ID, name);
	}

	/** Whether {@code stack} is a tinkers' tool, weapon or armour piece. */
	public static boolean tool(ItemStack stack) {
		return tool(stack.getItem());
	}

	public static boolean tool(Item item) {
		return item instanceof IModifiable;
	}

	/** Worn out: it does nothing till it's repaired (tinkers' tools never vanish). */
	public static boolean isBroken(ItemStack stack) {
		return tool(stack) && ToolDamageUtil.isBroken(stack);
	}

	/** What a tool is made of, in part order (empty for anything else, or a tool with no materials set). */
	public static List<TinkerMaterial> materials(ItemStack stack) {
		List<TinkerMaterial> out = new ArrayList<>();
		if (tool(stack)) {
			for (MaterialVariant variant : ToolMaterials.get(stack)) {
				TinkerMaterial material = TinkerMaterial.of(variant);
				if (material != null) {
					out.add(material);
				}
			}
		}
		return out;
	}

	/** What its first part (its head) is made of, or null. */
	public static @Nullable TinkerMaterial head(ItemStack stack) {
		List<TinkerMaterial> materials = materials(stack);
		return materials.isEmpty() ? null : materials.getFirst();
	}

	/** Whether any part of {@code stack} is {@code material}. */
	public static boolean madeOf(ItemStack stack, TinkerMaterial material) {
		return materials(stack).stream().anyMatch(material::same);
	}

	/**
	 * A new {@code type} of {@code materials}. Each part takes the first of them, in order, that can make it and isn't used
	 * yet; one that nothing given can make takes the material Tinkers' would show it in.
	 */
	public static ItemStack build(ToolType type, List<TinkerMaterial> materials) {
		return build((IModifiable) type.item(), materials);
	}

	public static ItemStack build(IModifiable item, List<TinkerMaterial> materials) {
		List<TinkerMaterial> left = new ArrayList<>(materials);
		ToolMaterials.Builder parts = ToolMaterials.builder();
		for (MaterialStatsId stats : slimeknights.tconstruct.library.tools.definition.module.material.ToolMaterialHook.stats(item.getToolDefinition())) {
			TinkerMaterial fits = null;
			for (TinkerMaterial material : left) {
				if (stats.canUseMaterial(material.variant.material())) {
					fits = material;
					break;
				}
			}
			if (fits != null) {
				left.remove(fits);
				parts.add(fits.variant);
			} else {
				TinkerMaterial again = materials.stream().filter(m -> stats.canUseMaterial(m.variant.material())).findFirst().orElse(null);
				if (again != null) {
					parts.add(again.variant);
				} else {
					parts.add(MaterialRegistry.firstWithStatType(stats));
				}
			}
		}
		return ToolBuildHandler.buildItemFromMaterials(item, parts.build());
	}

	/** What level of {@code modifier} a tool bears: from its materials, put on it at a tinker station, or ours. */
	public static int level(ItemStack stack, ModifierId modifier) {
		return tool(stack) && !stack.isEmpty() ? ToolStack.from(stack).getModifiers().getLevel(modifier) : 0;
	}

	/** Sets how much of a modifier of ours is on {@code stack} beyond what its materials give (0 takes it off). */
	public static void mark(ItemStack stack, ModifierId modifier, int level) {
		if (!tool(stack)) {
			return;
		}
		ToolStack tool = ToolStack.from(stack);
		int now = tool.getCraftedModifiers().getLevel(modifier);
		if (now < level) {
			tool.addModifier(modifier, level - now);
		} else if (now > level) {
			tool.removeModifier(modifier, now - level);
		}
	}

	/**
	 * Lashes {@code stack} with {@code binder} (string, vine or leather; anything else is drawn as string). Whoever makes a
	 * crude tool binds it with what they bind with ({@link CrudeTools#BINDERS}).
	 */
	public static void lash(ItemStack stack, String binder) {
		ModifierId with = LASHINGS.getOrDefault(binder, LASHINGS.get("string"));
		LASHINGS.values().forEach(lashing -> mark(stack, lashing, lashing.equals(with) ? 1 : 0));
	}
}
