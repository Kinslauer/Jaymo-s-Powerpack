package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * A white symbiote the {@link ReefKing} has turned. Andy (2026-12-30): "the white symbiotes under his control should be specifically
 * evil, so their healing doesnt work"; whose he can turn: "Players and townsfolk".
 * <ul>
 * <li><b>A player's:</b> where he'd tear a black or a red one off its wearer ({@link ReefKing#rip}), the white he turns, still on them.
 * Till he's down, or they're away from him, it mends nobody: V fires plain Web Shots, Recoil hurts players as it does anything else, it never
 * takes the wheel to heal, and there's no pale burst ({@link WebSymbioteCleanse}).</li>
 * <li><b>Townsfolk's:</b> somebody a loose white one is on can be {@link Taken} as anybody can. It stays white and fights for him, and
 * goes its own way again when they're freed.</li>
 * </ul>
 */
public final class KingsWhite {
	private static final int BLACK = 0x16121C, RED = 0xD91622;

	/** On a player: he has turned the white one they wear. Everyone's told, for the menu and the shots. */
	static final AttachmentType<Boolean> TURNED = AttachmentRegistry.create(JaymosPowers.id("reef_king_turned"),
		b -> b.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private KingsWhite() {
	}

	/** (Only so that {@link #TURNED} is known on both sides before anybody joins.) */
	static void register() {
	}

	/** Whether {@code entity} wears a white one that's his now. */
	public static boolean is(@Nullable Entity entity) {
		if (entity == null || WebSymbioteStrains.of(entity) != WebSymbioteStrain.WHITE) {
			return false;
		}
		return entity instanceof Player player ? WebSymbiote.isBonded(player) && player.getAttachedOrElse(TURNED, false) : Taken.is(entity);
	}

	/** He turns the white one {@code player} wears. */
	static void turn(ServerLevel level, Mob king, ServerPlayer player) {
		player.setAttached(TURNED, true);
		// (if it was off mending somebody, that's over)
		WebSymbiote.letGoOfWheel(player);
		player.hurtServer(level, level.damageSources().mobAttack(king), 6.0F);
		level.sendParticles(ParticleTypes.SQUID_INK, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.4, 0.8, 0.4, 0.1);
		MagicFx.ring(level, player.position().add(0.0, 1.0, 0.0), 2.4F, RED);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_AGITATED, SoundSource.HOSTILE, 1.8F, 0.6F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.turned").withStyle(ChatFormatting.DARK_RED));
	}

	/** Once a second while he has it: black wells off the white. */
	static void shows(ServerPlayer player) {
		ServerLevel level = player.level();
		level.sendParticles(MagicFx.wisp(BLACK, 1.2F), player.getX(), player.getY() + 1.0, player.getZ(), 8, 0.35, 0.7, 0.35, 0.02);
		level.sendParticles(MagicFx.wisp(RED, 0.7F), player.getX(), player.getY() + 1.0, player.getZ(), 3, 0.35, 0.7, 0.35, 0.02);
	}

	/** He has lost his hold on {@code player}'s. */
	static void loose(ServerPlayer player) {
		boolean his = is(player);
		if (player.removeAttached(TURNED) != null && his) {
			MagicFx.ring(player.level(), player.position().add(0.0, 1.0, 0.0), 2.4F, WebSymbioteStrains.WHITE);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.unturned").withStyle(ChatFormatting.WHITE));
		}
	}
}
