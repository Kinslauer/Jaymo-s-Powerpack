package com.jaymospowers.power.cryo;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Seasons;
import com.jaymospowers.power.wind.WindCold;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * (0.14.0) Cryokinesis, the ice power (Andy, 2026-10-17: an ice power whose synergy is "with smoke instead of fire").
 * Everything is decided here, on the server.
 * <ul>
 * <li>R, Ice Slide ({@link CryoSlide}): a toggle; you skate on a lane of ice frozen under and ahead of you (Sprint for
 * speed, inertia, hunger; the client skates you), water freezes into a bridge that melts behind you. The starter.</li>
 * <li>G (hold), Frost Breath ({@link CryoBreath}): a cone of cold that slows, freezes and turns water to ice.</li>
 * <li>V, Ice Shards ({@link CryoShards}): a fan of five shards that hit and slow.</li>
 * <li>B, Flash Freeze ({@link CryoFlashFreeze}): what you look at is shut in ice for 3 s.</li>
 * <li>X, Ice Wall ({@link CryoWall}): a wall of packed ice where you look; it melts.</li>
 * <li>Z, Snow mode ({@link #SNOW}): Frost Breath and Ice Shards turn to snow that piles up on whoever it hits: slower hands,
 * slower feet, no jumping, iced over, then frozen solid. It never hurts. V held keeps throwing ({@link CryoBarrage}).</li>
 * <li>C, Blizzard ({@link CryoBlizzard}): a whiteout round you; the capstone of mastery (no fate needed, see
 * {@link #ultimateAnswers}).</li>
 * <li>Sneak + R, the giant ball ({@link CryoGiant}): snow gathers over your head while it's held, and is thrown.</li>
 * <li>Sneak + Z wakes a snowman ({@link CryoSnowmen}), or raises one from the snow; the Blizzard raises its own.</li>
 * <li>Lying snow is a store ({@link CryoReserve}): the shards and the balls draw on it, and waits run faster in it.</li>
 * <li>Frost-born (the Z Fighter lineage, which Kingdoms' heritage gives anyone): freezing never hurts them, the calling
 * comes sooner ({@code core/Callings}), and in the cold the power is a little stronger ({@link #strength}).</li>
 * <li>Freezing fog: the breath, the shards, Flash Freeze and the Blizzard freeze any smoke they touch
 * ({@code SmokeField.freeze}).</li>
 * </ul>
 * Every block of ice it makes melts again ({@link CryoIce}). The way in is a calling: stand in powder snow or a
 * snowstorm, freezing, for a minute.
 */
public final class CryoPower implements Power {
	public static final CryoPower INSTANCE = new CryoPower();
	public static final Identifier ID = JaymosPowers.id("cryo");
	public static final int COLOR = 0x8FD3F5;

	// ---- tuning ----
	/** A Frost-born in the cold: the power's numbers (reach, freezing, damage, how long the ice holds) are this much stronger. */
	public static final float FROST_BORN_COLD = 1.25F;
	/** (0.15.31) Strength in winter and in summer, where there are seasons (Kitchen's). */
	static final float WINTER_STRENGTH = 1.2F, SUMMER_STRENGTH = 0.85F;
	/** How many abilities unlock Snow mode (Z, with Frost Breath) and the Ice Wall (X). */
	static final int MODE_AT = 2;
	static final int WALL_AT = 3;

	/** The owner's HUD state (cooldowns, what's running). Not saved: a relog clears cooldowns; death keeps them. */
	public static final AttachmentType<CryoState> STATE = AttachmentRegistry.create(JaymosPowers.id("cryo_state"),
		builder -> builder.copyOnDeath().syncWith(CryoState.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));
	/** Snow mode (Z) is on: saved, synced to the user (the HUD). */
	public static final AttachmentType<Boolean> SNOW = AttachmentRegistry.create(JaymosPowers.id("cryo_snow"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	private CryoPower() {
	}

	/** Called once from {@link JaymosPowers#onInitialize()}. */
	public static void init() {
		Powers.register(INSTANCE);
		CryoNet.register();
		CryoIce.init();
		CryoShards.init();
		CryoSpikes.init();
		CryoBreath.init();
		CryoTracks.init();
		CryoFlashFreeze.init();
		CryoPicks.init();
		// (Awakening picks) Frostbite, the Glacier Rampart, the Ice Javelin
		CryoFrostbite.init();
		CryoRampart.init();
		CryoJavelin.init();
		// (power parity 3) the ice blade, the slide kick, the combo shatter
		CryoBlade.init();
		CryoShatter.init();
		CryoStillwinter.init();
		// (0.17.3) what a gifted villager does with Cryokinesis
		CryoGift.init();
		// its corruption (the cold that kills), and its part in Elemental Corruption
		CryoCorruption.init();
		// Kitchen's snow: Frostbite seen on the body, Snow mode's build-up, the barrage
		com.jaymospowers.compat.KitchenSnow.init();
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(CryoGiant::watch);
		com.jaymospowers.elemental.ElementalCorruption.register(INSTANCE, new CryoWrath());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			// a Frost-born Cryokinesis user: freezing never hurts them
			!(entity instanceof ServerPlayer player && source.is(DamageTypes.FREEZE) && Powers.has(player, INSTANCE) && frostBorn(player)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			CryoSlide.clear();
			CryoBreath.clear();
			CryoBarrage.clear();
			CryoShards.clear();
			CryoSpikes.clear();
			CryoBlizzard.clear();
			CryoSlideKick.clear();
			CryoGiant.clear();
		});
	}

	private static void forget(ServerPlayer player) {
		CryoSlide.stop(player, false);
		CryoBreath.stop(player, false);
		CryoBarrage.release(player);
		CryoBlizzard.end(player, false);
		CryoStillwinter.lost(player);
		CryoMoves.forget(player);
		CryoGiant.end(player);
		CryoPicks.end(player);
		CryoSlideKick.forget(player);
		CryoBlade.edge(player, 0.0);
	}

	@Override
	public Identifier id() {
		return ID;
	}

	@Override
	public int color() {
		return COLOR;
	}

	@Override
	public ItemStack icon() {
		return new ItemStack(Items.BLUE_ICE);
	}

	@Override
	public void onCorrupted(ServerPlayer player) {
		CryoCorruption.corrupted(player);
	}

	/** R (Ice Slide) first, then G (Frost Breath), V (Ice Shards), B (Flash Freeze). */
	@Override
	public PowerKey[] unlockOrder() {
		return new PowerKey[] {PowerKey.ABILITY_1, PowerKey.ABILITY_2, PowerKey.ABILITY_3, PowerKey.ABILITY_4};
	}

	/** A fresh awakening skates (slower) on R. */
	@Override
	public @Nullable PowerKey starterKey() {
		return PowerKey.ABILITY_1;
	}

	/** Z (Snow mode) comes with Frost Breath; X (Ice Wall) with the third ability. */
	@Override
	public boolean slotUnlocked(Player player, String slot) {
		return "mode".equals(slot) ? Mastery.unlocked(player) >= MODE_AT : !"special".equals(slot) || Mastery.unlocked(player) >= WALL_AT;
	}

	/** C (the Blizzard) answers once every ability is mastered; no fate is needed (Andy's fates question is still open). */
	@Override
	public boolean ultimateAnswers(Player player) {
		return Mastery.unlocked(player) >= Mastery.ALL;
	}

	@Override
	public void onGained(ServerPlayer player) {
		player.setAttached(STATE, CryoState.NONE);
	}

	/** (0.15.31) Downed: the slide, the breath and the blizzard end (no cooldown). */
	@Override
	public void onDowned(ServerPlayer player) {
		forget(player);
	}

	@Override
	public void onLost(ServerPlayer player) {
		forget(player);
		player.removeAttached(STATE);
		player.removeAttached(SNOW);
	}

	@Override
	public void tick(ServerPlayer player) {
		CryoSlide.tick(player);
		CryoBreath.tick(player);
		CryoBarrage.tick(player);
		CryoBlizzard.tick(player);
		CryoStillwinter.tick(player);
		CryoMoves.tick(player);
		CryoGiant.tick(player);
		CryoReserve.tick(player);
		CryoSlideKick.tick(player);
		CryoBlade.tick(player);
	}

	@Override
	public void onMode(ServerPlayer player, boolean down) {
		if (!down) {
			return;
		}
		if (!slotUnlocked(player, "mode") && !player.isCreative()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.locked").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (player.isShiftKeyDown()) {
			// sneak + Z: a snowman wakes
			CryoSnowmen.press(player);
			return;
		}
		boolean on = !snow(player);
		if (on) {
			player.setAttached(SNOW, true);
		} else {
			player.removeAttached(SNOW);
		}
		player.sendOverlayMessage(Component.translatable(on ? "message.jaymospowers.cryo_snow_on" : "message.jaymospowers.cryo_snow_off")
			.withStyle(ChatFormatting.AQUA));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.POWDER_SNOW_STEP, SoundSource.PLAYERS, 0.8F,
			on ? 1.4F : 0.8F);
	}

	/** The Blizzard is one press: it can be held charged and loosed on release (UltimateHold). */
	@Override
	public boolean ultimateHeld(Player player) {
		// (Stillwinter has its own charge, on Sneak + C)
		return !(player instanceof ServerPlayer holder) || !com.jaymospowers.core.GodTier.takes(holder, CryoStillwinter.MOVE);
	}

	@Override
	public void onUltimate(ServerPlayer player, boolean down) {
		if (CryoStillwinter.key(player, down)) {
			return;
		}
		if (down) {
			CryoBlizzard.start(player);
		}
	}

	@Override
	public void onKey(ServerPlayer player, PowerKey key, boolean down) {
		if (down && key != PowerKey.ABILITY_1 && CryoGiant.holding(player)) {
			// both arms are up under the giant ball
			return;
		}
		switch (key) {
			case ABILITY_1 -> {
				// sneak + R: the giant ball, gathered while it's held; R throws one that's up; plain R: Ice Slide
				if (down && CryoSnowmen.grow(player)) {
					// (riding a snowman, with or without Sneak: a ball more under it)
					return;
				}
				if (down && player.isShiftKeyDown()) {
					CryoGiant.press(player);
				} else if (!down) {
					CryoGiant.release(player);
				} else if (!CryoGiant.hurl(player)) {
					CryoSlide.toggle(player);
				}
			}
			case ABILITY_2 -> {
				// sneak + G: the cold gaze; sprint + G: Ice Throw; plain G: Frost Breath
				if (com.jaymospowers.core.BeamClash.input(player, down)) {
					// (locked in a beam battle: taps and let-gos are the battle's)
					return;
				}
				if (down && player.isShiftKeyDown()) {
					CryoPicks.eyes(player, true);
				} else if (down && player.isSprinting() && ready(player, CryoState.SHARDS)) {
					CryoSpikes.iceThrow(player, false);
				} else if (down) {
					CryoBreath.start(player);
				} else {
					CryoPicks.eyes(player, false);
					CryoBreath.stop(player, true);
				}
			}
			case ABILITY_3 -> {
				// sneak + V: a volley of bleeding icicles instead of the shards
				if (down && player.isShiftKeyDown()) {
					CryoPicks.volley(player);
				} else if (down && player.isSprinting()) {
					// sprint + V: the ice javelin, dead straight
					CryoJavelin.throwFrom(player);
				} else if (down) {
					// locked onto a foe, V is the slide kick (power parity 3); otherwise the shards
					if (ready(player, CryoState.SHARDS) && !CryoSlideKick.start(player)) {
						CryoShards.fire(player);
					}
					// Snow mode: kept down, snowballs from alternate hands
					if (snow(player)) {
						CryoBarrage.hold(player);
					}
				} else {
					CryoBarrage.release(player);
				}
			}
			case ABILITY_4 -> {
				// sneak + B: rooting ice ball; sprint + B: Ice Big Spike (on target) or Ice Spike Line; plain B: Flash Freeze
				if (down && player.isShiftKeyDown()) {
					CryoPicks.ball(player);
				} else if (down && player.isSprinting() && ready(player, CryoState.FREEZE)) {
					var aimed = CryoSpikes.aimedFoe(player, CryoSpikes.BIG_SPIKE_REACH);
					if (aimed != null) {
						CryoSpikes.bigSpike(player, aimed, false);
					} else {
						CryoSpikes.spikeLine(player, false);
					}
				} else if (down && ready(player, CryoState.FREEZE)) {
					CryoFlashFreeze.cast(player);
				}
			}
		}
	}

	// ---------------------------------------------------------------- shared

	public static CryoState state(Player player) {
		CryoState state = player.getAttached(STATE);
		return state == null ? CryoState.NONE : state;
	}

	static void set(ServerPlayer player, CryoState state) {
		player.setAttached(STATE, state);
	}

	static boolean ready(ServerPlayer player, int slot) {
		return state(player).left(slot, player.level().getGameTime()) <= 0;
	}

	static void cooldown(ServerPlayer player, int slot, int ticks) {
		set(player, state(player).withCooldown(slot, player.level().getGameTime(), ticks));
	}

	/** Every ability unlocked. */
	static boolean mastered(Player player) {
		return Mastery.unlocked(player) >= Mastery.ALL;
	}

	/** Snow mode is on (both sides). */
	public static boolean snow(Player player) {
		return Boolean.TRUE.equals(player.getAttached(SNOW));
	}

	/** Born to the Frost lineage (Powers knows it through the Z Fighter lineage; Kingdoms' heritage sets it). */
	public static boolean frostBorn(Player player) {
		return ZFighterLineage.of(player) == ZFighterLineage.FROST;
	}

	/**
	 * The power's strength: {@link #FROST_BORN_COLD} for a Frost-born where it would snow, else 1; (0.15.31) times
	 * {@link #WINTER_STRENGTH} in winter and {@link #SUMMER_STRENGTH} in summer in a land with seasons ({@link Seasons}).
	 */
	public static float strength(Player player) {
		float base = frostBorn(player) && WindCold.isCold(player) ? FROST_BORN_COLD : 1.0F;
		Seasons.Season season = Seasons.at(player);
		return season == Seasons.Season.WINTER ? base * WINTER_STRENGTH : season == Seasons.Season.SUMMER ? base * SUMMER_STRENGTH : base;
	}

	/** Power parity 3: freezes last, and Ice Slide skates, a tenth more for each Flourish tier (up to half again at the top). */
	public static final float FLOURISH_PER_TIER = 0.10F;

	/** The Flourish meter's payout for Cryokinesis (either side: the meter is synced to its owner): 1 + a tenth a tier. */
	public static float flourishScale(Player player) {
		return 1.0F + FLOURISH_PER_TIER * 0;
	}

	/** Too hungry to keep a held move up (creative never is). */
	static boolean spent(ServerPlayer player, int minFood) {
		return !player.getAbilities().instabuild && player.getFoodData().getFoodLevel() <= minFood;
	}

	/** (Andy's pick D4, draining) every cooldown it has running ends now. */
	@Override
	public void refresh(ServerPlayer player) {
		CryoState s = state(player);
		long now = player.level().getGameTime();
		for (int i = 0; i < CryoState.SLOTS; i++) {
			s = s.withCooldown(i, now, 0);
		}
		set(player, s);
	}
}
