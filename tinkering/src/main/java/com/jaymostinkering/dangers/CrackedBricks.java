package com.jaymostinkering.dangers;

import com.jaymostinkering.JaymosTinkering;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import slimeknights.tconstruct.library.tools.helper.ToolDamageUtil;
import slimeknights.tconstruct.smeltery.TinkerSmeltery;

/**
 * Seared bricks crack into Tinkers' own cracked kind, which still walls a smeltery but leaks. A hammer
 * ({@link #HAMMERS}) used on a cracked brick, with grout in the other hand or the pack, mends it for one grout.
 */
public final class CrackedBricks {
  /** Tools that mend a cracked brick */
  public static final TagKey<Item> HAMMERS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(JaymosTinkering.MOD_ID, "brick_hammers"));

  private CrackedBricks() {}

  /** Registers mending */
  static void init() {
    UseBlockCallback.EVENT.register((player, level, hand, hit) -> mend(player, level, hand, hit.getBlockPos()));
  }

  /** Checks for a brick that can still crack */
  static boolean isWhole(BlockState state) {
    return state.is(TinkerSmeltery.searedBricks.get());
  }

  /** Checks for a cracked brick */
  static boolean isCracked(BlockState state) {
    return state.is(TinkerSmeltery.searedCrackedBricks.get());
  }

  /** Cracks the brick, with the sound and dust of it. The caller checked {@link #isWhole(BlockState)}. */
  static void crack(ServerLevel level, BlockPos pos) {
    BlockState state = level.getBlockState(pos);
    level.setBlock(pos, TinkerSmeltery.searedCrackedBricks.get().withPropertiesOf(state), Block.UPDATE_ALL);
    level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));
    level.playSound(null, pos, SoundEvents.DECORATED_POT_BREAK, SoundSource.BLOCKS, 0.8f, 0.6f + level.getRandom().nextFloat() * 0.2f);
  }

  /** Checks for a hammer that isn't broken */
  private static boolean isHammer(ItemStack stack) {
    return stack.is(HAMMERS) && !ToolDamageUtil.isBroken(stack);
  }

  /** Presses grout into a cracked brick. The hammer and the grout can be in either hand, or the grout in the pack. */
  private static InteractionResult mend(Player player, Level level, InteractionHand hand, BlockPos pos) {
    if (player.isSpectator() || !isCracked(level.getBlockState(pos))) {
      return InteractionResult.PASS;
    }
    InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    if (player.getItemInHand(hand).is(TinkerSmeltery.grout.asItem()) && isHammer(player.getItemInHand(other))) {
      // the hand with the grout comes first: mend with the other, so that the grout isn't placed
      InteractionHand swap = hand;
      hand = other;
      other = swap;
    }
    ItemStack hammer = player.getItemInHand(hand);
    if (!isHammer(hammer)) {
      return InteractionResult.PASS;
    }
    ItemStack grout = findGrout(player, other);
    if (grout.isEmpty() && !player.hasInfiniteMaterials()) {
      return InteractionResult.PASS;
    }
    if (level instanceof ServerLevel server) {
      if (!player.mayInteract(server, pos)) {
        return InteractionResult.FAIL;
      }
      server.setBlock(pos, TinkerSmeltery.searedBricks.get().withPropertiesOf(server.getBlockState(pos)), Block.UPDATE_ALL);
      if (!player.hasInfiniteMaterials()) {
        grout.shrink(1);
      }
      hammer.hurtAndBreak(1, player, hand);
      server.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.35f, 1.6f + server.getRandom().nextFloat() * 0.2f);
      server.playSound(null, pos, SoundEvents.GRAVEL_PLACE, SoundSource.BLOCKS, 0.8f, 0.9f);
      server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, TinkerSmeltery.grout.get().defaultBlockState()), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 12, 0.35, 0.35, 0.35, 0.05);
    }
    return InteractionResult.SUCCESS;
  }

  /** Finds grout in the free hand first, then in the pack */
  private static ItemStack findGrout(Player player, InteractionHand free) {
    Item grout = TinkerSmeltery.grout.asItem();
    if (player.getItemInHand(free).is(grout)) {
      return player.getItemInHand(free);
    }
    Inventory inventory = player.getInventory();
    for (int i = 0; i < inventory.getContainerSize(); i++) {
      if (inventory.getItem(i).is(grout)) {
        return inventory.getItem(i);
      }
    }
    return ItemStack.EMPTY;
  }
}
