package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.wounds.Downed;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The long guard and the hanging guard (Andy's Hellish Quart picks, 2026-12-12: "Add Long as a fourth guard line", "That,
 * and a hanging guard you can hold"; the game's ideas only, the code ours). Two more places on the guard wheel (F held and
 * the wheel, {@link GuardStances#stepped}): a notch below the low line is the long guard, a notch above the high line the
 * hanging guard, each only with a weapon that holds it ({@link #fits}).
 * <ul>
 * <li><b>Long</b> (any weapon with a point or an edge): the point held out at the foe's face. Raised, it turns a thrust
 * whole and its parry window is longer against one, but a cut or a blunt blow gets round it more easily
 * ({@link #LONG_CUT_SHARE}, a shorter window). A foe walking onto the point is stopped and pushed back
 * ({@link #POINT_STOP}). In it, a thrusting weapon's blows reach {@link #LONG_REACH} further.</li>
 * <li><b>Hanging</b> (swords, rapiers and greatswords): the hand high and the point hanging down across the head. It
 * stands as the high guard does, and its parry window against a blow at the head is longer still
 * ({@link #HANGING_PARRY}).</li>
 * </ul>
 * Everywhere else the forms stand on their lines ({@link GuardStances#lineOf}): the long guard the middle, the hanging
 * guard the high, so mobs, swings and powers read them as those.
 */
public final class GuardForms {
	// ===== the knobs ================================================================================================
	/** The long guard, raised: the share of a cut or a blunt blow it stops (the plain guard stops {@link Guard#GUARD_SHARE}). */
	public static final float LONG_CUT_SHARE = 0.35F;
	/** How much further a thrusting weapon's blows reach in the long guard (blocks). */
	public static final double LONG_REACH = 0.75;
	/** The point stop: how far out the point keeps a foe (blocks past the reach of the body), how hard it pushes them back, and ticks before it stops the same foe again. */
	public static final double POINT_STOP = 0.6, POINT_PUSH = 0.35;
	public static final int POINT_AGAIN = 20;
	/** Ticks the hanging guard's parry window grows by against a blow at the head, past the high guard's own. */
	public static final int HANGING_PARRY = 2;
	// ================================================================================================================

	private static final Identifier LONG_REACH_ID = JaymosKitchenPw.id("long_guard_reach");
	private static final Map<LivingEntity, Long> STOPPED = new WeakHashMap<>();

	private GuardForms() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(GuardForms::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STOPPED.clear());
	}

	/** Whether {@code player}'s weapon in hand holds {@code form} ({@link GuardStances#LONG}, {@link GuardStances#HANGING}); both sides. */
	public static boolean fits(Player player, int form) {
		WeaponKind kind = WeaponKind.of(player.getMainHandItem());
		if (kind == null) {
			return false;
		}
		return switch (form) {
			case GuardStances.LONG -> kind != WeaponKind.FIST && kind != WeaponKind.CLAW;
			case GuardStances.HANGING -> kind == WeaponKind.SWORD || kind == WeaponKind.RAPIER || kind == WeaponKind.GREATSWORD;
			default -> true;
		};
	}

	/** Whether {@code source}'s blow is a thrust: a thrusting weapon's (a dagger, a rapier, a spear), or a polearm's lunge. */
	public static boolean thrust(DamageSource source) {
		if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) {
			return false;
		}
		return thrusting(attacker);
	}

	/** Whether {@code attacker}'s blow just now is a thrust ({@link #thrust}). */
	public static boolean thrusting(LivingEntity attacker) {
		WeaponKind kind = WeaponKind.of(attacker.getMainHandItem());
		if (kind == null) {
			return false;
		}
		WeaponKind.Blow[] blows = kind.blows();
		if (blows.length > 0 && blows[0] == WeaponKind.Blow.THRUST) {
			return true;
		}
		if (attacker instanceof ServerPlayer player && DashAttack.lunging(player)) {
			for (WeaponKind.Blow blow : blows) {
				if (blow == WeaponKind.Blow.THRUST) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whether {@code player}'s weapon thrusts at all (a rapier, a spear, a halberd's spike). */
	private static boolean thrusts(Player player) {
		WeaponKind kind = WeaponKind.of(player.getMainHandItem());
		if (kind == null) {
			return false;
		}
		for (WeaponKind.Blow blow : kind.blows()) {
			if (blow == WeaponKind.Blow.THRUST) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			// (Vanilla+) only in combat mode (Fights)
			boolean longGuard = player.isAlive() && Fights.ours(player) && GuardStances.form(player) == GuardStances.LONG;
			reach(player, longGuard && thrusts(player));
			if (longGuard && Guard.raised(player) && !Downed.isDowned(player) && !player.isSpectator()) {
				pointStop(player.level(), player);
			}
		}
	}

	/** The long guard's longer reach for a thrusting weapon, on or off. */
	private static void reach(ServerPlayer player, boolean on) {
		AttributeInstance range = player.getAttribute(Attributes.ENTITY_INTERACTION_RANGE);
		if (range == null || range.hasModifier(LONG_REACH_ID) == on) {
			return;
		}
		if (on) {
			range.addTransientModifier(new AttributeModifier(LONG_REACH_ID, LONG_REACH, AttributeModifier.Operation.ADD_VALUE));
		} else {
			range.removeModifier(LONG_REACH_ID);
		}
	}

	/** A foe coming at {@code player} onto the point of their raised long guard is stopped and pushed back. */
	private static void pointStop(ServerLevel level, ServerPlayer player) {
		double reach = player.entityInteractionRange() * 0.6 + POINT_STOP;
		long now = level.getGameTime();
		for (LivingEntity foe : Bash.inFront(player, reach, 25.0)) {
			if (!(foe instanceof Mob mob) || mob.getTarget() != player || !foe.isAlive()) {
				continue;
			}
			Long last = STOPPED.get(foe);
			if (last != null && now - last < POINT_AGAIN) {
				continue;
			}
			Vec3 toward = player.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
			Vec3 moving = foe.getDeltaMovement().multiply(1.0, 0.0, 1.0);
			if (toward.lengthSqr() < 1.0E-4 || moving.dot(toward.normalize()) <= 0.02) {
				continue;
			}
			STOPPED.put(foe, now);
			Vec3 back = toward.normalize().scale(-POINT_PUSH);
			foe.setDeltaMovement(back.x, foe.getDeltaMovement().y, back.z);
			foe.needsSync = true;
			mob.getNavigation().stop();
			level.playSound(null, foe.getX(), foe.getEyeY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, player.getSoundSource(), 0.7F, 1.4F);
		}
	}

	/** For a thrust parried ({@link Guard}): how much longer than a cut's its stagger is. */
	public static final float THRUST_PARRY_STUN = 1.5F;

	/** Whether {@code player} meets {@code attacker}'s blow with the thrust parry: a weapon guard (not a shield) against a thrust. */
	public static boolean thrustParry(ServerPlayer player, @Nullable LivingEntity attacker) {
		return attacker != null && Guard.weaponGuard(Guard.raised(player) ? player.getUseItem() : player.getMainHandItem())
			&& !ShieldCraft.isShield(player.getUseItem()) && thrusting(attacker);
	}
}
