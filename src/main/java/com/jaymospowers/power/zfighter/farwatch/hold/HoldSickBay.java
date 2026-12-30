package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Wounds;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/**
 * The sick bay (Andy's pick, 2026-12-30: "where you're taken if you go down nearby"): go down anywhere in the hold and somebody carries you up to one of its beds and has you
 * on your feet. Its medics see to anyone else who asks.
 */
final class HoldSickBay {
	/** How long you lie there before anybody has you up (ticks). */
	private static final int LIES = 60, DARK = 50;
	private static final int BEDS = 6;
	private static final String KEY = "talk.jaymospowers.hold.";

	private static final Map<UUID, Integer> LYING = new HashMap<>();

	private HoldSickBay() {
	}

	static void forget() {
		LYING.clear();
	}

	/** By the {@code i}th of the beds nearest the door. */
	static HoldPlan.Spot bed(int i) {
		int k = Math.floorMod(i, BEDS), side = k % 2 == 0 ? 1 : -1;
		return new HoldPlan.Spot(41.5 + k / 2 * 5, HoldPlan.UPPER + 1.0, side * 7 + 0.5, side > 0 ? 180.0F : 0.0F);
	}

	static void tick(ServerLevel hold, int now) {
		for (ServerPlayer player : List.copyOf(hold.players())) {
			if (!Downed.isDowned(player) || !player.isAlive()) {
				LYING.remove(player.getUUID());
			} else if (now - LYING.computeIfAbsent(player.getUUID(), id -> now) >= LIES) {
				LYING.remove(player.getUUID());
				carried(hold, player);
			}
		}
	}

	/** {@code player} comes round in there. */
	static void carried(ServerLevel hold, ServerPlayer player) {
		player.stopRiding();
		if (!FarwatchHold.put(player, bed(Math.floorMod(player.getUUID().hashCode(), BEDS)))) {
			return;
		}
		Downed.getUp(hold, player);
		Wounds.healAll(player);
		player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, DARK, 0, false, false, false));
		player.sendOverlayMessage(Component.translatable("hold.jaymospowers.carried").withStyle(ChatFormatting.GOLD));
		hold.playSound(null, player.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.NEUTRAL, 0.6F, 1.2F);
	}

	/** {@code player} asks {@code medic} to see to them. */
	static void talk(ServerPlayer player, LivingEntity medic) {
		ZFighterNpcs.ask(player, medic, Component.translatable(KEY + "medic." + medic.getRandom().nextInt(5)), List.of(ZFighterNpcs.Option.of(KEY + "opt.mend", true, () -> {
			if (medic.isAlive() && player.isAlive()) {
				boolean hurt = player.getHealth() < player.getMaxHealth() || !Wounds.patchedUp(player);
				Wounds.healAll(player);
				player.level().playSound(null, player.blockPosition(), SoundEvents.BREWING_STAND_BREW, SoundSource.NEUTRAL, 0.6F, 1.2F);
				ZFighterNpcs.ask(player, medic, Component.translatable(KEY + (hurt ? "mended" : "sound")), List.of());
			}
		})));
	}
}
