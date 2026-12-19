package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.power.chrono.ChronoCheatDeath;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * (0.20.111) Andy (2026-11-05): "players can pass out at low thirst or hunger, their fov slowly closing to implicate
 * something is wrong, increasing as hunger/thirst lowers, eventually they could be doing anything and fall over, the screen
 * slowly letterboxing fully shut, as they collapse over, losing control even as they walk and falling to the floor flat on
 * their face, but ultimately ragdolling in any position. their FOV stays with the head as usual."
 * <ul>
 * <li><b>Light-headed:</b> with food or water (Jaymo's Kitchen's thirst) at {@link #LIGHTHEADED} or less, the edges of the
 * screen darken inward, more the lower the emptier one gets ({@link #weakness}; drawn by the client's {@code FaintHud}).</li>
 * <li><b>Warnings:</b> at {@link #FAINT_FROM} weakness or worse, each second has a chance ({@link #CHANCE_LEAST} to
 * {@link #CHANCE_MOST}, doubled while sprinting or swimming) that they start to go. First the letterbox pulses in
 * {@link #WARN_DEPTHS} times, each closer to shut ({@link #WARN}), while they still have their keys: eating, drinking or
 * resting enough to come back above {@link #FAINT_FROM} stops it.</li>
 * <li><b>Swooning:</b> after the last warning, for {@link #SWOON} the letterbox closes
 * fully shut, the darkness closes in, their head droops and sways, and their keys stop answering: whatever they were doing
 * (walking, running, standing) they keep on doing, slower and staggering ({@code FaintInputMixin}).</li>
 * <li><b>Out:</b> they collapse forward onto their face as Kitchen's ragdoll ({@link #TIP}), and lie as it lands for
 * {@link #OUT}, the screen black; first person rides in the ragdoll's head as always. A blow ({@link Downed#attack}) brings
 * them round at once.</li>
 * <li><b>Coming round:</b> they get up and the letterbox opens over {@link #WAKE}. No fainting again for {@link #COOLDOWN}.</li>
 * </ul>
 * <b>Short, and mashed out of:</b> Andy (2026-11-25): "you should be able to spam out of a feint, it should only happen
 * once per encounter, and it should only last a max of 6s". The swoon is {@link #SWOON}, 2 s. The black is
 * {@link #OUT}, 15 s (Andy, same day: "raise it back to 15s, because the mash can reduce it", so friends and villagers
 * have time to come and wake them), but mashing sneak brings them round sooner, the same as a knock-out's mash
 * ({@link #mash}): each press takes an even share off what's left, {@link Downed#mashPresses} of them in all (3). Those who'd take them while they're out ({@link TakenOut}) still get their look before the last press lets them
 * up. (Once per encounter: Kingdoms' {@code Overcome}.)
 * <b>Overcome:</b> Kingdoms' {@code Overcome} drops a player of little occult exposure in the same faint at the sight of an
 * especially strong supernatural thing ({@link #overcome}); the swoon, the fall and the waking are the same, only shorter
 * to start ({@link #OVERCOME_SWOON}).
 * <p>
 * <b>Shaken awake:</b> Andy (2026-11-20): "players and npcs should be able to wake players who faint". Another player
 * uses (sneak + right-click: Andy, 2026-11-20, "shift should revive") one lying out and shakes them by the shoulder ({@link #shake}): they come round there
 * and then, as from a blow but without the harm. Kingdoms' villagers, guards and companions come over and do the same by
 * their nature ({@code FaintWakers}).
 * <p>
 * Not while downed, carried, held in Chrono's window, left for dead, on adrenaline (it keeps them up), riding, asleep, in
 * creative or spectating. Passed out, nobody walks up to talk ({@link com.jaymospowers.core.OutOfPlay}). No text: a slow
 * heartbeat in their own ears is the only sound.
 */
public final class Fainting {
	/** Food or water at or under this (of 20) starts the darkness at the edges; at nothing it's the worst. */
	public static final int LIGHTHEADED = 6;
	/** Weakness (0-1) from which a faint can come: 0.5 is 3 food or water left. */
	static final float FAINT_FROM = 0.5F;
	/** The chance a second of a faint starting: just at {@link #FAINT_FROM}, and at nothing at all. */
	static final float CHANCE_LEAST = 1.0F / 240.0F, CHANCE_MOST = 1.0F / 40.0F;
	/** Sprinting or swimming, the chance is this many times greater. */
	static final float EXERTION = 2.0F;
	/** Going (letterbox closing, keys lost), lying out, and coming round (ticks). */
	public static final int SWOON = 40, OUT = 300, WAKE = 60;
	/** An overcome faint starts this far into the swoon (ticks), so it comes on faster than hunger's. */
	static final int OVERCOME_SWOON = 20;
	/** The warnings before a hunger or thirst faint: how far each pulse shuts the letterbox (0-1; 1 is black). */
	public static final float[] WARN_DEPTHS = {0.35F, 0.6F, 0.85F};
	/** Each warning closes and opens again over this long (ticks), with this long between them (and before the swoon). */
	public static final int WARN_PULSE = 40, WARN_GAP = 60;
	/** The whole run of warnings (ticks). */
	public static final int WARN_TICKS = WARN_DEPTHS.length * (WARN_PULSE + WARN_GAP);
	/** After coming round, no fainting again for this long (ticks). */
	static final int COOLDOWN = 1200;
	/** The collapse: tipped forward this fast (blocks a tick), on top of whatever speed they still had. */
	static final double TIP = 0.22;
	/**
	 * The client holds them limp this long after the swoon ends (ticks), so the server's forward tip gets there first and
	 * starts the fall; if it never does, the hold puts them down anyway.
	 */
	static final int HOLD_GRACE = 6;

	/**
	 * When the faint began (game time). Synced to everyone (another player's client must know a use on them is a shake,
	 * {@link #shake}, not a bite of food or a drawn bow), not saved.
	 */
	public static final AttachmentType<Long> FAINT = AttachmentRegistry.create(JaymosPowers.id("wounds_faint"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.all()));

	/** When the warnings before a faint began (game time). Synced to the player, not saved. */
	public static final AttachmentType<Long> WARN = AttachmentRegistry.create(JaymosPowers.id("wounds_faint_warn"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG.cast(), AttachmentSyncPredicate.targetOnly()));

	/** Server: no fainting before this (game time), by player. */
	private static final Map<UUID, Long> RESTED = new HashMap<>();
	/** Server: fainting players who have already been tipped over. */
	private static final Map<UUID, Boolean> TIPPED = new HashMap<>();
	/** Server: players whose faint is from something they saw (Kingdoms' {@code Overcome}), not hunger or thirst. */
	private static final java.util.Set<UUID> OVERCOME = new java.util.HashSet<>();
	/** Server: players in the black with sneak held (held on, it counts as steady presses, {@link com.jaymospowers.core.HeldMash}). */
	private static final com.jaymospowers.core.HeldMash MASH_HELD = new com.jaymospowers.core.HeldMash();

	private Fainting() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Fainting::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayer player && !blocked && damageTaken > 0.0F && out(player) && Downed.attack(source)) {
				// a blow brings them round
				bringRound(player);
			}
		});
		// another player's use on one lying out shakes them awake: first, before any other mod's use on a player
		UseEntityCallback.EVENT.register(Downed.FIRST, Fainting::shake);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			RESTED.clear();
			TIPPED.clear();
			OVERCOME.clear();
			MASH_HELD.clear();
		});
	}

	/**
	 * How weak {@code player} is (0: fine, 1: no food or no water at all): from whichever of food and water is lower, or
	 * the steps of exhaustion ({@link Exhaustion#weakness}) if those are worse. Both sides.
	 */
	public static float weakness(Player player) {
		return Math.max(hungerWeakness(player), Exhaustion.weakness(player));
	}

	/** How empty {@code player} is of food or water alone (0-1). Both sides. */
	public static float hungerWeakness(Player player) {
		int least = Math.min(player.getFoodData().getFoodLevel(), water(player));
		return Mth.clamp((LIGHTHEADED - least) / (float) LIGHTHEADED, 0.0F, 1.0F);
	}

	/** (0.20.112) Whether it's thirst more than hunger that has {@code player} fainting (their water is the lower). Both sides. */
	public static boolean thirst(Player player) {
		return water(player) < player.getFoodData().getFoodLevel();
	}

	/**
	 * (0.20.112) Someone shakes {@code player} awake (Kingdoms' villagers and companions, {@code FaintWakers}; another
	 * player, {@link #shake}): lying out, they come round now, the letterbox opening as after any faint. Returns whether
	 * they were out.
	 */
	public static boolean bringRound(ServerPlayer player) {
		if (!out(player)) {
			return false;
		}
		player.setAttached(FAINT, player.level().getGameTime() - SWOON - OUT);
		return true;
	}

	/**
	 * Another player's sneak + use on {@code entity} (Andy, 2026-11-20: "shift should revive"): lying out in a faint, they're
	 * shaken by the shoulder and come round ({@link #bringRound}). Main hand, and not from the downed or a spectator. Both sides alike (the faint is synced to all), so the client neither eats nor draws a bow meanwhile.
	 */
	private static InteractionResult shake(Player player, Level level, InteractionHand hand, Entity entity, @Nullable EntityHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !(entity instanceof Player lying) || lying == player || !out(lying) || !player.isShiftKeyDown()
			|| player.isSpectator() || Downed.isDowned(player) || is(player)) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer shaker && lying instanceof ServerPlayer fainted) {
			shakeAwake(shaker, fainted);
		}
		return InteractionResult.SUCCESS;
	}

	/** {@code shaker} shakes {@code fainted} by the shoulder (sneak + use, or the body menu's choice): out cold, they come round. */
	public static boolean shakeAwake(ServerPlayer shaker, ServerPlayer fainted) {
		if (fainted == shaker || !bringRound(fainted)) {
			return false;
		}
		shaker.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		shaker.level().playSound(null, fainted.getX(), fainted.getY(), fainted.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS,
			0.7F, 0.8F);
		return true;
	}

	/**
	 * Kingdoms' {@code Overcome}: {@code player} faints at the sight of something too much for them, whatever their food and
	 * water. Returns whether the faint started (not if they can't faint just now, or are already going).
	 */
	public static boolean overcome(ServerPlayer player) {
		if (player.hasAttached(FAINT) || !able(player)) {
			return false;
		}
		// the shock skips the warnings
		player.removeAttached(WARN);
		long now = player.level().getGameTime();
		player.setAttached(FAINT, now - OVERCOME_SWOON);
		TIPPED.remove(player.getUUID());
		OVERCOME.add(player.getUUID());
		player.setSprinting(false);
		player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WARDEN_HEARTBEAT),
			SoundSource.PLAYERS, player.getX(), player.getEyeY(), player.getZ(), 1.0F, 0.7F, player.getRandom().nextLong()));
		return true;
	}

	/** Whether {@code entity}'s faint is from something they saw ({@link #overcome}). Server side. */
	public static boolean ofOvercome(Entity entity) {
		return OVERCOME.contains(entity.getUUID()) && is(entity);
	}

	/**
	 * Starts or shortens a blackout so {@code player} comes round after {@code outTicks} ticks instead of the full
	 * {@link #OUT} duration (used when nanites auto-seal on an air-deprivation blackout).
	 */
	public static boolean shortBlackout(ServerPlayer player, int outTicks) {
		if (!player.isAlive() || player.isCreative() || player.isSpectator()) {
			return false;
		}
		int clamped = Mth.clamp(outTicks, 1, OUT);
		long now = player.level().getGameTime();
		long targetStart = now - (SWOON + OUT - clamped);
		if (player.hasAttached(FAINT)) {
			long currentStart = player.getAttached(FAINT);
			if (currentStart > targetStart) {
				player.setAttached(FAINT, targetStart);
			}
			return true;
		}
		player.removeAttached(WARN);
		player.setAttached(FAINT, targetStart);
		TIPPED.remove(player.getUUID());
		player.setSprinting(false);
		if (player.connection != null) {
			player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WARDEN_HEARTBEAT),
				SoundSource.PLAYERS, player.getX(), player.getEyeY(), player.getZ(), 0.85F, 0.7F, player.getRandom().nextLong()));
		}
		return true;
	}

	/** Water left (Kitchen's thirst), or full without it. */
	private static int water(Player player) {
		try {
			return com.jaymoskitchen.climate.Thirst.water(player);
		} catch (LinkageError e) {
			return 20;
		}
	}

	/** Ticks since the warnings before {@code entity}'s faint began, or -1. Both sides. */
	public static long warning(Entity entity) {
		Long start = entity.getAttached(WARN);
		return start == null ? -1L : Math.max(0L, entity.level().getGameTime() - start);
	}

	/** Ticks since {@code entity} began to faint, or -1. */
	public static long since(Entity entity) {
		Long start = entity.getAttached(FAINT);
		return start == null ? -1L : Math.max(0L, entity.level().getGameTime() - start);
	}

	/** Going: keys lost, the letterbox closing. */
	public static boolean swooning(Entity entity) {
		long t = since(entity);
		return t >= 0 && t < SWOON;
	}

	/** Collapsed and lying out. */
	public static boolean out(Entity entity) {
		long t = since(entity);
		return t >= SWOON && t < SWOON + OUT;
	}

	/** Going or out: nobody should walk up and talk to them ({@link com.jaymospowers.core.OutOfPlay}). */
	public static boolean is(Entity entity) {
		long t = since(entity);
		return t >= 0 && t < SWOON + OUT;
	}

	/** Client, for Kitchen's ragdoll hold: lying out, a moment after the swoon ends (see {@link #HOLD_GRACE}). */
	public static boolean heldDown(Player player) {
		long t = since(player);
		return t >= SWOON + HOLD_GRACE && t < SWOON + OUT;
	}

	/** Whether a faint may start for {@code player} now. */
	private static boolean able(ServerPlayer player) {
		return player.isAlive() && !player.isCreative() && !player.isSpectator() && !player.isSleeping() && !player.isPassenger()
			&& !Downed.isDowned(player) && !Carry.isCarried(player) && !Adrenaline.active(player) && !ChronoCheatDeath.held(player)
			&& !Mortality.waking(player) && !player.hasAttached(Mortality.REBORNING) && !limp(player);
	}

	private static boolean limp(ServerPlayer player) {
		try {
			return com.jaymoskitchen.ragdoll.LivingRagdolls.isLimp(player);
		} catch (LinkageError e) {
			return false;
		}
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			long now = player.level().getGameTime();
			if (player.hasAttached(FAINT)) {
				following(player, id, now);
			} else if (player.hasAttached(WARN)) {
				warned(player, now);
			} else if (player.tickCount % 20 == 0 && now >= RESTED.getOrDefault(id, Long.MIN_VALUE)) {
				maybeFaint(player, now);
			}
		}
	}

	/** A faint under way: the collapse when the swoon ends, and the end of it. */
	private static void following(ServerPlayer player, UUID id, long now) {
		long t = since(player);
		if (!player.isAlive() || Downed.isDowned(player) || Carry.isCarried(player) || ChronoCheatDeath.held(player) || player.isCreative()
			|| player.isSpectator() || t >= SWOON + OUT + WAKE) {
			player.removeAttached(FAINT);
			TIPPED.remove(id);
			OVERCOME.remove(id);
			MASH_HELD.remove(id);
			RESTED.put(id, now + COOLDOWN);
			return;
		}
		if (t < SWOON) {
			player.setSprinting(false);
			return;
		}
		if (t >= SWOON + OUT) {
			MASH_HELD.remove(id);
			if (TIPPED.remove(id) != null) {
				// (Andy's wake rule, h2) the eyes open, and they lie on their back till they get up
				WakeUp.woke(player);
			}
			return;
		}
		mash(player, id, t);
		if (TIPPED.putIfAbsent(id, true) == null) {
			// over onto their face, the way they were facing
			Vec3 look = player.getLookAngle();
			double flat = Math.hypot(look.x, look.z);
			double x = flat < 1.0E-4 ? 0.0 : look.x / flat * TIP, z = flat < 1.0E-4 ? 0.0 : look.z / flat * TIP;
			try {
				com.jaymoskitchen.ragdoll.LivingRagdolls.knock(player, x, 0.0, z);
			} catch (LinkageError e) {
				// an older Kitchen: the client's hold still puts them down
			}
		}
	}

	/**
	 * In the black ({@code t} ticks into the faint): a fresh press of sneak (or sneak held, a press each {@link com.jaymospowers.core.HeldMash#EVERY} ticks) takes an even share off what's left
	 * ({@link Downed#mashedLeft}), the last press bringing them round, unless those round them take them first
	 * ({@link TakenOut#takeNow}). The knock-out's bar shows how far they've come.
	 */
	private static void mash(ServerPlayer player, UUID id, long t) {
		if (t < SWOON + HOLD_GRACE) {
			// (sneak already held as the black comes, the swoon's keys let go, isn't a press now: held on, it counts from here)
			if (player.isShiftKeyDown()) {
				MASH_HELD.hold(id, t);
			}
			return;
		}
		boolean press = MASH_HELD.press(id, player.isShiftKeyDown(), t);
		long left = SWOON + OUT - t;
		if (press) {
			long after = Downed.mashedLeft(left, OUT);
			if (after <= 0L) {
				if (!TakenOut.takeNow(player)) {
					bringRound(player);
				}
				return;
			}
			player.setAttached(FAINT, player.getAttached(FAINT) - (left - after));
			left = after;
		}
		if (press || t % Downed.HINT_TICKS == 0) {
			com.jaymospowers.core.HudBar.hold(player, "knocked", 1.0F - Math.min(1.0F, left / (float) OUT), com.jaymospowers.core.HudBar.PURPLE,
				net.minecraft.network.chat.Component.translatable("bar.jaymospowers.knocked"), true);
		}
	}

	private static void maybeFaint(ServerPlayer player, long now) {
		float weak = weakness(player);
		if (weak < FAINT_FROM || !able(player)) {
			return;
		}
		float chance = Mth.lerp((weak - FAINT_FROM) / (1.0F - FAINT_FROM), CHANCE_LEAST, CHANCE_MOST);
		if (player.isSprinting() || player.isSwimming()) {
			chance *= EXERTION;
		}
		if (player.getRandom().nextFloat() >= chance) {
			return;
		}
		// not yet: the letterbox pulses in a few times first, while they can still eat, drink or sit down
		player.setAttached(WARN, now);
	}

	/** The warnings under way: called off if they're no longer weak enough (or can't faint now), else the swoon after the last. */
	private static void warned(ServerPlayer player, long now) {
		if (weakness(player) < FAINT_FROM || !able(player)) {
			player.removeAttached(WARN);
			return;
		}
		if (warning(player) < WARN_TICKS) {
			return;
		}
		player.removeAttached(WARN);
		player.setAttached(FAINT, now);
		TIPPED.remove(player.getUUID());
		player.setSprinting(false);
		// a slow, heavy heartbeat in their own ears
		player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WARDEN_HEARTBEAT),
			SoundSource.PLAYERS, player.getX(), player.getEyeY(), player.getZ(), 0.8F, 0.55F, player.getRandom().nextLong()));
	}
}
