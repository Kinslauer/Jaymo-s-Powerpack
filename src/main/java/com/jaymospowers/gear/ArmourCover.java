package com.jaymospowers.gear;

import com.jaymospowers.armory.WarArms;
import com.jaymospowers.core.ArmourFace;
import com.jaymospowers.core.ArmourHoles;
import com.jaymospowers.core.ArmourKind;
import com.jaymospowers.core.LockOnRegions;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.BodyPlan;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.gear.arrow.HeadFx;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The armour a blow meets (Andy's picks from Knights &amp; Heraldry, ideas only: all rights reserved, so nothing of it is
 * copied; the numbers, names and code are ours). A cut, a thrust and a blunt blow ({@link WeaponKind.Blow}) each do their
 * own share against padding, mail and plate ({@link ArmourKind}), before the armour takes its own share off
 * ({@link #meetArmour}). The piece asked is the one over where the blow lands when a lock-on region says where
 * ({@link LockOnRegions}), else the chest piece; a bare place or a broken piece changes nothing.
 * <p>
 * <b>The layers under it</b> (Jaymo's Kingdoms' harness, {@link ArmourKind#harness}): a blow to the body meets the chest
 * piece, then the mail and padding under it; one to an arm meets the arm's own plate (else the chest piece) and the sleeves
 * under it; one to a leg the cuisses or greaves over the leggings. The outermost layer sets the share, and each layer under
 * it that is better against this kind of blow pulls the share {@link #UNDER_SOAK} of the way down to its own. An arrow or a
 * thrown weapon answers to the outer piece by its head ({@link #missile}). A clank and sparks when armour turns a blow, a
 * crunch when it fails.
 * <p>
 * Kept as armour knowledge when the old fight came out (2026-12-25): wounds, costumes and armour wear still ask it.
 */
public final class ArmourCover {
	/** How far each layer under the one struck pulls a blow's share down to what it would do against that layer alone. */
	public static final float UNDER_SOAK = 0.4F;
	/** Armour that lets this many times the damage through has failed (a crunch); this share or less, it turned the blow (a clank). */
	static final float BITES = 1.2F, TURNED = 0.8F;
	/** A blade going this well against the armour over where it lands (its share of the blow, 1 as if bare) has cut through it: {@code CutBurst}. */
	static final float THROUGH = 0.95F;
	/** An arrow whose head has no way of its own with armour does this share of its damage against mail. */
	static final float ARROW_VS_MAIL = 0.75F;
	/**
	 * ...and this share against a body in mail from head to foot (every piece mail and whole): the rings turn it wherever
	 * it lands (Just Better Chainmail's idea, CC0: there a full set stopped arrows outright; here the bodkin still finds the
	 * rings, {@link HeadFx#againstArmour}, and the blow that gets through still wears the mail).
	 */
	static final float ARROW_VS_FULL_MAIL = 0.35F;

	private ArmourCover() {
	}

	/**
	 * The damage of a blow landing on {@code victim}, as the armour over where it lands leaves it (from
	 * {@code LivingEntity.getDamageAfterArmorAbsorb}, before the armour's own share comes off). The blow is landing for
	 * certain here, so this is also where both halves make themselves heard.
	 */
	public static float meetArmour(LivingEntity victim, DamageSource source, float damage) {
		if (source.getDirectEntity() instanceof AbstractArrow missile) {
			return damage <= 0.0F || source.is(DamageTypeTags.BYPASSES_ARMOR) ? damage
				: damage * missile(victim, missile, source.is(DamageTypes.ARROW), ArmourKind.worn(victim, struck(victim, source)));
		}
		if (damage <= 0.0F || !(victim.level() instanceof ServerLevel level) || !(source.getDirectEntity() instanceof LivingEntity attacker)
			|| source.getEntity() != attacker || attacker == victim) {
			return damage;
		}
		if (source.is(DamageTypeTags.BYPASSES_ARMOR)) {
			return damage;
		}
		ItemStack weapon = source.getWeaponItem();
		WeaponKind kind = weapon == null ? null : WeaponKind.of(weapon);
		BodyPlan plan = BodyPlan.of(victim);
		BodyPart part = plan == null ? null : LockOnRegions.aimedPart(victim, plan, source);
		EquipmentSlot slot = slot(part);
		// a blow on the face skips an open helmet (its armour points are added back, it guards nothing against severing)
		ArmourFace.Aim aim = ArmourFace.aim(victim, attacker, part);
		boolean bare = ArmourFace.bare(victim, aim);
		if (bare) {
			damage *= ArmourFace.bypass(victim);
		}
		if (kind == null) {
			return landed(level, victim, attacker, aim, bare, part, slot, damage);
		}
		Cover cover = cover(victim, part, slot, bare, kind);
		ArmourKind armour = cover.outer();
		float factor = cover.share();
		if (factor >= BITES || factor <= TURNED) {
			tellArmour(level, victim, attacker, armour, factor >= BITES);
		}
		// a blade through the armour over where it lands opens it up for all to see (Andy, 2026-12-01)
		if (armour != ArmourKind.NONE && factor >= THROUGH && weapon != null && com.jaymospowers.core.Dismember.blade(weapon)) {
			com.jaymospowers.core.blood.CutBurst.burst(victim, attacker, damage * factor);
		}
		return landed(level, victim, attacker, aim, bare, part, slot, damage * factor);
	}

	/** What lies over where a blow lands: the outermost armour there ({@link ArmourKind#NONE} if bare), and the share of the blow it lets through. */
	public record Cover(ArmourKind outer, float share) {
		/** Whether the blow got through the armour there (the crunch, and the armour-piercing slash), or there was none. */
		public boolean through() {
			return outer == ArmourKind.NONE || share >= THROUGH;
		}
	}

	/**
	 * The armour over {@code part} of {@code victim} (null: unaimed, the chest) and what it makes of a blow of {@code kind}:
	 * the outer layer sets the share, each layer under it that is better against this blow pulls it {@link #UNDER_SOAK} of
	 * the way down to its own. {@code bare}: a blow on the face under an open helmet, which skips the helmet.
	 */
	public static Cover cover(LivingEntity victim, @Nullable BodyPart part, boolean bare, WeaponKind kind) {
		return cover(victim, part, slot(part), bare, kind);
	}

	private static Cover cover(LivingEntity victim, @Nullable BodyPart part, EquipmentSlot slot, boolean bare, WeaponKind kind) {
		List<ArmourKind> layers = new ArrayList<>();
		// the worn piece beside each layer (a mailed or studded piece meets a blow its own way); harness layers have none
		List<ItemStack> pieces = new ArrayList<>();
		String place = place(part);
		List<ArmourKind> limb = place.equals("torso") ? List.of() : ArmourKind.layers(victim, place);
		if (place.equals("arms") && !limb.isEmpty()) {
			// the arm's own plate and the sleeves under it, not the chest piece
			layers.addAll(limb);
		} else {
			layers.addAll(place.equals("legs") ? limb : List.of());
			while (pieces.size() < layers.size()) {
				pieces.add(ItemStack.EMPTY);
			}
			layers.add(bare && slot == EquipmentSlot.HEAD ? ArmourKind.NONE : ArmourKind.worn(victim, slot));
			pieces.add(victim.getItemBySlot(slot));
			if (slot == EquipmentSlot.CHEST) {
				layers.addAll(ArmourKind.layers(victim, "torso"));
			}
		}
		while (pieces.size() < layers.size()) {
			pieces.add(ItemStack.EMPTY);
		}
		for (int i = layers.size() - 1; i >= 0; i--) {
			if (layers.get(i) == ArmourKind.NONE) {
				layers.remove(i);
				pieces.remove(i);
			}
		}
		ArmourKind armour = layers.isEmpty() ? ArmourKind.NONE : layers.get(0);
		float factor = layers.isEmpty() ? kind.against(armour) : kind.against(armour, pieces.get(0)) * kind.deflect(pieces.get(0));
		for (int i = 1; i < layers.size(); i++) {
			float under = kind.against(layers.get(i), pieces.get(i));
			if (under < factor) {
				factor += (under - factor) * UNDER_SOAK;
			}
		}
		return new Cover(armour, factor);
	}

	/**
	 * A blow of {@code damage} (after the armour's turn of it) has landed: it may wear a hole in the piece it struck
	 * ({@link ArmourHoles}; not in a helmet it skipped) and a blow on the head may knock the helmet off ({@link ArmourFace#knock}).
	 */
	private static float landed(ServerLevel level, LivingEntity victim, LivingEntity attacker, ArmourFace.Aim aim, boolean bare, @Nullable BodyPart part,
		EquipmentSlot slot, float damage) {
		if (aim.head()) {
			ArmourFace.knock(level, victim, damage);
		}
		EquipmentSlot struck = aim.head() ? EquipmentSlot.HEAD : slot;
		if (!(bare && struck == EquipmentSlot.HEAD)) {
			ArmourHoles.strike(victim, attacker, struck, place(part).equals("arms"), damage);
		}
		return damage;
	}

	/**
	 * The share of its damage an arrow or a thrown weapon does against {@code armour}: an arrowhead's own way with it (a
	 * bodkin, a swallowtail: {@link HeadFx#againstArmour}), a war dart's thrust, {@link #ARROW_VS_MAIL} for a plain arrow
	 * meeting mail ({@link #ARROW_VS_FULL_MAIL} when the whole body is in it), and 1 for the rest (a trident, a thrown blade).
	 */
	private static float missile(LivingEntity victim, AbstractArrow missile, boolean arrow, ArmourKind armour) {
		if (missile instanceof ItemSupplier thrown && thrown.getItem().is(WarArms.WAR_DART)) {
			return WeaponKind.Blow.THRUST.against(armour);
		}
		float head = HeadFx.againstArmour(missile, armour);
		if (arrow && armour == ArmourKind.MAIL && head == 1.0F) {
			return fullMail(victim) ? ARROW_VS_FULL_MAIL : ARROW_VS_MAIL;
		}
		return head;
	}

	/** Whether {@code body} wears whole mail in all four slots (mailed leather counts: it is mail over padding). */
	static boolean fullMail(LivingEntity body) {
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			if (ArmourKind.worn(body, slot) != ArmourKind.MAIL) {
				return false;
			}
		}
		return true;
	}

	/** The armour slot over where this blow lands: the lock-on's region when the striker aims through one, else the chest. */
	public static EquipmentSlot struck(LivingEntity victim, DamageSource source) {
		BodyPlan plan = BodyPlan.of(victim);
		return slot(plan == null ? null : LockOnRegions.aimedPart(victim, plan, source));
	}

	/** The armour slot over {@code part} (where the lock-on says a blow lands; null: unaimed, the chest). */
	static EquipmentSlot slot(@Nullable BodyPart part) {
		if (part == null) {
			return EquipmentSlot.CHEST;
		}
		return switch (part) {
			case HEAD -> EquipmentSlot.HEAD;
			case LEFT_LEG, RIGHT_LEG, FRONT_LEGS, HIND_LEGS, LEGS -> EquipmentSlot.LEGS;
			case LEFT_FOOT, RIGHT_FOOT -> EquipmentSlot.FEET;
			default -> EquipmentSlot.CHEST;
		};
	}

	/** The harness's place ({@link ArmourKind#harness}) over {@code part}: "arms", "legs", or "torso" for the rest. */
	static String place(@Nullable BodyPart part) {
		if (part == null) {
			return "torso";
		}
		return switch (part) {
			case LEFT_ARM, RIGHT_ARM -> "arms";
			case LEFT_LEG, RIGHT_LEG, FRONT_LEGS, HIND_LEGS, LEGS -> "legs";
			case HEAD, LEFT_FOOT, RIGHT_FOOT -> "none";
			default -> "torso";
		};
	}

	private static void tellArmour(ServerLevel level, LivingEntity victim, LivingEntity attacker, ArmourKind armour, boolean bites) {
		Vec3 at = victim.position().add(0.0, victim.getBbHeight() * 0.6, 0.0);
		SoundEvent sound;
		float volume = 1.0F, pitch;
		int sparks;
		switch (armour) {
			case PLATE -> {
				sound = bites ? SoundEvents.ANVIL_LAND : SoundEvents.ARMOR_EQUIP_IRON.value();
				volume = bites ? 0.25F : 1.0F;
				pitch = bites ? 1.6F : 0.7F;
				sparks = bites ? 6 : 4;
			}
			case MAIL -> {
				sound = bites ? SoundEvents.CHAIN_BREAK : SoundEvents.CHAIN_HIT;
				pitch = bites ? 1.1F : 1.3F;
				sparks = bites ? 0 : 3;
			}
			default -> {
				sound = SoundEvents.WOOL_HIT;
				pitch = 0.8F;
				sparks = 0;
			}
		}
		level.playSound(null, at.x, at.y, at.z, sound, victim.getSoundSource(), volume, pitch);
		if (sparks > 0) {
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, sparks, 0.15, 0.2, 0.15, 0.2);
		} else if (bites) {
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.2, 0.25, 0.2, 0.3);
		}
	}
}
