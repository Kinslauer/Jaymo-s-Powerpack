package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.world.hunters.HunterLink;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.entity.SpellEntityPredicates;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.event.SpellHandlers;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.internals.SpellExecution;
import net.spell_engine.internals.SpellModifiers;
import net.spell_engine.internals.delivery.CloudPlacer;
import net.spell_engine.internals.target.EntityRelations;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_power.api.SpellPower;
import org.jspecify.annotations.Nullable;

/**
 * What the storm column's upgrades ({@link StormTree}) need beyond their spell files. Ported from Stormcaller's
 * SkillMechanics, NearestTarget, StaticShield's range check and ShockHandler's Charged Roll (MIT, Drehverschluss).
 * Spell Engine only.
 * <ul>
 * <li><b>Charged Ground</b>: a Lightning Strike carrying the {@code jaymoskingdoms:charged_ground} impact (the modifier's)
 * leaves the field {@code jaymoskingdoms:charged_ground_field} where it lands ({@link #onFallFinished}).</li>
 * <li><b>Static Rain</b>: each Thunderstorm hit slows ({@code StormEffects.STATIC_RAIN}; a great foe only by its first
 * stage). <b>Rolling Thunder</b>: every third pulse of the cloud strikes twice as hard ({@link StormShock#doubleNext}).</li>
 * <li><b>Forked Spark</b>: the fork goes to the one foe nearest the struck one ({@link #nearestOnly}, from the area-strike
 * mixin), with an arc; {@code jaymoskingdoms:has_neighbor} lets it fire only with another foe near.</li>
 * <li><b>Storm Ward</b>'s shock answers a blow from within {@code jaymoskingdoms:melee_range}.</li>
 * <li><b>Static Trap</b> and <b>Charged Roll</b> answer Jaymo's Powers' roll (its dodge, {@link HunterLink#onDodge}), as
 * Stormcaller's answered Combat Roll's: a static field left where the roll began, at most every
 * {@link #TRAP_COOLDOWN} ticks; or the next lightning hit within {@link #CHARGED_SECONDS} sure to shock.</li>
 * </ul>
 */
public final class StormPerks {
	static final Identifier CHARGED_GROUND = StormSpells.id("charged_ground");
	/** Spells whose area strike takes only the nearest foe. */
	static final Set<String> NEAREST = Set.of("forked_spark");
	static final int STATIC_RAIN_TICKS = 30, ROLLING_THUNDER_EVERY = 3, TRAP_COOLDOWN = 80;
	static final double NEIGHBOUR_RANGE = 6.0, MELEE_RANGE = 4.0, CHARGED_SECONDS = 3.0;
	private static final SpellHandlers.ImpactResult NO_EFFECT = new SpellHandlers.ImpactResult(false, false);
	/** When each player's Static Trap is ready again (game time). */
	private static final Map<UUID, Long> TRAP_READY = new HashMap<>();

	private StormPerks() {
	}

	static void register() {
		SpellHandlers.registerCustomImpact(CHARGED_GROUND, (spell, power, caster, target, context) -> NO_EFFECT);
		SpellHandlers.registerCustomImpact(StormSpells.id("static_rain"), (spell, power, caster, target, context) -> staticRain(caster, target));
		SpellHandlers.registerCustomImpact(StormSpells.id("rolling_thunder"), (spell, power, caster, target, context) ->
			rollingThunder(caster, target, context.position()));
		SpellHandlers.registerCustomImpact(StormSpells.id("fx_fork_origin"), (spell, power, caster, target, context) -> {
			if (target != null && target.level() instanceof ServerLevel level) {
				StormFx.impact(level, StormFx.center(target), 0.5F, 1);
			}
			return new SpellHandlers.ImpactResult(true, false);
		});
		SpellEntityPredicates.register(StormSpells.id("has_neighbor"), args -> args.entity() != null && args.other() instanceof LivingEntity caster
			&& nearest(args.entity(), caster, args.entity().position(), range(args.param(), NEIGHBOUR_RANGE)) != null);
		SpellEntityPredicates.register(StormSpells.id("melee_range"), args -> withinGap(args.entity(), args.other(), range(args.param(), MELEE_RANGE)));
		HunterLink.onDodge(StormPerks::dodged);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> TRAP_READY.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> TRAP_READY.clear());
	}

	// ---------------------------------------------------------------- Charged Ground

	/** A Lightning Strike about to land at {@code landing}: a charged field there, if its caster took Charged Ground. */
	static void onFallFinished(Holder<Spell> spell, Entity projectile, Vec3 landing) {
		if (!(projectile.level() instanceof ServerLevel level) || !(projectile instanceof Projectile owned)
			|| !(owned.getOwner() instanceof LivingEntity caster)) {
			return;
		}
		boolean marked = SpellModifiers.extendedImpactsOf(caster, spell).impacts().stream().anyMatch(StormPerks::isChargedGround);
		Holder<Spell> field = marked ? spell(level, "charged_ground_field") : null;
		if (field != null) {
			field(level, caster, landing.subtract(0.0, 0.3, 0.0), field);
		}
	}

	private static boolean isChargedGround(Spell.@Nullable Impact impact) {
		return impact != null && impact.action != null && impact.action.custom != null && CHARGED_GROUND.toString().equals(impact.action.custom.handler);
	}

	private static void field(ServerLevel level, LivingEntity caster, Vec3 at, Holder<Spell> field) {
		SpellExecution.ImpactContext context = new SpellExecution.ImpactContext().power(SpellPower.getSpellPower(field.value().school, caster));
		CloudPlacer.placeCloud(level, caster, null, at, field, context);
	}

	static @Nullable Holder<Spell> spell(ServerLevel level, String path) {
		return SpellRegistry.from(level).get(StormSpells.id(path)).map(h -> (Holder<Spell>)h).orElse(null);
	}

	// ---------------------------------------------------------------- the Thunderstorm's

	private static SpellHandlers.ImpactResult staticRain(LivingEntity caster, @Nullable Entity target) {
		if (!(target instanceof LivingEntity living) || living.level().isClientSide() || !living.isAlive() || StormEffects.STATIC_RAIN == null) {
			return NO_EFFECT;
		}
		living.addEffect(new MobEffectInstance(StormEffects.STATIC_RAIN, STATIC_RAIN_TICKS, StormShock.resistant(living) ? 0 : 1, false, false, true), caster);
		return new SpellHandlers.ImpactResult(true, false);
	}

	private static SpellHandlers.ImpactResult rollingThunder(LivingEntity caster, @Nullable Entity target, @Nullable Vec3 ground) {
		if (!(target instanceof LivingEntity living) || ground == null || !(living.level() instanceof ServerLevel level)) {
			return NO_EFFECT;
		}
		List<StormCloudEntity> clouds = level.getEntitiesOfClass(StormCloudEntity.class, new AABB(ground, ground).inflate(0.05));
		if (clouds.isEmpty() || clouds.get(0).pulse(level.getGameTime()) % ROLLING_THUNDER_EVERY != 0) {
			return NO_EFFECT;
		}
		StormCloudEntity cloud = clouds.get(0);
		StormShock.doubleNext(living, caster);
		Vec3 from = new Vec3(living.getX(), ground.y + cloud.cloudBase() + 0.2, living.getZ());
		Vec3 to = living.position().add(0.0, living.getBbHeight() * 0.6, 0.0);
		if (from.y > to.y + 0.5) {
			StormFx.arc(level, from, to, 1.0F);
		}
		StormFx.flash(level, StormFx.center(living), 1.1F);
		return NO_EFFECT;
	}

	// ---------------------------------------------------------------- Forked Spark, Storm Ward

	/** Of {@code found}, only the foe nearest {@code origin} (none but {@code center} and the caster), with an arc to it. */
	public static List<Entity> nearestOnly(LivingEntity caster, @Nullable Entity center, Vec3 origin, List<Entity> found) {
		Entity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Entity entity : found) {
			double distance = entity.distanceToSqr(origin);
			if (valid(entity, caster, center) && distance < bestDistance) {
				best = entity;
				bestDistance = distance;
			}
		}
		List<Entity> out = new ArrayList<>(1);
		if (best != null) {
			out.add(best);
			if (best.level() instanceof ServerLevel level) {
				StormFx.arc(level, center != null ? StormFx.center(center) : origin, StormFx.center(best), 0.8F);
			}
		}
		return out;
	}

	/** Whether {@code spell}'s area strike takes only the nearest foe. */
	public static boolean nearestOnly(@Nullable Holder<Spell> spell) {
		Identifier id = StormSpellHooks.idOf(spell);
		return id != null && id.getNamespace().equals(com.jaymoskingdoms.JaymosKingdoms.MOD_ID) && NEAREST.contains(id.getPath());
	}

	private static @Nullable LivingEntity nearest(Entity center, LivingEntity caster, Vec3 origin, double range) {
		LivingEntity best = null;
		double bestDistance = range * range;
		for (LivingEntity entity : center.level().getEntitiesOfClass(LivingEntity.class, new AABB(origin, origin).inflate(range))) {
			double distance = entity.distanceToSqr(origin);
			if (valid(entity, caster, center) && distance <= bestDistance) {
				best = entity;
				bestDistance = distance;
			}
		}
		return best;
	}

	private static boolean valid(Entity entity, LivingEntity caster, @Nullable Entity center) {
		return entity != center && entity != caster && entity instanceof LivingEntity living && living.isAlive() && entity.isAttackable()
			&& !entity.isSpectator() && EntityRelations.actionAllowed(SpellTarget.FocusMode.AREA, SpellTarget.Intent.HARMFUL, caster, entity);
	}

	/** Whether the gap between {@code a}'s and {@code b}'s bodies is at most {@code range} blocks (never for itself). */
	private static boolean withinGap(@Nullable Entity a, @Nullable Entity b, double range) {
		if (a == null || b == null || a == b) {
			return false;
		}
		AABB x = a.getBoundingBox(), y = b.getBoundingBox();
		double dx = Math.max(0.0, Math.max(x.minX - y.maxX, y.minX - x.maxX));
		double dy = Math.max(0.0, Math.max(x.minY - y.maxY, y.minY - x.maxY));
		double dz = Math.max(0.0, Math.max(x.minZ - y.maxZ, y.minZ - x.maxZ));
		return dx * dx + dy * dy + dz * dz <= range * range;
	}

	private static double range(@Nullable String param, double fallback) {
		if (param == null || param.isBlank()) {
			return fallback;
		}
		try {
			return Double.parseDouble(param.trim());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	// ---------------------------------------------------------------- the roll

	/** A roll began at {@code player}'s feet: their Static Trap or Charged Roll, whichever they took. */
	private static void dodged(ServerPlayer player, Vec3 way) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (ClassTrees.has(player, StormTree.STATIC_TRAP) > 0) {
			long now = level.getGameTime();
			Holder<Spell> trap = now >= TRAP_READY.getOrDefault(player.getUUID(), 0L) ? spell(level, "static_trap") : null;
			if (trap != null) {
				TRAP_READY.put(player.getUUID(), now + TRAP_COOLDOWN);
				field(level, player, player.position(), trap);
				StormFx.ring(level, player.position().add(0.0, 0.1, 0.0), 2.5F);
			}
		} else if (ClassTrees.has(player, StormTree.CHARGED_ROLL) > 0 && StormEffects.CHARGED_ROLL != null) {
			player.addEffect(new MobEffectInstance(StormEffects.CHARGED_ROLL, StormShock.ticks(CHARGED_SECONDS), 0, false, false, true));
			level.sendParticles(com.jaymoskingdoms.Fx.CRACKLE, player.getX(), player.getY(0.4), player.getZ(), 10, 0.4, 0.3, 0.4, 0.05);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.35F, 1.7F);
		}
	}
}
