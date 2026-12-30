package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.AwakeningDeeds;
import com.jaymospowers.core.Powers;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;

/**
 * What a crater spider's bite does to a Web Slinger in the making (Andy's "Silk and fire" picks: slow). It works through you over
 * {@link #TURNS} rather than all at once: first a fever, and your own heart pounding in your ears; then, from {@link #SENSES}, your
 * hands stick to any wall you brush against in the air, and you hear danger just before it lands; and then the power
 * wakes ({@link AwakeningDeeds#wake}). Dying first undoes it: you'd have to be bitten again.
 */
public final class SpiderBite {
	/** From the bite to the power (ticks), and when the hands and the hearing come in. */
	public static final int TURNS = 3600, SENSES = 1700;
	/** Your heart, this far apart (ticks) at the bite and by the end. */
	static final int SLOW_BEAT = 44, FAST_BEAT = 16;
	/** The fever: it comes over you this often (ticks) and this long, while it lasts. */
	static final int FEVER_EVERY = 400, FEVER_FOR = 140;
	/** Danger is listened for this often, and heard no oftener than this (ticks). */
	static final int LISTEN_EVERY = 2, HEARD_REST = 16;
	/** Hands that stick hold you up at most this long at a time (ticks), then slip. */
	public static final int HOLD = 50;

	/** Ticks since the bite. Saved; the server's own. */
	public static final AttachmentType<Integer> BITTEN = AttachmentRegistry.create(JaymosPowers.id("spider_bite"), builder -> builder.persistent(Codec.INT));
	/** The hands stick and the ears hear: told to the one bitten, whose own game holds them to walls. */
	public static final AttachmentType<Boolean> SENSING = AttachmentRegistry.create(JaymosPowers.id("spider_bite_sensing"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
	/** When (ticks after the bite) danger was last heard. */
	private static final AttachmentType<Integer> HEARD = AttachmentRegistry.create(JaymosPowers.id("spider_bite_heard"));

	private SpiderBite() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SpiderBite::tick);
	}

	/** Bitten: true if it's working through them now (it is Web they're set to awaken, and nothing has woken yet). */
	static boolean bite(ServerPlayer player) {
		if (player.hasAttached(BITTEN)) {
			// once is enough: a second only hurts
			return false;
		}
		if (!AwakeningDeeds.would(player, "web")) {
			return false;
		}
		player.setAttached(BITTEN, 0);
		player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, FEVER_FOR, 0, false, false));
		player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, SENSES, 0, false, false, true));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SPIDER_HURT, SoundSource.PLAYERS, 0.6F, 1.7F);
		return true;
	}

	/** Whether the hands stick and the ears hear yet. Both sides. */
	public static boolean sensing(Player player) {
		return Boolean.TRUE.equals(player.getAttached(SENSING));
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Integer t = player.getAttached(BITTEN);
			if (t != null && player.isAlive()) {
				tick(player, t);
			}
		}
	}

	static void tick(ServerPlayer player, int t) {
		if (Powers.of(player) != null || player.isSpectator()) {
			// something else woke first
			over(player);
			return;
		}
		if (t >= TURNS) {
			over(player);
			AwakeningDeeds.wake(player, "web");
			return;
		}
		player.setAttached(BITTEN, t + 1);
		float share = t / (float)TURNS;
		int beat = Mth.lerpInt(share, SLOW_BEAT, FAST_BEAT);
		if (t % beat == 0) {
			hear(player, SoundEvents.WARDEN_HEARTBEAT, 0.35F + 0.45F * share, 1.1F + 0.3F * share);
		}
		if (t < SENSES) {
			if (t % FEVER_EVERY == FEVER_EVERY - 1) {
				player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, FEVER_FOR, 0, false, false));
			}
			if (t % 30 == 0) {
				player.level().sendParticles(ParticleTypes.FALLING_WATER, player.getX(), player.getEyeY() + 0.1, player.getZ(), 2, 0.2, 0.1, 0.2, 0.0);
			}
			return;
		}
		if (!sensing(player)) {
			player.setAttached(SENSING, true);
		}
		if (player.horizontalCollision && !player.onGround()) {
			// held by the hands, not falling
			player.resetFallDistance();
		}
		if (t % LISTEN_EVERY == 0 && t - player.getAttachedOrElse(HEARD, -HEARD_REST) >= HEARD_REST && WebSenseCue.danger(player, player.level())) {
			player.setAttached(HEARD, t);
			hear(player, SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 2.0F);
		}
	}

	private static void over(ServerPlayer player) {
		player.removeAttached(BITTEN);
		player.removeAttached(SENSING);
		player.removeAttached(HEARD);
	}

	/** A sound in their own ears only. */
	private static void hear(ServerPlayer player, SoundEvent sound, float volume, float pitch) {
		player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), SoundSource.PLAYERS, player.getX(), player.getEyeY(),
			player.getZ(), volume, pitch, player.getRandom().nextLong()));
	}
}
