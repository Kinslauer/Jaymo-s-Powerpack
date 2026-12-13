package com.jaymospowers.implant;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.chrono.ChronoSlowTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerTickRateManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import org.jspecify.annotations.Nullable;

/**
 * The escapement (Dege's picks, steam town implants; the Cyberpunk 2077 mod's Sandevistan): a clock part set in the spine
 * that, from the skill bar ({@link ImplantMoves#ESCAPEMENT}), lets the world's clock run slow round its owner for
 * {@link #TICKS} while they move at their own pace. Its rewind is long ({@link #REWIND}) and its strain the highest of
 * the implants ({@link ImplantKind#ESCAPEMENT}).
 * <p>
 * Done as Chrono's slow time is ({@link ChronoSlowTime}): the server's clock is frozen (vanilla never freezes players) and
 * one world tick in {@link #STEP_EVERY} is let through, so mobs, shots and fire run at a third of their pace; other players
 * near are dragged with Slowness instead. It shows as Chrono's does (the world drained to old gold, trails on what moves),
 * from {@link ChronoSlowTime#SLOWING}. It never starts while something else has the clock (a Chrono's slow or stop,
 * a tick freeze or sprint), only unfreezes what it froze, and ends early if someone else unfreezes, or its owner dies,
 * leaves or loses the part.
 */
public final class Escapement {
	/** How long the world runs slow (ticks), its rewind before the next (ticks), and one world tick in how many gets through. */
	static final int TICKS = 100, REWIND = 1800, STEP_EVERY = 3;
	/** Other players this close are dragged with Slowness (amplifier). */
	static final double DRAG_RADIUS = 24.0;
	static final int DRAG_AMPLIFIER = 2;
	static final int BRASS = 0xD9A441;

	/** The owner of the slow now, the ticks it has left, and the step count. Server thread only. */
	private static @Nullable UUID active;
	private static int left, stepIn;
	/** When each player's escapement is wound again (game time). */
	private static final Map<UUID, Long> WOUND = new HashMap<>();

	private Escapement() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(Escapement::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> end(server, true));
	}

	/** From the bar: let the world's clock run slow. False if it didn't (rewinding, or the clock is someone else's). */
	static boolean start(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerTickRateManager ticks = server.tickRateManager();
		long now = player.level().getGameTime();
		long wound = WOUND.getOrDefault(player.getUUID(), 0L);
		if (now < wound) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.escapement_rewinding", (wound - now + 19) / 20));
			return false;
		}
		if (active != null || !player.isAlive() || ticks.isFrozen() || ticks.isSprinting()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.escapement_held"));
			return false;
		}
		active = player.getUUID();
		left = TICKS;
		stepIn = STEP_EVERY;
		WOUND.put(player.getUUID(), now + REWIND);
		ticks.setFrozen(true);
		player.setAttached(ChronoSlowTime.SLOWING, Boolean.TRUE);
		ServerLevel level = player.level();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 1.0F, 0.5F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.8F, 0.7F);
		MagicFx.ring(level, player.position().add(0.0, 0.2, 0.0), 3.0F, BRASS);
		return true;
	}

	/** Whether {@code player}'s escapement has the world slowed just now. Server side. */
	public static boolean running(ServerPlayer player) {
		return player.getUUID().equals(active);
	}

	private static void tick(MinecraftServer server) {
		UUID id = active;
		if (id == null) {
			return;
		}
		ServerTickRateManager ticks = server.tickRateManager();
		ServerPlayer owner = server.getPlayerList().getPlayer(id);
		if (!ticks.isFrozen()) {
			end(server, false); // someone else took the clock
			return;
		}
		if (owner == null || !owner.isAlive() || owner.isSpectator() || --left <= 0
			|| Implants.shownKind(owner, ImplantSlot.SPINE) != ImplantKind.ESCAPEMENT) {
			end(server, true);
			return;
		}
		if (--stepIn <= 0) {
			stepIn = STEP_EVERY;
			ticks.stepGameIfPaused(1);
		}
		if (left % 10 == 0) {
			// the escapement's beat, slowing
			owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.4F, 0.6F);
		}
		if (owner.tickCount % 5 == 0) {
			for (ServerPlayer other : owner.level().players()) {
				if (other != owner && other.distanceToSqr(owner) <= DRAG_RADIUS * DRAG_RADIUS) {
					other.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 12, DRAG_AMPLIFIER, false, false, false));
				}
			}
		}
	}

	private static void end(MinecraftServer server, boolean unfreeze) {
		UUID id = active;
		active = null;
		if (id == null) {
			return;
		}
		if (unfreeze && server.tickRateManager().isFrozen()) {
			server.tickRateManager().setFrozen(false);
		}
		ServerPlayer owner = server.getPlayerList().getPlayer(id);
		if (owner != null) {
			owner.removeAttached(ChronoSlowTime.SLOWING);
			owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.6F);
		}
	}
}
