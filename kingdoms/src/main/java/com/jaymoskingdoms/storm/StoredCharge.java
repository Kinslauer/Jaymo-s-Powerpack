package com.jaymoskingdoms.storm;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.entity.SpellEntityPredicates;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.event.SpellEvents;
import net.spell_engine.api.spell.event.SpellHandlers;
import net.spell_engine.entity.SpellProjectile;
import net.spell_engine.internals.SpellExecution;
import org.jspecify.annotations.Nullable;

/**
 * Stored Charge, the Amber Lightning Staff's passive. Ported from Stormcaller's StoredCharge (MIT, Drehverschluss); its
 * config values are the constants below.
 * <ul>
 * <li><b>Charging</b>: the passive spell {@code jaymoskingdoms:stored_charge} (in the staff's container beside Lightning
 * Bolt) fires on every hit of an active lightning spell with the staff in the main hand, at most once a tick. Its custom
 * delivery adds a stage to the Stored Charge effect, up to {@link #MAX_CHARGES}, and sets its time to
 * {@link #DECAY_SECONDS}: with no hit for that long the charge runs out.</li>
 * <li><b>Discharge</b>: a Lightning Bolt launched from the staff at full charge jumps to {@link #EXTRA_RICOCHETS} more
 * foes, and each of its hits shocks with at least {@link #SHOCK_CHANCE} ({@link #shockBase}). The charge is spent.</li>
 * <li>The discharging bolt's hits don't charge the staff again: Spell Engine runs a hit's passive triggers a moment later,
 * so the tasks it schedules during that bolt's hits are wrapped ({@code mixin.spellengine.StormSpellImpactsMixin}), and
 * while they run the predicate {@code jaymoskingdoms:not_discharge_hit} (the trigger's caster condition) is false.</li>
 * </ul>
 * Stormcaller marked the bolt in its saved data; ours are kept in a weak set, as a bolt lives only a moment.
 */
public final class StoredCharge {
	static final int MAX_CHARGES = 5, EXTRA_RICOCHETS = 2;
	static final double DECAY_SECONDS = 8.0, SHOCK_CHANCE = 1.0;
	static final Identifier DELIVERY = StormSpells.id("stored_charge"), NOT_DISCHARGE_HIT = StormSpells.id("not_discharge_hit");

	/** Lightning Bolts launched as a discharge. */
	private static final Set<Entity> DISCHARGES = Collections.newSetFromMap(new WeakHashMap<>());
	/** Set while a discharging bolt's hits run, and while the triggers they scheduled run (server thread). */
	private static int dischargeDepth, dischargeTriggerDepth;

	private StoredCharge() {
	}

	static void register() {
		SpellHandlers.registerCustomDelivery(DELIVERY, StoredCharge::charge);
		SpellEvents.PROJECTILE_SHOOT.register(StoredCharge::onShoot);
		SpellEntityPredicates.register(NOT_DISCHARGE_HIT, args -> dischargeTriggerDepth == 0);
	}

	/** {@code entity}'s charges (0 without the effect). */
	public static int charges(LivingEntity entity) {
		MobEffectInstance effect = StormEffects.STORED_CHARGE == null ? null : entity.getEffect(StormEffects.STORED_CHARGE);
		return effect == null ? 0 : effect.getAmplifier() + 1;
	}

	private static boolean charge(Level world, Holder<Spell> spell, LivingEntity caster, List<SpellExecution.DeliveryTarget> targets,
		SpellExecution.ImpactContext context, @Nullable Vec3 targetLocation) {
		if (!(world instanceof ServerLevel level) || !(caster instanceof ServerPlayer player) || !holdsStaff(player)
			|| StormEffects.STORED_CHARGE == null) {
			return false;
		}
		int before = Math.min(charges(player), MAX_CHARGES), after = Math.min(before + 1, MAX_CHARGES);
		player.addEffect(new MobEffectInstance(StormEffects.STORED_CHARGE, StormShock.ticks(DECAY_SECONDS), after - 1, false, false, true));
		if (after > before) {
			Vec3 hand = hand(player);
			boolean full = after >= MAX_CHARGES;
			level.sendParticles(com.jaymoskingdoms.Fx.mote(0xF2A93B, full ? 0.6F : 0.4F), hand.x, hand.y, hand.z, full ? 12 : 3, 0.12, 0.12, 0.12,
				full ? 0.12 : 0.04);
			if (full) {
				level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.2F, 1.4F);
				level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.35F, 1.9F);
			}
		}
		return true;
	}

	private static boolean holdsStaff(LivingEntity entity) {
		Item staff = StormGear.staff(StormGear.AMBER_STAFF);
		return staff != null && entity.getMainHandItem().is(staff);
	}

	/** About where the staff's tip is: right of the view, a little forward. */
	private static Vec3 hand(LivingEntity entity) {
		Vec3 look = entity.getLookAngle();
		Vec3 right = new Vec3(-look.z, 0.0, look.x);
		if (right.lengthSqr() < 1.0E-4) {
			right = new Vec3(1.0, 0.0, 0.0);
		}
		return entity.getEyePosition().add(look.scale(0.6)).add(right.normalize().scale(0.35)).add(0.0, -0.25, 0.0);
	}

	private static void onShoot(SpellEvents.ProjectileLaunchEvent event) {
		LivingEntity caster = event.caster();
		SpellProjectile projectile = event.projectile();
		if (caster == null || projectile == null || !(caster.level() instanceof ServerLevel level)
			|| !StormSpells.is(StormSpellHooks.idOf(event.spellEntry()), StormSpells.LIGHTNING_BOLT) || !holdsStaff(caster)
			|| charges(caster) < MAX_CHARGES) {
			return;
		}
		Spell.ProjectileData.Perks perks = projectile.mutablePerks();
		if (perks != null) {
			perks.ricochet += EXTRA_RICOCHETS;
		}
		DISCHARGES.add(projectile);
		caster.removeEffect(StormEffects.STORED_CHARGE);
		Vec3 hand = hand(caster);
		StormFx.flash(level, hand, 0.8F);
		level.sendParticles(com.jaymoskingdoms.Fx.CRACKLE, hand.x, hand.y, hand.z, 20, 0.15, 0.15, 0.15, 0.35);
		level.playSound(null, hand.x, hand.y, hand.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.6F, 1.7F);
	}

	// ---------------------------------------------------------------- from the mixins

	/** Whether {@code projectile} is a discharging Lightning Bolt. */
	public static boolean isDischarge(@Nullable Entity projectile) {
		return projectile != null && DISCHARGES.contains(projectile);
	}

	/** A projectile's hits begin ({@code discharge}: a discharging bolt's). */
	public static void beginImpacts(boolean discharge) {
		if (discharge) {
			dischargeDepth++;
		}
	}

	/** A projectile's hits ended. */
	public static void endImpacts(boolean discharge) {
		if (discharge && dischargeDepth > 0) {
			dischargeDepth--;
		}
	}

	/** A task Spell Engine schedules during a hit: made during a discharging bolt's hits, it runs as a discharge's trigger. */
	public static Runnable wrapScheduled(Runnable task) {
		if (dischargeDepth <= 0) {
			return task;
		}
		return () -> {
			dischargeTriggerDepth++;
			try {
				task.run();
			} finally {
				dischargeTriggerDepth--;
			}
		};
	}

	/** The base shock chance for a shock impact running now: at least {@link #SHOCK_CHANCE} in a discharging bolt's hits. */
	static double shockBase(double base) {
		return dischargeDepth > 0 ? Math.max(base, SHOCK_CHANCE) : base;
	}
}
