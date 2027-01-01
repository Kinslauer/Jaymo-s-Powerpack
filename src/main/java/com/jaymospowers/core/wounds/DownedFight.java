package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.power.chrono.future.FutureGuns;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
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
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fighting from the floor. Andy's picks (2026-12-27): only trained fighters still try something once they're down
 * (soldiers, rangers, leaders); everyone else crawls away or lies still. And of what they try: "npcs should now only get
 * the knockback kick, on the same cooldown. and visible." So a trained one with a foe close by rolls onto its back,
 * turns its feet to them, and when they stand over it draws its knee up ({@link #KICK_WINDUP}) and kicks them back a
 * step: the player's own kick ({@link DownKick}), no damage, the same recharge.
 * <p>
 * Then, the same day: "downed marksmen or ranged guards should ready their rifle bow or crossbow and fire still, after
 * anywhere from 3 to 8s spent aiming." So a shooter ({@link #ranger}: a bow, a crossbow or a gun still in hand, both arms
 * whole) with a foe in sight inside {@link #SHOT_RANGE} rolls onto its back, brings the weapon up past its feet
 * ({@link Act#AIM}) and shoots once it has aimed {@link #AIM_LEAST} to {@link #AIM_MOST} ticks, over again as long as it
 * has something to shoot. Losing sight of them, or kicking, spoils the aim. A bow is drawn as it aims; a gun glints red
 * just before, as any does. Kingdoms' guns are its own to fire ({@code DownedGuns}), the future's are {@link FutureGuns}'.
 * <p>
 * What it's doing is synced ({@link #ACT}) and drawn by {@code DownedPose}; a downed player's kick is marked the same way
 * and drawn by {@code CrawlPose}.
 * <p>
 * Costs one look round for a foe a tick for each trained one that lies awake, as crawling away does, and for a shooter
 * one line of sight; nothing for the rest.
 */
public final class DownedFight {
	/** How near a foe makes it roll over and turn its feet to them, and how far off it gives up (blocks). */
	static final double NOTICE = 4.0, LOSE = 6.0;
	/** The knee drawn up this long before the foot goes out, and the kick still drawn this long after it lands (ticks). */
	public static final int KICK_WINDUP = 8, KICK_SHOWN = 8;
	/** How far off a shooter notices a foe (blocks), and how long it aims before each shot (ticks: 3 to 8 seconds). */
	static final double SHOT_RANGE = 22.0;
	static final int AIM_LEAST = 60, AIM_MOST = 160;
	/** A gun's red glint comes in the last of its aim: this much is kept back for it (ticks). */
	static final int GLINT = 15;
	/** Nocking or loading again before the next aim (ticks); a gun's own reload is longer. */
	static final int NOCK_TICKS = 20, LOAD_TICKS = 25;
	/** Arrow speed (bow, crossbow) and spread lying back (vanilla's skeleton: 1.6 and 14 - 4 x difficulty). */
	static final float BOW_SPEED = 1.6F, CROSSBOW_SPEED = 2.4F, SPREAD = 7.0F;
	/** How high a shot from the floor leaves (blocks). */
	static final double MUZZLE = 0.45;
	/** A green ranger (not {@link #veteran}) keeps its bow going down this often; the rest let it fall. */
	static final float GREEN_KEEP = 0.5F;
	/** How fast it turns its feet to you (degrees a tick); a kick waits until it's within this of square. */
	static final float TURN = 14.0F, SQUARE = 20.0F;

	/** What a downed body is doing, for {@code DownedPose} and {@code CrawlPose}. */
	public enum Act {
		NONE, KICK, AIM;

		static final Act[] ALL = values();
	}

	/** On a downed body: when its act started (game time), shifted up two bits, and its {@link Act}. Synced; not saved. */
	public static final AttachmentType<Long> ACT = AttachmentRegistry.create(JaymosPowers.id("downed_fight"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	/**
	 * One downed mob's fight: whether the kick under way has landed, and when it may kick again; when its aim comes good
	 * (game time, 0 not aiming), when it may aim again, the rounds of a burst still to go, and whether it has run dry. Not saved.
	 */
	private static final class State {
		boolean kicked, dry;
		long next, good, ready, seen;
		int burst;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private DownedFight() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STATES.clear());
	}

	/** The act {@code entity} is in, or null (client and server). */
	public static @Nullable Act act(Entity entity) {
		Long a = entity.getAttached(ACT);
		return a == null ? null : Act.ALL[(int) (a & 3L)];
	}

	/** When {@code entity}'s act began (game time). */
	public static long actSince(Entity entity) {
		Long a = entity.getAttached(ACT);
		return a == null ? 0L : a >> 2;
	}

	static void set(LivingEntity body, Act act, long now) {
		if (act == Act.NONE) {
			body.removeAttached(ACT);
		} else {
			body.setAttached(ACT, now << 2 | act.ordinal());
		}
	}

	/**
	 * Going down, whether ranger {@code entity} keeps hold of its bow or gun (Andy, 2026-12-06: "some less experienced bow users
	 * still drop their weapons too"): a seasoned one always ({@link #veteran}), a green one {@link #GREEN_KEEP} of the time.
	 * False for anyone without one.
	 */
	public static boolean keepsBow(LivingEntity entity) {
		return ranger(entity) && (entity instanceof Mob mob && veteran(mob) || entity.getRandom().nextFloat() < GREEN_KEEP);
	}

	/** Whether {@code entity} is a ranger: a bow, a crossbow or a gun in a hand. */
	public static boolean ranger(LivingEntity entity) {
		return bowHand(entity) != null || entity instanceof Mob mob && gun(mob);
	}

	private static boolean gun(Mob mob) {
		return !mob.getMainHandItem().isEmpty() && (FutureGuns.armed(mob) || kingdomsGun(mob));
	}

	private static boolean kingdomsGun(Mob mob) {
		return Boolean.TRUE.equals(KingdomsCompat.call("DownedGuns", "holds", new Class<?>[] {Mob.class}, false, mob));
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
		if (act(entity) == Act.AIM) {
			entity.stopUsingItem();
		}
		STATES.remove(entity);
		entity.removeAttached(ACT);
	}

	/**
	 * A downed mob's turn at fighting from the floor (from {@link Downed#step}, after it's checked it's free to move):
	 * true if it's fighting, so it doesn't crawl this tick.
	 */
	static boolean tick(ServerLevel level, Mob mob, @Nullable Entity felledBy) {
		State s = STATES.get(mob);
		long now = level.getGameTime();
		if (!FightModules.DOWN_KICK || !able(mob) || !trained(mob)) {
			lower(mob, s, now);
			return false;
		}
		boolean shoots = (s == null || !s.dry) && armsWhole(mob) && ranger(mob);
		if (!shoots && !legsWhole(mob)) {
			// (nothing to shoot, and no leg to kick with: it crawls off)
			lower(mob, s, now);
			return false;
		}
		LivingEntity foe = DownedCrawl.threat(level, mob, felledBy, shoots ? SHOT_RANGE : DownedCrawl.THREAT_RANGE);
		double notice = shoots ? SHOT_RANGE : s == null ? NOTICE : LOSE;
		if (foe == null || mob.isAlliedTo(foe) || mob.distanceToSqr(foe) > notice * notice || !(shoots ? sees(level, mob, foe) : mob.hasLineOfSight(foe))) {
			lower(mob, s, now);
			if (act(mob) == Act.KICK && now - actSince(mob) >= KICK_WINDUP + KICK_SHOWN) {
				set(mob, Act.NONE, now);
			}
			return false;
		}
		if (s == null) {
			s = new State();
			STATES.put(mob, s);
		}
		mob.getNavigation().stop();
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
				if (DownKick.inReach(mob, foe)) {
					DownKick.land(level, mob, foe);
				}
			}
			if (now >= at + KICK_SHOWN) {
				set(mob, Act.NONE, now);
			}
			return true;
		}
		if (now >= s.next && square && legsWhole(mob) && DownKick.inReach(mob, foe)) {
			lower(mob, s, now);
			set(mob, Act.KICK, now);
			s.kicked = false;
			s.next = now + DownKick.COOLDOWN;
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.HOSTILE, 0.8F, 0.6F);
			return true;
		}
		if (shoots) {
			shoot(level, mob, foe, s, now, square);
		} else {
			lower(mob, s, now);
		}
		return true;
	}

	/** Its aim spoiled: the weapon lowered. */
	private static void lower(Mob mob, @Nullable State s, long now) {
		if (s != null) {
			s.good = 0L;
			s.burst = 0;
		}
		if (act(mob) == Act.AIM) {
			set(mob, Act.NONE, now);
			mob.stopUsingItem();
		}
	}

	/** A shooter on its back with a foe in sight: the aim begun, held, and the shot when it comes good. */
	private static void shoot(ServerLevel level, Mob mob, LivingEntity foe, State s, long now, boolean square) {
		if (now - s.seen > 5L) {
			// (carried, under a finisher, or out of sight since: it aims afresh)
			lower(mob, s, now);
		}
		s.seen = now;
		InteractionHand bow = gun(mob) ? null : bowHand(mob);
		if (s.good == 0L) {
			if (now < s.ready || !square) {
				return;
			}
			s.good = now + AIM_LEAST + mob.getRandom().nextInt(AIM_MOST - AIM_LEAST + 1 - (bow == null ? GLINT : 0));
			s.burst = bow == null ? FutureGuns.burst(mob) : 0;
			set(mob, Act.AIM, now);
			if (bow != null) {
				mob.startUsingItem(bow);
			} else {
				level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.HOSTILE, 0.8F, 1.3F);
			}
			return;
		}
		if (now < s.good || !square) {
			return;
		}
		int wait;
		if (bow != null) {
			wait = loose(level, mob, foe, mob.getItemInHand(bow));
		} else {
			// (their guns fire from the eye: lowered to the floor for the shot)
			double y = mob.getY();
			mob.setPosRaw(mob.getX(), y - Math.max(0.0, mob.getEyeHeight() - MUZZLE), mob.getZ());
			try {
				wait = FutureGuns.armed(mob) ? round(level, mob, foe, s, now)
					: KingdomsCompat.call("DownedGuns", "fire", new Class<?>[] {ServerLevel.class, Mob.class, LivingEntity.class}, -1, level, mob, foe)
						instanceof Integer ticks ? ticks : -1;
			} finally {
				mob.setPosRaw(mob.getX(), y, mob.getZ());
			}
		}
		if (wait == 0) {
			return;
		}
		s.dry = wait < 0;
		s.ready = now + wait;
		lower(mob, s, now);
	}

	/** A round of a modern gun's burst, the next a few ticks on: 0 while there are more to go. */
	private static int round(ServerLevel level, Mob mob, LivingEntity foe, State s, long now) {
		if (blocked(level, mob, foe)) {
			return 0;
		}
		int next = FutureGuns.downedRound(level, mob, foe);
		if (next > 0 && --s.burst > 0) {
			s.good = now + next;
			return 0;
		}
		return next > 0 ? next + LOAD_TICKS : next;
	}

	/** An arrow from the chest past its feet, aimed at the foe's middle with a little lift for the drop. Ticks to nock the next. */
	private static int loose(ServerLevel level, Mob mob, LivingEntity foe, ItemStack bow) {
		if (blocked(level, mob, foe)) {
			return 0;
		}
		if (Boolean.FALSE.equals(KingdomsCompat.call("DownedGuns", "arrow", new Class<?>[] {Mob.class}, true, mob))) {
			return -1;
		}
		boolean crossbow = bow.getItem() instanceof CrossbowItem;
		Vec3 toward = foe.position().subtract(mob.position()).horizontal();
		Vec3 from = mob.position().add(0.0, MUZZLE, 0.0).add(toward.lengthSqr() > 1.0E-4 ? toward.normalize().scale(0.5) : Vec3.ZERO);
		Arrow arrow = new Arrow(level, mob, new ItemStack(Items.ARROW), bow.copy());
		arrow.setPos(from);
		Vec3 aim = foe.position().add(0.0, foe.getBbHeight() * 0.5, 0.0).subtract(from);
		double flat = Math.sqrt(aim.x * aim.x + aim.z * aim.z);
		float speed = crossbow ? CROSSBOW_SPEED : BOW_SPEED;
		arrow.setBaseDamageFromMob(speed);
		arrow.shoot(aim.x, aim.y + flat * (crossbow ? 0.08 : 0.2), aim.z, speed, SPREAD);
		level.addFreshEntity(arrow);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), crossbow ? SoundEvents.CROSSBOW_SHOOT : SoundEvents.ARROW_SHOOT,
			SoundSource.HOSTILE, 1.0F, 1.0F / (mob.getRandom().nextFloat() * 0.4F + 0.8F));
		return crossbow ? LOAD_TICKS : NOCK_TICKS;
	}

	/** Whether one of its own is in the way (Kingdoms' word). */
	private static boolean blocked(ServerLevel level, Mob mob, LivingEntity foe) {
		return Boolean.TRUE.equals(KingdomsCompat.call("DownedGuns", "blocked", new Class<?>[] {ServerLevel.class, Mob.class, LivingEntity.class}, false,
			level, mob, foe));
	}

	/** Whether nothing stands between {@code foe} and a weapon held this near the floor. */
	private static boolean sees(ServerLevel level, Mob mob, LivingEntity foe) {
		return level.clip(new ClipContext(mob.position().add(0.0, MUZZLE, 0.0), foe.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS;
	}

	/** Free to fight from the floor: a person, awake, with legs to kick or arms to shoot, not a zombie, not sat against a wall, not in water. */
	private static boolean able(Mob mob) {
		return BodyPlan.of(mob) == BodyPlan.HUMANOID && !Downed.passedOut(mob) && !DownedCrawl.brainless(mob) && !Malfunction.is(mob)
			&& (legsWhole(mob) || armsWhole(mob)) && !mob.hasAttached(DownedLie.PROPPED) && !mob.isInWater() && !Dismember.halved(mob) && DownedLie.wall(mob) == null;
	}

	private static boolean armsWhole(Mob mob) {
		return ((Dismember.missing(mob) | Wounds.brokenLimbs(mob)) & Dismember.ARMS) == 0;
	}

	private static boolean legsWhole(Mob mob) {
		return ((Dismember.missing(mob) | Wounds.brokenLimbs(mob)) & Dismember.LEGS) == 0;
	}

	/**
	 * Whether {@code mob} has been taught to fight: a soldier or a leader by Kingdoms' own judging of them ({@code FightSkill},
	 * trained and up), an illager, a ranger, or (without Kingdoms' word on them) one armed and armoured.
	 */
	static boolean trained(Mob mob) {
		if (mob instanceof Raider || ranger(mob)) {
			return true;
		}
		int skill = KingdomsCompat.call("fight.tactics.FightSkill", "step", new Class<?>[] {Entity.class}, -1, mob) instanceof Integer i ? i : -1;
		return skill < 0 ? veteran(mob) : skill >= 1;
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
		float want = (float) (Mth.atan2(foe.getZ() - mob.getZ(), foe.getX() - mob.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		float off = Mth.wrapDegrees(want - mob.yBodyRot);
		float yaw = mob.yBodyRot + Mth.clamp(off, -TURN, TURN);
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		mob.yBodyRotO = yaw;
		return Math.abs(off) <= SQUARE;
	}

	/** A seasoned fighter: armed, and armoured or hardy. */
	static boolean veteran(Mob mob) {
		return !mob.getMainHandItem().isEmpty() && (mob.getArmorValue() >= 8
			|| mob.getAttributes().hasAttribute(Attributes.MAX_HEALTH) && mob.getMaxHealth() >= 30.0F);
	}
}
