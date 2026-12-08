package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.ComboClashCompat;
import com.jaymospowers.core.wounds.Tripped;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The evasive vents (Andy, 2026-12-08, of Deepwoken's vent: "ours is the evasive, it should work the same way"). The
 * evasive is Combo Clash's: a full evasive meter (it fills as you're hit), spent by a dodge while you're held. When it
 * goes, it bursts out of you:
 * <ul>
 * <li>Everyone within {@link #RADIUS} blocks is thrown away from you ({@link #SHOVE}) and takes {@link #DAMAGE} as one of
 * your blows, enough to spoil what they were swinging (a blow landing mid wind-up spoils it, {@link Tempo}).</li>
 * <li>A parry, a block or a dodge takes it as it takes any blow: no throw for whoever met it so. A parry also leaves you
 * stuck, as a vent that meets no one does: no guard, no dodge, no blow and hardly a step for {@link #MISS_STUN} ticks.</li>
 * <li>It gets you up off your back ({@link Tripped#clear}) and out of a flinch.</li>
 * </ul>
 * Besides Combo Clash's own ways to it (its dash key while it has you stunned, Time Flow's stun), our dodge key does it
 * while a blow has you flinching or knocked flat ({@link Ask}, from {@code DodgeClient}). Not while your guard is broken,
 * nor while someone has you in a finisher's hold.
 */
public final class Vent {
	/** How far it reaches (blocks), how hard it throws (blocks a tick, out and up), and what it does to each. */
	public static final double RADIUS = 4.0, SHOVE = 1.1, LIFT = 0.35;
	public static final float DAMAGE = 1.0F;
	/** A vent that meets no one, or is parried, leaves you stuck this long (ticks). */
	public static final int MISS_STUN = 25;
	/** Our dodge key asks for it within this long of a blow landing (ticks). */
	public static final int ASK_WINDOW = 12;

	/** Client to server: the dodge key while flinching or knocked flat. */
	public record Ask() implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosPowers.id("vent"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = StreamCodec.unit(new Ask());

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Vents owed next tick (after Combo Clash's own evasive has run), by player, and when they were asked. */
	private static final Map<UUID, Long> SOON = new HashMap<>();
	/** The one venting just now, so a parry of it can be told apart. */
	private static ServerPlayer venting;
	private static boolean parried;

	private Vent() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, ctx) -> ask(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(Vent::tick);
		Guard.PARRIED.register((player, attacker, perfect) -> {
			if (venting != null && attacker == venting) {
				parried = true;
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> SOON.clear());
	}

	/** Either side: whether {@code player} is held in a way our dodge key vents out of (a blow's flinch, or flat on their back). */
	public static boolean held(Player player) {
		if (Tripped.tripped(player)) {
			return true;
		}
		Long struck = player.getAttached(Tempo.STRUCK);
		return Tempo.dodgeLocked(player) && struck != null && player.level().getGameTime() - struck <= ASK_WINDOW;
	}

	/** Combo Clash's evasive is going for {@code player} (its meter spent by it): the vent follows next tick. */
	public static void soon(ServerPlayer player) {
		SOON.put(player.getUUID(), player.level().getGameTime());
	}

	/** Our dodge key, held: a vent if the meter is full. */
	private static void ask(ServerPlayer player) {
		if (!held(player) || !ventable(player) || !ComboClashCompat.spendEvasive(player)) {
			return;
		}
		burst(player);
	}

	private static boolean ventable(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !ComboClashCompat.cantFight(player) && !PassiveBlocks.isBroken(player)
			&& !com.jaymospowers.core.finisher.ExecutionLock.locked(player);
	}

	private static void tick(MinecraftServer server) {
		if (SOON.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, Long> entry : Map.copyOf(SOON).entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				SOON.remove(entry.getKey());
			} else if (player.level().getGameTime() > entry.getValue()) {
				SOON.remove(entry.getKey());
				if (player.isAlive() && !player.isSpectator()) {
					burst(player);
				}
			}
		}
	}

	/** {@code player} vents: up and out of what held them, and everyone near thrown off. */
	public static void burst(ServerPlayer player) {
		ServerLevel level = player.level();
		Tripped.clear(player);
		Tempo.free(player);
		Vec3 at = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.0F, 0.9F);
		level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		for (int i = 0; i < 16; i++) {
			double angle = i * Math.PI * 2.0 / 16.0;
			level.sendParticles(ParticleTypes.CLOUD, at.x + Math.cos(angle) * 0.6, player.getY() + 0.2, at.z + Math.sin(angle) * 0.6, 0,
				Math.cos(angle), 0.05, Math.sin(angle), 0.35);
		}
		boolean met = false;
		parried = false;
		venting = player;
		try {
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RADIUS),
				e -> e != player && e.isAlive() && !e.isSpectator() && e.distanceToSqr(player) <= RADIUS * RADIUS && !e.isAlliedTo(player))) {
				boolean guarded = near instanceof Player other && (Guard.raised(other) || other instanceof ServerPlayer sp && ComboClashCompat.blocking(sp));
				near.setInvulnerableTime(0);
				boolean hit = near.hurtServer(level, player.damageSources().playerAttack(player), DAMAGE);
				if (!hit || guarded) {
					// parried, blocked or dodged: it holds its ground
					continue;
				}
				met = true;
				Vec3 away = near.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() > 1.0E-4 ? away.normalize() : player.getLookAngle().multiply(1.0, 0.0, 1.0).normalize();
				if (!Stances.immovable(near)) {
					near.push(away.x * SHOVE, LIFT, away.z * SHOVE);
					WallBang.knocked(near, player);
					near.needsSync = true;
				}
			}
		} finally {
			venting = null;
		}
		if (!met || parried) {
			stuck(player);
		}
	}

	/** A vent that met no one, or was parried: stuck in place a moment, as after any whiff. */
	private static void stuck(ServerPlayer player) {
		ComboClashCompat.stun(player, MISS_STUN);
		Tempo.lockGuard(player, MISS_STUN, false);
		Tempo.lockDodge(player, MISS_STUN);
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, MISS_STUN, 4, false, false));
	}
}
