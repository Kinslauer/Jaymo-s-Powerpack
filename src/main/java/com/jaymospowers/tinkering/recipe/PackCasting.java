package com.jaymospowers.tinkering.recipe;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.wind.SorasDagger;
import com.jaymospowers.power.wind.SorasLineage;
import com.jaymospowers.tinkering.Tinkering;
import com.jaymospowers.tinkering.WeaponPartItem;
import com.jaymospowers.tinkering.WeaponParts;
import com.jaymospowers.tinkering.smeltery.Molten;
import com.jaymospowers.tinkering.smithing.CastRules;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import slimeknights.mantle.recipe.MultiNamedRecipe;
import slimeknights.mantle.recipe.NamedRecipe;
import slimeknights.tconstruct.library.recipe.TinkerRecipes;
import slimeknights.tconstruct.library.recipe.casting.CastingRecipeInput;
import slimeknights.tconstruct.library.recipe.casting.DisplayCastingRecipe;
import slimeknights.tconstruct.library.recipe.casting.ICastingRecipe;
import slimeknights.tconstruct.library.recipe.casting.IDisplayableCastingRecipe;

/**
 * Weapon heads on Tinkers' casting table ({@link WeaponParts}). With {@code making_cast}: gold poured over a head leaves its
 * cast in the head's place (rose gold for Sora's Dagger Blade), and a block's worth of gold gilds Sora's Dagger. Without: metal
 * poured in a cast makes the head it holds. The longest blades, a king's weapons and an old age's leave no cast
 * ({@link CastRules}), whose grades are given as the piece sets.
 */
public record PackCasting(boolean makingCast) implements ICastingRecipe, MultiNamedRecipe<IDisplayableCastingRecipe> {
	private static final MapCodec<PackCasting> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
		Codec.BOOL.fieldOf("making_cast").forGetter(PackCasting::makingCast)).apply(i, PackCasting::new));
	private static final StreamCodec<RegistryFriendlyByteBuf, PackCasting> STREAM = StreamCodec.composite(ByteBufCodecs.BOOL, PackCasting::makingCast,
		PackCasting::new);
	public static final RecipeSerializer<PackCasting> SERIALIZER = new RecipeSerializer<>(CODEC, STREAM);

	/** What pouring a liquid on something makes, and how much it takes. */
	private record Pour(ItemStack made, int mb) {
	}

	private @Nullable Pour pour(ItemStack on, @Nullable Molten molten) {
		if (molten == null || on.isEmpty()) {
			return null;
		}
		return makingCast ? overPiece(on, molten) : inCast(on, molten);
	}

	private static @Nullable Pour overPiece(ItemStack on, Molten molten) {
		if (gilds(on)) {
			return molten == Molten.GOLD ? new Pour(on.transmuteCopy(SorasDagger.STAGES[SorasDagger.GILDED], 1), Molten.BLOCK) : null;
		}
		if (!(on.getItem() instanceof WeaponPartItem part) || molten != castMetal(part.kind) || !casts(part.kind)) {
			return null;
		}
		ItemStack cast = WeaponParts.cast(part.kind);
		if (part.kind.part().equals(WeaponParts.SORAS_DAGGER_BLADE)) {
			cast.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.soras_blade_cast"));
		}
		return new Pour(SorasLineage.carry(on, cast), Molten.INGOT);
	}

	private static @Nullable Pour inCast(ItemStack on, Molten molten) {
		WeaponParts.Kind kind = on.is(Tinkering.WEAPON_CASTING) ? WeaponParts.ofCast(on) : null;
		ItemStack head = kind == null || !casts(kind) ? null : WeaponParts.castResult(kind, molten);
		return head == null ? null : new Pour(SorasLineage.carry(on, head), kind.mb());
	}

	/** Whether heads of this kind are cast at all. */
	private static boolean casts(WeaponParts.Kind kind) {
		return !WeaponParts.king(kind) && !WeaponParts.patternOnly(kind) && !CastRules.hammerOnly(kind);
	}

	/** An iron Sora's Dagger, which gold gilds. */
	private static boolean gilds(ItemStack stack) {
		return stack.getItem() instanceof SorasDagger dagger && dagger.stage == SorasDagger.IRON;
	}

	/** The liquid that makes a cast from this kind's head: gold, but rose gold for Sora's Dagger Blade. */
	private static Molten castMetal(WeaponParts.Kind kind) {
		return kind.part().equals(WeaponParts.SORAS_DAGGER_BLADE) ? Molten.ROSE_GOLD : Molten.GOLD;
	}

	@Override
	public boolean matches(CastingRecipeInput input, Level level) {
		return pour(input.getItem(), Molten.of(input.getFluid().getFluid())) != null;
	}

	@Override
	public ItemStack assemble(CastingRecipeInput input) {
		Pour pour = pour(input.getItem(), Molten.of(input.getFluid().getFluid()));
		return pour == null ? ItemStack.EMPTY : pour.made;
	}

	@Override
	public ItemStack getResultItem(HolderLookup.Provider registries) {
		return ItemStack.EMPTY;
	}

	@Override
	public int getFluidAmount(CastingRecipeInput input) {
		Pour pour = pour(input.getItem(), Molten.of(input.getFluid().getFluid()));
		return pour == null ? 0 : pour.mb;
	}

	@Override
	public boolean isConsumed() {
		return makingCast;
	}

	/** (the cast poured over a found Sora's Dagger Blade makes one iron blade only) */
	@Override
	public boolean isConsumed(CastingRecipeInput input) {
		return makingCast || SorasLineage.marked(input.getItem());
	}

	@Override
	public boolean switchSlots() {
		return makingCast;
	}

	@Override
	public int getCoolingTime(CastingRecipeInput input) {
		return ICastingRecipe.calcCoolingTime(input.getFluid().copyWithAmount(getFluidAmount(input)));
	}

	@Override
	public RecipeType<? extends Recipe<CastingRecipeInput>> getType() {
		return TinkerRecipes.castingTableType.get();
	}

	@Override
	public RecipeSerializer<? extends Recipe<CastingRecipeInput>> getSerializer() {
		return SERIALIZER;
	}

	/** For JEI: every head's cast, and every head each cast makes. */
	@Override
	public List<NamedRecipe<IDisplayableCastingRecipe>> getRecipes(Identifier id, HolderLookup.Provider provider) {
		List<NamedRecipe<IDisplayableCastingRecipe>> out = new ArrayList<>();
		for (WeaponParts.Kind kind : WeaponParts.loaded()) {
			if (!casts(kind)) {
				continue;
			}
			if (makingCast) {
				for (ItemStack head : WeaponParts.heads(kind)) {
					page(out, "weapon_cast/" + kind.part() + "/" + WeaponPartItem.metal(head).id, head, castMetal(kind));
				}
			} else {
				for (WeaponParts.Metal metal : WeaponParts.Metal.values()) {
					if (metal.molten != null) {
						page(out, "weapon_head/" + kind.part() + "/" + metal.id, WeaponParts.cast(kind), metal.molten);
					}
				}
			}
		}
		if (makingCast) {
			page(out, "gilded_dagger", new ItemStack(SorasDagger.STAGES[SorasDagger.IRON]), Molten.GOLD);
		}
		return out;
	}

	private void page(List<NamedRecipe<IDisplayableCastingRecipe>> out, String name, ItemStack on, Molten molten) {
		Pour pour = pour(on, molten);
		if (pour == null) {
			return;
		}
		DisplayCastingRecipe.Builder page = DisplayCastingRecipe.id(JaymosPowers.id("casting/" + name)).cast(on).fluid(molten.stack(pour.mb)).result(pour.made)
			.coolingTime(ICastingRecipe.calcCoolingTime(molten.stack(pour.mb)));
		out.add((makingCast ? page.consumed() : page).build());
	}
}
