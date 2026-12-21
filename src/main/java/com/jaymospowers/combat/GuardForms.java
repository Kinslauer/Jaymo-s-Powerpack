package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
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
 * <li><b>Long</b>: the point held out at the foe's face. Raised, it blocks as every guard does, and its parry window is
 * longer against a thrust and shorter against a cut or a blunt blow. A foe walking onto the point is stopped and pushed
 * back ({@link #POINT_STOP}). In it, a thrusting weapon's blows reach {@link #LONG_REACH} further.</li>
 * <li><b>Hanging</b>: the hand high and the point hanging down across the head. It
 * stands as the high guard does, and its parry window against a blow at the head is longer still
 * ({@link #HANGING_PARRY}).</li>
 * </ul>
 * <p>
 * Andy (2026-12-15): "hanging and long guard should stay posed after you drop your guard, allowing you to defend a single
 * attack from that position, and also throw attacks from there as well". Let the guard down in a form and the form is
 * held ({@link #HELD}): the body keeps the pose, the long guard keeps its point stop, and the first blow from the front
 * that would land is parried and ends it ({@code Guard#heldParried}; a red blow, a yellow one or a gunshot still gets
 * through). It ends too on stepping off the form, raising the guard again, sprinting, a dodge, putting the weapon away,
 * leaving combat mode, or throwing a blow; a blow thrown from it starts from the pose. A veteran won't walk into it
 * ({@link #facing}): it circles for an opening, or answers it with a red blow ({@code AttackTells}).
 * <p>
 * Which weapons hold them is their guard set's ({@link GuardSets}, Andy, 2026-12-21): light weapons and swords by default,
 * any weapon or shield a player adds them to.
 * <p>
 * Everywhere else the forms stand on their lines ({@link GuardStances#lineOf}): the long guard the middle, the hanging
 * guard the high, so mobs, swings and powers read them as those.
 */
public final class GuardForms {
	// ===== the knobs ================================================================================================
	/** How much further a thrusting weapon's blows reach in the long guard (blocks). */
	public static final double LONG_REACH = 0.75;
	/** The point stop: how far out the point keeps a foe (blocks past the reach of the body), how hard it pushes them back, and ticks before it stops the same foe again. */
	public static final double POINT_STOP = 0.6, POINT_PUSH = 0.35;
	public static final int POINT_AGAIN = 20;
	/** Ticks the hanging guard's parry window grows by against a blow at the head, past the high guard's own. */
	public static final int HANGING_PARRY = 2;
	/** A veteran facing a held form ({@link #facing}): the share of its blows it throws red anyway, and how it circles instead. */
	public static final float TRAP_RED = 0.35F, TRAP_BACK = 0.25F, TRAP_CIRCLE = 0.55F;
	/** How far round from straight ahead (degrees) a held form still meets a blow, or faces a foe ({@link #facing}). */
	public static final double HELD_ANGLE = 75.0;
	// ================================================================================================================

	private static final Identifier LONG_REACH_ID = JaymosPowers.id("long_guard_reach");
	private static final Map<LivingEntity, Long> STOPPED = new WeakHashMap<>();

	/**
	 * On a player whose raised guard came down in the long or hanging guard: that form, held lowered until something ends it
	 * ({@link #tick}, {@link #release}). Synced to everyone, so all see the pose.
	 */
	public static final AttachmentType<Integer> HELD = AttachmentRegistry.create(JaymosPowers.id("guard_form_held"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private GuardForms() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(GuardForms::tick);
		// (a dodge, a roll or a flip ends a held form)
		com.jaymospowers.stamina.Dodge.onDodge((player, direction) -> release(player));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STOPPED.clear());
	}

	/**
	 * Whether what {@code player} has in hand holds {@code form} (a line, {@link GuardStances#LONG} or
	 * {@link GuardStances#HANGING}); both sides. A weapon or shield, by its guard set ({@link GuardSets}); fists, every line
	 * and the long guard for one who kicks; a power's own guard with no weapon, every line.
	 */
	public static boolean fits(Player player, int form) {
		if (com.jaymospowers.boxing.Boxing.fists(player)) {
			// (fists: the lines are the boxing styles, and the long guard the kicker's, Branching, past the Bastion's low
			// line, for one who knows it)
			return form <= GuardStances.HIGH || form == GuardStances.LONG
				&& com.jaymospowers.boxing.Boxing.known(player, com.jaymospowers.boxing.Boxing.Style.BRANCHING);
		}
		GuardSets.Group group = GuardSets.of(player);
		if (group != null) {
			return (GuardSets.mask(player, group) & GuardSets.bit(form)) != 0;
		}
		// (no weapon in hand: a power's own guard holds the lines)
		return form <= GuardStances.HIGH;
	}

	/** Whether {@code entity} holds a guard form lowered ({@link #HELD}), the form still the one in hand; both sides. */
	public static boolean held(@Nullable Entity entity) {
		Integer form = entity == null ? null : entity.getAttached(HELD);
		return form != null && GuardStances.form(entity) == form;
	}

	/** {@code player}'s raised guard just came down ({@code Guard}): a form in hand stays held ({@link #HELD}). */
	static void lowered(ServerPlayer player) {
		int form = GuardStances.form(player);
		if ((form == GuardStances.LONG || form == GuardStances.HANGING) && player.isAlive() && !player.isSpectator()
			&& !Downed.isDowned(player) && CombatStance.on(player) && !player.isSprinting()) {
			player.setAttached(HELD, form);
		}
	}

	/** {@code player}'s held form ends: a blow thrown from it, a dodge, the blow it parried. */
	public static void release(Player player) {
		if (player.getAttached(HELD) != null) {
			player.removeAttached(HELD);
		}
	}

	/** Whether {@code foe} stands where {@code player}'s held form meets it: in front, within {@link #HELD_ANGLE}. */
	public static boolean facing(ServerPlayer player, LivingEntity foe) {
		return held(player) && ahead(player, foe.position());
	}

	/** Whether {@code from} lies in front of {@code player}, within {@link #HELD_ANGLE} of where they look (level only). */
	public static boolean ahead(Player player, Vec3 from) {
		Vec3 to = from.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		if (to.lengthSqr() < 1.0E-4 || look.lengthSqr() < 1.0E-4) {
			return true;
		}
		return to.normalize().dot(look.normalize()) >= Math.cos(Math.toRadians(HELD_ANGLE));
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
			Integer held = player.getAttached(HELD);
			if (held != null && (!player.isAlive() || player.isSpectator() || Downed.isDowned(player) || GuardStances.form(player) != held
				|| Guard.raised(player) || player.isSprinting() || player.isSwinging() || !CombatStance.on(player))) {
				// (stepped off the form or put the weapon away, raised the guard again, sprinting, swinging, out of combat mode)
				player.removeAttached(HELD);
			}
			boolean longGuard = player.isAlive() && GuardStances.form(player) == GuardStances.LONG;
			reach(player, longGuard && thrusts(player));
			// (the point stop works in a held long guard too: Andy's pick)
			if (longGuard && (Guard.raised(player) || held(player)) && !Downed.isDowned(player) && !player.isSpectator()) {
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
