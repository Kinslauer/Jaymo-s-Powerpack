package com.jaymospowers.fight;

import com.jaymospowers.boxing.Boxing;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.LimbBoxes;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyClips.Clip;
import com.jaymospowers.fight.anim.BodyClips.Motion;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A boxer's evades (Andy, 2026-12-26: "body really moves"): with a style learnt and bare hands, the Dodge key throws the
 * style's own evade in place of the step ({@link #thrown}). Nothing misses by luck: the head, chest and arms lean off the
 * line exactly as they're drawn ({@link #pose}, laid on the body by {@link BodyRig}), and a blow lands on whatever part of
 * them it still meets ({@link #boxes}). So a slip beats a straight blow and a wide swing can catch you all the same.
 * <ul>
 * <li>A <b>slip</b> takes the head and chest off to a side; a <b>bob</b> ducks under and in; a <b>pull</b> leans back out of
 * reach; a <b>shoulder roll</b> stays put behind the lead shoulder, and a blow that lands on that shoulder is turned off it
 * ({@link #turned}).</li>
 * <li>Thrown just in time, each opens its counter ({@link #punch}): it hits as hard as a blow after a parry does, and they
 * differ in {@link #reach}, {@link #shove} and how long they daze ({@link Counters}).</li>
 * </ul>
 * An evade is a kind of dodge to {@link Dodge}: the same rules, wait and perfect dodge; held on, it goes into the roll.
 */
public enum Evade {
	// evade(ticks, how deep the knees go (pixels), counter's reach, shove (0: the punch's own) and daze, speeds)
	SLIP_LEFT(10, 1.5F, 0.0F, 0.0F, 0, 0.26, 0.20, 0.12, 0.05),
	SLIP_RIGHT(10, 1.5F, 0.0F, 0.0F, 0, 0.26, 0.20, 0.12, 0.05),
	BOB(11, 8.0F, 0.0F, 0.6F, 20, 0.20, 0.17, 0.13, 0.08),
	PULL(11, 1.5F, 1.0F, 1.8F, 30, 0.42, 0.34, 0.24, 0.14, 0.08),
	SHOULDER(12, 1.5F, 0.0F, 0.6F, 50);

	/** Their kinds among {@link Dodge}'s, from here up. */
	public static final int FIRST = Dodge.AIR + 1;
	/** Ticks between two. */
	public static final int COOLDOWN = 14;
	/** Into the lean over this long, and back out of it over this (ticks). */
	private static final float IN = 2.0F, OUT = 4.0F;
	/** What one costs at a style's first level and at its last (half-feathers). */
	static final float COST_FIRST = 2.0F, COST_LAST = 1.0F;
	/** More to a side than this (sine) is a slip. */
	private static final double SIDEWAYS = 0.5;
	/** The legs stand this far apart, one ahead of the other (radians from under the hips). */
	public static final float STANCE = 0.3F;
	/** A blow with no edge of its own carries on this far past where the body stood (blocks). */
	private static final double BEYOND = 0.4;

	// The channels of BodyClips for bare fists, a right-hander's: twist, lean, main fist yaw, lift, reach, off fist yaw, lift, reach, stride, elbows, bank, head yaw, head pitch
	/** Off to the main hand's side, that hand drawn back ready. */
	private static final float[] SLIP = pose(26, 14, -16, 26, 5.0F, -18, 24, 5.6F, 10, 0.5F, -27, 6, 0);
	private static final float[] SLIP_AWAY = mirrored(SLIP);
	/** Bent low at the hips, both fists at the temples. */
	private static final float[] DUCK = pose(8, 56, -14, 36, 5.0F, -14, 36, 5.0F, 12, 0.5F, 0, 0, -40);
	/** Sat back on the rear leg, chin away. */
	private static final float[] BACK = pose(20, -26, -20, 10, 5.4F, -18, 4, 7.0F, 12, 0.5F, 0, 0, 14);
	/** Side on behind the lead shoulder, its arm across the belly and the other fist under the chin; the Bastion leads with the main hand. */
	private static final float[] BEHIND = pose(-72, -18, -40, -30, 7.0F, -20, 6, 5.0F, -12, 0.7F, 22, 24, 12);
	private static final float[] BEHIND_OFF = mirrored(BEHIND);

	/** The switch ({@code boxing}), for the game tests to turn off. */
	static boolean on = FightModules.BOXING;

	/** How long it's drawn, till the body is upright again (ticks). */
	public final int ticks;
	/** How far the hips sink (pixels). */
	public final float sink;
	/** Its counter: this much further (blocks), with this shove, dazing this long (ticks). */
	final float reach, shove;
	final int daze;
	/** Its speed along the ground, tick by tick (blocks a tick). */
	public final double[] speed;

	Evade(int ticks, float sink, float reach, float shove, int daze, double... speed) {
		this.ticks = ticks;
		this.sink = sink;
		this.reach = reach;
		this.shove = shove;
		this.daze = daze;
		this.speed = speed;
	}

	private static float[] pose(float... channels) {
		float[] pose = new float[BodyClips.CHANNELS];
		System.arraycopy(channels, 0, pose, 1, BodyClips.CHANNELS - 1);
		return pose;
	}

	/** The same pose the other way round, each hand doing what the other did. */
	private static float[] mirrored(float[] pose) {
		float[] other = pose.clone();
		for (int i : new int[] {BodyClips.TWIST, BodyClips.STRIDE, BodyClips.BANK, BodyClips.HEAD_YAW}) {
			other[i] = -pose[i];
		}
		for (int i = 0; i < 3; i++) {
			other[BodyClips.REACH_YAW + i] = pose[BodyClips.OFF_YAW + i];
			other[BodyClips.OFF_YAW + i] = pose[BodyClips.REACH_YAW + i];
		}
		other[BodyClips.ELBOWS] = 1.0F - pose[BodyClips.ELBOWS];
		return other;
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !slips(entity, source, amount));
	}

	// ---------------------------------------------------------------- which one (both sides)

	/** The evade a dodge of that kind is, or null for a step, a roll or a dash. */
	public static @Nullable Evade of(int kind) {
		int at = kind - FIRST;
		return at >= 0 && at < values().length ? values()[at] : null;
	}

	/** Its kind among {@link Dodge}'s. */
	public int kind() {
		return FIRST + ordinal();
	}

	/** What {@code player}'s Dodge key throws with {@code way} (a unit vector on the ground) held, or null for a plain step: no style, or no fists. */
	public static @Nullable Evade thrown(Player player, Vec3 way) {
		Boxing.Style style = on ? Boxing.boxing(player) : null;
		if (style == null) {
			return null;
		}
		double right = way.dot(Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F));
		Evade slip = right > SIDEWAYS ? SLIP_RIGHT : right < -SIDEWAYS ? SLIP_LEFT : null;
		return switch (style) {
			case ARROW_SLIT -> slip != null ? slip : BOB;
			case LONG_GUARD -> PULL;
			case BASTION -> slip != null ? slip : SHOULDER;
			case BRANCHING -> slip != null ? slip : PULL;
		};
	}

	/** Which way it takes a body facing {@code yaw}; one that stays put would roll on backward. */
	public Vec3 way(float yaw) {
		return Vec3.directionFromRotation(0.0F, this == SLIP_LEFT ? yaw - 90.0F : this == SLIP_RIGHT ? yaw + 90.0F : this == BOB ? yaw : yaw + 180.0F);
	}

	/** What one costs {@code player} in the style they box in. */
	public static int cost(Player player) {
		Boxing.Style style = Boxing.style(player);
		int level = style == null ? 1 : Math.max(1, Boxing.level(player, style));
		return Math.round(Mth.lerp((level - 1.0F) / (Boxing.MAX_LEVEL - 1.0F), COST_FIRST, COST_LAST));
	}

	/** Whether {@code body} leads with its main hand: a southpaw, as the Bastion stands. */
	private static boolean leadsMain(LivingEntity body) {
		return body instanceof Player player && Boxing.style(player) == Boxing.Style.BASTION;
	}

	/** The counter it opens for {@code body}: the rear uppercut out of a bob, the rear straight out of a pull or a shoulder roll, the hook on the side slipped to. */
	Move punch(LivingEntity body) {
		boolean rearMain = !leadsMain(body);
		return switch (this) {
			case BOB -> Fists.punch(Fists.UPPERCUT, rearMain);
			case PULL, SHOULDER -> Fists.punch(Fists.STRAIGHT, rearMain);
			case SLIP_LEFT, SLIP_RIGHT -> Fists.punch(Fists.HOOK, toMain(body));
		};
	}

	/** Whether this slip goes to the side of {@code body}'s main hand. */
	private boolean toMain(LivingEntity body) {
		return (this == SLIP_RIGHT) == (body.getMainArm() == HumanoidArm.RIGHT);
	}

	// ---------------------------------------------------------------- where the body is (both sides)

	/** How far into its lean it is {@code t} ticks in (0 to 1). */
	public float lean(float t) {
		float k = Mth.clamp(Math.min(t / IN, (this.ticks - t) / OUT), 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	/** The body at its fullest, in {@link BodyClips}' channels; not to be written to. */
	public float[] pose(LivingEntity body) {
		return switch (this) {
			case SLIP_LEFT, SLIP_RIGHT -> toMain(body) ? SLIP : SLIP_AWAY;
			case BOB -> DUCK;
			case PULL -> BACK;
			case SHOULDER -> leadsMain(body) ? BEHIND : BEHIND_OFF;
		};
	}

	/** An evade under way, and how many ticks in. */
	record Now(Evade evade, int t) {
	}

	/**
	 * {@code body}'s head, torso, arms and legs where an evade under way has them, or null with none: what a blow meets, as
	 * {@link LimbBoxes#of} lays out a standing one. {@code missing}: the parts it has lost.
	 */
	public static @Nullable List<LimbBoxes.Box> boxes(LivingEntity body, int missing) {
		Now now = Dodge.evade(body);
		float lean = now == null ? 0.0F : now.evade().lean(now.t());
		if (lean <= 0.0F || body.isPassenger() || body.getPose() != Pose.STANDING && body.getPose() != Pose.CROUCHING) {
			return null;
		}
		float[] pose = new float[BodyClips.CHANNELS], full = now.evade().pose(body);
		Clip rest = Style.FIST.clips.get(Motion.IDLE);
		if (rest == null) {
			return null;
		}
		rest.sample(0.0F, pose);
		for (int i = 1; i < pose.length; i++) {
			pose[i] = Mth.lerp(lean, pose[i], full[i]);
		}
		BodyRig rig = new BodyRig();
		float yaw = body.yBodyRot, scale = body.getScale();
		rig.standing().apply(pose, body.getMainArm() == HumanoidArm.RIGHT ? 1 : -1, body.getYHeadRot() - yaw, body.getXRot(), 0.0F, true, false, false, false,
			Grip.FISTS, false);
		double px = body.getDimensions(Pose.STANDING).height() / 32.0, down = now.evade().sink * lean * px;
		Vec3 feet = body.position(), sunk = feet.subtract(0.0, down, 0.0);
		Vec3 up = new Vec3(0.0, 1.0, 0.0), right = Vec3.directionFromRotation(0.0F, yaw + 90.0F), ahead = Vec3.directionFromRotation(0.0F, yaw);
		List<LimbBoxes.Box> boxes = new ArrayList<>(8);
		LimbBoxes.add(boxes, missing, Dismember.HEAD, rig.head(sunk, yaw, scale),
			new Vec3[] {Vec3.directionFromRotation(0.0F, body.getYHeadRot() + 90.0F), up, Vec3.directionFromRotation(0.0F, body.getYHeadRot())}, 4.0 * px, 4.0 * px, 4.0 * px);
		LimbBoxes.add(boxes, missing, LimbBoxes.TORSO, rig.torso(sunk, yaw, scale), rig.torsoAxes(yaw), 4.0 * px, 6.0 * px, 2.0 * px);
		boolean mainRight = body.getMainArm() == HumanoidArm.RIGHT;
		Vec3[][] arms = rig.arms(sunk, yaw, scale);
		for (int i = 0; i < 2; i++) {
			int part = (i == 0) == mainRight ? Dismember.RIGHT_ARM : Dismember.LEFT_ARM;
			limb(boxes, missing, part, arms[i][0], arms[i][1], 2.0 * px);
			limb(boxes, missing, part, arms[i][1], arms[i][2], 2.0 * px);
		}
		double leg = 6.0 * px - down / 2.0;
		Vec3[] legs = {right, up, ahead};
		LimbBoxes.add(boxes, missing, Dismember.RIGHT_LEG, feet.add(0.0, leg, 0.0).add(right.scale(2.0 * px)), legs, 2.0 * px, leg, 2.0 * px);
		LimbBoxes.add(boxes, missing, Dismember.LEFT_LEG, feet.add(0.0, leg, 0.0).add(right.scale(-2.0 * px)), legs, 2.0 * px, leg, 2.0 * px);
		return boxes;
	}

	private static void limb(List<LimbBoxes.Box> boxes, int missing, int part, Vec3 from, Vec3 to, double half) {
		Vec3 along = to.subtract(from);
		double length = along.length();
		if (length < 1.0E-4) {
			return;
		}
		along = along.scale(1.0 / length);
		Vec3 across = along.cross(Math.abs(along.y) > 0.9 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0)).normalize();
		LimbBoxes.add(boxes, missing, part, from.add(to).scale(0.5), new Vec3[] {across, along, across.cross(along)}, half, length / 2.0, half);
	}

	// ---------------------------------------------------------------- what comes of a blow (server)

	/** Whether {@code body} is behind its shoulder now. */
	static boolean shouldered(LivingEntity body) {
		Now now = Dodge.evade(body);
		return now != null && now.evade() == SHOULDER && now.t() > 0 && now.t() <= SHOULDER.ticks - OUT;
	}

	/** Whether {@code part} is the shoulder {@code body} is behind. */
	private static boolean lead(LivingEntity body, int part) {
		return part == (leadsMain(body) == (body.getMainArm() == HumanoidArm.RIGHT) ? Dismember.RIGHT_ARM : Dismember.LEFT_ARM);
	}

	/** Whether {@code swing}'s blow on {@code body}'s {@code part} slides off a shoulder rolled into it. */
	static boolean turned(Swing swing, LivingEntity body, int part, Vec3 at) {
		return shouldered(body) && lead(body, part) && turn(body, swing.owner, at, BladeSweep.power(swing), Unparryable.heavy(swing));
	}

	/** In time it's free and opens the counter, as a perfect dodge; late, it's a block: it wears the stance and wind down, and a violet blow goes through. */
	private static boolean turn(LivingEntity body, LivingEntity by, Vec3 at, float power, boolean heavy) {
		boolean fresh = Dodge.fresh(body);
		if (!fresh && FightModules.UNBLOCKABLE && by.entityTags().contains(Unparryable.VIOLET)) {
			return false;
		}
		Contact.edges(by, body, at, fresh);
		if (fresh) {
			Dodge.slip(body, by);
		} else {
			Posture.strain(body, by, power, heavy, true);
		}
		return true;
	}

	/**
	 * A blow with no edge the core sweeps (a monster's, off the core) at a body in an evade: it was thrown straight at where
	 * the body stood, or, once the foe has had time to see it move, at where it is. True if it goes by, or slides off the shoulder.
	 */
	private static boolean slips(LivingEntity body, DamageSource source, float amount) {
		Now now = BladeSweep.striking || amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) ? null : Dodge.evade(body);
		if (now == null || !(source.getDirectEntity() instanceof LivingEntity foe) || foe instanceof Player || foe != source.getEntity() || !Guard.melee(source)) {
			return false;
		}
		boolean fresh = Dodge.fresh(body);
		Vec3 stood = fresh ? Dodge.stoodAt(body) : body.position();
		double tall = body.getDimensions(Pose.STANDING).height();
		Vec3 from = foe.position().add(0.0, foe.getBbHeight() * Guard.STRIKE_HEIGHT, 0.0);
		Vec3 to = new Vec3(stood.x, stood.y + Mth.clamp(from.y - stood.y, tall * 0.15, tall * 0.95), stood.z);
		Vec3 past = to.subtract(from);
		past = past.lengthSqr() < 1.0E-6 ? to : to.add(past.normalize().scale(BEYOND));
		double first = Double.MAX_VALUE;
		LimbBoxes.Box met = null;
		for (LimbBoxes.Box box : LimbBoxes.of(body)) {
			double at = box.clip(from, past);
			if (at >= 0.0 && at < first) {
				first = at;
				met = box;
			}
		}
		if (met == null) {
			if (fresh) {
				Dodge.slip(body, foe);
			}
			return !LimbBoxes.of(body).isEmpty();
		}
		return shouldered(body) && lead(body, met.part())
			&& turn(body, foe, from.lerp(past, first), amount, FightModules.HEAVIES && foe.entityTags().contains(Unparryable.TAG));
	}
}
