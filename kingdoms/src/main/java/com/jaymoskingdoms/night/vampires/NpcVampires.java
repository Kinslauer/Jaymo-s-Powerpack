package com.jaymoskingdoms.night.vampires;

import com.jaymoskingdoms.Attention;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.nightfall.Blightwing;
import com.jaymoskingdoms.nightfall.NightBleeder;
import com.jaymoskingdoms.nightfall.Nightfall;
import com.jaymoskingdoms.nightfall.VampireBat;
import com.jaymoskingdoms.nightforms.NightForms;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01), on NPC vampires that only hunted and bit: "well they should [take the night's shapes], and the night
 * bleeder should be replaced with an MCA vampire, that hunts periodically in the same way and adopts all other behaviors".
 * <p>
 * <b>The night's shapes, for every vampire villager or folk</b> ({@link Vampires}), as a vampire player has them
 * ({@link NightForms}, {@link com.jaymoskingdoms.nightforms.NightGaze}):
 * <ul>
 * <li><b>Bat</b>: any of them, not the Elder alone, flies to prey a way off and flies from a scene it runs from
 * ({@link Vampires}' flight).</li>
 * <li><b>Mist</b> ({@link #MIST_TICKS}): hurt as it runs, it goes to mist: nothing can hurt it and it hurts nothing, a
 * drifting red-black haze where it was, and it takes its own shape again away from there.</li>
 * <li><b>The stare</b>: its eyes fixed on a weaker-willed person it hunts ({@link #STARE_RANGE}), they walk to it
 * ({@link #STARE_TICKS}), a thread of red between their eyes.</li>
 * <li><b>The gaze</b>: on someone fighting it a way off, the blood-red beam from both eyes (Powers' FrostBeam, a vampire
 * player's eye laser), for {@link #GAZE_TICKS}.</li>
 * <li><b>The colony</b>: a swarm of bats lifts the one fighting it and drops it ({@link NightForms#npcColony}).</li>
 * </ul>
 * <p>
 * <b>The Night Bleeder is a person now.</b> Wherever one would come (out of the dark, in a raid's last waves, falling on a
 * new moon, from its egg), with MCA it is an MCA stranger instead, a feeder vampire ({@link #BLEEDER_TAG}) who hunts every
 * night until it has fed as the others do, and who keeps the Bleeder's ways: its bite carries the plague and heals it, in a
 * fight it calls up vampire bats and is gone from sight a moment, it leaps at prey a way off, the sun burns it and it runs
 * for shade unless it's fighting, a wooden blade hurts it badly ({@link NightBleeder#WOOD_FACTOR}), and brought down by
 * anything but a critical hit it breaks into a Blightwing that flies, and half a minute later is itself again.
 * <p>
 * Andy, on what wasn't carried over: the spyglass, "give it to them", and raids, "why not?". So <b>through a spyglass it
 * isn't there</b> ({@link #SCOPE_UNSEEN}, synced; the client's BleederScopeMixin), and <b>one that comes in a raid's last
 * waves is one of the raid</b> ({@link #raidOf}): the raiders and it never go for each other ({@link #raidSpares}), the
 * raid's bar and its count of raiders left take it in, and the raid isn't won while it stands (RaidVampireMixin). It leaves
 * the raid, as a raider does, when it strays too far from the town or the raid is over. A server restart forgets which
 * raid it was with (it hunts on as a Bleeder).
 */
public final class NpcVampires {
	/** On a vampire villager who came as a Night Bleeder. */
	public static final String BLEEDER_TAG = "jaymoskingdoms_night_bleeder";
	/** A Bleeder villager, for every client: unseen through a spyglass. Saved. */
	public static final AttachmentType<Boolean> SCOPE_UNSEEN = AttachmentRegistry.create(JaymosKingdoms.id("night_bleeder"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** A Bleeder villager in a raid leaves it this far (squared) from the raid's town, as a raider does. */
	static final double RAID_STRAY_SQR = Raid.RAID_REMOVAL_THRESHOLD_SQR;
	/** The mist: how long (ticks), how long before the next, its colour. */
	static final int MIST_TICKS = 100, MIST_COOLDOWN = 600, MIST_COLOUR = 0x3A0A14;
	/** The stare: how far, from how near on it's not needed, how long the held walk to it, how often. */
	static final double STARE_RANGE = 14.0, STARE_NEAR = 3.0;
	static final int STARE_TICKS = 60, STARE_COOLDOWN = 300;
	static final float STARE_SPEED = 0.6F;
	/** The gaze: from how far to how far, how long, how often. */
	static final double GAZE_MIN = 3.5, GAZE_RANGE = 20.0;
	static final int GAZE_TICKS = 20, GAZE_COOLDOWN = 240;
	/** The colony: how near the one fighting it must be, and how often. */
	static final double COLONY_RANGE = 14.0;
	static final int COLONY_COOLDOWN = 700;
	/** A Bleeder in the sun: how long it burns (seconds), how often it's looked over (ticks); how far it looks for shade. */
	static final int SUN_BURN = 3, SUN_EVERY = 20, SHADE_TRIES = 10;
	/** A Bleeder with no player within this (blocks) for this long (ticks) is gone, as a monster would be. */
	static final double BLEEDER_ALONE = 128.0;
	static final int BLEEDER_ALONE_TICKS = 6000;

	private static final Map<UUID, Long> MIST = new HashMap<>();
	private static final Map<String, Long> READY = new HashMap<>();
	private static final Map<UUID, Long> ALONE = new HashMap<>();

	/** A Bleeder villager broken into its Blightwing: the body (hidden, carried with it) and the wing. */
	private record Broken(PathfinderMob body, Blightwing wing) {
	}

	private static final Map<UUID, Broken> BROKEN = new HashMap<>();
	/** Night Bleeders come into the world, to be swapped for people at the end of the tick. */
	private static final List<NightBleeder> ARRIVING = new ArrayList<>();
	/** The held: whose stare, and until when. */
	private record Held(PathfinderMob vampire, long until) {
	}

	private static final Map<Villager, Held> HELD = new HashMap<>();
	/** The Bleeders loaded now. */
	private static final java.util.Set<PathfinderMob> BLEEDERS = new java.util.HashSet<>();
	/** Bleeder villagers who came with a raid, by raid. */
	private static final Map<Raid, java.util.Set<PathfinderMob>> RAIDING = new WeakHashMap<>();

	private NpcVampires() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof NightBleeder bleeder && McaCompat.LOADED) {
				ARRIVING.add(bleeder);
			} else if (entity instanceof PathfinderMob mob && mob.entityTags().contains(BLEEDER_TAG)) {
				BLEEDERS.add(mob);
				if (!Boolean.TRUE.equals(mob.getAttached(SCOPE_UNSEEN))) {
					mob.setAttached(SCOPE_UNSEEN, true);
				}
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(NpcVampires::allowDamage);
		ServerTickEvents.END_SERVER_TICK.register(NpcVampires::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Broken b : new ArrayList<>(BROKEN.values())) {
				mend(b, false);
			}
			for (UUID id : new ArrayList<>(MIST.keySet())) {
				for (ServerLevel l : server.getAllLevels()) {
					if (l.getEntity(id) instanceof LivingEntity e) {
						e.setInvisible(false);
					}
				}
			}
			MIST.clear();
			READY.clear();
			ALONE.clear();
			ARRIVING.clear();
			HELD.clear();
			BLEEDERS.clear();
			RAIDING.clear();
		});
	}

	// ---- who -------------------------------------------------------------------------------------------------------------

	/** A vampire villager who came as a Night Bleeder. */
	public static boolean bleeder(Entity e) {
		return e.entityTags().contains(BLEEDER_TAG) && Vampires.isVampire(e);
	}

	/** How many Bleeders, of either kind, are within {@code range} of {@code at} (for the new moon's cap). */
	public static int bleeders(ServerLevel level, Vec3 at, double range) {
		return level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(range),
			e -> e.isAlive() && (e instanceof NightBleeder || bleeder(e)) || e instanceof Blightwing).size();
	}

	/** In mist now: nothing hurts it and it hurts nothing. */
	public static boolean misted(Entity e) {
		return MIST.containsKey(e.getUUID());
	}

	private static boolean ready(Entity e, String what, long now) {
		return READY.getOrDefault(e.getUUID() + what, 0L) <= now;
	}

	private static void cool(Entity e, String what, long until) {
		READY.put(e.getUUID() + what, until);
	}

	// ---- the hunt (from Vampires' night step) ------------------------------------------------------------------------

	/**
	 * A vampire on the hunt, each look ({@link Vampires}' night step): the stare on {@code prey}; and on whoever fights
	 * it ({@code foe}), the gaze, the colony, and a Bleeder's bats and leap.
	 */
	static void hunting(ServerLevel level, PathfinderMob mob, LivingEntity prey, @Nullable LivingEntity foe, long now) {
		if (misted(mob)) {
			return;
		}
		double d = mob.distanceTo(prey);
		boolean seen = mob.hasLineOfSight(prey);
		if (prey instanceof Villager held && foe != prey && Vampires.person(prey) && d > STARE_NEAR && d <= STARE_RANGE && seen
			&& ready(mob, "stare", now) && held.getHealth() < mob.getHealth()) {
			stare(level, mob, held, now);
		}
		LivingEntity fighting = foe != null ? foe : mob.getTarget();
		if (fighting == null || !fighting.isAlive()) {
			return;
		}
		double f = mob.distanceTo(fighting);
		boolean sees = mob.hasLineOfSight(fighting);
		if (sees && f >= GAZE_MIN && f <= GAZE_RANGE && ready(mob, "gaze", now) && PowersCompat.npcBeam(mob, fighting, true, GAZE_TICKS, false)) {
			cool(mob, "gaze", now + GAZE_COOLDOWN);
			return;
		}
		if (sees && f <= COLONY_RANGE && ready(mob, "colony", now) && !BossBars.boss(fighting) && NightForms.npcColony(level, mob, fighting)) {
			cool(mob, "colony", now + COLONY_COOLDOWN);
			return;
		}
		if (bleeder(mob)) {
			bleederFight(level, mob, fighting, now);
		}
	}

	/** The stare: {@code held} walks to {@code mob}, a red thread between their eyes. */
	private static void stare(ServerLevel level, PathfinderMob mob, Villager held, long now) {
		cool(mob, "stare", now + STARE_COOLDOWN);
		HELD.put(held, new Held(mob, now + STARE_TICKS));
		Fx.stroke(level, mob.getEyePosition(), held.getEyePosition(), 0.04F, NightForms.BLOOD);
		level.playSound(null, mob.getX(), mob.getEyeY(), mob.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.HOSTILE, 0.6F, 0.6F);
	}

	/** A Bleeder in a fight: its bats out of its cloak (and it's gone from sight a moment), and its leap at one a way off. */
	private static void bleederFight(ServerLevel level, PathfinderMob mob, LivingEntity foe, long now) {
		double d = mob.distanceTo(foe);
		if (ready(mob, "bats", now) && mob.hasLineOfSight(foe) && d < 16.0) {
			cool(mob, "bats", now + NightBleeder.BATS_EVERY + mob.getRandom().nextInt(NightBleeder.BATS_EVERY / 2));
			int n = Mth.nextInt(mob.getRandom(), NightBleeder.BATS_MIN, NightBleeder.BATS_MAX);
			for (int i = 0; i < n; i++) {
				VampireBat bat = Nightfall.VAMPIRE_BAT.create(level, EntitySpawnReason.MOB_SUMMONED);
				if (bat == null) {
					continue;
				}
				bat.snapTo(mob.getX() + mob.getRandom().nextGaussian() * 0.6, mob.getY(0.7), mob.getZ() + mob.getRandom().nextGaussian() * 0.6,
					mob.getRandom().nextFloat() * 360.0F, 0.0F);
				bat.summoned(foe);
				level.addFreshEntity(bat);
			}
			mob.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, NightBleeder.VANISH_TICKS, 0, false, false));
			level.sendParticles(ParticleTypes.LARGE_SMOKE, mob.getX(), mob.getY(0.6), mob.getZ(), 16, 0.4, 0.6, 0.4, 0.02);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BAT_TAKEOFF, SoundSource.HOSTILE, 1.0F, 0.7F);
			return;
		}
		if (ready(mob, "leap", now) && mob.onGround() && d > NightBleeder.DASH_FROM && d < NightBleeder.DASH_TO && mob.hasLineOfSight(foe)) {
			cool(mob, "leap", now + NightBleeder.DASH_EVERY + mob.getRandom().nextInt(NightBleeder.DASH_EVERY));
			Vec3 to = foe.position().subtract(mob.position());
			double flat = Math.sqrt(to.x * to.x + to.z * to.z);
			double reach = Math.max(0.0, flat - NightBleeder.DASH_SHORT);
			Vec3 dir = new Vec3(to.x / flat, 0.0, to.z / flat);
			mob.setDeltaMovement(dir.scale(0.25 + reach * 0.11).add(0.0, 0.42, 0.0));
			mob.needsSync = true;
			level.sendParticles(ParticleTypes.SMOKE, mob.getX(), mob.getY(0.3), mob.getZ(), 8, 0.2, 0.1, 0.2, 0.02);
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PHANTOM_FLAP, SoundSource.HOSTILE, 0.8F, 1.3F);
		}
	}

	/** A Bleeder's bite (from Vampires' strike, once it has drunk): the plague in them, and it's mended a little more. */
	static void bit(ServerLevel level, PathfinderMob mob, LivingEntity prey) {
		if (!bleeder(mob)) {
			return;
		}
		mob.heal(NightBleeder.BITE_HEAL);
		Nightfall.bite(prey, NightBleeder.ATROPHY_TICKS);
		level.sendParticles(Nightfall.blood(), prey.getX(), prey.getY(0.7), prey.getZ(), 6, 0.2, 0.2, 0.2, 0.0);
	}

	/** A Bleeder's weakness, on top of a vampire's: a wooden blade. For {@link Vampires#weakness}. */
	static float wood(LivingEntity self, DamageSource source, float amount) {
		return bleeder(self) && Nightfall.wooden(source) ? amount * NightBleeder.WOOD_FACTOR : amount;
	}

	// ---- the mist ----------------------------------------------------------------------------------------------------

	/** Hurt as it runs ({@link Vampires}' flight from a scene): it goes to mist, if it can. True if it did. */
	static boolean mist(ServerLevel level, PathfinderMob mob, long now) {
		if (misted(mob) || !ready(mob, "mist", now) || mob.tickCount - mob.getLastHurtByMobTimestamp() > 40) {
			return false;
		}
		MIST.put(mob.getUUID(), now + MIST_TICKS);
		cool(mob, "mist", now + MIST_TICKS + MIST_COOLDOWN);
		mob.setInvisible(true);
		mob.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, MIST_TICKS, 1, false, false));
		shakeOff(level, mob);
		level.sendParticles(Fx.miasma(MIST_COLOUR, 1.6F), mob.getX(), mob.getY(0.5), mob.getZ(), 40, 0.4, 0.8, 0.4, 0.02);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.8F, 0.5F);
		return true;
	}

	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		if (misted(entity) || BROKEN.containsKey(entity.getUUID()) || source.getEntity() != null && misted(source.getEntity())) {
			return false;
		}
		if (amount >= entity.getHealth() && entity instanceof PathfinderMob mob && bleeder(mob) && !NightBleeder.critical(source)
			&& entity.level() instanceof ServerLevel level) {
			breakUp(level, mob);
			return false;
		}
		return true;
	}

	// ---- the Bleeder broken into its Blightwing ----------------------------------------------------------------------

	/** Brought down: it breaks into a Blightwing that flies off; its own body goes with it, unseen, till it's itself again. */
	private static void breakUp(ServerLevel level, PathfinderMob body) {
		Blightwing wing = Nightfall.BLIGHTWING.create(level, EntitySpawnReason.CONVERSION);
		if (wing == null) {
			return;
		}
		wing.snapTo(body.getX(), body.getY(0.5), body.getZ(), body.getYRot(), 0.0F);
		wing.setVariant(body.getRandom().nextInt(NightBleeder.VARIANTS));
		wing.setCustomName(body.getName());
		wing.setCustomNameVisible(false);
		wing.setPersistenceRequired();
		wing.setDeltaMovement(0.0, 0.4, 0.0);
		BROKEN.put(body.getUUID(), new Broken(body, wing));
		level.addFreshEntity(wing);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, body.getX(), body.getY(0.5), body.getZ(), 30, 0.4, 0.8, 0.4, 0.04);
		level.sendParticles(Nightfall.blood(), body.getX(), body.getY(0.5), body.getZ(), 12, 0.3, 0.5, 0.3, 0.0);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.BAT_TAKEOFF, SoundSource.HOSTILE, 1.4F, 0.5F);
		shakeOff(level, body);
		Vampires.release(body);
		body.setInvisible(true);
		body.setNoGravity(true);
		body.noPhysics = true;
		body.setNoAi(true);
	}

	/** Itself again where the wing is, at half its health; or, the wing killed, dead with it. */
	private static void mend(Broken b, boolean wingDied) {
		BROKEN.remove(b.body().getUUID());
		PathfinderMob body = b.body();
		body.setInvisible(false);
		body.setNoGravity(false);
		body.noPhysics = false;
		body.setNoAi(false);
		body.fallDistance = 0.0;
		if (body.isRemoved() || !(body.level() instanceof ServerLevel level)) {
			return;
		}
		if (wingDied) {
			body.kill(level);
			return;
		}
		Vec3 at = Nightfall.ground(level, b.wing().isRemoved() ? body.position() : b.wing().position());
		Attention.carry(() -> body.teleportTo(at.x, at.y, at.z));
		body.setHealth(Math.max(1.0F, body.getMaxHealth() * Blightwing.RETURN_HEALTH));
		if (!b.wing().isRemoved()) {
			b.wing().discard();
		}
		level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.0, at.z, 30, 0.4, 0.8, 0.4, 0.03);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.HOSTILE, 1.0F, 0.6F);
	}

	// ---- every tick --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!ARRIVING.isEmpty()) {
			List<NightBleeder> arriving = new ArrayList<>(ARRIVING);
			ARRIVING.clear();
			for (NightBleeder b : arriving) {
				replace(b);
			}
		}
		for (Broken b : new ArrayList<>(BROKEN.values())) {
			Blightwing wing = b.wing();
			if (wing.isRemoved() || !wing.isAlive()) {
				// (the wing lands of itself in time and is gone; killed, it's the end of them)
				mend(b, !wing.isAlive() && wing.isDeadOrDying());
				continue;
			}
			if (wing.tickCount >= Blightwing.RETURN_TICKS - 2) {
				mend(b, false);
				continue;
			}
			b.body().setPos(wing.getX(), wing.getY() - 0.5, wing.getZ());
			b.body().setDeltaMovement(Vec3.ZERO);
		}
		for (Map.Entry<UUID, Long> e : new ArrayList<>(MIST.entrySet())) {
			LivingEntity mob = find(server, e.getKey());
			if (mob == null || !mob.isAlive() || !(mob.level() instanceof ServerLevel level) || level.getGameTime() >= e.getValue()) {
				MIST.remove(e.getKey());
				if (mob != null) {
					mob.setInvisible(false);
					if (mob.level() instanceof ServerLevel level) {
						level.sendParticles(Fx.miasma(MIST_COLOUR, 1.2F), mob.getX(), mob.getY(0.5), mob.getZ(), 24, 0.3, 0.7, 0.3, 0.02);
					}
				}
				continue;
			}
			if (level.getGameTime() % 2 == 0) {
				level.sendParticles(Fx.miasma(MIST_COLOUR, 1.4F), mob.getX(), mob.getY(0.5), mob.getZ(), 6, 0.45, 0.7, 0.45, 0.01);
			}
		}
		if (!HELD.isEmpty()) {
			for (Map.Entry<Villager, Held> e : new ArrayList<>(HELD.entrySet())) {
				Villager held = e.getKey();
				PathfinderMob vampire = e.getValue().vampire();
				if (!held.isAlive() || !vampire.isAlive() || held.level().getGameTime() >= e.getValue().until() || held.distanceTo(vampire) <= 1.8F) {
					HELD.remove(held);
					continue;
				}
				BehaviorUtils.setWalkAndLookTargetMemories(held, new EntityTracker(vampire, true), STARE_SPEED, 1);
				if (held.level() instanceof ServerLevel level && level.getGameTime() % 10 == 0) {
					Fx.stroke(level, vampire.getEyePosition(), held.getEyePosition(), 0.03F, NightForms.BLOOD);
				}
			}
		}
		if (server.getTickCount() % SUN_EVERY == 0 && !RAIDING.isEmpty()) {
			for (Map.Entry<Raid, java.util.Set<PathfinderMob>> e : new ArrayList<>(RAIDING.entrySet())) {
				Raid raid = e.getKey();
				e.getValue().removeIf(m -> m.isRemoved() || !m.isAlive() || raid.isOver()
					|| m.blockPosition().distSqr(raid.getCenter()) >= RAID_STRAY_SQR);
				if (e.getValue().isEmpty()) {
					RAIDING.remove(raid);
				}
			}
		}
		if (server.getTickCount() % SUN_EVERY == 0 && !BLEEDERS.isEmpty()) {
			for (PathfinderMob mob : new ArrayList<>(BLEEDERS)) {
				if (mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
					BLEEDERS.remove(mob);
					ALONE.remove(mob.getUUID());
					continue;
				}
				if (bleeder(mob) && !BROKEN.containsKey(mob.getUUID())) {
					bleederStep(level, mob);
				}
			}
		}
	}

	/** The raid a Bleeder villager came with, while it's still one of it. */
	static @Nullable Raid raidOf(Entity e) {
		if (RAIDING.isEmpty() || !(e instanceof PathfinderMob mob)) {
			return null;
		}
		for (Map.Entry<Raid, java.util.Set<PathfinderMob>> r : RAIDING.entrySet()) {
			if (r.getValue().contains(mob)) {
				return r.getKey();
			}
		}
		return null;
	}

	/** A raider and a Bleeder villager in a raid don't go for each other (ThrallTargetMixin). */
	public static boolean raidSpares(LivingEntity attacker, LivingEntity target) {
		return !RAIDING.isEmpty() && (attacker instanceof Raider && raidOf(target) != null || target instanceof Raider && raidOf(attacker) != null);
	}

	/** How many Bleeder villagers still stand in this raid (RaidVampireMixin adds them to its raiders left). */
	public static int raidCount(Raid raid) {
		java.util.Set<PathfinderMob> in = RAIDING.get(raid);
		if (in == null) {
			return 0;
		}
		int n = 0;
		for (PathfinderMob m : in) {
			if (m.isAlive() && !m.isRemoved()) {
				n++;
			}
		}
		return n;
	}

	/** Their health together, for the raid's bar. */
	public static float raidHealth(Raid raid) {
		java.util.Set<PathfinderMob> in = RAIDING.get(raid);
		if (in == null) {
			return 0.0F;
		}
		float h = 0.0F;
		for (PathfinderMob m : in) {
			if (m.isAlive() && !m.isRemoved()) {
				h += m.getHealth();
			}
		}
		return h;
	}

	/** Whoever has {@code mob} for a target near it loses it (nothing there to strike). */
	private static void shakeOff(ServerLevel level, LivingEntity mob) {
		for (Mob m : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(32.0), m -> m != mob)) {
			Downed.letGo(m, mob);
		}
	}

	private static @Nullable LivingEntity find(MinecraftServer server, UUID id) {
		for (ServerLevel l : server.getAllLevels()) {
			if (l.getEntity(id) instanceof LivingEntity e) {
				return e;
			}
		}
		return null;
	}

	/** Each second: a Bleeder in the sun burns and runs for shade unless it's fighting; left with nobody near long, it's gone. */
	private static void bleederStep(ServerLevel level, PathfinderMob mob) {
		long now = level.getGameTime();
		if (level.getNearestPlayer(mob, BLEEDER_ALONE) == null) {
			long since = ALONE.computeIfAbsent(mob.getUUID(), k -> now);
			if (now - since > BLEEDER_ALONE_TICKS) {
				ALONE.remove(mob.getUUID());
				mob.discard();
				return;
			}
		} else {
			ALONE.remove(mob.getUUID());
		}
		boolean fighting = mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < 100;
		if (!level.isBrightOutside() || !level.canSeeSky(mob.blockPosition().above()) || mob.isInWaterOrRain()) {
			return;
		}
		mob.igniteForSeconds(SUN_BURN);
		if (fighting) {
			return;
		}
		Vec3 best = null;
		for (int i = 0; i < SHADE_TRIES && best == null; i++) {
			Vec3 to = LandRandomPos.getPos(mob, 10, 4);
			if (to != null && !level.canSeeSky(BlockPos.containing(to).above())) {
				best = to;
			}
		}
		if (best == null) {
			return;
		}
		if (mob instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, new BlockPosTracker(BlockPos.containing(best)), 0.9F, 0);
		} else {
			mob.getNavigation().moveTo(best.x, best.y, best.z, 1.35);
		}
	}

	/**
	 * A Night Bleeder came into the world: with MCA, it's a person instead, a stranger who is a feeder vampire with the
	 * Bleeder's ways, where it stood (with whatever was on it: a new moon's slow fall, a raid's fire ward). A Bleeder that
	 * is a broken one's Blightwing landing is only gone (the body is itself again, {@link #mend}).
	 */
	private static void replace(NightBleeder bleeder) {
		if (bleeder.isRemoved() || !(bleeder.level() instanceof ServerLevel level)) {
			return;
		}
		for (Broken b : BROKEN.values()) {
			if (b.wing().level() == level && b.wing().distanceToSqr(bleeder) < 16.0) {
				bleeder.discard();
				return;
			}
		}
		Villager v = McaCompat.visitor(level, bleeder.position(), null, false);
		if (v == null) {
			return;
		}
		v.snapTo(bleeder.getX(), bleeder.getY(), bleeder.getZ(), bleeder.getYRot(), 0.0F);
		v.addTag(BLEEDER_TAG);
		v.setAttached(SCOPE_UNSEEN, true);
		BLEEDERS.add(v);
		Raid raid = bleeder.getCurrentRaid();
		if (raid != null && !raid.isOver()) {
			RAIDING.computeIfAbsent(raid, r -> new java.util.HashSet<>()).add(v);
			// (the raid counted the Bleeder's health when it joined; it counts the person's from now on)
			((com.jaymoskingdoms.mixin.RaidAccessor)raid).jaymoskingdoms$setTotalHealth(Math.max(0.0F, raid.getTotalHealth() - bleeder.getHealth()) + v.getMaxHealth());
		}
		Vampires.turn(level, v, Vampires.Kind.FEEDER);
		for (MobEffectInstance effect : bleeder.getActiveEffects()) {
			v.addEffect(new MobEffectInstance(effect));
		}
		if (bleeder.hasCustomName()) {
			v.setCustomName(bleeder.getCustomName());
		}
		bleeder.discard();
	}
}
