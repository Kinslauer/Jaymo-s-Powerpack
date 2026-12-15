package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.core.wounds.BodyPlan;
import com.jaymoskitchen.pw.core.wounds.Downed;
import com.jaymoskitchen.pw.core.wounds.Wounds;
import com.jaymoskitchen.pw.power.darktide.DarktideStatus;
import com.jaymoskitchen.pw.stamina.Feathers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Working the foe's blade and hand, from Hellish Quart (Andy's picks, 2026-12-12; the game's ideas only):
 * <ul>
 * <li><b>The beat</b> (Kalkstein's schiavona knocking a blade aside; two long guards swiping each other's points away):
 * with the guard key (F) held, a tap of attack with a weapon in hand, at an armed foe in front past the shove's reach
 * ({@link Shove#REACH}) and inside {@link #REACH}, knocks their blade aside: their guard is open for {@link #OPEN}
 * seconds, and a blow they had started is knocked off its line ({@link Bash#interrupt}). Nearer, the tap is still the
 * shove. A veteran ({@link GuardStances#veteran}) beats your blade too, now and then, and follows it with a blow
 * ({@link Tempo#answer}).</li>
 * <li><b>The hand check</b> (the hand push up close): a shove ({@link Shove#strike}, the Shove key, F and a tap, an NPC's
 * shove) by someone armed at an armed foe inside {@link #HAND_RANGE} takes the foe's sword hand instead of pushing the
 * body: their guard is open {@link #HAND_OPEN} seconds, and an NPC is held, unable to strike, for up to
 * {@link #HAND_HOLD} ticks. A dodge back breaks free at once ({@link #brokeFree}); a held veteran steps back out of it
 * now and then ({@link #NPC_BREAK_CHANCE} a tick).</li>
 * </ul>
 */
public final class Beat {
	// ===== the knobs ================================================================================================
	/** How far a beat reaches (blocks from the eyes to the foe's body), and how wide round the front (degrees). */
	public static final double REACH = 4.0, ANGLE = 40.0;
	/** Seconds a beaten guard stays open. */
	public static final float OPEN = 1.0F;
	/** Feathers a beat costs, and ticks before the next. */
	public static final int FEATHERS = 2, COOLDOWN = 20;
	/** The hand check: inside this far (blocks), the seconds the guard is open, and the most ticks the hand is held. */
	public static final double HAND_RANGE = 1.7;
	public static final float HAND_OPEN = 1.2F;
	public static final int HAND_HOLD = 24;
	/** A held foe further than this from the one holding is free. */
	public static final double HAND_LET_GO = 3.2;
	/** NPCs: a veteran beats at this chance each look ({@link #NPC_SCAN} ticks apart), then waits {@link #NPC_GAP} ticks. */
	public static final float NPC_CHANCE = 0.12F;
	public static final int NPC_SCAN = 5, NPC_GAP = 80;
	/** A veteran held by the hand steps back out of it at this chance a tick, and how hard (blocks a tick). */
	public static final float NPC_BREAK_CHANCE = 0.08F;
	public static final double BREAK_STEP = 0.45;
	// ================================================================================================================

	private record Held(LivingEntity by, long until) {
	}

	private static final Map<UUID, Long> LAST = new HashMap<>();
	private static final Map<LivingEntity, Held> HELD = new WeakHashMap<>();
	private static final Map<Mob, Long> NPC_NEXT = new WeakHashMap<>();

	private Beat() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Beat::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			LAST.remove(handler.player.getUUID());
			HELD.remove(handler.player);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LAST.clear();
			HELD.clear();
			NPC_NEXT.clear();
		});
	}

	/**
	 * The guard key's tap of attack ({@link Bash}): a beat if {@code player} is armed and the nearest armed foe in front is
	 * past the shove's reach and inside {@link #REACH}. False when it's no beat (the shove goes instead).
	 */
	public static boolean tap(ServerPlayer player) {
		// (Vanilla+) a combat mode move: out of it, the tap is vanilla's (Fights)
		if (!Fights.ours(player) || !armed(player)) {
			return false;
		}
		LivingEntity foe = nearest(player, REACH, ANGLE);
		if (foe == null || !armed(foe) || gap(player, foe) <= Shove.REACH) {
			return false;
		}
		long now = player.level().getGameTime();
		Long last = LAST.get(player.getUUID());
		if (last != null && now - last < COOLDOWN - 2 || !Feathers.spend(player, FEATHERS)) {
			// (a tap that can't beat just now is no shove either: nobody is within the shove's reach)
			return true;
		}
		LAST.put(player.getUUID(), now);
		beat(player.level(), player, foe);
		return true;
	}

	/** {@code user} knocks {@code foe}'s blade aside: its guard opens, and a blow it had started goes off its line. */
	public static void beat(ServerLevel level, LivingEntity user, LivingEntity foe) {
		user.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		// (asked before the guard is broken: Bash#attack reads a blow under way)
		int caught = Bash.attack(foe);
		Bash.breakGuard(level, foe, OPEN);
		if (foe instanceof ServerPlayer player) {
			Tempo.lockGuard(player, Math.round(OPEN * 20.0F), false);
		}
		Bash.interrupt(user, foe, caught, false);
		Vec3 at = bladeAt(foe);
		Vec3 line = at.subtract(user.getEyePosition());
		ClashFx.sparks(level, at, line.lengthSqr() < 1.0E-4 ? null : line.normalize(), ClashFx.BLOCK_SPARKS, ClashFx.BLOCK_SCALE);
		BladeSounds.clash(level, at, 0.8F, 1.25F);
	}

	/**
	 * For a shove ({@link Shove#strike}): the armed foe in front inside {@link #HAND_RANGE} whose sword hand {@code user}
	 * takes instead, if {@code user} is armed too; else null (the shove goes as it always has).
	 */
	public static @Nullable LivingEntity handFor(LivingEntity user) {
		if (!armed(user)) {
			return null;
		}
		LivingEntity foe = nearest(user, HAND_RANGE, Shove.ANGLE);
		return foe != null && armed(foe) ? foe : null;
	}

	/** {@code user} takes {@code foe}'s sword hand: its guard opens, and an NPC is held, unable to strike, till it breaks free. */
	public static void handCheck(ServerLevel level, LivingEntity user, LivingEntity foe) {
		Bash.pose(user, Bash.SHOVE);
		user.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
		int caught = Bash.attack(foe);
		Bash.breakGuard(level, foe, HAND_OPEN);
		if (foe instanceof ServerPlayer player) {
			Tempo.lockGuard(player, Math.round(HAND_OPEN * 20.0F), false);
		}
		Bash.interrupt(user, foe, caught, false);
		HELD.put(foe, new Held(user, level.getGameTime() + HAND_HOLD));
		DarktideStatus.stun(foe, 2);
		level.playSound(null, foe.getX(), foe.getEyeY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, user.getSoundSource(), 0.6F, 1.2F);
	}

	/** Whether {@code body}'s sword hand is held just now ({@link #handCheck}). */
	public static boolean held(LivingEntity body) {
		return HELD.containsKey(body);
	}

	/** {@code player} dodged back ({@link Footwork}): a held hand is free. */
	static void brokeFree(ServerPlayer player) {
		if (HELD.remove(player) != null) {
			Tempo.freeGuard(player);
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, player.getSoundSource(), 0.5F, 1.5F);
		}
	}

	private static void tick(MinecraftServer server) {
		if (!HELD.isEmpty()) {
			for (Map.Entry<LivingEntity, Held> entry : new ArrayList<>(HELD.entrySet())) {
				LivingEntity body = entry.getKey();
				Held held = entry.getValue();
				LivingEntity by = held.by();
				if (!(body.level() instanceof ServerLevel level) || !body.isAlive() || Downed.isDowned(body) || !by.isAlive() || by.level() != level
					|| level.getGameTime() > held.until() || body.distanceTo(by) > HAND_LET_GO) {
					HELD.remove(body);
					continue;
				}
				if (body instanceof Mob mob && GuardStances.veteran(mob) && mob.onGround() && mob.getRandom().nextFloat() < NPC_BREAK_CHANCE) {
					// a veteran steps back out of the hold
					HELD.remove(body);
					Vec3 away = new Vec3(mob.getX() - by.getX(), 0.0, mob.getZ() - by.getZ());
					if (away.lengthSqr() > 1.0E-4) {
						away = away.normalize();
						mob.push(away.x * BREAK_STEP, 0.05, away.z * BREAK_STEP);
						mob.needsSync = true;
					}
					continue;
				}
				// held: an NPC throws no blow while the hold lasts (a player's guard stays down for it, handCheck)
				if (body instanceof Mob mob) {
					DarktideStatus.stun(mob, 2);
					if (AttackTells.windingUp(mob)) {
						Tempo.spoil(mob);
					}
				}
			}
		}
		if (server.getTickCount() % NPC_SCAN != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.isSpectator() || player.isCreative() || !armed(player)) {
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(REACH + 1.0), m -> beater(m, player))) {
				Long next = NPC_NEXT.get(mob);
				double gap = gap(mob, player);
				if (next != null && now < next || gap <= Shove.REACH || gap > REACH || !mob.hasLineOfSight(player)) {
					continue;
				}
				if (mob.getRandom().nextFloat() >= NPC_CHANCE) {
					NPC_NEXT.put(mob, now + NPC_SCAN);
					continue;
				}
				NPC_NEXT.put(mob, now + NPC_GAP);
				face(mob, player);
				beat(level, mob, player);
				Tempo.answer(mob, player);
			}
		}
	}

	/** Whether {@code mob} could beat {@code player}'s blade: a veteran built like a person, after them, free to act. */
	private static boolean beater(Mob mob, Player player) {
		return mob.isAlive() && mob.getTarget() == player && !mob.isNoAi() && GuardStances.veteran(mob) && armed(mob)
			&& Wounds.plan(mob) == BodyPlan.HUMANOID && !mob.isPassenger() && !DarktideStatus.stunned(mob) && !Downed.isDowned(mob)
			&& !AttackTells.windingUp(mob) && !Tempo.kingdomsWindingUp(mob) && !HELD.containsKey(mob) && !Stagger.reeling(mob);
	}

	/** Whether {@code body} holds a weapon with a blade or a haft to beat with (not a fist's gear). */
	static boolean armed(LivingEntity body) {
		WeaponKind kind = WeaponKind.of(body.getMainHandItem());
		return kind != null && kind != WeaponKind.FIST;
	}

	/** The nearest foe in front of {@code user} inside {@code reach} ({@link Bash#inFront}), or null. */
	private static @Nullable LivingEntity nearest(LivingEntity user, double reach, double angle) {
		List<LivingEntity> near = Bash.inFront(user, reach, angle);
		LivingEntity best = null;
		double bestGap = Double.MAX_VALUE;
		for (LivingEntity e : near) {
			double gap = gap(user, e);
			if (gap < bestGap) {
				best = e;
				bestGap = gap;
			}
		}
		return best;
	}

	/** How far {@code foe}'s body is from {@code user}'s eyes (blocks), as {@link Bash#inFront} measures. */
	private static double gap(LivingEntity user, LivingEntity foe) {
		return Math.sqrt(foe.getBoundingBox().distanceToSqr(user.getEyePosition()));
	}

	/** Where {@code body}'s blade is: out in front of its weapon hand. */
	private static Vec3 bladeAt(LivingEntity body) {
		Vec3 look = Vec3.directionFromRotation(0.0F, body.getYRot());
		return body.position().add(0.0, body.getBbHeight() * 0.62, 0.0).add(look.scale(body.getBbWidth() * 0.5 + 0.6));
	}

	private static void face(Mob mob, LivingEntity foe) {
		double dx = foe.getX() - mob.getX(), dz = foe.getZ() - mob.getZ();
		float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.setYBodyRot(yaw);
	}
}
