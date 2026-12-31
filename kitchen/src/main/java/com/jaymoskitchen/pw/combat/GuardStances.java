package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.core.Dismember;
import com.jaymoskitchen.pw.core.wounds.BodyPlan;
import io.netty.buffer.ByteBuf;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Guard stances (Andy, 2026-12-01: "build it, stances should be accessed with F and scroll up for high, down for middle,
 * so you can still scroll and target limbs if you have that unlocked"). A raised weapon or shield guard is held on one of
 * three lines, stepped with F held and the wheel (the client's {@code GuardLineScroll}; the wheel alone still picks a
 * limb when locked on):
 * <ul>
 * <li><b>High</b> covers the head and shoulders: its parry window is longer against a blow there ({@link #COVERED_PARRY})
 * and shorter against one at the legs. Like every raised guard, it stops a blow from the front whole on any line (Andy,
 * 2026-12-17: "lines only change the parry window").</li>
 * <li><b>Low</b> covers the legs and hips, and is as quick to miss the parry against the head.</li>
 * <li><b>Middle</b> stops every blow whole, on any line, for wind ({@link Guard#BLOCK_WIND_PER_DAMAGE}), with the
 * usual parry window. Andy (Vanilla+ 2026-12-12): "blocking should always start in the middle, that way you dont have be
 * percise with a scroll, you can always repull guard to get a middle block. middle block should defend against
 * everything only taking from your stamina (wind)". Every raise starts here: a fresh press of F puts the stance back to
 * the middle ({@code GuardKey}'s receiver, the client's {@code GuardKeyClient}).</li>
 * </ul>
 * High and low keep their bonuses: the longer parry window on the covered line, a shield's repel.
 * Every blow comes on a line ({@link #line}): a player's where they aim, an arrow's where it flies, a mob's as it chose
 * when it wound up ({@link #pick}; the cue round your crosshair shows it, {@code AttackTells}). Veterans aim at the
 * line your stance leaves open more often than not ({@link #aimsAtGaps}), plain monsters at any line alike, and a veteran ({@link #veteran}) may show one line and strike on another. The stance also
 * decides the swings you throw unlocked ({@code RegionSwings}) and how the guard is held ({@code ParryPose},
 * {@code GuardTrack}).
 */
public final class GuardStances {
	/** The lines, low to high (a stance is one of them too). */
	public static final int LOW = -1, MID = 0, HIGH = 1;
	/**
	 * Two guard forms past the lines (Andy's Hellish Quart picks, 2026-12-12; the game's ideas only, {@link GuardForms}):
	 * the long guard, the point held out at the foe's face (the middle line otherwise), and the hanging guard, the hand high
	 * and the point down (the high line otherwise). {@link #stance} gives the line they stand on, {@link #form} the form.
	 */
	public static final int LONG = 2, HANGING = 3;
	/** The wheel's order, notch by notch: the long guard below the low line, the hanging guard above the high one. */
	private static final int[] WHEEL = {LONG, LOW, MID, HIGH, HANGING};
	/** Share of a blow on the covered line a guard stops, and (a power's own guard only, {@link #powerShare}) on the open line. */
	static final float COVERED_SHARE = 1.0F, OPEN_SHARE = 0.1F;
	/** Share of any blow the middle guard stops (it pays wind for it: {@link Guard#BLOCK_WIND_PER_DAMAGE}). */
	static final float MIDDLE_SHARE = 1.0F;
	/** Ticks the parry windows grow by against a blow on the covered line, and shrink by against one on the open line. */
	static final int COVERED_PARRY = 2, OPEN_PARRY = 2;
	/**
	 * A trained fighter or a veteran ({@link #aimsAtGaps}) facing a stance aims at the open line this share of the time, at
	 * the covered line this share, else the middle. A plain monster picks any of the three alike.
	 */
	static final float OPEN_PICK = 0.55F, COVERED_PICK = 0.15F;
	/** Facing the middle guard: high this share of the time, low this share, else the middle. */
	static final float MID_HIGH_PICK = 0.3F, MID_LOW_PICK = 0.25F;
	/** A veteran: armed and with this much armour, or this much health. It feints this share of its blows. */
	static final double VETERAN_ARMOUR = 8.0, VETERAN_HEALTH = 30.0;
	public static final float FEINT_CHANCE = 0.3F;
	/** Where on the body (share of its height from the feet) a mob's blow on each line lands. */
	static final double HIGH_AT = 0.87, MID_AT = 0.58, LOW_AT = 0.25, LINE_SPREAD = 0.04;
	/** Ticks a picked line holds for a mob's blow when nothing wound it up (so the guard and the wound agree). */
	static final int PICK_HOLD = 4;

	/** On a player whose guard isn't the middle one: the stance ({@link #HIGH} or {@link #LOW}). */
	public static final AttachmentType<Integer> STANCE = AttachmentRegistry.create(JaymosPowers.id("guard_stance"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Client to server: the guard steps to this stance. */
	public record Step(int stance) implements CustomPacketPayload {
		public static final Type<Step> TYPE = new Type<>(JaymosPowers.id("guard_stance"));
		public static final StreamCodec<ByteBuf, Step> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Step::stance, Step::new);

		@Override
		public Type<Step> type() {
			return TYPE;
		}
	}

	private record Aimed(int line, long until) {
	}

	/** The line each mob's coming blow is on, while it lasts. */
	private static final Map<Mob, Aimed> AIMED = new WeakHashMap<>();

	private GuardStances() {
	}

	static void init() {
		GuardForms.init();
		GuardSets.init();
		PayloadTypeRegistry.serverboundPlay().register(Step.TYPE, Step.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Step.TYPE, (payload, context) -> set(context.player(), payload.stance()));
	}

	/**
	 * Andy (2026-12-18): "the screen will say low guard but the player is still in high and vice versa, it isnt responsive
	 * enough". The player's own client puts the guard on its line the moment the wheel steps it, then the server echoes
	 * each step back; over a quick scroll those echoes came in a step behind and set the guard back where it had just been.
	 * For {@link #HOLD_TICKS} after a step on the client, that step stands over what the server last sent; by then the
	 * server's echo of the last step has come in.
	 */
	static final int HOLD_TICKS = 20;
	/** The client's own player whose guard stepped last ({@link #set} on the client side), its stance, and until when it holds (client game time). */
	private static java.lang.ref.WeakReference<Player> steppedBy = new java.lang.ref.WeakReference<>(null);
	private static int ownStance;
	private static long steppedUntil = Long.MIN_VALUE;

	/** The stance stepped to on this client, if {@code player} is the one who stepped it and it still holds ({@link #HOLD_TICKS}), else null. */
	private static @Nullable Integer ownStep(Player player) {
		if (!player.level().isClientSide() || steppedBy.get() != player) {
			return null;
		}
		long now = player.level().getGameTime();
		return now < steppedUntil && steppedUntil - now <= HOLD_TICKS ? ownStance : null;
	}

	/** Puts {@code player}'s guard on {@code stance}, or the guard nearest it that what's in hand holds ({@link #fitting}, its guard set: {@link GuardSets}). */
	public static void set(Player player, int stance) {
		int to = fitting(player, Mth.clamp(stance, LOW, HANGING));
		if (player.level().isClientSide()) {
			// (the client's own step: it stands over the server's echoes of the steps before it, HOLD_TICKS)
			steppedBy = new java.lang.ref.WeakReference<>(player);
			ownStance = to;
			steppedUntil = player.level().getGameTime() + HOLD_TICKS;
		}
		if (to == MID) {
			player.removeAttached(STANCE);
		} else {
			player.setAttached(STANCE, to);
		}
	}

	/**
	 * {@code stance} if what {@code player} has in hand holds it ({@link GuardForms#fits}), else the guard nearest it that it
	 * does: in a guard set, the set's nearest ({@link GuardSets#nearest}); otherwise a form falls to its own line.
	 */
	static int fitting(Player player, int stance) {
		if (GuardForms.fits(player, stance)) {
			return stance;
		}
		GuardSets.Group group = GuardSets.of(player);
		if (group != null) {
			return GuardSets.nearest(GuardSets.mask(player, group), stance);
		}
		return lineOf(stance);
	}

	/** Where {@code player}'s raised guard starts: the middle, or the guard their set for what's in hand holds nearest it. */
	public static int home(Player player) {
		return fitting(player, MID);
	}

	/** The next stance a notch of the wheel takes {@code player}'s guard to from {@code from} ({@code step} up or down), skipping guards what's in hand doesn't hold (its guard set). */
	public static int stepped(Player player, int from, int step) {
		int at = 2;
		for (int i = 0; i < WHEEL.length; i++) {
			if (WHEEL[i] == from) {
				at = i;
			}
		}
		for (int i = at + step; i >= 0 && i < WHEEL.length; i += step) {
			if (GuardForms.fits(player, WHEEL[i])) {
				return WHEEL[i];
			}
		}
		return from;
	}

	/** The line a stance or form stands on: the long guard the middle, the hanging guard the high. */
	public static int lineOf(int stance) {
		return stance == LONG ? MID : stance == HANGING ? HIGH : Mth.clamp(stance, LOW, HIGH);
	}

	/** {@code entity}'s guard as held, a form included ({@link #LONG}, {@link #HANGING}), on a guard what's in hand holds ({@link #fitting}): {@link #MID} for anyone without one. */
	public static int form(@Nullable Entity entity) {
		if (!(entity instanceof Player player)) {
			return MID;
		}
		Integer stance = ownStep(player);
		if (stance == null) {
			stance = player.getAttached(STANCE);
		}
		int form = stance == null ? MID : Mth.clamp(stance, LOW, HANGING);
		// (a guard what's in hand doesn't hold, say after a swap from a sword to a shield, stands on the nearest one it does)
		return fitting(player, form);
	}

	/** {@code entity}'s guard stance (both sides): {@link #MID} for anyone without one. */
	public static int stance(@Nullable Entity entity) {
		if (!(entity instanceof Player player)) {
			return MID;
		}
		return lineOf(form(player));
	}

	/** The line a body part is on: the head high, the legs low, the trunk and arms the middle. */
	public static int lineOfPart(int part) {
		return switch (part) {
			case Dismember.HEAD -> HIGH;
			case Dismember.RIGHT_LEG, Dismember.LEFT_LEG -> LOW;
			default -> MID;
		};
	}

	/** The line at {@code y} on {@code victim}: the top {@code 0.3} of it high, the bottom {@code 0.4} low. */
	static int lineAt(LivingEntity victim, double y) {
		AABB box = victim.getBoundingBox();
		double share = (y - box.minY) / Math.max(0.01, box.getYsize());
		return share >= 0.7 ? HIGH : share < 0.4 ? LOW : MID;
	}

	/** The line {@code source}'s blow comes at {@code victim} on. */
	public static int line(LivingEntity victim, DamageSource source) {
		Entity direct = source.getDirectEntity();
		Entity by = source.getEntity();
		if (direct != null && !(direct instanceof LivingEntity)) {
			// an arrow, a bolt, a thrown thing: where it flies
			return lineAt(victim, direct.getBoundingBox().getCenter().y);
		}
		if (by instanceof Player player && direct == by) {
			return lineOfPart(Dismember.aimedPart(player, victim));
		}
		if (by instanceof Mob mob) {
			Integer aimed = aimed(mob);
			if (aimed != null) {
				return aimed;
			}
			int line = pick(mob, victim);
			aim(mob, line, mob.level().getGameTime() + PICK_HOLD);
			return line;
		}
		return MID;
	}

	/** A line for {@code mob}'s next blow at {@code target}: the line its stance leaves open, most often. */
	public static int pick(Mob mob, LivingEntity target) {
		if (mob.getMainHandItem().isEmpty() && BodyPlan.of(mob) == BodyPlan.QUADRUPED) {
			return LOW;
		}
		float roll = mob.getRandom().nextFloat();
		if (!aimsAtGaps(mob)) {
			// (Andy's pick b2, 2026-12-17) a plain monster (a zombie, a skeleton) doesn't read your guard: any line alike
			return roll < 1.0F / 3.0F ? HIGH : roll < 2.0F / 3.0F ? LOW : MID;
		}
		int stance = stance(target);
		if (stance == MID) {
			return roll < MID_HIGH_PICK ? HIGH : roll < MID_HIGH_PICK + MID_LOW_PICK ? LOW : MID;
		}
		return roll < OPEN_PICK ? -stance : roll < OPEN_PICK + COVERED_PICK ? stance : MID;
	}

	/**
	 * Whether {@code mob} reads a guard and aims at the line it leaves open: a {@link #veteran}, or a fighter Kingdoms
	 * judges trained or better (its {@code FightSkill}: soldiers, realm guards, illagers, raiders, knights, masters).
	 */
	public static boolean aimsAtGaps(Mob mob) {
		if (veteran(mob)) {
			return true;
		}
		Object step = com.jaymoskitchen.pw.compat.KingdomsCompat.call("fight.tactics.FightSkill", "step", new Class<?>[] {Entity.class}, -1, mob);
		return step instanceof Integer i && i >= 1;
	}

	/** Another line than {@code shown}, for a feint: the far one if {@code target}'s stance covers {@code shown}, else the open one. */
	public static int feintTo(Mob mob, LivingEntity target, int shown) {
		int stance = stance(target);
		if (stance != MID && stance != shown) {
			return -stance;
		}
		if (shown == MID) {
			return mob.getRandom().nextBoolean() ? HIGH : LOW;
		}
		return -shown;
	}

	/** Whether {@code mob} fights well enough to feint: armed, and armoured or hardy. */
	public static boolean veteran(Mob mob) {
		return !mob.getMainHandItem().isEmpty() && (mob.getArmorValue() >= VETERAN_ARMOUR
			|| mob.getAttributes().hasAttribute(Attributes.MAX_HEALTH) && mob.getMaxHealth() >= VETERAN_HEALTH);
	}

	/** {@code mob}'s coming blow is on {@code line} until {@code until} (game time). */
	public static void aim(Mob mob, int line, long until) {
		AIMED.put(mob, new Aimed(Mth.clamp(line, LOW, HIGH), until));
	}

	/** {@code mob}'s blow has landed (or gone): its line is forgotten. */
	public static void landed(Mob mob) {
		AIMED.remove(mob);
	}

	/** The line {@code mob}'s blow is on just now, or null. */
	public static @Nullable Integer aimed(Mob mob) {
		Aimed aimed = AIMED.get(mob);
		if (aimed == null) {
			return null;
		}
		if (mob.level().getGameTime() > aimed.until()) {
			AIMED.remove(mob);
			return null;
		}
		return aimed.line();
	}

	/** Where on {@code victim} (y) a blow on {@code line} lands, a little either way. */
	public static double heightOf(LivingEntity victim, int line) {
		AABB box = victim.getBoundingBox();
		double at = line == HIGH ? HIGH_AT : line == LOW ? LOW_AT : MID_AT;
		at += (victim.getRandom().nextDouble() - 0.5) * 2.0 * LINE_SPREAD;
		return box.minY + box.getYsize() * at;
	}

	/** Whether {@code victim}'s guard is up on a line of its own (a weapon or shield guard, not the middle). */
	private static boolean onLine(LivingEntity victim) {
		return victim instanceof Player player && stance(player) != MID && Guard.raised(player);
	}

	/**
	 * What {@code victim}'s raised guard stops of {@code damage} (vanilla had it stop {@code blocked}): all of a blow from the
	 * front on any line, in any of the five guards, whatever weapon or shield holds it (from
	 * {@code LivingEntity.applyItemBlocking}, {@code GuardStanceBlockMixin}). The long guard blocks as every guard does; it
	 * still parries a thrust sooner and a cut later ({@link #parryShift}).
	 */
	public static float blocked(LivingEntity victim, DamageSource source, float damage, float blocked) {
		if (blocked <= 0.0F || damage <= 0.0F) {
			return blocked;
		}
		if (victim instanceof Player player && stance(player) == MID && Guard.raised(player)) {
			// the middle guard stops it whole, whatever the line (and pays wind for it: Guard)
			return Math.max(blocked, damage * MIDDLE_SHARE);
		}
		if (!onLine(victim)) {
			return blocked;
		}
		// (Andy's pick b1, 2026-12-17: "Stop all of it from the front again; lines only change the parry window") a raised
		// guard stops a blow from the front whole on any line; the line only widens or narrows the parry window
		return Math.max(blocked, damage * COVERED_SHARE);
	}

	/**
	 * A power's own guard (the Z Fighter's crossed arms, the Darktide guard; Andy, 2026-12-01: "they should too"): the share
	 * of a blow it stops on {@code source}'s line, from its usual {@code base} share. All of it on the covered line, as little
	 * against the open line as a weapon guard stops there, {@code base} in the middle.
	 */
	public static float powerShare(LivingEntity victim, DamageSource source, float base) {
		int stance = stance(victim);
		if (stance == MID) {
			return base;
		}
		int line = line(victim, source);
		return line == stance ? COVERED_SHARE : line == -stance ? base * OPEN_SHARE / Guard.GUARD_SHARE : base;
	}

	/** A power's own guard or counter: ticks its parry window grows by on the covered line (fewer on the open line). */
	public static int powerWindow(LivingEntity victim, DamageSource source) {
		int stance = stance(victim);
		if (stance == MID) {
			return 0;
		}
		int line = line(victim, source);
		return line == stance ? COVERED_PARRY : line == -stance ? -OPEN_PARRY : 0;
	}

	/** Whether {@code source}'s blow comes on the line {@code victim}'s stance leaves open. */
	public static boolean open(LivingEntity victim, DamageSource source) {
		int stance = stance(victim);
		return stance != MID && line(victim, source) == -stance;
	}

	/** Whether {@code source}'s blow comes on the line {@code victim}'s stance covers. */
	public static boolean covered(LivingEntity victim, DamageSource source) {
		int stance = stance(victim);
		return stance != MID && line(victim, source) == stance;
	}

	/** Ticks to take off how long the guard has been up when timing a parry: more on the covered line, fewer on the open. */
	static int parryShift(LivingEntity victim, DamageSource source) {
		int form = form(victim);
		if (form == LONG && victim instanceof Player player && Guard.raised(player)) {
			return GuardForms.thrust(source) ? COVERED_PARRY : -OPEN_PARRY;
		}
		if (form == HANGING && onLine(victim) && line(victim, source) == HIGH) {
			return COVERED_PARRY + GuardForms.HANGING_PARRY;
		}
		if (!onLine(victim)) {
			return 0;
		}
		int stance = stance(victim);
		int line = line(victim, source);
		return line == stance ? COVERED_PARRY : line == -stance ? -OPEN_PARRY : 0;
	}
}
