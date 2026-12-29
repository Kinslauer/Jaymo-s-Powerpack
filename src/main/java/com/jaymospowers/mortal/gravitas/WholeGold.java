package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * All of It, the Solmeri's ultimate (Andy's picks, 2026-12-29: "they need an ultimate ability equivalent"), on C: for
 * {@link #TICKS} the gold covers the whole body (Kingdoms' {@code GravitasPlayers.whole}), every move hits at its full strength
 * ({@link GravitasKit#strength}), charged punches are drawn twice as fast and nothing throws them back. C again puts what is left
 * into one last punch where they aim ({@link #last}), the harder the more was left. Then their arms are bare for a minute.
 * <p>
 * It is their ninth and last: once all eight moves are theirs and the gold is over the shoulder it wakes in a fight as they did
 * ({@link Waking}). A lodestone keeps the pole on a tap of C, and has this by holding it ({@link #HOLD}).
 */
public final class WholeGold {
	/** What the key by the crosshair is told it is ({@link Waking.Moment}), and the slot that stands for C. */
	public static final String ID = "whole_gold";
	public static final int SLOT = 8;
	/** How long it lasts (ticks); a lodestone's C held this long is it, let go before that the pole. */
	public static final int TICKS = 300;
	static final int HOLD = 8;
	/** The last punch's harm (half hearts): with all of it left, and with next to nothing (an ordinary full punch's). */
	static final float LAST_MOST = 90.0F, LAST_LEAST = GravitasActs.BASE * ChargedPunch.FULL_HARM;
	/** Where the gold has to reach before it wakes: over the shoulder. */
	private static final int SHOULDER = 4;

	/** On a player: it has woken in them (kept through death). */
	public static final AttachmentType<Boolean> WOKE = AttachmentRegistry.create(JaymosPowers.id("gravitas_whole_gold"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));

	/** A lodestone's C, down since when (game time). */
	private static final Map<UUID, Long> HELD = new HashMap<>();

	private WholeGold() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(WholeGold::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HELD.clear());
	}

	// ---- either side --------------------------------------------------------------------------------------------------

	/** Whether {@code player} has it: it has woken, and the moves are theirs now. */
	public static boolean has(Player player) {
		return player.getAttachedOrElse(WOKE, false) && GravitasKit.has(player);
	}

	/** Whether {@code player} has earned it, and it only waits for its moment. */
	public static boolean waking(Player player) {
		return !player.getAttachedOrElse(WOKE, false) && GravitasKit.has(player) && GravitasKit.nextAny(player) == null && GravitasKit.reach(player) >= SHOULDER;
	}

	/** Whether the gold covers {@code e}'s whole body now: a player's, or one of the Solmeri's. */
	public static boolean on(LivingEntity e) {
		return SolmereArms.golden(e);
	}

	public static Component name() {
		return Component.translatable("gravitas.jaymospowers." + ID);
	}

	// ---- the key ------------------------------------------------------------------------------------------------------

	/** C, for one with the blood: this, a lodestone's pole, or both (a tap and a hold). */
	public static void key(ServerPlayer player, boolean down) {
		if (down && Waking.ultimate(player)) {
			return;
		}
		if (!has(player)) {
			Lodestones.ultimate(player, down);
		} else if (!Lodestones.has(player)) {
			if (down) {
				press(player);
			}
		} else if (down) {
			HELD.put(player.getUUID(), player.level().getGameTime());
		} else if (HELD.remove(player.getUUID()) != null) {
			Lodestones.ultimate(player, true);
		}
	}

	/** Called by Kingdoms (reflection): All of It picked on the heritage wheel. False if it hasn't woken in {@code player}: the ordinary one goes. */
	public static boolean wheel(ServerPlayer player) {
		if (!has(player)) {
			return false;
		}
		press(player);
		return true;
	}

	private static void press(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator()) {
			return;
		}
		if (on(player)) {
			last(player);
			return;
		}
		if (SolmereArms.failing(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.gravitas.failing").withStyle(ChatFormatting.DARK_GREEN));
			return;
		}
		int wait = SolmereArms.wholeWait(player);
		if (wait > 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.mortal.wait", name(), (wait + 19) / 20).withStyle(ChatFormatting.GRAY));
			return;
		}
		begin(player);
	}

	private static boolean begin(ServerPlayer player) {
		if (!SolmereArms.whole(player, TICKS)) {
			return false;
		}
		player.sendOverlayMessage(name().copy().withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
		shown(player.level(), player);
		return true;
	}

	/** The gold runs out over {@code who}: seen, heard and felt. */
	static void shown(ServerLevel level, LivingEntity who) {
		Vec3 at = who.position().add(0.0, who.getBbHeight() * 0.5, 0.0);
		AirFx.shockwave(level, who.position(), 5.0F);
		AirFx.blast(level, at, 2.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.8F, 1.3F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.7F, 1.2F);
		Shakes.around(level, at, 24.0, 0.9F);
	}

	/** What is left of it in one punch where {@code player} aims; it is spent as that lands. */
	private static void last(ServerPlayer player) {
		float left = Mth.clamp(SolmereArms.wholeLeft(player) / (float)TICKS, 0.0F, 1.0F);
		if (ChargedPunch.last(player.level(), player, harm(left))) {
			player.sendOverlayMessage(name().copy().withStyle(ChatFormatting.GOLD));
		}
	}

	/** How hard the last punch is with {@code left} (0 to 1) of the time still to go. */
	static float harm(float left) {
		return Mth.lerp(left, LAST_LEAST, LAST_MOST);
	}

	/** {@code user}'s last punch has gone: their arms are bare. */
	static void spent(LivingEntity user) {
		if (user instanceof ServerPlayer player) {
			SolmereArms.wholeSpent(player);
		}
	}

	// ---- waking -------------------------------------------------------------------------------------------------------

	/** Whether this moment of {@code player}'s fight with {@code foes} asks for it: hurt badly, or with three of them on you. */
	static boolean asks(ServerPlayer player, List<LivingEntity> foes) {
		return player.getHealth() < player.getMaxHealth() * 0.5F || foes.stream().filter(foe -> foe.distanceTo(player) < 6.0F).count() >= 3;
	}

	/** Its key pressed in its moment: theirs from now on, and it begins. */
	static void woke(ServerPlayer player) {
		player.setAttached(WOKE, true);
		begin(player);
	}

	private static void tick(MinecraftServer server) {
		if (HELD.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Long>> it = HELD.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> held = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(held.getKey());
			if (player == null) {
				it.remove();
			} else if (player.level().getGameTime() - held.getValue() >= HOLD) {
				it.remove();
				press(player);
			}
		}
	}
}
