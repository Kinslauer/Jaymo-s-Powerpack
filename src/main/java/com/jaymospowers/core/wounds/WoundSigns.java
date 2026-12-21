package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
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
 * Wounds shown like potions (Andy, 2026-11-23: "there should be potion like indicators for when you are bleeding or have
 * breaks / lost limbs"): a player bleeding, with a broken bone or with a lost limb carries a matching effect, its level
 * the number of parts (two broken limbs: Broken Bone II). They only show the state ({@link Bleeding}, {@link Breaks},
 * {@link Dismember#MISSING}) and do nothing themselves; they're put right every {@link #CHECK_TICKS}, so milk or a cure
 * can't hide a wound for long.
 */
public final class WoundSigns {
	/** How often the effects are put right (ticks). */
	static final int CHECK_TICKS = 20;

	public static Holder<MobEffect> BLEEDING, HEAVY_BLEEDING, BROKEN_BONE, LOST_LIMB;

	private WoundSigns() {
	}

	/** The effect shows the state and does nothing on its own. */
	static final class Sign extends MobEffect {
		Sign(int colour) {
			super(MobEffectCategory.HARMFUL, colour);
		}
	}

	static void register() {
		BLEEDING = effect("bleeding", 0x8A0303);
		// (a heavy bleed, Bleeding#HEAVY, shows on its own as well: its level the parts bleeding heavily)
		HEAVY_BLEEDING = effect("heavy_bleeding", 0xD01010);
		BROKEN_BONE = effect("broken_bone", 0xE3D9BF);
		LOST_LIMB = effect("lost_limb", 0x4A1010);
		ServerTickEvents.END_SERVER_TICK.register(WoundSigns::tick);
	}

	private static Holder<MobEffect> effect(String id, int colour) {
		return Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, ResourceKey.create(Registries.MOB_EFFECT, JaymosPowers.id(id)),
			new Sign(colour));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean alive = player.isAlive() && !player.isCreative() && !player.isSpectator();
			// (Andy's survival picks, 2026-12-21) the bleeding sign counts down to when the cuts close by themselves; a heavy
			// bleed never does, so it stays without an end
			show(player, BLEEDING, alive ? Integer.bitCount(Bleeding.bleeding(player)) : 0, alive ? Bleeding.ticksToClose(player) : -1);
			show(player, HEAVY_BLEEDING, alive ? Integer.bitCount(Bleeding.bleeding(player) & Bleeding.heavyParts(player)) : 0);
			show(player, BROKEN_BONE, alive ? Integer.bitCount(Breaks.broken(player)) : 0);
			show(player, LOST_LIMB, alive ? Integer.bitCount(Dismember.missing(player)) : 0);
		}
	}

	/** {@code count} parts: the effect at that level (count 1 is level I), or none. */
	private static void show(ServerPlayer player, Holder<MobEffect> sign, int count) {
		show(player, sign, count, -1);
	}

	/** How far (ticks) a shown countdown may drift from the true one before it's set again. */
	static final int DRIFT_TICKS = 40;

	/** As {@link #show(ServerPlayer, Holder, int)}, lasting {@code ticks} (a countdown), or for good when it's -1 or 0. */
	private static void show(ServerPlayer player, Holder<MobEffect> sign, int count, int ticks) {
		MobEffectInstance shown = player.getEffect(sign);
		if (count > 0 && ticks > 0) {
			// (a little past the true end, so the sign never runs out a moment before the cut closes)
			int want = ticks + CHECK_TICKS;
			if (shown == null || shown.getAmplifier() != count - 1 || shown.isInfiniteDuration()
				|| Math.abs(shown.getDuration() - want) > DRIFT_TICKS) {
				player.forceAddEffect(new MobEffectInstance(sign, want, count - 1, false, false, true), null);
			}
			return;
		}
		if (count <= 0) {
			if (shown != null) {
				player.removeEffect(sign);
			}
			return;
		}
		if (shown == null || shown.getAmplifier() != count - 1 || !shown.isInfiniteDuration()) {
			player.forceAddEffect(new MobEffectInstance(sign, MobEffectInstance.INFINITE_DURATION, count - 1, false, false, true), null);
		}
	}
}
