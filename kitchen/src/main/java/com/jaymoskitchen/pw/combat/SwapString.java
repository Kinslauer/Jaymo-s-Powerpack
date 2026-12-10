package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.api.Power;
import com.jaymoskitchen.pw.compat.ComboClashCompat;
import com.jaymoskitchen.pw.compat.KingdomsCompat;
import com.jaymoskitchen.pw.core.Powers;
import com.jaymoskitchen.pw.core.fx.MagicFx;
import com.jaymoskitchen.pw.power.arsenal.ArsenalPower;
import com.jaymoskitchen.pw.power.darktide.DarktideLooks;
import com.jaymoskitchen.pw.power.darktide.DarktidePower;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

/**
 * Stylish combat, patch 1 (Andy, 2026-12-02, after a clip of two rival swordsmen: "they both switch weapons mid fight, jump
 * dash and teleport to attack their enemies"; docs/StylishCombat-Plan.md).
 * <ul>
 * <li><b>Switching weapons keeps the string.</b> A change of what's in the main hand (the hotbar, the weapon wheel, a
 * power's own swap) while Combo Clash's string is going keeps its place, however long the swap took
 * ({@link ComboClashCompat#keepString}), and the first blow after it comes out like a riposte: quick, and nothing spoils
 * it ({@link Tempo#riposteReady}, {@link #SWAP_BLOW_TICKS} to throw it, not again for {@link #SWAP_GAP}). Andy: "It unlocks
 * upon both powers' acquisition, for everyone else it is on the rogue arts tree": Darktide and Arsenal have it, and anyone
 * else with Kingdoms' Thief node {@link #NODE} ({@code trees.ThiefTree}).</li>
 * <li><b>Jump cancel</b> (Darktide and Arsenal): Jump pressed in a blow's recovery clears the wait before the next blow,
 * as a dash already does ({@link ComboClashCompat#jumpCancel}). Not after a blow that missed: a whiff is still punished
 * ({@link Tempo#dodgeLocked}). Near a foe up in a combo it goes on into the enemy step ({@code mortal.AirCombo}).</li>
 * </ul>
 */
public final class SwapString {
	/** The Thief's tree node that gives the swap to anyone (Kingdoms' {@code trees.ThiefTree}). */
	public static final String NODE = "thief_switch";
	/** After a swap mid-string, the next blow within this many ticks is thrown like a riposte; and not again for {@link #SWAP_GAP}. */
	public static final int SWAP_BLOW_TICKS = 20, SWAP_GAP = 20;

	/** What each player held in the main hand last tick: the hotbar slot and the item. */
	private record Held(int slot, Item item) {
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();
	private static final Map<UUID, Long> LAST_SWAP = new HashMap<>();
	/** Who had Jump down last tick (for a fresh press). */
	private static final Set<UUID> JUMPING = new HashSet<>();

	private SwapString() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SwapString::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HELD.clear();
			LAST_SWAP.clear();
			JUMPING.clear();
		});
	}

	private static void forget(UUID id) {
		HELD.remove(id);
		LAST_SWAP.remove(id);
		JUMPING.remove(id);
	}

	/** Whether {@code player} is Darktide or Arsenal (the jump cancel, and the swap without the Thief's node). */
	public static boolean stylish(Player player) {
		Power power = Powers.of(player);
		return power == DarktidePower.INSTANCE || power == ArsenalPower.INSTANCE;
	}

	/** Whether a weapon change keeps {@code player}'s string: Darktide, Arsenal, or the Thief's node. Server side. */
	public static boolean swaps(Player player) {
		return stylish(player)
			|| KingdomsCompat.call("ClassTrees", "rank", new Class<?>[] {Player.class, String.class}, 0, player, NODE) instanceof Integer rank
				&& rank > 0;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive()) {
				forget(player.getUUID());
				continue;
			}
			UUID id = player.getUUID();
			Held now = new Held(player.getInventory().getSelectedSlot(), player.getMainHandItem().getItem());
			Held was = HELD.put(id, now);
			if (was != null && !was.equals(now)) {
				swapped(player);
			}
			boolean jump = player.getLastClientInput().jump();
			boolean fresh = jump && JUMPING.add(id);
			if (!jump) {
				JUMPING.remove(id);
			}
			if (fresh && stylish(player) && !Tempo.dodgeLocked(player) && ComboClashCompat.jumpCancel(player)) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_NODAMAGE,
					SoundSource.PLAYERS, 0.4F, 1.6F);
			}
		}
	}

	/**
	 * A power changed its mode mid-string (alien swap, Z Fighter form, Vapour Form, Snow mode, Weightless, symbiote form):
	 * keeps the string going and makes the next blow come out fast, like a weapon swap.
	 */
	public static void modeChanged(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator()) {
			return;
		}
		keep(player);
	}

	/** {@code player}'s main hand holds something else now. */
	private static void swapped(ServerPlayer player) {
		if (!swaps(player)) {
			return;
		}
		keep(player);
	}

	/** Keeps {@code player}'s string going through a swap or mode change and readies a fast follow-up blow. */
	private static void keep(ServerPlayer player) {
		if (!ComboClashCompat.keepString(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST_SWAP.get(player.getUUID());
		if (last != null && now - last < SWAP_GAP) {
			return;
		}
		LAST_SWAP.put(player.getUUID(), now);
		Tempo.riposteReady(player, SWAP_BLOW_TICKS);
		// a small flash where the stance or weapon shifted: ink for Darktide, the power's accent colour, or pale steel
		Power power = Powers.of(player);
		int color = power == DarktidePower.INSTANCE ? DarktideLooks.PALE : power != null ? power.color() : 0xD8DCE4;
		Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.6)).add(0.0, -0.45, 0.0);
		MagicFx.ring(level, hand, player.getLookAngle(), 0.35F, color, 6);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 0.5F, 1.5F);
	}
}
