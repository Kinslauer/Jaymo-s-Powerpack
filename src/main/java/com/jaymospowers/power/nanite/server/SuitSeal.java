package com.jaymospowers.power.nanite.server;

import com.jaymospowers.core.wounds.Fainting;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.form.EnergyRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitRules;
import com.jaymospowers.power.smoke.SmokeField;
import com.jaymospowers.power.smoke.SmokeFromFire;
import com.jaymospowers.power.smoke.SmokeSmother;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterHighSky;
import com.jaymospowers.power.zfighter.breath.Breath;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The nanite suit's environmental seal and separate 3-minute air store:
 * <ul>
 * <li>Helmet + chest on seals out water, high-sky and far-world thin air, fire smoke, lingering poison clouds, and deep
 * space vacuum while the air store lasts.</li>
 * <li>The store holds {@link #AIR_MAX} ticks (3 minutes), drains while sealed in hazardous or airless environments, and
 * refills in any world's open air or near a Nanite Chamber ({@link #chamberNear}).</li>
 * <li>Sealed and fully suited, atmospheric reentry burn is taken by the suit for {@link #REENTRY_ENERGY} energy a second
 * with no flames and glowing plates.</li>
 * <li>Blacking out from no air (drowning, thin air, smoke) with nanites absorbed pours helmet and chest on by themselves
 * and brings the wearer round after {@link #REVIVE_OUT_TICKS} ticks (3 s) instead of a full faint, once per
 * {@link #REVIVE_COOLDOWN} ticks (10 minutes).</li>
 * </ul>
 */
public final class SuitSeal {
	/** Separate air store capacity: 3 minutes (3600 ticks). */
	public static final int AIR_MAX = 3600;
	/** Refill speed in breathable open air, and beside a Nanite Chamber (ticks of air per game tick). */
	public static final int REFILL_OPEN = 4, REFILL_CHAMBER = 12;
	/** Energy a second spent taking atmospheric reentry burn while sealed and fully suited. */
	public static final float REENTRY_ENERGY = 2.0F;
	/** How long the reentry plate glow holds after each reentry burn second (ticks). */
	public static final int REENTRY_GLOW_TICKS = 26;
	/** Short blackout duration on emergency air-seal rescue (3 seconds), and cooldown between rescues (10 minutes). */
	public static final int REVIVE_OUT_TICKS = 60;
	public static final long REVIVE_COOLDOWN = 12000L;

	private static final int SEAL_BITS = SuitRules.bit(EquipmentSlot.HEAD) | SuitRules.bit(EquipmentSlot.CHEST);
	private static final int FULL_ARMOR_BITS = SuitRules.bit(EquipmentSlot.HEAD) | SuitRules.bit(EquipmentSlot.CHEST)
		| SuitRules.bit(EquipmentSlot.LEGS) | SuitRules.bit(EquipmentSlot.FEET);
	private static final float FIRE_SMOKE_MIN = 0.15F;
	private static final float THICK_SMOKE_MIN = 1.0F;
	private static final long HAZARD_HOLD = 25L;

	/**
	 * Hook for PR 4's Nanite Chamber: returns whether {@code player} is close enough to a chamber to refill their air store.
	 * PR 4 sets {@code SuitSeal.chamberNear = NaniteChamber::near}.
	 */
	public static Predicate<ServerPlayer> chamberNear = player -> false;

	private static final class Live {
		int air = -1;
		int syncedAir = -1;
		boolean wasSealed;
		boolean draining;
		long hazardUntil = Long.MIN_VALUE;
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();

	private SuitSeal() {
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player
				&& (source.is(DamageTypeTags.IS_DROWNING) || source.is(SmokeSmother.CHOKE_TYPE))
				&& emergencyRevive(player, true)) {
				return false;
			}
			return true;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LIVE.clear());
	}

	public static void forget(final UUID id) {
		LIVE.remove(id);
	}

	public static void reset(final ServerPlayer player) {
		LIVE.remove(player.getUUID());
		player.setAttached(NanoAttachments.AIR, AIR_MAX);
		player.setAttached(NanoAttachments.AIR_DRAINING, false);
		player.removeAttached(NanoAttachments.REENTRY_GLOW);
	}

	/** Whether {@code player} has both the nanite helmet and nanite chestplate on (the environmental seal). */
	public static boolean sealed(final Player player) {
		if (player.isSpectator()) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.suited() && state.feature(NanoFeatures.SUIT) && (SuitRules.built(player) & SEAL_BITS) == SEAL_BITS;
	}

	/** Whether {@code player} is sealed and wearing a full nanite suit (all four armor pieces intact). */
	public static boolean fullSuit(final Player player) {
		return sealed(player) && (NanoAttachments.available(player) & FULL_ARMOR_BITS) == FULL_ARMOR_BITS;
	}

	/** Remaining air in {@code player}'s suit store (ticks, 0 to {@link #AIR_MAX}). */
	public static int air(final Player player) {
		if (!player.level().isClientSide()) {
			final Live live = LIVE.get(player.getUUID());
			if (live != null && live.air >= 0) {
				return live.air;
			}
		}
		final Integer stored = player.getAttached(NanoAttachments.AIR);
		return stored != null ? Mth.clamp(stored, 0, AIR_MAX) : AIR_MAX;
	}

	/** Sets {@code player}'s air store directly (used by tests and refill helpers). */
	public static void setAir(final ServerPlayer player, final int ticks) {
		final int clamped = Mth.clamp(ticks, 0, AIR_MAX);
		final Live live = LIVE.computeIfAbsent(player.getUUID(), id -> new Live());
		live.air = clamped;
		live.syncedAir = clamped;
		player.setAttached(NanoAttachments.AIR, clamped);
	}

	/** Adds {@code ticks} of air to {@code player}'s suit store. */
	public static void refill(final ServerPlayer player, final int ticks) {
		if (ticks > 0) {
			setAir(player, air(player) + ticks);
		}
	}

	/** Whether {@code player}'s air store is currently draining (drives the thin client bar). */
	public static boolean isDraining(final Player player) {
		final Boolean draining = player.getAttached(NanoAttachments.AIR_DRAINING);
		return draining != null && draining;
	}

	/** Whether {@code entity} is a sealed player with air left in their suit store. */
	public static boolean protectsAir(final LivingEntity entity) {
		return entity instanceof Player player && sealed(player) && air(player) > 0;
	}

	/**
	 * Called by Kingdoms' {@code PowersCompat} from {@code SmokeSickness}: returns whether {@code entity}'s sealed suit keeps
	 * fire smoke out, and marks the hazard so the air store drains while they remain in the smoke.
	 */
	public static boolean protectSmoke(final LivingEntity entity) {
		if (entity instanceof ServerPlayer player && protectsAir(player)) {
			markHazard(player);
			return true;
		}
		return false;
	}

	/** Marks that {@code player} is currently in an external air hazard (lingering poison cloud or Kingdoms fire smog). */
	public static void markHazard(final ServerPlayer player) {
		final Live live = LIVE.computeIfAbsent(player.getUUID(), id -> new Live());
		live.hazardUntil = player.level().getGameTime() + HAZARD_HOLD;
	}

	/**
	 * Atmospheric reentry burn ({@link SpaceFlight}): sealed and fully suited, the suit takes the burn for
	 * {@link #REENTRY_ENERGY} energy a second with no flames and glowing plates.
	 */
	public static boolean takeReentry(final ServerPlayer player) {
		if (!fullSuit(player)) {
			return false;
		}
		if (!EnergyRules.affords(player, REENTRY_ENERGY) || !NanoServer.spend(player, REENTRY_ENERGY)) {
			return false;
		}
		if (player.getRemainingFireTicks() > 0) {
			player.clearFire();
		}
		player.setAttached(NanoAttachments.REENTRY_GLOW, player.level().getGameTime() + REENTRY_GLOW_TICKS);
		return true;
	}

	/** Client-readable intensity (0..1) of the suit's hot reentry glow. */
	public static float reentryGlow(final Player player) {
		final Long until = player.getAttached(NanoAttachments.REENTRY_GLOW);
		if (until == null) {
			return 0.0F;
		}
		final long left = until - player.level().getGameTime();
		if (left <= 0L) {
			return 0.0F;
		}
		return Mth.clamp(left / 10.0F, 0.0F, 1.0F);
	}

	/** Whether {@code player} is currently in an airless or hazardous-air environment. */
	public static boolean inAirHazard(final ServerPlayer player) {
		if (player.getRootVehicle() instanceof PodEntity) {
			return false;
		}
		if (player.level().dimension() == SpaceFlight.DEEP_SPACE || ZFighterHighSky.in(player)) {
			return true;
		}
		if (Breath.airless(player.level()) && !com.jaymospowers.power.zfighter.backhome.FarFood.breathing(player)
			&& !com.jaymospowers.power.chrono.future.MawHoldouts.breathable(player)) {
			return true;
		}
		if (player.isEyeInFluid(FluidTags.WATER)) {
			return true;
		}
		final BlockPos eyePos = BlockPos.containing(player.getEyePosition());
		if (SmokeFromFire.any(player.level())
			&& (SmokeFromFire.fireDensity(player.level(), eyePos) > FIRE_SMOKE_MIN || SmokeField.density(player.level(), eyePos) >= THICK_SMOKE_MIN)) {
			return true;
		}
		final Live live = LIVE.get(player.getUUID());
		return live != null && live.hazardUntil >= player.level().getGameTime();
	}

	/** Per-tick server update for {@code player}'s seal, air store, seal hiss, and emergency air-blackout rescue. */
	public static void tick(final ServerPlayer player) {
		final Live live = LIVE.computeIfAbsent(player.getUUID(), id -> new Live());
		if (live.air < 0) {
			final Integer stored = player.getAttached(NanoAttachments.AIR);
			live.air = stored != null ? Mth.clamp(stored, 0, AIR_MAX) : AIR_MAX;
			live.syncedAir = live.air;
		}
		final boolean isSealed = sealed(player);
		if (isSealed && !live.wasSealed) {
			// Soft pneumatic hiss as the helmet + chest seal locks shut.
			player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(),
				SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.18F, 1.95F);
		}
		live.wasSealed = isSealed;

		if (!player.isAlive() || player.isSpectator()) {
			setDraining(player, live, false);
			return;
		}

		final boolean hazard = inAirHazard(player);
		// Emergency auto-seal if fainting while deprived of air (drowning, thin air, smoke).
		if (hazard && Fainting.is(player) && !isSealed) {
			emergencyRevive(player, false);
		}

		final boolean nearChamber = chamberNear.test(player);
		final boolean fair = EnergyRules.fair(player);
		boolean drainingNow = false;
		if (nearChamber) {
			live.air = Math.min(AIR_MAX, live.air + REFILL_CHAMBER);
		} else if (!hazard) {
			if (live.air < AIR_MAX) {
				live.air = Math.min(AIR_MAX, live.air + REFILL_OPEN);
			}
		} else if (isSealed) {
			drainingNow = fair;
			if (fair) {
				live.air = Math.max(0, live.air - 1);
			} else {
				live.air = AIR_MAX;
			}
		}

		setDraining(player, live, drainingNow);
		syncAir(player, live);

		final Long glowUntil = player.getAttached(NanoAttachments.REENTRY_GLOW);
		if (glowUntil != null && player.level().getGameTime() >= glowUntil) {
			player.removeAttached(NanoAttachments.REENTRY_GLOW);
		}
	}

	private static void setDraining(final ServerPlayer player, final Live live, final boolean draining) {
		if (live.draining != draining) {
			live.draining = draining;
			player.setAttached(NanoAttachments.AIR_DRAINING, draining);
		}
	}

	private static void syncAir(final ServerPlayer player, final Live live) {
		if (live.air == live.syncedAir) {
			return;
		}
		if (live.air == 0 || live.air == AIR_MAX || Math.abs(live.air - live.syncedAir) >= 20) {
			live.syncedAir = live.air;
			player.setAttached(NanoAttachments.AIR, live.air);
		}
	}

	/**
	 * Emergency rescue when blacking out from no air (drowning, thin air, smoke) with nanites absorbed: pours helmet and
	 * chest on by themselves and shortens the blackout to {@link #REVIVE_OUT_TICKS} (3 s), once per {@link #REVIVE_COOLDOWN}
	 * (10 minutes).
	 */
	public static boolean emergencyRevive(final ServerPlayer player, final boolean lethalHit) {
		if (player.isCreative() || player.isSpectator()) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || !state.feature(NanoFeatures.SUIT)) {
			return false;
		}
		if (SuitRules.covered(player, EquipmentSlot.HEAD) || SuitRules.covered(player, EquipmentSlot.CHEST)) {
			return false;
		}
		final long now = player.level().getGameTime();
		final Long readyAt = player.getAttached(NanoAttachments.AIR_REVIVE_AT);
		if (readyAt != null && now < readyAt) {
			return false;
		}
		player.setAttached(NanoAttachments.AIR_REVIVE_AT, now + REVIVE_COOLDOWN);
		final int current = state.suited() ? NanoAttachments.suitPieces(player) : 0;
		NanoAttachments.setSuitPieces(player, current | SEAL_BITS);
		if (!state.suited()) {
			NanoServer.setForm(player, state.withSuited(true));
		}
		final Live live = LIVE.computeIfAbsent(player.getUUID(), id -> new Live());
		live.wasSealed = true;
		if (live.air < 0) {
			final Integer stored = player.getAttached(NanoAttachments.AIR);
			live.air = stored != null ? Mth.clamp(stored, 0, AIR_MAX) : AIR_MAX;
		}
		// Give a small emergency reserve if the tank was completely dry so the newly sealed helmet keeps them alive through the 3 s recovery.
		if (live.air < 200) {
			setAir(player, 200);
		}
		player.setAirSupply(player.getMaxAirSupply());
		if (lethalHit) {
			player.setHealth(Math.max(player.getHealth(), 4.0F));
		}
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), NanoSounds.SUIT_UP, SoundSource.PLAYERS, 0.75F, 1.15F);
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.22F, 1.95F);
		Fainting.shortBlackout(player, REVIVE_OUT_TICKS);
		return true;
	}
}
