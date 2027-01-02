package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.core.wounds.Downed;
import com.jaymoskitchen.pw.power.darktide.DarktideStatus;
import com.jaymoskitchen.pw.stamina.Dodge;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Footwork from Hellish Quart (Andy's picks, 2026-12-12; the game's ideas only, nothing of its code or art):
 * <ul>
 * <li><b>The leg slip</b> (George Silver's and Joachim Meyer's too): start a blow with back held as a blow at your legs
 * comes in ({@link #SLIP_TICKS}) and the leg pulls out of its reach: it misses, you're drawn back a little, and your blow,
 * landing on the one you slipped within {@link #SLIP_BONUS_TICKS}, lands {@link #SLIP_BONUS} harder. A veteran
 * ({@link GuardStances#veteran}) slips your blows at its legs {@link #NPC_SLIP_CHANCE} of the time and answers at once
 * ({@link Tempo#answer}).</li>
 * <li><b>The leap back into a thrust</b> (Jacek's Revenge, Marie's hop and thrust): a blow thrown within
 * {@link #BACK_BLOW_TICKS} of a dodge back, with a weapon in hand, is a lunge as the forward dash's is
 * ({@link DashAttack#lunge}), always a thrust, carried {@link #BACK_EXTRA} blocks further.</li>
 * </ul>
 * A dodge back also breaks free of a hand check ({@link Beat#brokeFree}).
 */
public final class Footwork {
	// ===== the knobs ================================================================================================
	/** Ticks after a dodge back in which a blow is the leap-back thrust (the forward dash's own window). */
	public static final int BACK_BLOW_TICKS = 8;
	/** How much further the leap-back thrust carries than the forward lunge (blocks). */
	public static final double BACK_EXTRA = 2.0;
	/** Ticks after a blow started with back held in which a blow at the legs is slipped. */
	public static final int SLIP_TICKS = 8;
	/** Ticks after a slip in which a blow at the one slipped lands harder, and by how much. */
	public static final int SLIP_BONUS_TICKS = 16;
	public static final float SLIP_BONUS = 1.25F;
	/** How hard the slip draws you back (blocks a tick). */
	public static final double SLIP_BACK = 0.35;
	/** A veteran slips a blow at its legs this share of the time. */
	public static final float NPC_SLIP_CHANCE = 0.35F;
	// ================================================================================================================

	private record Slipped(UUID from, long until) {
	}

	private static final Map<UUID, Long> BACK_DODGED = new HashMap<>();
	private static final Map<UUID, Long> THRUSTING = new HashMap<>();
	private static final Map<UUID, Long> SLIP_READY = new HashMap<>();
	private static final Map<UUID, Slipped> SLIPPED = new HashMap<>();

	private Footwork() {
	}

	public static void init() {
		Dodge.onDodge((player, dir) -> {
			Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
			if (dir.dot(facing) < Dodge.BACKWARD_COS) {
				BACK_DODGED.put(player.getUUID(), player.level().getGameTime());
				Beat.brokeFree(player);
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(Footwork::allowDamage);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			BACK_DODGED.remove(id);
			THRUSTING.remove(id);
			SLIP_READY.remove(id);
			SLIPPED.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BACK_DODGED.clear();
			THRUSTING.clear();
			SLIP_READY.clear();
			SLIPPED.clear();
		});
	}

	/**
	 * Asked once as {@code player}'s blow starts (with the forward dash's own check): whether it comes out of a dodge back
	 * a moment ago, with a weapon in hand. If so it's thrown as a lunge, and {@link DashAttack#lunge} makes it the leap-back
	 * thrust ({@link #thrusting}).
	 */
	public static boolean backThrust(ServerPlayer player) {
		Long at = BACK_DODGED.remove(player.getUUID());
		long now = player.level().getGameTime();
		WeaponKind kind = WeaponKind.of(player.getMainHandItem());
		if (at == null || now - at > BACK_BLOW_TICKS || kind == null || kind == WeaponKind.FIST || !player.onGround()) {
			return false;
		}
		THRUSTING.put(player.getUUID(), now);
		return true;
	}

	/** From {@link DashAttack#lunge}: whether this lunge is the leap-back thrust ({@link #backThrust}, this tick or the last). */
	static boolean thrusting(ServerPlayer player) {
		Long at = THRUSTING.remove(player.getUUID());
		return at != null && player.level().getGameTime() - at <= 1L;
	}

	/** {@code player} starts a blow: with back held (on the ground), a blow at their legs coming in now is slipped. */
	public static void swung(ServerPlayer player) {
		if (player.onGround() && player.getLastClientInput().backward()) {
			SLIP_READY.put(player.getUUID(), player.level().getGameTime());
		} else {
			SLIP_READY.remove(player.getUUID());
		}
	}

	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker || attacker == entity
			|| !(entity.level() instanceof ServerLevel level)) {
			return true;
		}
		long now = level.getGameTime();
		if (entity instanceof ServerPlayer player) {
			Long ready = SLIP_READY.get(player.getUUID());
			if (ready == null || now - ready > SLIP_TICKS || Downed.isDowned(player) || GuardStances.line(player, source) != GuardStances.LOW) {
				return true;
			}
			SLIP_READY.remove(player.getUUID());
			slip(level, player, attacker);
			SLIPPED.put(player.getUUID(), new Slipped(attacker.getUUID(), now + SLIP_BONUS_TICKS));
			return false;
		}
		// (Vanilla+ only a blow of ours: a player's in combat mode, Fights)
		if (entity instanceof Mob mob && attacker instanceof ServerPlayer player && Fights.ours(player) && mob.getTarget() == player && mob.isAlive()
			&& GuardStances.veteran(mob) && !Downed.isDowned(mob) && !DarktideStatus.stunned(mob) && mob.onGround()
			&& GuardStances.line(mob, source) == GuardStances.LOW && mob.getRandom().nextFloat() < NPC_SLIP_CHANCE) {
			slip(level, mob, player);
			Tempo.answer(mob, player);
			return false;
		}
		return true;
	}

	/** {@code who} pulls the leg back out of {@code from}'s blow: drawn back a little, and the blow whiffs. */
	private static void slip(ServerLevel level, LivingEntity who, LivingEntity from) {
		Vec3 away = new Vec3(who.getX() - from.getX(), 0.0, who.getZ() - from.getZ());
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, who.getYRot()).scale(-1.0) : away.normalize();
		who.push(away.x * SLIP_BACK, 0.0, away.z * SLIP_BACK);
		who.needsSync = true;
		who.syncVelocity = true;
		level.playSound(null, who.getX(), who.getY() + 0.3, who.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, from.getSoundSource(), 0.8F, 0.75F);
	}

	/** A slipping player's blow at the one they slipped lands harder ({@link #SLIP_BONUS}); from {@link Blows#measure}. */
	static float bonus(LivingEntity victim, DamageSource source, float damage) {
		if (!(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player) {
			return damage;
		}
		Slipped slipped = SLIPPED.get(player.getUUID());
		if (slipped == null) {
			return damage;
		}
		if (player.level().getGameTime() > slipped.until()) {
			SLIPPED.remove(player.getUUID());
			return damage;
		}
		if (!slipped.from().equals(victim.getUUID())) {
			return damage;
		}
		SLIPPED.remove(player.getUUID());
		return damage * SLIP_BONUS;
	}
}
