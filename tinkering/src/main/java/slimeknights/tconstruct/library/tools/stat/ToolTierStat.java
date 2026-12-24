package slimeknights.tconstruct.library.tools.stat;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Codec;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSyntaxException;
import io.netty.handler.codec.DecoderException;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import com.jaymostinkering.neo.common.Tier;
import com.jaymostinkering.neo.common.TierSortingRegistry;
import slimeknights.mantle.util.JsonHelper;
import slimeknights.mantle.util.RegistryHelper;
import slimeknights.tconstruct.common.TinkerTags;
import slimeknights.tconstruct.library.resource.ResourceId;
import slimeknights.tconstruct.library.utils.HarvestTiers;
import slimeknights.tconstruct.library.utils.Util;

import javax.annotation.Nullable;
import java.util.Objects;

/** Tool stat for comparing tool tiers */
@SuppressWarnings("ClassCanBeRecord")
@Getter @RequiredArgsConstructor
public class ToolTierStat implements IToolStat<Tier> {
  /** Tiers are saved by their name in the tier order */
  private static final Codec<Tier> CODEC = Identifier.CODEC.comapFlatMap(id -> {
    Tier tier = TierSortingRegistry.byName(id);
    return tier != null ? DataResult.success(tier) : DataResult.error(() -> "Unknown tool tier " + id);
  }, tier -> Objects.requireNonNull(TierSortingRegistry.getName(tier)));
  private static final StreamCodec<ByteBuf, Tier> STREAM_CODEC = Identifier.STREAM_CODEC.map(id -> {
    Tier tier = TierSortingRegistry.byName(id);
    if (tier != null) {
      return tier;
    }
    throw new DecoderException("Unknown tool tier " + id);
  }, tier -> Objects.requireNonNull(TierSortingRegistry.getName(tier)));

  /** Name of this tool stat */
  private final ResourceId<IToolStat<?>> id;

  @Override
  public boolean supports(Item item) {
    return RegistryHelper.contains(TinkerTags.Items.HARVEST, item);
  }

  @Override
  public Tier getDefaultValue() {
    return HarvestTiers.minTier();
  }

  @Override
  public Object makeBuilder() {
    return new TierBuilder(getDefaultValue());
  }

  @Override
  public Tier build(ModifierStatsBuilder parent, Object builder) {
    return ((TierBuilder) builder).value;
  }

  /**
   * Sets the tier to the new tier, keeping the largest
   * @param builder  Builder instance
   * @param value    Amount to add
   */
  @Override
  public void update(ModifierStatsBuilder builder, Tier value) {
    builder.<TierBuilder>updateStat(this, b -> b.value = HarvestTiers.max(b.value, value));
  }

  @Override
  public Codec<Tier> codec() {
    return CODEC;
  }

  @Override
  public StreamCodec<ByteBuf, Tier> streamCodec() {
    return STREAM_CODEC;
  }

  @Override
  public Component formatValue(Tier value) {
    return Component.translatable(Util.makeTranslationKey("tool_stat", getId().id())).append(HarvestTiers.getName(value));
  }

  @Override
  public String toString() {
    return "ToolTierStat{" + id + '}';
  }

  /** Builder for a tier object */
  @AllArgsConstructor
  private static class TierBuilder {
    private Tier value;
  }
}
