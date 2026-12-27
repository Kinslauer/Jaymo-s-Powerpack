package com.jaymospowers.power.chrono;

import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

/**
 * Power parity 5 (Andy's picks, 2026-12-09), "Overclock dash flurry": a Chrono's blow out of a dash ({@link com.jaymospowers.fight.DashBlow})
 * while overclocked, whatever is in hand, is a flurry. {@link #HITS} golden afterimages of you ring the foe and strike it
 * one after another, {@link #EVERY} ticks apart, each for {@link #SHARE} of your attack damage. The dash still carries you
 * in, as a plain cut.
 */
public final class ChronoDashFlurry {
	/** How many afterimage blows, how far apart (ticks), and the share of your attack damage each deals. */
	static final int HITS = 5, EVERY = 2;
	static final float SHARE = 0.4F;
	/** How far round the foe the afterimages stand (blocks from its edge). */
	static final double RING = 0.9;

	private static final class Run {
		final ServerLevel level;
		final int target;
		final float damage;
		int left = HITS;
		long next;

		Run(ServerLevel level, int target, float damage, long next) {
			this.level = level;
			this.target = target;
			this.damage = damage;
			this.next = next;
		}
	}

	private static final Map<UUID, Run> RUNS = new HashMap<>();

	private ChronoDashFlurry() {
	}

	static void init() {
		com.jaymospowers.fight.DashBlow.register((player, way, dashed) -> {
			if (!dashed || !Powers.has(player, ChronoPower.INSTANCE) || !ChronoSpeed.overclocked(player)) {
				return false;
			}
			LivingEntity foe = com.jaymospowers.fight.DashBlow.carry(player, way, com.jaymospowers.fight.DashBlow.reach(player), 0.0, java.util.Set.of());
			if (foe != null) {
				start(player, foe);
			}
			return true;
		});
		ServerTickEvents.END_SERVER_TICK.register(ChronoDashFlurry::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> RUNS.clear());
	}

	/** The dash attack found {@code foe}: true (and the flurry starts) if {@code player} is an overclocked Chrono. */
	static boolean start(ServerPlayer player, LivingEntity foe) {
		if (!Powers.has(player, ChronoPower.INSTANCE) || !ChronoSpeed.overclocked(player) || RUNS.containsKey(player.getUUID())) {
			return false;
		}
		ServerLevel level = player.level();
		float damage = (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) * SHARE;
		RUNS.put(player.getUUID(), new Run(level, foe.getId(), damage, level.getGameTime() + 1));
		// the afterimages, round the foe and facing it
		List<Vec3> spots = new ArrayList<>();
		List<Float> yaws = new ArrayList<>();
		double off = foe.getBbWidth() * 0.5 + player.getBbWidth() * 0.5 + RING;
		float start = player.getYRot();
		for (int i = 0; i < HITS; i++) {
			float yaw = start + 180.0F + i * 360.0F / HITS;
			Vec3 out = Vec3.directionFromRotation(0.0F, yaw).scale(off);
			spots.add(foe.position().add(out));
			yaws.add(yaw + 180.0F);
		}
		ChronoSkipBehind.ghosts(player, spots, yaws, HITS * EVERY + 6);
		ChronoRush.show(player, foe, ChronoRush.Action.DASH);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.5F, 2.0F);
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (RUNS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Run>> it = RUNS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Run> entry = it.next();
			Run run = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !player.isAlive() || player.level() != run.level || !(run.level.getEntity(run.target) instanceof LivingEntity foe)
				|| !foe.isAlive()) {
				it.remove();
				continue;
			}
			long now = run.level.getGameTime();
			if (now < run.next) {
				continue;
			}
			run.next = now + EVERY;
			foe.damageCooldownTime = 0;
			foe.hurtServer(run.level, player.damageSources().playerAttack(player), run.damage);
			int i = HITS - run.left;
			float yaw = player.getYRot() + 180.0F + i * 360.0F / HITS;
			Vec3 from = foe.position().add(Vec3.directionFromRotation(0.0F, yaw).scale(foe.getBbWidth() * 0.5 + RING)).add(0.0, foe.getBbHeight() * 0.6, 0.0);
			Vec3 at = foe.position().add(0.0, foe.getBbHeight() * 0.6, 0.0);
			MagicFx.stroke(run.level, from, at, 0.12F, 0xFFC860);
			ChronoFx.particles(run.level, player, MagicFx.GLYPH, at.x, at.y, at.z, 4, 0.2, 0.2, 0.2, 0.2);
			run.level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, Mth.clamp(1.2F + 0.1F * i, 1.0F, 2.0F));
			if (--run.left <= 0) {
				it.remove();
			}
		}
	}

	static void forget(ServerPlayer player) {
		RUNS.remove(player.getUUID());
	}
}
