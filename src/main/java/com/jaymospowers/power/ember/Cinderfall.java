package com.jaymospowers.power.ember;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.smoke.SmokePower;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Cinderfall, the Emberborn's storm of fire (Andy, 2026-12-09: "a variant for smoke emberborn, so it isnt locked to sorcery";
 * his picks: every Emberborn gets a smaller one, Emberborn with the Smoke power the full smoky one). It has no key of its own:
 * it lives on the ] wheel's Powers ring and goes with the Use readied move key, as the Flame Avatar's extra moves do. It needs
 * a full heat gauge ({@link RunningHot}: the fight has to be going hot, and the six seconds at the top before it bursts are the
 * moment) and spends all of it; then it waits {@link #COOLDOWN}. The storm itself is {@link FireRain}'s:
 * {@link FireRain.Kind#CINDER} with Smoke, {@link FireRain.Kind#CINDER_SMALL} without.
 */
public final class Cinderfall {
	/** Ticks before the next one: two minutes. */
	public static final int COOLDOWN = 20 * 120;

	/** The readied key's press (it carries nothing: the server checks everything). */
	public record Cast() implements CustomPacketPayload {
		public static final Type<Cast> TYPE = new Type<>(JaymosPowers.id("cinderfall"));
		public static final StreamCodec<ByteBuf, Cast> CODEC = StreamCodec.unit(new Cast());

		@Override
		public Type<Cast> type() {
			return TYPE;
		}
	}

	/** When each player may call it again (game time). */
	private static final Map<UUID, Long> READY = new HashMap<>();

	private Cinderfall() {
	}

	public static void init() {
		FireRain.init();
		PayloadTypeRegistry.serverboundPlay().register(Cast.TYPE, Cast.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Cast.TYPE, (payload, context) -> com.jaymospowers.combat.strings.AbilityLinks.waits(context.player(), true, () -> cast(context.player())));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> READY.clear());
	}

	/** Whether {@code player} can ever call it: Emberborn blood, any power or none (both sides). */
	public static boolean known(net.minecraft.world.entity.player.Player player) {
		return EmberKindle.ember(player);
	}

	/** {@code player} calls it, if they can now. */
	static void cast(ServerPlayer player) {
		if (!known(player) || !player.isAlive() || player.isSpectator() || FireRain.raining(player)) {
			return;
		}
		long now = player.level().getGameTime();
		long ready = READY.getOrDefault(player.getUUID(), 0L);
		if (now < ready) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.cinderfall.wait", (ready - now + 19) / 20));
			return;
		}
		if (!RunningHot.full(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.cinderfall.cold"));
			return;
		}
		if (!start(player, Powers.has(player, SmokePower.INSTANCE))) {
			return;
		}
		RunningHot.spend(player);
		READY.put(player.getUUID(), now + COOLDOWN);
	}

	/**
	 * Cinderfall for anyone ({@code caster}, a player or a gifted Smoke Emberborn ruler): the smoky one or the small one, where the
	 * caster aims. A player gets the film.
	 */
	public static boolean start(LivingEntity caster, boolean smoke) {
		return FireRain.start(caster, FireRain.aim(caster), smoke ? FireRain.Kind.CINDER : FireRain.Kind.CINDER_SMALL, 1.0F,
			caster instanceof ServerPlayer);
	}
}
