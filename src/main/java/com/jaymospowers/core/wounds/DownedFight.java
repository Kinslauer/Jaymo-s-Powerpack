package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.AttackTells;
import com.jaymospowers.combat.Bash;
import com.jaymospowers.combat.GuardStances;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.core.Dismember;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-05): "Downed rangers for example will turn around with our prone roll over animation and ready an arrow,
 * loosing it as you approach if you do, or getting to their feet instead, or kneeling for the best shot. Others can roll
 * over and stomp kick." A downed person that is awake, free (not carried, under a finisher, sat against a wall, in water)
 * and not a zombie (zombies only crawl at you and bite: {@link DownedCrawl#brainless}) fights from the floor when someone
 * hostile comes at it ({@link DownedCrawl#threat}):
 * <ul>
 * <li>A ranger ({@link #ranger}: a bow or crossbow in hand, both arms whole) that kept its bow as it fell (a seasoned
 * one always, a green one half the time: {@link #keepsBow}, {@code DroppedArms}) picks one of three: it rolls onto its back if it isn't on it already ({@link DownedLie#ROLLED},
 * the body menu's roll), turns its feet to you and draws ({@link Act#AIM}); it comes up onto one knee and draws, the
 * steadier shot ({@link Act#KNEEL}); or, if its wounds would let it up anyway (no bleeding-out clock), it gets to its feet.
 * Drawn, it holds until you come closer than you were or inside {@link #LOOSE_RANGE}, then looses, nocks again and draws.</li>
 * <li>Anyone else, once you come near, takes one of the ground options of a fighting game (Andy's clip,
 * {@code Assets/tekken-clip.mp4} in the vault) and keeps to it while you're about ({@link Option}). One whose wounds would
 * let it up by themselves (no bleeding-out clock) may get up behind its guard (a shield raised as it rises: the safe
 * one); log-roll aside, out from under you, and get up there; or wait for you to come into reach and get up with an
 * attack: a low kick at the shins that can sweep you, a middle kick (the fighters' kick that knocks a guard aside:
 * {@code Bash}), or a spring kick, the strongest, that leaves it wide open if you block it. Or it stays down: it rolls
 * onto its back, turns its feet to you and stomp-kicks at your legs when you're in reach ({@link Act#KICK}, a white tell
 * first), which makes space and can sweep you, but blocked, leaves it open a while. One bleeding out can only stay down
 * and kick, or roll aside. Getting up it can still be hit (Kitchen's rise).</li>
 * </ul>
 * What it's doing is synced ({@link #ACT}) so {@code DownedPose} draws it. Mobs only; a downed player fights as they choose.
 */
public final class DownedFight {
	// ---- tuning ----
	/** How far a downed ranger notices a foe, and how near (blocks) one is when it looses regardless. */
	static final double NOTICE = 18.0, LOOSE_RANGE = 10.0;
	/** Coming this much closer (blocks) than when the draw was full looses it. */
	static final double APPROACH = 1.0;
	/** Ticks to draw a bow (a crossbow's load), to come up onto a knee, held drawn at the most before it looses anyway, and to nock again. */
	static final int DRAW_TICKS = 20, LOAD_TICKS = 25, HOLD_TICKS = 100, NOCK_TICKS = 30;
	public static final int KNEEL_TICKS = 14;
	/** A ranger's picks when it first sees you, if it could get up: get up, kneel (the rest lie back and draw). Bleeding, it kneels this often. */
	static final float GET_UP_CHANCE = 0.3F, KNEEL_CHANCE = 0.35F, BLEEDING_KNEEL_CHANCE = 0.5F;
	/** A green ranger (not {@link GuardStances#veteran}) keeps its bow going down this often; the rest let it fall. */
	static final float GREEN_KEEP = 0.5F;
	/** Arrow speed (bow, crossbow) and spread lying back and kneeling (vanilla's skeleton: 1.6 and 14 - 4 x difficulty). */
	static final float BOW_SPEED = 1.6F, CROSSBOW_SPEED = 2.4F, SPREAD_BACK = 9.0F, SPREAD_KNEEL = 4.0F;
	/** Someone else: how near a foe makes it roll over, its kick's reach (blocks, from the feet), wind-up and the gap after (ticks). */
	static final double ROLL_NEAR = 4.0, KICK_REACH = 2.3;
	public static final int KICK_WINDUP = 8;
	static final int KICK_GAP = 30;
	/** The kick is still drawn this long after it lands (ticks: the leg out, then drawn back). */
	public static final int KICK_SHOWN = 8;
	/** The kick: a share of its attack damage (at least the floor), the shove (blocks a tick), how long a swept foe is down (ticks). */
	static final float KICK_SHARE = 0.5F, KICK_FLOOR = 2.0F;
	static final double KICK_SHOVE = 0.45;
	static final int SWEEP_TICKS = 30;
	/**
	 * The ground options' shares, for one that could get up (the rest of the share stays down and kicks): guard up, roll
	 * aside, low kick, middle kick, spring kick. One bleeding out rolls aside this often (else stays down).
	 */
	static final float GUARD_SHARE = 0.2F, ROLL_SHARE = 0.2F, LOW_SHARE = 0.15F, MID_SHARE = 0.15F, SPRING_SHARE = 0.1F,
		BLEEDING_ROLL_SHARE = 0.3F;
	/** A rising attack: its reach (blocks), wind-up as it comes up (low and spring kick, ticks), and the raised guard's length (ticks). */
	static final double RISE_REACH = 2.8;
	static final int LOW_WINDUP = 10, SPRING_WINDUP = 13, GUARD_TICKS = 30;
	/** The low kick (share of attack damage, at least the floor) and the spring kick (the same, its shove and lift, blocks a tick). */
	static final float LOW_SHARE_DAMAGE = 0.6F, SPRING_SHARE_DAMAGE = 1.1F, SPRING_FLOOR = 4.0F;
	static final double SPRING_SHOVE = 0.9, SPRING_LIFT = 0.35;
	/** Left open (stunned, ticks) when its kick is blocked: the toe kick, the spring kick. */
	static final int TOE_PUNISH = 30, SPRING_PUNISH = 45;
	/** A roll aside: how far (blocks), over {@link DownedLie#ROLL_TICKS}. */
	static final double ROLL_DISTANCE = 1.2;
	/** How fast it turns its feet to you (degrees a tick); a draw or kick waits until it's within this of square. */
	static final float TURN = 14.0F, SQUARE = 20.0F;

	/** What a downed mob is doing in its fight, for {@code DownedPose}. */
	public enum Act {
		NONE, AIM, KNEEL, KICK;

		static final Act[] ALL = values();
	}

	/** On a downed mob fighting from the floor: when it started (game time), shifted up 2 bits, and its {@link Act}. Synced; not saved. */
	public static final AttachmentType<Long> ACT = AttachmentRegistry.create(JaymosPowers.id("downed_fight"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	/** What a ranger chose to do on first seeing a foe. */
	private enum Plan {
		UNDECIDED, BACK, KNEEL
	}

	/** What anyone else (not a ranger) chose to do on first seeing a foe: its ground option. */
	enum Option {
		UNDECIDED, STAY, GUARD, ROLL, LOW, MID, SPRING, CRAWL
	}

	/** A rising attack on its way: at whom, which, and when it lands (game time). */
	private record Rising(LivingEntity foe, Option kind, long at) {
	}

	/** One downed mob's fight. Not saved: after a reload it looks again. */
	private static final class State {
		Plan plan = Plan.UNDECIDED;
		Option option = Option.UNDECIDED;
		/** A roll aside: which way (a unit along the ground), and when it's over (game time; -1 none yet). */
		@Nullable Vec3 rollWay;
		long rollUntil = -1L;
		/** When its current act began, when the draw is full, when it may act again (game time). */
		long since, drawn = -1L, next;
		/** How far its foe was when the draw came full. */
		double drawnAt;
		/** Whether this kick has landed. */
		boolean kicked;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();
	/** Got up with an attack: the low and spring kicks as they come up. */
	private static final Map<Mob, Rising> RISING = new WeakHashMap<>();
	/** Got up behind a raised shield: when it lowers it (game time). */
	private static final Map<Mob, Long> GUARDING = new WeakHashMap<>();

	private DownedFight() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(DownedFight::risen);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			STATES.clear();
			RISING.clear();
			GUARDING.clear();
		});
	}

	/** The act {@code entity} is in and when it began, or null (client and server). */
	public static @Nullable Act act(Entity entity) {
		Long a = entity.getAttached(ACT);
		return a == null ? null : Act.ALL[(int) (a & 3L)];
	}

	/** When {@code entity}'s act began (game time). */
	public static long actSince(Entity entity) {
		Long a = entity.getAttached(ACT);
		return a == null ? 0L : a >> 2;
	}

	/**
	 * Going down, whether ranger {@code entity} keeps hold of its bow (Andy, 2026-12-06: "some less experienced bow users
	 * still drop their weapons too"): a seasoned one always ({@link GuardStances#veteran}: armoured or hardy), a green one
	 * {@link #GREEN_KEEP} of the time. False for anyone without a bow.
	 */
	public static boolean keepsBow(LivingEntity entity) {
		return ranger(entity) && (entity instanceof Mob mob && GuardStances.veteran(mob) || entity.getRandom().nextFloat() < GREEN_KEEP);
	}

	/** Whether {@code entity} is a ranger: a bow or crossbow in a hand. */
	public static boolean ranger(LivingEntity entity) {
		return bowHand(entity) != null;
	}

	private static @Nullable InteractionHand bowHand(LivingEntity entity) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = entity.getItemInHand(hand);
			if (held.getItem() instanceof BowItem || held.getItem() instanceof CrossbowItem) {
				return hand;
			}
		}
		return null;
	}

	/** Up again, dead, or out of it: the fight is forgotten. */
	static void forget(LivingEntity entity) {
		STATES.remove(entity);
		if (entity.hasAttached(ACT)) {
			entity.removeAttached(ACT);
			if (entity.isUsingItem()) {
				entity.stopUsingItem();
			}
		}
	}

	/**
	 * A downed mob's turn at fighting from the floor (from {@link Downed#step}, after it's checked it's free to move):
	 * true if it's fighting, so it doesn't crawl this tick.
	 */
	static boolean tick(ServerLevel level, Mob mob, @Nullable Entity felledBy) {
		if (!able(mob)) {
			forget(mob);
			return false;
		}
		LivingEntity foe = DownedCrawl.threat(level, mob, felledBy);
		boolean ranger = ranger(mob) && armsWhole(mob);
		// a ranger sees you coming from afar; anyone else only once you're close (and, kicking, keeps at it while you're about)
		double notice = ranger || mob.hasAttached(ACT) ? NOTICE : ROLL_NEAR;
		if (foe == null || mob.isAlliedTo(foe) || !mob.hasLineOfSight(foe) || mob.distanceToSqr(foe) > notice * notice) {
			forget(mob);
			return false;
		}
		State s = STATES.computeIfAbsent(mob, m -> new State());
		mob.getNavigation().stop();
		long now = level.getGameTime();
		return ranger ? ranger(level, mob, foe, s, now) : brawler(level, mob, foe, s, now);
	}

	/** Free to fight from the floor: a person, awake, not a zombie, not sat against a wall, not in water. */
	private static boolean able(Mob mob) {
		return BodyPlan.of(mob) == BodyPlan.HUMANOID && !Downed.passedOut(mob) && !DownedCrawl.brainless(mob) && !Malfunction.is(mob)
			&& !mob.hasAttached(DownedLie.PROPPED) && DownedLie.wall(mob) == null && !mob.isInWater() && !Dismember.halved(mob);
	}

	private static boolean armsWhole(Mob mob) {
		return (Dismember.missing(mob) & Dismember.ARMS) == 0 && (Wounds.brokenLimbs(mob) & Dismember.ARMS) == 0;
	}

	private static boolean legsWhole(Mob mob) {
		return (Dismember.missing(mob) & Dismember.LEGS) == 0 && (Wounds.brokenLimbs(mob) & Dismember.LEGS) == 0;
	}

	/** Whether its wounds would let it up by themselves (no bleeding-out clock running). */
	private static boolean couldRise(Mob mob) {
		return !mob.hasAttached(Downed.WOUNDS);
	}

	// ---- rangers ---------------------------------------------------------------------------------------------------------

	private static boolean ranger(ServerLevel level, Mob mob, LivingEntity foe, State s, long now) {
		if (s.plan == Plan.UNDECIDED) {
			float roll = mob.getRandom().nextFloat();
			boolean kneelable = legsWhole(mob);
			if (couldRise(mob) && roll < GET_UP_CHANCE) {
				// to its feet instead: its own AI takes the bow from here
				forget(mob);
				Downed.getUp(level, mob);
				mob.setTarget(foe);
				return true;
			}
			float kneel = couldRise(mob) ? GET_UP_CHANCE + KNEEL_CHANCE : BLEEDING_KNEEL_CHANCE;
			s.plan = kneelable && roll < kneel ? Plan.KNEEL : Plan.BACK;
		}
		if (s.plan == Plan.BACK && !DownedLie.onBack(mob)) {
			// over onto its back first, as the body menu rolls one
			rollOver(level, mob);
			return true;
		}
		if (rolling(mob, now)) {
			return true;
		}
		boolean square = turnTo(mob, foe);
		Act want = s.plan == Plan.KNEEL ? Act.KNEEL : Act.AIM;
		if (act(mob) != want) {
			set(mob, want, now);
			s.since = now;
			s.drawn = -1L;
			s.next = now + (want == Act.KNEEL ? KNEEL_TICKS : 0);
		}
		if (now < s.next || !square) {
			return true;
		}
		InteractionHand hand = bowHand(mob);
		if (hand == null) {
			forget(mob);
			return false;
		}
		boolean crossbow = mob.getItemInHand(hand).getItem() instanceof CrossbowItem;
		if (!mob.isUsingItem()) {
			mob.startUsingItem(hand);
			s.drawn = now + (crossbow ? LOAD_TICKS : DRAW_TICKS);
			s.drawnAt = -1.0;
			if (crossbow) {
				level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CROSSBOW_LOADING_START.value(), SoundSource.HOSTILE, 0.8F, 1.0F);
			}
			return true;
		}
		if (now < s.drawn) {
			return true;
		}
		double dist = mob.distanceTo(foe);
		if (s.drawnAt < 0.0) {
			s.drawnAt = dist;
		}
		// held drawn till you come on, or come close, or it can hold no longer
		if (dist <= LOOSE_RANGE || dist <= s.drawnAt - APPROACH || now - s.drawn >= HOLD_TICKS) {
			loose(level, mob, foe, mob.getItemInHand(hand), crossbow, s.plan == Plan.KNEEL);
			mob.stopUsingItem();
			s.next = now + NOCK_TICKS;
			s.drawn = -1L;
		}
		return true;
	}

	/** The arrow goes: from the chest lying back, from the shoulder kneeling, aimed at the foe's middle with a little lift for the drop. */
	private static void loose(ServerLevel level, Mob mob, LivingEntity foe, ItemStack bow, boolean crossbow, boolean kneeling) {
		double up = kneeling ? mob.getBbHeight() * 0.6 : 0.45;
		Vec3 toward = foe.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		Vec3 from = mob.position().add(0.0, up, 0.0).add(toward.lengthSqr() > 1.0E-4 ? toward.normalize().scale(0.5) : Vec3.ZERO);
		Arrow arrow = new Arrow(level, mob, new ItemStack(Items.ARROW), bow.copy());
		arrow.setPos(from);
		Vec3 aim = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0).subtract(from);
		double flat = Math.sqrt(aim.x * aim.x + aim.z * aim.z);
		float speed = crossbow ? CROSSBOW_SPEED : BOW_SPEED;
		arrow.setBaseDamageFromMob(speed);
		arrow.shoot(aim.x, aim.y + flat * (crossbow ? 0.08 : 0.2), aim.z, speed, kneeling ? SPREAD_KNEEL : SPREAD_BACK);
		level.addFreshEntity(arrow);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), crossbow ? SoundEvents.CROSSBOW_SHOOT : SoundEvents.ARROW_SHOOT,
			SoundSource.HOSTILE, 1.0F, 1.0F / (mob.getRandom().nextFloat() * 0.4F + 0.8F));
	}

	// ---- everyone else: the ground options -------------------------------------------------------------------------------

	/**
	 * (2026-12-12) Andy's pick for NPC skill (Kingdoms' {@code FightSkill}): "A green fighter mostly crawls, and a master rolls
	 * away or strikes from the ground." A green one crawls off {@link #GREEN_CRAWL} of the time; the roll and the rising
	 * attacks are taken {@link #SKILLED} times as often at each step (the rest stays down and kicks). Without Kingdoms, as before.
	 */
	static final float GREEN_CRAWL = 0.6F;
	static final float[] SKILLED = {0.5F, 1.0F, 1.3F, 1.7F};

	private static Option choose(Mob mob) {
		float r = mob.getRandom().nextFloat();
		int skill = skill(mob);
		if (skill == 0 && r < GREEN_CRAWL) {
			return Option.CRAWL;
		}
		r = mob.getRandom().nextFloat();
		float skilled = skill < 0 ? 1.0F : SKILLED[Math.min(skill, SKILLED.length - 1)];
		if (!couldRise(mob)) {
			return r < Math.min(1.0F, BLEEDING_ROLL_SHARE * skilled) ? Option.ROLL : Option.STAY;
		}
		float[] shares = {GUARD_SHARE, ROLL_SHARE * skilled, LOW_SHARE * skilled, MID_SHARE * skilled, SPRING_SHARE * skilled};
		float sum = 0.0F;
		for (float share : shares) {
			sum += share;
		}
		if (sum > 1.0F) {
			r *= sum;
		}
		Option[] picks = {Option.GUARD, Option.ROLL, Option.LOW, Option.MID, Option.SPRING};
		for (int i = 0; i < shares.length; i++) {
			if (r < shares[i]) {
				return picks[i];
			}
			r -= shares[i];
		}
		return Option.STAY;
	}

	/** Kingdoms' fight skill step for {@code mob} (0 green to 3 master), or -1 without Kingdoms or for one it never judged. */
	private static int skill(Mob mob) {
		Object step = com.jaymospowers.compat.KingdomsCompat.call("FightSkill", "step", new Class<?>[] {net.minecraft.world.entity.Entity.class}, -1, mob);
		return step instanceof Integer i ? i : -1;
	}

	private static boolean brawler(ServerLevel level, Mob mob, LivingEntity foe, State s, long now) {
		if (!legsWhole(mob)) {
			return false;
		}
		if (s.option == Option.UNDECIDED) {
			s.option = choose(mob);
		}
		double dist = mob.distanceTo(foe);
		switch (s.option) {
			case GUARD -> {
				// up behind its guard: the safe one
				rise(level, mob, foe);
				ItemStack off = mob.getOffhandItem();
				if (off.has(DataComponents.BLOCKS_ATTACKS)) {
					mob.startUsingItem(InteractionHand.OFF_HAND);
					GUARDING.put(mob, now + GUARD_TICKS);
				}
				return true;
			}
			case LOW, MID, SPRING -> {
				if (dist > RISE_REACH) {
					// lying watching you, feet to you, till you come into reach
					turnTo(mob, foe);
					return true;
				}
				rise(level, mob, foe);
				if (s.option == Option.MID) {
					Bash.npcKick(level, mob, foe);
				} else {
					int windup = s.option == Option.LOW ? LOW_WINDUP : SPRING_WINDUP;
					RISING.put(mob, new Rising(foe, s.option, now + windup));
					AttackTells.tell(level, mob, s.option == Option.SPRING, windup);
				}
				return true;
			}
			case ROLL -> {
				return rollAside(level, mob, foe, s, now);
			}
			case CRAWL -> {
				// (a green one) it crawls off as one not fighting does
				return false;
			}
			default -> {
				return stayDown(level, mob, foe, s, now, dist);
			}
		}
	}

	/** Up off the floor, turned on {@code foe} (its own AI from here). */
	private static void rise(ServerLevel level, Mob mob, LivingEntity foe) {
		forget(mob);
		Downed.getUp(level, mob);
		if (!Downed.isDowned(mob)) {
			mob.setTarget(foe);
		}
	}

	/**
	 * A log roll aside, out from under {@code foe} (whichever side is clear), over the body menu's roll: then up, or, bleeding
	 * out, on the floor kicking from there.
	 */
	private static boolean rollAside(ServerLevel level, Mob mob, LivingEntity foe, State s, long now) {
		if (s.rollUntil < 0L) {
			Vec3 to = foe.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
			if (to.lengthSqr() < 1.0E-4) {
				to = new Vec3(0.0, 0.0, 1.0);
			}
			to = to.normalize();
			Vec3 side = new Vec3(-to.z, 0.0, to.x);
			if (mob.getRandom().nextBoolean()) {
				side = side.scale(-1.0);
			}
			if (!clear(level, mob, side)) {
				side = side.scale(-1.0);
				if (!clear(level, mob, side)) {
					s.option = Option.STAY;
					return true;
				}
			}
			// lying along the line to you, so the roll is about its length
			float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
			mob.setYRot(yaw);
			mob.setYHeadRot(yaw);
			mob.yBodyRot = yaw;
			rollOver(level, mob);
			s.rollWay = side;
			s.rollUntil = now + DownedLie.ROLL_TICKS;
		}
		if (now < s.rollUntil && s.rollWay != null) {
			double step = ROLL_DISTANCE / DownedLie.ROLL_TICKS;
			mob.setDeltaMovement(s.rollWay.x * step, mob.getDeltaMovement().y, s.rollWay.z * step);
			mob.needsSync = true;
			return true;
		}
		if (couldRise(mob)) {
			rise(level, mob, foe);
		} else {
			s.option = Option.STAY;
		}
		return true;
	}

	private static boolean clear(ServerLevel level, Mob mob, Vec3 side) {
		return level.noCollision(mob, mob.getBoundingBox().move(side.scale(ROLL_DISTANCE)))
			&& !level.noCollision(mob, mob.getBoundingBox().move(side.scale(ROLL_DISTANCE)).move(0.0, -0.5, 0.0));
	}

	/** Staying down: onto its back, feet to you, the toe kick at your legs when you're in reach. */
	private static boolean stayDown(ServerLevel level, Mob mob, LivingEntity foe, State s, long now, double dist) {
		if (!DownedLie.onBack(mob)) {
			rollOver(level, mob);
			return true;
		}
		if (rolling(mob, now)) {
			return true;
		}
		boolean square = turnTo(mob, foe);
		if (act(mob) == Act.KICK) {
			long at = actSince(mob) + KICK_WINDUP;
			if (!s.kicked && now >= at) {
				s.kicked = true;
				s.next = now + (toeKick(level, mob, foe) ? KICK_GAP : TOE_PUNISH + KICK_GAP);
			}
			if (now >= at + KICK_SHOWN) {
				set(mob, Act.NONE, now);
			}
			return true;
		}
		if (now >= s.next && square && dist <= KICK_REACH) {
			set(mob, Act.KICK, now);
			s.kicked = false;
			AttackTells.tell(level, mob, false, KICK_WINDUP);
		}
		return true;
	}

	/**
	 * The toe kick lands if the foe is still at its feet: a hurt, a shove away, maybe their legs taken out from under them.
	 * False if it was blocked (it lies open a while).
	 */
	private static boolean toeKick(ServerLevel level, Mob mob, LivingEntity foe) {
		if (mob.distanceTo(foe) > KICK_REACH + 0.4) {
			return true;
		}
		if (blocked(level, foe)) {
			return false;
		}
		if (!foe.hurtServer(level, mob.damageSources().mobAttack(mob), damage(mob, KICK_SHARE, KICK_FLOOR))) {
			return true;
		}
		shove(foe, mob, KICK_SHOVE, 0.1);
		Tripped.sweep(foe, SWEEP_TICKS);
		level.playSound(null, foe.getX(), foe.getY() + 0.3, foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.9F, 0.8F);
		return true;
	}

	/** The low and spring kicks of those that got up with them, and the guards lowered again. */
	private static void risen(MinecraftServer server) {
		if (!GUARDING.isEmpty()) {
			for (var entry : new ArrayList<>(GUARDING.entrySet())) {
				Mob mob = entry.getKey();
				if (!mob.isAlive() || mob.level().getGameTime() >= entry.getValue()) {
					GUARDING.remove(mob);
					if (mob.isUsingItem() && mob.getUsedItemHand() == InteractionHand.OFF_HAND) {
						mob.stopUsingItem();
					}
				}
			}
		}
		if (RISING.isEmpty()) {
			return;
		}
		for (var entry : new ArrayList<>(RISING.entrySet())) {
			Mob mob = entry.getKey();
			Rising r = entry.getValue();
			if (!mob.isAlive() || mob.isRemoved() || Downed.isDowned(mob) || !(mob.level() instanceof ServerLevel level)) {
				RISING.remove(mob);
				continue;
			}
			if (level.getGameTime() < r.at()) {
				continue;
			}
			RISING.remove(mob);
			risingKick(level, mob, r.foe(), r.kind() == Option.SPRING);
		}
	}

	/** The low kick (at the shins: it can sweep you) or the spring kick (it throws you back; blocked, it's left wide open). */
	private static void risingKick(ServerLevel level, Mob mob, LivingEntity foe, boolean spring) {
		turnTo(mob, foe, 180.0F);
		Bash.pose(mob, Bash.KICK);
		if (!foe.isAlive() || foe.level() != level || mob.distanceTo(foe) > RISE_REACH + 0.5) {
			return;
		}
		if (blocked(level, foe)) {
			if (spring) {
				DarktideStatus.stun(mob, SPRING_PUNISH);
			}
			return;
		}
		float hurt = spring ? damage(mob, SPRING_SHARE_DAMAGE, SPRING_FLOOR) : damage(mob, LOW_SHARE_DAMAGE, KICK_FLOOR);
		if (!foe.hurtServer(level, mob.damageSources().mobAttack(mob), hurt)) {
			return;
		}
		if (spring) {
			shove(foe, mob, SPRING_SHOVE, SPRING_LIFT);
		} else {
			Tripped.sweep(foe, SWEEP_TICKS);
		}
		level.playSound(null, foe.getX(), foe.getY() + 0.5, foe.getZ(), spring ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_KNOCKBACK,
			SoundSource.HOSTILE, 1.0F, spring ? 0.8F : 1.0F);
	}

	/** Whether {@code foe}'s raised guard takes the kick (a shield clangs). */
	private static boolean blocked(ServerLevel level, LivingEntity foe) {
		if (!foe.isBlocking()) {
			return false;
		}
		level.playSound(null, foe.getX(), foe.getY() + 0.5, foe.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 0.9F);
		return true;
	}

	private static float damage(Mob mob, float share, float floor) {
		double base = mob.getAttribute(Attributes.ATTACK_DAMAGE) != null ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 2.0;
		return Math.max(floor, (float) base * share);
	}

	private static void shove(LivingEntity foe, Mob from, double shove, double lift) {
		Vec3 away = foe.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() > 1.0E-4) {
			away = away.normalize().scale(shove);
			foe.push(away.x, lift, away.z);
			foe.needsSync = true;
		}
	}

	// ---- shared ----------------------------------------------------------------------------------------------------------

	private static void set(Mob mob, Act act, long now) {
		if (act == Act.NONE) {
			mob.removeAttached(ACT);
		} else {
			mob.setAttached(ACT, now << 2 | act.ordinal());
		}
	}

	/** Rolled over just now (the body menu's roll, drawn for {@link DownedLie#ROLL_TICKS}). */
	private static boolean rolling(Mob mob, long now) {
		Long rolled = mob.getAttached(DownedLie.ROLLED);
		return rolled != null && now - (rolled >> 1) < DownedLie.ROLL_TICKS;
	}

	private static void rollOver(ServerLevel level, Mob mob) {
		long now = level.getGameTime();
		if (rolling(mob, now)) {
			return;
		}
		set(mob, Act.NONE, now);
		mob.setAttached(DownedLie.ROLLED, now << 1 | (DownedLie.rolled(mob) ? 0L : 1L));
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.6F, 0.7F);
	}

	/**
	 * Turns it toward {@code foe} a little (on its back that brings its feet round to them: {@code DownedPose} lays a body
	 * on its back with its feet the way it faces). True once it's square to them.
	 */
	private static boolean turnTo(Mob mob, LivingEntity foe) {
		return turnTo(mob, foe, TURN);
	}

	private static boolean turnTo(Mob mob, LivingEntity foe, float most) {
		double dx = foe.getX() - mob.getX(), dz = foe.getZ() - mob.getZ();
		float want = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		float off = Mth.wrapDegrees(want - mob.yBodyRot);
		float yaw = mob.yBodyRot + Mth.clamp(off, -most, most);
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		mob.yBodyRotO = yaw;
		return Math.abs(off) <= SQUARE;
	}
}
