package com.jaymoskitchen.pw.freerun;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The marks a blade dug into a block leaves ({@link WeaponStab}, and the ground stab against knockback): cracks that
 * fade, chips of the block, the block's own dig sound, and metal on stone (a grindstone shriek and sparks) where the
 * block is one a pickaxe digs. Soft blocks (dirt, sand, gravel, leaves, wool) aren't cracked: the blade tears them out
 * ({@link #tear}), where the player may build.
 */
public final class BladeMarks {
	// ===== the knobs ================================================================================================
	/** A crack starts at this stage (0-9, how far dug) and fades one stage every this many ticks. */
	static final int CRACK_STAGE = 6, CRACK_STEP = 8;
	/** At most this many cracks fade at once (the oldest is cleared for a new one). */
	static final int MAX_CRACKS = 64;
	// ================================================================================================================

	private static final class Crack {
		final ServerLevel level;
		final BlockPos pos;
		final int id;
		int stage = CRACK_STAGE, ticks;

		Crack(ServerLevel level, BlockPos pos, int id) {
			this.level = level;
			this.pos = pos;
			this.id = id;
		}
	}

	private static final List<Crack> CRACKS = new ArrayList<>();
	/** The crack ids: below every entity id, so no breaker's own cracks are touched. */
	private static int nextId;
	private static boolean started;

	private BladeMarks() {
	}

	/** Start the fading (once, whichever move asks first: the wall stab or the ground stab). */
	public static void init() {
		if (started) {
			return;
		}
		started = true;
		ServerTickEvents.END_SERVER_TICK.register(BladeMarks::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> CRACKS.clear());
	}

	/** Whether the blade tears this block out instead of cracking it. */
	public static boolean soft(BlockState state) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(BlockTags.LEAVES)
			|| state.is(BlockTags.WOOL);
	}

	/** Whether the blade grinds metal on stone here: a block a pickaxe digs (sparks and a shriek). */
	public static boolean hard(BlockState state) {
		return state.is(BlockTags.MINEABLE_WITH_PICKAXE);
	}

	/**
	 * The blade has entered the block at {@code pos}: a soft one is torn out (where {@code player} may build), any other
	 * cracks, and the crack fades. Air and liquids take no mark.
	 */
	public static void mark(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || state.getCollisionShape(level, pos).isEmpty()) {
			return;
		}
		if (soft(state) && tear(player, pos)) {
			return;
		}
		crack(level, pos);
	}

	/** Tear out a soft block (it drops), if {@code player} may build there. Whether it was torn. */
	public static boolean tear(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		if (!player.mayBuild() || !level.mayInteract(player, pos) || player.blockActionRestricted(level, pos, player.gameMode())) {
			return false;
		}
		return level.destroyBlock(pos, true, player);
	}

	/** A crack in the block at {@code pos}, fading over {@code CRACK_STAGE * CRACK_STEP} ticks. */
	public static void crack(ServerLevel level, BlockPos pos) {
		for (Crack crack : CRACKS) {
			if (crack.level == level && crack.pos.equals(pos)) {
				crack.stage = CRACK_STAGE;
				crack.ticks = 0;
				level.destroyBlockProgress(crack.id, pos, crack.stage);
				return;
			}
		}
		if (CRACKS.size() >= MAX_CRACKS) {
			Crack old = CRACKS.remove(0);
			old.level.destroyBlockProgress(old.id, old.pos, -1);
		}
		Crack crack = new Crack(level, pos.immutable(), Integer.MIN_VALUE + (nextId++ & 0xFFFFF));
		CRACKS.add(crack);
		level.destroyBlockProgress(crack.id, crack.pos, crack.stage);
	}

	/** Chips of the block at {@code pos} flying off the blade at ({@code x}, {@code y}, {@code z}). */
	public static void chips(ServerLevel level, BlockPos pos, double x, double y, double z, int count) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return;
		}
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), x, y, z, count, 0.08, 0.08, 0.08, 0.12);
		if (hard(state)) {
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, Math.max(1, count / 2), 0.05, 0.05, 0.05, 0.15);
		}
	}

	/** The blade grinding the block at {@code pos}: its own dig sound, and a shriek of metal on stone where it's hard. */
	public static void grind(ServerLevel level, BlockPos pos, double x, double y, double z, float volume) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return;
		}
		SoundType sound = state.getSoundType();
		level.playSound(null, x, y, z, sound.getHitSound(), SoundSource.PLAYERS, sound.getVolume() * volume, sound.getPitch() * 0.9F);
		if (hard(state)) {
			level.playSound(null, x, y, z, SoundEvents.GRINDSTONE_USE, SoundSource.PLAYERS, 0.35F * volume,
				1.6F + level.getRandom().nextFloat() * 0.3F);
		}
	}

	private static void tick(MinecraftServer server) {
		Iterator<Crack> it = CRACKS.iterator();
		while (it.hasNext()) {
			Crack crack = it.next();
			if (++crack.ticks < CRACK_STEP) {
				continue;
			}
			crack.ticks = 0;
			crack.stage--;
			crack.level.destroyBlockProgress(crack.id, crack.pos, crack.stage < 0 ? -1 : crack.stage);
			if (crack.stage < 0) {
				it.remove();
			}
		}
	}
}
