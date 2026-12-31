package com.jaymoskingdoms;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Kingdoms' side of Jaymo's Kitchen's water quality (Andy's water picks, 2026-12-04: "it seems every stream has
 * parasites. that should be reduced"; Kitchen's {@code WaterQuality} sets the chance by the water itself):
 * <ul>
 * <li>water fouls as the world tier rises ({@link #TIER_SCALE}: half as risky at Hearth, half again worse at Dread);</li>
 * <li>townsfolk who see you drink foul water warn you, anywhere ({@link #warn}; Andy picked "anywhere a villager sees
 * it"): a speech bubble, not chat, once a day from each of them;</li>
 * <li>a Ranger or anyone with Read the Ground reads water ({@link #read}): crouched and still, looking at water, they see
 * a small mote on it, clear blue, murky grey or sickly green, and hear it;</li>
 * <li>a town's healer cures a parasite for a small fee, cheaper the more they like you ({@link #curePrice}, {@code
 * Restoration}).</li>
 * </ul>
 */
public final class FoulWater {
	// ---- tuning ----
	/** Each world tier's scale on the chance of a parasite: Hearth, Borderlands, Wildlands, Dread, Legend. */
	static final double[] TIER_SCALE = {0.5, 1.0, 1.25, 1.5, 1.5};
	/** How far a villager sees you drink (blocks); how long before the same one warns you again, and before anyone does. */
	static final double WATCH = 24.0;
	static final long WARN_EACH = 24000L, WARN_ANY = 20L * 30L;
	/** Warning lines (talk.jaymoskingdoms.foul_water.N). */
	static final int WARN_LINES = 4;
	/** Kitchen's foul and clear water (its WaterQuality.FOUL_FROM and CLEAR_TO). */
	static final float FOUL = 0.20F, CLEAR = 0.06F;
	/** Mote colours read off water: clear, middling, foul; and its size. */
	static final int CLEAR_COLOR = 0x9FD8FF, MURKY_COLOR = 0xA8A48C, FOUL_COLOR = 0x7C8A3A;
	static final float MOTE_SIZE = 1.1F;
	/** The healer's cure (silver coins), and the most a friend saves off it (a share). */
	static final int CURE_SILVER = 6;
	static final float MOST_OFF = 0.5F;
	/** Hearts (with a villager healer) or realm reputation (with a court wizard's realm) at which that most is saved. */
	static final int HEARTS_FOR_MOST = 50;

	private static final Identifier PARASITE = Identifier.fromNamespaceAndPath(KitchenCompat.MOD, "parasite");
	/** Villager and player: when they were last warned by them. Player: when last warned by anyone. */
	private static final Map<Long, Long> WARNED = new HashMap<>();
	private static final Map<UUID, Long> WARNED_ANY = new HashMap<>();
	private static @Nullable Method baseChance;

	private FoulWater() {
	}

	static void register() {
		if (!FabricLoader.getInstance().isModLoaded(KitchenCompat.MOD)) {
			return;
		}
		try {
			Class<?> quality = Class.forName("com.jaymoskitchen.climate.WaterQuality");
			quality.getMethod("setScale", java.util.function.ToDoubleFunction.class).invoke(null,
				(java.util.function.ToDoubleFunction<Player>) player -> TIER_SCALE[Math.min(WorldTiers.of(player).ordinal(), TIER_SCALE.length - 1)]);
			baseChance = quality.getMethod("baseChance", Level.class, BlockPos.class);
			@SuppressWarnings("unchecked")
			java.util.List<java.util.function.BiConsumer<ServerPlayer, BlockPos>> foul = (java.util.List<java.util.function.BiConsumer<ServerPlayer, BlockPos>>)
				Class.forName("com.jaymoskitchen.climate.Thirst").getField("FOUL_DRANK").get(null);
			foul.add(FoulWater::warn);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for water quality (world tiers, warnings, reading water): {}", e.toString());
		}
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WARNED.clear();
			WARNED_ANY.clear();
		});
	}

	/** Kitchen's chance of a parasite from the water at {@code pos}, or -1 (no water there, or no Kitchen). */
	static float chanceAt(Level level, BlockPos pos) {
		if (baseChance == null) {
			return -1.0F;
		}
		try {
			return (float)baseChance.invoke(null, level, pos);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1.0F;
		}
	}

	// ---- warnings ----

	/** {@code player} drank foul water from {@code at}: the nearest villager who saw it warns them. */
	static void warn(ServerPlayer player, BlockPos at) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long any = WARNED_ANY.get(player.getUUID());
		if (any != null && now - any >= 0 && now - any < WARN_ANY) {
			return;
		}
		Villager best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Villager villager : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WATCH),
			v -> v.isAlive() && !v.isSleeping() && v.hasLineOfSight(player))) {
			Long last = WARNED.get(key(villager, player));
			if (last != null && now - last >= 0 && now - last < WARN_EACH) {
				continue;
			}
			double d = villager.distanceToSqr(player);
			if (d < bestDistance) {
				best = villager;
				bestDistance = d;
			}
		}
		if (best == null) {
			return;
		}
		WARNED.put(key(best, player), now);
		WARNED_ANY.put(player.getUUID(), now);
		best.getLookControl().setLookAt(player);
		Speech.tell(level, best, player, Component.translatable("talk.jaymoskingdoms.foul_water." + level.getRandom().nextInt(WARN_LINES)), Speech.YELLOW);
	}

	private static long key(Villager villager, ServerPlayer player) {
		return (long)villager.getId() << 32 ^ player.getUUID().getLeastSignificantBits() & 0xFFFFFFFFL;
	}

	// ---- reading water ----

	/**
	 * A Ranger or one with Read the Ground, crouched and still, reads the water they look at: a mote on it, clear blue for
	 * running water, murky grey for a lake or the sea, sickly green for a pond, a swamp or water near filth, and a sound.
	 */
	public static void read(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getViewVector(1.0F).scale(player.blockInteractionRange() + 4.0));
		BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return;
		}
		float chance = chanceAt(level, hit.getBlockPos());
		if (chance < 0.0F) {
			return;
		}
		boolean foul = chance >= FOUL, clear = chance <= CLEAR;
		int color = foul ? FOUL_COLOR : clear ? CLEAR_COLOR : MURKY_COLOR;
		Vec3 on = hit.getLocation();
		level.sendParticles(player, Fx.mote(color, MOTE_SIZE), true, false, on.x, on.y + 0.05, on.z, 0, 0.0, 1.0, 0.0, 0.01);
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
			Holder.direct(foul ? SoundEvents.SLIME_SQUISH_SMALL : SoundEvents.BUBBLE_POP), SoundSource.PLAYERS,
			on.x, on.y, on.z, 0.5F, foul ? 0.7F : clear ? 1.5F : 1.0F, level.getRandom().nextLong()));
		// (a spring: where the beasts come down to drink, Wells)
		Wells.tracks(level, player, hit.getBlockPos());
	}

	// ---- the healer's cure ----

	/** Whether {@code body} has Kitchen's parasite. */
	static boolean hasParasite(LivingEntity body) {
		Holder<MobEffect> parasite = parasite();
		return parasite != null && body.hasEffect(parasite);
	}

	/** Washes the parasite out of {@code body}. */
	static void cure(LivingEntity body) {
		Holder<MobEffect> parasite = parasite();
		if (parasite != null) {
			body.removeEffect(parasite);
		}
	}

	private static @Nullable Holder<MobEffect> parasite() {
		return BuiltInRegistries.MOB_EFFECT.get(PARASITE).<Holder<MobEffect>>map(h -> h).orElse(null);
	}

	/**
	 * What {@code healer} asks {@code player} to cure a parasite (milli): {@link #CURE_SILVER} silver, less the more they
	 * like them (a villager's hearts, else the realm's reputation against {@code honoured}).
	 */
	static long curePrice(ServerPlayer player, LivingEntity healer, int realmReputation, int honoured) {
		float liking = healer instanceof Villager villager ? McaBridge.heartsOf(villager, player) / (float)HEARTS_FOR_MOST
			: realmReputation / (float)honoured;
		float off = MOST_OFF * Math.clamp(liking, 0.0F, 1.0F);
		return (long)Math.max(1, Math.round(CURE_SILVER * (1.0F - off))) * Currency.SILVER.base;
	}
}
