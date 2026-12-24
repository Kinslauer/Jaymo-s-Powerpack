package com.jaymostinkering.neo.common;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Names and orders the mining tiers, as Forge's TierSortingRegistry did (Tinkers' data names tiers as
 * {@code minecraft:iron} and so on). Only the vanilla tiers exist, in {@link Tiers} order.
 */
public final class TierSortingRegistry {
  private TierSortingRegistry() {}

  private static final List<Tier> SORTED = Arrays.asList(Tiers.values());

  /** The tier with this name, or null */
  @Nullable
  public static Tier byName(Identifier name) {
    if (!name.getNamespace().equals(Identifier.DEFAULT_NAMESPACE)) {
      return null;
    }
    for (Tiers tier : Tiers.values()) {
      if (tier.name().toLowerCase(Locale.ROOT).equals(name.getPath())) {
        return tier;
      }
    }
    return null;
  }

  /** The name of a tier, or null if it is not one of the known tiers */
  @Nullable
  public static Identifier getName(Tier tier) {
    return tier instanceof Tiers vanilla ? Identifier.withDefaultNamespace(vanilla.name().toLowerCase(Locale.ROOT)) : null;
  }

  /** The tiers, lowest first */
  public static List<Tier> getSortedTiers() {
    return SORTED;
  }

  /** Whether a tool of this tier is high enough for the block to drop */
  public static boolean isCorrectTierForDrops(Tier tier, BlockState state) {
    return !state.is(tier.getIncorrectBlocksForDrops());
  }

  /** Whether the tier has a name */
  public static boolean isTierSorted(Tier tier) {
    return tier instanceof Tiers;
  }
}
