package com.jaymospowers.power.web;

import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * What the Black Reef makes of whoever wears a symbiote (Andy's pick, 2026-12-29). Every one of them came from it or from something
 * that hates it:
 * <ul>
 * <li><b>the black</b> is a piece of it: they breathe there, the black closes their wounds, and its drakes leave them alone until they
 * hit something of the Reef's ({@link #crossed}: for {@link #GRUDGE} after that they're anybody);</li>
 * <li><b>the red</b> frightens it: its drakes and Xenophages keep away from them ({@link #shuns}), and fight only when hit;</li>
 * <li><b>the white</b> is light to it: everything there comes for them, from twice as far ({@link #sight}).</li>
 * </ul>
 */
public final class ReefHosts {
	// ---- tuning ----
	/** How long the Reef holds a blow against a wearer of the black (ticks), how often the black heals them there (ticks) and by how much. */
	private static final long GRUDGE = 6000L;
	private static final int HEALS_EVERY = 40;
	private static final float HEALS = 1.0F;
	/** How much farther off a wearer of the white is seen, and how near one of the red may come before it's shied from (blocks). */
	private static final double WHITE_SEEN = 2.0;
	static final double SHY = 26.0;

	private static final Map<UUID, Long> CROSSED = new HashMap<>();

	private ReefHosts() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (taken > 0.0F && source.getEntity() instanceof ServerPlayer player && ReefWorld.is(player.level()) && ReefWorld.lives(entity) && wears(player, WebSymbioteStrain.BLACK)) {
				if (!crossed(player)) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef.crossed").withStyle(ChatFormatting.DARK_PURPLE));
				}
				CROSSED.put(player.getUUID(), player.level().getGameTime() + GRUDGE);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CROSSED.clear());
	}

	public static boolean wears(Player player, WebSymbioteStrain strain) {
		return WebSymbiote.isBonded(player) && WebSymbioteStrains.of(player) == strain;
	}

	/** Whether {@code player} wears the black and has hit something of the Reef's lately. */
	static boolean crossed(Player player) {
		return CROSSED.getOrDefault(player.getUUID(), 0L) > player.level().getGameTime();
	}

	/** Whether the Reef's drakes leave {@code player} be: a wearer of the black who hasn't crossed it, or whoever has the King's place. */
	public static boolean spares(Player player) {
		return ReefCrown.has(player) || wears(player, WebSymbioteStrain.BLACK) && !crossed(player);
	}

	/** Whether what lives there keeps away from {@code entity}: a wearer of the red. */
	static boolean shuns(Entity entity) {
		return entity instanceof Player player && !ReefCrown.has(player) && wears(player, WebSymbioteStrain.RED);
	}

	/** The nearest wearer of the red {@code from} would keep away from, or null. */
	static @org.jspecify.annotations.Nullable Player shy(ServerLevel level, Entity from) {
		Player near = null;
		double best = SHY * SHY;
		for (ServerPlayer player : level.players()) {
			double d = player.distanceToSqr(from);
			if (d < best && player.isAlive() && !player.isSpectator() && shuns(player)) {
				near = player;
				best = d;
			}
		}
		return near;
	}

	/** How many times as far off as anybody else {@code player} is seen there. */
	static double sight(Player player) {
		return wears(player, WebSymbioteStrain.WHITE) ? WHITE_SEEN : 1.0;
	}

	/** Whether {@code player} needs no air on the Reef: the black breathes for them. */
	public static boolean breathes(Player player) {
		return ReefWorld.is(player.level()) && (ReefCrown.has(player) || wears(player, WebSymbioteStrain.BLACK));
	}

	/** (Every tick there.) The black closes its wearer's wounds. */
	static void tick(ServerLevel level) {
		if (level.getGameTime() % HEALS_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isAlive() && !com.jaymospowers.core.wounds.Downed.isDowned(player) && player.getHealth() < player.getMaxHealth() && wears(player, WebSymbioteStrain.BLACK)) {
				player.heal(HEALS);
				level.sendParticles(MagicFx.wisp(0x3A2A58, 0.8F), player.getX(), player.getY() + 0.9, player.getZ(), 3, 0.3, 0.5, 0.3, 0.01);
			}
		}
	}
}
