package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.Deeds;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Frights;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Restoration;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.TownTrades;
import com.jaymoskingdoms.Wayfarers;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Reaper-risen who come back as themselves (Andy's Traveller NPC picks, docs/TravellerNPCs-Plan.md, patch 4; answer 4 of
 * 2026-12-06: "the raised come back Reaper-risen but themselves"). The Necromancer ({@link WayfarerNecromancer}) raises a
 * person from their body, and they get up as who they were: their name, memories, likes, home, work and friends, from the
 * body's own saved self (as the Druid's green return rebuilds it, {@link GreenReturn}). But they are the Reaper's now:
 * <ul>
 * <li><b>Pale</b> (MCA's skin drained of colour) and trailing the Reaper's <b>black smoke</b> ({@link Reaper#SMOKE}) for
 * as long as they walk.</li>
 * <li>They <b>don't age</b> ({@link OldAge#step} passes them by).</li>
 * <li><b>Folk are uneasy</b> about them for {@link #UNEASY_DAYS} days after they rise (Andy's answer n6, 2026-12-08): anyone
 * who sees one near steps back with a wary look and a word, once each.</li>
 * <li><b>Clerics</b> won't treat them, and more (Andy's note on n6: "Clerics will start and realize what exactly they are
 * dealing with, then panic and kick you out"): a cleric or healer who sees one starts, says so, then panics, shoves out
 * whoever's in reach, runs, and won't treat any player who came with it for the rest of the day
 * ({@link #turnedOut}).</li>
 * </ul>
 * Each may be raised again if they die again, the price doubling each time ({@link #times}; Andy's answer n5).
 */
public final class RisenSelves {
	// ===== the knobs ================================================================================================
	/** Days after rising that folk are uneasy about them. */
	static final int UNEASY_DAYS = 3;
	/** How near a villager must see one to be uneasy, and a cleric to take fright (blocks). */
	static final double UNEASY_RANGE = 8.0, CLERIC_SEES = 10.0;
	/** How far round the risen a cleric turns players out (blocks), how near the cleric to be shoved, and how hard. */
	static final double TURN_OUT_RANGE = 12.0, SHOVE_RANGE = 4.0, SHOVE = 0.9;
	/** Ticks between a cleric's start and their panic. */
	static final int PANIC_AFTER = 30;
	/** Share of their health the risen get up with. */
	static final float HEALTH_SHARE = 0.5F;
	/** Lines each moment has ({@code risen.jaymoskingdoms.<moment>.<n>}). */
	static final int UNEASY_LINES = 6, START_LINES = 3, PANIC_LINES = 3, OUT_LINES = 3;
	// ================================================================================================================

	/** How many times this one has been raised (kept on the body, so with it through death to the corpse and back). */
	static final AttachmentType<Integer> TIMES = AttachmentRegistry.create(JaymosKingdoms.id("risen_self_times"),
		builder -> builder.persistent(Codec.INT));
	/** Who walks risen in this world, by id → when they rose (game time). Kept on the Overworld. */
	static final AttachmentType<Map<String, Long>> RISEN = AttachmentRegistry.create(JaymosKingdoms.id("risen_selves"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	static final String TAG = "jaymoskingdoms.risen_self";

	/** "villager|risen" who have shown unease already (not kept: a reload lets them be uneasy once more). */
	private static final Set<String> UNEASY = new HashSet<>();
	/** "cleric|risen|day" who have taken fright already. */
	private static final Set<String> FRIGHTENED = new HashSet<>();
	/** A cleric's fright under way: the risen they saw, and when they panic. */
	private record Fright(UUID cleric, UUID risen, long panicAt) {
	}

	private static final Map<UUID, Fright> STARTLED = new HashMap<>();
	/** player → the day they were turned out by clerics. */
	private static final Map<UUID, Long> TURNED_OUT = new HashMap<>();

	private RisenSelves() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(RisenSelves::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			UNEASY.clear();
			FRIGHTENED.clear();
			STARTLED.clear();
			TURNED_OUT.clear();
		});
		// (dead again: off the list till they're raised again; their count stays on the body)
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.entityTags().contains(TAG) && entity.level() instanceof ServerLevel level) {
				ServerLevel home = Factions.level(level.getServer());
				Map<String, Long> m = new HashMap<>(home.getAttachedOrElse(RISEN, Map.of()));
				if (m.remove(entity.getUUID().toString()) != null) {
					home.setAttached(RISEN, Map.copyOf(m));
				}
			}
		});
	}

	/** {@code e} walks Reaper-risen as themselves. */
	public static boolean is(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	/** How many times the body's owner has been raised before (0: never). */
	public static int times(Entity corpse) {
		CompoundTag saved = KitchenCompat.lookTag(corpse);
		if (saved == null) {
			return 0;
		}
		// (the attachment as Fabric saves it on the body)
		return saved.getCompound("fabric:attachments").flatMap(a -> a.getInt(JaymosKingdoms.id("risen_self_times").toString())).orElse(0);
	}

	/** A person's body that can get up as themselves: a free body, head on, of a humanoid (never a player's, never a boss's). */
	public static boolean raisable(Entity corpse) {
		if (!KitchenCompat.isFreeCorpse(corpse) || KitchenCompat.isPlayerCorpse(corpse) || !KitchenCompat.headOn(corpse)
			|| KitchenCompat.lookTag(corpse) == null) {
			return false;
		}
		EntityType<?> type = KitchenCompat.sourceType(corpse);
		if (type == null || type == EntityTypes.PLAYER) {
			return false;
		}
		// (a humanoid that thinks for itself; made only to be looked at, never added)
		Entity probe = type.create(corpse.level(), EntitySpawnReason.MOB_SUMMONED);
		boolean person = probe != null && Temperaments.humanoid(probe);
		if (probe != null) {
			probe.discard();
		}
		return person;
	}

	/**
	 * The body gets up as who it was, Reaper-risen, and is gone; the one who got up, or null if it couldn't. {@code by} raised
	 * them (their colour in the smoke's first breath).
	 */
	public static @Nullable Mob raise(ServerLevel level, Entity corpse, LivingEntity by) {
		EntityType<?> type = KitchenCompat.sourceType(corpse);
		CompoundTag saved = KitchenCompat.lookTag(corpse);
		if (type == null || saved == null || !(type.create(level, EntitySpawnReason.MOB_SUMMONED) instanceof Mob mob)) {
			return null;
		}
		int before = times(corpse);
		CompoundTag look = saved.copy();
		UUID was = look.read("UUID", UUIDUtil.CODEC).orElse(null);
		for (String gone : new String[] {"UUID", "Health", "DeathTime", "HurtTime", "Pos", "Motion", "Rotation", "Passengers", "leash", "Fire", "Brain", "NoAI"}) {
			look.remove(gone);
		}
		try {
			mob.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess(), look));
		} catch (RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("A risen {} only partly loaded: {}", type, e.toString());
		}
		// the same one they were (a wayfarer's place in the world is kept by this id), unless it's taken
		mob.setUUID(was != null && level.getEntity(was) == null ? was : UUID.randomUUID());
		mob.entityTags().removeIf(t -> t.contains("downed"));
		mob.addTag(TAG);
		mob.setAttached(TIMES, before + 1);
		mob.snapTo(corpse.getX(), corpse.getY(), corpse.getZ(), corpse.getYRot(), 0.0F);
		mob.deathTime = 0;
		mob.hurtTime = 0;
		mob.clearFire();
		mob.setHealth(Math.max(1.0F, mob.getMaxHealth() * HEALTH_SHARE));
		mob.setPersistenceRequired();
		if (mob instanceof Villager v) {
			McaCompat.pale(v);
		}
		// (a wayfarer takes up their place in the world again before the body is added, or it would walk out of it; a body too
		// big to keep its whole saved self kept only its id, so they're known again by that)
		if (was != null) {
			Wayfarers.knownBy(level, mob, was);
		}
		Wayfarers.cameBack(level, mob);
		level.addFreshEntity(mob);
		corpse.discard();
		ServerLevel home = Factions.level(level.getServer());
		Map<String, Long> m = new HashMap<>(home.getAttachedOrElse(RISEN, Map.of()));
		m.put(mob.getUUID().toString(), level.getGameTime());
		home.setAttached(RISEN, Map.copyOf(m));
		Vec3 at = mob.position();
		level.sendParticles(Fx.miasma(Reaper.SMOKE, 1.8F), at.x, at.y + 0.8, at.z, 40, 0.4, 0.8, 0.4, 0.02);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL, at.x, at.y + 0.5, at.z, 16, 0.3, 0.5, 0.3, 0.03);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.NEUTRAL, 1.2F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.NEUTRAL, 0.8F, 0.6F);
		JaymosKingdoms.LOGGER.info("{} rises again, Reaper-risen, by {} (time {})", mob.getName().getString(), by.getName().getString(), before + 1);
		return mob;
	}

	// ---- while they walk ---------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		ServerLevel home = Factions.level(server);
		Map<String, Long> risen = home.getAttachedOrElse(RISEN, Map.of());
		if (!STARTLED.isEmpty()) {
			panics(home);
		}
		if (risen.isEmpty() || tick % 5 != 0) {
			return;
		}
		boolean second = tick % 20 == 0;
		long now = home.getGameTime();
		for (Map.Entry<String, Long> e : risen.entrySet()) {
			UUID id;
			try {
				id = UUID.fromString(e.getKey());
			} catch (IllegalArgumentException ex) {
				continue;
			}
			if (!(home.getEntity(id) instanceof Mob mob) || !mob.isAlive()) {
				continue;
			}
			// the black smoke, as the Reaper's risen trail it
			home.sendParticles(Fx.miasma(Reaper.SMOKE, 1.1F), mob.getX(), mob.getY() + mob.getBbHeight() * 0.55, mob.getZ(), 2,
				mob.getBbWidth() * 0.3, mob.getBbHeight() * 0.3, mob.getBbWidth() * 0.3, 0.005);
			if (second && home.getNearestPlayer(mob, 48.0) != null) {
				look(home, mob, now - e.getValue() < 24000L * UNEASY_DAYS, now);
			}
		}
	}

	/** Who sees {@code risen}: clerics take fright; while it's new, folk are uneasy. */
	private static void look(ServerLevel level, Mob risen, boolean fresh, long now) {
		long day = Deeds.today(level.getServer());
		for (Villager v : level.getEntitiesOfClass(Villager.class, risen.getBoundingBox().inflate(CLERIC_SEES),
			v -> v != risen && v.isAlive() && !v.isBaby() && !v.isSleeping() && !Downed.isDowned(v) && !is(v))) {
			if (!v.getSensing().hasLineOfSight(risen)) {
				continue;
			}
			if (Restoration.cleric(v) || TownTrades.healer(v)) {
				if (FRIGHTENED.add(v.getUUID() + "|" + risen.getUUID() + "|" + day)) {
					startle(level, v, risen, now);
				}
			} else if (fresh && v.distanceTo(risen) <= UNEASY_RANGE && UNEASY.add(v.getUUID() + "|" + risen.getUUID())) {
				uneasy(level, v, risen);
			}
		}
	}

	/** A villager steps back from one newly risen, with a wary look and a word. */
	private static void uneasy(ServerLevel level, Villager v, Mob risen) {
		v.getLookControl().setLookAt(risen);
		Vec3 away = v.position().subtract(risen.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() > 1.0E-4) {
			away = away.normalize().scale(2.5);
			v.getNavigation().moveTo(v.getX() + away.x, v.getY(), v.getZ() + away.z, 0.6);
		}
		Speech.say(level, v, Component.translatable("risen.jaymoskingdoms.uneasy." + level.getRandom().nextInt(UNEASY_LINES), risen.getName()),
			Speech.WHITE, UNEASY_RANGE + 4.0);
	}

	/** A cleric sees what it is: a start, and a word; the panic comes a moment later ({@link #panics}). */
	private static void startle(ServerLevel level, Villager cleric, Mob risen, long now) {
		cleric.getNavigation().stop();
		cleric.getLookControl().setLookAt(risen);
		// (the start: a little jump, as from a fright)
		cleric.setDeltaMovement(cleric.getDeltaMovement().add(0.0, 0.32, 0.0));
		cleric.syncVelocity = true;
		level.playSound(null, cleric.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.3F);
		Speech.say(level, cleric, Component.translatable("risen.jaymoskingdoms.cleric.start." + level.getRandom().nextInt(START_LINES)),
			Speech.WHITE, CLERIC_SEES + 6.0);
		STARTLED.put(cleric.getUUID(), new Fright(cleric.getUUID(), risen.getUUID(), now + PANIC_AFTER));
	}

	/** Clerics whose start is past panic: shove out whoever's near, cry out, turn the players out, and run. */
	private static void panics(ServerLevel level) {
		long now = level.getGameTime();
		long day = Deeds.today(level.getServer());
		STARTLED.values().removeIf(f -> {
			if (now < f.panicAt()) {
				return false;
			}
			if (level.getEntity(f.cleric()) instanceof Villager cleric && cleric.isAlive() && level.getEntity(f.risen()) instanceof Mob risen) {
				Speech.say(level, cleric, Component.translatable("risen.jaymoskingdoms.cleric.panic." + level.getRandom().nextInt(PANIC_LINES)),
					Speech.RED, CLERIC_SEES + 8.0);
				level.playSound(null, cleric.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.2F, 1.4F);
				for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, cleric.getBoundingBox().inflate(SHOVE_RANGE),
					e -> e == risen || e instanceof ServerPlayer)) {
					// (out with you: a shove away from them)
					Vec3 out = near.position().subtract(cleric.position()).multiply(1.0, 0.0, 1.0);
					if (out.lengthSqr() < 1.0E-4) {
						out = cleric.getLookAngle().multiply(1.0, 0.0, 1.0);
					}
					out = out.normalize().scale(SHOVE);
					near.setDeltaMovement(near.getDeltaMovement().add(out.x, 0.25, out.z));
					near.syncVelocity = true;
				}
				for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, risen.getBoundingBox().inflate(TURN_OUT_RANGE),
					p -> !p.isSpectator())) {
					TURNED_OUT.put(player.getUUID(), day);
					Speech.sayTo(level, cleric, player, Component.translatable("risen.jaymoskingdoms.cleric.out." + level.getRandom().nextInt(OUT_LINES)),
						Speech.RED);
				}
				Frights.scare(level, cleric, risen.position());
			}
			return true;
		});
	}

	/** {@code player} was turned out by a cleric today for bringing one of the risen: no healer's services for them. */
	public static boolean turnedOut(ServerPlayer player) {
		Long day = TURNED_OUT.get(player.getUUID());
		return day != null && day == Deeds.today(player.level().getServer());
	}
}
