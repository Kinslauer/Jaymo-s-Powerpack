package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.armory.ThrownWeapon;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.LimbUse;
import com.jaymospowers.core.wounds.PlayerToughness;
import com.jaymospowers.ground.ThrownRocks;
import com.jaymospowers.mortal.gravitas.GravitasActs;
import com.jaymospowers.power.zfighter.ZFighterStrings;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * How the Solmeri fight from a distance (Andy, 2026-12-25: "they can throw weapons like bullets, so javelins and rocks become a
 * primary combat option for their race"). His picks, 2026-12-26:
 * <ul>
 * <li>From {@link #NEAR} blocks out to {@link #FAR}, throwing is what they do most, on the ground and in the air: they keep off,
 * circling, and throw until they have nothing left ({@link SolmereGear}), now and then coming in instead ({@link #COMES_IN}).
 * Nearer than that it is the polearm, or fists.</li>
 * <li>No line shows where it is going. The only warning is the arm drawing back with what it holds ({@link #WIND_UP} ticks: the
 * same wind-up as a player's rock, {@link ThrownRocks#THROW}).</li>
 * <li>"Harder: a warrior's javelin nearly kills an unarmoured player" ({@link #JAVELIN}, {@link #ROCK}: what a player with nothing
 * on feels of it). Shields and cover stop both. A rock knocks its mark back; a javelin stays in whom it strikes.</li>
 * <li>Where a rock misses it smashes glass, leaves, fences and doors, never in their own homeland. A javelin stands where it lands,
 * and is anybody's.</li>
 * </ul>
 * A duel stays blow for blow: nobody throws in one. All of it is thrown on Powers' own thrown weapons and rocks.
 */
final class SolmereThrows {
	// ---- tuning (by standing: ordinary, warrior, ruler, child) ----
	/** They throw from this near to this far (blocks). */
	static final double NEAR = 6.0, FAR = 40.0;
	/** What a player with no armour on feels of a rock and of a warrior's javelin (of 20, the whole of their health: one with more or less of it feels as large a share). */
	static final float[] ROCK = {7.0F, 11.0F, 16.0F, 0.0F};
	static final float JAVELIN = 17.0F;
	/** How fast each flies (blocks a tick), how wide they stray, and what each falls by a tick, each tick. */
	static final float ROCK_SPEED = 3.0F, JAVELIN_SPEED = 3.2F;
	static final float[] SPREAD = {1.6F, 0.9F, 0.5F, 0.0F};
	static final double ROCK_FALLS = 0.03, JAVELIN_FALLS = 0.05;
	/** How much of a runner's way they throw ahead of them (1: right where they will be if they keep on). */
	static final double LEADS = 0.8;
	/** The arm drawing back, and the rest after a throw (ticks). */
	static final int WIND_UP = 12;
	static final int[] REST = {36, 26, 20, 0};
	/** How often one with javelins left throws one rather than a rock; how often they come in after a throw, and for how long (ticks). */
	static final float JAVELINS_FIRST = 0.55F, COMES_IN = 0.2F;
	static final int IN_FOR = 80;
	/** Keeping off in the air: how near and how far they hover, how high over their mark, and how far round it they shift each step. */
	static final double HOVER_NEAR = 12.0, HOVER_FAR = 20.0, HOVER_HIGH = 5.0, SHIFTS = 0.12;
	/** On the ground they stand their ground this far off; further, they fly closer. */
	static final double STANDS = 24.0;

	private static final class Live {
		LivingEntity foe;
		boolean winding, javelin, shown;
		long start, thrown = -1L, next, inUntil;
		int side = 1, id;
	}

	private static final Map<PathfinderMob, Live> LIVE = new WeakHashMap<>();
	private static int ids;

	private SolmereThrows() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LIVE.clear());
	}

	/** Whether {@code mob}'s arm is drawn back to throw. */
	static boolean winding(LivingEntity mob) {
		Live live = mob instanceof PathfinderMob p ? LIVE.get(p) : null;
		return live != null && live.winding;
	}

	/** A step of {@code mob}'s fight with {@code foe} from a distance: true while they keep off and throw, false when they should close in. */
	static boolean fight(ServerLevel level, PathfinderMob mob, LivingEntity foe, double gap) {
		long now = level.getGameTime();
		Live live = LIVE.get(mob);
		if (live != null && live.winding) {
			keepOff(level, mob, foe, gap, live, true);
			return true;
		}
		if (gap < NEAR || gap > FAR || live != null && now < live.inUntil || Solmeri.child(mob) || mob.isPassenger() || SolmereDuel.dueling(mob)
			|| ZFighterStrings.engaged(mob) || ZFighterStrings.rushing(mob) || GravitasActs.holding(mob) || !LimbUse.usable(mob, LimbUse.ANY_ARM)
			|| !mob.hasLineOfSight(foe)) {
			return false;
		}
		SolmereGear.Stock left = SolmereGear.stock(mob);
		if (left.rocks() + left.javelins() <= 0) {
			return false;
		}
		if (live == null) {
			live = new Live();
			live.side = mob.getRandom().nextBoolean() ? 1 : -1;
			// (they don't all throw at once, and none the moment they see you)
			live.next = now + 1 + mob.getRandom().nextInt(REST[Solmeri.standing(mob)]);
			LIVE.put(mob, live);
		}
		keepOff(level, mob, foe, gap, live, false);
		if (now >= live.next && live.thrown < 0L) {
			wind(level, mob, foe, live, left.javelins() > 0 && (left.rocks() <= 0 || mob.getRandom().nextFloat() < JAVELINS_FIRST));
		}
		return true;
	}

	/** On the ground they stand (and sidestep) where they are; off it, or too far, they hover round {@code foe}; still while the arm is back. */
	private static void keepOff(ServerLevel level, PathfinderMob mob, LivingEntity foe, double gap, Live live, boolean still) {
		boolean above = !foe.onGround() && foe.getY() > mob.getY() + 3.0;
		if (Brawl.flying(mob) || gap > STANDS || above) {
			Vec3 spot = mob.position();
			if (!still) {
				double angle = Math.atan2(mob.getZ() - foe.getZ(), mob.getX() - foe.getX()) + SHIFTS * live.side;
				double off = Math.clamp(gap, HOVER_NEAR, HOVER_FAR);
				spot = new Vec3(foe.getX() + Math.cos(angle) * off, foe.getY() + HOVER_HIGH, foe.getZ() + Math.sin(angle) * off);
			}
			if (Brawl.flyOver(mob, spot, Solmeri.STEP + 4, foe)) {
				return;
			}
		}
		mob.getNavigation().stop();
		Brawl.tick(level, mob, foe, Solmeri.profile(mob), still, false);
	}

	/** The arm draws back, with the rock or javelin in it. */
	static void wind(ServerLevel level, PathfinderMob mob, LivingEntity foe, boolean javelin) {
		wind(level, mob, foe, LIVE.computeIfAbsent(mob, m -> new Live()), javelin);
	}

	private static void wind(ServerLevel level, PathfinderMob mob, LivingEntity foe, Live live, boolean javelin) {
		live.foe = foe;
		live.winding = true;
		live.javelin = javelin;
		live.start = level.getGameTime();
		live.thrown = -1L;
		live.id = ids = ids + 1 & 0xFFFFF;
		SolmereGear.count(mob, javelin, -1);
		mob.setAttached(ThrownRocks.THROW, ThrownRocks.value(live.id, WIND_UP, ThrownRocks.WINDING_UP));
		live.shown = mob.getOffhandItem().isEmpty();
		if (live.shown) {
			mob.setItemSlot(EquipmentSlot.OFFHAND, javelin ? SolmereGear.javelin() : SolmereGear.rock());
			mob.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
			if (javelin) {
				// (held as one is to throw it: point forward over the shoulder)
				mob.startUsingItem(InteractionHand.OFF_HAND);
			}
		}
	}

	private static void tick() {
		if (LIVE.isEmpty()) {
			return;
		}
		for (Map.Entry<PathfinderMob, Live> e : new ArrayList<>(LIVE.entrySet())) {
			PathfinderMob mob = e.getKey();
			Live live = e.getValue();
			if (mob == null || mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level) || Downed.isDowned(mob)) {
				if (mob != null) {
					lower(mob, live);
				}
				LIVE.remove(mob);
				continue;
			}
			long now = level.getGameTime();
			if (live.winding) {
				LivingEntity foe = live.foe;
				if (foe == null || !foe.isAlive() || foe.isRemoved() || foe.level() != level || !LimbUse.usable(mob, LimbUse.ANY_ARM) || now < live.start) {
					// (nobody to throw it at: it goes back where it was)
					lower(mob, live);
					continue;
				}
				face(mob, foe);
				if (now - live.start >= WIND_UP) {
					release(level, mob, foe, live, now);
				}
			} else if (live.thrown >= 0L && now - live.thrown >= ThrownRocks.FOLLOW_TICKS) {
				mob.removeAttached(ThrownRocks.THROW);
				live.thrown = -1L;
			} else if (live.thrown < 0L && now > live.next + 200L && now > live.inUntil) {
				LIVE.remove(mob);
			}
		}
	}

	/** The arm comes back down with nothing thrown. */
	private static void lower(PathfinderMob mob, Live live) {
		if (live.winding) {
			SolmereGear.count(mob, live.javelin, 1);
			empty(mob, live);
		}
		live.winding = false;
		live.thrown = -1L;
		mob.removeAttached(ThrownRocks.THROW);
	}

	private static void empty(PathfinderMob mob, Live live) {
		if (live.shown) {
			mob.stopUsingItem();
			mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
	}

	private static void face(PathfinderMob mob, LivingEntity foe) {
		Vec3 to = foe.getEyePosition().subtract(mob.getEyePosition());
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		mob.setYRot(yaw);
		mob.yBodyRot = yaw;
		mob.setYHeadRot(yaw);
		mob.setXRot((float)-(Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG));
	}

	/** It goes: at where {@code foe} will be, as hard as their standing throws. */
	private static void release(ServerLevel level, PathfinderMob mob, LivingEntity foe, Live live, long now) {
		int standing = Solmeri.standing(mob);
		live.winding = false;
		live.thrown = now;
		live.next = now + REST[standing] + mob.getRandom().nextInt(8);
		live.side = mob.getRandom().nextInt(3) == 0 ? -live.side : live.side;
		if (mob.getRandom().nextFloat() < COMES_IN) {
			live.inUntil = now + IN_FOR;
		}
		mob.setAttached(ThrownRocks.THROW, ThrownRocks.value(live.id, WIND_UP, ThrownRocks.THROWING));
		empty(mob, live);
		float speed = live.javelin ? JAVELIN_SPEED : ROCK_SPEED;
		Vec3 way = aim(mob, foe, speed, live.javelin ? JAVELIN_FALLS : ROCK_FALLS);
		float damage = dealt(level, foe, live.javelin ? JAVELIN : ROCK[standing]);
		if (!live.javelin) {
			ThrownRocks.hurl(level, mob, SolmereGear.rock(), way, speed, SPREAD[standing], damage, level.dimension() != Solmere.LEVEL);
			return;
		}
		ItemStack javelin = SolmereGear.javelin();
		ThrownWeapon thrown = Projectile.spawnProjectileUsingShoot(ThrownWeapon::new, level, javelin, mob, way.x, way.y, way.z, speed, SPREAD[standing]);
		thrown.hurled(damage, false);
		// (whoever it misses may take it up)
		thrown.pickup = AbstractArrow.Pickup.ALLOWED;
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.HOSTILE, 1.2F,
			0.7F + level.getRandom().nextFloat() * 0.15F);
	}

	/** From {@code mob}'s hand to where {@code foe} will be when it gets there, over what it falls on the way. */
	static Vec3 aim(PathfinderMob mob, LivingEntity foe, double speed, double falls) {
		Vec3 from = new Vec3(mob.getX(), mob.getEyeY() - 0.1, mob.getZ());
		Vec3 moving = foe.getKnownMovement();
		// (one on the ground is always being pulled down a little)
		moving = foe.onGround() ? new Vec3(moving.x, 0.0, moving.z) : moving;
		Vec3 at = foe.getBoundingBox().getCenter(), to = at;
		double ticks = from.distanceTo(at) / speed;
		for (int i = 0; i < 2; i++) {
			to = at.add(moving.scale(ticks * LEADS));
			ticks = from.distanceTo(to) / speed;
		}
		return to.add(0.0, 0.5 * falls * ticks * ticks, 0.0).subtract(from);
	}

	/**
	 * What must be dealt for {@code foe} to feel {@code felt} with nothing on: for a player that is a share of their own health,
	 * whatever they have of it, and they shrug off their share of every blow
	 * ({@link PlayerToughness}), and on Hard the game itself makes it half as hard again, which here would always kill.
	 */
	static float dealt(ServerLevel level, LivingEntity foe, float felt) {
		if (!(foe instanceof Player)) {
			return felt;
		}
		return felt * foe.getMaxHealth() / 20.0F * PlayerToughness.toughness() / (level.getDifficulty() == Difficulty.HARD ? 1.5F : 1.0F);
	}
}
