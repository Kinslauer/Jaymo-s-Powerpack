package com.jaymostinkering.neo.fluids.crafting;

import com.jaymostinkering.neo.fluids.FluidStack;
import com.jaymostinkering.neo.registries.NeoForgeRegistries;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.MapLike;
import com.mojang.serialization.RecordBuilder;
import net.minecraft.core.Holder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Matches fluid stacks, as NeoForge's FluidIngredient. Written as {@code {"fluid": ...}}, {@code {"tag": ...}}, a list
 * of those, or {@code {"type": ..., ...}} for other kinds from {@link NeoForgeRegistries#FLUID_INGREDIENT_TYPES}.
 */
public abstract class FluidIngredient implements Predicate<FluidStack> {
  private static final Codec<FluidIngredient> DISPATCH = Codec.lazyInitialized(() -> NeoForgeRegistries.FLUID_INGREDIENT_TYPES.byNameCodec()
    .dispatch("type", FluidIngredient::getType, FluidIngredientType::codec));
  /** One ingredient as a map: a typed one, a single fluid or a tag */
  public static final MapCodec<FluidIngredient> MAP_CODEC_NONEMPTY = new MapCodec<>() {
    @Override
    public <T> Stream<T> keys(DynamicOps<T> ops) {
      return Stream.of(ops.createString("type"), ops.createString("fluid"), ops.createString("tag"));
    }

    @Override
    public <T> DataResult<FluidIngredient> decode(DynamicOps<T> ops, MapLike<T> input) {
      if (input.get("type") != null) {
        return DISPATCH.parse(ops, ops.createMap(input.entries()));
      }
      if (input.get("fluid") != null) {
        return SingleFluidIngredient.CODEC.decode(ops, input).map(i -> i);
      }
      if (input.get("tag") != null) {
        return TagFluidIngredient.CODEC.decode(ops, input).map(i -> i);
      }
      return DataResult.error(() -> "Fluid ingredient needs a type, fluid or tag");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Override
    public <T> RecordBuilder<T> encode(FluidIngredient input, DynamicOps<T> ops, RecordBuilder<T> prefix) {
      if (input instanceof SingleFluidIngredient single) {
        return SingleFluidIngredient.CODEC.encode(single, ops, prefix);
      }
      if (input instanceof TagFluidIngredient tag) {
        return TagFluidIngredient.CODEC.encode(tag, ops, prefix);
      }
      MapCodec codec = input.getType().codec();
      prefix.add("type", NeoForgeRegistries.FLUID_INGREDIENT_TYPES.byNameCodec().encodeStart(ops, input.getType()));
      return codec.encode(input, ops, prefix);
    }
  };
  private static final Codec<FluidIngredient> SINGLE_OR_LIST = Codec.either(MAP_CODEC_NONEMPTY.codec().listOf(), MAP_CODEC_NONEMPTY.codec()).xmap(
    either -> either.map(CompoundFluidIngredient::of, i -> i),
    ingredient -> ingredient instanceof CompoundFluidIngredient compound ? Either.left(compound.children()) : Either.right(ingredient));
  /** Any fluid ingredient, empty included */
  public static final Codec<FluidIngredient> CODEC = SINGLE_OR_LIST;
  /** A fluid ingredient that matches something */
  public static final Codec<FluidIngredient> CODEC_NON_EMPTY = SINGLE_OR_LIST.validate(ingredient ->
    ingredient.isEmpty() ? DataResult.error(() -> "Cannot serialize empty fluid ingredient") : DataResult.success(ingredient));
  public static final Codec<List<FluidIngredient>> LIST_CODEC = CODEC.listOf();
  public static final Codec<List<FluidIngredient>> LIST_CODEC_NON_EMPTY = CODEC_NON_EMPTY.listOf();

  @SuppressWarnings("unchecked")
  public static final StreamCodec<RegistryFriendlyByteBuf, FluidIngredient> STREAM_CODEC = ByteBufCodecs.registry(NeoForgeRegistries.Keys.FLUID_INGREDIENT_TYPES)
    .dispatch(FluidIngredient::getType, type -> (StreamCodec<RegistryFriendlyByteBuf, FluidIngredient>) type.streamCodec());
  public static final StreamCodec<RegistryFriendlyByteBuf, FluidIngredient> OPTIONAL_STREAM_CODEC = STREAM_CODEC;

  @Nullable
  private FluidStack[] stacks;

  /** All stacks this matches, for display */
  public final FluidStack[] getStacks() {
    if (stacks == null) {
      stacks = generateStacks().toArray(FluidStack[]::new);
    }
    return stacks;
  }

  /** Whether the stack matches */
  @Override
  public abstract boolean test(FluidStack stack);

  /** Makes the list of matching stacks */
  protected abstract Stream<FluidStack> generateStacks();

  /** Whether matching only looks at the fluid */
  public abstract boolean isSimple();

  /** The type of this ingredient */
  public abstract FluidIngredientType<?> getType();

  /** Whether nothing can match */
  public boolean hasNoFluids() {
    return getStacks().length == 0;
  }

  /** Whether this is the empty ingredient */
  public boolean isEmpty() {
    return this == empty();
  }

  @Override
  public abstract int hashCode();

  @Override
  public abstract boolean equals(Object obj);

  public static FluidIngredient empty() {
    return EmptyFluidIngredient.INSTANCE;
  }

  public static FluidIngredient of() {
    return empty();
  }

  public static FluidIngredient of(FluidStack... fluids) {
    return of(Arrays.stream(fluids).map(FluidStack::getFluid));
  }

  public static FluidIngredient of(Fluid... fluids) {
    return of(Arrays.stream(fluids));
  }

  private static FluidIngredient of(Stream<Fluid> fluids) {
    return CompoundFluidIngredient.of(fluids.map(FluidIngredient::single));
  }

  public static FluidIngredient single(FluidStack stack) {
    return single(stack.getFluid());
  }

  public static FluidIngredient single(Fluid fluid) {
    return single(fluid.builtInRegistryHolder());
  }

  public static FluidIngredient single(Holder<Fluid> holder) {
    return new SingleFluidIngredient(holder);
  }

  public static FluidIngredient tag(TagKey<Fluid> tag) {
    return new TagFluidIngredient(tag);
  }
}
