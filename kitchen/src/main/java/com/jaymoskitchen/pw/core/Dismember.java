package com.jaymoskitchen.pw.core;

import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Powers' Dismember as the combat sees it, in Kitchen's port: which part a blow aims at, what counts as a blade, the armour
 * over a part, and the parts a mob has lost. Andy (Vanilla+, 2026-12-12) wanted dismemberment back without Powers: a
 * blade now takes heads, arms and legs off mobs built like people ({@link Severing}); players keep theirs. The lost parts
 * are {@link #MISSING}, as Powers keeps them, so the mobs' fighting (armless, legless, headless) reads them as Powers' own.
 */
public final class Dismember {
	/**
	 * Andy (2026-12-21: "Only when the head is torn, blown or crushed off", "and only a low chance"): a head torn off (never a
	 * blade's clean chop) pulls the whole spine out after it this often ({@link Severing#sever}). Powers' own is the same.
	 */
	public static final float SPINE_CHANCE = 0.2F;
	public static final int HEAD = 1, RIGHT_ARM = 2, LEFT_ARM = 4, RIGHT_LEG = 8, LEFT_LEG = 16;
	public static final double HEAD_SHARE = 0.22, LEG_SHARE = 0.4;
	public static final float MOB_HEAD_CHANCE = 0.2F;
	private static final String[] BLADE_WORDS = {"sword", "katana", "knife", "dagger", "cleaver", "glaive", "machete", "saber", "sabre",
		"ninjato", "scythe", "kunai", "halberd", "blade", "claymore", "hatchet", "war_axe", "battleaxe", "battle_axe", "scimitar", "rapier",
		"cutlass", "falchion", "tanto", "wakizashi", "naginata"};

	public static final int ARMS = RIGHT_ARM | LEFT_ARM, LEGS = RIGHT_LEG | LEFT_LEG;
	public static final int[] PARTS = {HEAD, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG};

	/** The parts this creature has lost (a {@link #HEAD}... bitmask). Saved, synced to everyone. */
	public static final AttachmentType<Integer> MISSING = AttachmentRegistry.create(com.jaymoskitchen.JaymosKitchen.id("missing_parts"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/**
	 * Which of the parts in {@link #MISSING} a blade took off (a short, clean cut); the rest were torn off. Saved, synced to
	 * everyone, for how the stump is drawn ({@code client.gore.torn}).
	 */
	public static final AttachmentType<Integer> CLEAN = AttachmentRegistry.create(com.jaymoskitchen.JaymosKitchen.id("clean_cuts"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private Dismember() {}

	/** Whether {@code stack} cuts: swords, axes, and anything named like a blade (not a pickaxe, not a crushing weapon). */
	public static boolean blade(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		if (Fractures.crushingName(path)) {
			return false;
		}
		if (stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)) {
			return true;
		}
		if (path.contains("pickaxe")) {
			return false;
		}
		for (String word : BLADE_WORDS) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/** A mob with both arms gone (a player is never left so). */
	public static boolean armless(LivingEntity entity) {
		return !(entity instanceof Player) && (missing(entity) & ARMS) == ARMS;
	}

	/** Whether {@code entity} still has a leg to kick with. */
	public static boolean hasLegs(LivingEntity entity) {
		return (missing(entity) & LEGS) != LEGS;
	}

	/** Whether an armless creature can still bite: a zombie that still has its head. */
	public static boolean biter(LivingEntity entity) {
		return entity instanceof Zombie && (missing(entity) & HEAD) == 0;
	}

	/** Anyone with an arm left attacks as before; with both gone, only a biter bites and only one with a leg kicks. */
	public static boolean canAttack(LivingEntity entity) {
		return !armless(entity) || biter(entity) || hasLegs(entity);
	}

	/**
	 * The part {@code attacker}'s blow lands on: for a mob, at random (the head now and then); for a player, the part
	 * locked on to, else where the look crosses the body by height, the side it's on picking the arm or leg.
	 */
	public static int aimedPart(LivingEntity attacker, LivingEntity target) {
		if (!(attacker instanceof Player)) {
			var random = target.getRandom();
			if (random.nextFloat() < MOB_HEAD_CHANCE) {
				return HEAD;
			}
			return switch (random.nextInt(4)) {
				case 0 -> RIGHT_ARM;
				case 1 -> LEFT_ARM;
				case 2 -> RIGHT_LEG;
				default -> LEFT_LEG;
			};
		}
		Integer locked = LockOnRegions.aimedLimb(attacker, target);
		if (locked != null) {
			return locked;
		}
		Vec3 eye = attacker.getEyePosition();
		Vec3 look = attacker.getLookAngle();
		AABB box = target.getBoundingBox();
		Vec3 at = box.inflate(0.1).clip(eye, eye.add(look.scale(16.0))).orElse(null);
		if (at == null) {
			double flat = Math.max(0.01, look.horizontalDistance());
			double dist = Math.sqrt(Math.pow(target.getX() - eye.x, 2) + Math.pow(target.getZ() - eye.z, 2));
			at = new Vec3(target.getX(), eye.y + look.y / flat * dist, target.getZ());
		}
		double share = (at.y - box.minY) / Math.max(0.01, box.getYsize());
		// its right, as it faces
		Vec3 right = Vec3.directionFromRotation(0.0F, target.yBodyRot + 90.0F);
		boolean onRight = at.subtract(target.position()).dot(right) > 0.0;
		if (share >= 1.0 - HEAD_SHARE) {
			return HEAD;
		}
		if (share <= LEG_SHARE) {
			return onRight ? RIGHT_LEG : LEFT_LEG;
		}
		return onRight ? RIGHT_ARM : LEFT_ARM;
	}

	/** The armour points worn over {@code part}: a helmet for the head, the chestplate for an arm, leggings and boots for a leg. */
	static double armourOn(LivingEntity target, int part) {
		double points = 0.0;
		EquipmentSlot[] slots = switch (part) {
			case HEAD -> new EquipmentSlot[] {EquipmentSlot.HEAD};
			case RIGHT_ARM, LEFT_ARM -> new EquipmentSlot[] {EquipmentSlot.CHEST};
			default -> new EquipmentSlot[] {EquipmentSlot.LEGS, EquipmentSlot.FEET};
		};
		for (EquipmentSlot slot : slots) {
			ItemStack worn = target.getItemBySlot(slot);
			if (worn.isEmpty()) {
				continue;
			}
			double[] sum = {0.0};
			worn.forEachModifier(slot, (attribute, modifier) -> {
				if (attribute.is(Attributes.ARMOR) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
					sum[0] += modifier.amount();
				}
			});
			points += sum[0];
		}
		return points;
	}

	/** Which of the parts {@code entity} has lost a blade took off ({@link #CLEAN}). */
	public static int clean(net.minecraft.world.entity.Entity entity) {
		Integer mask = entity.getAttached(CLEAN);
		return mask == null ? 0 : mask;
	}

	/** The parts {@code entity} has lost ({@link #MISSING}). */
	public static int missing(net.minecraft.world.entity.Entity entity) {
		Integer mask = entity.getAttached(MISSING);
		return mask == null ? 0 : mask;
	}

	/** Whether {@code entity} is laid out as a person (its limb boxes): players and the humanoid tag. */
	public static boolean canLoseParts(LivingEntity entity) {
		return entity instanceof Player || com.jaymoskitchen.pw.core.wounds.BodyPlan.of(entity) == com.jaymoskitchen.pw.core.wounds.BodyPlan.HUMANOID;
	}

	public static boolean brute(LivingEntity entity) {
		return false;
	}
}
