package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.bosses.BossPosture;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.fight.combat.HeldFast;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.VillagerHeritage;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The shock. Ported from Stormcaller's ShockHandler (MIT, Drehverschluss); the config values are the constants below, and
 * its stun is our startle ({@link HeldFast#startle}, a heartbeat of stillness, no crit).
 * <ul>
 * <li><b>Chance</b>: one roll a hit. A storm spell's hit rolls its own base chance (its {@code jaymoskingdoms:shock/<pct>}
 * impact, {@code ShockImpacts}) plus the caster's shock chance ({@link StormAttributes}). Any other
 * {@code spell_power:lightning} harm rolls the attacker's shock chance alone, at the end of the tick, unless a shock impact
 * took that hit over in the same tick, so a hit never rolls twice. A summon rolls with its owner's chance.</li>
 * <li><b>Shocked</b>: every shock adds a stage, up to {@link #MAX_STAGES}; each stage makes lightning hurt
 * {@link #PER_STAGE} more ({@link #dealt}), for {@link #SHOCKED_SECONDS} from the last shock.</li>
 * <li><b>Stun</b>: a normal foe is stunned for {@link #STUN_SECONDS}, then can't be stunned by a shock again for
 * {@link #STUN_PAUSE_SECONDS}, so shocks never chain a stun lock. The Lightning Nova stuns for {@link #NOVA_STUN_SECONDS}
 * even in the pause.</li>
 * <li><b>Great foes and players</b> are slowed instead ({@link ShockSlowEffect}, at most once every
 * {@link #SLOW_COOLDOWN_SECONDS}), and a shock wears a boss's posture ({@link BossPosture#jolt}): a Nova wears more.</li>
 * <li><b>Stormborn</b> ({@link #lightningProof}): no lightning spell, ours or another mod's, harms them, and they can't be
 * shocked.</li>
 * </ul>
 * The lightning Sorcerer's strikes shock too ({@code Spellcraft.strike}, {@code StormArts}), and Forked Spark
 * ({@link #forkedSpark}) jumps from them.
 */
public final class StormShock {
	public static final ResourceKey<DamageType> SPELL_LIGHTNING = ResourceKey.create(Registries.DAMAGE_TYPE, StormSpells.LIGHTNING_SCHOOL);
	/** What a shock never touches. */
	public static final TagKey<EntityType<?>> IMMUNE = TagKey.create(Registries.ENTITY_TYPE, StormSpells.id("shock_immune"));
	/** What a shock slows instead of stunning (besides the pack's bosses and players): vanilla's great foes. */
	public static final TagKey<EntityType<?>> RESISTANT = TagKey.create(Registries.ENTITY_TYPE, StormSpells.id("shock_resistant"));
	static final double STUN_SECONDS = 0.5, NOVA_STUN_SECONDS = 1.5, STUN_PAUSE_SECONDS = 2.0;
	static final double PER_STAGE = 0.05, SHOCKED_SECONDS = 8.0;
	static final int MAX_STAGES = 5;
	static final double SLOW_SECONDS = 1.0, SLOW_COOLDOWN_SECONDS = 3.0;
	/** The share of a boss's posture a shock wears, and a Nova's. */
	static final float POSTURE_SHARE = 0.05F, NOVA_POSTURE_SHARE = 0.15F;
	/** A shocked body crackles this often (ticks). */
	static final int CRACKLE_EVERY = 8;
	/** Forked Spark: its chance on a lightning Sorcerer's hit, its reach (blocks), its hit, its own shock chance, its wait (ticks). */
	static final float FORK_CHANCE = 0.2F, FORK_DAMAGE = 2.0F;
	static final double FORK_RANGE = 6.0, FORK_SHOCK = 0.1;
	static final int FORK_COOLDOWN = 20;
	/** The lightning Sorcerer's shock chances: an imbued blow's proc, a sigil's bolt, the chain off either, a Storm Ring bolt. */
	public static final double IMBUE_SHOCK = 0.1, BOLT_SHOCK = 0.2, CHAIN_SHOCK = 0.1, RING_SHOCK = 0.25;

	public static @Nullable Holder<MobEffect> SHOCKED, SHOCK_SLOW;
	/** The Mage's Charged Roll (with Spell Engine, {@code StormEffects}): the next roll is sure, and used up by the shock. */
	static @Nullable Holder<MobEffect> CHARGED_ROLL;
	/** Rolling Thunder's twice-as-hard hits: the cloud's impact marks the hit, its harm comes just after ({@link #dealt}). */
	private static final List<Hit> DOUBLED = new ArrayList<>();
	/** This tick's hits that shocked: a second roll (Conductive Chain's) skips them. */
	private static final List<Hit> SHOCKED_NOW = new ArrayList<>();
	/** How much harder Rolling Thunder's marked hits are. */
	static final float ROLLING_THUNDER = 2.0F;

	/** What a shock did. */
	public enum Result {
		NONE, STUNNED, SLOWED, SHOCKED_ONLY
	}

	/** One lightning hit: who was hit and whose chance counts. Bodies compare by identity. */
	private record Hit(LivingEntity target, LivingEntity source) {
	}

	/** This tick's lightning hits no shock impact has taken (yet), and the shock impacts that came before their hit's harm. */
	private static final List<Hit> PENDING = new ArrayList<>(), CLAIMED = new ArrayList<>();
	/** When a body can be stunned by a shock again, and slowed again (game time). */
	private static final Map<LivingEntity, Long> STUN_READY = new WeakHashMap<>(), SLOW_READY = new WeakHashMap<>();
	/** Bodies shocked lately, for their crackle. */
	private static final Map<LivingEntity, Boolean> CRACKLING = new WeakHashMap<>();
	/** When each caster's Forked Spark is ready again (game time). */
	private static final Map<LivingEntity, Long> FORK_READY = new WeakHashMap<>();

	private StormShock() {
	}

	static void register() {
		SHOCKED = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, StormSpells.id("shocked"), new ShockedEffect());
		SHOCK_SLOW = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, StormSpells.id("shock_slow"), new ShockSlowEffect());
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> onDamage(entity, source, taken));
		// Stormborn: no lightning spell harms them (vanilla lightning is Heritage's own: it charges them)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(source.is(SPELL_LIGHTNING) && lightningProof(entity)));
		ServerTickEvents.END_SERVER_TICK.register(StormShock::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PENDING.clear();
			CLAIMED.clear();
			STUN_READY.clear();
			SLOW_READY.clear();
			CRACKLING.clear();
			FORK_READY.clear();
			DOUBLED.clear();
			SHOCKED_NOW.clear();
		});
	}

	// ---------------------------------------------------------------- the rolls

	private static void onDamage(LivingEntity target, DamageSource source, float taken) {
		if (target.level().isClientSide() || taken <= 0.0F || !source.is(SPELL_LIGHTNING)) {
			return;
		}
		LivingEntity caster = shockSource(source.getEntity());
		if (caster == null || caster == target) {
			return;
		}
		Hit hit = new Hit(target, caster);
		if (!CLAIMED.remove(hit)) {
			PENDING.add(hit);
		}
	}

	private static void tick(MinecraftServer server) {
		DOUBLED.clear();
		SHOCKED_NOW.clear();
		if (!PENDING.isEmpty() || !CLAIMED.isEmpty()) {
			List<Hit> hits = new ArrayList<>(PENDING);
			PENDING.clear();
			CLAIMED.clear();
			for (Hit hit : hits) {
				if (hit.target().isAlive()) {
					roll(hit.target(), hit.source(), 0.0, ticks(STUN_SECONDS), false);
				}
			}
		}
		if (server.getTickCount() % CRACKLE_EVERY == 0 && !CRACKLING.isEmpty()) {
			CRACKLING.keySet().removeIf(body -> {
				MobEffectInstance shocked = SHOCKED == null ? null : body.getEffect(SHOCKED);
				if (!body.isAlive() || shocked == null || !(body.level() instanceof ServerLevel level)) {
					return true;
				}
				int stage = shocked.getAmplifier() + 1;
				level.sendParticles(Fx.CRACKLE, body.getX(), body.getY(0.5), body.getZ(), stage, body.getBbWidth() * 0.4, body.getBbHeight() * 0.35,
					body.getBbWidth() * 0.4, 0.05);
				return false;
			});
		}
	}

	/**
	 * A shock impact hit {@code target}: it takes the hit over from the end-of-tick roll and rolls once, {@code baseChance}
	 * plus the caster's shock chance. {@code alwaysStun} is the Nova's: it stuns even in the pause.
	 */
	static Result onShockImpact(LivingEntity target, LivingEntity caster, double baseChance, int stunTicks, boolean alwaysStun) {
		LivingEntity source = shockSource(caster);
		if (source == null || source == target) {
			return Result.NONE;
		}
		Hit hit = new Hit(target, source);
		if (!PENDING.remove(hit)) {
			CLAIMED.add(hit);
		}
		if (!target.isAlive()) {
			return Result.NONE;
		}
		return roll(target, source, baseChance, stunTicks, alwaysStun);
	}

	/**
	 * One roll by {@code source} on {@code target}: {@code baseChance} plus {@code source}'s shock chance, at most certain.
	 * For a hit of our own that isn't a spell (the lightning Sorcerer's).
	 */
	public static Result roll(LivingEntity target, LivingEntity source, double baseChance) {
		return roll(target, source, baseChance, ticks(STUN_SECONDS), false);
	}

	private static Result roll(LivingEntity target, LivingEntity source, double baseChance, int stunTicks, boolean alwaysStun) {
		boolean charged = CHARGED_ROLL != null && source.hasEffect(CHARGED_ROLL);
		double chance = charged ? 1.0 : Math.min(1.0, Math.max(0.0, baseChance) + StormAttributes.shockChance(source));
		if (chance <= 0.0 || chance < 1.0 && target.getRandom().nextDouble() >= chance) {
			return Result.NONE;
		}
		Result result = shock(target, source, stunTicks, alwaysStun);
		if (result != Result.NONE) {
			SHOCKED_NOW.add(new Hit(target, source));
			if (charged) {
				source.removeEffect(CHARGED_ROLL);
			}
		}
		return result;
	}

	/**
	 * Conductive Chain's second roll on a hit that a shock impact already rolled for: {@code baseChance} plus the caster's
	 * chance again, unless the first roll shocked (a hit shocks at most once). Stormcaller's ShockHandler.onShockReroll.
	 */
	static Result reroll(LivingEntity target, LivingEntity caster, double baseChance, int stunTicks) {
		LivingEntity source = shockSource(caster);
		if (source == null || source == target || SHOCKED_NOW.contains(new Hit(target, source)) || !target.isAlive()) {
			return Result.NONE;
		}
		return roll(target, source, baseChance, stunTicks, false);
	}

	/** Rolling Thunder: the lightning {@code attacker} deals {@code target} this tick is doubled, once. */
	static void doubleNext(LivingEntity target, LivingEntity attacker) {
		DOUBLED.add(new Hit(target, attacker));
	}

	// ---------------------------------------------------------------- the shock

	/** A shock on {@code target}, no roll: a stage of Shocked, and a stun, or a slow and a jolt to a great foe's posture. */
	public static Result shock(LivingEntity target, @Nullable Entity source, int stunTicks, boolean alwaysStun) {
		if (SHOCKED == null || !(target.level() instanceof ServerLevel level) || !target.isAlive() || target.is(IMMUNE)
			|| lightningProof(target)) {
			return Result.NONE;
		}
		addStage(target, source);
		if (resistant(target)) {
			BossPosture.jolt(level, target, alwaysStun ? NOVA_POSTURE_SHARE : POSTURE_SHARE);
			return slow(target, source) ? Result.SLOWED : Result.SHOCKED_ONLY;
		}
		if (stunTicks <= 0) {
			return Result.SHOCKED_ONLY;
		}
		return stun(target, stunTicks, alwaysStun) ? Result.STUNNED : Result.SHOCKED_ONLY;
	}

	/** Great foes and players: slowed, not stunned. */
	public static boolean resistant(LivingEntity target) {
		return target instanceof Player || target.is(RESISTANT) || BossPosture.applies(target);
	}

	private static boolean stun(LivingEntity target, int stunTicks, boolean alwaysStun) {
		long now = target.level().getGameTime();
		Long ready = STUN_READY.get(target);
		if (ready != null && now < ready && !alwaysStun) {
			return false;
		}
		// a longer stillness already on (a hold, a sleep) is left alone, and starts no pause
		if (!HeldFast.startle(target, stunTicks)) {
			return false;
		}
		STUN_READY.put(target, now + stunTicks + ticks(STUN_PAUSE_SECONDS));
		return true;
	}

	private static void addStage(LivingEntity target, @Nullable Entity source) {
		MobEffectInstance current = target.getEffect(SHOCKED);
		int amplifier = current == null ? 0 : Math.min(current.getAmplifier() + 1, MAX_STAGES - 1);
		if (current != null && current.getAmplifier() >= amplifier) {
			// at the top: only the time starts again
			target.removeEffect(SHOCKED);
		}
		// no swirl: the body crackles instead
		target.addEffect(new MobEffectInstance(SHOCKED, ticks(SHOCKED_SECONDS), amplifier, false, false, true), source);
		CRACKLING.put(target, Boolean.TRUE);
	}

	private static boolean slow(LivingEntity target, @Nullable Entity source) {
		long now = target.level().getGameTime();
		if (SHOCK_SLOW == null || now < SLOW_READY.getOrDefault(target, 0L)) {
			return false;
		}
		int slowTicks = ticks(SLOW_SECONDS);
		target.addEffect(new MobEffectInstance(SHOCK_SLOW, slowTicks, 0, false, false, false), source);
		SLOW_READY.put(target, now + slowTicks + ticks(SLOW_COOLDOWN_SECONDS));
		return true;
	}

	// ---------------------------------------------------------------- the harm

	/** How much more lightning hurts {@code target} for its stages of Shocked (1 with none). */
	public static float bonus(LivingEntity target) {
		MobEffectInstance shocked = SHOCKED == null ? null : target.getEffect(SHOCKED);
		return shocked == null ? 1.0F : (float)(1.0 + PER_STAGE * (shocked.getAmplifier() + 1));
	}

	/** From {@code LivingEntityHurtMixin}: lightning (Spell Power's school, or a bolt from the sky) on a shocked body bites deeper. */
	public static float dealt(LivingEntity self, DamageSource source, float amount) {
		if (amount <= 0.0F || !(source.is(SPELL_LIGHTNING) || source.is(DamageTypeTags.IS_LIGHTNING))) {
			return amount;
		}
		if (!DOUBLED.isEmpty() && source.is(SPELL_LIGHTNING) && source.getEntity() instanceof LivingEntity attacker
			&& DOUBLED.remove(new Hit(self, attacker))) {
			amount *= ROLLING_THUNDER;
		}
		return amount * bonus(self);
	}

	/** Stormborn, a player or a villager: no lightning spell harms them and nothing shocks them. */
	public static boolean lightningProof(Entity entity) {
		if (entity instanceof Player player) {
			return Heritage.is(player, Heritage.Kind.STORMBORN);
		}
		return VillagerHeritage.of(entity) == Heritage.Kind.STORMBORN;
	}

	/** The body whose shock chance counts: the attacker, or a summon's owner. */
	public static @Nullable LivingEntity shockSource(@Nullable Entity attacker) {
		if (attacker instanceof OwnableEntity ownable && ownable.getOwner() instanceof LivingEntity owner) {
			return owner;
		}
		return attacker instanceof LivingEntity living ? living : null;
	}

	// ---------------------------------------------------------------- Forked Spark

	/**
	 * Forked Spark, a lightning Sorcerer's: {@link #FORK_CHANCE} on a lightning hit that the spark jumps from {@code from} to
	 * the nearest other foe within {@link #FORK_RANGE} blocks, for a small hit ({@link #FORK_DAMAGE}) that may shock
	 * ({@link #FORK_SHOCK}). At most once every {@link #FORK_COOLDOWN} ticks. Stormcaller's Forked Spark (a skill-tree
	 * passive there) with its nearest-foe pick ({@link NearestTarget}), written for our Sorcerer.
	 */
	public static void forkedSpark(ServerLevel level, LivingEntity caster, LivingEntity from) {
		long now = level.getGameTime();
		if (now < FORK_READY.getOrDefault(caster, 0L) || caster.getRandom().nextFloat() >= FORK_CHANCE) {
			return;
		}
		LivingEntity next = NearestTarget.nearest(level, caster, from, from.position(), FORK_RANGE,
			e -> !(e instanceof Player) && !caster.isAlliedTo(e) && !lightningProof(e)
				&& (e instanceof net.minecraft.world.entity.monster.Enemy || e instanceof net.minecraft.world.entity.Mob mob && mob.getTarget() == caster));
		if (next == null) {
			return;
		}
		FORK_READY.put(caster, now + FORK_COOLDOWN);
		StormFx.arc(level, StormFx.center(from), StormFx.center(next), 0.8F);
		StormFx.impact(level, StormFx.center(from), 0.5F, 1);
		next.hurtServer(level, level.damageSources().indirectMagic(caster, caster), FORK_DAMAGE * bonus(next));
		roll(next, caster, FORK_SHOCK);
	}

	static int ticks(double seconds) {
		return (int)Math.round(seconds * 20.0);
	}
}
