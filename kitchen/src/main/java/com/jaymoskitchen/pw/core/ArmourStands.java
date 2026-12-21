package com.jaymoskitchen.pw.core;

import com.jaymoskitchen.corpse.Gibs;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Andy (2026-12-21, his pick "Armour stands lose parts as splintering wood"), in Vanilla+ by {@link Severing}'s rules (Jaymo's
 * Powers does the same by its own, and this stays out of its way: its mixin is one of Kitchen's combat ones). The blow
 * that would break a stand ({@link #struck}: the game's second quick hit, or a creative player's), struck with a blade,
 * takes off the part it lands on ({@link Dismember#aimedPart}) at {@link Severing#KILL_CHANCE}, less the armour over it,
 * instead of breaking the stand. Wood never cuts clean: the part snaps off, its stump drawn as torn wood
 * ({@code client.gore.torn}) and the part flying off as the stand's own wooden part ({@link Gibs#severed}), in a shower of
 * splinters with a crack of wood. Nothing bleeds.
 * <ul>
 * <li>A stand that shows no arms can't lose them.</li>
 * <li>What the part wore or held falls: the helmet with the head, what the hand held with the arm, the boots with the first
 * leg and the leggings with the second. The slot of a lost part takes nothing more ({@link #lostSlot}).</li>
 * <li>Breaking the stand still drops what it does in the game.</li>
 * </ul>
 * The lost parts are kept as a mob's are ({@link Dismember#MISSING}), so they stay lost through a reload.
 */
public final class ArmourStands {
	/** The game's two hits to break a stand must come within this many ticks of each other. */
	static final int BREAK_GAP = 5;
	/** The splinters thrown out of the break: how many, how far they spread (blocks) and how fast. */
	static final int SPLINTERS = 16;
	static final double SPLINTER_SPREAD = 0.12, SPLINTER_SPEED = 0.15;
	private static final int LIMBS = Dismember.ARMS | Dismember.LEGS;
	/** When each stand last took a hit that only rocked it (game time), as the game keeps it, to know the hit that breaks it. */
	private static final Map<ArmorStand, Long> ROCKED = new WeakHashMap<>();

	private ArmourStands() {
	}

	/**
	 * A blow from {@code source} on {@code stand} ({@code ArmorStand#hurtServer}, before the game's own): true when it took a
	 * part off instead of breaking the stand, so the game's own goes no further.
	 */
	public static boolean struck(ArmorStand stand, ServerLevel level, DamageSource source) {
		if (stand.isRemoved() || stand.isMarker() || stand.isInvisible() || stand.isInvulnerable() || source.is(DamageTypeTags.IS_EXPLOSION)
			|| !source.is(DamageTypeTags.CAN_BREAK_ARMOR_STAND) || source.is(DamageTypeTags.ALWAYS_KILLS_ARMOR_STANDS)
			|| source.getEntity() instanceof Player builder && !builder.getAbilities().mayBuild) {
			return false;
		}
		long now = level.getGameTime();
		Long rocked = ROCKED.get(stand);
		if (!source.isCreativePlayer() && (rocked == null || now - rocked > BREAK_GAP)) {
			// only rocks it, as the game has it: the next hit soon after is the one that breaks it
			ROCKED.put(stand, now);
			return false;
		}
		if (!(source.getEntity() instanceof Player attacker) || source.getDirectEntity() != attacker || !Dismember.blade(attacker.getMainHandItem())) {
			return false;
		}
		int left = LIMBS & ~Dismember.missing(stand);
		if (!stand.showArms()) {
			left &= ~Dismember.ARMS;
		}
		int part = Dismember.aimedPart(attacker, stand);
		if (part == Dismember.HEAD) {
			if ((Dismember.missing(stand) & Dismember.HEAD) != 0) {
				return false;
			}
		} else if ((left & part) == 0) {
			// (a part already gone, or an arm it doesn't show: an arm or a leg still on it)
			if (left == 0) {
				return false;
			}
			for (int skip = stand.getRandom().nextInt(Integer.bitCount(left)); skip > 0; skip--) {
				left &= ~Integer.lowestOneBit(left);
			}
			part = Integer.lowestOneBit(left);
		}
		float chance = Severing.KILL_CHANCE * (1.0F - (float) Math.min(Severing.ARMOUR_GUARD_MAX, Severing.ARMOUR_GUARD * Dismember.armourOn(stand, part)));
		if (stand.getRandom().nextFloat() >= chance) {
			return false;
		}
		Vec3 away = stand.position().subtract(attacker.position()).multiply(1.0, 0.0, 1.0);
		snap(level, stand, part, away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize());
		// the stand rocks with the blow (the game's own hit shake and its sound)
		level.broadcastEntityEvent(stand, (byte) 32);
		return true;
	}

	/** {@code part} snaps off {@code stand}, flying off toward {@code away}: kept as lost, its gear dropped, in splinters. */
	static void snap(ServerLevel level, ArmorStand stand, int part, Vec3 away) {
		int mask = Dismember.missing(stand) | part;
		stand.setAttached(Dismember.MISSING, mask);
		Vec3 at = where(stand, part);
		switch (part) {
			case Dismember.HEAD -> drop(level, stand, EquipmentSlot.HEAD, at);
			case Dismember.RIGHT_ARM, Dismember.LEFT_ARM -> drop(level, stand, hand(stand, part), at);
			default -> {
				// the boots go with the first leg, the leggings with the second
				drop(level, stand, EquipmentSlot.FEET, at);
				if ((mask & Dismember.LEGS) == Dismember.LEGS) {
					drop(level, stand, EquipmentSlot.LEGS, at);
				}
			}
		}
		// torn (wood snaps, it doesn't cut clean), and no spine to pull out with a head
		Gibs.severed(stand, at, away, part, false, false);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), at.x, at.y, at.z, SPLINTERS,
			SPLINTER_SPREAD, SPLINTER_SPREAD, SPLINTER_SPREAD, SPLINTER_SPEED);
		float pitch = 0.8F + stand.getRandom().nextFloat() * 0.2F;
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WOOD_BREAK, SoundSource.PLAYERS, 1.0F, pitch);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_STAND_BREAK, SoundSource.PLAYERS, 0.8F, pitch + 0.2F);
	}

	/** Where on {@code stand} the part was: the head at the top, an arm at the shoulders, a leg at the hips. */
	private static Vec3 where(ArmorStand stand, int part) {
		double height = stand.getBbHeight();
		double up = part == Dismember.HEAD ? height * 0.85 : (part & Dismember.ARMS) != 0 ? height * 0.65 : height * 0.3;
		Vec3 right = Vec3.directionFromRotation(0.0F, stand.yBodyRot + 90.0F).scale(Math.max(0.15, stand.getBbWidth() * 0.6));
		boolean onRight = part == Dismember.RIGHT_ARM || part == Dismember.RIGHT_LEG;
		Vec3 side = part == Dismember.HEAD ? Vec3.ZERO : onRight ? right.scale(-1.0) : right;
		return stand.position().add(side.x, up, side.z);
	}

	/** The hand's slot on the side of {@code arm}: a stand holds its main hand in its right. */
	private static EquipmentSlot hand(ArmorStand stand, int arm) {
		boolean right = arm == Dismember.RIGHT_ARM;
		return right == (stand.getMainArm() == HumanoidArm.RIGHT) ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
	}

	/** What {@code stand} has in {@code slot} falls at {@code at}. */
	private static void drop(ServerLevel level, ArmorStand stand, EquipmentSlot slot, Vec3 at) {
		ItemStack worn = stand.getItemBySlot(slot);
		if (worn.isEmpty()) {
			return;
		}
		stand.setItemSlot(slot, ItemStack.EMPTY);
		ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, worn);
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}

	/**
	 * Whether {@code slot} on {@code stand} belongs to a part it has lost, so nothing can be put there ({@code ArmorStand#isDisabled}):
	 * the helmet without a head, a hand without its arm, the boots without a leg and the leggings without both. Both sides.
	 */
	public static boolean lostSlot(ArmorStand stand, EquipmentSlot slot) {
		int missing = Dismember.missing(stand);
		if (missing == 0) {
			return false;
		}
		return switch (slot) {
			case HEAD -> (missing & Dismember.HEAD) != 0;
			case MAINHAND, OFFHAND -> (missing & (hand(stand, Dismember.RIGHT_ARM) == slot ? Dismember.RIGHT_ARM : Dismember.LEFT_ARM)) != 0;
			case FEET -> (missing & Dismember.LEGS) != 0;
			case LEGS -> (missing & Dismember.LEGS) == Dismember.LEGS;
			default -> false;
		};
	}
}
