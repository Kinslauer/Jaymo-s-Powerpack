package com.jaymostinkering.api;

import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.EventFactory;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import slimeknights.tconstruct.library.materials.MaterialVariantId;
import slimeknights.tconstruct.library.recipe.casting.ICastingRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.ITinkerStationRecipe;
import slimeknights.tconstruct.library.recipe.tinkerstation.TinkerStationRecipeInput;
import slimeknights.tconstruct.library.tools.stack.LazyToolStack;
import slimeknights.tconstruct.library.tools.part.IMaterialItem;

/** Where another mod can have its say in what the tables and the casting blocks make. Nothing here is used by this mod itself. */
public final class TinkerEvents {
  private TinkerEvents() {}

  /**
   * A tinker station or anvil has worked out what its slots make, before it's shown. A listener may change the result
   * (its stack, or the tool in it), or refuse it with a line for the screen. Runs on both sides, often, and also when
   * nobody is at the table.
   */
  public static final Event<StationResult> STATION_RESULT = EventFactory.createArrayBacked(StationResult.class, listeners -> (player, recipe, inputs, result) -> {
    for (StationResult listener : listeners) {
      Component refusal = listener.onResult(player, recipe, inputs, result);
      if (refusal != null) {
        return refusal;
      }
    }
    return null;
  });

  /** A player took what a tinker station or anvil made. Runs on both sides. */
  public static final Event<StationTaken> STATION_TAKEN = EventFactory.createArrayBacked(StationTaken.class, listeners -> (player, stack) -> {
    for (StationTaken listener : listeners) {
      listener.onTaken(player, stack);
    }
  });

  /** Whether a part may be cast of a material at a casting table or basin; one listener's false is enough to stop it, and hides it from JEI. */
  public static final Event<MayCast> MAY_CAST = EventFactory.createArrayBacked(MayCast.class, listeners -> (part, material) -> {
    for (MayCast listener : listeners) {
      if (!listener.mayCast(part, material)) {
        return false;
      }
    }
    return true;
  });

  /** A casting table or basin has finished casting: a listener may hand back something else (or the same stack, changed). Server only. */
  public static final Event<CastMade> CAST_MADE = EventFactory.createArrayBacked(CastMade.class, listeners -> (level, pos, recipe, cast, made) -> {
    for (CastMade listener : listeners) {
      made = listener.onMade(level, pos, recipe, cast, made);
    }
    return made;
  });

  @FunctionalInterface
  public interface StationResult {
    /**
     * @param player  Who is at the table, null if that isn't known
     * @param recipe  The recipe that matched
     * @param inputs  What is in the table
     * @param result  What it makes
     * @return null to let it be made, or why not
     */
    @Nullable Component onResult(@Nullable Player player, ITinkerStationRecipe recipe, TinkerStationRecipeInput inputs, LazyToolStack result);
  }

  @FunctionalInterface
  public interface StationTaken {
    void onTaken(Player player, ItemStack stack);
  }

  @FunctionalInterface
  public interface MayCast {
    boolean mayCast(IMaterialItem part, MaterialVariantId material);
  }

  @FunctionalInterface
  public interface CastMade {
    /**
     * @param cast  What lay on the table before the metal was poured (often a cast), may be empty
     * @param made  What the recipe makes
     */
    ItemStack onMade(Level level, BlockPos pos, ICastingRecipe recipe, ItemStack cast, ItemStack made);
  }
}
