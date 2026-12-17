package com.jaymospowers.combat;

import com.jaymospowers.armory.WarArms;
import com.jaymospowers.compat.BetterCombatWeapons;
import com.jaymospowers.core.ArmourFace;
import com.jaymospowers.core.ArmourHoles;
import com.jaymospowers.core.ArmourKind;
import com.jaymospowers.core.LockOnRegions;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.BodyPlan;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.gear.arrow.HeadFx;
import java.util.Map;
import java.util.WeakHashMap;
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
 * Two things a weapon's blow answers to (Andy's picks from Knights &amp; Heraldry, ideas only: all rights reserved, so
 * nothing of it is copied; the numbers, names and code are ours). Both read the weapon's kind from {@link WeaponKind}.
 * <ul>
 * <li><b>Its distance</b> ({@link #measure}): every kind of weapon hits hardest in its own band of its reach
 * ({@link WeaponKind#near} to {@link WeaponKind#far}); a blow from the heart of the band does {@link #HEART_BONUS},
 * one from too close or too far loses force, down to {@link #OFF_DISTANCE} once it is {@link #FALLOFF} of the reach
 * outside. Only a swing counts ({@link #begin}: a player's attack or stab; a mob's when it fights with its weapon's
 * reach, {@link #SWING_TAG}): the scripted blows of Weapon Forms and the powers keep their own numbers. The distance
 * is from the striker's eyes to the nearest of the body struck. A blade answers instead to where along it the blow meets
 * the body ({@link Edge}): full at its front third, half near the hilt, and only a shove for a body too close for it.</li>
 * <li><b>The armour it meets</b> ({@link #meetArmour}): a cut, a thrust and a blunt blow ({@link WeaponKind.Blow}) each
 * do their own share against padding, mail and plate ({@link ArmourKind}), before the armour takes its own share off.
 * The piece asked is the one over where the blow lands when a lock-on region says where ({@link LockOnRegions}), else
 * the chest piece; a bare place or a broken piece changes nothing. Since armour wears by the damage it is asked to stop,
 * a blow that crushes plate wears it faster too, and one that mail turns wears it less.</li>
 * <li><b>The layers under it</b> (Jaymo's Kingdoms' harness, {@link ArmourKind#harness}): a blow to the body meets the
 * chest piece, then the mail and padding under it; one to an arm meets the arm's own plate (else the chest piece) and
 * the sleeves under it; one to a leg the cuisses or greaves over the leggings. The outermost layer sets the share, and
 * each layer under it that is better against this kind of blow pulls the share {@link #UNDER_SOAK} of the way down to
 * its own: padding soaks the blunt blow that crushes plate, mail the cut. An arrow or a thrown weapon answers to
 * the outer piece by its head ({@link #missile}).</li>
 * </ul>
 * Both multiply the blow's damage before armour and the wounds see it, so class perks, ripostes, Weapon Forms and the
 * lock-on's own head bonus stack with them as they stack with each other. Nothing is said: a ring in the striker's ear
 * at the heart of the distance, a dull thud off it, a clank and sparks when armour turns a blow, a crunch when it fails.
 */
public final class Blows {
	// ===== the knobs ================================================================================================
	/** How far each layer under the one struck pulls a blow's share down to what it would do against that layer alone. */
	public static final float UNDER_SOAK = 0.4F;
	/** A blow at the heart of its weapon's distance does this many times its damage. */
	public static final float HEART_BONUS = 1.1F;
	/** The heart: this share of the band, about its middle. */
	public static final float HEART_WIDTH = 0.3F;
	/** The least of its damage a blow keeps, however far off its distance. */
	public static final float OFF_DISTANCE = 0.7F;
	/** This far outside its band (a share of the weapon's reach) a blow is down to {@link #OFF_DISTANCE}. */
	public static final float FALLOFF = 0.3F;
	/** A blow kept to this share or less by its distance lands with a dull thud. */
	static final float DULL = 0.9F;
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
	// ================================================================================================================

	/**
	 * On a mob while it strikes with its weapon at that weapon's reach (Jaymo's Kingdoms' fighters, which swing a weapon's
	 * own moves): its blows answer to their distance as a player's do. A mob that only pokes from arm's length never has it.
	 */
	public static final String SWING_TAG = "jaymospowers.weapon_swing";

	/** Whoever is in the middle of a swing on the server (a player's attack or stab), and the game time it began. */
	private static final Map<LivingEntity, Long> SWINGING = new WeakHashMap<>();
	/** The last swing measured, till the blow lands (or the next one is asked). */
	private static @Nullable Measured measured;

	private record Measured(DamageSource source, float factor) {
	}

	private Blows() {
	}

	/** {@code attacker}'s swing begins (server side only counts): what it strikes before {@link #end} is measured. */
	public static void begin(LivingEntity attacker) {
		if (!attacker.level().isClientSide()) {
			SWINGING.put(attacker, attacker.level().getGameTime());
		}
	}

	public static void end(LivingEntity attacker) {
		if (!attacker.level().isClientSide()) {
			SWINGING.remove(attacker);
		}
	}

	/** (a swing something cut short never ends: it is over with its tick all the same) */
	static boolean swinging(LivingEntity attacker) {
		Long began = SWINGING.get(attacker);
		return began != null && began == attacker.level().getGameTime();
	}

	// ---- the distance ----------------------------------------------------------------------------------------------

	/** The damage of a swing on {@code victim}, as its distance leaves it (from {@code LivingEntity.hurtServer}). */
	public static float measure(LivingEntity victim, DamageSource source, float damage) {
		// (Hellish Quart picks) the blow out of a slip lands harder (Footwork)
		damage = Footwork.bonus(victim, source, damage);
		if (damage <= 0.0F || !(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker || attacker == victim
			|| !(swinging(attacker) || attacker.entityTags().contains(SWING_TAG))) {
			return damage;
		}
		ItemStack weapon = source.getWeaponItem();
		WeaponKind kind = weapon == null ? null : WeaponKind.of(weapon);
		if (kind == null) {
			return damage;
		}
		double reach = reach(attacker, weapon);
		if (reach <= 0.0) {
			return damage;
		}
		// (a blade answers to where along it the blow meets the body, Andy's swing picks: Edge; a blunt weapon to its band)
		Edge edge = blade(kind) == null ? null : edge(attacker, victim, weapon);
		if (edge == Edge.CLOSE) {
			// (shoves, the head of hurtServer, already stopped it; anything else that asks lands nothing)
			return 0.0F;
		}
		hilt(edge == Edge.HILT ? victim : null, edge == Edge.HILT ? source : null);
		double gap = Math.sqrt(victim.getBoundingBox().distanceToSqr(attacker.getEyePosition()));
		float factor = edge != null ? atEdge(edge) : atDistance(kind, (float)(gap / reach));
		measured = new Measured(source, factor);
		return damage * factor;
	}

	// ---- the blade: where along it the blow meets the body ------------------------------------------------------------

	/**
	 * Where along a blade a blow meets the body it lands on (Andy's swing picks, 2026-12-17: "the point should lead and be
	 * what deals the damage"; s2: the blow lands where the blade's front third passes, full at the tip, half near the
	 * hilt, and a foe too close to meet the blade only gets a shove). Only a weapon with a cutting or thrusting head has
	 * one ({@link #blade}); a blunt one keeps its distance band ({@link #atDistance}).
	 */
	public enum Edge {
		/** The front third of the blade (the head of an axe or polearm): full damage, and it cuts as a blade does. */
		TIP,
		/** The back two thirds, nearer the hand: half the damage, and it never opens a cut ({@link #nearHilt}). */
		HILT,
		/** Inside the blade altogether, the body against the hand or the haft: no blow, only a shove ({@link #shove}). */
		CLOSE
	}

	/** A blow from near the hilt does this share of its damage. */
	public static final float HILT_SHARE = 0.5F;
	/** A body too close for the blade is shoved this far away (blocks a tick, along the ground) and a little up. */
	static final double SHOVE = 0.45, SHOVE_UP = 0.08;

	/**
	 * The blade of a {@code kind} of weapon, as shares of its reach from the striker's eyes: where the blade (or the head
	 * on its haft) begins, and where its front third begins. Null for a weapon that only crushes. A dagger's and a claw's
	 * blade starts at the hand, so nothing is ever too close for it; an axe's and a polearm's cutting head sits at the end
	 * of a haft, so a body in close meets the haft.
	 */
	public static float @Nullable [] blade(WeaponKind kind) {
		return switch (kind) {
			// ===== the knobs: {where the blade begins, where its front third begins}, shares of the reach ===============
			case DAGGER, CLAW -> new float[] {0.0F, 0.3F};
			case SWORD -> new float[] {0.25F, 0.7F};
			case RAPIER -> new float[] {0.25F, 0.75F};
			case GREATSWORD -> new float[] {0.22F, 0.68F};
			case AXE -> new float[] {0.4F, 0.66F};
			case POLEARM -> new float[] {0.5F, 0.74F};
			case SPEAR -> new float[] {0.55F, 0.8F};
			// ============================================================================================================
			default -> null;
		};
	}

	/**
	 * Where along {@code weapon}'s blade {@code attacker}'s blow meets {@code victim}: traced along the ground from the
	 * striker's eyes, the body meets the blade's front third when any of it stands that far out ({@link #blade}). Null
	 * when the weapon has no blade.
	 */
	public static @Nullable Edge edge(LivingEntity attacker, LivingEntity victim, @Nullable ItemStack weapon) {
		WeaponKind kind = weapon == null || weapon.isEmpty() ? null : WeaponKind.of(weapon);
		float[] blade = kind == null ? null : blade(kind);
		if (blade == null) {
			return null;
		}
		double reach = reach(attacker, weapon);
		if (reach <= 0.0) {
			return null;
		}
		Vec3 eye = attacker.getEyePosition();
		net.minecraft.world.phys.AABB box = victim.getBoundingBox();
		// (the furthest of the body from the eyes, along the ground: the blade's tip passes through it if that's out far enough)
		double dx = Math.max(Math.abs(box.minX - eye.x), Math.abs(box.maxX - eye.x));
		double dz = Math.max(Math.abs(box.minZ - eye.z), Math.abs(box.maxZ - eye.z));
		double far = Math.sqrt(dx * dx + dz * dz) / reach;
		return far < blade[0] ? Edge.CLOSE : far >= blade[1] ? Edge.TIP : Edge.HILT;
	}

	/** The share of its damage a blade's blow does at {@code edge}: the heart's at the tip, {@link #HILT_SHARE} near the hilt. */
	static float atEdge(Edge edge) {
		return edge == Edge.TIP ? HEART_BONUS : edge == Edge.HILT ? HILT_SHARE : 0.0F;
	}

	/** The body struck near a hilt last, and by what (its cut never opens: {@link #nearHilt}). */
	private static @Nullable LivingEntity hiltOn;
	private static @Nullable DamageSource hiltBy;

	/** {@code victim} is being struck near the hilt by {@code source} (null: no longer), for {@link #nearHilt}. */
	public static void hilt(@Nullable LivingEntity victim, @Nullable DamageSource source) {
		hiltOn = victim;
		hiltBy = source;
	}

	/** Whether this blow on {@code victim} met it near the blade's hilt, which never opens a cut ({@code core.wounds.Bleeding}). */
	public static boolean nearHilt(LivingEntity victim, DamageSource source) {
		return hiltOn == victim && hiltBy == source;
	}

	/**
	 * A body too close for {@code attacker}'s blade: no blow, only a shove away along the ground (a body thrown back so
	 * lately that nothing moves it, {@code Fighting#steady}, stays put), with the thump of a hand or a haft.
	 */
	public static void shove(LivingEntity attacker, LivingEntity victim) {
		Vec3 away = new Vec3(victim.getX() - attacker.getX(), 0.0, victim.getZ() - attacker.getZ());
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, attacker.getYRot()) : away.normalize();
		if (!Fighting.steady(victim)) {
			Vec3 push = away.scale(SHOVE);
			Fighting.knock(victim, v -> new Vec3(v.x * 0.3 + push.x, Math.max(v.y, SHOVE_UP), v.z * 0.3 + push.z));
		}
		victim.level().playSound(null, victim.getX(), victim.getY() + victim.getBbHeight() * 0.5, victim.getZ(),
			SoundEvents.PLAYER_ATTACK_NODAMAGE, attacker.getSoundSource(), 0.9F, 0.8F);
	}

	/**
	 * (from {@code LivingEntity.hurtServer}, before anything else) Whether a swing's blow on {@code victim} met it inside
	 * the blade ({@link Edge#CLOSE}): then it only shoves it ({@link #shove}) and lands no blow at all.
	 */
	public static boolean shoves(LivingEntity victim, DamageSource source) {
		if (!(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker || attacker == victim
			|| !(swinging(attacker) || attacker.entityTags().contains(SWING_TAG)) || victim.level().isClientSide()) {
			return false;
		}
		if (edge(attacker, victim, source.getWeaponItem()) != Edge.CLOSE) {
			return false;
		}
		shove(attacker, victim);
		return true;
	}

	/** How far {@code attacker} reaches with {@code weapon} (blocks). */
	static double reach(LivingEntity attacker, ItemStack weapon) {
		if (attacker instanceof Player player) {
			double reach = BetterCombatWeapons.reach(player, weapon);
			if (reach > 0.0) {
				return reach;
			}
			AttackRange range = weapon.get(DataComponents.ATTACK_RANGE);
			return range != null ? range.effectiveMaxRange(player) : player.entityInteractionRange();
		}
		double reach = BetterCombatWeapons.mobReach(weapon);
		return reach > 0.0 ? reach : BetterCombatWeapons.MOB_REACH;
	}

	/** The share of its damage a {@code kind} of weapon does from {@code share} of its reach away. */
	public static float atDistance(WeaponKind kind, float share) {
		float off = share < kind.near ? kind.near - share : share > kind.far ? share - kind.far : 0.0F;
		if (off > 0.0F) {
			return Mth.lerp(Math.min(1.0F, off / FALLOFF), 1.0F, OFF_DISTANCE);
		}
		float middle = (kind.near + kind.far) * 0.5F;
		float half = (kind.far - kind.near) * 0.5F * HEART_WIDTH;
		return Math.abs(share - middle) <= half ? HEART_BONUS : 1.0F;
	}

	// ---- the armour --------------------------------------------------------------------------------------------------

	/**
	 * The damage of a blow landing on {@code victim}, as the armour over where it lands leaves it (from
	 * {@code LivingEntity.getDamageAfterArmorAbsorb}, before the armour's own share comes off). The blow is landing for
	 * certain here, so this is also where both halves make themselves heard.
	 */
	public static float meetArmour(LivingEntity victim, DamageSource source, float damage) {
		Measured swing = measured;
		measured = null;
		if (source.getDirectEntity() instanceof AbstractArrow missile) {
			return damage <= 0.0F || source.is(DamageTypeTags.BYPASSES_ARMOR) ? damage
				: damage * missile(victim, missile, source.is(DamageTypes.ARROW), ArmourKind.worn(victim, struck(victim, source)));
		}
		if (damage <= 0.0F || !(victim.level() instanceof ServerLevel level) || !(source.getDirectEntity() instanceof LivingEntity attacker)
			|| source.getEntity() != attacker || attacker == victim) {
			return damage;
		}
		if (swing != null && swing.source() == source) {
			tellDistance(level, victim, attacker, swing.factor());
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
		if (armour != ArmourKind.NONE) {
			HitShare.tell(victim, attacker, factor);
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

	// ---- what is heard and seen ------------------------------------------------------------------------------------

	private static void tellDistance(ServerLevel level, LivingEntity victim, LivingEntity attacker, float factor) {
		Vec3 at = victim.getBoundingBox().getCenter();
		if (factor >= HEART_BONUS) {
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.2, 0.25, 0.2, 0.3);
			if (attacker instanceof ServerPlayer striker) {
				// a clean ring, in the striker's ears only
				striker.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.ARROW_HIT_PLAYER),
					SoundSource.PLAYERS, striker.getX(), striker.getEyeY(), striker.getZ(), 0.35F, 1.4F, striker.getRandom().nextLong()));
			}
		} else if (factor <= DULL) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_WEAK, attacker.getSoundSource(), 0.9F, 0.7F);
		}
	}

	private static void tellArmour(ServerLevel level, LivingEntity victim, LivingEntity attacker, ArmourKind armour, boolean bites) {
		Vec3 at = victim.position().add(0.0, victim.getBbHeight() * 0.6, 0.0);
		Vec3 line = at.subtract(attacker.getEyePosition());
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
			ClashFx.sparks(level, at, line, sparks, 0.6F);
		} else if (bites) {
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 6, 0.2, 0.25, 0.2, 0.3);
		}
	}
}
