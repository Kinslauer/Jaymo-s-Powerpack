package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's Cogtail picks, 2026-12-14) "A tailed frostborn variant, lore is a fighter who used cybernetics to try to achieve
 * warriorborn genes, so they are skilled tinkerers and have various cybernetics installed." Three Frostborn looks, one for
 * each level of machine ({@link HeritageVariants.Variant#COGTAIL_LIGHT}, {@code COGTAIL}, {@code COGTAIL_FULL}):
 * <ul>
 * <li><b>The tail</b> is Jaymo's Powers' tail graft, a part in the spine slot. It doesn't grow back: a Cogtail whose graft is
 * cut out has no tail until one is fitted again. Its tip is a spring blade that snaps out in a fight. Sneak and press the
 * heritage key to fold it flat up the back ({@link #FOLDED}); it comes down by itself in a fight.</li>
 * <li><b>Who starts with what</b>: a Cogtail is fitted once ({@link #fitOnce}) with the graft, a brass eyepiece and (a
 * player) the Reactor Implant; a villager gets the graft and the eyepiece.</li>
 * <li><b>Kit</b> ({@link HeritageKits}): Overclock on the key ({@link #overclock}); Tinker Hands, fitting parts like a skilled
 * Tinkerer and {@link #MORE_STRAIN} more strain before gear fever; Conductive, lightning hurts more and rain makes the
 * plates spark.</li>
 * <li><b>Births</b>: rare ({@link #birthWeight}), likelier in the cold and in a steam town; the mostly-machine look is never
 * born, only grown into.</li>
 * <li><b>Becoming one</b>: a Frostborn player who keeps parts fitted slowly turns into one, a level at a time
 * ({@link #DRIFT_MINUTES}, {@link #DRIFT_PARTS}).</li>
 * </ul>
 */
public final class Cogtails {
	// ===== the knobs ================================================================================================
	/** Gift: how much more strain a Cogtail's body takes before gear fever. */
	public static final int MORE_STRAIN = 2;
	/** Flaw: lightning's harm, dry and wet. */
	static final float LIGHTNING_TAKEN = 1.5F, WET_LIGHTNING_TAKEN = 2.0F;
	/** Flaw: how often (ticks) rain on the plates spits sparks. */
	static final int SPARK_EVERY = 30;
	/** Overclock: seconds of Haste II and Speed, then seconds running hot (Slowness and Weakness). */
	static final int OVERCLOCK_SECONDS = 6, HOT_SECONDS = 4;
	/** Births: each look's weight against a common look's {@code W_VARIANT} (25); how much more in a steam town. */
	static final float LIGHT_BIRTH = 3.0F, HALF_BIRTH = 2.0F, FULL_BIRTH = 0.0F, STEAM_TOWN_LEAN = 4.0F;
	/** Becoming one: minutes with at least this many parts in to reach each level (light, half, mostly machine). */
	static final int[] DRIFT_MINUTES = {40, 80, 160}, DRIFT_PARTS = {2, 3, 4};
	// ================================================================================================================

	/** The tail graft's key in Jaymo's Powers ({@code ImplantKind.TAIL_GRAFT}). */
	static final String GRAFT = "tail_graft";

	/** A Cogtail's tail is folded flat up the back. Saved, synced to everyone. */
	public static final AttachmentType<Boolean> FOLDED = AttachmentRegistry.create(JaymosKingdoms.id("cogtail_folded"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** They've had the parts a Cogtail starts with (never again, so a cut-out tail stays gone; a player, {@link #FITTED} too). Saved. */
	static final AttachmentType<Boolean> STARTED = AttachmentRegistry.create(JaymosKingdoms.id("cogtail_started"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/**
	 * Jaymo's Powers has seen to a player's parts. {@link #STARTED} without it: they were marked while nothing was there to
	 * fit them, so they're fitted yet ({@link #fitPlayer}). Saved.
	 */
	static final AttachmentType<Boolean> FITTED = AttachmentRegistry.create(JaymosKingdoms.id("cogtail_fitted"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/** A Frostborn player's minutes toward their next Cogtail level. Saved. */
	static final AttachmentType<Integer> DRIFT = AttachmentRegistry.create(JaymosKingdoms.id("cogtail_drift"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	/** Who is overclocked, until when (game time); then they run hot. */
	private static final Map<LivingEntity, Long> OVERCLOCKED = new WeakHashMap<>();

	private Cogtails() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Cogtails::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OVERCLOCKED.clear());
	}

	// ---- who ----------------------------------------------------------------------------------------------------------

	public static boolean is(HeritageVariants.@Nullable Variant v) {
		return v == HeritageVariants.Variant.COGTAIL_LIGHT || v == HeritageVariants.Variant.COGTAIL || v == HeritageVariants.Variant.COGTAIL_FULL;
	}

	/** 1 light touch, 2 half machine, 3 mostly machine; 0 not a Cogtail. */
	public static int level(HeritageVariants.@Nullable Variant v) {
		return v == HeritageVariants.Variant.COGTAIL_LIGHT ? 1 : v == HeritageVariants.Variant.COGTAIL ? 2 : v == HeritageVariants.Variant.COGTAIL_FULL ? 3 : 0;
	}

	/** The look at {@code level} (1 to 3). */
	static HeritageVariants.Variant at(int level) {
		return level <= 1 ? HeritageVariants.Variant.COGTAIL_LIGHT : level == 2 ? HeritageVariants.Variant.COGTAIL : HeritageVariants.Variant.COGTAIL_FULL;
	}

	/** Whether {@code entity} is a Cogtail (of any level). */
	public static boolean is(LivingEntity entity) {
		return VillagerHeritage.of(entity) == Heritage.Kind.FROSTBORN && is(HeritageVariants.of(entity));
	}

	/** Whether {@code entity}'s tail graft is in (both sides: the parts shown, on a client). */
	public static boolean grafted(LivingEntity entity) {
		return ChromedFolk.wears(entity).contains(GRAFT);
	}

	/** Whether {@code entity} is a Cogtail whose tail is in and folded up. */
	public static boolean folded(LivingEntity entity) {
		return Boolean.TRUE.equals(entity.getAttached(FOLDED));
	}

	/** The gift: a Cogtail fits parts like a skilled Tinkerer and takes more strain. */
	public static boolean tinkerHands(ServerPlayer player) {
		HeritageKits.Kit kit = HeritageKits.kit(player);
		return kit != null && kit.has(HeritageKits.Perk.TINKER_HANDS);
	}

	// ---- births and the parts they start with -------------------------------------------------------------------------

	/** {@code v}'s weight for a Frostborn born at {@code pos} (before the land's lean). */
	static float birthWeight(Level level, BlockPos pos, HeritageVariants.Variant v) {
		float w = v == HeritageVariants.Variant.COGTAIL_LIGHT ? LIGHT_BIRTH : v == HeritageVariants.Variant.COGTAIL ? HALF_BIRTH : FULL_BIRTH;
		if (w > 0.0F && level instanceof ServerLevel server && SteamTowns.at(server, pos) != null) {
			w *= STEAM_TOWN_LEAN;
		}
		return w;
	}

	/**
	 * {@code entity} just became {@code v}: a Cogtail is fitted with the parts they start with, once ever. A player gets the
	 * tail graft, a brass eyepiece and the Reactor Implant (Jaymo's Powers' {@code implant.Cogtail#starter}); anyone
	 * else the graft and the eyepiece.
	 */
	static void fitOnce(LivingEntity entity, HeritageVariants.@Nullable Variant v) {
		if (!is(v) || entity.level().isClientSide()) {
			return;
		}
		if (entity instanceof ServerPlayer player) {
			fitPlayer(player);
		} else if (!Boolean.TRUE.equals(entity.getAttached(STARTED))) {
			entity.setAttached(STARTED, true);
			ChromedFolk.fitPart(entity, GRAFT, "black_iron");
			ChromedFolk.fitPart(entity, "eyepiece", "brass");
		}
	}

	/**
	 * {@code player}'s starting parts, marked as had only once Powers has seen to them. One who already counts as started and
	 * wears parts enough to have grown into a Cogtail ({@link #drift}) gets the tail alone, as they would have then.
	 */
	private static void fitPlayer(ServerPlayer player) {
		if (Boolean.TRUE.equals(player.getAttached(FITTED))) {
			return;
		}
		boolean grown = Boolean.TRUE.equals(player.getAttached(STARTED)) && ChromedFolk.wears(player).size() >= DRIFT_PARTS[0];
		if (grown ? PowersCompat.sprintMove("com.jaymospowers.implant.Cogtail", "graft", player)
			: PowersCompat.sprintMove("com.jaymospowers.implant.Cogtail", "starter", player)) {
			player.setAttached(STARTED, true);
			player.setAttached(FITTED, true);
		}
	}

	// ---- the key ------------------------------------------------------------------------------------------------------

	/** Sneak and the heritage key: the tail folds flat up the back, or comes down. */
	static void fold(ServerPlayer player) {
		if (!grafted(player)) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.cogtail.no_tail").withStyle(ChatFormatting.GRAY), true);
			return;
		}
		boolean fold = !folded(player);
		if (fold) {
			player.setAttached(FOLDED, true);
		} else {
			player.removeAttached(FOLDED);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.7F, fold ? 1.3F : 0.9F);
		player.sendSystemMessage(Component.translatable(fold ? "message.jaymoskingdoms.cogtail.folded" : "message.jaymoskingdoms.cogtail.down")
			.withStyle(ChatFormatting.GRAY), true);
	}

	/**
	 * Overclock (the kit's move): {@code p}'s parts run past their limit, Haste II and Speed for {@link #OVERCLOCK_SECONDS}
	 * ({@code longer} times as long once awakened), then they run hot for {@link #HOT_SECONDS}.
	 */
	static boolean overclock(LivingEntity p, ServerLevel level, long now, float longer) {
		int ticks = Math.round(OVERCLOCK_SECONDS * 20 * longer);
		p.addEffect(new MobEffectInstance(MobEffects.HASTE, ticks, 1));
		p.addEffect(new MobEffectInstance(MobEffects.SPEED, ticks, 0));
		OVERCLOCKED.put(p, now + ticks);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.8F, 1.6F);
		level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.5F, 1.8F);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.getX(), p.getY(0.6), p.getZ(), 10, 0.3, 0.5, 0.3, 0.1);
		return true;
	}

	/** The flaw: rain spits sparks off the plates. */
	static void spark(LivingEntity entity) {
		if (entity.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, entity.getX(), entity.getY(0.6), entity.getZ(), 3, 0.3, 0.4, 0.3, 0.05);
			if (entity.getRandom().nextInt(3) == 0) {
				level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.COPPER_BULB_TURN_ON, SoundSource.PLAYERS, 0.25F, 1.8F);
			}
		}
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long tick = server.getTickCount();
		if (!OVERCLOCKED.isEmpty()) {
			OVERCLOCKED.entrySet().removeIf(e -> {
				LivingEntity p = e.getKey();
				if (!p.isAlive()) {
					return true;
				}
				if (p.level().getGameTime() < e.getValue()) {
					return false;
				}
				// running hot
				p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HOT_SECONDS * 20, 0));
				p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, HOT_SECONDS * 20, 0));
				if (p.level() instanceof ServerLevel level) {
					level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY(0.7), p.getZ(), 6, 0.3, 0.3, 0.3, 0.02);
					level.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.4F);
				}
				return true;
			});
		}
		if (tick % 1200 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.isAlive() && is(player)) {
					// (one who was given the look and never the parts has them now)
					fitPlayer(player);
				}
				drift(player);
			}
		}
		// a fight brings a folded tail down
		if (tick % 10 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (folded(player) && PowersCompat.fightingStance(player)) {
					player.removeAttached(FOLDED);
				}
			}
		}
	}

	/** A minute gone: a Frostborn player with enough parts in comes a minute nearer their next Cogtail level. */
	private static void drift(ServerPlayer player) {
		if (!player.isAlive() || !Heritage.is(player, Heritage.Kind.FROSTBORN)) {
			return;
		}
		int now = level(HeritageVariants.of(player));
		if (now >= 3) {
			return;
		}
		if (ChromedFolk.wears(player).size() < DRIFT_PARTS[now]) {
			return;
		}
		int minutes = player.getAttachedOrElse(DRIFT, 0) + 1;
		if (minutes < DRIFT_MINUTES[now]) {
			player.setAttached(DRIFT, minutes);
			return;
		}
		player.removeAttached(DRIFT);
		// a Frostborn who becomes one built their own tail: only the graft goes in, never the starting parts
		player.setAttached(STARTED, true);
		HeritageVariants.set(player, at(now + 1));
		if (now == 0) {
			PowersCompat.sprintMove("com.jaymospowers.implant.Cogtail", "graft", player);
		}
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.cogtail.drift." + (now + 1)).withStyle(ChatFormatting.AQUA));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.5F, 1.4F);
	}
}
