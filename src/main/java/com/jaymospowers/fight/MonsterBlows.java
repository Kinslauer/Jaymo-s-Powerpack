package com.jaymospowers.fight;

import com.jaymospowers.combat.AttackTells;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Monsters on the core ({@code monster_blows}, off till Andy has played it). A blow of claws, jaws or fists comes along the
 * limb its own model gives it ({@link BlowLines}), so:
 * <ul>
 * <li>a guard meets it where it really comes in (high for a troll's fist, low for a wolf's jaws);</li>
 * <li>a live blade that crosses it clashes with it, the stronger blow carrying on ({@link #clash});</li>
 * <li>a wall between the two takes it;</li>
 * <li>one of {@link #RED} damage or more is a heavy: it strains a guard, and only a precise parry turns it.</li>
 * </ul>
 * The game's own monsters, which used to hurt the moment they came in reach, wind up first ({@link #begin}) and strike what
 * is still before them when it lands. A monster whose moves are timed by its own animations keeps that timing.
 */
public final class MonsterBlows {
	/** Ticks from a blow's start till it lands, and a red one's. */
	static final int WIND_UP = 5, RED_WIND_UP = 9;
	/** A blow this hard is red (the old fight's own line for a plain blow). */
	static final float RED = 10.0F;
	/** How near a blade's edge a limb passes to clash with it (blocks), and how far a monster out-struck is thrown. */
	static final double CLASH_GAP = 0.35, THROWN = 0.45;
	/** How far ahead (cosine) a monster's blow still finds its foe, and how much further than it would begin one (blocks). */
	static final double AHEAD = 0.35, SLACK = 0.25;
	private static final double PLAYER_RANGE = 32.0;

	static @Nullable Boolean test;

	private record Stroke(WeakReference<LivingEntity> target, int start, int lands, boolean red) {
	}

	private static final Map<Mob, Stroke> LIVE = new IdentityHashMap<>();

	private MonsterBlows() {
	}

	static boolean on() {
		return test != null ? test : FightModules.MONSTER_BLOWS;
	}

	/**
	 * Whether {@code foe}'s blows come along its limbs: every monster's with the switch on, and always one's that is marked for the
	 * core ({@link ArmedHumanoids#ALWAYS}), whose fight is made for it.
	 */
	static boolean on(LivingEntity foe) {
		return on() || foe instanceof Mob mob && ArmedHumanoids.always(mob);
	}

	/** Whether a limb's blow of {@code amount} is red: by its weight, or, one marked for the core, only when it says so itself ({@link Unparryable#TAG}). */
	static boolean red(LivingEntity foe, float amount) {
		return foe instanceof Mob mob && ArmedHumanoids.always(mob) ? foe.entityTags().contains(Unparryable.TAG) : amount >= RED;
	}

	/** Whether {@code mob}'s blows wind up on the core just now: one of the game's own, its limbs known, a player near. */
	public static boolean nearby(Mob mob) {
		return on() && "minecraft".equals(BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace())
			&& BlowLines.known(mob) && !ArmedHumanoids.nearby(mob)
			&& mob.level().hasNearbyAlivePlayer(mob.getX(), mob.getY(), mob.getZ(), PLAYER_RANGE);
	}

	/** Whether {@code mob} is winding up. */
	public static boolean busy(Mob mob) {
		return LIVE.containsKey(mob);
	}

	/** {@code mob} begins a blow at {@code target}: it lands {@link #WIND_UP} ticks on, a red one later and under its tell. False if it can't now. */
	public static boolean begin(PathfinderMob mob, LivingEntity target) {
		if (busy(mob) || ArmedHumanoids.disabled(mob) || !(mob.level() instanceof ServerLevel level)) {
			return false;
		}
		boolean red = FightModules.HEAVIES && mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
			&& mob.getAttributeValue(Attributes.ATTACK_DAMAGE) >= RED;
		int lands = red ? RED_WIND_UP : WIND_UP;
		LIVE.put(mob, new Stroke(new WeakReference<>(target), mob.tickCount, mob.tickCount + lands, red));
		if (red) {
			AttackTells.red(level, mob.getEyePosition().add(0.0, 0.5, 0.0), lands);
		}
		return true;
	}

	/** The blow {@code mob} has coming, as its limb will bring it to its foe, or null. */
	static Vec3 @Nullable [][] coming(LivingEntity mob, LivingEntity foe) {
		Stroke stroke = mob instanceof Mob one ? LIVE.get(one) : null;
		return stroke == null || stroke.target().get() != foe ? null : BlowLines.path(mob, foe);
	}

	/** When the blow {@code mob} has coming began, and when it lands (its own ticks): -1 with none. */
	static int began(LivingEntity mob) {
		Stroke stroke = mob instanceof Mob one ? LIVE.get(one) : null;
		return stroke == null ? -1 : stroke.start();
	}

	static int lands(LivingEntity mob) {
		Stroke stroke = mob instanceof Mob one ? LIVE.get(one) : null;
		return stroke == null ? -1 : stroke.lands();
	}

	static void clear() {
		LIVE.clear();
	}

	static void tickAll() {
		if (LIVE.isEmpty()) {
			return;
		}
		List<Map.Entry<Mob, Stroke>> now = new ArrayList<>(LIVE.entrySet());
		for (Map.Entry<Mob, Stroke> entry : now) {
			Mob mob = entry.getKey();
			Stroke stroke = entry.getValue();
			LivingEntity target = stroke.target().get();
			if (mob.isRemoved() || ArmedHumanoids.disabled(mob) || Stagger.reeling(mob) || mob.getTarget() == null || target == null || !target.isAlive() || target.level() != mob.level()) {
				LIVE.remove(mob);
				continue;
			}
			// (the arm the game draws comes round in six ticks: it starts so as to be there when the blow lands)
			if (mob.tickCount == stroke.lands() - 3) {
				mob.swingForAttack(InteractionHand.MAIN_HAND);
			}
			if (mob.tickCount >= stroke.lands()) {
				LIVE.remove(mob);
				land(mob, target, stroke.red());
			}
		}
	}

	private static void land(Mob mob, LivingEntity target, boolean red) {
		ServerLevel level = (ServerLevel) mob.level();
		Vec3 to = target.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		boolean ahead = to.lengthSqr() < 0.25 || to.normalize().dot(Vec3.directionFromRotation(0.0F, mob.yBodyRot)) >= AHEAD;
		if (!ahead || !inReach(mob, target) || !mob.canAttack(target)) {
			Dodge.slipped(mob, target);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.HOSTILE, 0.6F, 0.7F);
			return;
		}
		boolean tagged = red && mob.addTag(Unparryable.TAG);
		try {
			mob.doHurtTarget(level, target);
		} finally {
			if (tagged) {
				mob.removeTag(Unparryable.TAG);
			}
		}
	}

	private static boolean inReach(Mob mob, LivingEntity target) {
		return mob.isWithinMeleeAttackRange(target) || mob.getBoundingBox().inflate(SLACK).intersects(target.getBoundingBox());
	}

	/** A blow of claws, jaws or fists is being dealt to {@code body}: whether a wall or its own live blade ends it first. */
	static boolean met(LivingEntity body, DamageSource source, float amount) {
		if (BladeSweep.striking || amount <= 0.0F || !(source.getEntity() instanceof LivingEntity foe) || foe instanceof Player || !on(foe)
			|| source.getDirectEntity() != foe || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
			|| !source.is(DamageTypes.MOB_ATTACK) && !source.is(DamageTypes.MOB_ATTACK_NO_AGGRO) && !source.is(DamageTypes.STING)
			|| Swing.fights(foe.getMainHandItem())) {
			return false;
		}
		Vec3[][] path = BlowLines.path(foe, body);
		return path != null && stopped(foe, body, path, amount);
	}

	/**
	 * What a monster's blow of {@code amount} on {@code target} meets before the body or a guard: a wall between them, or the
	 * target's own live blade. True if it ends there.
	 */
	static boolean stopped(LivingEntity foe, LivingEntity target, Vec3[][] path, float amount) {
		return wall(foe, target, path[1]) || clash(foe, target, path, amount);
	}

	private static boolean wall(LivingEntity foe, LivingEntity target, Vec3[] limb) {
		if (foe.hasLineOfSight(target)) {
			return false;
		}
		BlockHitResult hit = foe.level().clip(new ClipContext(limb[0], limb[1], ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, foe));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		if (FightModules.HIT_FEEL) {
			Contact.wall(foe, hit.getLocation());
		}
		foe.level().playSound(null, hit.getBlockPos(), foe.level().getBlockState(hit.getBlockPos()).getSoundType().getHitSound(), SoundSource.HOSTILE, 1.0F, 0.8F);
		return true;
	}

	private static boolean clash(LivingEntity foe, LivingEntity target, Vec3[][] path, float amount) {
		Swing swing = FightModules.CLASHES ? Swing.of(target) : null;
		if (swing == null || swing.state != Swing.State.ATTACK || swing.move == null || swing.last == null
			|| !swing.move.live(target.tickCount - swing.start) || !BladeSweep.mayStrike(target, foe)) {
			return false;
		}
		Vec3 at = Guard.meetsLimb(swing.last, path, CLASH_GAP);
		if (at == null) {
			return false;
		}
		float blade = BladeSweep.power(swing), limb = amount;
		Contact.edges(foe, target, at, false);
		boolean even = Math.abs(blade - limb) <= BladeSweep.EVEN * Math.max(blade, limb);
		if (blade < limb || even) {
			BladeSweep.thrownBack(swing, foe);
		} else {
			BladeSweep.won(swing);
		}
		if (blade < limb && !even) {
			Posture.strain(target, foe, limb, red(foe, limb) && FightModules.HEAVIES, false);
			return false;
		}
		Vec3 away = foe.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() > 1.0E-6) {
			away = away.normalize().scale(THROWN * (1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
			foe.push(away.x, 0.05, away.z);
			foe.syncVelocity = true;
			foe.needsSync = true;
		}
		return true;
	}
}
