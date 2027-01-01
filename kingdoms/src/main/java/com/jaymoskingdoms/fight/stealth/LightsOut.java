package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.GuardWatch;
import com.jaymoskingdoms.Lanterns;
import com.jaymoskingdoms.NightLights;
import com.jaymoskingdoms.Torches;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's stealth pick s3 (2026-12-17): lights going out. A lantern you snuff by hand ({@link Lanterns}) or a torch you snuff
 * (sneak and use it bare-handed, {@link #snuffTorch}) is noticed by a guard who can see where it was, within
 * {@link #RANGE} blocks, on his beat or by his post: he comes over to light it again ({@link #REACH}), then looks about
 * (the search a noise sends him on, {@link Senses#lure}, so he goes slow and wary, {@link Wariness}). One guard to a light.
 * A light put out longer than {@link #KEEP_TICKS} ago that nobody noticed is let be. Torches you snuff aren't on the
 * lamplighters' rounds ({@link Torches}): only a guard who saw it go out comes for it.
 */
public final class LightsOut {
	/** How often (ticks) the snuffed lights are looked over; how far (blocks) a guard notices one; how near he lights it. */
	static final int CHECK = 20;
	static final double RANGE = 16.0, REACH = 2.5;
	/** A light out this long (ticks) unnoticed is let be. */
	static final long KEEP_TICKS = 20L * 60 * 5;
	/** How loud (blocks) going to look counts as, against what else might draw him ({@link Senses#lure}). */
	static final double LOUDNESS = 6.0;

	/** A light put out: where, when, and who did it (if anyone). */
	private record Out(ResourceKey<Level> dim, BlockPos pos, long at, @Nullable UUID who) {
	}

	private static final List<Out> OUT = new ArrayList<>();
	private static final Map<Mob, Out> GOING = new WeakHashMap<>();

	private LightsOut() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(LightsOut::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OUT.clear();
			GOING.clear();
		});
	}

	/** {@code who} (if anyone) put out the light at {@code pos}. */
	public static void snuffed(ServerLevel level, BlockPos pos, @Nullable ServerPlayer who) {
		OUT.removeIf(o -> o.dim() == level.dimension() && o.pos().equals(pos));
		OUT.add(new Out(level.dimension(), pos.immutable(), level.getGameTime(), who == null ? null : who.getUUID()));
	}

	/** The lit torch {@code state} at {@code pos} is snuffed by {@code player}'s hand: a burnt torch, not on the lamplighters' rounds. */
	public static void snuffTorch(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
		Torches.snuff(level, pos, state);
		level.playSound(null, pos, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 1.0F, 1.0F);
		level.sendParticles(ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 0.7, pos.getZ() + 0.5, 3, 0.03, 0.03, 0.03, 0.005);
		snuffed(level, pos, player);
	}

	/** Still dark: a snuffed lantern, or a burnt torch. */
	private static boolean dark(BlockState state) {
		return Lanterns.snuffed(state) || state.is(Torches.BURNT_TORCH) || state.is(Torches.BURNT_WALL_TORCH);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK != 0) {
			return;
		}
		// the guards on their way: there, they light it
		for (Iterator<Map.Entry<Mob, Out>> it = GOING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Out> e = it.next();
			Mob guard = e.getKey();
			Out out = e.getValue();
			ServerLevel level = server.getLevel(out.dim());
			if (level == null || guard.isRemoved() || !guard.isAlive() || guard.level() != level || Senses.foeOf(guard) != null) {
				it.remove();
				continue;
			}
			BlockState state = level.getBlockState(out.pos());
			if (!dark(state)) {
				it.remove();
				OUT.remove(out);
				continue;
			}
			if (guard.position().distanceTo(Vec3.atCenterOf(out.pos())) <= REACH + 1.0) {
				guard.getLookControl().setLookAt(Vec3.atCenterOf(out.pos()));
				if (Lanterns.snuffed(state)) {
					Lanterns.unsnuff(level, out.pos(), state);
				} else {
					Torches.relight(level, out.pos(), state);
				}
				level.playSound(null, out.pos(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.NEUTRAL, 0.8F, 1.0F);
				it.remove();
				OUT.remove(out);
			}
		}
		for (Iterator<Out> it = OUT.iterator(); it.hasNext();) {
			Out out = it.next();
			ServerLevel level = server.getLevel(out.dim());
			if (level == null || level.getGameTime() - out.at() > KEEP_TICKS || !level.isLoaded(out.pos()) || !dark(level.getBlockState(out.pos()))) {
				it.remove();
				continue;
			}
			if (GOING.containsValue(out)) {
				continue;
			}
			Vec3 at = Vec3.atCenterOf(out.pos());
			Mob seer = null;
			double best = Double.MAX_VALUE;
			for (Mob guard : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(out.pos()).inflate(RANGE),
				m -> Footsteps.guard(m) && GuardWatch.watching(m) && !GOING.containsKey(m))) {
				double d = guard.distanceToSqr(at);
				if (d < best && d <= RANGE * RANGE && sees(level, guard, out.pos())) {
					best = d;
					seer = guard;
				}
			}
			if (seer != null) {
				if (seer instanceof PathfinderMob pm && NightLights.ambient(level, seer.blockPosition()) < NightLights.CLEAR) {
					NightLights.lightUp(level, pm);
				}
				// a light on the ground before it, so he walks to where he can reach it and looks about after
				if (Senses.lure(seer, at, out.who(), LOUDNESS)) {
					GOING.put(seer, out);
				}
			}
		}
	}

	/** {@code guard} can see the block at {@code pos} (nothing solid between, facing near enough its way). */
	private static boolean sees(ServerLevel level, Mob guard, BlockPos pos) {
		Vec3 eye = guard.getEyePosition();
		Vec3 to = Vec3.atCenterOf(pos);
		Vec3 way = to.subtract(eye);
		if (way.lengthSqr() > 1.0E-4 && guard.getViewVector(1.0F).dot(way.normalize()) < Senses.HUMANOID_VIEW_COS) {
			return false;
		}
		BlockHitResult hit = level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, guard));
		return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
	}
}
