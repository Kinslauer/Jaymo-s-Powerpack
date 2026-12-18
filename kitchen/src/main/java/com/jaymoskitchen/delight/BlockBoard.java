package com.jaymoskitchen.delight;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import com.jaymoskitchen.JaymosKitchen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * A chopping block as a cutting board (Sable Trees' chopping block, MIT; our own code): with a knife in one hand and
 * something it cuts ({@link Chopping#cut}) in the other, use one of Powers' chopping blocks to cut one of it there, as
 * on the cutting board. After {@link #FOOD_CUTS} food cuts it's too dirty for food, but it still splits logs as ever.
 * How many cuts each has taken is kept on its chunk, and forgotten when it's broken.
 */
public final class BlockBoard {
	/** Food cuts before a chopping block is too dirty for food (Andy's pick, from Sable Trees). */
	static final int FOOD_CUTS = 32;

	/** Food cuts each chopping block on a chunk has taken, by its position. */
	static final AttachmentType<Map<String, Integer>> CUTS = AttachmentRegistry.create(JaymosKitchen.id("block_board_cuts"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));

	private BlockBoard() {
	}

	public static void register() {
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !choppingBlock(level.getBlockState(hit.getBlockPos()))) {
				return InteractionResult.PASS;
			}
			ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
			boolean knifeMain = main.is(Delight.KNIVES) && !Chopping.cut(off).isEmpty();
			boolean knifeOff = off.is(Delight.KNIVES) && !Chopping.cut(main).isEmpty();
			if (!knifeMain && !knifeOff) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server) {
				cut(server, hit.getBlockPos(), player, knifeMain ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND,
					knifeMain ? off : main);
			}
			return InteractionResult.SUCCESS;
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			if (choppingBlock(state)) {
				forget(level.getChunkAt(pos), pos);
			}
		});
	}

	/** Whether {@code state} is one of Powers' chopping blocks. */
	static boolean choppingBlock(BlockState state) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		return id.getNamespace().equals("jaymospowers") && id.getPath().endsWith("chopping_block");
	}

	private static void cut(ServerLevel level, BlockPos pos, Player player, InteractionHand knifeHand, ItemStack food) {
		LevelChunk chunk = level.getChunkAt(pos);
		Map<String, Integer> cuts = new HashMap<>(chunk.getAttachedOrElse(CUTS, Map.of()));
		String key = Long.toString(pos.asLong());
		int done = cuts.getOrDefault(key, 0);
		if (done >= FOOD_CUTS) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.block_board.dirty").withStyle(ChatFormatting.GRAY));
			return;
		}
		List<ItemStack> pieces = Chopping.cut(food);
		if (pieces.isEmpty()) {
			return;
		}
		ItemStack knife = player.getItemInHand(knifeHand);
		if (!food.isEmpty()) {
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, food.getItem()), pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5,
				8, 0.15, 0.05, 0.15, 0.05);
		}
		food.consume(1, player);
		for (ItemStack piece : pieces) {
			Block.popResourceFromFace(level, pos, Direction.UP, piece);
		}
		level.playSound(null, pos, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 0.7F, 1.4F);
		knife.hurtAndBreak(1, player, knifeHand);
		cuts.put(key, done + 1);
		chunk.setAttached(CUTS, cuts);
		chunk.markUnsaved();
		if (done + 1 == FOOD_CUTS) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.block_board.now_dirty").withStyle(ChatFormatting.GRAY));
		}
	}

	private static void forget(LevelChunk chunk, BlockPos pos) {
		Map<String, Integer> cuts = chunk.getAttached(CUTS);
		String key = Long.toString(pos.asLong());
		if (cuts == null || !cuts.containsKey(key)) {
			return;
		}
		Map<String, Integer> left = new HashMap<>(cuts);
		left.remove(key);
		if (left.isEmpty()) {
			chunk.removeAttached(CUTS);
		} else {
			chunk.setAttached(CUTS, left);
		}
		chunk.markUnsaved();
	}
}
