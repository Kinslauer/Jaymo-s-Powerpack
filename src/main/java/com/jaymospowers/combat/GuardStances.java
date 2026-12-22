package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.BodyPlan;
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
 * and shorter against one at the legs.</li>
 * <li><b>Low</b> covers the legs and hips, and is as quick to miss the parry against the head.</li>
 * <li><b>Middle</b> covers the trunk and arms, the blows that come from the side.</li>
 * </ul>
 * Andy (2026-12-17, after a wither skeleton's blows came through his raised sword; his pick b1): "Stop all of it from the
 * front again; lines only change the parry window". A raised guard stops a blow from the front whole on any line (a
 * shield too, and on its own line it takes no wear and gives back feathers, {@code Guard.shieldMatched}); its parry window
 * is longer on its line ({@link #COVERED_PARRY}) and shorter off it ({@link #OPEN_PARRY}). A player's blow on another
 * player's open line still gets past. The powers' own guards ({@link #powerShare}, {@link #powerWindow}) keep their
 * shares by line.
 * <p>
 * Which guards the wheel steps through is the guard set of what's in hand ({@link GuardSets}, Andy, 2026-12-21): every
 * weapon the high, middle and low guards, light weapons and swords the hanging and long guards too, a shield the middle
 * guard, each changeable by the player.
 * Every blow comes on a line ({@link #line}): a player's where they aim, an arrow's where it flies, a mob's as it chose
 * when it wound up ({@link #pick}; the cue round your crosshair shows it, {@code AttackTells}). Trained fighters and
 * veterans aim at the line your stance leaves open more often than not ({@link #aimsAtGaps}), plain monsters at any line
 * alike, and a veteran ({@link #veteran}) may show one line and strike on another. The stance also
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
	/** Ticks the parry windows grow by against a blow on the covered line, and shrink by against one on any other line. */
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

	/**
	 * On a person who holds a guard line (Andy's picks, 2026-12-17: "a low guarding opponent's head or unguarded torso" open
	 * to your blow): {@link #HIGH}, {@link #MID} or {@link #LOW}, picked by Kingdoms' {@code NpcGuardLines} by their skill
	 * and habits ({@link #npcLine}). Synced so their raised guard is drawn on it (the Fiery guard clips' {@code _high} and
	 * {@code _low}); gone when they're out of a fight.
	 */
	public static final AttachmentType<Integer> NPC_LINE = AttachmentRegistry.create(JaymosPowers.id("npc_guard_line"),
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

	/** The line each mob's coming blow is on, while it lasts (a Within training dummy's too, which isn't a mob). */
	private static final Map<LivingEntity, Aimed> AIMED = new WeakHashMap<>();
	/** Mobs held to one line for every blow ({@link #hold}): a Kingdoms training partner repeating an attack. */
	private static final Map<Mob, Integer> HELD = new WeakHashMap<>();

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
	 * enough". The player's own client puts the guard on its line the moment it steps (the wheel, a flick, the guard key),
	 * then the server echoes each step back. Over a quick scroll those echoes came in a step behind and set the guard back
	 * where it had just been, so the body went back to the line before while the name over the hotbar showed the new one
	 * (and the next notch stepped from the old one). For {@link #HOLD_TICKS} after a step on the client, that step
	 * stands over what the server last sent; by then the server's echo of the last step has come in.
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

	/**
	 * Puts {@code player}'s guard on {@code stance}, or on the guard nearest it that what's in hand holds (its guard set,
	 * {@link GuardSets}; bare fists, the lines and the long guard for one who kicks).
	 */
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
		if (player instanceof net.minecraft.server.level.ServerPlayer server && com.jaymospowers.boxing.Boxing.fists(server)) {
			// (Andy, 2026-12-01: "what if the scrolling changed your boxing stances instead? so the three stances align with
			// the block stances") a boxer's line brings its style, if they know it; if not, their style guards that line
			// (Andy, 2026-12-17) fists up with no style taken up yet take the line's one too, if they know it
			com.jaymospowers.boxing.Boxing.use(server, boxingStyleAt(to));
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
		return stance == LONG ? MID : stance == HANGING ? HIGH : stance;
	}

	/** Where {@code player}'s raised guard starts: the middle, or the guard their set for what's in hand holds nearest it ({@link GuardSets#home}). */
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

	/** The boxing style each line belongs to: the Arrow Slit's gloves at the face high, the Long Guard middle, the Bastion's low arm low. */
	public static com.jaymospowers.boxing.Boxing.Style boxingStyle(int line) {
		return line == HIGH ? com.jaymospowers.boxing.Boxing.Style.ARROW_SLIT
			: line == LOW ? com.jaymospowers.boxing.Boxing.Style.BASTION : com.jaymospowers.boxing.Boxing.Style.LONG_GUARD;
	}

	/** The boxing style a guard stance (a line or a form) brings: the long guard is Branching's (the kicker's), the rest their line's. */
	public static com.jaymospowers.boxing.Boxing.Style boxingStyleAt(int stance) {
		return stance == LONG ? com.jaymospowers.boxing.Boxing.Style.BRANCHING : boxingStyle(lineOf(stance));
	}

	/** {@code entity}'s guard stance (both sides): {@link #MID} for anyone without one. */
	public static int stance(@Nullable Entity entity) {
		if (!(entity instanceof Player player)) {
			Integer line = entity == null ? null : entity.getAttached(NPC_LINE);
			return line == null ? MID : line;
		}
		return lineOf(form(player));
	}

	// ---- people's guard lines (Andy's picks, 2026-12-17) ---------------------------------------------------------------

	/**
	 * Puts {@code body}'s guard on {@code line} ({@link #HIGH}, {@link #MID} or {@link #LOW}); any other value takes its
	 * line away (out of the fight). Public for Kingdoms ({@code NpcGuardLines}, by reflection); never on a player.
	 */
	public static void npcLine(LivingEntity body, int line) {
		if (body instanceof Player) {
			return;
		}
		if (line < LOW || line > HIGH) {
			if (body.hasAttached(NPC_LINE)) {
				body.removeAttached(NPC_LINE);
			}
			Sides.npcLine(body, line);
			return;
		}
		Integer now = body.getAttached(NPC_LINE);
		if (now == null || now != line) {
			body.setAttached(NPC_LINE, line);
		}
		Sides.npcLine(body, line);
	}

	/** Whether {@code body} is a person holding a guard line ({@link #NPC_LINE}). */
	public static boolean holdsLine(@Nullable Entity body) {
		return body != null && !(body instanceof Player) && body.hasAttached(NPC_LINE);
	}

	/** The line {@code attacker}'s blow at {@code victim} comes on: a player's where they aim, a mob's as it chose. */
	public static int against(LivingEntity victim, LivingEntity attacker) {
		if (attacker instanceof Player player) {
			Integer fixed = AIMED.isEmpty() ? null : aimed(player);
			return fixed != null ? fixed : playerLine(player, victim);
		}
		Integer aimed = aimed(attacker);
		return aimed != null ? aimed : MID;
	}

	/**
	 * The line {@code player}'s blow at {@code victim} comes on: a move's own target's, else the path of the swing they just
	 * threw ({@link SwingPaths#recent}), else the part they aim at (a picked lock-on region, else their crosshair). Locked on to {@code victim} with no region picked, the key the blow was steered by leans it instead (Andy's
	 * pick a6, 2026-12-17): W, A and D the middle, S the thrust's own line, low when it's pointed down, else high.
	 */
	public static int playerLine(Player player, LivingEntity victim) {
		// (Andy, 2026-12-20) a move with a target of its own comes on that target's line: the head high, the legs low,
		// the body and the arms the middle
		com.jaymospowers.core.LockOnRegions.Region moved = com.jaymospowers.core.LockOnRegions.moveRegion(player);
		if (moved != null) {
			return switch (com.jaymospowers.core.LockOnRegions.fit(victim, moved)) {
				case HEAD -> HIGH;
				case LEGS -> LOW;
				default -> MID;
			};
		}
		// (Andy's pick p3, 2026-12-22) a swing thrown just now comes on its own path's line: the W/A/D/S key that steered
		// it picked that swing (SwingPaths). A thrust still goes in where it's pointed, as below
		SwingPaths.Path swung = SwingPaths.recent(player);
		if (swung != null && !swung.thrust()) {
			return swung.line();
		}
		if (com.jaymospowers.core.LockOn.target(player) == victim && com.jaymospowers.core.LockOnRegions.aimedLimb(player, victim) == null) {
			int steer = com.jaymospowers.combat.strings.StringEngine.steeredPlace(player);
			if (Sides.of(player) != Sides.NONE && com.jaymospowers.combat.strings.Steer.key(steer)) {
				// (Andy's KingdomCome pick s3) a flicked side: up the high line, down the low, left and right the middle
				return steer == com.jaymospowers.combat.strings.Steer.W ? HIGH : steer == com.jaymospowers.combat.strings.Steer.S ? LOW : MID;
			}
			if (steer == com.jaymospowers.combat.strings.Steer.S) {
				return player.getXRot() > THRUST_LOW_PITCH ? LOW : HIGH;
			}
			if (com.jaymospowers.combat.strings.Steer.key(steer)) {
				return MID;
			}
		}
		return lineOfPart(Dismember.aimedPart(player, victim));
	}

	/** An S thrust pointed down further than this (degrees) goes in low. */
	static final float THRUST_LOW_PITCH = 15.0F;

	/**
	 * Whether a blow on {@code line} comes at {@code victim}'s open line: for a person holding a line, any line their guard
	 * isn't on ("the one their guard isn't on"); for a player, the line their stance leaves open (none in the middle guard).
	 */
	public static boolean openTo(LivingEntity victim, int line) {
		if (holdsLine(victim)) {
			return line != stance(victim);
		}
		int stance = victim instanceof Player ? stance(victim) : MID;
		return stance != MID && line == -stance;
	}

	/** Whether a blow on {@code line} comes on the line {@code victim}'s guard covers (a player's middle guard covers none). */
	public static boolean coveredFrom(LivingEntity victim, int line) {
		if (holdsLine(victim)) {
			return line == stance(victim);
		}
		int stance = victim instanceof Player ? stance(victim) : MID;
		return stance != MID && line == stance;
	}

	/**
	 * For Kingdoms ({@code MobParry}, {@code MobBlocks}, by reflection): {@code attacker}'s blow at {@code victim} is on
	 * the open line (1), the covered line (-1) or neither (0).
	 */
	public static int openness(LivingEntity victim, LivingEntity attacker) {
		int line = against(victim, attacker);
		return OpenLines.opening(victim, attacker, line) != OpenLines.Opening.NONE ? 1 : coveredFrom(victim, line) ? -1 : 0;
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
			// (a riposte keeps the line it started on: RiposteChains)
			Integer fixed = AIMED.isEmpty() ? null : aimed(player);
			return fixed != null ? fixed : playerLine(player, victim);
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
		if (by instanceof LivingEntity body && direct == by) {
			// (a body that isn't a mob, a Within training dummy: the line it showed for its blow)
			Integer aimed = aimed(body);
			if (aimed != null) {
				return aimed;
			}
		}
		return MID;
	}

	/** A line for {@code mob}'s next blow at {@code target}: the line its stance leaves open, most often. */
	public static int pick(Mob mob, LivingEntity target) {
		Integer held = HELD.get(mob);
		if (held != null) {
			return held;
		}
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
		Object step = com.jaymospowers.compat.KingdomsCompat.call("FightSkill", "step", new Class<?>[] {Entity.class}, -1, mob);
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

	/**
	 * Every blow of {@code mob}'s comes on {@code line} till {@link #release}, and it doesn't feint: a training partner
	 * repeating one attack for you to practise stopping. Public for Kingdoms ({@code TrainingPartners}, by reflection).
	 */
	public static void hold(Mob mob, int line) {
		HELD.put(mob, Mth.clamp(line, LOW, HIGH));
	}

	/** The line {@code mob} is held to ({@link #hold}), or null. */
	public static @Nullable Integer heldLine(Mob mob) {
		return HELD.get(mob);
	}

	/** {@code mob}'s blows pick their lines again ({@link #hold}). Public for Kingdoms. */
	public static void release(Mob mob) {
		HELD.remove(mob);
	}

	/** Whether {@code mob} is held to one line ({@link #hold}). */
	public static boolean held(Mob mob) {
		return HELD.containsKey(mob);
	}

	/** {@code mob}'s coming blow is on {@code line} until {@code until} (game time). */
	public static void aim(LivingEntity mob, int line, long until) {
		AIMED.put(mob, new Aimed(Mth.clamp(line, LOW, HIGH), until));
		// (Andy's KingdomCome pick n1) a person's blow comes from a side, shown on it, and flips it
		Sides.npcBlow(mob, Mth.clamp(line, LOW, HIGH), until);
	}

	/**
	 * {@code mob}'s coming blow is on {@code line} until {@code until} (game time), from {@code side} (its own: where the swing
	 * it throws starts, {@link SwingPaths}). Andy's pick t1 (2026-12-22): the swing decides the side, not a rule.
	 */
	public static void aimSwing(LivingEntity mob, int line, long until, int side) {
		AIMED.put(mob, new Aimed(Mth.clamp(line, LOW, HIGH), until));
		Sides.npcSwing(mob, Mth.clamp(line, LOW, HIGH), until, side);
	}

	/** {@code mob}'s blow has landed (or gone): its line is forgotten. */
	public static void landed(LivingEntity mob) {
		AIMED.remove(mob);
	}

	/** The line {@code mob}'s blow is on just now, or null. */
	public static @Nullable Integer aimed(LivingEntity mob) {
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

	/** Whether {@code victim}'s weapon or shield guard is up (on its stance's line, the middle one too). */
	private static boolean onLine(LivingEntity victim) {
		return victim instanceof Player player && Guard.raised(player);
	}

	/**
	 * What {@code victim}'s raised guard stops of {@code damage} (vanilla had it stop {@code blocked}): a player's, all of a
	 * blow from the front on any line, in any of the five guards, whatever weapon or shield holds it (a player's blow on
	 * another player's open line gets past); a person's held line, all of a blow on it and none of one on another (from
	 * {@code LivingEntity.applyItemBlocking}, {@code GuardStanceBlockMixin}).
	 * <p>
	 * Andy (2026-12-21): "blocking still doesnt work ... make that system consistent". The long guard used to stop only
	 * {@code 0.35} of a cut or a blunt blow, so a sword scrolled one notch past the low line let most blows through. Now it
	 * blocks as every guard does; it still parries a thrust sooner and a cut later ({@link #parryShift}).
	 */
	public static float blocked(LivingEntity victim, DamageSource source, float damage, float blocked) {
		if (blocked > 0.0F && damage > 0.0F && holdsLine(victim) && source.getDirectEntity() instanceof LivingEntity attacker
			&& source.getEntity() == attacker && !ShieldCraft.isShield(victim.getUseItem())) {
			// (Andy's picks g4/g5, 2026-12-17) a person's raised blade on its line: a blow there is stopped whole, one on any
			// other line gets past it; a shield still stops every line
			int line = line(victim, source);
			return OpenLines.opening(victim, attacker, line) != OpenLines.Opening.NONE ? 0.0F : line == stance(victim)
				? Math.max(blocked, damage * COVERED_SHARE) : 0.0F;
		}
		if (blocked > 0.0F && damage > 0.0F && onLine(victim) && source.getEntity() instanceof Player striker && striker != victim
			&& source.getDirectEntity() == striker && !ShieldCraft.isShield(victim.getUseItem())
			&& OpenLines.opening(victim, striker, line(victim, source)) != OpenLines.Opening.NONE) {
			// (Andy's pick g7) a player's blow on another player's open line gets past the held guard (its startup frames
			// still parry it, parryShift)
			return 0.0F;
		}
		if (blocked <= 0.0F || damage <= 0.0F || !onLine(victim)
			// a shield stops every line (Andy, 2026-12-13: "Shields should block all lines"; Guard.shieldMatched)
			|| ShieldCraft.isShield(victim.getUseItem())) {
			return blocked;
		}
		// (Andy's pick b1, 2026-12-17, after a wither skeleton's blows came through his raised sword: "Stop all of it from
		// the front again; lines only change the parry window") a raised guard stops a blow from the front whole on any
		// line; the line only widens or narrows the parry window (parryShift)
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
		if (line(victim, source) == stance(victim)) {
			return COVERED_PARRY;
		}
		// (Andy's g7 note, 2026-12-17: "players can parry anything white or yellow with the startup frames of their guard"):
		// another player's blow off the line doesn't shorten the guard's startup parry
		return source.getEntity() instanceof Player && source.getDirectEntity() == source.getEntity() ? 0 : -OPEN_PARRY;
	}
}
