package com.jaymospowers.power.chrono;

import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Power parity 5 (Andy's picks, 2026-12-09), "Banked blows": a blow on anyone held in a Stasis Field ({@link StasisField})
 * does nothing yet, whoever strikes it. Each is held (up to {@link #MOST}), and when the field lets the creature go they
 * all land at once, one a tick, each with the tick of a clock. Nothing can die inside the field, then: the damage waits.
 * Only blows with someone behind them are banked (a fall, fire or a wither's rot still hurts in the field).
 */
final class StasisBank {
	/** The most blows one creature holds, and the clock's tick for each as it lands (pitch rising through the string). */
	static final int MOST = 32;

	private record Blow(DamageSource source, float amount) {
	}

	private static final Map<LivingEntity, List<Blow>> BANKED = new IdentityHashMap<>();
	/** Let go: their blows land one a tick. */
	private static final Map<LivingEntity, Deque<Blow>> LANDING = new IdentityHashMap<>();
	/** Set while a banked blow is landing, so it isn't banked again. */
	private static boolean landing;

	private StasisBank() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> {
			if (landing || amount <= 0.0F || source.getEntity() == null || !StasisField.isFrozen(victim)) {
				return true;
			}
			List<Blow> blows = BANKED.computeIfAbsent(victim, k -> new ArrayList<>());
			if (blows.size() < MOST) {
				blows.add(new Blow(source, amount));
				if (victim.level() instanceof ServerLevel level) {
					ChronoFx.particles(level, (net.minecraft.world.entity.player.Player)null, MagicFx.GLYPH, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 3,
						victim.getBbWidth() * 0.4, victim.getBbHeight() * 0.3, victim.getBbWidth() * 0.4, 0.1);
					level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.COMPARATOR_CLICK, SoundSource.PLAYERS, 0.5F, 2.0F);
				}
			}
			return false;
		});
		ServerTickEvents.END_SERVER_TICK.register(StasisBank::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BANKED.clear();
			LANDING.clear();
		});
	}

	/** {@code entity} is out of every field: what it was dealt starts landing. */
	static void released(net.minecraft.world.entity.Entity entity) {
		if (entity instanceof LivingEntity living) {
			List<Blow> blows = BANKED.remove(living);
			if (blows != null && !blows.isEmpty() && living.isAlive()) {
				LANDING.computeIfAbsent(living, k -> new ArrayDeque<>()).addAll(blows);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (LANDING.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, Deque<Blow>>> it = LANDING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, Deque<Blow>> entry = it.next();
			LivingEntity victim = entry.getKey();
			Blow blow = entry.getValue().poll();
			if (blow == null || victim.isRemoved() || !victim.isAlive() || !(victim.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			victim.setInvulnerableTime(0);
			landing = true;
			try {
				victim.hurtServer(level, blow.source(), blow.amount());
			} finally {
				landing = false;
			}
			int left = entry.getValue().size();
			level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.COMPARATOR_CLICK, SoundSource.PLAYERS, 1.0F,
				1.2F + 0.05F * Math.min(16, MOST - left));
			ChronoFx.particles(level, (net.minecraft.world.entity.player.Player)null, MagicFx.LIGHT, victim.getX(), victim.getY() + victim.getBbHeight() * 0.6, victim.getZ(), 6,
				victim.getBbWidth() * 0.4, victim.getBbHeight() * 0.3, victim.getBbWidth() * 0.4, 0.15);
			if (left == 0) {
				it.remove();
			}
		}
	}
}
