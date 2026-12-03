package com.jaymospowers.combat;

import java.util.ArrayDeque;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): "there should be no more spark visible from the player's attacks inside their own fov, they still
 * show for everyone else, but they clutter the screen during a fight, and make it impossible to see the hit fx and read
 * your opponent's animations. It should be as clear as possible."
 * <p>
 * While a player's own blow is worked out on the server ({@link #as}), the sparks it throws go to everyone near but that
 * player ({@code OwnSparksLevelMixin}): our clash and metal sparks ({@link ClashFx#SPARKS}), the crit and enchanted-hit
 * stars and the sweep. A blow is the player's own when they are both its dealer and the thing that struck (a melee blow,
 * not their arrow): {@code LivingEntityOwnSparksMixin} wraps every blow taken this way, {@code PlayerOwnSparksMixin} a
 * vanilla swing (its sweep and crit stars), {@link ClashFx#met} a blow meeting a guard, and Combo Clash's own blows are
 * wrapped too ({@code CombatManagerOwnSparksMixin}). The crit stars the attacker's own client makes are stopped there
 * ({@code LocalPlayerOwnSparksMixin}), and so are Combo Clash's (its client {@code HitFx}).
 * <p>
 * What stays for the attacker: the white hit flash, hit-stop, blood and bone chips, the crit flash and punch
 * ({@link CritCue}), wood splinters, dust, and every sound.
 */
public final class OwnSparks {
	/** What a player's own blow doesn't show them. */
	private static final Set<ParticleType<?>> HIDDEN = Set.of(ClashFx.SPARKS, ParticleTypes.CRIT, ParticleTypes.ENCHANTED_HIT,
		ParticleTypes.SWEEP_ATTACK);

	/** The player whose blow is being worked out right now (the server thread only), or null. */
	private static @Nullable ServerPlayer striker;

	/** The strikers {@link #begin} put aside, to put back at {@link #end}. */
	private static final ArrayDeque<Optional<ServerPlayer>> PUT_ASIDE = new ArrayDeque<>();

	private OwnSparks() {
	}

	public static void init() {
		// (a blow begun and never ended, if something threw on the way, is forgotten at the tick's end)
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			PUT_ASIDE.clear();
			striker = null;
		});
	}

	/** {@code work} done as {@code who}'s blow ({@code who} not a player: no one's), then the one before put back. */
	public static <T> T as(@Nullable Entity who, Supplier<T> work) {
		ServerPlayer before = striker;
		striker = who instanceof ServerPlayer player ? player : null;
		try {
			return work.get();
		} finally {
			striker = before;
		}
	}

	/** {@link #as(Entity, Supplier)} with nothing to give back. */
	public static void as(@Nullable Entity who, Runnable work) {
		as(who, () -> {
			work.run();
			return null;
		});
	}

	/**
	 * From here on, until {@link #end}, it's {@code who}'s blow (for mixins that can only hook a method's start and end:
	 * Combo Clash's, {@code CombatManagerOwnSparksMixin}).
	 */
	public static void begin(@Nullable Entity who) {
		PUT_ASIDE.push(Optional.ofNullable(striker));
		striker = who instanceof ServerPlayer player ? player : null;
	}

	/** The blow {@link #begin} began is over. */
	public static void end() {
		striker = PUT_ASIDE.isEmpty() ? null : PUT_ASIDE.pop().orElse(null);
	}

	/** Whose own blow {@code source} is: a player who dealt it with their own hands (or a power from them), or null. */
	public static @Nullable ServerPlayer striker(DamageSource source) {
		return source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player ? player : null;
	}

	/** Whether {@code what} is a spark of a blow and the kind a player's own blow doesn't show them. */
	public static boolean spark(ParticleType<?> what) {
		return HIDDEN.contains(what);
	}

	/** Whether {@code packet}, about to go to {@code to}, is a spark of {@code to}'s own blow. */
	public static boolean hidden(ServerPlayer to, Packet<?> packet) {
		return striker == to && packet instanceof ClientboundLevelParticlesPacket particles && spark(particles.particle().getType());
	}
}
