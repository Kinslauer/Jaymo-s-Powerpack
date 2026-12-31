package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.Conversations;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.GuardWatch;
import com.jaymoskingdoms.Pondering;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's stealth pick s1 (2026-12-17, from the Assassin's Creed AI video, where Shadows gets praised because its guards look
 * up): guards and camp folk look up properly. Before, anyone {@link Senses#ABOVE_FROM} blocks over a person was seen at half
 * range and anyone steeply above their look not at all, and a guard on his beat glanced up 25 degrees for a moment.
 * <ul>
 * <li><b>When</b>: a slow upward sweep at each stop of a guard's beat (his scan, {@link Pondering#lookingUp}); whenever they
 * hear something above them ({@link #heard}); and now and then when they stand about ({@link #EVERY_LEAST} to
 * {@link #EVERY_MOST} ticks, more often the higher your world tier, {@link StealthTiers}, and the more watchful they are,
 * {@link Watchfulness}).</li>
 * <li><b>What it does</b>: while looking up, someone on a roof or a wall ({@link #built}) within {@link #ROOFS} blocks is seen
 * at the usual range ({@link Senses#sight}). Cliffs, trees and anything further off stay as they were.</li>
 * </ul>
 * A person who fights ({@link GuardWatch#person}), awake, after no one and not searching or wary already.
 */
public final class LookUps {
	/** How long (ticks) a sweep takes, and how far up (degrees) and round (degrees either way) it goes. */
	static final int SWEEP_TICKS = 70;
	public static final float UP = 38.0F, ROUND = 70.0F;
	/** Something heard this far (blocks) over their eyes is above them. */
	static final double HEARD_ABOVE = 2.5;
	/** Standing about, they look up every this many ticks or so (before the world tier and their watchfulness). */
	static final int EVERY_LEAST = 500, EVERY_MOST = 900;
	/** Roofs and walls within this many blocks are seen at the usual range while they look up. */
	public static final double ROOFS = 16.0;
	/** How often (ticks) people standing about are looked over. */
	static final int CHECK = 20;

	/** One sweep: when it started and ends, the way it faces, and where it looks (a heard spot), if anywhere. */
	private static final class Sweep {
		long from, until, next;
		float yaw;
		@Nullable Vec3 at;
	}

	private static final Map<Mob, Sweep> SWEEPS = new WeakHashMap<>();

	private LookUps() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(LookUps::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SWEEPS.clear());
	}

	/** Whether {@code mob} is looking up just now (its own sweep, or a guard's scan at a stop). */
	public static boolean up(LivingEntity mob) {
		if (!(mob instanceof Mob m)) {
			return false;
		}
		Sweep s = SWEEPS.get(m);
		return s != null && m.level().getGameTime() < s.until || Pondering.lookingUp(m);
	}

	/**
	 * Whether {@code who} is up on something people built (a roof, a wall, a ledge of one) rather than the land itself: the
	 * block under their feet isn't earth, stone of the ground, sand, gravel, snow, leaves or a tree.
	 */
	public static boolean built(LivingEntity who) {
		BlockPos under = BlockPos.containing(who.getX(), who.getY() - 0.2, who.getZ());
		BlockState s = who.level().getBlockState(under);
		if (s.isAir()) {
			s = who.level().getBlockState(under.below());
		}
		return built(s);
	}

	/** Whether {@code s} is something people built (not earth, ground stone, sand, gravel, snow, ice, leaves or a tree). */
	static boolean built(BlockState s) {
		return !s.isAir() && !s.is(BlockTags.DIRT) && !s.is(BlockTags.BASE_STONE_OVERWORLD) && !s.is(BlockTags.BASE_STONE_NETHER) && !s.is(BlockTags.SAND)
			&& !s.is(BlockTags.LEAVES) && !s.is(BlockTags.LOGS) && !s.is(BlockTags.SNOW) && !s.is(net.minecraft.world.level.block.Blocks.GRAVEL)
			&& !s.is(BlockTags.TERRACOTTA) && !s.is(BlockTags.ICE);
	}

	/** {@code mob} heard something at {@code at}: well over its eyes, it looks up that way. */
	static void heard(Mob mob, Vec3 at) {
		if (at.y - mob.getEyeY() >= HEARD_ABOVE && free(mob)) {
			start(mob, at);
		}
	}

	/** May {@code mob} stop and look up now? */
	static boolean free(Mob mob) {
		return GuardWatch.person(mob) && mob.isAlive() && !mob.isSleeping() && !mob.isNoAi() && !Downed.isDowned(mob) && Senses.foeOf(mob) == null
			&& !Pondering.pondering(mob) && !Conversations.inTalk(mob);
	}

	/** (Andy's stealth pick m1) a searcher at a low roof looks up at it. */
	static void lookTo(Mob mob, Vec3 at) {
		if (free(mob)) {
			start(mob, at);
		}
	}

	private static void start(Mob mob, @Nullable Vec3 at) {
		Sweep s = SWEEPS.computeIfAbsent(mob, m -> new Sweep());
		long now = mob.level().getGameTime();
		if (now < s.until) {
			if (at != null) {
				s.at = at;
			}
			return;
		}
		s.from = now;
		s.until = now + SWEEP_TICKS;
		s.yaw = mob.getYHeadRot();
		s.at = at;
		if (at == null) {
			mob.getNavigation().stop();
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK != 0) {
			return;
		}
		// people standing about look up now and then
		Senses.tracks().forEach((mob, track) -> {
			if (mob.isRemoved() || !(mob.level() instanceof ServerLevel level) || !mob.getNavigation().isDone() || track.searching || track.heedLeft > 0
				|| !free(mob) || level.getNearestPlayer(mob, 48.0) == null) {
				return;
			}
			Sweep s = SWEEPS.computeIfAbsent(mob, m -> new Sweep());
			long now = level.getGameTime();
			if (s.next == 0L) {
				s.next = now + next(mob, level);
				return;
			}
			if (now >= s.next && now >= s.until) {
				s.next = now + next(mob, level);
				start(mob, null);
			}
		});
	}

	/** How long (ticks) till {@code mob} next looks up of its own accord. */
	private static long next(Mob mob, ServerLevel level) {
		double every = EVERY_LEAST + mob.getRandom().nextInt(EVERY_MOST - EVERY_LEAST + 1);
		every /= StealthTiers.sharp(level.getNearestPlayer(mob, 48.0));
		every /= Watchfulness.lookUps(mob);
		// ((Andy's stealth pick m3) on edge after a search, twice as often)
		every /= OnEdge.lookUps(mob);
		return Math.max(CHECK, Math.round(every));
	}

	/**
	 * At the start of its look control's tick (from {@link Pondering#steer}): looking up, where the head goes. True if it
	 * steered (the rest is left be this tick).
	 */
	public static boolean steer(Mob mob, LookControl look) {
		Sweep s = SWEEPS.get(mob);
		if (s == null || !(mob.level() instanceof ServerLevel)) {
			return false;
		}
		long now = mob.level().getGameTime();
		if (now >= s.until || Senses.foeOf(mob) != null) {
			return false;
		}
		if (s.at != null) {
			look.setLookAt(s.at.x, s.at.y, s.at.z, 10.0F, 10.0F);
			return true;
		}
		if (mob.getBrain().checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)) {
			mob.getBrain().eraseMemory(MemoryModuleType.LOOK_TARGET);
		}
		// slowly up, then along the roofline from one side to the other, then back down
		float t = (now - s.from) / (float) SWEEP_TICKS;
		float pitch = -UP * (t < 0.2F ? t / 0.2F : t > 0.85F ? (1.0F - t) / 0.15F : 1.0F);
		float yaw = s.yaw + ROUND * Mth.clamp((t - 0.2F) / 0.65F * 2.0F - 1.0F, -1.0F, 1.0F);
		Vec3 way = Vec3.directionFromRotation(pitch, yaw).scale(6.0);
		Vec3 eye = mob.getEyePosition();
		look.setLookAt(eye.x + way.x, eye.y + way.y, eye.z + way.z, 6.0F, 8.0F);
		return true;
	}
}
