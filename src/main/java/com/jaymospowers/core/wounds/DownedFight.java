package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.fight.FightModules;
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
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Fighting from the floor. Andy's picks (2026-12-27): only trained fighters still try something once they're down
 * (soldiers, rangers, leaders); everyone else crawls away or lies still. And of what they try: "npcs should now only get
 * the knockback kick, on the same cooldown. and visible." So a trained one with a foe close by rolls onto its back,
 * turns its feet to them, and when they stand over it draws its knee up ({@link #KICK_WINDUP}) and kicks them back a
 * step: the player's own kick ({@link DownKick}), no damage, the same recharge.
 * <p>
 * What it's doing is synced ({@link #ACT}) and drawn by {@code DownedPose}; a downed player's kick is marked the same way
 * and drawn by {@code CrawlPose}.
 * <p>
 * Costs one look round for a foe a tick for each trained one that lies awake, as crawling away does; nothing for the rest.
 */
public final class DownedFight {
	/** How near a foe makes it roll over and turn its feet to them, and how far off it gives up (blocks). */
	static final double NOTICE = 4.0, LOSE = 6.0;
	/** The knee drawn up this long before the foot goes out, and the kick still drawn this long after it lands (ticks). */
	public static final int KICK_WINDUP = 8, KICK_SHOWN = 8;
	/** A green ranger (not {@link #veteran}) keeps its bow going down this often; the rest let it fall. */
	static final float GREEN_KEEP = 0.5F;
	/** How fast it turns its feet to you (degrees a tick); a kick waits until it's within this of square. */
	static final float TURN = 14.0F, SQUARE = 20.0F;

	/** What a downed body is doing, for {@code DownedPose} and {@code CrawlPose}. */
	public enum Act {
		NONE, KICK;

		static final Act[] ALL = values();
	}

	/** On a downed body: when its act started (game time), shifted up a bit, and its {@link Act}. Synced; not saved. */
	public static final AttachmentType<Long> ACT = AttachmentRegistry.create(JaymosPowers.id("downed_fight"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	/** One downed mob's fight: whether the kick under way has landed, and when it may kick again. Not saved. */
	private static final class State {
		boolean kicked;
		long next;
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
		return a == null ? null : Act.ALL[(int) (a & 1L)];
	}

	/** When {@code entity}'s act began (game time). */
	public static long actSince(Entity entity) {
		Long a = entity.getAttached(ACT);
		return a == null ? 0L : a >> 1;
	}

	static void set(LivingEntity body, Act act, long now) {
		if (act == Act.NONE) {
			body.removeAttached(ACT);
		} else {
			body.setAttached(ACT, now << 1 | act.ordinal());
		}
	}

	/**
	 * Going down, whether ranger {@code entity} keeps hold of its bow (Andy, 2026-12-06: "some less experienced bow users
	 * still drop their weapons too"): a seasoned one always ({@link #veteran}), a green one {@link #GREEN_KEEP} of the time.
	 * False for anyone without a bow.
	 */
	public static boolean keepsBow(LivingEntity entity) {
		return ranger(entity) && (entity instanceof Mob mob && veteran(mob) || entity.getRandom().nextFloat() < GREEN_KEEP);
	}

	/** Whether {@code entity} is a ranger: a bow or crossbow in a hand. */
	public static boolean ranger(LivingEntity entity) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = entity.getItemInHand(hand);
			if (held.getItem() instanceof BowItem || held.getItem() instanceof CrossbowItem) {
				return true;
			}
		}
		return false;
	}

	/** Up again, dead, or out of it: the fight is forgotten. */
	static void forget(LivingEntity entity) {
		STATES.remove(entity);
		entity.removeAttached(ACT);
	}

	/**
	 * A downed mob's turn at fighting from the floor (from {@link Downed#step}, after it's checked it's free to move):
	 * true if it's fighting, so it doesn't crawl this tick.
	 */
	static boolean tick(ServerLevel level, Mob mob, @Nullable Entity felledBy) {
		if (!FightModules.DOWN_KICK || !able(mob) || !trained(mob)) {
			return false;
		}
		LivingEntity foe = DownedCrawl.threat(level, mob, felledBy);
		State s = STATES.get(mob);
		double notice = s == null ? NOTICE : LOSE;
		long now = level.getGameTime();
		if (foe == null || mob.isAlliedTo(foe) || mob.distanceToSqr(foe) > notice * notice || !mob.hasLineOfSight(foe)) {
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
		if (now >= s.next && square && DownKick.inReach(mob, foe)) {
			set(mob, Act.KICK, now);
			s.kicked = false;
			s.next = now + DownKick.COOLDOWN;
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.HOSTILE, 0.8F, 0.6F);
		}
		return true;
	}

	/** Free to fight from the floor: a person, awake, legs whole, not a zombie, not sat against a wall, not in water. */
	private static boolean able(Mob mob) {
		return BodyPlan.of(mob) == BodyPlan.HUMANOID && !Downed.passedOut(mob) && !DownedCrawl.brainless(mob) && !Malfunction.is(mob)
			&& legsWhole(mob) && !mob.hasAttached(DownedLie.PROPPED) && !mob.isInWater() && !Dismember.halved(mob) && DownedLie.wall(mob) == null;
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
		int skill = KingdomsCompat.call("FightSkill", "step", new Class<?>[] {Entity.class}, -1, mob) instanceof Integer i ? i : -1;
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
