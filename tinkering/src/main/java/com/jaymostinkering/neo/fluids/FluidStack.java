package com.jaymostinkering.neo.fluids;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.handler.codec.DecoderException;
import io.netty.handler.codec.EncoderException;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.PatchedDataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;
import com.jaymostinkering.neo.common.MutableDataComponentHolder;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * A fluid and an amount in millibuckets (1000 a bucket), with data components: NeoForge's FluidStack, which Mantle and
 * Tinkers' Construct pass everywhere. Fabric's transfer API counts droplets (81 a millibucket); {@link #toVariant()},
 * {@link #droplets()} and {@link #fromDroplets(FluidVariant, long)} cross between the two.
 */
public final class FluidStack implements MutableDataComponentHolder {
  /** Droplets in one millibucket */
  public static final long DROPLETS_PER_MB = FluidConstants.BUCKET / FluidType.BUCKET_VOLUME;
  public static final FluidStack EMPTY = new FluidStack(Fluids.EMPTY.builtInRegistryHolder(), 0, new PatchedDataComponentMap(DataComponentMap.EMPTY));

  private static final Codec<Holder<Fluid>> FLUID_NON_EMPTY = BuiltInRegistries.FLUID.holderByNameCodec()
    .validate(holder -> holder.value() == Fluids.EMPTY ? com.mojang.serialization.DataResult.error(() -> "Fluid must not be minecraft:empty") : com.mojang.serialization.DataResult.success(holder));

  /** Codec for a non-empty stack: {@code {"id": "...", "amount": 1000, "components": {...}}} */
  public static final Codec<FluidStack> CODEC = Codec.lazyInitialized(() -> RecordCodecBuilder.create(inst -> inst.group(
    FLUID_NON_EMPTY.fieldOf("id").forGetter(FluidStack::getFluidHolder),
    ExtraCodecs.POSITIVE_INT.fieldOf("amount").forGetter(FluidStack::getAmount),
    DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(FluidStack::getComponentsPatch)
  ).apply(inst, FluidStack::new)));
  /** Codec for a stack with a fixed amount, which is not written */
  public static MapCodec<FluidStack> fixedAmountCodec(int amount) {
    return RecordCodecBuilder.mapCodec(inst -> inst.group(
      FLUID_NON_EMPTY.fieldOf("id").forGetter(FluidStack::getFluidHolder),
      DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(FluidStack::getComponentsPatch)
    ).apply(inst, (fluid, patch) -> new FluidStack(fluid, amount, patch)));
  }
  /** Codec that also takes an empty stack */
  public static final Codec<FluidStack> OPTIONAL_CODEC = ExtraCodecs.optionalEmptyMap(CODEC)
    .xmap(optional -> optional.orElse(EMPTY), stack -> stack.isEmpty() ? Optional.empty() : Optional.of(stack));

  public static final StreamCodec<RegistryFriendlyByteBuf, FluidStack> OPTIONAL_STREAM_CODEC = new StreamCodec<>() {
    private static final StreamCodec<RegistryFriendlyByteBuf, Holder<Fluid>> FLUID = ByteBufCodecs.holderRegistry(net.minecraft.core.registries.Registries.FLUID);
    @Override
    public FluidStack decode(RegistryFriendlyByteBuf buf) {
      int amount = buf.readVarInt();
      if (amount <= 0) {
        return EMPTY;
      }
      Holder<Fluid> fluid = FLUID.decode(buf);
      DataComponentPatch patch = DataComponentPatch.STREAM_CODEC.decode(buf);
      return new FluidStack(fluid, amount, patch);
    }

    @Override
    public void encode(RegistryFriendlyByteBuf buf, FluidStack stack) {
      if (stack.isEmpty()) {
        buf.writeVarInt(0);
      } else {
        buf.writeVarInt(stack.getAmount());
        FLUID.encode(buf, stack.getFluidHolder());
        DataComponentPatch.STREAM_CODEC.encode(buf, stack.getComponentsPatch());
      }
    }
  };
  public static final StreamCodec<RegistryFriendlyByteBuf, FluidStack> STREAM_CODEC = new StreamCodec<>() {
    @Override
    public FluidStack decode(RegistryFriendlyByteBuf buf) {
      FluidStack stack = OPTIONAL_STREAM_CODEC.decode(buf);
      if (stack.isEmpty()) {
        throw new DecoderException("Empty FluidStack not allowed");
      }
      return stack;
    }

    @Override
    public void encode(RegistryFriendlyByteBuf buf, FluidStack stack) {
      if (stack.isEmpty()) {
        throw new EncoderException("Empty FluidStack not allowed");
      }
      OPTIONAL_STREAM_CODEC.encode(buf, stack);
    }
  };

  private final Holder<Fluid> fluid;
  private int amount;
  private final PatchedDataComponentMap components;

  public FluidStack(Holder<Fluid> fluid, int amount, DataComponentPatch patch) {
    this(fluid, amount, PatchedDataComponentMap.fromPatch(DataComponentMap.EMPTY, patch));
  }

  public FluidStack(Holder<Fluid> fluid, int amount) {
    this(fluid, amount, DataComponentPatch.EMPTY);
  }

  /** Copies the fluid and components with a new amount */
  public FluidStack(FluidStack fluid, int amount) {
    this(fluid.getFluidHolder(), amount, fluid.getComponentsPatch());
  }

  public FluidStack(Fluid fluid, int amount) {
    this(fluid.builtInRegistryHolder(), amount);
  }

  public FluidStack(Fluid fluid, int amount, DataComponentPatch patch) {
    this(fluid.builtInRegistryHolder(), amount, patch);
  }

  private FluidStack(Holder<Fluid> fluid, int amount, PatchedDataComponentMap components) {
    this.fluid = fluid;
    this.amount = amount;
    this.components = components;
  }

  /* Fabric transfer */

  /** This stack's fluid and components as a Fabric fluid variant */
  public FluidVariant toVariant() {
    return isEmpty() ? FluidVariant.blank() : FluidVariant.of(getFluid(), getComponentsPatch());
  }

  /** This stack's amount in droplets */
  public long droplets() {
    return isEmpty() ? 0 : amount * DROPLETS_PER_MB;
  }

  /** Makes a stack of the given droplets of a variant, rounded down to whole millibuckets */
  public static FluidStack fromDroplets(FluidVariant variant, long droplets) {
    int mb = (int) Math.min(Integer.MAX_VALUE, droplets / DROPLETS_PER_MB);
    if (variant.isBlank() || mb <= 0) {
      return EMPTY;
    }
    return new FluidStack(variant.getFluid(), mb, variant.getComponentsPatch());
  }

  /** Converts millibuckets to droplets */
  public static long toDroplets(int mb) {
    return mb * DROPLETS_PER_MB;
  }

  /** Converts droplets to whole millibuckets, rounded down */
  public static int toMb(long droplets) {
    return (int) Math.min(Integer.MAX_VALUE, droplets / DROPLETS_PER_MB);
  }

  /* Basic */

  public boolean isEmpty() {
    return this == EMPTY || amount <= 0 || fluid.value() == Fluids.EMPTY;
  }

  public Fluid getFluid() {
    return isEmpty() ? Fluids.EMPTY : fluid.value();
  }

  public Holder<Fluid> getFluidHolder() {
    return isEmpty() ? Fluids.EMPTY.builtInRegistryHolder() : fluid;
  }

  public FluidType getFluidType() {
    return FluidType.of(getFluid());
  }

  public int getAmount() {
    return isEmpty() ? 0 : amount;
  }

  public void setAmount(int amount) {
    if (this == EMPTY) {
      throw new IllegalStateException("Can't modify the empty stack.");
    }
    this.amount = amount;
  }

  public void limitSize(int amount) {
    if (!isEmpty() && getAmount() > amount) {
      setAmount(amount);
    }
  }

  public void grow(int amount) {
    setAmount(this.amount + amount);
  }

  public void shrink(int amount) {
    grow(-amount);
  }

  public boolean is(Fluid fluid) {
    return getFluid() == fluid;
  }

  public boolean is(TagKey<Fluid> tag) {
    return getFluidHolder().is(tag);
  }

  public boolean is(Predicate<Holder<Fluid>> predicate) {
    return predicate.test(getFluidHolder());
  }

  public boolean is(Holder<Fluid> holder) {
    return getFluid() == holder.value();
  }

  public boolean is(HolderSet<Fluid> set) {
    return set.contains(getFluidHolder());
  }

  public boolean is(FluidType type) {
    return getFluidType() == type;
  }

  /* Copy */

  public FluidStack copy() {
    return isEmpty() ? EMPTY : new FluidStack(fluid, amount, components.copy());
  }

  public FluidStack copyWithAmount(int amount) {
    if (isEmpty() || amount <= 0) {
      return EMPTY;
    }
    return new FluidStack(fluid, amount, components.copy());
  }

  public FluidStack copyAndClear() {
    if (isEmpty()) {
      return EMPTY;
    }
    FluidStack copy = copy();
    setAmount(0);
    return copy;
  }

  public FluidStack split(int amount) {
    int taken = Math.min(amount, this.amount);
    FluidStack split = copyWithAmount(taken);
    if (!isEmpty()) {
      shrink(taken);
    }
    return split;
  }

  /* Components */

  @Override
  public DataComponentMap getComponents() {
    return components;
  }

  public boolean isComponentsPatchEmpty() {
    return getComponentsPatch().isEmpty();
  }

  public DataComponentPatch getComponentsPatch() {
    return isEmpty() ? DataComponentPatch.EMPTY : components.asPatch();
  }

  public <T> @Nullable T set(DataComponentType<T> type, @Nullable T value) {
    return components.set(type, value);
  }

  public <T> @Nullable T remove(DataComponentType<? extends T> type) {
    return components.remove(type);
  }

  public void applyComponents(DataComponentPatch patch) {
    components.applyPatch(patch);
  }

  public void applyComponents(DataComponentMap map) {
    components.setAll(map);
  }

  /* Text */

  public String getDescriptionId() {
    return getFluidType().getDescriptionId(this);
  }

  public Component getHoverName() {
    return getFluidType().getDescription(this);
  }

  /* Comparing */

  /** Saves the stack to a tag, as NeoForge's save. An empty stack saves as an empty compound. */
  public Tag save(HolderLookup.Provider registries) {
    return OPTIONAL_CODEC.encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), this).getOrThrow();
  }

  /** Saves the stack into the given tag, keeping the keys already in it */
  public Tag save(HolderLookup.Provider registries, Tag prefix) {
    return OPTIONAL_CODEC.encode(this, registries.createSerializationContext(NbtOps.INSTANCE), prefix).getOrThrow();
  }

  /** Reads a stack from a tag, giving the empty stack for an empty or unreadable tag */
  public static FluidStack parseOptional(HolderLookup.Provider registries, CompoundTag tag) {
    return tag.isEmpty() ? EMPTY : OPTIONAL_CODEC.parse(registries.createSerializationContext(NbtOps.INSTANCE), tag).result().orElse(EMPTY);
  }

  public static boolean matches(FluidStack a, FluidStack b) {
    if (a == b) {
      return true;
    }
    return a.getAmount() == b.getAmount() && isSameFluidSameComponents(a, b);
  }

  public static boolean isSameFluid(FluidStack a, FluidStack b) {
    return a.getFluid() == b.getFluid();
  }

  public static boolean isSameFluidSameComponents(FluidStack a, FluidStack b) {
    if (!a.is(b.getFluid())) {
      return false;
    }
    return a.isEmpty() && b.isEmpty() || Objects.equals(a.components, b.components);
  }

  public static int hashFluidAndComponents(@Nullable FluidStack stack) {
    if (stack == null || stack.isEmpty()) {
      return 0;
    }
    return 31 * stack.getFluid().hashCode() + stack.components.hashCode();
  }

  @Override
  public String toString() {
    return getAmount() + " " + BuiltInRegistries.FLUID.getKey(getFluid());
  }
}
