package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * Dege's implant picks (2026-12-13): the steam towns' chrome, worn ("folk: many") and overdone ("villfever: yes").
 * <ul>
 * <li><b>Who wears parts</b>: steam town folk ({@link #STEAM_FOLK} of them), their guards ({@link #STEAM_GUARD}), now and then a
 * realm's guard elsewhere ({@link #GUARD}), the Cloud Sea's illager raiders ({@link #RAIDER}, {@link SkyFleets}) and the sky
 * pirates ({@link #PIRATE}, {@link SkyPirates}). Each is looked at once, as they first load ({@link #ROLLED}); their parts
 * are Jaymo's Powers' brass implants ({@code Implants.fitNpc}), drawn on their bodies and cut out of them as a player's are.</li>
 * <li><b>Over-fitted</b>: some carry more strain than a body takes ({@link #OVERFIT_FOLK}, {@link #OVERFIT_FIGHTER}). They twitch:
 * the head jerks, the gears tick, sparks spit, they stumble; a raider's or a pirate's arm lashes out at whoever stands close.</li>
 * <li><b>Talked about</b>: a smith or the Mad Tinkerer near you who sees a twitching one, or sees you over-fitted yourself,
 * says so ({@link #TALK_GAP}).</li>
 * </ul>
 * Nothing happens without Jaymo's Powers.
 */
public final class ChromedFolk {
	// ===== the knobs ================================================================================================
	/** The chance each kind of person wears parts. */
	static final float STEAM_FOLK = 0.25F, STEAM_GUARD = 0.5F, GUARD = 0.06F, RAIDER = 0.5F, PIRATE = 0.5F;
	/** The chance one who wears parts is over-fitted: townsfolk and guards, raiders and pirates. */
	static final float OVERFIT_FOLK = 0.15F, OVERFIT_FIGHTER = 0.35F;
	/** How often (ticks) the twitching are looked at, and the odds of each twitch on a look (1 in n). */
	static final int TWITCH_EVERY = 10, JERK_ODDS = 3, STUMBLE_ODDS = 20, LASH_ODDS = 30;
	/** A head jerk's most (degrees); a stumble's push; how near a lash reaches, and what it does. */
	static final float JERK = 45.0F, LASH = 3.0F;
	static final double STUMBLE = 0.25, LASH_REACH = 2.5;
	/** How often (ticks) smiths look for something to say; how near they must be to you, and to the one twitching. */
	static final int TALK_EVERY = 40;
	static final double TALK_NEAR = 8.0, SEEN = 12.0;
	/** A talker says it once in so long (ticks), and a player hears it once in so long. */
	static final int TALK_GAP = 2400, HEARD_GAP = 1200;
	/** How many of each line there are in the language file. */
	static final int LINES = 3;
	// ================================================================================================================

	/** Who's chrome: their kind's parts, finishes, and how likely they're over-fitted. */
	enum Kind {
		STEAM(List.of("eyepiece", "key", "blades", "mortar"), List.of("brass", "copper"), OVERFIT_FOLK),
		GUARD(List.of("eyepiece", "blades", "mortar"), List.of("black_iron", "brass"), OVERFIT_FOLK),
		RAIDER(List.of("blades", "mortar", "eyepiece", "key"), List.of("black_iron"), OVERFIT_FIGHTER),
		PIRATE(List.of("mortar", "eyepiece", "blades"), List.of("copper", "gilt", "brass"), OVERFIT_FIGHTER);

		final List<String> parts, finishes;
		final float overfit;

		Kind(List<String> parts, List<String> finishes, float overfit) {
			this.parts = parts;
			this.finishes = finishes;
			this.overfit = overfit;
		}
	}

	/** What an over-fitted one wears: past the body's limit (escapement 3 + blades 2 + mortar 2, and an eyepiece). */
	static final List<String> OVERFIT = List.of("escapement", "blades", "mortar", "eyepiece");

	/** On anyone who could wear parts: they've been looked at (and fitted or not), so they aren't again. */
	static final AttachmentType<Boolean> ROLLED = AttachmentRegistry.create(JaymosKingdoms.id("chrome_rolled"),
		builder -> builder.persistent(Codec.BOOL));

	/** The loaded who wear parts. */
	private static final Set<LivingEntity> CHROMED = Collections.newSetFromMap(new WeakHashMap<>());
	/** When each talker last spoke of it, and each player last heard it (game time). */
	private static final Map<UUID, Long> SPOKE = new HashMap<>(), HEARD = new HashMap<>();

	private static @Nullable MethodHandle fitNpc, kinds, strain, limit;
	private static boolean looked;

	private ChromedFolk() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity living && !(entity instanceof ServerPlayer) && lookUp()) {
				roll(level, living);
				if (!wears(living).isEmpty()) {
					CHROMED.add(living);
				}
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> CHROMED.remove(entity));
		ServerTickEvents.END_SERVER_TICK.register(ChromedFolk::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CHROMED.clear();
			SPOKE.clear();
			HEARD.clear();
		});
	}

	// ---- who's fitted -----------------------------------------------------------------------------------------------

	/** {@code living}'s kind of chrome as they first load, or null: no one who wears parts. */
	private static @Nullable Kind kindOf(ServerLevel level, LivingEntity living) {
		if (living instanceof Folk folk && Pirates.isPirate(folk) && SkyPirates.KIND.equals(Camps.kind(level.getServer(), folk.factionId()))) {
			return Kind.PIRATE;
		}
		boolean steam = (living instanceof Villager || living instanceof Folk) && SteamTowns.at(level, living.blockPosition()) != null;
		if (Downed.isGuard(living)) {
			return Kind.GUARD;
		}
		return steam && living instanceof Villager v && !v.isBaby() ? Kind.STEAM : null;
	}

	/** Looks {@code living} over once: fitted with parts, maybe, by their kind. */
	private static void roll(ServerLevel level, LivingEntity living) {
		if (living.hasAttached(ROLLED)) {
			return;
		}
		Kind kind = kindOf(level, living);
		if (kind == null) {
			return;
		}
		boolean steam = SteamTowns.at(level, living.blockPosition()) != null;
		float chance = switch (kind) {
			case STEAM -> STEAM_FOLK;
			case GUARD -> steam ? STEAM_GUARD : GUARD;
			case RAIDER -> RAIDER;
			case PIRATE -> PIRATE;
		};
		fit(living, kind, chance);
	}

	/** (From {@link SkyFleets}) A Cloud Sea raider just put aboard: maybe fitted, as one of the illagers' chromed. */
	static void raider(LivingEntity raider) {
		if (lookUp() && !raider.hasAttached(ROLLED)) {
			fit(raider, Kind.RAIDER, RAIDER);
			if (!wears(raider).isEmpty()) {
				CHROMED.add(raider);
			}
		}
	}

	private static void fit(LivingEntity living, Kind kind, float chance) {
		living.setAttached(ROLLED, true);
		RandomSource random = living.getRandom();
		if (random.nextFloat() >= chance) {
			return;
		}
		String finish = kind.finishes.get(random.nextInt(kind.finishes.size()));
		List<String> parts;
		if (random.nextFloat() < kind.overfit) {
			parts = OVERFIT;
		} else {
			List<String> pool = new ArrayList<>(kind.parts);
			Collections.shuffle(pool, new java.util.Random(random.nextLong()));
			parts = pool.subList(0, Math.min(pool.size(), 1 + random.nextInt(2)));
		}
		for (String part : parts) {
			try {
				fitNpc.invoke(living, part, finish);
			} catch (Throwable e) {
				return;
			}
		}
	}

	/** (Cogtail picks) Fits {@code part} in {@code finish} to {@code living} (no player), as their kind's parts go in. False without Powers. */
	static boolean fitPart(LivingEntity living, String part, String finish) {
		if (!lookUp()) {
			return false;
		}
		try {
			return (boolean)fitNpc.invoke(living, part, finish);
		} catch (Throwable e) {
			return false;
		}
	}

	/** The parts {@code living} wears (Powers' kind keys), none without Powers. */
	@SuppressWarnings("unchecked")
	static List<String> wears(LivingEntity living) {
		if (!lookUp()) {
			return List.of();
		}
		try {
			return (List<String>)kinds.invoke(living);
		} catch (Throwable e) {
			return List.of();
		}
	}

	/** Whether {@code living} carries more strain than their body takes (Powers' {@code Implants.strain} over its {@code limit}). */
	static boolean overFitted(LivingEntity living) {
		if (!lookUp()) {
			return false;
		}
		try {
			return (int)strain.invoke(living) > (int)limit.invoke(living);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- the twitching ----------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		if (now % TWITCH_EVERY == 0 && !CHROMED.isEmpty()) {
			for (LivingEntity living : List.copyOf(CHROMED)) {
				if (living.isAlive() && !living.isRemoved() && living.level() instanceof ServerLevel level && overFitted(living)) {
					twitch(level, living);
				}
			}
		}
		if (now % TALK_EVERY == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isAlive() && !player.isSpectator()) {
					talk(player);
				}
			}
		}
	}

	private static void twitch(ServerLevel level, LivingEntity living) {
		RandomSource random = living.getRandom();
		if (random.nextInt(JERK_ODDS) == 0) {
			// the head jerks, and the gears tick
			living.setYHeadRot(living.getYHeadRot() + (random.nextFloat() * 2.0F - 1.0F) * JERK);
			level.playSound(null, living.getX(), living.getEyeY(), living.getZ(), SoundEvents.NOTE_BLOCK_HAT, SoundSource.NEUTRAL, 0.35F,
				1.6F + random.nextFloat() * 0.4F);
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, living.getX(), living.getEyeY(), living.getZ(), 2, 0.15, 0.1, 0.15, 0.02);
		}
		if (random.nextInt(STUMBLE_ODDS) == 0 && living.onGround()) {
			// a leg gives a jolt
			double a = random.nextDouble() * Math.PI * 2.0;
			living.push(Math.cos(a) * STUMBLE, 0.1, Math.sin(a) * STUMBLE);
			living.needsSync = true;
			if (living instanceof Mob mob) {
				mob.getNavigation().stop();
			}
		}
		if (!(living instanceof Villager) && random.nextInt(LASH_ODDS) == 0) {
			// a fighter's arm lashes out at whoever stands close, friend or foe
			LivingEntity near = null;
			double best = LASH_REACH * LASH_REACH;
			for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, living.getBoundingBox().inflate(LASH_REACH),
				e -> e != living && e.isAlive() && !e.isSpectator())) {
				double d = other.distanceToSqr(living);
				if (d < best) {
					best = d;
					near = other;
				}
			}
			if (near != null) {
				living.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				near.hurtServer(level, level.damageSources().mobAttack(living), LASH);
			}
		}
	}

	// ---- talk of it -------------------------------------------------------------------------------------------------

	/** A smith or the Mad Tinkerer near {@code player} speaks of someone twitching, or of the player themselves. */
	private static void talk(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long heard = HEARD.get(player.getUUID());
		if (heard != null && now - heard < HEARD_GAP) {
			return;
		}
		for (LivingEntity talker : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(TALK_NEAR), ChromedFolk::talker)) {
			Long spoke = SPOKE.get(talker.getUUID());
			if (spoke != null && now - spoke < TALK_GAP || !talker.hasLineOfSight(player) || Frights.afraid(talker.getUUID())) {
				continue;
			}
			boolean you = overFitted(player);
			LivingEntity subject = you ? player : twitching(talker);
			if (subject == null) {
				continue;
			}
			if (talker instanceof Mob mob) {
				mob.getLookControl().setLookAt(subject, 30.0F, 30.0F);
			}
			String who = talker.entityTags().contains(TINKERER_TAG) ? "tinkerer" : "smith";
			Component line = Component.translatable("talk.jaymoskingdoms.gear_fever." + who + "." + (you ? "you" : "them") + "."
				+ (1 + level.getRandom().nextInt(LINES)));
			Speech.tell(level, talker, player, line, Speech.WHITE);
			SPOKE.put(talker.getUUID(), now);
			HEARD.put(player.getUUID(), now);
			return;
		}
	}

	/** The Mad Tinkerer's tag (Jaymo's Powers' and his townsman's). */
	static final String TINKERER_TAG = "jaymospowers_scientist";

	/** A grown smith awake and about, or the Mad Tinkerer. */
	private static boolean talker(LivingEntity e) {
		if (!e.isAlive() || e.isSleeping()) {
			return false;
		}
		if (e.entityTags().contains(TINKERER_TAG)) {
			return true;
		}
		if (!(e instanceof Villager v) || v.isBaby()) {
			return false;
		}
		Holder<VillagerProfession> trade = v.getVillagerData().profession();
		return trade.is(VillagerProfession.ARMORER) || trade.is(VillagerProfession.TOOLSMITH) || trade.is(VillagerProfession.WEAPONSMITH);
	}

	/** The nearest over-fitted one {@code talker} can see, or null. */
	private static @Nullable LivingEntity twitching(LivingEntity talker) {
		LivingEntity nearest = null;
		double best = SEEN * SEEN;
		for (LivingEntity living : CHROMED) {
			if (living == talker || !living.isAlive() || living.level() != talker.level()) {
				continue;
			}
			double d = living.distanceToSqr(talker);
			if (d < best && overFitted(living) && talker.hasLineOfSight(living)) {
				best = d;
				nearest = living;
			}
		}
		return nearest;
	}

	// ---- Jaymo's Powers ---------------------------------------------------------------------------------------------

	private static boolean lookUp() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> implants = Class.forName("com.jaymospowers.implant.Implants");
					MethodHandles.Lookup lookup = MethodHandles.publicLookup();
					fitNpc = lookup.findStatic(implants, "fitNpc", MethodType.methodType(boolean.class, LivingEntity.class, String.class, String.class));
					kinds = lookup.findStatic(implants, "kinds", MethodType.methodType(List.class, LivingEntity.class));
					strain = lookup.findStatic(implants, "strain", MethodType.methodType(int.class, LivingEntity.class));
					limit = lookup.findStatic(implants, "limit", MethodType.methodType(int.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no brass implants (older Powers?): no chromed folk", e);
					fitNpc = null;
				}
			}
		}
		return fitNpc != null && kinds != null && strain != null && limit != null;
	}
}
