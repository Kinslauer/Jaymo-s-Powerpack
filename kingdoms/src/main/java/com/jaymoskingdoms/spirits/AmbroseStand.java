package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Mana;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * How Ambrose the Warden fights as a stand (Andy, 2026-12-08, spirit-stands picks a2 and a5; a1 is in {@link SpiritStance},
 * a3 in {@link SpiritPunch}, a4 in {@link AmbroseArts}).
 * <ul>
 * <li><b>Guard stance, his way</b> (a2): he doesn't hunt. Anything that closes within {@link #CLOSE} blocks of you or a friend
 * near you ({@link #WATCH}) he shoves back off its feet ({@link #think}); whoever of yours is struck, he wards (an aegis on you,
 * a ward of {@link #WARD_TICKS} on a friend, once each {@link #WARD_REST} ticks). A blow from behind is caught by an aegis, not
 * answered ({@link SpiritStance#defend}).</li>
 * <li><b>Turn and Talk</b> (a5, level {@value #COUNTER_LEVEL}): for {@link #COUNTER_TICKS} ticks (0.6 s) a blow on you is
 * soaked whole, and the one who struck it has Lay Low ({@link AmbroseArts#calm}); people only yield (they drop the fight with
 * you and step back; a player's arms go weak).</li>
 * </ul>
 */
public final class AmbroseStand {
	/** a2: how far from you he watches over friends (blocks); how close a foe may come to one of you (blocks). */
	static final double WATCH = 8.0, CLOSE = 2.5;
	/** a2: the shove's strength, its lift, how long the foe is off its feet (ticks), its rest (ticks), its mana. */
	static final double SHOVE_POWER = 1.4, SHOVE_LIFT = 0.25;
	static final int SHOVE_DOWN = 30, SHOVE_REST = 30;
	static final float SHOVE_COST = 4.0F;
	/** a2: a ward on a struck friend (ticks), how long before the same one is warded again (ticks), its mana. */
	static final int WARD_TICKS = 200, WARD_REST = 200;
	static final float WARD_COST = 4.0F;
	/** a5: the art's level, its window (ticks), cost and rest; how long people yield (ticks). */
	static final int COUNTER_LEVEL = 7, COUNTER_TICKS = 12, COUNTER_REST = 160, YIELD_TICKS = 100;
	static final float COUNTER_COST = 8.0F;
	static final int GREEN = AmbroseArts.GREEN;

	static final Move COUNTER = new Ambrose.Def("turn_and_talk", COUNTER_COST, COUNTER_REST, COUNTER_LEVEL, Poses.PARRY, Mana.WARD,
		(p, s, c) -> counter(p));

	/** Keepers in the counter's window, to the game time it closes. */
	private static final Map<UUID, Long> COUNTERS = new HashMap<>();
	/** a2: who was warded, to the game time they may be again. */
	private static final Map<UUID, Long> WARDED = new HashMap<>();

	private AmbroseStand() {
	}

	static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player) || !countered(player, source, amount));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && entity.isAlive() && entity.level() instanceof ServerLevel level && source.getEntity() instanceof LivingEntity by && by != entity) {
				struck(level, entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			COUNTERS.clear();
			WARDED.clear();
		});
	}

	static void forget(UUID id) {
		COUNTERS.remove(id);
		WARDED.remove(id);
	}

	// ---- a2: guard stance ---------------------------------------------------------------------------------------------

	/** Each think in the guard stance: the nearest foe closing on you or a friend is shoved back off its feet. */
	static void think(ServerPlayer player, SpiritState state, SpiritStance.Keep keep, long now) {
		if (now < keep.guardAuto || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		Mob foe = null;
		LivingEntity over = null;
		double best = CLOSE * CLOSE;
		for (LivingEntity kept : AmbroseArts.friends(player, WATCH)) {
			for (Mob mob : level.getEntitiesOfClass(Mob.class, kept.getBoundingBox().inflate(CLOSE),
				m -> m.isAlive() && (m instanceof Enemy || m.getTarget() == kept || m.getTarget() == player) && SpiritFoes.foe(player, m, false))) {
				double d = mob.distanceToSqr(kept);
				if (d < best) {
					best = d;
					foe = mob;
					over = kept;
				}
			}
		}
		if (foe == null || !SpiritStance.payAuto(player, SHOVE_COST * SpiritStance.GUARD_COST)) {
			return;
		}
		keep.guardAuto = now + SHOVE_REST;
		foe.knockback(SHOVE_POWER, over.getX() - foe.getX(), over.getZ() - foe.getZ(), SpiritFoes.source(level, player), 0.0F);
		foe.push(0.0, SHOVE_LIFT, 0.0);
		foe.syncVelocity = true;
		Staggered.stagger(player, foe, SHOVE_DOWN);
		Spirits.show(player, Poses.SHOVE, Math.max(1.0, player.distanceTo(foe)));
		Vec3 way = foe.position().subtract(over.position());
		Fx.wave(level, over.position().add(0.0, 0.1, 0.0), way.lengthSqr() < 1.0E-4 ? player.getLookAngle() : way.normalize(), 3.0, 1.2F, GREEN, 8);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.9F, 0.8F);
		SpiritGrowth.deed(player, SpiritGrowth.GUARD, 1);
	}

	/** a2: {@code victim} took a blow: if a keeper's Ambrose in the guard stance stands over them, he wards them. */
	private static void struck(ServerLevel level, LivingEntity victim) {
		long now = level.getGameTime();
		if (now < WARDED.getOrDefault(victim.getUUID(), Long.MIN_VALUE)) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			SpiritState state = Spirits.state(player);
			if (state == null || !state.out() || state.kind() != Spirits.AMBROSE || SpiritStance.effective(player, state) != SpiritStance.GUARD
				|| player.distanceToSqr(victim) > WATCH * WATCH || !AmbroseArts.friend(player, victim)) {
				continue;
			}
			if (!SpiritStance.payAuto(player, WARD_COST)) {
				return;
			}
			WARDED.put(victim.getUUID(), now + WARD_REST);
			if (victim == player) {
				Ambrose.ward(player);
			} else {
				victim.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, WARD_TICKS, 0, false, true), player);
				Mana.sendSeen(level, Fx.wisp(GREEN, 1.0F), victim.getX(), victim.getY() + 1.0, victim.getZ(), 10, 0.4, 0.6, 0.4, 0.01);
				level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.1F);
			}
			Spirits.show(player, Poses.AEGIS);
			SpiritGrowth.nature(player, Spirits.AMBROSE, SpiritGrowth.GUARD, 1);
			return;
		}
	}

	// ---- a5: turn and talk --------------------------------------------------------------------------------------------

	private static boolean counter(ServerPlayer player) {
		ServerLevel level = (ServerLevel)player.level();
		COUNTERS.put(player.getUUID(), level.getGameTime() + COUNTER_TICKS);
		Fx.ring(level, player.position().add(0.0, 0.1, 0.0), 1.2F, GREEN);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7F, 1.5F);
		return true;
	}

	/** A blow is about to land on {@code player}: in the counter's window it is soaked whole and the striker talked down. */
	private static boolean countered(ServerPlayer player, DamageSource source, float amount) {
		Long until = COUNTERS.isEmpty() ? null : COUNTERS.get(player.getUUID());
		if (until == null || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		if (level.getGameTime() > until) {
			COUNTERS.remove(player.getUUID());
			return false;
		}
		if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || SpiritStance.strikesSpirit(source)
			|| !(source.getEntity() instanceof LivingEntity by) || by == player || !Spirits.out(player)) {
			return false;
		}
		COUNTERS.remove(player.getUUID());
		player.setAttached(Spirits.FLASH, level.getGameTime() * 8L + Spirits.FLASH_PARRY);
		Spirits.show(player, Poses.PARRY, Math.max(1.0, player.distanceTo(by)));
		level.sendParticles(ParticleTypes.ENCHANTED_HIT, player.getX(), player.getY() + 1.0, player.getZ(), 16, 0.5, 0.6, 0.5, 0.2);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 1.0F, 1.5F);
		if (by instanceof Player other) {
			// (a person yields: a player's arms go weak a while)
			other.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, YIELD_TICKS, 1, false, true), player);
		} else if (com.jaymoskingdoms.night.undead.Reaper.person(by)) {
			// (people only yield: they give up the fight with you and step back)
			if (by instanceof Mob mob) {
				mob.setTarget(null);
				mob.getNavigation().stop();
			}
			Staggered.hold(by, YIELD_TICKS);
			by.knockback(0.5, player.getX() - by.getX(), player.getZ() - by.getZ(), SpiritFoes.source(level, player), 0.0F);
			Mana.sendSeen(level, Fx.wisp(GREEN, 1.0F), by.getX(), by.getY() + by.getBbHeight(), by.getZ(), 10, 0.3, 0.3, 0.3, 0.01);
		} else {
			AmbroseArts.calm(player, by);
		}
		SpiritGrowth.nature(player, Spirits.AMBROSE, SpiritGrowth.GUARD, 3);
		return true;
	}
}
