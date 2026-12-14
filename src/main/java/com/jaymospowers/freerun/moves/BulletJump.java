package com.jaymospowers.freerun.moves;

import com.jaymospowers.aether.gear.ArmorAbilities;
import com.jaymospowers.baubles.artifacts.ArtifactBaubles;
import com.jaymospowers.baubles.artifacts.ArtifactEffects;
import com.jaymospowers.core.Agility;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.jump.PowerJump;
import com.jaymospowers.freerun.Freerun;
import com.jaymospowers.stamina.Feathers;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The bullet jump (Andy, 2026-12-14: "players with a double jump should be able to consume the mid air jump to bullet
 * jump off of the ground for a quicker but shorter distance ... high agility characters with no double jump should get
 * this too"). Jump, and press Jump again while still rising off the ground (within {@code BulletJumpClient.WINDOW}
 * ticks, before any air jump takes a press), or Jump out of a slide: the body shoots off the way you look, up, level or
 * down at a slant, fast and low, and lands sooner than a jump and a double jump would. It spends the air jump you would
 * have had ({@link #source}): a power's (or the Draught of Mettle's), a Sorcerer's, a core power's step, the gravitite
 * set's or a cloud in a bottle's, in that order, so that one is gone till you touch down; with none of those, Agility
 * of {@link #AGILITY} or more gives it for free.
 * <p>
 * The client throws the body ({@code BulletJumpClient}); here it pays {@link #COST} feathers, keeps which air jump it
 * spent until the landing ({@link #used}: {@code PowerJump} and {@code CoreMotion} count it), and shows it: the power's
 * own air-jump burst under the feet, else a puff of air, and the dart pose ({@link RunMoves#BULLET_JUMP}).
 */
public final class BulletJump {
	// ===== the knobs ================================================================================================
	/** Feathers a bullet jump costs (a long jump's). */
	public static final int COST = 3;
	/** Agility points that give it with no air jump to spend (Kingdoms' Agility; a standing backflip needs 20). */
	public static final int AGILITY = 40;
	/** The launch along the look (blocks a tick, times Agility's factor), and the lift kept between these (a jump is 0.42). */
	public static final double SPEED = 0.9, UP_BIAS = 0.22, MIN_UP = 0.18, MAX_UP = 0.62;
	/** Out of a slide it goes a little faster. */
	public static final double SLIDE_BOOST = 1.1;
	/** How long the body shows the dart (ticks). */
	public static final int POSE_TICKS = 12;
	/** Server: at most one this often (ticks). */
	static final int GAP_TICKS = 8;
	/** Server: the spent air jump outlives standing for this long after the launch (the launch is made from the ground). */
	static final int GRACE_TICKS = 6;
	// ================================================================================================================

	/** Which air jump a bullet jump spent: none (Agility's), a power's, a Sorcerer's, a core power's step, gravitite's, a cloud's. */
	public static final int AGILE = 0, POWER = 1, SORCERER = 2, STEP = 3, GRAVITITE = 4, CLOUD = 5;

	private record Spent(int source, long at) {
	}

	private static final Map<UUID, Spent> USED = new HashMap<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private static @Nullable MethodHandle sorcerer;
	private static boolean looked;

	private BulletJump() {
	}

	/** From {@code RunMoves.init}. */
	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (USED.isEmpty()) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Spent spent = USED.get(player.getUUID());
				if (spent != null && grounded(player) && player.level().getGameTime() - spent.at() > GRACE_TICKS) {
					USED.remove(player.getUUID());
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			USED.remove(handler.getPlayer().getUUID());
			LAST.remove(handler.getPlayer().getUUID());
		});
	}

	/** The server stopped: the next world opened has its own clock. */
	static void forget() {
		USED.clear();
		LAST.clear();
	}

	/** Whether {@code player}'s last bullet jump spent their {@code source} air jump and they haven't touched down since. */
	public static boolean used(Player player, int source) {
		Spent spent = USED.get(player.getUUID());
		return spent != null && spent.source() == source;
	}

	/**
	 * Which air jump a bullet jump would spend for {@code player} (either side): {@link #POWER} and the rest in order,
	 * {@link #AGILE} with none but enough Agility, or -1 if they can't bullet jump.
	 */
	public static int source(Player player) {
		if (PowerJump.kindOf(player) != PowerJump.NONE || com.jaymospowers.alchemy.picks.MettleDraught.active(player)) {
			return POWER;
		}
		if (sorcerer(player)) {
			return SORCERER;
		}
		if (Powers.of(player) != null) {
			return STEP;
		}
		if (ArmorAbilities.gravitite(player)) {
			return GRAVITITE;
		}
		if (ArtifactEffects.wears(player, ArtifactBaubles.CLOUD_IN_A_BOTTLE)) {
			return CLOUD;
		}
		return Agility.points(player) >= AGILITY ? AGILE : -1;
	}

	/** The launch for {@code player} along {@code look} (either side): fast and low, never into the ground. */
	public static Vec3 launch(Player player, Vec3 look, boolean fromSlide) {
		double speed = SPEED * Agility.factor(player) * (fromSlide ? SLIDE_BOOST : 1.0);
		double up = Math.clamp(look.y * speed + UP_BIAS, MIN_UP, MAX_UP);
		return new Vec3(look.x * speed, up, look.z * speed);
	}

	static void launched(ServerPlayer player, int asked) {
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		int source = source(player);
		if (last != null && now - last < GAP_TICKS || source < 0 || asked != source || player.isSpectator() || player.isInWater()
			|| player.getAbilities().flying || !Freerun.canMove(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (!Feathers.spend(player, COST)) {
			return;
		}
		LAST.put(player.getUUID(), now);
		if (LAST.size() > 256) {
			LAST.entrySet().removeIf(e -> now - e.getValue() > 1200L);
		}
		if (source != AGILE) {
			USED.put(player.getUUID(), new Spent(source, now));
		}
		player.resetFallDistance();
		RunMoves.pose(player, RunMoves.BULLET_JUMP);
		Vec3 feet = player.position();
		byte kind = PowerJump.kindOf(player);
		if (source == POWER && kind != PowerJump.NONE) {
			// the power's own air jump goes off under the feet (Arsenal's rift, Chrono's remnant, Wind's gust...)
			PowerJump.burst(player, kind);
		} else {
			level.sendParticles(ParticleTypes.CLOUD, feet.x, feet.y + 0.1, feet.z, 6, 0.25, 0.05, 0.25, 0.04);
		}
		level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.45F, 1.35F);
		level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.BREEZE_JUMP, SoundSource.PLAYERS, 0.35F, 1.2F);
		player.addTag(Freerun.XP_TAG);
	}

	private static boolean grounded(Player player) {
		return player.onGround() || player.isInWater() || player.isInLava() || player.getAbilities().flying || player.isPassenger()
			|| player.onClimbable();
	}

	/** Kingdoms' sorcerer jump (looked up by name: Kingdoms is a separate mod). */
	private static boolean sorcerer(Player player) {
		if (!looked) {
			looked = true;
			try {
				sorcerer = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskingdoms.SorcererJump"), "has",
					MethodType.methodType(boolean.class, Player.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				sorcerer = null;
			}
		}
		try {
			return sorcerer != null && (boolean)sorcerer.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}
}
