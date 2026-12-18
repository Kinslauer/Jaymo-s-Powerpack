package com.jaymoskingdoms.sailing;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * (siege-wall-wear) Walls crack before they break. A siege engine's shot (a trebuchet's or a mangonel's stone, a wall or
 * siege gun's ball or shell, a mortar's) only cracks a built block the first time it's hit; the block gives way on a later
 * hit. Timber and other light blocks take {@link #LIGHT_HITS}, stone and anything as tough {@link #STONE_HITS}. Loose
 * ground, growth and the flimsiest blocks (glass, wool) still go at once, and ship guns, hand guns and powder are as
 * before. The cracks show as the game's digging cracks, deeper with each hit, and are forgotten (and mend) when nothing
 * has hit the block for {@link #FORGET} ticks. Not saved: a restart mends them.
 */
final class WallWear {
	/** Hits that bring down timber and other light blocks; stone (blast resistance of {@link Bombardment#HEAVY} or more). */
	static final int LIGHT_HITS = 2, STONE_HITS = 3;
	/** Below this blast resistance a block doesn't crack, it just goes (glass, wool, leaves' kin). */
	static final float FLIMSY = 1.0F;
	/** Untouched this long (five minutes), a crack is forgotten. */
	static final int FORGET = 6000;
	/** The client forgets a crack it hasn't heard of for 400 ticks, so each is sent again this often. */
	static final int RESEND = 300;
	/** The most cracked blocks kept in one world; past it a hit simply breaks, as before. */
	static final int MOST = 4000;

	private static final class Wear {
		final int id;
		final Block block;
		int hits, shot;
		long at, sent;

		Wear(int id, Block block) {
			this.id = id;
			this.block = block;
		}
	}

	private static final Map<ServerLevel, Map<Long, Wear>> WEAR = new HashMap<>();
	/** Crack ids, below every entity id and clear of Kitchen's blade cracks. */
	private static int nextId;

	private WallWear() {
	}

	/**
	 * Shot {@code shot} (the projectile's entity id) hits the built block at {@code pos}: true if it breaks now, false if it
	 * only cracks (or this shot already cracked it once). Loose ground and flimsy blocks always break.
	 */
	static boolean hit(ServerLevel level, BlockPos pos, BlockState state, int shot) {
		float res = state.getBlock().getExplosionResistance();
		if (shot == 0 || res < FLIMSY) {
			return true;
		}
		int needed = res >= Bombardment.HEAVY ? STONE_HITS : LIGHT_HITS;
		Map<Long, Wear> here = WEAR.computeIfAbsent(level, l -> new HashMap<>());
		long key = pos.asLong();
		Wear wear = here.get(key);
		if (wear != null && wear.block != state.getBlock()) {
			level.destroyBlockProgress(wear.id, pos, -1);
			here.remove(key);
			wear = null;
		}
		if (wear == null) {
			if (here.size() >= MOST) {
				return true;
			}
			wear = new Wear(Integer.MIN_VALUE + 0x100000 + (nextId++ & 0xFFFFF), state.getBlock());
			here.put(key, wear);
		}
		long now = level.getGameTime();
		if (wear.shot == shot) {
			// (a ball's breach and its crater are one hit)
			return false;
		}
		wear.shot = shot;
		wear.at = now;
		if (++wear.hits >= needed) {
			level.destroyBlockProgress(wear.id, pos, -1);
			here.remove(key);
			return true;
		}
		wear.sent = now;
		level.destroyBlockProgress(wear.id, pos, stage(wear.hits, needed));
		if (level.getRandom().nextFloat() < 0.25F) {
			level.playSound(null, pos, state.getSoundType().getHitSound(), SoundSource.BLOCKS, 1.0F, 0.6F + level.getRandom().nextFloat() * 0.2F);
		}
		return false;
	}

	/** The block at {@code pos} was taken: its crack goes with it. */
	static void gone(ServerLevel level, BlockPos pos) {
		Map<Long, Wear> here = WEAR.get(level);
		if (here == null || here.isEmpty()) {
			return;
		}
		Wear wear = here.remove(pos.asLong());
		if (wear != null) {
			level.destroyBlockProgress(wear.id, pos, -1);
		}
	}

	/** How deep the crack shows after {@code hits} of {@code needed}: 0 to 9. */
	static int stage(int hits, int needed) {
		return Math.min(9, hits * 10 / needed + 2);
	}

	static void tick(MinecraftServer server) {
		if (WEAR.isEmpty() || server.getTickCount() % 20 != 0) {
			return;
		}
		for (Iterator<Map.Entry<ServerLevel, Map<Long, Wear>>> levels = WEAR.entrySet().iterator(); levels.hasNext();) {
			Map.Entry<ServerLevel, Map<Long, Wear>> entry = levels.next();
			ServerLevel level = entry.getKey();
			long now = level.getGameTime();
			for (Iterator<Map.Entry<Long, Wear>> it = entry.getValue().entrySet().iterator(); it.hasNext();) {
				Map.Entry<Long, Wear> e = it.next();
				Wear wear = e.getValue();
				BlockPos pos = BlockPos.of(e.getKey());
				boolean loaded = level.isLoaded(pos);
				if (now - wear.at > FORGET || loaded && level.getBlockState(pos).getBlock() != wear.block) {
					level.destroyBlockProgress(wear.id, pos, -1);
					it.remove();
				} else if (loaded && now - wear.sent >= RESEND) {
					wear.sent = now;
					BlockState state = level.getBlockState(pos);
					int needed = state.getBlock().getExplosionResistance() >= Bombardment.HEAVY ? STONE_HITS : LIGHT_HITS;
					level.destroyBlockProgress(wear.id, pos, stage(wear.hits, needed));
				}
			}
			if (entry.getValue().isEmpty()) {
				levels.remove();
			}
		}
	}

	static void clear() {
		WEAR.clear();
	}
}
