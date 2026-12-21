package com.jaymospowers.core;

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
 * Andy (2026-12-21, his pick "Armour stands lose parts as splintering wood"): an armour stand can lose its head, an arm or
 * a leg. The blow that would break it ({@link #struck}: the game's second quick hit, or a creative player's) takes off the
 * part it lands on instead ({@link Dismember#aimedPart}), as a killing blow does a mob's ({@link Dismember#lethalPart}): a
 * blade at {@link Dismember#LETHAL_HEAD_CHANCE} or {@link Dismember#LETHAL_LIMB_CHANCE} (a short blade at its own), a
 * blunt weapon's heavy blow at {@link BlastGore#CRUSH_SEVER}, less the armour over the part ({@link Dismember#armourGuard}).
 * Wood never cuts clean: the part snaps off, the stump drawn as torn wood (Jaymo's Kitchen's torn ends, its wood) and the
 * part flying off as a wooden {@link SeveredPart}, in a shower of splinters with a crack of wood. Nothing bleeds.
 * <ul>
 * <li>A stand that shows no arms can't lose them.</li>
 * <li>What the part wore or held falls: the helmet with the head, what the hand held with the arm, the boots with the first
 * leg and the leggings with the second (as a body's do). The slot of a lost part takes nothing more ({@link #lostSlot}).</li>
 * <li>Breaking the stand still drops what it does in the game (the stand and what's left on it).</li>
 * </ul>
 * Its lost parts are kept as any body's ({@link Dismember#MISSING}), so they stay lost through a reload. Jaymo's Kitchen
 * does the same in Vanilla+ by its own rules.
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
		if (!(source.getEntity() instanceof Player attacker) || source.getDirectEntity() != attacker) {
			return false;
		}
		int left = LIMBS & ~Dismember.missing(stand);
		if (!stand.showArms()) {
			left &= ~Dismember.ARMS;
		}
		int part = Dismember.aimedPart(attacker, stand);
		if (part == Dismember.HEAD) {
			if (Dismember.headless(stand)) {
				return false;
			}
		} else if ((left & part) == 0) {
			// (its middle, a part already gone or an arm it doesn't show: an arm or a leg still on it)
			if (left == 0) {
				return false;
			}
			for (int skip = stand.getRandom().nextInt(Integer.bitCount(left)); skip > 0; skip--) {
				left &= ~Integer.lowestOneBit(left);
			}
			part = Integer.lowestOneBit(left);
		}
		ItemStack weapon = attacker.getMainHandItem();
		float chance;
		if (Dismember.blade(weapon)) {
			chance = Dismember.shortBlade(weapon) ? (part == Dismember.HEAD ? Dismember.LETHAL_SHORT_HEAD_CHANCE : Dismember.LETHAL_SHORT_LIMB_CHANCE)
				: part == Dismember.HEAD ? Dismember.LETHAL_HEAD_CHANCE : Dismember.LETHAL_LIMB_CHANCE;
		} else if (Fractures.blunt(weapon)) {
			chance = BlastGore.CRUSH_SEVER;
		} else {
			// a fist or a tool: the stand breaks as it always has
			return false;
		}
		if (stand.getRandom().nextFloat() >= chance * Dismember.armourGuard(stand, part)) {
			return false;
		}
		snap(level, stand, part, attacker.position());
		// the stand rocks with the blow (the game's own hit shake and its sound)
		level.broadcastEntityEvent(stand, (byte) 32);
		return true;
	}

	/** {@code part} snaps off {@code stand}, flung away from {@code from}: kept as lost, its gear dropped, in splinters. */
	static void snap(ServerLevel level, ArmorStand stand, int part, Vec3 from) {
		int mask = Dismember.missing(stand) | part;
		stand.setAttached(Dismember.MISSING, mask);
		Vec3 at = Dismember.stump(stand, part);
		switch (part) {
			case Dismember.HEAD -> drop(level, stand, EquipmentSlot.HEAD, at);
			case Dismember.RIGHT_ARM, Dismember.LEFT_ARM -> drop(level, stand, hand(stand, part), at);
			default -> {
				// the boots go with the first leg, the leggings with the second, as a body's do
				drop(level, stand, EquipmentSlot.FEET, at);
				if ((mask & Dismember.LEGS) == Dismember.LEGS) {
					drop(level, stand, EquipmentSlot.LEGS, at);
				}
			}
		}
		// torn (wood snaps, it doesn't cut clean), and no spine to pull out with a head
		SeveredPart.cleanNext = false;
		SeveredPart.spineNext = false;
		SeveredPart.spawn(level, stand, part, from);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.OAK_PLANKS.defaultBlockState()), at.x, at.y, at.z, SPLINTERS,
			SPLINTER_SPREAD, SPLINTER_SPREAD, SPLINTER_SPREAD, SPLINTER_SPEED);
		float pitch = 0.8F + stand.getRandom().nextFloat() * 0.2F;
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WOOD_BREAK, SoundSource.PLAYERS, 1.0F, pitch);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_STAND_BREAK, SoundSource.PLAYERS, 0.8F, pitch + 0.2F);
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
