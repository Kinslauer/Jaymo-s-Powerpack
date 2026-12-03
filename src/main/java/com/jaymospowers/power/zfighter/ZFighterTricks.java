package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Tricks (Z Fighter beat sheet, J4): a master pays for a job done by showing you a trick on the spot. He shows it once
 * (a short demo: he swings, a small ki blast leaves his hand and bursts a few blocks off, harmless), and one technique
 * you already know comes off your hands a little quicker after: {@link #CUT} of its cooldown for each trick it has, up to
 * {@link #MOST} on any one technique. The technique is the one on your quick key (G) if it can still take one, else your
 * charged one (V), else whichever you know with the fewest. With every technique you know at {@link #MOST}, the job pays
 * TP alone.
 */
final class ZFighterTricks {
	/** A trick's share off its technique's cooldown, and the most tricks one technique takes. */
	static final float CUT = 0.08F;
	static final int MOST = 3;
	/** The techniques a trick can go on: the ones with a cooldown of their own on G or V. */
	static final int[] TAKES = {ZFighterTraining.KI_BLAST, ZFighterTraining.KI_DISC, ZFighterTraining.HOMING_VOLLEY, ZFighterTraining.SOLAR_FLASH,
		ZFighterTraining.KI_BARRIER, ZFighterTraining.KI_WAVE};
	static final int DEMO_COLOR = 0x9FE3FF;

	/** Tricks per technique (index = technique), saved on the player. */
	public static final AttachmentType<List<Integer>> TRICKS = AttachmentRegistry.create(JaymosPowers.id("zfighter_tricks"),
		builder -> builder.persistent(Codec.INT.listOf()).copyOnDeath());

	private ZFighterTricks() {
	}

	static int of(ServerPlayer player, int technique) {
		List<Integer> tricks = player.getAttached(TRICKS);
		return tricks == null || technique < 0 || technique >= tricks.size() ? 0 : tricks.get(technique);
	}

	/** (Hook in {@link ZFighterPower#cooldown}) The quick (BLAST) and charged (WAVE) slots' cooldowns, cut by their technique's tricks. */
	static int cooldown(ServerPlayer player, int slot, int ticks) {
		ZFighterTraining.Data data = ZFighterTraining.of(player);
		int technique = slot == ZFighterState.BLAST ? data.quick() : slot == ZFighterState.WAVE ? data.charged() : -1;
		int tricks = of(player, technique);
		return tricks <= 0 ? ticks : Math.max(1, Math.round(ticks * (1.0F - CUT * tricks)));
	}

	/** Which technique the next trick goes on, or -1 when every one he knows is full. */
	static int next(ServerPlayer player) {
		ZFighterTraining.Data data = ZFighterTraining.of(player);
		if (takes(data.quick()) && data.knows(data.quick()) && of(player, data.quick()) < MOST) {
			return data.quick();
		}
		if (takes(data.charged()) && data.knows(data.charged()) && of(player, data.charged()) < MOST) {
			return data.charged();
		}
		int best = -1;
		for (int technique : TAKES) {
			if (data.knows(technique) && of(player, technique) < MOST && (best < 0 || of(player, technique) < of(player, best))) {
				best = technique;
			}
		}
		return best;
	}

	private static boolean takes(int technique) {
		for (int t : TAKES) {
			if (t == technique) {
				return true;
			}
		}
		return false;
	}

	/**
	 * {@code master} shows {@code player} a trick: the demo, his line naming the technique, and the trick kept. Null if
	 * there was nothing left to teach (no demo); otherwise the technique's name.
	 */
	static @Nullable Component show(ServerPlayer player, LivingEntity master) {
		int technique = next(player);
		if (technique < 0) {
			return null;
		}
		List<Integer> tricks = new ArrayList<>(player.getAttachedOrElse(TRICKS, List.of()));
		while (tricks.size() <= technique) {
			tricks.add(0);
		}
		tricks.set(technique, tricks.get(technique) + 1);
		player.setAttached(TRICKS, List.copyOf(tricks));
		demo(player.level(), master, player);
		return Component.translatable(ZFighterLineage.techniqueKey(player, technique));
	}

	/** He turns half away from you, swings, and a small blast leaves his hand and bursts a few blocks off. */
	static void demo(ServerLevel level, LivingEntity master, ServerPlayer player) {
		Vec3 eyes = master.getEyePosition();
		Vec3 toward = player.position().subtract(master.position());
		Vec3 aside = new Vec3(-toward.z, 0.0, toward.x);
		aside = aside.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : aside.normalize();
		Vec3 hand = eyes.add(aside.scale(0.5)).subtract(0.0, 0.4, 0.0);
		Vec3 burst = hand.add(aside.scale(4.0));
		master.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (master instanceof net.minecraft.world.entity.Mob mob) {
			mob.getLookControl().setLookAt(burst.x, burst.y, burst.z);
		}
		MagicFx.orb(level, hand, 0.25F, DEMO_COLOR, 6);
		MagicFx.stroke(level, hand, burst, 0.15F, DEMO_COLOR);
		MagicFx.blast(level, burst, 0.8F, DEMO_COLOR);
		level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.FIRECHARGE_USE, SoundSource.NEUTRAL, 0.5F, 1.6F);
		level.playSound(null, burst.x, burst.y, burst.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 0.3F, 1.8F);
	}
}
