package com.jaymospowers.tinkering.recipe;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.BaneWeapons;
import com.jaymospowers.bonebond.Boneiron;
import com.jaymospowers.bonebond.BoneironPlateItem;
import com.jaymospowers.power.wind.SorasDagger;
import com.jaymospowers.power.wind.SorasLineage;
import com.jaymospowers.tinkering.PartType;
import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymospowers.tinkering.ToolBuilds;
import com.jaymospowers.tinkering.WeaponPartItem;
import com.jaymospowers.tinkering.WeaponParts;
import com.jaymospowers.tinkering.smithing.Grades;
import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.library.recipe.RecipeResult;
import slimeknights.tconstruct.library.recipe.tinkerstation.IDisplayToolTinkering;
import slimeknights.tconstruct.library.recipe.tinkerstation.ITinkerStationRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;

/**
 * What else goes together at a Tinker Station or a Tinkers' Anvil, whichever slots it's laid in: a weapon head with the
 * parts its kind takes ({@link WeaponParts}), kit of parts and a plain bit or two ({@link ToolBuilds}), diamonds set
 * into Sora's gilded dagger, and a boneiron plate on a piece of armour (the anvil only).
 */
public final class PackAssembly implements ITinkerStationRecipe, MultiNamedRecipe<IDisplayToolTinkering> {
	private static final PackAssembly INSTANCE = new PackAssembly();
	public static final RecipeSerializer<PackAssembly> SERIALIZER = new RecipeSerializer<>(MapCodec.unit(INSTANCE), StreamCodec.unit(INSTANCE));

	/** Diamonds set into Sora's Dagger's gilded blade. */
	private static final int EMBED_DIAMONDS = 2;
	/** Parts (heads counted) a Tinker Station can hold together; more, or a build that says so, need the anvil. */
	private static final int STATION_MAX_PARTS = 3;
	/** The Tinkers' Anvil's input slots: a table with fewer is a station. */
	private static final int ANVIL_INPUTS = 5;

	/** What the slots make: the thing and how many of each slot it takes (the middle slot first), or why it can't be made. */
	private record Made(ItemStack out, int[] uses, @Nullable Component refused) {
	}

	private PackAssembly() {
	}

	@Override
	public boolean matches(TinkerStationRecipeInput input, Level level) {
		return make(input) != null;
	}

	@Override
	public RecipeResult<LazyToolStack> getValidatedResult(TinkerStationRecipeInput input, HolderLookup.Provider registries) {
		Made made = make(input);
		if (made == null) {
			return RecipeResult.pass();
		}
		return made.refused == null ? LazyToolStack.success(made.out) : RecipeResult.failure(made.refused);
	}

	@Override
	public int shrinkToolSlotBy(LazyToolStack result, TinkerStationRecipeInput input) {
		Made made = make(input);
		return made == null ? 0 : made.uses[0];
	}

	@Override
	public void updateInputs(LazyToolStack result, TinkerStationRecipeInput.Mutable input, boolean server) {
		Made made = make(input);
		if (made != null) {
			for (int i = 1; i < made.uses.length; i++) {
				if (made.uses[i] > 0) {
					input.shrinkInput(i - 1, made.uses[i]);
				}
			}
		}
	}

	@Override
	public RecipeSerializer<? extends Recipe<TinkerStationRecipeInput>> getSerializer() {
		return SERIALIZER;
	}

	/** What is laid in: the middle slot, then the others (empty ones too, so a place in the list is a slot). */
	private static List<ItemStack> laid(TinkerStationRecipeInput input) {
		List<ItemStack> out = new ArrayList<>();
		out.add(input.getTinkerableStack());
		for (int i = 0; i < input.getInputCount(); i++) {
			out.add(input.getInput(i));
		}
		return out;
	}

	private static @Nullable Made make(TinkerStationRecipeInput input) {
		List<ItemStack> laid = laid(input);
		boolean anvil = input.getInputCount() >= ANVIL_INPUTS;
		Made made = embed(laid);
		if (made == null) {
			made = plate(laid, anvil);
		}
		if (made == null) {
			made = weapon(laid, anvil);
		}
		return made != null ? made : kit(laid, anvil);
	}

	private static Made refused(Component why) {
		return new Made(ItemStack.EMPTY, new int[1], why);
	}

	private static int[] oneOfEach(List<ItemStack> laid) {
		return laid.stream().mapToInt(stack -> stack.isEmpty() ? 0 : 1).toArray();
	}

	/** A gilded dagger, a breeze rod to bind them and two diamonds (stacked or spread over slots): Sora's Dagger's diamond stage. */
	private static @Nullable Made embed(List<ItemStack> laid) {
		int dagger = -1, rod = -1, diamonds = 0;
		int[] uses = new int[laid.size()];
		for (int i = 0; i < laid.size(); i++) {
			ItemStack stack = laid.get(i);
			if (stack.isEmpty()) {
				continue;
			}
			if (dagger == -1 && stack.getItem() instanceof SorasDagger d && d.stage == SorasDagger.GILDED) {
				dagger = i;
				uses[i] = 1;
			} else if (rod == -1 && stack.is(Items.BREEZE_ROD)) {
				rod = i;
				uses[i] = 1;
			} else if (stack.is(Items.DIAMOND)) {
				uses[i] = Math.min(stack.getCount(), EMBED_DIAMONDS - diamonds);
				diamonds += uses[i];
			} else {
				return null;
			}
		}
		if (dagger == -1 || rod == -1 || diamonds < EMBED_DIAMONDS) {
			return null;
		}
		return new Made(laid.get(dagger).transmuteCopy(SorasDagger.STAGES[SorasDagger.DIAMOND], 1), uses, null);
	}

	/** One piece of armour (any) and a boneiron plate: the piece with one more plating. */
	private static @Nullable Made plate(List<ItemStack> laid, boolean anvil) {
		ItemStack armour = ItemStack.EMPTY;
		boolean plate = false;
		for (ItemStack stack : laid) {
			if (stack.isEmpty()) {
				continue;
			}
			if (!plate && stack.is(Boneiron.PLATE)) {
				plate = true;
			} else if (armour.isEmpty() && stack.getCount() == 1 && BoneironPlateItem.armour(stack)) {
				armour = stack;
			} else {
				return null;
			}
		}
		if (!plate || armour.isEmpty()) {
			return null;
		}
		if (!anvil) {
			return refused(Component.translatable("gui.jaymospowers.tool_station.needs_forge"));
		}
		int had = armour.getOrDefault(Boneiron.PLATED, 0);
		if (had >= Boneiron.PLATINGS) {
			return refused(Component.translatable("gui.jaymospowers.tool_station.plate_full"));
		}
		ItemStack out = armour.copy();
		out.set(Boneiron.PLATED, had + 1);
		return new Made(out, oneOfEach(laid), null);
	}

	/** A weapon head with exactly what its kind takes; the handle and binding can be of anything. */
	private static @Nullable Made weapon(List<ItemStack> laid, boolean anvil) {
		ItemStack head = ItemStack.EMPTY;
		List<PartType> parts = new ArrayList<>();
		List<Item> loose = new ArrayList<>();
		for (ItemStack stack : laid) {
			if (stack.isEmpty()) {
				continue;
			}
			PartType part = PartType.of(stack);
			if (stack.getItem() instanceof WeaponPartItem) {
				if (!head.isEmpty()) {
					return null;
				}
				head = stack;
			} else if (part != null && PartType.material(stack) != null) {
				parts.add(part);
			} else {
				loose.add(stack.getItem());
			}
		}
		if (!(head.getItem() instanceof WeaponPartItem item)) {
			return null;
		}
		WeaponParts.Assembly assembly = item.kind.assembly();
		List<PartType> needed = new ArrayList<>(assembly.parts);
		for (PartType part : parts) {
			if (!needed.remove(part)) {
				return null;
			}
		}
		if (!needed.isEmpty() || !loose.equals(assembly.extra == null ? List.of() : List.of(assembly.extra))) {
			return null;
		}
		ItemStack made = WeaponPartItem.weapon(head);
		if (made == null) {
			return null;
		}
		ItemStack out = BaneWeapons.carry(head, SorasLineage.carry(head, made));
		if (!anvil && parts.size() + 1 > STATION_MAX_PARTS) {
			return refused(Component.translatable("gui.jaymospowers.tool_station.needs_forge"));
		}
		// a hot head must be quenched first; the head's grade carries onto the weapon
		Component refusal = Grades.refusal(head);
		if (refusal != null) {
			return refused(refusal);
		}
		Grades.carry(head, out);
		return new Made(out, oneOfEach(laid), null);
	}

	/** Kit put together from parts and plain bits. */
	private static @Nullable Made kit(List<ItemStack> laid, boolean anvil) {
		List<ItemStack> parts = new ArrayList<>(), bits = new ArrayList<>();
		for (ItemStack stack : laid) {
			if (!stack.isEmpty()) {
				(PartType.of(stack) != null && PartType.material(stack) != null ? parts : bits).add(stack);
			}
		}
		ToolBuilds.Built built = parts.isEmpty() ? null : ToolBuilds.match(parts, bits);
		if (built == null) {
			return null;
		}
		if (!anvil && (parts.size() > STATION_MAX_PARTS || ToolBuilds.FORGED.contains(built.build().output()))) {
			return refused(Component.translatable("gui.jaymospowers.tool_station.needs_forge"));
		}
		for (ItemStack part : parts) {
			Component refusal = Grades.refusal(part);
			if (refusal != null) {
				return refused(refusal);
			}
		}
		return new Made(new ItemStack(built.item()), oneOfEach(laid), null);
	}

	/** For JEI: a page for each weapon in each metal, and each piece of kit. */
	@Override
	public List<NamedRecipe<IDisplayToolTinkering>> getRecipes(Identifier id, HolderLookup.Provider provider) {
		List<TinkerMaterial> materials = TinkerMaterial.values();
		List<NamedRecipe<IDisplayToolTinkering>> out = new ArrayList<>();
		for (WeaponParts.Kind kind : WeaponParts.loaded()) {
			for (ItemStack head : WeaponParts.heads(kind)) {
				ItemStack weapon = WeaponPartItem.weapon(head);
				if (weapon == null) {
					continue;
				}
				List<List<ItemStack>> inputs = new ArrayList<>();
				inputs.add(List.of(head));
				for (PartType part : kind.assembly().parts) {
					inputs.add(materials.stream().filter(m -> m.makes(part)).map(m -> part.of(m, 1)).toList());
				}
				if (kind.assembly().extra != null) {
					inputs.add(List.of(new ItemStack(kind.assembly().extra)));
				}
				out.add(NamedRecipe.of(JaymosPowers.id("assembly/" + kind.part() + "/" + WeaponPartItem.metal(head).id), new Page(inputs, List.of(weapon), "weapon")));
			}
		}
		for (ToolBuilds.Build build : ToolBuilds.BUILDS) {
			if (!build.loaded()) {
				continue;
			}
			List<List<ItemStack>> inputs = new ArrayList<>();
			for (ToolBuilds.Part part : build.parts()) {
				inputs.add(materials.stream().filter(m -> m.makes(part.type()) && ToolBuilds.takes(part.family(), m)).map(m -> part.type().of(m, 1)).toList());
			}
			build.bits().forEach(bit -> inputs.add(bit.examples()));
			out.add(NamedRecipe.of(JaymosPowers.id("assembly/kit/" + build.output().replace(':', '/') + "_" + out.size()),
				new Page(inputs, List.of(new ItemStack(build.item())), ToolBuilds.FORGED.contains(build.output()) ? "forged" : "kit")));
		}
		out.add(NamedRecipe.of(JaymosPowers.id("assembly/soras_dagger"), new Page(List.of(List.of(new ItemStack(SorasDagger.STAGES[SorasDagger.GILDED])),
			List.of(new ItemStack(Items.BREEZE_ROD)), List.of(new ItemStack(Items.DIAMOND, EMBED_DIAMONDS))),
			List.of(new ItemStack(SorasDagger.STAGES[SorasDagger.DIAMOND])), "weapon")));
		ItemStack plated = new ItemStack(Items.IRON_CHESTPLATE);
		plated.set(Boneiron.PLATED, 1);
		out.add(NamedRecipe.of(JaymosPowers.id("assembly/boneiron_plate"), new Page(List.of(List.of(new ItemStack(Items.IRON_CHESTPLATE)),
			List.of(new ItemStack(Boneiron.PLATE))), List.of(plated), "forged")));
		return out;
	}

	/** What JEI shows of one thing put together ({@code kind} names its title: weapon, kit, forged at the anvil). */
	private record Page(List<List<ItemStack>> inputs, List<ItemStack> made, String kind) implements IDisplayToolTinkering {
		@Override
		public Component getTitle() {
			return Component.translatable("jei.jaymospowers.assembly." + kind);
		}

		@Override
		public Component getTooltip() {
			return Component.translatable("jei.jaymospowers.assembly." + kind + ".description");
		}

		@Override
		public int getInputCount() {
			return inputs.size();
		}

		@Override
		public List<ItemStack> getDisplayItems(int slot) {
			return slot >= 0 && slot < inputs.size() ? inputs.get(slot) : List.of();
		}

		@Override
		public List<ItemStack> getToolWithoutModifier() {
			return List.of();
		}

		@Override
		public List<ItemStack> getToolWithModifier() {
			return made;
		}
	}
}
