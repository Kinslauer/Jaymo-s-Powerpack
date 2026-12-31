package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Rulers;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-17), sparring a realm's archer who fought him with the bow in hand: "an archer should switch to a secondary
 * weapon if fighting close like this, only one or two bow swipes for distance. as it's primary effective range is medium
 * to far."
 * <p>
 * {@link WeaponSense} already draws a shooter's blade when a foe rushes it, but only on its own step, with a foe it has
 * targeted: a training partner's spar has none, and a fighter whose step another plan takes over never got there, so they
 * clubbed with the bow. This is the rule at the blow itself ({@link MobCombat#plainBlow}, {@link MobCombat#attackTick}),
 * whoever throws it and whatever started the fight:
 * <ul>
 * <li>A person ({@link #person}) with a bow or crossbow in hand (a gun keeps its own rule) swipes with it {@link #FEWEST} to
 * {@link #MOST} times in a close fight, each swipe that lands shoving the foe back ({@link #SHOVE}) to make room.</li>
 * <li>Then its sidearm comes out ({@link WeaponSense#drawBlade}): the best blade it carries, else the belt's; one never given a
 * sidearm (and not a player's recruit) is given its kit's now ({@link Sidearms#issue}). The blow waits for the draw.</li>
 * <li>A close fight is over once it has thrown no blow up close for {@link #CLOSE_TICKS}: the bow goes back to hand when it
 * has no foe ({@link WeaponSense#putBack}); with a foe, {@link WeaponSense} decides as ever.</li>
 * </ul>
 * Andy's bow picks (2026-12-18, Spirit of Fight's bow, its clips GPL in licenses/spirit-of-fight):
 * <ul>
 * <li>n1: a bow's swipes are their limb jab, then their spinning kick ({@link #swipeClip}), drawn at no quicker than their
 * own pace ({@link #SWIPE_LEAST}).</li>
 * <li>n2: a veteran or master archer, its swipes spent, sometimes ({@link #ROOM_CHANCE}) shoots its way out instead of
 * drawing: mostly the backflip shot, else a cartwheel, a slide past, a turning or an aimed shot ({@link #ROOM_MOVES}),
 * an arrow loosed at the top of it ({@link #makeRoom}); once a close fight.</li>
 * <li>h1: those are the moves a player learns for a bow's string (Powers' {@code BowSet.LEARNT}): each is told to Powers'
 * Learning as it starts and as its arrow flies, so those watching count it, and dodging it counts as stopping it.</li>
 * </ul>
 */
public final class CloseBows {
	/** Bow swipes in one close fight before the sidearm comes out: one or two, rolled for each fight. */
	static final int FEWEST = 1, MOST = 2;
	/** How hard a bow swipe that lands shoves its foe back (on top of the blow's own knockback). */
	static final double SHOVE = 0.7;
	/** No blow thrown up close for this long (ticks), the close fight is over. */
	static final int CLOSE_TICKS = 100;
	/** How often (ticks) finished close fights are looked for. */
	static final int LOOK_EVERY = 10;

	private static final String NS = JaymosKingdoms.MOD_ID + ":sof_bow_";
	/** (n1) The bow's swipes in turn: the limb jab, then the spinning kick. */
	static final String[] SWIPES = {NS + "jab", NS + "kick"};
	/** Where each swipe lands (share of its clip) and the fewest ticks it's drawn over (their own length). */
	static final double[] SWIPE_UPSWING = {0.17, 0.21};
	static final int[] SWIPE_LEAST = {24, 28};
	/** (n2) How likely a veteran or master is to shoot its way out once its swipes are spent. */
	static final float ROOM_CHANCE = 0.4F;
	/**
	 * (n2) The moves it shoots its way out with, their weights, where the arrow looses (ticks into their clip) and how long the
	 * clip is (ticks), and how it moves: away from its foe and up, and to the side.
	 */
	record RoomMove(String clip, int weight, float hit, float length, double away, double up, double side) {
	}

	static final List<RoomMove> ROOM_MOVES = List.of(
		new RoomMove(NS + "backflip_shot", 40, 17.5F, 32.5F, 0.55, 0.42, 0.0),
		new RoomMove(NS + "cartwheel_shot", 20, 21.67F, 40.0F, 0.15, 0.1, 0.55),
		new RoomMove(NS + "slide_shot", 15, 18.33F, 33.33F, -0.2, 0.0, 0.6),
		new RoomMove(NS + "turn_shot", 15, 34.17F, 52.5F, 0.35, 0.0, 0.0),
		new RoomMove(NS + "aimed_shot", 10, 15.83F, 28.33F, 0.35, 0.15, 0.0));
	/** How fast (blocks a tick) and how wide (degrees) the arrow it looses flies. */
	static final float ROOM_ARROW_SPEED = 1.6F, ROOM_ARROW_SPREAD = 4.0F;

	private static final class Close {
		int swipes, allowed;
		long last;
		/** Whether it has shot its way out this close fight, and until when the move plays (its blows wait). */
		boolean madeRoom;
		long busyUntil;
	}

	/** An arrow still to loose from a move making room: at whom, when, and the move's clip. */
	private record Shot(LivingEntity target, long at, String clip) {
	}

	private static final Map<Mob, Close> CLOSE = new WeakHashMap<>();
	private static final Map<Mob, Shot> SHOTS = new WeakHashMap<>();

	private CloseBows() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CloseBows::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			CLOSE.clear();
			SHOTS.clear();
		});
	}

	/** A bow or a crossbow that is no gun (a musket is a crossbow in the code). */
	static boolean bow(ItemStack stack) {
		return stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem && !Sidearms.gun(stack);
	}

	/** One of the people: our folk, MCA's villagers, a pillager (which has its belt axe, {@link Sidearms}). */
	static boolean person(Mob mob) {
		return mob instanceof Folk || mob instanceof Villager || mob instanceof Pillager;
	}

	/**
	 * Called as {@code mob} is about to start a blow at {@code target} in reach: true if it draws its sidearm instead (the
	 * blow waits), false to swing (a bow swipe it has left, or nothing else to fight with).
	 */
	static boolean drawsInstead(ServerLevel level, Mob mob, LivingEntity target, long now) {
		if (!person(mob) || !bow(mob.getMainHandItem())) {
			return false;
		}
		Close close = CLOSE.computeIfAbsent(mob, m -> new Close());
		if (now - close.last > CLOSE_TICKS) {
			close.swipes = 0;
			close.allowed = FEWEST + mob.getRandom().nextInt(MOST - FEWEST + 1);
			close.madeRoom = false;
		}
		close.last = now;
		if (now < close.busyUntil) {
			// (making room: the move plays out first)
			return true;
		}
		if (close.swipes < close.allowed) {
			close.swipes++;
			return false;
		}
		// (n2) a veteran or master may shoot its way out instead, once a close fight, with an arrow to loose
		if (!close.madeRoom && mob.getMainHandItem().getItem() instanceof BowItem && FightSkill.atLeast(mob, FightSkill.VETERAN)
			&& MobAmmo.has(mob, MobAmmo.Kind.ARROWS) && mob.getRandom().nextFloat() < ROOM_CHANCE) {
			close.madeRoom = true;
			close.busyUntil = now + makeRoom(level, mob, target, now);
			return true;
		}
		return WeaponSense.drawBlade(level, mob, now);
	}

	/**
	 * (n1) The clip of the bow swipe {@code mob} is starting (after {@link #drawsInstead} let it swing): the jab for the
	 * first, the kick for the second; null if it isn't swiping with a bow (a crossbow keeps the plain cut).
	 */
	static @Nullable String swipeClip(Mob mob) {
		Close close = CLOSE.get(mob);
		if (close == null || close.swipes <= 0 || !person(mob) || !(mob.getMainHandItem().getItem() instanceof BowItem)) {
			return null;
		}
		return SWIPES[Math.min(close.swipes, SWIPES.length) - 1];
	}

	/** Where {@code clip} (one of {@link #SWIPES}) lands, as a share of it. */
	static double swipeUpswing(String clip) {
		return clip.equals(SWIPES[1]) ? SWIPE_UPSWING[1] : SWIPE_UPSWING[0];
	}

	/** The fewest ticks {@code clip} (one of {@link #SWIPES}) is drawn over. */
	static int swipeLeast(String clip) {
		return clip.equals(SWIPES[1]) ? SWIPE_LEAST[1] : SWIPE_LEAST[0];
	}

	/**
	 * (n2) Starts one of {@link #ROOM_MOVES} for {@code mob} against {@code target}: the clip for those watching, the leap,
	 * and its arrow due at the move's shot. Its length (ticks).
	 */
	static int makeRoom(ServerLevel level, Mob mob, LivingEntity target, long now) {
		int total = 0;
		for (RoomMove move : ROOM_MOVES) {
			total += move.weight();
		}
		int roll = mob.getRandom().nextInt(total);
		RoomMove move = ROOM_MOVES.get(0);
		for (RoomMove each : ROOM_MOVES) {
			roll -= each.weight();
			if (roll < 0) {
				move = each;
				break;
			}
		}
		int length = Math.max(1, Math.round(move.length()));
		int hit = Math.max(1, Math.round(move.hit()));
		float upswing = move.hit() / move.length();
		MobCombat.MobSwing packet = new MobCombat.MobSwing(mob.getId(), move.clip(), length, upswing);
		for (ServerPlayer player : PlayerLookup.tracking(mob)) {
			if (ServerPlayNetworking.canSend(player, MobCombat.MobSwing.TYPE)) {
				ServerPlayNetworking.send(player, packet);
			}
		}
		Vec3 away = mob.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 1.0E-4) {
			away = Vec3.directionFromRotation(0.0F, mob.getYRot() + 180.0F);
		}
		away = away.normalize();
		Vec3 side = new Vec3(-away.z, 0.0, away.x).scale(mob.getRandom().nextBoolean() ? 1.0 : -1.0);
		mob.setDeltaMovement(mob.getDeltaMovement().add(away.scale(move.away())).add(side.scale(move.side())).add(0.0, move.up(), 0.0));
		mob.needsSync = true;
		mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
		mob.setAggressive(true);
		SHOTS.put(mob, new Shot(target, now + hit, move.clip()));
		// (h1) told to Powers' Learning as it starts: a dodge of its arrow counts as stopping it
		PowersCompat.learnThrown(mob, "swing:" + move.clip(), hit);
		return length;
	}

	/** The arrow of a move making room, loosed at {@code shot}'s target as the bow's full draw. */
	private static void loose(ServerLevel level, Mob mob, Shot shot) {
		LivingEntity foe = shot.target();
		if (!mob.isAlive() || !foe.isAlive() || foe.level() != level || !(mob.getMainHandItem().getItem() instanceof BowItem)
			|| Downed.isDowned(mob) || !MobAmmo.spend(mob, MobAmmo.Kind.ARROWS)) {
			return;
		}
		AbstractArrow arrow = ProjectileUtil.getMobArrow(mob, new ItemStack(Items.ARROW), 1.0F, mob.getMainHandItem());
		double dx = foe.getX() - mob.getX(), dz = foe.getZ() - mob.getZ();
		double dy = foe.getY(0.3333) - arrow.getY();
		arrow.shoot(dx, dy + Math.sqrt(dx * dx + dz * dz) * 0.2, dz, ROOM_ARROW_SPEED, ROOM_ARROW_SPREAD);
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		level.addFreshEntity(arrow);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.HOSTILE, 1.0F,
			1.0F / (mob.getRandom().nextFloat() * 0.4F + 0.8F));
		// (h1) those who see it loose count it toward the move, as they would a blow landing
		PowersCompat.learnLanded(mob, null, "swing:" + shot.clip());
	}

	/** {@code mob}'s blow landed on {@code target}: a bow swipe shoves it back, for room to shoot. */
	static void landed(ServerLevel level, Mob mob, LivingEntity target) {
		if (!person(mob) || !bow(mob.getMainHandItem()) || !target.isAlive()) {
			return;
		}
		target.knockback(SHOVE, mob.getX() - target.getX(), mob.getZ() - target.getZ(), level.damageSources().mobAttack(mob), 0.0F);
		target.needsSync = true;
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 0.8F, 0.9F);
	}

	/** Whether {@code mob} is in a close fight just now (a blow thrown up close within {@link #CLOSE_TICKS}). */
	static boolean engaged(Mob mob) {
		Close close = CLOSE.get(mob);
		return close != null && mob.level().getGameTime() - close.last <= CLOSE_TICKS;
	}

	private static void tick(MinecraftServer server) {
		if (!SHOTS.isEmpty()) {
			for (Iterator<Map.Entry<Mob, Shot>> it = SHOTS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<Mob, Shot> entry = it.next();
				Mob mob = entry.getKey();
				if (mob.isRemoved() || !(mob.level() instanceof ServerLevel level)) {
					it.remove();
					continue;
				}
				if (level.getGameTime() >= entry.getValue().at()) {
					it.remove();
					loose(level, mob, entry.getValue());
				}
			}
		}
		if (CLOSE.isEmpty() || server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		Iterator<Map.Entry<Mob, Close>> it = CLOSE.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Mob, Close> entry = it.next();
			Mob mob = entry.getKey();
			if (mob.isRemoved() || !mob.isAlive()) {
				it.remove();
				continue;
			}
			if (mob.level().getGameTime() - entry.getValue().last <= CLOSE_TICKS) {
				continue;
			}
			it.remove();
			// (the close fight is over: with no foe the bow goes back to hand; with one, WeaponSense's own step decides)
			if (mob.level() instanceof ServerLevel level && Rulers.target(mob) == null && !Downed.isDowned(mob)) {
				WeaponSense.putBack(level, mob);
			}
		}
	}
}
