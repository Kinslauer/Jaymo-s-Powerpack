package com.jaymospowers.fight;

import com.jaymospowers.core.within.WithinShadow;
import com.jaymospowers.power.darktide.DarktidePower;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Shields on the new fight core (CR-9, Andy's pick h3): every shield has a real face in space ({@link Face}), posed by the
 * body just as a guarding weapon's line is in {@link Guard}. A blade, plain mob blow or arrow is stopped only where it
 * strikes that face; blows under, over or round it land.
 *
 * <p>Bucklers, round shields and tower/vanilla shields differ by coverage ({@link Kind#width}, {@link Kind#height}), raise
 * speed ({@link Kind#raiseTicks}), parry window ({@link Kind#parryTicks}), bash shove ({@link Kind#bashPush}) and posture
 * soak ({@link Kind#postureShare}). Vanilla and tower shields keep their vanilla first-person look ({@link #vanillaLook})
 * while still using real-face blocking on the server.
 *
 * <p>A shield can also be lost: Web's Yank tears one off ({@link #tear}), and a stun shakes loose what another mod's hangs on
 * ({@link #stunned}), Jaymo's Kingdoms' armoured ogres among them ({@link #TEAR}).
 */
public final class Shields {
	/** How far in front of the body center the shield face sits (blocks, at scale 1). */
	static final double FORWARD = 0.52;
	/** Half-thickness of the shield slab so fast blades and arrows don't tunnel through it (blocks, at scale 1). */
	static final double HALF_DEPTH = 0.14;
	/** Sub-steps along a monster's limb sweep when checking a shield face. */
	private static final int LIMB_STEPS = 4;
	/** A torn-away shield flies off this fast toward whoever tore it (blocks/tick). */
	private static final double TEAR_FLING = 0.5;

	/**
	 * (Jaymo's Kingdoms, by reflection) Other mods' shields: given the one losing it and who did it (null: a stun), true if a
	 * shield came off. Kingdoms adds its armoured ogres' ({@code Ogre.tearShield}).
	 */
	public static final List<BiPredicate<LivingEntity, @Nullable LivingEntity>> TEAR = new ArrayList<>();

	private Shields() {
	}

	/** The three shield families: nimble bucklers, balanced round shields, and broad tower/vanilla shields. */
	public enum Kind {
		// width, height (blocks at scale 1), raiseTicks, parryTicks, bashPush, postureShare, lateral offset (blocks)
		BUCKLER(0.44, 0.44, 1, 10, 0.65, 1.0F, 0.14),
		ROUND(0.64, 0.68, 3, 8, 0.85, 0.75F, 0.10),
		TOWER(0.80, 1.14, 5, 6, 1.05, 0.55F, 0.04);

		public final double width, height;
		/** Ticks after raising before the shield face is up and blocking. */
		public final int raiseTicks;
		/** Ticks from becoming active that a fresh raise parries. */
		public final int parryTicks;
		/** Horizontal knockback of a shield bash with this kind. */
		public final double bashPush;
		/** Share of posture wear taken on a normal block (heavier shields absorb more). */
		public final float postureShare;
		/** Slight lateral shift toward the shield arm (blocks at scale 1). */
		final double sideOffset;

		Kind(double width, double height, int raiseTicks, int parryTicks, double bashPush, float postureShare, double sideOffset) {
			this.width = width;
			this.height = height;
			this.raiseTicks = raiseTicks;
			this.parryTicks = parryTicks;
			this.bashPush = bashPush;
			this.postureShare = postureShare;
			this.sideOffset = sideOffset;
		}
	}

	/** Whether {@code stack} is a shield (and not a blocking weapon such as a quarterstaff). */
	public static boolean isShield(@Nullable ItemStack stack) {
		return stack != null && !stack.isEmpty() && (stack.has(DataComponents.BLOCKS_ATTACKS) || stack.getItem() instanceof ShieldItem) && !Swing.fights(stack);
	}

	/** What kind of shield {@code stack} is, or null if it isn't a shield. */
	public static @Nullable Kind kind(ItemStack stack) {
		if (!isShield(stack)) {
			return null;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().toLowerCase(Locale.ROOT);
		if (path.contains("buckler") || path.contains("targe")) {
			return Kind.BUCKLER;
		}
		if (path.contains("round") || path.contains("rotella") || path.contains("adarga")) {
			return Kind.ROUND;
		}
		return Kind.TOWER;
	}

	/**
	 * Whether {@code stack} keeps its vanilla first-person look (Andy, 2026-12-23 & 2026-12-26: vanilla shields and tower
	 * shields keep vanilla's first-person pose out of the view, while still using real-face blocking).
	 */
	public static boolean vanillaLook(ItemStack stack) {
		return kind(stack) == Kind.TOWER;
	}

	/** Which hand holds a shield on {@code entity} (off hand preferred), or null if neither does. */
	public static @Nullable InteractionHand hand(LivingEntity entity) {
		if (usable(entity, entity.getOffhandItem())) {
			return InteractionHand.OFF_HAND;
		}
		if (usable(entity, entity.getMainHandItem())) {
			return InteractionHand.MAIN_HAND;
		}
		return null;
	}

	/** A shield that isn't knocked aside: a heavy blow puts it on a cooldown, and it can't come up till that's over. */
	private static boolean usable(LivingEntity entity, ItemStack stack) {
		return isShield(stack) && !(entity instanceof Player player && player.getCooldowns().isOnCooldown(stack));
	}

	/**
	 * Whether {@code entity}'s own use of the item in {@code hand} would put a block up. A player's block is the guard key's
	 * alone, so right click never raises one, in combat mode or out of it; what else the item does on right click stays.
	 */
	public static boolean keyOnly(LivingEntity entity, InteractionHand hand) {
		if (!FightModules.shieldsOn() || !(entity instanceof Player)) {
			return false;
		}
		ItemStack stack = entity.getItemInHand(hand);
		return stack.has(DataComponents.BLOCKS_ATTACKS) && stack.getUseAnimation() == ItemUseAnimation.BLOCK;
	}

	/** The face of a shield {@code entity} holds up by using it, as mobs do, held in the middle; null if it isn't. */
	static @Nullable Face used(LivingEntity entity) {
		Kind kind = entity.isUsingItem() ? kind(entity.getUseItem()) : null;
		return kind == null ? null : Face.of(entity, entity.getUsedItemHand(), kind, GuardStance.MIDDLE, GuardStance.MIDDLE, 1.0F);
	}

	/** The shield held by {@code entity}, or {@link ItemStack#EMPTY}. */
	public static ItemStack held(LivingEntity entity) {
		InteractionHand hand = hand(entity);
		return hand == null ? ItemStack.EMPTY : entity.getItemInHand(hand);
	}

	/**
	 * {@code by} tears {@code target}'s shield away (Yank): a mob's held shield flies off toward them, or another mod's comes
	 * off. True if a shield came away (the Yank does nothing more). Never a player's, nor one that wouldn't drop ({@link #comesAway}).
	 */
	public static boolean tear(LivingEntity target, LivingEntity by) {
		if (!(target.level() instanceof ServerLevel level)) {
			return false;
		}
		if (target instanceof Mob mob) {
			for (InteractionHand hand : InteractionHand.values()) {
				ItemStack held = mob.getItemInHand(hand);
				if (isShield(held) && comesAway(mob, hand)) {
					mob.stopUsingItem();
					mob.setItemInHand(hand, ItemStack.EMPTY);
					Vec3 at = mob.getEyePosition().subtract(0.0, 0.4, 0.0);
					ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, held);
					Vec3 toward = by.position().subtract(at).multiply(1.0, 0.0, 1.0).normalize().scale(TEAR_FLING);
					item.setDeltaMovement(toward.x, 0.3, toward.z);
					item.setPickUpDelay(10);
					level.addFreshEntity(item);
					level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.HOSTILE, 0.8F, 1.3F);
					return true;
				}
			}
		}
		return loosen(target, by);
	}

	/**
	 * Whether what {@code mob} holds in {@code hand} can be had off it: not what would never drop (a Mime's copy of your own
	 * shield, a practice shadow's), as with Gravity's Tear Loose, but for what a player handed their own risen shadow, which is real.
	 */
	private static boolean comesAway(Mob mob, InteractionHand hand) {
		EquipmentSlot slot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
		return !(mob instanceof WithinShadow) && (mob.getDropChances().byEquipment(slot) > 0.0F || DarktidePower.letsGo(mob, slot));
	}

	/** {@code target} was stunned: what other mods' shields hang on shakes loose, with no one to blame. */
	public static void stunned(LivingEntity target) {
		if (!target.level().isClientSide()) {
			loosen(target, null);
		}
	}

	private static boolean loosen(LivingEntity target, @Nullable LivingEntity by) {
		for (BiPredicate<LivingEntity, @Nullable LivingEntity> shield : TEAR) {
			if (shield.test(target, by)) {
				return true;
			}
		}
		return false;
	}

	/** Stances a shield takes: the three lines (low, middle, high). */
	public static GuardStance clampStance(GuardStance stance) {
		return stance == GuardStance.LOW || stance == GuardStance.HIGH ? stance : GuardStance.MIDDLE;
	}

	/** Whether {@code stance} fits a shield. */
	public static boolean fits(GuardStance stance) {
		return stance == GuardStance.LOW || stance == GuardStance.MIDDLE || stance == GuardStance.HIGH;
	}

	/**
	 * A raised shield's real face in world space: an oriented rectangular slab posed by the fighter's body, facing and stance.
	 * {@code right}, {@code up} and {@code normal} form an orthonormal basis; {@code halfW}, {@code halfH}, {@code halfD}
	 * are the slab's half-extents in blocks.
	 */
	public record Face(Vec3 center, Vec3 right, Vec3 up, Vec3 normal, double halfW, double halfH, double halfD) {
		/** Computes the shield face for {@code owner} holding {@code kind} in {@code hand}, blending from {@code before} to {@code stance}. */
		public static Face of(LivingEntity owner, InteractionHand hand, Kind kind, GuardStance before, GuardStance stance, float t) {
			float smooth = t * t * (3.0F - 2.0F * t);
			double heightShare = Mth.lerp(smooth, heightOf(before), heightOf(stance));
			float stanceTilt = Mth.lerp(smooth, tiltOf(before), tiltOf(stance));
			float yaw = owner.getYHeadRot();
			float pitch = Mth.clamp(owner.getXRot(), -45.0F, 45.0F) + stanceTilt;
			Vec3 normal = Vec3.directionFromRotation(pitch, yaw).normalize();
			Vec3 flatForward = Vec3.directionFromRotation(0.0F, yaw);
			// right-hand horizontal perpendicular to facing direction
			Vec3 right = new Vec3(-flatForward.z, 0.0, flatForward.x).normalize();
			Vec3 up = right.cross(normal).normalize();

			float scale = Math.max(0.25F, owner.getScale());
			double bodyHeight = owner.getBbHeight();
			HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? owner.getMainArm() : owner.getMainArm().getOpposite();
			double side = arm == HumanoidArm.RIGHT ? 1.0 : -1.0;

			Vec3 center = owner.position()
				.add(0.0, bodyHeight * heightShare, 0.0)
				.add(normal.scale(FORWARD * scale))
				.add(right.scale(side * kind.sideOffset * scale));
			return new Face(center, right, up, normal, kind.width * 0.5 * scale, kind.height * 0.5 * scale, HALF_DEPTH * scale);
		}

		private static double heightOf(GuardStance stance) {
			return switch (clampStance(stance)) {
				case HIGH -> 0.82;
				case LOW -> 0.36;
				default -> 0.62;
			};
		}

		private static float tiltOf(GuardStance stance) {
			return switch (clampStance(stance)) {
				case HIGH -> -12.0F;
				case LOW -> 12.0F;
				default -> 0.0F;
			};
		}

		/**
		 * Exact segment-vs-oriented-box clip: returns the point where segment {@code a}→{@code b} first enters the shield
		 * face, or null if it passes under, over or round it.
		 */
		public @Nullable Vec3 clip(Vec3 a, Vec3 b) {
			Vec3 o = a.subtract(this.center);
			Vec3 d = b.subtract(a);
			double tMin = 0.0, tMax = 1.0;

			double[] res = slab(o.dot(this.right), d.dot(this.right), this.halfW, tMin, tMax);
			if (res == null) {
				return null;
			}
			res = slab(o.dot(this.up), d.dot(this.up), this.halfH, res[0], res[1]);
			if (res == null) {
				return null;
			}
			res = slab(o.dot(this.normal), d.dot(this.normal), this.halfD, res[0], res[1]);
			if (res == null) {
				return null;
			}
			return a.lerp(b, res[0]);
		}

		private static double @Nullable [] slab(double origin, double dir, double half, double tMin, double tMax) {
			if (Math.abs(dir) < 1.0E-9) {
				return Math.abs(origin) <= half ? new double[] {tMin, tMax} : null;
			}
			double t0 = (-half - origin) / dir;
			double t1 = (half - origin) / dir;
			if (t0 > t1) {
				double tmp = t0;
				t0 = t1;
				t1 = tmp;
			}
			tMin = Math.max(tMin, t0);
			tMax = Math.min(tMax, t1);
			return tMin <= tMax ? new double[] {tMin, tMax} : null;
		}

		/** Whether a blade sweeping from {@code from} to {@code to} meets this shield face; returns the contact point or null. */
		public @Nullable Vec3 meets(Vec3[] from, Vec3[] to) {
			for (int j = 0; j <= BladeSweep.EDGE_POINTS; j++) {
				double f = j / (double) BladeSweep.EDGE_POINTS;
				Vec3 at = clip(from[0].lerp(from[1], f), to[0].lerp(to[1], f));
				if (at != null) {
					return at;
				}
			}
			return clip(to[0], to[1]);
		}

		/** Whether a monster's limb sweep ({@link BlowLines#path}) meets this shield face. */
		public @Nullable Vec3 meetsLimb(Vec3[][] limb) {
			Vec3[] before = limb[0];
			for (int i = 1; i <= LIMB_STEPS; i++) {
				double f = i / (double) LIMB_STEPS;
				Vec3[] now = {limb[0][0].lerp(limb[1][0], f), limb[0][1].lerp(limb[1][1], f)};
				Vec3 at = meets(before, now);
				if (at != null) {
					return at;
				}
				before = now;
			}
			return null;
		}
	}
}
