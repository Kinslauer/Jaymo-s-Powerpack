package com.jaymoskitchen.pw.fishing.life;

import com.jaymoskitchen.pw.fishing.FishBites;
import com.jaymoskitchen.pw.fishing.Species;
import com.jaymoskitchen.pw.fishing.mixin.AvoidGoalAccess;
import com.jaymoskitchen.pw.mixin.MobGoalsAccessor;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fish that live (Andy: "Can we rework the oceans and fishing ... i dont see fish swimming to bread"). Every fish, the game's own,
 * ours and any mod's, gets the same ways as it loads ({@link #appeared}):
 * <ul>
 * <li>it comes to food thrown in the water and nips it away ({@link FeedGoal}, {@link FishFood});</li>
 * <li>it no longer flees everyone in sight: someone running by, wading fast, falling in or landing a hook among them scatters it for
 * a moment ({@link StartleGoal}), and someone walking, sneaking or sitting still doesn't;</li>
 * <li>it shows at the top: gulping ({@link GulpGoal}), leaping ({@link LeapGoal}), or grubbing below with its bubbles bursting above
 * ({@link GrubGoal}), most at dawn and dusk and before rain ({@link Liveliness}).</li>
 * </ul>
 * None of it is thought about unless a player is near enough to see ({@link #WATCHED}). Sharks of other mods that aren't fish to
 * the game only come to meat. After Hands On Fishing by Pocky (MIT, licenses/hands-on-fishing), whose fish live so.
 */
public final class FishLife {
	/** Fish do any of this only with a player this near (blocks). */
	static final double WATCHED = 40.0;
	/** Players are looked at this often (ticks). */
	private static final int LOOK_EVERY = 4;
	/** What scatters fish, and how far off (blocks): running by, wading, falling in, a boat at speed, a hook landing. */
	static final double RUN = 6.0, WADE = 5.0, FALL_IN = 7.0, BOAT = 5.0, HOOK = 3.5;
	/** How fast is running, wading and boating (blocks a tick), and falling in (down). */
	private static final double RUN_SPEED = 0.15, WADE_SPEED = 0.07, BOAT_SPEED = 0.15, FALL_SPEED = 0.2;

	/** What a player was doing at the last look: where, whether in the water, and the hook already seen to land. */
	private record Seen(Vec3 at, boolean wet, int hook) {
	}

	private static final Map<UUID, Seen> SEEN = new HashMap<>();

	private FishLife() {
	}

	public static void init() {
		FishCues.init();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof ItemEntity item) {
				FishFood.appeared(item);
			} else if (entity instanceof Mob mob) {
				appeared(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				FishFood.leave(mob);
				FishMind.forget(mob);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(FishLife::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SEEN.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FishFood.clear();
			FishMind.clear();
			SEEN.clear();
		});
	}

	private static void appeared(Mob mob) {
		boolean fish = FishMind.lives(mob);
		int kind = FishBites.kindOf(mob);
		Species sp = Species.of(kind);
		if (sp == null || sp.lava() || !fish && kind != Species.SHARK.kind()) {
			return;
		}
		GoalSelector goals = ((MobGoalsAccessor) mob).jaymoskitchen$goals();
		if (goals.getAvailableGoals().stream().anyMatch(g -> g.getGoal() instanceof FeedGoal)) {
			return;
		}
		goals.addGoal(2, new FeedGoal(mob));
		if (!fish) {
			return;
		}
		goals.removeAllGoals(g -> g instanceof AvoidEntityGoal<?> avoid && ((AvoidGoalAccess) avoid).jaymoskitchen$avoids() == Player.class);
		goals.addGoal(1, new StartleGoal(mob));
		goals.addGoal(1, new StrandedGoal(mob));
		goals.addGoal(3, new HomeGoal(mob));
		boolean bottom = sp.depth == Species.Depth.BOTTOM;
		if (bottom && !sp.sharkish()) {
			goals.addGoal(3, new GrubGoal(mob));
		}
		if (!sp.sharkish() && (!sp.predator() || sp.depth == Species.Depth.SURFACE) && (!bottom || sp == Species.CARP)) {
			goals.addGoal(3, new GulpGoal(mob));
		}
		if (!bottom || sp == Species.CARP || sp == Species.WHITE_STURGEON) {
			goals.addGoal(3, new LeapGoal(mob, sp.predator()));
		}
	}

	/** Whether a player is near enough to {@code at} to see what a fish there does. */
	static boolean watched(ServerLevel level, Vec3 at) {
		return level.getNearestPlayer(at.x, at.y, at.z, WATCHED, false) != null;
	}

	private static void tick(MinecraftServer server) {
		FishMind.applyTilts();
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			look(player.level(), player);
		}
	}

	/** Whether what {@code player} is doing scatters the fish by them. */
	private static void look(ServerLevel level, ServerPlayer player) {
		FishingHook hook = player.fishing;
		int landed = hook != null && hook.isInWater() ? hook.getId() : -1;
		Seen now = new Seen(player.position(), player.isInWater(), landed);
		@Nullable Seen was = SEEN.put(player.getUUID(), now);
		if (was == null || player.isSpectator()) {
			return;
		}
		if (landed != -1 && landed != was.hook) {
			StartleGoal.at(level, hook.position(), HOOK);
		}
		Vec3 moved = now.at.subtract(was.at).scale(1.0 / LOOK_EVERY);
		double across = moved.horizontalDistance();
		if (across > 3.0) {
			// a teleport: no one ran
			return;
		}
		if (player.getVehicle() instanceof AbstractBoat) {
			if (across > BOAT_SPEED) {
				StartleGoal.at(level, now.at, BOAT);
			}
		} else if (now.wet && !was.wet && -moved.y > FALL_SPEED) {
			StartleGoal.at(level, now.at, FALL_IN);
		} else if (now.wet && !player.isCrouching() && across > WADE_SPEED) {
			StartleGoal.at(level, now.at, WADE);
		} else if (!now.wet && player.isSprinting() && player.onGround() && across > RUN_SPEED) {
			StartleGoal.at(level, now.at, RUN);
		}
	}
}
