package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.Fx;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.effect.Synchronized;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.event.SpellEvents;
import net.spell_engine.api.spell.event.SpellHandlers;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.utils.TargetHelper;
import org.jspecify.annotations.Nullable;

/**
 * Everything of the storm that touches Spell Engine, loaded only when it is there ({@link StormSpells#init}). Ported from
 * Stormcaller's FxSpellHooks (MIT, Drehverschluss), its looks drawn by our typed effects ({@link StormFx}):
 * <ul>
 * <li>Custom impacts that only draw (put first in a spell's impacts): {@code fx_impact} and {@code fx_impact_small} (a
 * flash and arcs where it hits), {@code fx_arc_from_caster} (an arc from the caster), {@code fx_arc_from_center} (from the
 * middle of an area strike) and {@code fx_cloud_bolt} (the Thunderstorm: a bolt down from the cloud).</li>
 * <li>The Lightning Nova's flash and ring on release; a ricochetting bolt's arc to its next target and the fix that keeps
 * it from flying through it ({@code mixin.spellengine.StormSpellProjectileMixin}); the Lightning Strike's bolt from the
 * sky where it lands.</li>
 * <li>Lightning Strike needs open sky over its target, as our Thunderclap does: aimed under a roof it isn't cast (a line on
 * the action bar says why), and a strike whose target went under one fizzles.</li>
 * <li>The shock impacts ({@link ShockImpacts}), the cloud's target limit ({@link MaxTargets}), the creatures
 * ({@link StormEntities}) and the weapons ({@link StormWeapons}).</li>
 * <li>The rest of the port: the effects ({@link StormEffects}), the robes and great staves ({@link StormGear}), the jewels
 * and relics ({@link StormJewels}), the tree's upgrades ({@link StormPerks}), Stored Charge ({@link StoredCharge}), ball
 * lightning ({@link BallLightning}) and where the found things are found ({@link StormLoot}).</li>
 * </ul>
 * Stormcaller chose these by spell tags; here they are the storm spells by id ({@link StormSpells}).
 */
public final class StormSpellHooks {
	private static final SpellHandlers.ImpactResult NO_EFFECT = new SpellHandlers.ImpactResult(false, false);
	/** How high the Lightning Strike's bolt starts, and a cloud bolt's width. */
	static final float SKY_STRIKE_HEIGHT = 16.0F, CLOUD_BOLT_WIDTH = 0.5F;
	/** Ticks between two "no open sky" lines for one player. */
	static final int TELL_EVERY = 40;
	private static final java.util.Map<Player, Long> TOLD = new java.util.WeakHashMap<>();

	private StormSpellHooks() {
	}

	static void init() {
		if (StormShock.SHOCKED != null) {
			// everyone near sees who is shocked
			Synchronized.configure(StormShock.SHOCKED.value(), true);
		}
		ShockImpacts.register();
		MaxTargets.register();
		StormEntities.register();
		// the storm fronts' wild elementals, and the storm mages' called ones
		WildStormElemental.register();
		StormWeapons.register();
		// the second patch: the storm's effects, gear, jewels, the tree's upgrades, the staves' passives and where it's found
		StormEffects.register();
		StormGear.register();
		StormJewels.register();
		StormPerks.register();
		StoredCharge.register();
		BallLightning.register();
		StormLoot.register();
		SpellHandlers.registerCustomImpact(StormSpells.id("fx_impact"), (spell, power, caster, target, context) ->
			impact(target, context.position(), 1.0F, 3));
		SpellHandlers.registerCustomImpact(StormSpells.id("fx_impact_small"), (spell, power, caster, target, context) ->
			impact(target, context.position(), 0.6F, 2));
		SpellHandlers.registerCustomImpact(StormSpells.id("fx_arc_from_caster"), (spell, power, caster, target, context) -> {
			if (target != null && caster.level() instanceof ServerLevel level) {
				StormFx.arc(level, caster.position().add(0.0, caster.getBbHeight() * 0.6, 0.0), StormFx.center(target), 1.4F);
			}
			return NO_EFFECT;
		});
		SpellHandlers.registerCustomImpact(StormSpells.id("fx_arc_from_center"), (spell, power, caster, target, context) -> {
			if (target != null && context.position() != null && target.level() instanceof ServerLevel level) {
				StormFx.arc(level, context.position(), StormFx.center(target), 1.1F);
			}
			return NO_EFFECT;
		});
		SpellHandlers.registerCustomImpact(StormSpells.id("fx_cloud_bolt"), (spell, power, caster, target, context) -> {
			if (target != null && context.position() != null && target.level() instanceof ServerLevel level) {
				cloudBolt(level, context.position(), target);
			}
			return NO_EFFECT;
		});
		SpellEvents.SPELL_CAST.register(args -> {
			if (args.action() == SpellCast.Action.RELEASE && args.caster().level() instanceof ServerLevel level
				&& StormSpells.is(idOf(args.spell()), StormSpells.LIGHTNING_NOVA)) {
				LivingEntity caster = args.caster();
				Fx.spectacle("D1", level, caster.position(), "nextsoft01/magicthunder", 0.32F, 22); // D1
				StormFx.flash(level, caster.position().add(0.0, caster.getBbHeight() * 0.55, 0.0), 1.3F);
				StormFx.ring(level, caster.position().add(0.0, 0.15, 0.0), args.spell().value().range);
			}
		});
		// Lightning Strike: open sky over what it's aimed at, or it isn't cast
		SpellEvents.CASTING_ATTEMPT.PRE.register(args -> {
			if (!StormSpells.is(idOf(args.spell()), StormSpells.LIGHTNING_STRIKE)
				|| openSky(args.caster(), args.spell().value().range)) {
				return null;
			}
			tell(args.caster());
			return SpellCast.Attempt.none();
		});
		// and a strike whose foe went under a roof while it was cast fizzles
		SpellEvents.PROJECTILE_FALL.register(event -> {
			if (!StormSpells.is(idOf(event.spellEntry()), StormSpells.LIGHTNING_STRIKE) || !(event.projectile().level() instanceof ServerLevel level)) {
				return;
			}
			Entity target = event.target();
			BlockPos at = target != null ? target.blockPosition() : event.projectile().blockPosition();
			if (!level.canSeeSky(target != null ? at.above() : at)) {
				event.projectile().discard();
			}
		});
	}

	static @Nullable Identifier idOf(@Nullable Holder<Spell> spell) {
		return spell == null ? null : spell.unwrapKey().map(key -> key.identifier()).orElse(null);
	}

	/** Whether what {@code caster} aims at, within {@code range}, has open sky over it. */
	private static boolean openSky(Player caster, float range) {
		Level level = caster.level();
		Entity target = TargetHelper.targetFromRaycast(caster, range, e -> e instanceof LivingEntity && e != caster && e.isAlive());
		if (target != null) {
			return level.canSeeSky(target.blockPosition().above());
		}
		Vec3 spot = TargetHelper.locationFromRayCast(caster, range);
		return spot == null || level.canSeeSky(BlockPos.containing(spot.add(0.0, 0.5, 0.0)));
	}

	/** On the action bar of the one who pressed (client side), at most every {@link #TELL_EVERY} ticks. */
	private static void tell(Player player) {
		if (!player.level().isClientSide()) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = TOLD.get(player);
		if (last != null && now - last < TELL_EVERY) {
			return;
		}
		TOLD.put(player, now);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.storm.no_sky").withStyle(ChatFormatting.GRAY));
	}

	/** A bolt from the cloud over {@code target} down into it, and a small flash. */
	private static void cloudBolt(ServerLevel level, Vec3 ground, Entity target) {
		List<StormCloudEntity> clouds = level.getEntitiesOfClass(StormCloudEntity.class, new AABB(ground, ground).inflate(0.05));
		double base = clouds.isEmpty() ? StormCloudEntity.computeBase(level, ground, 4.0) : clouds.get(0).cloudBase();
		double jx = (level.getRandom().nextDouble() - 0.5) * 1.2, jz = (level.getRandom().nextDouble() - 0.5) * 1.2;
		Vec3 from = new Vec3(target.getX() + jx, ground.y + base + 0.2, target.getZ() + jz);
		Vec3 to = target.position().add(0.0, target.getBbHeight() * 0.65, 0.0);
		if (from.y > to.y + 0.5) {
			StormFx.arc(level, from, to, CLOUD_BOLT_WIDTH / StormFx.ARC_WIDTH);
		}
		StormFx.impact(level, StormFx.center(target), 0.8F, 2);
	}

	private static SpellHandlers.ImpactResult impact(@Nullable Entity target, @Nullable Vec3 position, float size, int arcs) {
		if (target != null && target.level() instanceof ServerLevel level) {
			Vec3 center = StormFx.center(target);
			// the hit point is on the skin: pulled into the body, so the arcs start inside it
			StormFx.impact(level, position == null ? center : position.lerp(center, 0.5), size, arcs);
		}
		return NO_EFFECT;
	}

	// ---------------------------------------------------------------- from the projectile mixin

	/** Whether {@code spell}'s projectile gets the ricochet fix (the storm's ricochetting bolts). */
	public static boolean ricochetFix(@Nullable Holder<Spell> spell) {
		Identifier id = idOf(spell);
		return id != null && StormSpells.isStormSpell(id) && StormSpells.CHAIN_ARC.contains(id.getPath());
	}

	/** Right after a ricochet from {@code oldTarget} to {@code newTarget}: the arc between them. */
	public static void onRicochet(@Nullable Holder<Spell> spell, Entity oldTarget, @Nullable Entity newTarget) {
		if (newTarget == null || !ricochetFix(spell) || !(oldTarget.level() instanceof ServerLevel level)) {
			return;
		}
		boolean strong = StormSpells.CHAIN_ARC_STRONG.contains(idOf(spell).getPath());
		StormFx.arc(level, StormFx.center(oldTarget), StormFx.center(newTarget), strong ? 1.4F : 1.0F);
	}

	/** A falling projectile about to strike at {@code landing}: the Lightning Strike's bolt from the sky, and Charged Ground's field. */
	public static void onFallFinished(@Nullable Holder<Spell> spell, Entity projectile, Vec3 landing) {
		if (!StormSpells.is(idOf(spell), StormSpells.LIGHTNING_STRIKE) || !(projectile.level() instanceof ServerLevel level)) {
			return;
		}
		// it stops a little over its mark: the strike lands on the ground
		StormFx.strike(level, landing.subtract(0.0, 0.3, 0.0), SKY_STRIKE_HEIGHT);
		Fx.spectacle("D1", level, landing, "nextsoft01/magicthunder", 0.4F, 22); // D1
		StormFx.impact(level, landing, 1.6F, 5);
		StormPerks.onFallFinished(spell, projectile, landing);
	}
}
