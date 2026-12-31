package com.jaymospowers.power.web;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Pulling your symbiote back (Andy's pick, 2026-12-30). When the {@link ReefKing} tears it off you it isn't gone yet: for a while it's
 * strung between the two of you, and you can fight him for it there and then. Every blow you land on him pulls it your way, more while
 * he reels, and so does backing away from him; left alone it slides to him. Win and it's on you again and he's thrown open. Lose, or
 * go too far, and it's his till he's down, as it always was.
 */
final class KingTug {
	// ---- tuning ----
	/** Where it starts (0: his, 1: yours), and what he draws in each tick. */
	private static final float START = 0.42F, DRAWS = 0.0045F;
	/** What a blow of yours is worth, how much more while he reels, and what a tick of backing off is. */
	private static final float BLOW = 0.13F, OPEN = 1.8F, BACKS = 0.0062F;
	/** How far it stretches before it snaps his way (blocks). */
	private static final double SNAPS = 20.0;
	private static final int BLACK = 0x16121C, RED = 0xD91622;

	private static final class Tug {
		final Mob king;
		final ServerBossEvent bar;
		float mine = START;
		double far;

		Tug(ServerPlayer player, Mob king) {
			this.king = king;
			this.far = player.distanceTo(king);
			this.bar = new ServerBossEvent(UUID.randomUUID(), Component.translatable("boss.jaymospowers.reef_king.tug"), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
			this.bar.addPlayer(player);
		}
	}

	private static final Map<UUID, Tug> TUGS = new HashMap<>();

	private KingTug() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, dealt, taken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer player && TUGS.get(player.getUUID()) instanceof Tug tug && tug.king == entity) {
				tug.mine += BLOW * (ReefKing.reeling(tug.king) ? OPEN : 1.0F);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(KingTug::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TUGS.clear());
	}

	/** He has just torn it off {@code player}. */
	static void begins(ServerPlayer player, Mob king) {
		over(player.getUUID());
		TUGS.put(player.getUUID(), new Tug(player, king));
	}

	static boolean on(ServerPlayer player) {
		return TUGS.containsKey(player.getUUID());
	}

	private static void over(UUID id) {
		Tug tug = TUGS.remove(id);
		if (tug != null) {
			tug.bar.removeAllPlayers();
		}
	}

	private static void tick(MinecraftServer server) {
		if (TUGS.isEmpty()) {
			return;
		}
		for (UUID id : new ArrayList<>(TUGS.keySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			Tug tug = TUGS.get(id);
			if (player == null || !player.hasAttached(ReefKing.HELD) || tug.king.isRemoved() || !tug.king.isAlive()) {
				over(id);
				continue;
			}
			pull(player.level(), player, tug);
		}
	}

	private static void pull(ServerLevel level, ServerPlayer player, Tug tug) {
		Mob king = tug.king;
		double far = player.level() == king.level() ? player.distanceTo(king) : Double.MAX_VALUE;
		tug.mine = moved(tug.mine, far - tug.far);
		tug.far = far;
		if (tug.mine <= 0.0F || far > SNAPS || !player.isAlive() || Downed.isDowned(player)) {
			over(player.getUUID());
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.reef_king.torn").withStyle(ChatFormatting.DARK_RED));
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_BLOCK_BREAK, SoundSource.HOSTILE, 1.6F, 0.5F);
			return;
		}
		if (tug.mine >= 1.0F) {
			over(player.getUUID());
			ReefKing.giveBack(player);
			ReefKing.stagger(level, king, null);
			MagicFx.ring(level, player.position().add(0.0, 1.0, 0.0), 3.4F, RED);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SLIME_ATTACK, SoundSource.PLAYERS, 1.8F, 0.6F);
			com.jaymospowers.core.Shakes.around(level, king.position(), 20.0, 0.8F);
			return;
		}
		tug.bar.setProgress(Mth.clamp(tug.mine, 0.0F, 1.0F));
		if (level.getGameTime() % 4 == 0) {
			Vec3 from = player.position().add(0.0, 1.1, 0.0), to = king.position().add(0.0, king.getBbHeight() * 0.6, 0.0);
			for (int i = 0; i < 2; i++) {
				MagicFx.stroke(level, from, to, new Vec3(level.getRandom().nextDouble() - 0.5, -0.4 + 0.5 * i, level.getRandom().nextDouble() - 0.5), 0.2F, BLACK, 6);
			}
			// (and where most of it is)
			Vec3 knot = to.lerp(from, tug.mine);
			level.sendParticles(MagicFx.wisp(BLACK, 2.2F), knot.x, knot.y, knot.z, 4, 0.2, 0.2, 0.2, 0.01);
		}
	}

	/** Where it is a tick on, with {@code away} blocks more between them. */
	static float moved(float mine, double away) {
		return mine - DRAWS + (away > 0.04 ? BACKS : 0.0F);
	}
}
