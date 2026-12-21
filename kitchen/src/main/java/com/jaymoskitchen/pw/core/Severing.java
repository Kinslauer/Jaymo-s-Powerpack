package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.corpse.Corpses;
import com.jaymoskitchen.corpse.Gibs;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (Vanilla+, 2026-12-12): "return the gibbing and dismemberment", and his pick, Powers' severing ported into the
 * Kitchen. A slim copy of Powers' {@code Dismember}: a blade's blow can take a part off a mob built like a person
 * ({@link Dismember#canLoseParts}: zombies, skeletons, villagers, illagers, piglins). Where the blow lands picks the part
 * ({@link Dismember#aimedPart}: a player's aim, height and side). Players never lose parts here.
 * <ul>
 * <li>A killing blow takes the part it lands on at {@link #KILL_CHANCE}: the head too. The body it leaves lies without it
 * (the corpse reads {@link Corpses#MISSING_TAG}).</li>
 * <li>A heavy blow that doesn't kill ({@link #HEAVY_SHARE} of its health or more) can take an arm or a leg
 * ({@link #LIMB_CHANCE}), never the head. It fights on without it: what that hand held falls, and with both arms gone it
 * can only bite (a zombie) or kick; a leg gone slows it hard ({@link #LEG_SPEED}), both all but stop it.</li>
 * </ul>
 * Armour over the part ({@link Dismember#armourOn}) lowers the chance, as in Powers. The part itself flies off, in the
 * body's own skin, its end cut clean ({@link Gibs#severed}). With Powers installed its
 * own severing runs instead (this one is started with the rest of Kitchen's combat, which stays off then).
 */
public final class Severing {
	/** A blow has to land at least this hard (damage) to take anything off: no heads with a tap. */
	public static final float MIN_DAMAGE = 3.0F;
	/** A killing blade blow takes the part it lands on this often. */
	public static final float KILL_CHANCE = 0.3F;
	/** A blow that doesn't kill takes an arm or a leg this often, when it took at least this share of the mob's health. */
	public static final float LIMB_CHANCE = 0.12F, HEAVY_SHARE = 0.3F;
	/** Each armour point over the part takes this share off the chance, at most {@link #ARMOUR_GUARD_MAX} (Powers' own). */
	public static final float ARMOUR_GUARD = 0.03F, ARMOUR_GUARD_MAX = 0.6F;
	/** Speed lost with one leg gone and with both (a share of the whole), and jump lost per leg. */
	public static final double LEG_SPEED = -0.45, LEGS_SPEED = -0.85, LEG_JUMP = -0.5;
	private static final Identifier SPEED_ID = com.jaymoskitchen.JaymosKitchen.id("lost_legs_speed");
	private static final Identifier JUMP_ID = com.jaymoskitchen.JaymosKitchen.id("lost_legs_jump");
	/** The tag names of the parts ({@link Corpses#MISSING_TAG}), by bit. */
	private static final String[] NAMES = {"head", "right_arm", "left_arm", "right_leg", "left_leg"};

	private Severing() {
	}

	public static void init() {
		// the stumps' heartbeat (Tear: Vanilla+ keeps its own clock)
		com.jaymoskitchen.blood.Tear.init();
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (!blocked) {
				struck(victim, source, taken);
			}
		});
		// (the legs' slowing isn't saved with the mob: put back when it's loaded)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity living && (Dismember.missing(living) & Dismember.LEGS) != 0) {
				limp(living);
			}
		});
	}

	/** {@code victim} took {@code taken} from {@code source}: a part may come off. */
	static void struck(LivingEntity victim, DamageSource source, float taken) {
		if (!(victim.level() instanceof ServerLevel level) || !(victim instanceof Mob) || victim instanceof Player
			|| !Dismember.canLoseParts(victim) || taken < MIN_DAMAGE) {
			return;
		}
		// a blade in a hand: not an arrow, not a blast
		if (!(source.getEntity() instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) {
			return;
		}
		ItemStack weapon = source.getWeaponItem();
		if (weapon == null || !Dismember.blade(weapon)) {
			return;
		}
		boolean killed = victim.isDeadOrDying();
		int part = Dismember.aimedPart(attacker, victim);
		if ((Dismember.missing(victim) & part) != 0) {
			return;
		}
		float chance;
		if (killed) {
			chance = KILL_CHANCE;
		} else if (part != Dismember.HEAD && taken >= victim.getMaxHealth() * HEAVY_SHARE) {
			chance = LIMB_CHANCE;
		} else {
			return;
		}
		chance *= 1.0F - (float) Math.min(ARMOUR_GUARD_MAX, ARMOUR_GUARD * Dismember.armourOn(victim, part));
		if (victim.getRandom().nextFloat() >= chance) {
			return;
		}
		Vec3 away = victim.position().subtract(attacker.position()).multiply(1.0, 0.0, 1.0);
		sever(level, victim, part, away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize());
	}

	/** {@code part} comes off {@code body}: kept as lost (and on the body it leaves), what it held dropped, gore thrown. */
	public static void sever(ServerLevel level, LivingEntity body, int part, Vec3 away) {
		// a blade's cut (every part taken here is), so its stump and the part are drawn cut clean, not torn
		sever(level, body, part, away, true, false);
	}

	/**
	 * For later: {@code body}'s head torn off (not cut) by {@code by} with the whole spine coming out after it (a raging
	 * brute's or an orc's tearing execution, a mutant tearing a head off), {@code by} credited with the kill. False if it has
	 * no head to lose, or can't lose one here (a player, or a body not built like a person).
	 */
	public static boolean tearHeadWithSpine(LivingEntity body, @org.jspecify.annotations.Nullable LivingEntity by) {
		if (!(body.level() instanceof ServerLevel level) || body instanceof Player || !Dismember.canLoseParts(body)
			|| (Dismember.missing(body) & Dismember.HEAD) != 0) {
			return false;
		}
		Vec3 away = by == null ? Vec3.ZERO : body.position().subtract(by.position()).multiply(1.0, 0.0, 1.0);
		sever(level, body, Dismember.HEAD, away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize(), false, true);
		if (body.isAlive()) {
			body.setInvulnerableTime(0);
			body.hurtServer(level, by == null ? level.damageSources().generic() : by instanceof Player player
				? level.damageSources().playerAttack(player) : level.damageSources().mobAttack(by), Float.MAX_VALUE);
		}
		return true;
	}

	/**
	 * {@code part} comes off {@code body}, cut clean by a blade ({@code clean}) or torn off; a head torn off pulls the spine out
	 * after it at {@link Dismember#SPINE_CHANCE}, or always ({@code spine}).
	 */
	public static void sever(ServerLevel level, LivingEntity body, int part, Vec3 away, boolean clean, boolean spine) {
		body.setAttached(Dismember.MISSING, Dismember.missing(body) | part);
		body.addTag(Corpses.MISSING_TAG + NAMES[Integer.numberOfTrailingZeros(part)]);
		if (clean) {
			body.setAttached(Dismember.CLEAN, Dismember.clean(body) | part);
			body.addTag(Corpses.CLEAN_TAG + NAMES[Integer.numberOfTrailingZeros(part)]);
		}
		// a blade's clean chop never pulls the spine; a head torn off does now and then
		boolean pulled = part == Dismember.HEAD && !clean && (spine || body.getRandom().nextFloat() < Dismember.SPINE_CHANCE);
		Vec3 at = where(body, part);
		if ((part & Dismember.ARMS) != 0) {
			drop(level, body, part, at);
		}
		if ((part & Dismember.LEGS) != 0) {
			limp(body);
		}
		Gibs.severed(body, at, away, part, clean, pulled);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 1.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 0.9F, 0.7F);
		// Limb by Limb's tear (Andy's picks, 2026-12-21): the body jolts away from the wound with a cry and a crack, bits of
		// flesh burst out and lie about, and the stump spurts with each heartbeat, then drips (client.gore.blood)
		int color = com.jaymoskitchen.KitchenBlood.of(body);
		int flags = com.jaymoskitchen.blood.Tear.SOUNDED | (body.isAlive() ? com.jaymoskitchen.blood.Tear.CRY | com.jaymoskitchen.blood.Tear.BEATS : 0)
			| (color == com.jaymoskitchen.KitchenBlood.NONE ? com.jaymoskitchen.blood.Tear.BONE : com.jaymoskitchen.blood.Tear.FLESH);
		com.jaymoskitchen.blood.Tear.torn(body, part, color, flags);
	}

	/** Where on {@code body} the part was: the head at the top, an arm at the shoulders, a leg at the hips. */
	private static Vec3 where(LivingEntity body, int part) {
		double height = body.getBbHeight();
		double up = part == Dismember.HEAD ? height * 0.9 : (part & Dismember.ARMS) != 0 ? height * 0.65 : height * 0.3;
		Vec3 right = Vec3.directionFromRotation(0.0F, body.yBodyRot + 90.0F).scale(body.getBbWidth() * 0.4);
		boolean onRight = part == Dismember.RIGHT_ARM || part == Dismember.RIGHT_LEG;
		Vec3 side = part == Dismember.HEAD ? Vec3.ZERO : onRight ? right.scale(-1.0) : right;
		return body.position().add(side.x, up, side.z);
	}

	/** An arm gone lets go of what its hand held (the main hand is the right, unless it's left-handed). */
	private static void drop(ServerLevel level, LivingEntity body, int arm, Vec3 at) {
		boolean rightIsMain = body.getMainArm() == HumanoidArm.RIGHT;
		EquipmentSlot slot = (arm == Dismember.RIGHT_ARM) == rightIsMain ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
		ItemStack held = body.getItemBySlot(slot);
		if (held.isEmpty()) {
			return;
		}
		body.setItemSlot(slot, ItemStack.EMPTY);
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, held);
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}

	/** Its speed and jump for the legs it has left. */
	private static void limp(LivingEntity body) {
		int legs = Integer.bitCount(Dismember.missing(body) & Dismember.LEGS);
		if (legs == 0) {
			return;
		}
		AttributeInstance speed = body.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(SPEED_ID, legs == 2 ? LEGS_SPEED : LEG_SPEED,
				AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		AttributeInstance jump = body.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump != null) {
			jump.addOrUpdateTransientModifier(new AttributeModifier(JUMP_ID, LEG_JUMP * legs, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
