package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.faith.Clerics;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.GreatWars;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Ranks;
import com.jaymoskingdoms.Rulers;
import com.jaymoskingdoms.TownTrades;
import com.jaymoskingdoms.WarData;
import com.jaymoskingdoms.Worker;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Realm shield-wall tactics by creed ({@link GreatWars.Creed}), working alongside {@link ShieldSense} and
 * {@link BandStyles}:
 * <ul>
 * <li><b>Crown</b> ({@link GreatWars.Creed#CROWN}): holds a disciplined line with shields up and advances together on
 * the leader's call.</li>
 * <li><b>Chivalry</b> ({@link GreatWars.Creed#CHIVALRY}): steps out to meet one foe at a time, comrades holding on a
 * respectful ring rather than piling on.</li>
 * <li><b>Conquest</b> ({@link GreatWars.Creed#CONQUEST}): presses forward relentlessly and pins foes with the pike (or
 * spear/polearm).</li>
 * <li><b>Faith</b> ({@link GreatWars.Creed#FAITH}): locks shields in a tight ring round its priest or war banner.</li>
 * <li><b>Coin</b> ({@link GreatWars.Creed#COIN}): forms a steady shield screen so crossbows and shooters fire safely
 * from behind the shields.</li>
 * <li><b>Old Blood</b> ({@link GreatWars.Creed#BLOOD}): ambushes with shields down while stalking, then snaps shields
 * up and surges into a charge.</li>
 * </ul>
 */
public final class CreedTactics {
	// ---- Crown: hold the line and advance on the call ----
	/** How often a Crown leader sounds the advance call (ticks), how long the surge lasts (ticks), and its radius (blocks). */
	static final int CROWN_CALL_INTERVAL = 110, CROWN_ADVANCE_TICKS = 50;
	static final double CROWN_CALL_RANGE = 14.0, CROWN_HOLD_DIST = 4.8;
	static final double CROWN_ADVANCE_PACE = 0.95, CROWN_LINE_FIRM = 0.2;

	// ---- Chivalry: step out one at a time ----
	/** Close melee distance (blocks) at which a Chivalry ally is considered engaged with a foe, and the waiting ring radius. */
	static final double CHIVALRY_ENGAGED = 4.2, CHIVALRY_RING = 5.5, CHIVALRY_DUEL_SEEK = 12.0;

	// ---- Conquest: press forward and pin with the pike ----
	/** Conquest advances from further out, faster, and pins foes struck or braced against with a pike/polearm. */
	static final double CONQUEST_RANGE = 18.0, CONQUEST_PACE = 0.95, CONQUEST_PIKE_REACH = 3.8;
	static final int CONQUEST_PIN_TICKS = 35, CONQUEST_PIN_COOLDOWN = 80;

	// ---- Faith: lock shields round priest or banner ----
	/** How far Faith looks for a priest or banner, the protective ring radius, and the leash from the anchor. */
	static final double FAITH_SEARCH = 16.0, FAITH_RING = 2.8, FAITH_LEASH = 6.0;
	static final double FAITH_LOCK_FIRM = 0.3;
	static final float FAITH_BREAK_SCALE = 1.35F;

	// ---- Coin: screen for crossbows behind the shields ----
	/** How far Coin looks for an allied crossbowman/shooter behind it, and how far in front it screens. */
	static final double COIN_SHOOTER_RANGE = 10.0, COIN_SCREEN_DIST = 3.2;

	// ---- Old Blood: ambush, shields down until the charge ----
	/** Distance (blocks) at which Old Blood snaps shields up and charges; how long the charge lasts (ticks), and its speed bonus. */
	static final double BLOOD_CHARGE_RANGE = 6.5;
	static final int BLOOD_CHARGE_TICKS = 45, BLOOD_RESET_TICKS = 100;
	static final double BLOOD_CHARGE_SPEED = 0.25;

	private static final Identifier CHARGE_SPEED_ID = JaymosKingdoms.id("creed_blood_charge");

	private static final class State {
		GreatWars.@Nullable Creed creed;
		long creedAt = Long.MIN_VALUE / 2;
		/** Crown: when this squad's advance surge ends (game time), and when this leader may call again. */
		long crownAdvanceUntil, crownNextCall;
		/** Chivalry: currently yielding the floor to an allied duellist. */
		boolean yielding;
		/** Faith: currently locked round a priest or banner. */
		boolean faithLocked;
		/** Coin: currently screening an allied crossbowman or shooter. */
		boolean coinScreening;
		/** Old Blood: whether this fighter has sprung its charge in the current fight, when the charge burst ends, and last combat tick. */
		boolean bloodCharged;
		long bloodChargeUntil, lastFight;
		/** Conquest: last tick a brace pin was checked. */
		long nextPinCheck;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();
	/** Per-victim cooldown for Conquest pike pins (game time). */
	private static final Map<LivingEntity, Long> PIN_COOLDOWN = new WeakHashMap<>();

	private CreedTactics() {
	}

	private static State state(Mob mob) {
		return STATES.computeIfAbsent(mob, m -> new State());
	}

	/** The realm creed of {@code mob}, cached for a few seconds, or null if not a realm's soldier. */
	static GreatWars.@Nullable Creed creedOf(Mob mob) {
		if (!(mob instanceof Worker w) || w.factionId() < 0 || !(mob.level() instanceof ServerLevel level)) {
			return null;
		}
		State s = state(mob);
		long now = level.getGameTime();
		if (now - s.creedAt >= 60) {
			s.creedAt = now;
			MinecraftServer server = level.getServer();
			Faction f = Factions.get(server, w.factionId());
			s.creed = f != null && !f.fallen() && f.type().isRealm() ? GreatWars.creed(server, f) : null;
		}
		return s.creed;
	}

	/** One tick of {@code mob}'s creed shield-wall tactic during combat (called from {@link BandStyles#step}). */
	static void step(ServerLevel level, Mob mob, LivingEntity foe) {
		GreatWars.Creed creed = creedOf(mob);
		if (creed == null) {
			return;
		}
		State s = state(mob);
		long now = level.getGameTime();
		if (now - s.lastFight > BLOOD_RESET_TICKS) {
			s.bloodCharged = false;
			s.bloodChargeUntil = 0L;
		}
		s.lastFight = now;
		s.yielding = false;
		s.faithLocked = false;
		s.coinScreening = false;

		switch (creed) {
			case CROWN -> stepCrown(level, mob, foe, s, now);
			case CHIVALRY -> stepChivalry(level, mob, foe, s);
			case CONQUEST -> stepConquest(level, mob, foe, s, now);
			case FAITH -> stepFaith(level, mob, foe, s);
			case COIN -> stepCoin(level, mob, foe, s);
			case BLOOD -> stepBlood(level, mob, foe, s, now);
		}
	}

	/** Called when {@code mob} leaves combat to clear transient modifiers and sneaking/charge state. */
	static void ease(Mob mob) {
		State s = STATES.get(mob);
		if (s == null) {
			return;
		}
		s.yielding = false;
		s.faithLocked = false;
		s.coinScreening = false;
		if (mob.isShiftKeyDown() && s.creed == GreatWars.Creed.BLOOD) {
			mob.setShiftKeyDown(false);
		}
		setSpeed(mob, 0.0);
	}

	// ---- Crown: hold line and advance on the call ------------------------------------------------------------------------

	private static void stepCrown(ServerLevel level, Mob mob, LivingEntity foe, State s, long now) {
		if (now < s.crownAdvanceUntil) {
			// advancing together on the call
			return;
		}
		// A Crown leader (or senior shield-bearer) sounds the advance call periodically
		if (now >= s.crownNextCall && mob.distanceToSqr(foe) <= 16.0 * 16.0 && isSquadCaller(level, mob)) {
			s.crownNextCall = now + CROWN_CALL_INTERVAL;
			long until = now + CROWN_ADVANCE_TICKS;
			s.crownAdvanceUntil = until;
			String side = Comrades.side(mob);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(5).value(),
				mob.getSoundSource(), 0.7F, 1.15F);
			for (Mob ally : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(CROWN_CALL_RANGE),
				o -> o.isAlive() && !Downed.isDowned(o) && side.equals(Comrades.side(o)) && creedOf(o) == GreatWars.Creed.CROWN)) {
				State as = state(ally);
				as.crownAdvanceUntil = Math.max(as.crownAdvanceUntil, until);
				as.crownNextCall = Math.max(as.crownNextCall, now + CROWN_CALL_INTERVAL);
			}
			return;
		}
		// Between calls: hold the line with shield raised if beside shield-bearing comrades and foe is not yet at blade reach
		if (mob.distanceToSqr(foe) > CROWN_HOLD_DIST * CROWN_HOLD_DIST && Formations.shieldNeighbours(mob, BandStyles.NEIGHBOUR_RANGE + 1.0) > 0) {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		}
	}

	/** Whether {@code mob} is the senior Crown soldier nearby to call the advance. */
	private static boolean isSquadCaller(ServerLevel level, Mob mob) {
		int myRank = Ranks.of(mob);
		int myStep = myRank < 0 ? 0 : Ranks.step(myRank);
		String side = Comrades.side(mob);
		for (Mob ally : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(CROWN_CALL_RANGE),
			o -> o != mob && o.isAlive() && !Downed.isDowned(o) && side.equals(Comrades.side(o)) && creedOf(o) == GreatWars.Creed.CROWN)) {
			int rank = Ranks.of(ally);
			int step = rank < 0 ? 0 : Ranks.step(rank);
			if (step > myStep || step == myStep && ally.getId() < mob.getId()) {
				return false;
			}
		}
		return true;
	}

	// ---- Chivalry: step out to meet one foe at a time --------------------------------------------------------------------

	private static void stepChivalry(ServerLevel level, Mob mob, LivingEntity foe, State s) {
		// If already struck by this foe recently, honour allows answering at once
		if (mob.getLastHurtByMob() == foe && mob.tickCount - mob.getLastHurtByMobTimestamp() < 40) {
			return;
		}
		String side = Comrades.side(mob);
		double myDist = mob.distanceToSqr(foe);
		// Check whether an allied Chivalry melee fighter is already closer and engaged with this foe
		boolean allyDueling = false;
		for (Mob ally : level.getEntitiesOfClass(Mob.class, foe.getBoundingBox().inflate(CHIVALRY_ENGAGED),
			o -> o != mob && o.isAlive() && !Downed.isDowned(o) && side.equals(Comrades.side(o))
				&& creedOf(o) == GreatWars.Creed.CHIVALRY && !(o.getMainHandItem().getItem() instanceof ProjectileWeaponItem))) {
			if (Rulers.target(ally) == foe) {
				double allyDist = ally.distanceToSqr(foe);
				if (allyDist < myDist - 0.5 || (Math.abs(allyDist - myDist) <= 0.5 && ally.getId() < mob.getId())) {
					allyDueling = true;
					break;
				}
			}
		}
		if (!allyDueling) {
			return;
		}
		// Look for another unengaged foe nearby so each knight takes one opponent
		LivingEntity other = unengagedFoe(level, mob, foe, side);
		if (other != null) {
			mob.setTarget(other);
			return;
		}
		// Hold back on the honour ring instead of piling onto the duel
		s.yielding = true;
		mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		if (myDist < CHIVALRY_RING * CHIVALRY_RING) {
			mob.getNavigation().stop();
			float dir = (mob.getId() & 1) == 0 ? 0.45F : -0.45F;
			mob.getMoveControl().strafe(-0.35F, dir);
		} else {
			mob.getNavigation().stop();
		}
	}

	private static @Nullable LivingEntity unengagedFoe(ServerLevel level, Mob mob, LivingEntity current, String side) {
		List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(CHIVALRY_DUEL_SEEK),
			e -> e != current && e.isAlive() && !Downed.isDowned(e) && !e.isSpectator()
				&& !side.equals(Comrades.side(e)) && mob.getSensing().hasLineOfSight(e)
				&& (e instanceof Mob m && Rulers.target(m) != null && side.equals(Comrades.side(Rulers.target(m)))));
		for (LivingEntity candidate : nearby) {
			boolean taken = !level.getEntitiesOfClass(Mob.class, candidate.getBoundingBox().inflate(CHIVALRY_ENGAGED),
				o -> o != mob && o.isAlive() && !Downed.isDowned(o) && side.equals(Comrades.side(o)) && Rulers.target(o) == candidate).isEmpty();
			if (!taken) {
				return candidate;
			}
		}
		return null;
	}

	// ---- Conquest: press forward and pin with the pike -------------------------------------------------------------------

	private static void stepConquest(ServerLevel level, Mob mob, LivingEntity foe, State s, long now) {
		if (now < s.nextPinCheck || !isPike(mob.getMainHandItem())) {
			return;
		}
		// a forged pike (Powers' Tinker Station pike) is watched closer, since it impales a charge as it comes on
		boolean forged = PowersCompat.isForgedPike(mob.getMainHandItem());
		s.nextPinCheck = now + (forged ? 2 : 8);
		double distSq = mob.distanceToSqr(foe);
		// what a foe moved this last tick (also right for a mount a player steers, whose motion the server doesn't hold)
		double stepSq = (foe.getX() - foe.xo) * (foe.getX() - foe.xo) + (foe.getZ() - foe.zo) * (foe.getZ() - foe.zo);
		// Brace-pin a foe closing or standing at pike reach in front of the Conquest soldier
		if (distSq <= CONQUEST_PIKE_REACH * CONQUEST_PIKE_REACH && ShieldSense.front(mob, foe.position(), 10.0)
			&& Math.max(foe.getDeltaMovement().horizontalDistanceSqr(), stepSq) > 0.015) {
			// the guard's set pike takes what runs onto it (a rider's mount), as a player's does
			LivingEntity onto = foe.getVehicle() instanceof LivingEntity mount ? mount : foe;
			if (!forged || !PowersCompat.pikeImpale(mob, onto)) {
				pinWithPike(level, mob, foe, now);
			}
		}
	}

	/** Called when a Conquest soldier lands a melee hit: a pike or polearm pins the target briefly. */
	static void onHit(ServerLevel level, Mob attacker, LivingEntity victim) {
		if (creedOf(attacker) == GreatWars.Creed.CONQUEST && isPike(attacker.getMainHandItem())) {
			pinWithPike(level, attacker, victim, level.getGameTime());
		}
	}

	private static void pinWithPike(ServerLevel level, Mob attacker, LivingEntity victim, long now) {
		Long readyAt = PIN_COOLDOWN.get(victim);
		if (readyAt != null && now < readyAt) {
			return;
		}
		PIN_COOLDOWN.put(victim, now + CONQUEST_PIN_COOLDOWN);
		victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, CONQUEST_PIN_TICKS, 2), attacker);
		Vec3 vel = victim.getDeltaMovement();
		victim.setDeltaMovement(vel.x * 0.15, Math.min(vel.y, 0.0), vel.z * 0.15);
		victim.syncVelocity = true;
		level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.SHIELD_BLOCK.value(), attacker.getSoundSource(), 0.85F, 1.35F);
		level.sendParticles(ParticleTypes.CRIT, victim.getX(), victim.getY() + victim.getBbHeight() * 0.5, victim.getZ(), 5, 0.2, 0.2, 0.2, 0.08);
	}

	/** True for a pike (including p3's Tinkers pike) or polearm (spear, halberd, glaive). */
	static boolean isPike(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.contains("pike") || path.contains("spear") || path.contains("halberd") || path.contains("glaive");
	}

	// ---- Faith: lock shields round priest or banner ----------------------------------------------------------------------

	private static void stepFaith(ServerLevel level, Mob mob, LivingEntity foe, State s) {
		Vec3 anchor = faithAnchor(level, mob);
		if (anchor == null) {
			return;
		}
		double fromAnchorSq = mob.position().distanceToSqr(anchor);
		if (fromAnchorSq <= FAITH_LEASH * FAITH_LEASH) {
			s.faithLocked = true;
		}
		// Desired guard post: on the ring between the priest/banner and the foe
		Vec3 toFoe = foe.position().subtract(anchor);
		Vec3 flat = new Vec3(toFoe.x, 0.0, toFoe.z);
		if (flat.lengthSqr() < 1.0E-4) {
			return;
		}
		Vec3 dir = flat.normalize();
		// Spread multiple Faith guards slightly along the arc facing the foe
		double spread = ((mob.getId() % 5) - 2) * 0.35;
		Vec3 perp = new Vec3(-dir.z, 0.0, dir.x);
		Vec3 post = anchor.add(dir.scale(FAITH_RING)).add(perp.scale(spread));
		// If the foe is far from the anchor, hold the protective ring rather than chasing away from the priest/banner
		if (foe.position().distanceToSqr(anchor) > FAITH_LEASH * FAITH_LEASH) {
			if (mob.position().distanceToSqr(post) > 1.5 * 1.5) {
				mob.getNavigation().moveTo(post.x, post.y, post.z, 1.0);
			} else {
				mob.getNavigation().stop();
			}
			mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		}
	}

	/** Nearest allied priest/cleric or planted faction banner within {@link #FAITH_SEARCH}, or null. */
	private static @Nullable Vec3 faithAnchor(ServerLevel level, Mob mob) {
		String side = Comrades.side(mob);
		Vec3 best = null;
		double bestD = FAITH_SEARCH * FAITH_SEARCH;
		// 1. Allied priest, healer, or banner-bearer
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(FAITH_SEARCH),
			o -> o != mob && o.isAlive() && !Downed.isDowned(o) && side.equals(Comrades.side(o)))) {
			if (!isPriestOrBannerBearer(e)) {
				continue;
			}
			double d = mob.distanceToSqr(e);
			if (d < bestD) {
				bestD = d;
				best = e.position();
			}
		}
		// 2. Planted war banner of this faction
		if (mob instanceof Worker w && w.factionId() >= 0) {
			int fid = w.factionId();
			for (WarData.Banner banner : WarData.banners(level.getServer())) {
				if (banner.faction() == fid) {
					BlockPos p = banner.pos();
					double d = mob.distanceToSqr(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
					if (d < bestD) {
						bestD = d;
						best = Vec3.atBottomCenterOf(p);
					}
				}
			}
		}
		return best;
	}

	private static boolean isPriestOrBannerBearer(LivingEntity e) {
		if (e.getMainHandItem().getItem() instanceof BannerItem || e.getOffhandItem().getItem() instanceof BannerItem) {
			return true;
		}
		if (Clerics.HOLY_SYMBOL != null && (e.getMainHandItem().is(Clerics.HOLY_SYMBOL) || e.getOffhandItem().is(Clerics.HOLY_SYMBOL))) {
			return true;
		}
		if (e instanceof Villager v && (v.getVillagerData().profession().is(VillagerProfession.CLERIC) || TownTrades.healer(v))) {
			return true;
		}
		return e instanceof Player p && Classes.is(p, Classes.PlayerClass.CLERIC);
	}

	// ---- Coin: let crossbows shoot from behind the shields ---------------------------------------------------------------

	private static void stepCoin(ServerLevel level, Mob mob, LivingEntity foe, State s) {
		String side = Comrades.side(mob);
		Mob shooter = nearestAlliedShooter(level, mob, side);
		if (shooter == null) {
			return;
		}
		s.coinScreening = true;
		// Position a steady shield screen in front of the crossbowman between shooter and foe
		Vec3 toFoe = foe.position().subtract(shooter.position());
		Vec3 flat = new Vec3(toFoe.x, 0.0, toFoe.z);
		if (flat.lengthSqr() < 1.0E-4) {
			return;
		}
		Vec3 dir = flat.normalize();
		double offset = ((mob.getId() % 3) - 1) * 1.1;
		Vec3 perp = new Vec3(-dir.z, 0.0, dir.x);
		Vec3 screen = shooter.position().add(dir.scale(COIN_SCREEN_DIST)).add(perp.scale(offset));
		if (mob.distanceToSqr(foe) > 3.2 * 3.2) {
			if (mob.position().distanceToSqr(screen) > 1.4 * 1.4) {
				mob.getNavigation().moveTo(screen.x, screen.y, screen.z, 0.95);
			} else {
				mob.getNavigation().stop();
			}
			mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		}
	}

	/** Nearest allied crossbowman (including p2 repeating crossbows) or ranged soldier within {@link #COIN_SHOOTER_RANGE}. */
	private static @Nullable Mob nearestAlliedShooter(ServerLevel level, Mob mob, String side) {
		Mob best = null;
		double bestD = COIN_SHOOTER_RANGE * COIN_SHOOTER_RANGE;
		for (Mob ally : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(COIN_SHOOTER_RANGE),
			o -> o != mob && o.isAlive() && !Downed.isDowned(o) && side.equals(Comrades.side(o)) && isCrossbowOrRanged(o))) {
			double d = mob.distanceToSqr(ally);
			// Prefer crossbows over bows
			if (isCrossbow(ally.getMainHandItem())) {
				d *= 0.5;
			}
			if (d < bestD) {
				bestD = d;
				best = ally;
			}
		}
		return best;
	}

	private static boolean isCrossbow(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		return stack.getItem() instanceof CrossbowItem || BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().contains("crossbow");
	}

	private static boolean isCrossbowOrRanged(Mob mob) {
		ItemStack main = mob.getMainHandItem();
		return isCrossbow(main) || main.getItem() instanceof ProjectileWeaponItem;
	}

	// ---- Old Blood: ambush, shields down until the charge ----------------------------------------------------------------

	private static void stepBlood(ServerLevel level, Mob mob, LivingEntity foe, State s, long now) {
		if (!s.bloodCharged) {
			double distSq = mob.distanceToSqr(foe);
			if (distSq <= BLOOD_CHARGE_RANGE * BLOOD_CHARGE_RANGE) {
				triggerBloodCharge(level, mob, foe, s, now);
			} else {
				// Stalking the ambush: shield stays down, low profile
				mob.setShiftKeyDown(distSq > 8.0 * 8.0);
				setSpeed(mob, 0.0);
			}
			return;
		}
		mob.setShiftKeyDown(false);
		setSpeed(mob, now < s.bloodChargeUntil ? BLOOD_CHARGE_SPEED : 0.0);
	}

	/** If an Old Blood ambusher is struck while stalking, it springs the charge immediately. */
	static void onHurt(LivingEntity victim) {
		if (!(victim instanceof Mob mob) || !(mob.level() instanceof ServerLevel level)) {
			return;
		}
		if (creedOf(mob) != GreatWars.Creed.BLOOD) {
			return;
		}
		State s = state(mob);
		if (!s.bloodCharged) {
			triggerBloodCharge(level, mob, Rulers.target(mob), s, level.getGameTime());
		}
	}

	private static void triggerBloodCharge(ServerLevel level, Mob mob, @Nullable LivingEntity foe, State s, long now) {
		s.bloodCharged = true;
		s.bloodChargeUntil = now + BLOOD_CHARGE_TICKS;
		mob.setShiftKeyDown(false);
		setSpeed(mob, BLOOD_CHARGE_SPEED);
		if (mob.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS) && MobShields.shieldHand(mob)) {
			MobShields.snap(mob, 20);
		}
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PILLAGER_CELEBRATE, mob.getSoundSource(), 0.9F, 0.75F);
		level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + 0.2, mob.getZ(), 6, 0.3, 0.1, 0.3, 0.04);
		if (foe != null) {
			mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		}
	}

	private static void setSpeed(Mob mob, double amount) {
		AttributeInstance inst = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (inst == null) {
			return;
		}
		AttributeModifier on = inst.getModifier(CHARGE_SPEED_ID);
		if (amount == 0.0) {
			if (on != null) {
				inst.removeModifier(CHARGE_SPEED_ID);
			}
		} else if (on == null || on.amount() != amount) {
			inst.addOrUpdateTransientModifier(new AttributeModifier(CHARGE_SPEED_ID, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	// ---- queries used by ShieldSense, MobShields, BandStyles, MeleeAttackGoalMixin ---------------------------------------

	/** True when Old Blood is still stalking its ambush (shields stay down until the charge). */
	static boolean shieldsDown(Mob mob) {
		State s = STATES.get(mob);
		return s != null && s.creed == GreatWars.Creed.BLOOD && !s.bloodCharged;
	}

	/** True when Chivalry is yielding to a comrade's 1v1 duel and holding back from striking. */
	public static boolean holdsBack(Mob mob, @Nullable LivingEntity target) {
		State s = STATES.get(mob);
		return s != null && s.yielding;
	}

	/** Guard cycle SHIELD_UP duration (ticks) tuned by creed. */
	static int guardTicks(Mob mob, int base) {
		GreatWars.Creed creed = creedOf(mob);
		if (creed == null) {
			return base;
		}
		State s = STATES.get(mob);
		return switch (creed) {
			case CROWN -> base + 16;
			case CHIVALRY -> Math.max(14, base - 6);
			case CONQUEST -> Math.max(12, base - 12);
			case FAITH -> s != null && s.faithLocked ? base + 22 : base + 8;
			case COIN -> s != null && s.coinScreening ? base + 24 : base + 6;
			case BLOOD -> Math.max(10, base - 14);
		};
	}

	/** Guard cycle CIRCLE duration (ticks) tuned by creed (0 = stay planted in screen/line). */
	static int circleTicks(Mob mob, int base) {
		GreatWars.Creed creed = creedOf(mob);
		if (creed == null) {
			return base;
		}
		State s = STATES.get(mob);
		return switch (creed) {
			case CROWN -> s != null && mob.level().getGameTime() < s.crownAdvanceUntil ? 0 : Math.max(10, base - 10);
			case CHIVALRY -> base + 10;
			case CONQUEST -> Math.max(8, base - 14);
			case FAITH -> s != null && s.faithLocked ? 0 : Math.max(10, base - 8);
			case COIN -> s != null && s.coinScreening ? 0 : base;
			case BLOOD -> Math.max(8, base - 12);
		};
	}

	/** Guard cycle COMMIT duration (ticks) tuned by creed. */
	static int commitTicks(Mob mob, int base) {
		GreatWars.Creed creed = creedOf(mob);
		if (creed == null) {
			return base;
		}
		return switch (creed) {
			case CROWN -> base;
			case CHIVALRY -> base + 6;
			case CONQUEST -> base + 16;
			case FAITH -> Math.max(16, base - 8);
			case COIN -> Math.max(16, base - 10);
			case BLOOD -> base + 18;
		};
	}

	/** Multiplier on guard-break resistance (Faith locked shields round a priest/banner resist harder). */
	static float breakScale(Mob mob) {
		State s = STATES.get(mob);
		if (s == null) {
			return 1.0F;
		}
		if (s.creed == GreatWars.Creed.FAITH && s.faithLocked) {
			return FAITH_BREAK_SCALE;
		}
		if (s.creed == GreatWars.Creed.CROWN && Formations.shieldNeighbours(mob, BandStyles.NEIGHBOUR_RANGE) > 0) {
			return 1.2F;
		}
		return 1.0F;
	}

	/** Shield-advance range (blocks) for {@link BandStyles}. */
	static double advanceRange(Mob mob, double base) {
		GreatWars.Creed creed = creedOf(mob);
		if (creed == GreatWars.Creed.CONQUEST) {
			return CONQUEST_RANGE;
		}
		if (creed == GreatWars.Creed.BLOOD) {
			State s = STATES.get(mob);
			return s != null && s.bloodCharged ? base : 0.0;
		}
		return base;
	}

	/** Shield-advance movement pace share for {@link BandStyles}. */
	static double advancePace(Mob mob, double base) {
		GreatWars.Creed creed = creedOf(mob);
		if (creed == GreatWars.Creed.CONQUEST) {
			return CONQUEST_PACE;
		}
		if (creed == GreatWars.Creed.CROWN) {
			State s = STATES.get(mob);
			if (s != null && mob.level().getGameTime() < s.crownAdvanceUntil) {
				return CROWN_ADVANCE_PACE;
			}
		}
		return base;
	}

	/** Extra knockback resistance for creed shield-wall habits in {@link BandStyles}. */
	static double extraFirmness(Mob mob) {
		State s = STATES.get(mob);
		if (s == null || s.creed == null) {
			return 0.0;
		}
		if (s.creed == GreatWars.Creed.FAITH && s.faithLocked) {
			return FAITH_LOCK_FIRM;
		}
		if (s.creed == GreatWars.Creed.CROWN && Formations.shieldNeighbours(mob, BandStyles.NEIGHBOUR_RANGE) > 0) {
			return CROWN_LINE_FIRM;
		}
		return 0.0;
	}
}
