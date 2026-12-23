package com.jaymoskingdoms;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * The Cast Out road's empty map on Ember's Atlas (Andy, 2026-12-23: "Build it"): while your own kind are still turning
 * you away ({@link StoryHard#castOutActive}), this hidden effect is kept on you, and the rules Jaymo's Powers writes for
 * Ember's Atlas ({@code compat.EmbersAtlasRules}) take its minimap, world map and markers away while it holds. Our own
 * maps go blank by {@code client.CastOutMap} as before. The effect does nothing itself and shows no icon.
 */
public final class Unmapped {
	/** Put back this often (ticks), lasting this long, so it never runs out between. */
	static final int EVERY = 20, LASTS = 60;

	public static Holder<MobEffect> UNMAPPED;

	private Unmapped() {
	}

	static final class Effect extends MobEffect {
		Effect() {
			super(MobEffectCategory.NEUTRAL, 0x6B5A3E);
		}
	}

	static void register() {
		UNMAPPED = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, ResourceKey.create(Registries.MOB_EFFECT, JaymosKingdoms.id("unmapped")),
			new Effect());
		ServerTickEvents.END_SERVER_TICK.register(Unmapped::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (StoryHard.castOutActive(player)) {
				player.addEffect(new MobEffectInstance(UNMAPPED, LASTS, 0, true, false, false));
			} else if (player.hasEffect(UNMAPPED)) {
				player.removeEffect(UNMAPPED);
			}
		}
	}
}
