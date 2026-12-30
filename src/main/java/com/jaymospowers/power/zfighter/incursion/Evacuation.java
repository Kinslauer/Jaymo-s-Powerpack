package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.power.zfighter.PatrolPost;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodLook;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Patrol at a falling world (Andy's pick, 2026-12-29: "squads get people out at falling worlds while the Farwatch hold the world up"). Where a player's
 * down on one with people on it, a lander comes in with three of them. They stand by it, the people hiding in the ruins run for it, and once it's full it
 * goes up; a while later there's another. Whoever they get off counts as off, as those a player carries do ({@link Ferry}).
 */
public final class Evacuation {
	// ---- tuning ----
	/** How many a lander takes, how many the Patrol get off one world at all (the rest are for whoever else brings a ship), and the times (ticks). */
	private static final int FULL = 6, THEIRS = Ferry.ALL / 2, EVERY = 20, AGAIN = 1500, STAYS = 4000, COMES = 60;
	private static final double LEAST = 14.0, MOST = 26.0, GETS_IN = 4.2, WALK = 0.95;
	private static final int LINES = 3;
	/** On those running for the Patrol's. */
	static final String LED = "jaymospowers_falling_led";

	/** One lander down on the one falling on a world: it, who came in it, and those on their way to it. */
	private static final class Lander {
		@Nullable PodEntity pod;
		@Nullable PathfinderMob man;
		final List<Mob> coming = new ArrayList<>();
		int aboard, until;
	}

	private static final Map<Integer, Lander> DOWN = new HashMap<>();
	private static final Map<Integer, Integer> NEXT = new HashMap<>();

	private Evacuation() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Evacuation::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DOWN.clear();
			NEXT.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % EVERY != 0) {
			return;
		}
		for (Incursion.State state : Incursion.all(server)) {
			if (state.on() && state.what() == Incursion.Kind.LIVING && Landing.level(server, state) instanceof ServerLevel level) {
				at(server, level, state, now);
			} else {
				Lander over = DOWN.remove(state.target());
				if (over != null && over.man != null && over.man.level() instanceof ServerLevel there) {
					PatrolPost.goes(there, over.man);
				}
			}
		}
	}

	private static void at(MinecraftServer server, ServerLevel level, Incursion.State state, int now) {
		int world = state.target();
		Lander lander = DOWN.get(world);
		if (lander == null) {
			ServerPlayer near = Landing.there(level, state).stream().filter(p -> p.onGround() && !p.isSpectator()).findAny().orElse(null);
			if (near != null && now >= NEXT.getOrDefault(world, 0) && Ferry.lifted(server, world) < THEIRS) {
				lands(level, near, world, now);
			}
			return;
		}
		PodEntity pod = lander.pod;
		if (pod == null) {
			// (still on its way)
			if (now > lander.until) {
				DOWN.remove(world);
			}
			return;
		}
		if (pod.isRemoved()) {
			DOWN.remove(world);
			return;
		}
		lander.coming.removeIf(one -> {
			if (!one.isAlive() || one.isRemoved()) {
				return true;
			}
			if (one.distanceTo(pod) > GETS_IN) {
				one.getNavigation().moveTo(pod, WALK);
				return false;
			}
			level.playSound(null, pod.getX(), pod.getY(), pod.getZ(), SoundEvents.IRON_DOOR_OPEN, SoundSource.NEUTRAL, 0.8F, 1.1F);
			one.discard();
			lander.aboard++;
			Falls.change(server, world, Falls.Fall::lift);
			return true;
		});
		boolean more = lander.aboard + lander.coming.size() < FULL && Ferry.lifted(server, world) + lander.coming.size() < THEIRS;
		if (now > lander.until || !more && lander.coming.isEmpty()) {
			// (full, or that's everybody)
			if (lander.man != null && !lander.man.isRemoved()) {
				PatrolPost.goes(level, lander.man);
			}
			lander.coming.forEach(Mob::discard);
			ZFighterPatrol.liftOff(level, pod);
			DOWN.remove(world);
			NEXT.put(world, now + AGAIN);
		} else if (more && now % COMES == 0) {
			Mob one = Ferry.comes(level, pod);
			if (one != null) {
				one.addTag(LED);
				lander.coming.add(one);
			}
		}
	}

	private static void lands(ServerLevel level, ServerPlayer near, int world, int now) {
		for (int i = 0; i < 8; i++) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0, r = Mth.lerp(level.getRandom().nextDouble(), LEAST, MOST);
			BlockPos ground = ZFighterSpace.surface(level, Mth.floor(near.getX() + Math.cos(a) * r), Mth.floor(near.getZ() + Math.sin(a) * r));
			if (ground == null || !level.canSeeSky(ground)) {
				continue;
			}
			Lander lander = new Lander();
			lander.until = now + 600;
			DOWN.put(world, lander);
			PodEntity pod = ZFighterPatrol.dropPod(level, ground, PodLook.LANDER, down -> {
				lander.pod = down;
				lander.until = level.getServer().getTickCount() + STAYS;
				Vec3 beside = ZFighterPatrol.beside(level, down, 0, 1);
				lander.man = PatrolPost.guard(level, beside, down.getYRot(), 2, 2, STAYS + 200);
				if (lander.man != null) {
					ZFighterKingdoms.say(lander.man, Component.translatable("talk.jaymospowers.patrol.falls." + level.getRandom().nextInt(LINES)), 0xFFFFFFFF, 48.0);
				}
			});
			// (cleared away with everything else there when it's over)
			pod.addTag(Landing.TAG);
			return;
		}
	}
}
