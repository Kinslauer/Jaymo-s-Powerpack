package com.jaymoskingdoms.world.woodland;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fallen trunks rot away (Sable Trees' trunk decay, MIT; our own code). Andy picked its 12 real hours: a tree that came
 * down, whether lying as one of ours ({@link FallingTree}), settled into blocks ({@link SettledTrees}) or one of Felled's,
 * grows over at two thirds of that (moss on a settled tree's logs, a Felled tree's bark sloughing off) and crumbles to
 * nothing at the end, dropping nothing. The clock is real time, so it runs while the server is off too. Honeycomb on
 * one of its logs waxes it and it never rots; an axe scrapes the wax off again (the clock carries on from where it was).
 */
public final class TrunkRot {
	/** How long a fallen trunk lasts (real ms): Andy's pick, 12 hours. */
	static final long ROT_MS = 12L * 60 * 60 * 1000;
	/** How far through that moss grows on it (a Felled tree's bark comes off). */
	static final double GROWN_OVER = 2.0 / 3.0;
	/** How often (ticks) a lying tree of ours, and every settled and Felled tree, is looked at. */
	static final int LOOK = 200, LOOK_ALL = 1200;

	/** When a tree came down (real ms), kept on lying trees of ours and Felled's (a settled tree keeps its own). */
	static final AttachmentType<Long> SINCE = AttachmentRegistry.create(JaymosKingdoms.id("trunk_since"),
		builder -> builder.persistent(Codec.LONG));
	/** Waxed: it doesn't rot. */
	static final AttachmentType<Boolean> WAXED = AttachmentRegistry.create(JaymosKingdoms.id("trunk_waxed"),
		builder -> builder.persistent(Codec.BOOL));
	/** A Felled tree whose bark has come off. */
	static final AttachmentType<Boolean> GROWN = AttachmentRegistry.create(JaymosKingdoms.id("trunk_grown_over"),
		builder -> builder.persistent(Codec.BOOL));

	private TrunkRot() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % LOOK_ALL == 7) {
				settled(level);
				felled(level);
			}
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!(level instanceof ServerLevel server) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			SettledTrees.Kept kept = SettledTrees.kept(server, hit.getBlockPos());
			if (kept == null) {
				return InteractionResult.PASS;
			}
			ItemStack held = player.getItemInHand(hand);
			SettledTrees.Tree tree = kept.tree();
			if (held.is(Items.HONEYCOMB) && !tree.waxed()) {
				SettledTrees.change(kept.chunk(), tree.with(tree.since(), true, tree.mossy()));
				waxOn(server, player, hand, held, hit.getBlockPos());
				return InteractionResult.SUCCESS;
			}
			if (held.is(ItemTags.AXES) && tree.waxed()) {
				SettledTrees.change(kept.chunk(), tree.with(tree.since(), false, tree.mossy()));
				waxOff(server, player, hand, held, hit.getBlockPos());
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(level instanceof ServerLevel server) || player.isSpectator()
				|| !(entity instanceof FallingTree || FelledCompat.isTree(entity))) {
				return InteractionResult.PASS;
			}
			ItemStack held = player.getItemInHand(hand);
			BlockPos at = BlockPos.containing(hit == null ? entity.position() : hit.getLocation());
			if (held.is(Items.HONEYCOMB) && !waxed(entity)) {
				start(entity);
				entity.setAttached(WAXED, true);
				waxOn(server, player, hand, held, at);
				return InteractionResult.SUCCESS;
			}
			if (held.is(ItemTags.AXES) && waxed(entity)) {
				entity.removeAttached(WAXED);
				waxOff(server, player, hand, held, at);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	private static void waxOn(ServerLevel level, Player player, InteractionHand hand, ItemStack honeycomb, BlockPos at) {
		level.levelEvent(null, 3003, at, 0);
		honeycomb.consume(1, player);
	}

	private static void waxOff(ServerLevel level, Player player, InteractionHand hand, ItemStack axe, BlockPos at) {
		level.levelEvent(null, 3004, at, 0);
		level.playSound(null, at, SoundEvents.AXE_WAX_OFF.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
		axe.hurtAndBreak(1, player, hand);
	}

	/** Starts {@code tree}'s clock, if it hasn't started. */
	static void start(Entity tree) {
		if (!tree.hasAttached(SINCE)) {
			tree.setAttached(SINCE, System.currentTimeMillis());
		}
	}

	/** When {@code tree} came down (now, if it's not known). */
	static long since(Entity tree) {
		Long since = tree.getAttached(SINCE);
		return since == null ? System.currentTimeMillis() : since;
	}

	static boolean waxed(Entity tree) {
		return Boolean.TRUE.equals(tree.getAttached(WAXED));
	}

	/** A settled tree woken: it carries on its clock and its wax. */
	static void carry(Entity tree, long since, boolean waxed) {
		tree.setAttached(SINCE, since > 0L ? since : System.currentTimeMillis());
		if (waxed) {
			tree.setAttached(WAXED, true);
		}
	}

	private static double age(long since) {
		return since <= 0L ? 0.0 : (double)(System.currentTimeMillis() - since) / ROT_MS;
	}

	/** One of ours lying down, rotted through: it crumbles away and is gone (true). */
	static boolean lying(ServerLevel level, FallingTree tree, List<FallingTree.Piece> pieces) {
		if (waxed(tree)) {
			return false;
		}
		start(tree);
		if (age(since(tree)) < 1.0) {
			return false;
		}
		int i = 0;
		for (FallingTree.Piece p : pieces) {
			Vec3 at = tree.at(p);
			if (at != null && p.blockState().is(BlockTags.LOGS) && i++ % 2 == 0) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, p.blockState()), at.x, at.y, at.z, 6, 0.3, 0.3, 0.3, 0.02);
			}
		}
		level.playSound(null, tree.getX(), tree.getY(), tree.getZ(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.0F, 0.6F);
		tree.discard();
		return true;
	}

	/** Every settled tree in a loaded chunk: moss grows on it, then it rots away. */
	private static void settled(ServerLevel level) {
		for (SettledTrees.Kept kept : SettledTrees.all(level)) {
			SettledTrees.Tree tree = kept.tree();
			if (tree.since() <= 0L) {
				// (settled before trunks rotted: its clock starts now)
				SettledTrees.change(kept.chunk(), tree.with(System.currentTimeMillis(), tree.waxed(), tree.mossy()));
				continue;
			}
			if (tree.waxed()) {
				continue;
			}
			double age = age(tree.since());
			if (age >= 1.0) {
				rotAway(level, kept);
			} else if (age >= GROWN_OVER && !tree.mossy()) {
				for (SettledTrees.Log log : tree.logs()) {
					BlockPos above = log.pos().above();
					if (log.placed() != null && level.getBlockState(log.pos()) == log.placed() && level.getBlockState(above).isAir()) {
						level.setBlock(above, Blocks.MOSS_CARPET.defaultBlockState(), Block.UPDATE_ALL);
					}
				}
				SettledTrees.change(kept.chunk(), tree.with(tree.since(), false, true));
			}
		}
	}

	/** A settled tree rotted through: its logs (and the moss on them) crumble away, giving nothing. */
	private static void rotAway(ServerLevel level, SettledTrees.Kept kept) {
		SettledTrees.Tree tree = kept.tree();
		SettledTrees.forget(level, kept.chunk(), tree);
		int i = 0;
		for (SettledTrees.Log log : tree.logs()) {
			if (log.placed() == null || level.getBlockState(log.pos()) != log.placed()) {
				continue;
			}
			if (level.getBlockState(log.pos().above()).is(Blocks.MOSS_CARPET)) {
				level.setBlock(log.pos().above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			}
			level.setBlock(log.pos(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			if (i++ % 2 == 0) {
				Vec3 at = Vec3.atCenterOf(log.pos());
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, log.placed()), at.x, at.y, at.z, 6, 0.3, 0.3, 0.3, 0.02);
			}
		}
		level.playSound(null, BlockPos.containing(tree.at()), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.0F, 0.6F);
	}

	/** Every loaded Felled tree: its bark comes off, then it rots away. */
	private static void felled(ServerLevel level) {
		for (Entity tree : FelledCompat.trees(level)) {
			if (!tree.hasAttached(SINCE)) {
				start(tree);
				continue;
			}
			if (waxed(tree)) {
				continue;
			}
			double age = age(since(tree));
			if (age >= 1.0) {
				FelledCompat.crumble(level, tree);
			} else if (age >= GROWN_OVER && !Boolean.TRUE.equals(tree.getAttached(GROWN))) {
				FelledCompat.strip(level, tree);
				tree.setAttached(GROWN, true);
			}
		}
	}

	/** The stripped log of {@code log} (its own namespace's {@code stripped_<name>}, the way kept); null if there's none. */
	static @Nullable BlockState stripped(BlockState log) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(log.getBlock());
		if (id.getPath().startsWith("stripped_")) {
			return null;
		}
		Identifier strippedId = Identifier.fromNamespaceAndPath(id.getNamespace(), "stripped_" + id.getPath());
		Block block = BuiltInRegistries.BLOCK.getOptional(strippedId).orElse(null);
		if (block == null) {
			return null;
		}
		BlockState out = block.defaultBlockState();
		if (log.hasProperty(BlockStateProperties.AXIS) && out.hasProperty(BlockStateProperties.AXIS)) {
			out = out.setValue(BlockStateProperties.AXIS, log.getValue(BlockStateProperties.AXIS));
		}
		return out;
	}
}
