package com.jaymospowers.combat;

import java.util.Set;
import java.util.function.Supplier;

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
 * Andy then (2026-12-03), of the list: the clash and metal sparks "can stay", the sweep arc "needs to stay". So only the
 * crit and enchanted-hit stars of a player's own blow are kept from them.
 * <p>
 * While a blow a player dealt with their own hands is worked out on the server ({@code LivingEntityOwnSparksMixin} wraps
 * every {@code hurtServer} in {@link #as}), the stars it throws (ours: a blow at its sweet spot, armour bitten through,
 * a named weapon's) go to everyone near but that player ({@code OwnSparksLevelMixin}). Vanilla's crit stars go to
 * watchers only ({@code ServerPlayerOwnSparksMixin}); the ones the attacker's own client makes aren't made
 * ({@code LocalPlayerOwnSparksMixin}), and nor are the fight's own ({@code Fighting#clashFeel} throws them as yours).
 * <p>
 * What stays for the attacker: the clash and metal sparks, the sweep, the white hit flash, hit-stop, blood and bone
 * chips, the crit flash and punch ({@link CritCue}), wood splinters, dust, and every sound.
 */
public final class OwnSparks {
	/** What a player's own blow doesn't show them. */
	private static final Set<ParticleType<?>> HIDDEN = Set.of(ParticleTypes.CRIT, ParticleTypes.ENCHANTED_HIT);

	/** The player whose blow is being worked out right now (the server thread only), or null. */
	private static @Nullable ServerPlayer striker;

	private OwnSparks() {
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

	/** Whose own blow {@code source} is: a player who dealt it with their own hands (or a power from them), or null. */
	public static @Nullable ServerPlayer striker(DamageSource source) {
		return source.getEntity() instanceof ServerPlayer player && source.getDirectEntity() == player ? player : null;
	}

	/** Whether {@code what} is a kind of star a player's own blow doesn't show them. */
	public static boolean spark(ParticleType<?> what) {
		return HIDDEN.contains(what);
	}

	/** Whether {@code packet}, about to go to {@code to}, is a star of {@code to}'s own blow. */
	public static boolean hidden(ServerPlayer to, Packet<?> packet) {
		return striker == to && packet instanceof ClientboundLevelParticlesPacket particles && spark(particles.particle().getType());
	}
}
