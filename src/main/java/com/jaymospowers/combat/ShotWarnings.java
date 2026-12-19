package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Shots at you (Andy's accessibility pick i5, 2026-12-19): the blow warnings cover melee only, so a shot from off screen was
 * heard (the draw) but never seen. Now whoever has drawn on you shows on your screen's edge from their side (the client's
 * {@code IncomingBlowsClient}), a glow with a small dot in place of a blow's chevron, from full draw until they shoot: a bow
 * or trident fully drawn, a crossbow loaded, a gunner taking aim ({@code FutureGuns}), a player's gun up at the eye. A mob
 * counts when you are its target; a player when they look straight at you. Every {@link #EVERY} ticks each player is sent the
 * ones drawn on them just now (only when that changes).
 */
public final class ShotWarnings {
	/** How often each player's shooters are looked for (ticks), and how far (blocks). */
	static final int EVERY = 4;
	static final double RANGE = 48.0;
	/** A bow or trident is fully drawn after this many ticks of use. */
	static final int BOW_FULL = 20, TRIDENT_FULL = 10;
	/** A player shooter counts as aiming at you within this many degrees of looking at your middle. */
	static final double PLAYER_AIM_DEGREES = 6.0;
	private static final double PLAYER_AIM_COS = Math.cos(Math.toRadians(PLAYER_AIM_DEGREES));

	/** Server to client: the entity ids drawn on you just now (empty: none). */
	public record Aimed(List<Integer> shooters) implements CustomPacketPayload {
		public static final Type<Aimed> TYPE = new Type<>(JaymosPowers.id("shot_warnings"));
		public static final StreamCodec<ByteBuf, Aimed> CODEC = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).map(Aimed::new, Aimed::shooters);

		@Override
		public Type<Aimed> type() {
			return TYPE;
		}
	}

	/** Each player's shooters as last sent (pruned on leaving). */
	private static final Map<UUID, List<Integer>> SENT = new HashMap<>();

	private ShotWarnings() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Aimed.TYPE, Aimed.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(ShotWarnings::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT.remove(handler.player.getUUID()));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			List<Integer> shooters = new ArrayList<>(2);
			if (player.isAlive() && !player.isSpectator()) {
				AABB box = player.getBoundingBox().inflate(RANGE);
				for (LivingEntity shooter : player.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive() && drawn(e))) {
					if (on(shooter, player)) {
						shooters.add(shooter.getId());
					}
				}
			}
			List<Integer> before = SENT.get(player.getUUID());
			if (shooters.equals(before == null ? List.of() : before)) {
				continue;
			}
			if (shooters.isEmpty()) {
				SENT.remove(player.getUUID());
			} else {
				SENT.put(player.getUUID(), shooters);
			}
			if (ServerPlayNetworking.canSend(player, Aimed.TYPE)) {
				ServerPlayNetworking.send(player, new Aimed(shooters));
			}
		}
	}

	/** Whether {@code shooter} has a shot ready: a bow or trident fully drawn, a crossbow loaded, a gun aimed. */
	static boolean drawn(LivingEntity shooter) {
		if (shooter.isUsingItem()) {
			ItemStack using = shooter.getUseItem();
			if (using.getItem() instanceof BowItem && shooter.getTicksUsingItem() >= BOW_FULL
				|| using.getItem() instanceof TridentItem && shooter.getTicksUsingItem() >= TRIDENT_FULL) {
				return true;
			}
		}
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = shooter.getItemInHand(hand);
			if (held.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(held)) {
				return true;
			}
		}
		if (shooter instanceof Mob mob && com.jaymospowers.power.chrono.future.FutureGuns.aiming(mob)) {
			return true;
		}
		// (a TaCZ gun up at the eye; asked only of whoever holds one of TaCZ's items, as the asking goes by reflection)
		ItemStack main = shooter.getMainHandItem();
		return !main.isEmpty() && "tacz".equals(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(main.getItem()).getNamespace())
			&& com.jaymospowers.armory.TaczGuns.aiming(shooter);
	}

	/** Whether {@code shooter}'s shot is meant for {@code target}: a mob's target, or a player looking straight at them, in sight. */
	static boolean on(LivingEntity shooter, ServerPlayer target) {
		if (shooter instanceof Mob mob) {
			return mob.getTarget() == target && mob.hasLineOfSight(target);
		}
		if (shooter instanceof Player) {
			Vec3 to = target.getBoundingBox().getCenter().subtract(shooter.getEyePosition());
			double length = to.length();
			return length > 1.0E-3 && shooter.getLookAngle().dot(to.scale(1.0 / length)) >= PLAYER_AIM_COS && shooter.hasLineOfSight(target);
		}
		return false;
	}
}
