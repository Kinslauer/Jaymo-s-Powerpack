/*
 * Ported from Limb by Limb (https://github.com/sh4de0/limb-by-limb, 0.2.0), server/MobHandicaps.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors. LGPL-3.0-only (LICENSE_limb_by_limb).
 * Changed: our package; the lost parts read from the missing-part tags (or Jaymo's Powers' own reading, fitted limbs
 * counting), not its limb set; worked on change and on a modest check instead of every tick; the one-legged hop drawn
 * ({@link #HOPPING}); a dropped bow falls only once (a refreshed kit is cleared in place); a mob with no melee of its own
 * (a pillager) is given vanilla's; the hands' other rules and the armless melee stay Powers' and Kitchen's own.
 */
package com.jaymoskitchen.handicap;

import com.jaymoskitchen.JaymosKitchen;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;

/**
 * Andy's Limb by Limb picks (2026-12-21), in both packs: "Mobs hop and crawl too" and "A bow or crossbow needs both arms".
 * What missing limbs change for a mob (server, where its AI runs), by the same rules as a player's ({@link Handicaps}):
 * <ul>
 *   <li>one leg: half its speed, a weaker jump, drawn hopping on the leg left ({@link #HOPPING}, the client's
 *       {@code HopPose}); no legs: it crawls at a crawl's share of its speed, slower on one arm, still without arms, and
 *       never jumps, drawn lying as a leg-shot one is ({@code LegShots#CRAWL}, {@code CrawlPose});</li>
 *   <li>a bow or a crossbow needs both arms: a skeleton, a pillager or anyone else down to one drops it and fights with its
 *       fist (vanilla's no-bow melee; a mob with no melee of its own gets vanilla's);</li>
 *   <li>its arms still bite or kick as before (Powers' {@code ArmlessMobs}, Kitchen's {@code Severing}).</li>
 * </ul>
 * Worked when a part comes off or grows back, and checked again every {@code LegShots#LEGLESS_CHECK} ticks (Powers checks
 * its own mobs every {@code ArmlessMobs#CHECK_TICKS}). Only mobs: players are never worked here.
 */
public final class MobHandicaps {
	/** A mob hopping on one leg (synced to everyone, who draw it bobbing). Not saved: worked again on load. */
	public static final AttachmentType<Boolean> HOPPING = AttachmentRegistry.create(JaymosKitchen.id("hopping"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	private static final Identifier SPEED_ID = JaymosKitchen.id("lost_limbs_speed");
	private static final Identifier JUMP_ID = JaymosKitchen.id("lost_limbs_jump");
	/** On a mob that has dropped its bow once (saved): a bow its kit hands it again is cleared, not dropped. */
	private static final String DROPPED_TAG = "jaymoskitchen.bow_dropped";
	private static final String MISSING = "jaymoskitchen.missing.";
	/** Mobs given a fist this session (goals aren't saved, so a reloaded one is looked at again). */
	private static final Set<Mob> FISTED = Collections.newSetFromMap(new WeakHashMap<>());

	/** The parts a mob has lost with nothing fitted in their place: the missing-part tags, unless Jaymo's Powers says. */
	private static ToIntFunction<LivingEntity> lost = MobHandicaps::tagged;
	private static boolean powers;

	private MobHandicaps() {
	}

	/** Loads the class (its attachment is registered on both sides at start-up). */
	public static void register() {
	}

	/** Jaymo's Powers' reading of the parts a body has lost (its mask, less a fitted limb). Called by name from Powers. */
	public static void lostBy(ToIntFunction<LivingEntity> reading) {
		lost = reading;
		powers = true;
	}

	/** Whether Jaymo's Powers works its own mobs' handicaps on its own checks (so Kitchen's scan only renews the crawl). */
	public static boolean powersWorks() {
		return powers;
	}

	/** {@code mob}'s handicaps right now (no allocation). */
	public static Handicaps of(LivingEntity mob) {
		return Handicaps.of(lost.applyAsInt(mob));
	}

	private static int tagged(LivingEntity mob) {
		Set<String> tags = mob.entityTags();
		int gone = 0;
		if (tags.contains(MISSING + "right_arm")) {
			gone |= Handicaps.RIGHT_ARM;
		}
		if (tags.contains(MISSING + "left_arm")) {
			gone |= Handicaps.LEFT_ARM;
		}
		if (tags.contains(MISSING + "right_leg")) {
			gone |= Handicaps.RIGHT_LEG;
		}
		if (tags.contains(MISSING + "left_leg")) {
			gone |= Handicaps.LEFT_LEG;
		}
		return gone;
	}

	/** The check: a mob with something lost, or one worked before, is worked again. */
	public static void check(Mob mob) {
		if (lost.applyAsInt(mob) != 0 || mob.hasAttached(HOPPING) || modified(mob)) {
			update(mob);
		}
	}

	/** {@code mob}'s limbs changed (or may have): its speed, its jump, its gait and what its hands may hold follow. */
	public static void update(Mob mob) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		Handicaps handicaps = of(mob);
		modify(mob.getAttribute(Attributes.MOVEMENT_SPEED), SPEED_ID, handicaps.mobSpeedFactor());
		modify(mob.getAttribute(Attributes.JUMP_STRENGTH), JUMP_ID, handicaps.canJump() ? handicaps.jumpFactor() : 0.0);
		boolean hop = handicaps.isHopping() && com.jaymoskitchen.ragdoll.MobRagdolls.humanoid(mob);
		if (hop != mob.hasAttached(HOPPING)) {
			if (hop) {
				mob.setAttached(HOPPING, true);
			} else {
				mob.removeAttached(HOPPING);
			}
		}
		if (handicaps.changesMovement() && mob.isSprinting()) {
			mob.setSprinting(false);
		}
		if (handicaps.arms() == 1) {
			oneArmed(level, mob);
		}
		if (mob.entityTags().contains(DROPPED_TAG) && !FISTED.contains(mob)) {
			fist(mob);
		}
	}

	/** One arm: a bow or a crossbow in either hand falls (the first time; a kit that hands it back has it cleared). */
	private static void oneArmed(ServerLevel level, Mob mob) {
		boolean dropped = false;
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = mob.getItemInHand(hand);
			if (held.isEmpty() || !(held.getItem() instanceof ProjectileWeaponItem)) {
				continue;
			}
			if (mob.isUsingItem()) {
				mob.stopUsingItem();
			}
			EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
			boolean fall = mob.getDropChances().isPreserved(slot) || !mob.entityTags().contains(DROPPED_TAG);
			mob.setItemInHand(hand, ItemStack.EMPTY);
			if (fall) {
				mob.spawnAtLocation(level, held);
			}
			dropped = true;
		}
		if (!dropped) {
			return;
		}
		mob.addTag(DROPPED_TAG);
		if (mob.isAggressive()) {
			mob.setAggressive(false);
		}
		if (mob instanceof AbstractSkeleton skeleton) {
			// vanilla's own: no bow in hand, the melee goal
			skeleton.reassessWeaponGoal();
		}
		FISTED.remove(mob);
	}

	/** A mob that dropped its bow fights with its fist: vanilla's melee goal, if it has no melee of its own. */
	private static void fist(Mob mob) {
		FISTED.add(mob);
		if (!(mob instanceof PathfinderMob pathfinder) || mob instanceof AbstractSkeleton || mob.getAttribute(Attributes.ATTACK_DAMAGE) == null) {
			return;
		}
		var goals = ((com.jaymoskitchen.mixin.MobAccessor) mob).jaymoskitchen$goals();
		for (WrappedGoal goal : goals.getAvailableGoals()) {
			if (goal.getGoal() instanceof MeleeAttackGoal) {
				return;
			}
		}
		goals.addGoal(3, new MeleeAttackGoal(pathfinder, 1.0, false));
	}

	private static boolean modified(LivingEntity mob) {
		AttributeInstance speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		return speed != null && speed.getModifier(SPEED_ID) != null;
	}

	/** The mob's attribute at {@code factor} of its value (1: no modifier); left alone when it's already so. */
	private static void modify(AttributeInstance attribute, Identifier id, double factor) {
		if (attribute == null) {
			return;
		}
		AttributeModifier now = attribute.getModifier(id);
		if (factor == 1.0) {
			if (now != null) {
				attribute.removeModifier(id);
			}
		} else if (now == null || now.amount() != factor - 1.0) {
			attribute.addOrUpdateTransientModifier(new AttributeModifier(id, factor - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}
}
