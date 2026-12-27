package com.jaymospowers.power.chrono.future;

import com.jaymospowers.armory.GunLasers;
import com.jaymospowers.armory.TaczGuns;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Guns in the future: the dead and the echoes there carry TaCZ's own modern guns (its default gunpack, which is for the
 * future only: {@code armory/TaczGuns}) and fire them at what they're fighting. A mob can't
 * pull a TaCZ trigger, so the shots are ours: bullets (a shotgun's spread of pellets) traced from the muzzle, stopped by
 * walls, hurting the first thing they meet, in bursts for automatics, with TaCZ's own report for that gun and a
 * {@link MuzzleFlash} at the muzzle. Then a
 * reload. Andy (2026-11-15): "mobs with guns should spawn with less ammo": every shot spends a real round from the gun
 * it holds, which comes with only a little in it, plus a few spare rounds ({@link #SPARE}) to reload from; with both
 * gone it slings the gun and comes at you with its hands ({@link #letGo}). A dead gunner may drop its gun (with what's
 * left in it) and drops whatever spare rounds it hadn't fired, and the living loot them ({@link #scavenge}). Built-in guns (the mechs' and the Omens' cannons) are
 * fed from inside the machine and never run dry. Nothing here without TaCZ. (0.15.118) The TaCZ flintlocks gunners carried before 0.10.111 are gone from the pack, so they're no
 * longer fired.
 */
public final class FutureGuns {
	public static final String TAG = "jaymospowers.gunner";

	/**
	 * How a kind of gun shoots in a mob's hands: how far, the damage per bullet, bullets per shot, stray (degrees),
	 * the pause between bursts (ticks), shots per burst and ticks between them.
	 */
	record Kind(double range, float damage, int balls, float spread, int reload, int burst, int gap) {
	}

	static final Kind PISTOL = new Kind(24.0, 4.0F, 1, 3.0F, 20, 2, 4);
	static final Kind SMG = new Kind(20.0, 2.5F, 1, 5.0F, 40, 6, 2);
	static final Kind RIFLE = new Kind(40.0, 3.5F, 1, 2.5F, 40, 3, 3);
	static final Kind MG = new Kind(36.0, 3.0F, 1, 5.0F, 70, 10, 2);
	static final Kind SHOTGUN = new Kind(12.0, 2.0F, 8, 8.0F, 30, 1, 0);
	static final Kind SNIPER = new Kind(64.0, 12.0F, 1, 0.6F, 80, 1, 0);

	/**
	 * The dead can barely aim: a zombie's stray is this many times the gun's own, plus this many degrees (echoes and
	 * androids shoot straight).
	 */
	static final float ZOMBIE_STRAY_SCALE = 3.0F, ZOMBIE_STRAY_ADD = 4.0F;

	/** A gun a mob may carry: its TaCZ id, how it shoots, its ammo and magazine (what it drops with). */
	record Gun(String id, Kind kind, String ammo, int magazine) {
	}

	/** TaCZ's default guns (its explosive launchers and the minigun left out: nobody hands those to the dead). */
	static final Gun[] MODERN = {
		new Gun("tacz:aa12", SHOTGUN, "tacz:12g", 8), new Gun("tacz:ai_awp", SNIPER, "tacz:338", 5),
		new Gun("tacz:ak47", RIFLE, "tacz:762x39", 30), new Gun("tacz:aug", RIFLE, "tacz:556x45", 30),
		new Gun("tacz:b93r", PISTOL, "tacz:9mm", 20), new Gun("tacz:cz75", PISTOL, "tacz:9mm", 16),
		new Gun("tacz:db_long", SHOTGUN, "tacz:12g", 2), new Gun("tacz:db_short", SHOTGUN, "tacz:12g", 2),
		new Gun("tacz:deagle", PISTOL, "tacz:50ae", 7), new Gun("tacz:deagle_golden", PISTOL, "tacz:357mag", 9),
		new Gun("tacz:fn_evolys", MG, "tacz:308", 75), new Gun("tacz:fn_fal", RIFLE, "tacz:308", 20),
		new Gun("tacz:g36k", RIFLE, "tacz:556x45", 30), new Gun("tacz:glock_17", PISTOL, "tacz:9mm", 17),
		new Gun("tacz:hk416d", RIFLE, "tacz:556x45", 30), new Gun("tacz:hk_g3", RIFLE, "tacz:308", 20),
		new Gun("tacz:hk_mk23", PISTOL, "tacz:45acp", 12), new Gun("tacz:hk_mp5a5", SMG, "tacz:9mm", 30),
		new Gun("tacz:kar98", SNIPER, "tacz:792x57", 4), new Gun("tacz:lonetrail", PISTOL, "tacz:30_06", 1),
		new Gun("tacz:m1014", SHOTGUN, "tacz:12g", 6), new Gun("tacz:m107", SNIPER, "tacz:50bmg", 10),
		new Gun("tacz:m16a1", RIFLE, "tacz:556x45", 20), new Gun("tacz:m16a4", RIFLE, "tacz:556x45", 30),
		new Gun("tacz:m1911", PISTOL, "tacz:45acp", 7), new Gun("tacz:m249", MG, "tacz:556x45", 75),
		new Gun("tacz:m4a1", RIFLE, "tacz:556x45", 30), new Gun("tacz:m700", SNIPER, "tacz:30_06", 5),
		new Gun("tacz:m870", SHOTGUN, "tacz:12g", 5), new Gun("tacz:m95", SNIPER, "tacz:50bmg", 5),
		new Gun("tacz:m9a4", PISTOL, "tacz:9mm", 17), new Gun("tacz:mk14", RIFLE, "tacz:308", 10),
		new Gun("tacz:p320", PISTOL, "tacz:45acp", 12), new Gun("tacz:p90", SMG, "tacz:57x28", 50),
		new Gun("tacz:qbz_191", RIFLE, "tacz:58x42", 30), new Gun("tacz:qbz_95", RIFLE, "tacz:58x42", 30),
		new Gun("tacz:rhino357", PISTOL, "tacz:357mag", 6), new Gun("tacz:rpk", MG, "tacz:762x39", 40),
		new Gun("tacz:scar_h", RIFLE, "tacz:308", 20), new Gun("tacz:scar_l", RIFLE, "tacz:556x45", 30),
		new Gun("tacz:sks_tactical", RIFLE, "tacz:762x39", 10), new Gun("tacz:spas_12", SHOTGUN, "tacz:12g", 5),
		new Gun("tacz:spr15hb", RIFLE, "tacz:556x45", 15), new Gun("tacz:springfield1873", SNIPER, "tacz:45_70", 1),
		new Gun("tacz:taurus500", PISTOL, "tacz:500mag", 5), new Gun("tacz:taurus943", PISTOL, "tacz:22wmr", 8),
		new Gun("tacz:timeless50", PISTOL, "tacz:50ae", 8), new Gun("tacz:type_81", RIFLE, "tacz:762x39", 30),
		new Gun("tacz:ump45", SMG, "tacz:45acp", 25), new Gun("tacz:uzi", SMG, "tacz:9mm", 20),
		new Gun("tacz:vector45", SMG, "tacz:45acp", 20)};
	static final Map<String, Gun> BY_ID = new HashMap<>();

	static {
		for (Gun gun : MODERN) {
			BY_ID.put(gun.id, gun);
		}
	}

	/**
	 * (0.20.100) TaCZ's default guns that work their own action between shots (bolt, pump, lever, break-open, single shot):
	 * their execution is the one shot to the head (core/finisher/Finishers), the rest fire three.
	 */
	static final java.util.Set<String> MANUAL_ACTION = java.util.Set.of("tacz:ai_awp", "tacz:db_long", "tacz:db_short", "tacz:kar98",
		"tacz:lonetrail", "tacz:m700", "tacz:m870", "tacz:m95", "tacz:spas_12", "tacz:springfield1873");

	/** (0.20.100) Whether the TaCZ gun {@code gunId} is worked by hand between shots ({@link #MANUAL_ACTION}). */
	public static boolean manualAction(String gunId) {
		return MANUAL_ACTION.contains(gunId);
	}

	/** Nobody fires at point blank (they'd rather swing). */
	static final double NEAREST = 2.5;
	/**
	 * The chance a gun drops from a dead gunner; what's loaded in it when it's handed out (1 round up to this share of a
	 * magazine), and its spare rounds (none up to this share of a magazine).
	 */
	static final float DROP_CHANCE = 0.1F, MAG_SHARE = 0.25F, SPARE_SHARE = 0.5F;
	/** (ad_laser) A gunner's gun has a laser fitted this often (if the gun takes one). */
	static final float LASER_CHANCE = 0.35F;
	/** Changing magazines takes this many times the gun's pause between bursts. */
	static final int RELOAD_SCALE = 2;
	/**
	 * Andy (2026-11-15): "There should be ways for them to resupply... looting other undead." A gunner short of spare
	 * rounds looks this far (blocks) for rounds its gun takes lying on the ground (a fallen gunner's, or what's left in
	 * a dropped gun that takes the same rounds), every this many ticks, picks up what it reaches and carries up to
	 * {@link #SPARE_STACKS} stacks of spare rounds (Andy: "they can carry up to 6 extra stacks of ammo").
	 */
	static final double SCAVENGE_RANGE = 16.0, PICKUP_RANGE = 1.6;
	static final int SCAVENGE_EVERY = 20;
	static final int SPARE_STACKS = 6;
	/**
	 * (After TaCZ Simple Enemy, Dege 2026-12-13) A gunner whose magazine is under this share full, with spare rounds and no shot
	 * to take, reloads then rather than wait to run dry; one with a long gun carries a pistol at its belt this often
	 * ({@link #SIDEARM}), drawn (taking this long, ticks) when the long gun runs dry.
	 */
	static final float LOW_SHARE = 1.0F / 3.0F, SIDEARM_CHANCE = 0.4F;
	static final int SIDEARM_DRAW = 15;
	/** The TaCZ id of the pistol a gunner carries at its belt, until it draws it. */
	public static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<String> SIDEARM =
		net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(com.jaymospowers.JaymosPowers.id("gunner_sidearm"),
			builder -> builder.persistent(com.mojang.serialization.Codec.STRING));
	/** How far TaCZ's report of a mob's shot carries. */
	static final int SOUND_RANGE = 96;

	/** (0.17.67) Andy: "All guns should red glint too": a red glint and a click this long (ticks) before a burst's first shot. */
	static final int AIM_TICKS = 10;

	/** (0.17.67) A gunner aiming its next burst → when it fires (game time). */
	private static final Map<Mob, Long> AIMING = new WeakHashMap<>();
	/** When each gunner may next fire, and how many shots are left in its burst. */
	private static final Map<Mob, Long> NEXT = new WeakHashMap<>();
	private static final Map<Mob, Integer> BURST = new WeakHashMap<>();
	/** The gun each gunner was handed (a gun that drops leaves its hand before the ammo is thought of). */
	private static final Map<Mob, Gun> ARMED = new WeakHashMap<>();
	private static @Nullable Method sendSound;
	private static boolean soundLooked;
	/** A gunner's spare rounds for the gun it was handed (saved on the mob, so a dry gunner stays dry). */
	public static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Integer> SPARE =
		net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(com.jaymospowers.JaymosPowers.id("gunner_spare_rounds"),
			builder -> builder.persistent(com.mojang.serialization.Codec.INT));

	private FutureGuns() {
	}

	static void init() {
		GunGear.init();
		MuzzleFlash.init();
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Mob mob && mob.entityTags().contains(TAG) && mob.level() instanceof ServerLevel level) {
				GunGear.drops(level, mob, ARMED.containsKey(mob) ? ARMED.get(mob) : held(mob));
				dropAmmo(level, mob);
			}
		});
	}

	/** (Gun handling) Kinds of gun, numbered for the client's tables: pistol, SMG, rifle, machine gun, shotgun, sniper. */
	public static final int KIND_PISTOL = 0, KIND_SMG = 1, KIND_RIFLE = 2, KIND_MG = 3, KIND_SHOTGUN = 4, KIND_SNIPER = 5;

	/** (Gun handling) The kind of the future gun in {@code stack} ({@link #KIND_PISTOL} and on), or -1 if it isn't one we know. */
	public static int kindOf(ItemStack stack) {
		Gun gun = BY_ID.get(TaczGuns.gunId(stack));
		if (gun == null) {
			return -1;
		}
		Kind kind = gun.kind;
		return kind == PISTOL ? KIND_PISTOL : kind == SMG ? KIND_SMG : kind == MG ? KIND_MG : kind == SHOTGUN ? KIND_SHOTGUN
			: kind == SNIPER ? KIND_SNIPER : KIND_RIFLE;
	}

	/** The gun a mob holds, if it's one we know. */
	static @Nullable Gun held(Mob mob) {
		return BY_ID.get(TaczGuns.gunId(mob.getMainHandItem()));
	}

	/** Hands a mob a random modern gun, loaded (nothing without TaCZ). Returns whether it's armed. */
	public static boolean arm(Mob mob, RandomSource random) {
		Gun pick = MODERN[random.nextInt(MODERN.length)];
		ItemStack gun = TaczGuns.modernGun(pick.id.substring("tacz:".length()), 1 + random.nextInt(Math.max(1, Math.round(pick.magazine * MAG_SHARE))));
		if (gun.isEmpty()) {
			return false;
		}
		if (random.nextFloat() < LASER_CHANCE) {
			GunLasers.fit(gun, random);
		}
		mob.setItemSlot(EquipmentSlot.MAINHAND, gun);
		mob.setAttached(SPARE, random.nextInt(Math.round(pick.magazine * SPARE_SHARE) + 1));
		if (pick.kind != PISTOL && random.nextFloat() < SIDEARM_CHANCE) {
			Gun[] pistols = java.util.Arrays.stream(MODERN).filter(g -> g.kind == PISTOL).toArray(Gun[]::new);
			mob.setAttached(SIDEARM, pistols[random.nextInt(pistols.length)].id);
		}
		mob.setDropChance(EquipmentSlot.MAINHAND, DROP_CHANCE);
		GunGear.dress(mob, random);
		mob.addTag(TAG);
		ARMED.put(mob, pick);
		NEXT.put(mob, mob.level().getGameTime() + 10 + random.nextInt(20));
		holdBack(mob);
		return true;
	}

	/**
	 * (0.19.26) A random modern handgun from the future with one full magazine in it (and no spare rounds), for the
	 * Arsenal's rift ({@code power/arsenal/ArsenalFutureGun}). Empty without TaCZ.
	 */
	public static ItemStack handgun(RandomSource random) {
		Gun[] pistols = java.util.Arrays.stream(MODERN).filter(gun -> gun.kind == PISTOL).toArray(Gun[]::new);
		Gun pick = pistols[random.nextInt(pistols.length)];
		return TaczGuns.modernGun(pick.id.substring("tacz:".length()), pick.magazine);
	}

	/**
	 * Mobs that have given up their melee rush (redone after a reload, which brings the goals back), with the melee goals
	 * they gave up, for when they run dry ({@link #letGo}).
	 */
	private static final Map<Mob, java.util.List<net.minecraft.world.entity.ai.goal.WrappedGoal>> HELD_BACK = new WeakHashMap<>();

	/** A gunner relies on its gun: no melee rush, it keeps its distance ({@link #tick}). */
	static void holdBack(Mob mob) {
		if (!HELD_BACK.containsKey(mob)) {
			net.minecraft.world.entity.ai.goal.GoalSelector goals = ((com.jaymospowers.mixin.MobGoalsAccessor) mob).jaymospowers$goals();
			HELD_BACK.put(mob, goals.getAvailableGoals().stream()
				.filter(wrapped -> wrapped.getGoal() instanceof net.minecraft.world.entity.ai.goal.MeleeAttackGoal).toList());
			goals.removeAllGoals(goal -> goal instanceof net.minecraft.world.entity.ai.goal.MeleeAttackGoal);
		}
	}

	/** Out of rounds, loaded and spare: it gets its melee rush back (once). */
	static void letGo(Mob mob) {
		java.util.List<net.minecraft.world.entity.ai.goal.WrappedGoal> gaveUp = HELD_BACK.remove(mob);
		if (gaveUp != null) {
			net.minecraft.world.entity.ai.goal.GoalSelector goals = ((com.jaymospowers.mixin.MobGoalsAccessor) mob).jaymospowers$goals();
			for (net.minecraft.world.entity.ai.goal.WrappedGoal wrapped : gaveUp) {
				goals.addGoal(wrapped.getPriority(), wrapped.getGoal());
			}
		}
		BURST.remove(mob);
		AIMING.remove(mob);
	}

	/** Whether a gunner has nothing left to shoot: its gun empty and no spare rounds. */
	static boolean dry(Mob mob) {
		return TaczGuns.ammo(mob.getMainHandItem()) <= 0 && mob.getAttachedOrElse(SPARE, 0) <= 0;
	}

	/** The spare rounds it never fired: full magazines for its gun, the rest loose ({@link GunGear#packed}). */
	private static void dropAmmo(ServerLevel level, Mob mob) {
		Gun gun = ARMED.containsKey(mob) ? ARMED.get(mob) : held(mob);
		int spare = mob.getAttachedOrElse(SPARE, 0);
		if (gun == null || gun.ammo.isEmpty() || spare <= 0) {
			return;
		}
		// (Andy, 2026-12-18) in full loaded magazines for its gun, what's left over loose
		for (ItemStack stack : GunGear.packed(gun, spare)) {
			mob.spawnAtLocation(level, stack);
		}
	}

	/** Whether {@code mob} is taking aim at its next burst just now (its red glint and click given, the shot not yet fired). */
	public static boolean aiming(Mob mob) {
		return AIMING.containsKey(mob);
	}

	/** Whether {@code mob} has a modern gun in hand. */
	public static boolean armed(Mob mob) {
		return held(mob) != null;
	}

	/** How many rounds {@code mob}'s gun lets go in one burst. */
	public static int burst(Mob mob) {
		Gun gun = held(mob);
		return gun == null ? 0 : gun.kind.burst;
	}

	/**
	 * One round from someone down ({@code DownedFight}, which has done the aiming), at {@code foe}. Ticks till the next of
	 * the burst could go, 0 if it can't go yet (a jam being cleared), -1 with nothing left to shoot.
	 */
	public static int downedRound(ServerLevel level, Mob mob, LivingEntity foe) {
		Gun gun = held(mob);
		if (gun == null || dry(mob)) {
			return -1;
		}
		ItemStack stack = mob.getMainHandItem();
		if (TaczGuns.ammo(stack) <= 0) {
			int spare = mob.getAttachedOrElse(SPARE, 0), rounds = Math.min(spare, gun.magazine);
			mob.setAttached(SPARE, spare - rounds);
			TaczGuns.loadRounds(stack, rounds);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.HOSTILE, 0.7F, 1.2F);
			return gun.kind.reload * RELOAD_SCALE;
		}
		if (clearing(level, mob, foe)) {
			return 0;
		}
		fire(level, mob, foe, gun);
		TaczGuns.spendRound(stack);
		com.jaymospowers.armory.OverhaulJams.npcShot(mob, stack);
		return Math.max(1, gun.kind.gap);
	}

	/** Every couple of ticks for a gunner: fire at its target when loaded, in range and in sight, a burst at a time. */
	public static void tick(ServerLevel level, Mob mob) {
		try {
			fight(level, mob);
		} finally {
			// (ad_laser) a laser comes on as it takes aim and goes off once the burst is done
			ItemStack held = mob.getMainHandItem();
			if (GunLasers.fitted(held)) {
				GunLasers.setOff(held, !AIMING.containsKey(mob) && !BURST.containsKey(mob));
			}
		}
	}

	/**
	 * Once every {@code ticks} of the mob's life, as seen from {@link #tick}, which runs on every second tick: the halved
	 * count steps by one each time, whichever tick the mob was born on (its own count may be odd on every one of them).
	 */
	private static boolean every(Mob mob, int ticks) {
		return (mob.tickCount >> 1) % Math.max(1, ticks >> 1) == 0;
	}

	private static void fight(ServerLevel level, Mob mob) {
		Gun gun = held(mob);
		LivingEntity foe = mob.getTarget();
		boolean fighting = foe != null && foe.isAlive();
		if (fighting && !FutureSenses.notices(level, mob, foe)) {
			// behind it and unheard: it hasn't noticed them yet
			mob.setTarget(null);
			foe = null;
			fighting = false;
		}
		if (gun != null && every(mob, SCAVENGE_EVERY)) {
			scavenge(level, mob, gun, !fighting || dry(mob));
		}
		if (gun == null) {
			// its gun is gone (snatched, disarmed): its melee comes back
			FutureCover.release(mob);
			FutureTactics.forget(mob);
			letGo(mob);
			return;
		}
		if (!fighting) {
			BURST.remove(mob);
			FutureCover.release(mob);
			FutureTactics.forget(mob);
			FutureSenses.idle(level, mob);
			return;
		}
		if (dry(mob) && drawSidearm(level, mob)) {
			return;
		}
		if (dry(mob)) {
			FutureCover.release(mob);
			FutureTactics.forget(mob);
			letGo(mob);
			return;
		}
		holdBack(mob);
		FutureCover.underFire(level, mob, foe);
		if (FutureCover.hiding(mob, foe)) {
			return;
		}
		Kind kind = gun.kind;
		double d = mob.distanceTo(foe);
		boolean sight = mob.hasLineOfSight(foe);
		FutureTactics.move(level, mob, foe, kind, d, sight);
		if (sight) {
			FutureSenses.spotted(level, mob, foe);
		}
		int loaded = TaczGuns.ammo(mob.getMainHandItem());
		// empty, or running low with no shot to take: a fresh magazine (behind cover, FutureCover#reload)
		if (loaded <= 0 || !sight && loaded < gun.magazine * LOW_SHARE && mob.getAttachedOrElse(SPARE, 0) > 0 && !BURST.containsKey(mob)) {
			reload(level, mob, gun);
			return;
		}
		// (gun jam picks) a jammed gun is cleared first, taking as long as a player takes: a gap to rush
		if (clearing(level, mob, foe)) {
			return;
		}
		if (shoot(level, mob, foe, gun, d, sight)) {
			ItemStack held = mob.getMainHandItem();
			TaczGuns.spendRound(held);
			// it wears as a player's gun does, and may jam
			com.jaymospowers.armory.OverhaulJams.npcShot(mob, held);
		}
	}

	/** Gunners clearing a jammed gun → when it's done (game time). */
	private static final Map<Mob, Long> CLEARING = new WeakHashMap<>();

	/**
	 * (Andy's gun jam picks, 2026-12-18) {@code mob}'s gun is jammed: it clears it (the kind's time, as for a player), its burst
	 * dropped and in cover if it has some. Answers true while it's busy at it.
	 */
	private static boolean clearing(ServerLevel level, Mob mob, LivingEntity foe) {
		ItemStack held = mob.getMainHandItem();
		if (!com.jaymospowers.armory.OverhaulJams.jammed(held)) {
			CLEARING.remove(mob);
			return false;
		}
		long now = level.getGameTime();
		Long done = CLEARING.get(mob);
		if (done == null) {
			int ticks = Math.max(1, com.jaymospowers.armory.OverhaulJams.beginClear(mob, held));
			CLEARING.put(mob, now + ticks);
			BURST.remove(mob);
			AIMING.remove(mob);
			FutureCover.reload(level, mob, foe, ticks);
			return true;
		}
		if (now < done) {
			return true;
		}
		CLEARING.remove(mob);
		com.jaymospowers.armory.OverhaulJams.clear(mob, held);
		NEXT.put(mob, now + AIM_TICKS);
		return true;
	}

	/**
	 * Loots rounds for {@code gun} from the fallen: picks up what lies within reach, and if it may go after them
	 * ({@code seek}: no fight on, or nothing left to shoot) walks to the nearest it sees.
	 */
	private static void scavenge(ServerLevel level, Mob mob, Gun gun, boolean seek) {
		if (gun.ammo.isEmpty()) {
			return;
		}
		ItemStack one = TaczGuns.modernAmmo(gun.ammo, 1);
		int cap = SPARE_STACKS * (one.isEmpty() ? 64 : one.getMaxStackSize());
		int spare = mob.getAttachedOrElse(SPARE, 0);
		if (spare >= cap) {
			return;
		}
		net.minecraft.world.entity.item.ItemEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (net.minecraft.world.entity.item.ItemEntity item : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
			mob.getBoundingBox().inflate(SCAVENGE_RANGE), e -> e.isAlive() && !e.hasPickUpDelay() && rounds(e.getItem(), gun) > 0)) {
			double d = mob.distanceToSqr(item);
			if (d <= PICKUP_RANGE * PICKUP_RANGE) {
				ItemStack stack = item.getItem();
				int took = loot(stack, gun, cap - spare);
				if (took > 0) {
					spare += took;
					mob.setAttached(SPARE, spare);
					if (stack.isEmpty()) {
						item.discard();
					} else {
						item.setItem(stack);
					}
					mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.HOSTILE, 0.3F, 0.8F);
				}
				if (spare >= cap) {
					return;
				}
			} else if (d < best) {
				best = d;
				nearest = item;
			}
		}
		if (seek && nearest != null && mob.getNavigation().isDone()) {
			mob.getNavigation().moveTo(nearest, 1.0);
		}
	}

	/** Rounds for {@code gun} in {@code stack}: its own kind of ammo, an Overhaul magazine of it, or what's loaded in a gun that takes it. */
	private static int rounds(ItemStack stack, Gun gun) {
		if (gun.ammo.equals(ammoId(stack))) {
			return stack.getCount();
		}
		if (gun.ammo.equals(GunGear.overhaulAmmo(stack))) {
			// a loaded magazine the dead dropped (GunGear#packed): its rounds
			return GunGear.overhaulRounds(stack);
		}
		Gun other = BY_ID.get(TaczGuns.gunId(stack));
		return other != null && other.ammo.equals(gun.ammo) ? TaczGuns.ammo(stack) : 0;
	}

	/** Takes up to {@code max} rounds for {@code gun} out of {@code stack} (shrinking it, or emptying a dropped magazine or gun). */
	private static int loot(ItemStack stack, Gun gun, int max) {
		if (gun.ammo.equals(ammoId(stack))) {
			int took = Math.min(max, stack.getCount());
			stack.shrink(took);
			return took;
		}
		if (gun.ammo.equals(GunGear.overhaulAmmo(stack))) {
			int took = Math.min(max, GunGear.overhaulRounds(stack));
			GunGear.setOverhaulRounds(stack, GunGear.overhaulRounds(stack) - took);
			return took;
		}
		int took = 0;
		while (took < max && rounds(stack, gun) > 0 && TaczGuns.spendRound(stack)) {
			took++;
		}
		return took;
	}

	/** The TaCZ ammo id in an ammo stack's custom data, or "". */
	private static String ammoId(ItemStack stack) {
		net.minecraft.world.item.component.CustomData data = stack.isEmpty() ? null : stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
		return data == null || !GunGear.looseRounds(stack) ? "" : data.copyTag().getStringOr("AmmoId", "");
	}

	/**
	 * Its main gun is dry and spent: the pistol at its belt ({@link #SIDEARM}), with the one magazine in it, comes out in its place
	 * and the main gun is slung. Returns false if it carries none.
	 */
	private static boolean drawSidearm(ServerLevel level, Mob mob) {
		String id = mob.getAttached(SIDEARM);
		Gun pistol = id == null ? null : BY_ID.get(id);
		if (pistol == null) {
			return false;
		}
		ItemStack drawn = TaczGuns.modernGun(pistol.id.substring("tacz:".length()), pistol.magazine);
		mob.removeAttached(SIDEARM);
		if (drawn.isEmpty()) {
			return false;
		}
		mob.setItemSlot(EquipmentSlot.MAINHAND, drawn);
		mob.setAttached(SPARE, 0);
		ARMED.put(mob, pistol);
		BURST.remove(mob);
		AIMING.remove(mob);
		NEXT.put(mob, level.getGameTime() + SIDEARM_DRAW);
		return true;
	}

	/** Its gun is empty: a fresh magazine from its spare rounds, which takes a while ({@link #RELOAD_SCALE}). */
	private static void reload(ServerLevel level, Mob mob, Gun gun) {
		long now = level.getGameTime();
		if (now < NEXT.getOrDefault(mob, 0L)) {
			return;
		}
		int spare = mob.getAttachedOrElse(SPARE, 0);
		int rounds = Math.min(spare, Math.max(1, gun.magazine - TaczGuns.ammo(mob.getMainHandItem())));
		if (rounds <= 0) {
			return;
		}
		mob.setAttached(SPARE, spare - rounds);
		TaczGuns.loadRounds(mob.getMainHandItem(), rounds);
		BURST.remove(mob);
		AIMING.remove(mob);
		NEXT.put(mob, now + (long) gun.kind.reload * RELOAD_SCALE);
		FutureCover.reload(level, mob, mob.getTarget(), gun.kind.reload * RELOAD_SCALE);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.HOSTILE, 0.7F, 1.2F);
	}

	/** A mob with a built-in gun (the mech's cannons): fire at its foe a burst at a time, if in range and in sight. */
	static boolean tickWith(ServerLevel level, Mob mob, LivingEntity foe, Gun gun) {
		return shoot(level, mob, foe, gun, mob.distanceTo(foe), mob.hasLineOfSight(foe));
	}

	/** Returns true on a tick that actually fired, so a built-in cannon can recoil with the shot. */
	private static boolean shoot(ServerLevel level, Mob mob, LivingEntity foe, Gun gun, double d, boolean sight) {
		Kind kind = gun.kind;
		long now = level.getGameTime();
		if (now < NEXT.getOrDefault(mob, 0L)) {
			return false;
		}
		if (d < NEAREST || d > kind.range || !sight) {
			BURST.remove(mob);
			AIMING.remove(mob);
			return false;
		}
		if (!BURST.containsKey(mob)) {
			// a gunner (not a machine's cannon) holds a new burst while a friend stands downrange
			if (mob.entityTags().contains(TAG) && FutureTactics.friendInLine(level, mob, foe)) {
				AIMING.remove(mob);
				return false;
			}
			Long fireAt = AIMING.get(mob);
			if (fireAt == null) {
				AIMING.put(mob, now + AIM_TICKS);
				level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.HOSTILE, 0.6F, 1.6F);
				return false;
			}
			if (now < fireAt) {
				return false;
			}
			AIMING.remove(mob);
		}
		int left = BURST.getOrDefault(mob, kind.burst) - 1;
		if (left > 0) {
			BURST.put(mob, left);
			NEXT.put(mob, now + kind.gap);
		} else {
			BURST.remove(mob);
			int wait = kind.reload + level.getRandom().nextInt(30);
			NEXT.put(mob, now + wait);
			FutureCover.reload(level, mob, foe, wait);
		}
		// (gun jam picks) Powers' tuning key, turned on it (Jaymo's Kingdoms' GunJams): a click and a puff, no shot
		if (Boolean.TRUE.equals(com.jaymospowers.compat.KingdomsCompat.call("GunJams", "jammed",
			new Class<?>[] {net.minecraft.world.entity.Entity.class}, false, mob))) {
			com.jaymospowers.compat.KingdomsCompat.call("GunJams", "misfire",
				new Class<?>[] {ServerLevel.class, Vec3.class, net.minecraft.world.entity.Entity.class}, null, level,
				mob.getEyePosition().add(mob.getLookAngle().scale(0.6)), null);
			return false;
		}
		fire(level, mob, foe, gun);
		return true;
	}

	static void fire(ServerLevel level, Mob mob, LivingEntity foe, Gun gun) {
		RandomSource random = level.getRandom();
		Kind kind = gun.kind;
		mob.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		Vec3 eye = mob.getEyePosition();
		Vec3 aim = foe.getBoundingBox().getCenter().subtract(eye).normalize();
		float own = mob.entityTags().contains(TAG) ? FutureTactics.spread(mob, foe, kind, kind.spread) : kind.spread;
		float spread = mob instanceof net.minecraft.world.entity.monster.zombie.Zombie ? own * ZOMBIE_STRAY_SCALE + ZOMBIE_STRAY_ADD : own;
		Vec3 first = null;
		for (int i = 0; i < kind.balls; i++) {
			Vec3 dir = stray(aim, spread, random);
			Vec3 end = eye.add(dir.scale(kind.range));
			HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
			if (wall.getType() != HitResult.Type.MISS) {
				end = wall.getLocation();
			}
			// (ad_splash) into water, it stops a few blocks down
			Vec3 dry = end;
			end = GunGear.underwater(level, eye, end);
			boolean wet = end != dry;
			EntityHitResult hit = ProjectileUtil.getEntityHitResult(mob, eye, end, new AABB(eye, end).inflate(1.0),
				e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != mob, eye.distanceToSqr(end));
			if (hit != null) {
				end = hit.getLocation();
				// (0.17.67) a bullet: nobody parries it (the guard reads the tag while it lands)
				boolean tagged = mob.addTag(com.jaymospowers.fight.Unparryable.TAG);
				hit.getEntity().hurtServer(level, level.damageSources().mobProjectile(mob, mob), kind.damage);
				// (0.20.41) a bullet's blood, in and out the far side
				if (hit.getEntity() instanceof LivingEntity shot) {
					com.jaymospowers.core.BladeBlood.shot(shot, mob, kind.damage);
				}
				if (tagged) {
					mob.removeTag(com.jaymospowers.fight.Unparryable.TAG);
				}
			} else if (wall.getType() != HitResult.Type.MISS && !wet) {
				level.sendParticles(ParticleTypes.CRIT, end.x, end.y, end.z, 3, 0.05, 0.05, 0.05, 0.1);
			}
			if (first == null) {
				first = end;
				FutureSenses.shot(level, mob, eye, end, MuzzleFlash.silenced(mob.getMainHandItem()));
			}
		}
		// (0.17.135) a bright burst at the muzzle, not just a wisp of smoke
		MuzzleFlash.mobShot(level, mob, aim, kind);
		if (first != null) {
			GunGear.shot(level, mob.getMainHandItem(), MuzzleFlash.muzzle(mob, aim, MuzzleFlash.MOB_AHEAD, MuzzleFlash.MOB_SIDE, MuzzleFlash.MOB_DOWN), first);
		}
		if (!report(mob, gun)) {
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE,
				kind == SHOTGUN ? 1.2F : 0.9F, (kind == PISTOL ? 1.9F : 1.6F) + random.nextFloat() * 0.2F);
		}
	}

	/** The gun's own third-person shot sound, through TaCZ (by reflection). Returns false if that couldn't be done. */
	private static boolean report(Mob mob, Gun gun) {
		if (!soundLooked) {
			soundLooked = true;
			try {
				sendSound = Class.forName("com.tacz.guns.sound.SoundManager").getMethod("sendSoundToNearby", LivingEntity.class,
					int.class, Identifier.class, Identifier.class, String.class, float.class, float.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				sendSound = null;
			}
		}
		if (sendSound == null) {
			return false;
		}
		Identifier id = Identifier.parse(gun.id);
		try {
			sendSound.invoke(null, mob, SOUND_RANGE, id, id.withSuffix("_display"), "shoot_3p", 0.8F, 0.95F + mob.getRandom().nextFloat() * 0.1F);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			sendSound = null;
			return false;
		}
	}

	private static Vec3 stray(Vec3 aim, float degrees, RandomSource random) {
		double s = Math.toRadians(degrees);
		return aim.add(random.nextGaussian() * s, random.nextGaussian() * s, random.nextGaussian() * s).normalize();
	}
}
