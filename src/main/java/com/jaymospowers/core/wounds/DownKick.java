package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.finisher.ExecutionLock;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.power.darktide.DarktideStatus;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The one thing a downed player can do but crawl. Andy's pick (2026-12-27): "Crawl, plus one kick": left click kicks a foe
 * standing over you back a step, with no damage, and it takes {@link #COOLDOWN} ticks to come back. Caught standing over
 * you to finish you, an executioner is floored and you're spared, whether it's a monster, a person or another player.
 * Needs you awake, a whole leg, and the ground under you; with nobody in reach nothing is spent.
 * <p>
 * Trained fighters who are down do the same ({@link DownedFight}). Costs nothing but the moment a kick is on its way.
 */
public final class DownKick {
	/** Ticks till the leg is ready again. */
	public static final int COOLDOWN = 160;
	/** How far a kick reaches (blocks, past half the body kicked), and how far above or below. */
	static final double REACH = 2.0, HIGH = 1.6;
	/** A player's knee comes up this long before the foot lands (ticks): quick, as they've pressed for it. */
	public static final int WINDUP = 3;
	/** How hard it sends them back (blocks a tick, along and up) and how long it checks them (ticks). */
	static final double SHOVE = 0.62, LIFT = 0.12;
	static final int CHECK = 12;
	private static final float SHAKE = 0.5F;

	/** Client to server: attack pressed while down. */
	public record Kick() implements CustomPacketPayload {
		public static final Type<Kick> TYPE = new Type<>(JaymosPowers.id("down_kick"));
		public static final StreamCodec<ByteBuf, Kick> CODEC = StreamCodec.unit(new Kick());

		@Override
		public Type<Kick> type() {
			return TYPE;
		}
	}

	/** A kick on its way: at whom, and when it lands (game time). */
	private record Coming(LivingEntity foe, long at) {
	}

	private static final Map<UUID, Coming> COMING = new HashMap<>();
	/** When each player's leg is ready again (game time). */
	private static final Map<UUID, Long> READY = new HashMap<>();

	private DownKick() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Kick.TYPE, Kick.CODEC);
		if (!FightModules.DOWN_KICK) {
			ServerPlayNetworking.registerGlobalReceiver(Kick.TYPE, (payload, ctx) -> { });
			return;
		}
		ServerPlayNetworking.registerGlobalReceiver(Kick.TYPE, (payload, ctx) -> kick(ctx.player()));
		ServerTickEvents.END_SERVER_TICK.register(DownKick::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> COMING.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			COMING.clear();
			READY.clear();
		});
	}

	/** Whether {@code player} could kick at all, lying there: awake, on the ground, not being carried, a whole leg. */
	public static boolean able(Player player) {
		return Downed.isDowned(player) && Downed.awake(player) && !Downed.adrift(player) && !Carry.isCarried(player) && !player.isPassenger()
			&& !player.hasAttached(Downed.RISING) && leg(player) != 0;
	}

	/** The leg {@code body} kicks with: 1 the right, -1 the left if the right is broken or gone, 0 if both are. */
	public static int leg(LivingEntity body) {
		int gone = Dismember.missing(body) & ~com.jaymospowers.core.Prosthetics.fitted(body) | Wounds.brokenLimbs(body);
		return (gone & Dismember.RIGHT_LEG) == 0 ? 1 : (gone & Dismember.LEFT_LEG) == 0 ? -1 : 0;
	}

	/** {@code player}'s kick, asked for. True if it went. */
	static boolean kick(ServerPlayer player) {
		if (!player.isAlive() || !able(player) || COMING.containsKey(player.getUUID())) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime(), ready = READY.getOrDefault(player.getUUID(), 0L);
		if (now < ready && ready - now <= COOLDOWN) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.kick_wait", (ready - now + 19) / 20).withStyle(ChatFormatting.GRAY));
			return false;
		}
		LivingEntity held = holder(level, player);
		LivingEntity foe = held != null ? held : over(level, player);
		if (foe == null) {
			return false;
		}
		READY.put(player.getUUID(), now + COOLDOWN);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE, SoundSource.PLAYERS, 0.9F, 0.7F);
		if (held != null) {
			// (its own kick is drawn with the throw-off: ExecutionLock)
			spare(level, player, held);
			return true;
		}
		DownedFight.set(player, DownedFight.Act.KICK, now);
		COMING.put(player.getUUID(), new Coming(foe, now + WINDUP));
		return true;
	}

	/** Whoever is standing over {@code player} to finish them this moment, or null. */
	private static @Nullable LivingEntity holder(ServerLevel level, ServerPlayer player) {
		Integer id = player.getAttached(ExecutionLock.HELD);
		return id != null && level.getEntity(id) instanceof LivingEntity by ? by : null;
	}

	private static void spare(ServerLevel level, ServerPlayer player, LivingEntity by) {
		if (!(by instanceof Mob mob && MobExecutions.kicked(level, mob, player))) {
			// (a player's execution ends itself on its next tick, as it does when they struggle free)
			ExecutionLock.heave(player);
		}
	}

	/** The nearest foe on their feet within reach: one coming to execute them first, then anyone hostile or fighting them. */
	private static @Nullable LivingEntity over(ServerLevel level, ServerPlayer player) {
		LivingEntity best = null;
		double nearest = Double.MAX_VALUE;
		Mob executioner = MobExecutions.executioner(player);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(REACH + 1.0),
			e -> e != player && e.isAlive() && !e.isSpectator() && !Downed.isDowned(e))) {
			if (!inReach(player, e)) {
				continue;
			}
			if (e == executioner) {
				return e;
			}
			double d = e.distanceToSqr(player);
			if (d < nearest && foe(player, e)) {
				best = e;
				nearest = d;
			}
		}
		return best;
	}

	private static boolean foe(ServerPlayer player, LivingEntity e) {
		if (e instanceof Player other) {
			// (another player only when they're at it: a friend come to help is never kicked away)
			return player.canHarmPlayer(other) && player.getLastHurtByMob() == other;
		}
		return e instanceof Mob mob && !(mob instanceof TamableAnimal tame && tame.isTame())
			&& (mob instanceof Enemy || mob.getTarget() == player || MobExecutions.fighting(mob, player));
	}

	/** Whether {@code foe} stands within a kick of {@code body}, lying there. */
	static boolean inReach(LivingEntity body, LivingEntity foe) {
		double reach = REACH + foe.getBbWidth() * 0.5;
		double dx = foe.getX() - body.getX(), dz = foe.getZ() - body.getZ();
		return dx * dx + dz * dz <= reach * reach && Math.abs(foe.getY() - body.getY()) <= HIGH;
	}

	private static void tick(MinecraftServer server) {
		if (COMING.isEmpty()) {
			return;
		}
		COMING.entrySet().removeIf(entry -> {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !Downed.isDowned(player)) {
				return true;
			}
			Coming c = entry.getValue();
			long now = player.level().getGameTime();
			if (now < c.at()) {
				return false;
			}
			if (now == c.at() && c.foe().isAlive() && c.foe().level() == player.level() && inReach(player, c.foe())) {
				land(player.level(), player, c.foe());
			}
			if (now < c.at() + DownedFight.KICK_SHOWN) {
				return false;
			}
			DownedFight.set(player, DownedFight.Act.NONE, now);
			return true;
		});
	}

	/** The foot lands: back a step, checked for a moment, not hurt. */
	static void land(ServerLevel level, LivingEntity from, LivingEntity foe) {
		if (foe instanceof Mob mob && from instanceof ServerPlayer player) {
			// (one on its way to execute them thinks better of it)
			MobExecutions.kicked(level, mob, player);
		}
		Vec3 away = foe.position().subtract(from.position()).horizontal();
		away = away.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, from.yBodyRot) : away.normalize();
		// (the heavier they are the less they go: a golem or a ravager hardly at all)
		double go = SHOVE * (1.0 - Math.min(0.8, foe.getAttributes().hasAttribute(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE)
			? foe.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE) : 0.0));
		foe.stopUsingItem();
		foe.setDeltaMovement(away.x * go, foe.onGround() ? LIFT : foe.getDeltaMovement().y, away.z * go);
		foe.needsSync = true;
		foe.syncVelocity = true;
		if (!Finishers.busy(foe)) {
			DarktideStatus.stun(foe, CHECK);
		}
		SoundSource source = from instanceof Player ? SoundSource.PLAYERS : SoundSource.HOSTILE;
		level.playSound(null, foe.getX(), foe.getY() + 0.4, foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, source, 1.0F, 0.75F);
		level.sendParticles(ParticleTypes.POOF, foe.getX(), foe.getY() + 0.35, foe.getZ(), 4, 0.12, 0.08, 0.12, 0.01);
		if (from instanceof ServerPlayer player) {
			Shakes.send(player, SHAKE, foe.position());
		}
		if (foe instanceof ServerPlayer struck) {
			Shakes.send(struck, SHAKE, from.position());
		}
	}

	/** The leg is ready at once (tests, and a fresh fall). */
	static void ready(Player player) {
		READY.remove(player.getUUID());
	}
}
