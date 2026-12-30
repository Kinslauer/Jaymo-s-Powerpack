package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The lamps in the Well, one for every world (Andy's picks, 2026-12-30): the lamp of a world that's lost is out, and a clerk stands by it; the lamp of one that
 * something's falling on gutters. When a world starts to fall the bells ring through the hold, and everybody gets up from their desks
 * ({@link HoldCrowd#alarm}).
 */
public final class HoldLamps {
	private static final int LOOKS = 20;
	/** How long the bells ring (ticks), how often (ticks), and how far they're heard (as a sound's loudness). */
	static final int RINGS = 20 * 40;
	private static final int STROKES = 24;
	private static final float LOUD = 12.0F;
	private static final String KEY = "hold.jaymospowers.lamp.";

	/** Whose lamps the first of them are: home's, and each far world's (but for the days to come, which are ours). */
	static final int[] WORLDS = worlds();

	/** The worlds that were falling, and that were lost, when it last looked; null before it has. */
	private static @Nullable Set<Integer> fell, lost;
	private static int rings, tolls;

	private HoldLamps() {
	}

	private static int[] worlds() {
		List<Integer> worlds = new ArrayList<>(List.of(SpaceFlight.HOME));
		for (int i = 0; i < ZFighterSpace.DESTS.length; i++) {
			if (ZFighterSpace.DESTS[i].kind() != ZFighterSpace.Kind.FUTURE) {
				worlds.add(i);
			}
		}
		return worlds.stream().mapToInt(Integer::intValue).toArray();
	}

	static void forget() {
		fell = null;
		lost = null;
		rings = 0;
		tolls = 0;
	}

	/** What {@code world} is called. */
	static Component name(int world) {
		return Component.translatable("space.jaymospowers.dest." + (world == SpaceFlight.HOME ? "home" : ZFighterSpace.DESTS[world].key()));
	}

	/** Which of {@link HoldPlan#niches} is {@code world}'s. */
	static int lamp(int world) {
		for (int i = 0; i < WORLDS.length; i++) {
			if (WORLDS[i] == world) {
				return i;
			}
		}
		return 0;
	}

	/** The world whose lamp went out first of those that are out, or {@link Incursion#NONE}. */
	static int out(MinecraftServer server) {
		for (int world : WORLDS) {
			if (LostWorlds.is(server, world)) {
				return world;
			}
		}
		return Incursion.NONE;
	}

	/** Whether {@code pos} is a lamp in the Well's wall. */
	static boolean is(Level level, BlockPos pos) {
		int x = pos.getX(), y = pos.getY() - HoldLand.BASE, z = pos.getZ();
		double off = Math.sqrt(x * x + z * z);
		return Math.floorMod(y, HoldPlan.STOREY) == 3 && y > HoldPlan.WELL_FLOOR + HoldPlan.STOREY && y < HoldPlan.WELL_TOP + HoldPlan.STOREY && off > HoldPlan.WELL - 0.5 && off < HoldPlan.WELL + 2.0
			&& (level.getBlockState(pos).is(Blocks.SHROOMLIGHT) || level.getBlockState(pos).is(Blocks.COAL_BLOCK));
	}

	/** {@code player} looks closely at the lamp at {@code pos}: whose it is, if they've been there or it's gone. */
	static void use(ServerPlayer player, BlockPos pos) {
		MinecraftServer server = player.level().getServer();
		int at = -1;
		List<int[]> niches = HoldLand.plan().niches();
		for (int i = 0; i < niches.size(); i++) {
			int[] niche = niches.get(i);
			if (FarwatchHold.pos(niche[0], niche[1], niche[2]).equals(pos)) {
				at = i;
			}
		}
		Component words;
		if (at < 0 || at >= WORLDS.length) {
			words = Component.translatable(KEY + "far").withStyle(ChatFormatting.GOLD);
		} else {
			int world = WORLDS[at];
			boolean out = LostWorlds.is(server, world), known = world == SpaceFlight.HOME || (ZFighterSpace.readCharts(player) & 1 << world) != 0;
			String how = out ? "out" : Incursion.state(server, world).on() ? "falls" : known ? "lit" : "strange";
			words = Component.translatable(KEY + how, name(world)).withStyle(out ? ChatFormatting.GRAY : how.equals("falls") ? ChatFormatting.RED : ChatFormatting.GOLD);
		}
		player.sendOverlayMessage(words);
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server, ServerLevel hold, int now) {
		if (now % LOOKS == 0) {
			looks(server, hold, now);
		}
		if (rings > 0 && --rings % STROKES == 0) {
			stroke(hold, 0.9F);
		}
		if (tolls > 0 && --tolls % (STROKES * 3) == 0) {
			stroke(hold, 0.5F);
		}
	}

	private static void stroke(ServerLevel hold, float pitch) {
		if (!hold.players().isEmpty()) {
			BlockPos at = FarwatchHold.pos(0, HoldPlan.STOREY * 2, 0);
			hold.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, LOUD, pitch);
			hold.playSound(null, at, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, LOUD * 0.5F, pitch);
		}
	}

	private static void looks(MinecraftServer server, ServerLevel hold, int now) {
		Set<Integer> falling = new HashSet<>(), gone = new HashSet<>();
		for (int world : WORLDS) {
			if (Incursion.state(server, world).on()) {
				falling.add(world);
			}
			if (LostWorlds.is(server, world)) {
				gone.add(world);
			}
		}
		if (fell != null && lost != null) {
			for (int world : falling) {
				if (!fell.contains(world)) {
					rings = RINGS;
					HoldCrowd.alarm(hold, now, world);
				}
			}
			if (!lost.containsAll(gone)) {
				rings = 0;
				tolls = STROKES * 3 * 7;
			}
		}
		fell = falling;
		lost = gone;
		if (hold.players().isEmpty()) {
			return;
		}
		List<int[]> niches = HoldLand.plan().niches();
		for (int i = 0; i < Math.min(WORLDS.length, niches.size()); i++) {
			int[] niche = niches.get(i);
			BlockPos at = FarwatchHold.pos(niche[0], niche[1], niche[2]);
			if (!Loaded.made(hold, at)) {
				continue;
			}
			boolean out = gone.contains(WORLDS[i]), gutters = falling.contains(WORLDS[i]);
			boolean lit = !out && (!gutters || now / LOOKS % 3 != 0);
			BlockState is = hold.getBlockState(at);
			// (only ever one of the two: whatever else somebody has put there stays)
			if (lit && is.is(Blocks.COAL_BLOCK) || !lit && is.is(Blocks.SHROOMLIGHT)) {
				hold.setBlockAndUpdate(at, (lit ? Blocks.SHROOMLIGHT : Blocks.COAL_BLOCK).defaultBlockState());
			}
			if (out || gutters && !lit) {
				HoldPlan.Spot by = HoldPlan.before(niche);
				double x = at.getX() + 0.5 + (by.x() - at.getX() - 0.5) * 0.3, z = at.getZ() + 0.5 + (by.z() - at.getZ() - 0.5) * 0.3;
				hold.sendParticles(ParticleTypes.SMOKE, x, at.getY() + 0.6, z, out ? 1 : 6, 0.1, 0.1, 0.1, 0.01);
			}
		}
	}
}
