package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.Casting;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.Sorcery;
import com.jaymoskingdoms.VillagerHeritage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Storm mages among the people (row N1). Stormcaller has no people of its own; here some of the court wizards and folk
 * wizards of the kingdoms that believe in magic ({@link Sorcery#believesInMagic}) have taken the storm school: about one in
 * {@code 1 / }{@link #SHARE}, and most of those of Stormborn blood ({@link #STORMBORN_SHARE}). Who has is fixed by who they
 * are (their id), so a wizard is a storm mage for life.
 * <p>
 * In a fight a storm mage casts the storm spells instead of the arcane bolt, the way the people use their other skills
 * ({@code NpcKits}): each with the player spell's own numbers and wait (the spells' files in
 * {@code data/jaymoskingdoms/spell}), worked out on a court wizard's lightning spell power ({@link #POWER}, a tenth more
 * for one of Stormborn blood, as a Stormborn player's):
 * <ul>
 * <li><b>Lightning Nova</b> at a foe up close: a ring of lightning round them that stuns all it hits.</li>
 * <li><b>Storm Elemental</b>, once a fight, called down beside them to fight their foe for half a minute (with Spell
 * Engine, whose creature it is; {@link WildStormElemental}).</li>
 * <li><b>Lightning Strike</b> on a foe under open sky (never under a roof, as the player's).</li>
 * <li><b>Thunderstorm</b> over two or more foes standing together: a bolt down every second for six seconds, three foes at
 * most each time.</li>
 * <li><b>Chain Lightning</b> when another foe stands near theirs: four jumps.</li>
 * <li>Otherwise <b>Lightning Bolt</b>, which jumps twice; a folk wizard (not a court's) casts <b>Spark</b>, which jumps
 * once.</li>
 * </ul>
 * Every hit is lightning spell harm (so no lightning spell hurts a Stormborn) and may shock ({@link StormShock}).
 */
public final class StormMages {
	/** The share of a believing kingdom's wizards who take the storm school, and of those of Stormborn blood. */
	static final float SHARE = 0.3F, STORMBORN_SHARE = 0.8F;
	/** A court wizard's lightning spell power, and the Stormborn's tenth more. */
	static final float POWER = 8.0F, STORMBORN_POWER = 1.1F;
	/** The spells' spell power coefficients (their files). */
	static final float SPARK = 0.57F, BOLT = 0.76F, CHAIN = 0.665F, NOVA = 0.475F, STRIKE = 0.95F, CLOUD = 0.28F;
	/** Their jumps and how far a jump reaches. */
	static final int SPARK_JUMPS = 1, BOLT_JUMPS = 2, CHAIN_JUMPS = 4;
	static final double SPARK_JUMP = 6.0, BOLT_JUMP = 7.0, CHAIN_JUMP = 8.0;
	/** Their base shock chances (shock/10, shock/15, shock/20, shock/50, shock/25). */
	static final double SPARK_SHOCK = 0.10, BOLT_SHOCK = 0.15, CHAIN_SHOCK = 0.20, STRIKE_SHOCK = 0.50, CLOUD_SHOCK = 0.25;
	/** The Nova's reach and how long it stuns (ticks); the Strike's blast; the cloud's reach, strikes and their gap. */
	static final double NOVA_RANGE = 6.0, STRIKE_RADIUS = 3.0, CLOUD_RADIUS = 4.0;
	static final int NOVA_STUN = 30, CLOUD_STRIKES = 6, CLOUD_EVERY = 20, CLOUD_TARGETS = 3;
	/** The spells' waits (ticks): Nova 10 s, Strike 10 s, Chain 8 s, Thunderstorm 24 s, Storm Elemental 30 s. */
	static final int NOVA_WAIT = 200, STRIKE_WAIT = 200, CHAIN_WAIT = 160, CLOUD_WAIT = 480, ELEMENTAL_WAIT = 600;
	/** The Nova is cast at a foe this near; a second foe this near the first makes it worth a Chain or a Thunderstorm. */
	static final double NOVA_AT = 4.5, CROWD = 6.0;

	/** Calls down a storm elemental for {@code mage} against {@code foe} (set with Spell Engine, {@link StormSpellHooks}). */
	public interface ElementalCall {
		boolean call(ServerLevel level, PathfinderMob mage, LivingEntity foe, Predicate<LivingEntity> isFoe);
	}

	static @Nullable ElementalCall elemental;

	/** Each mage's spells' waits: the game time each is ready again. */
	private static final Map<UUID, Map<String, Long>> READY = new HashMap<>();

	/** A Thunderstorm going on: who cast it, over where, its strikes left, when the next falls, and whom it may strike. */
	private static final class Cloud {
		final ServerLevel level;
		final LivingEntity caster;
		final Predicate<LivingEntity> isFoe;
		final float damage;
		@Nullable LivingEntity follow;
		Vec3 at;
		int left = CLOUD_STRIKES;
		long next;

		Cloud(ServerLevel level, LivingEntity caster, LivingEntity follow, Predicate<LivingEntity> isFoe, float damage, long next) {
			this.level = level;
			this.caster = caster;
			this.follow = follow;
			this.isFoe = isFoe;
			this.damage = damage;
			this.at = follow.position();
			this.next = next;
		}
	}

	private static final List<Cloud> CLOUDS = new ArrayList<>();

	private StormMages() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StormMages::tick);
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> READY.remove(entity.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			READY.clear();
			CLOUDS.clear();
		});
	}

	// ---- who --------------------------------------------------------------------------------------------------------

	/** Whether {@code mob}, a wizard of faction {@code factionId}, has taken the storm school. */
	public static boolean is(LivingEntity mob, int factionId) {
		MinecraftServer server = mob.level().getServer();
		Faction f = server == null || factionId < 0 ? null : Factions.get(server, factionId);
		if (f == null || !f.type().isRealm() || !Sorcery.believesInMagic(f)) {
			return false;
		}
		UUID id = mob.getUUID();
		float roll = RandomSource.create(id.getMostSignificantBits() * 31L ^ id.getLeastSignificantBits() ^ 0x5707A1L).nextFloat();
		return roll < (stormborn(mob) ? STORMBORN_SHARE : SHARE);
	}

	private static boolean stormborn(LivingEntity mob) {
		return VillagerHeritage.of(mob) == Heritage.Kind.STORMBORN;
	}

	/** {@code mob}'s lightning spell power. */
	static float power(LivingEntity mob) {
		return POWER * (stormborn(mob) ? STORMBORN_POWER : 1.0F);
	}

	// ---- casting ----------------------------------------------------------------------------------------------------

	/**
	 * A storm mage's spell at {@code foe} in place of the arcane bolt; false when {@code mage} isn't one (then they cast as
	 * any wizard). {@code court}: a court wizard (Lightning Bolt), else a folk wizard (Spark). {@code isFoe} is who their
	 * lightning may jump to and strike.
	 */
	public static boolean cast(ServerLevel level, PathfinderMob mage, int factionId, boolean court, LivingEntity foe, Predicate<LivingEntity> isFoe) {
		if (!is(mage, factionId) || !foe.isAlive()) {
			return false;
		}
		long now = level.getGameTime();
		float power = power(mage);
		double d = mage.distanceTo(foe);
		Predicate<LivingEntity> fair = e -> e != mage && e.isAlive() && isFoe.test(e);
		if (d <= NOVA_AT && ready(mage, "nova", now)) {
			wait(mage, "nova", now + NOVA_WAIT);
			Casting.gesture(mage, Casting.Gesture.GROUND, StormSpells.COLOR);
			nova(level, mage, power, fair);
			return true;
		}
		if (elemental != null && ready(mage, "elemental", now) && elemental.call(level, mage, foe, fair)) {
			wait(mage, "elemental", now + ELEMENTAL_WAIT);
			Casting.gesture(mage, Casting.Gesture.RAISE, StormSpells.COLOR);
			return true;
		}
		if (ready(mage, "strike", now) && openSky(level, foe)) {
			wait(mage, "strike", now + STRIKE_WAIT);
			Casting.gesture(mage, Casting.Gesture.RAISE, StormSpells.COLOR);
			strike(level, mage, foe, power, fair);
			return true;
		}
		boolean crowd = NearestTarget.nearest(level, mage, foe, foe.position(), CROWD, fair) != null;
		if (crowd && ready(mage, "thunderstorm", now)) {
			wait(mage, "thunderstorm", now + CLOUD_WAIT);
			Casting.gesture(mage, Casting.Gesture.RAISE, StormSpells.COLOR);
			CLOUDS.add(new Cloud(level, mage, foe, fair, CLOUD * power, now + CLOUD_EVERY / 2));
			StormFx.ring(level, foe.position().add(0.0, 0.1, 0.0), (float)CLOUD_RADIUS);
			level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 0.8F, 1.4F);
			return true;
		}
		Casting.gesture(mage, Casting.Gesture.PUSH, StormSpells.COLOR);
		if (crowd && ready(mage, "chain", now)) {
			wait(mage, "chain", now + CHAIN_WAIT);
			bolt(level, mage, foe, CHAIN * power, CHAIN_SHOCK, CHAIN_JUMPS, CHAIN_JUMP, 1.4F, fair);
		} else if (court) {
			bolt(level, mage, foe, BOLT * power, BOLT_SHOCK, BOLT_JUMPS, BOLT_JUMP, 1.0F, fair);
		} else {
			bolt(level, mage, foe, SPARK * power, SPARK_SHOCK, SPARK_JUMPS, SPARK_JUMP, 0.7F, fair);
		}
		return true;
	}

	private static boolean ready(LivingEntity mage, String spell, long now) {
		Map<String, Long> waits = READY.get(mage.getUUID());
		return waits == null || waits.getOrDefault(spell, 0L) <= now;
	}

	private static void wait(LivingEntity mage, String spell, long until) {
		READY.computeIfAbsent(mage.getUUID(), id -> new HashMap<>()).put(spell, until);
	}

	/** Open sky over {@code e}: a Lightning Strike can reach them. */
	static boolean openSky(ServerLevel level, LivingEntity e) {
		return level.canSeeSky(BlockPos.containing(e.getEyePosition()).above());
	}

	/** Lightning spell harm from {@code caster} (Spell Power's lightning; plain magic without it). */
	static DamageSource harm(ServerLevel level, LivingEntity caster) {
		return level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).get(StormShock.SPELL_LIGHTNING)
			.<DamageSource>map(type -> new DamageSource(type, caster)).orElseGet(() -> level.damageSources().indirectMagic(caster, caster));
	}

	/** One lightning hit on {@code target}: the harm and a roll for the shock. */
	static void hit(ServerLevel level, LivingEntity caster, LivingEntity target, float damage, double shock) {
		if (target.hurtServer(level, harm(level, caster), damage)) {
			StormShock.roll(target, caster, shock);
		}
	}

	/** Where a caster's lightning leaves their hand. */
	static Vec3 hand(LivingEntity caster) {
		Vec3 look = caster.getLookAngle();
		return caster.position().add(look.x * 0.5, caster.getBbHeight() * 0.65, look.z * 0.5);
	}

	/**
	 * A bolt from {@code caster} at {@code target} that jumps on to the nearest other foe up to {@code jumps} times, each
	 * within {@code jumpRange} of the last: Spark, Lightning Bolt and Chain Lightning.
	 */
	public static void bolt(ServerLevel level, LivingEntity caster, LivingEntity target, float damage, double shock, int jumps, double jumpRange,
		float thickness, Predicate<LivingEntity> isFoe) {
		Vec3 from = hand(caster);
		LivingEntity at = target;
		List<LivingEntity> struck = new ArrayList<>();
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.TRIDENT_THUNDER.value(), SoundSource.HOSTILE, 0.35F, 1.8F);
		for (int i = 0; i <= jumps && at != null; i++) {
			Vec3 to = StormFx.center(at);
			StormFx.arc(level, from, to, thickness);
			StormFx.impact(level, to, 0.8F * thickness, 2);
			hit(level, caster, at, damage, shock);
			struck.add(at);
			from = to;
			at = NearestTarget.nearest(level, caster, at, to, jumpRange, e -> !struck.contains(e) && isFoe.test(e));
		}
	}

	/** Lightning Nova: a ring out from {@code caster}, every foe in it hit and stunned. */
	static void nova(ServerLevel level, LivingEntity caster, float power, Predicate<LivingEntity> isFoe) {
		Vec3 center = caster.position();
		StormFx.flash(level, center.add(0.0, 1.0, 0.0), 1.6F);
		StormFx.ring(level, center.add(0.0, 0.1, 0.0), (float)NOVA_RANGE);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 0.8F, 1.5F);
		AABB box = caster.getBoundingBox().inflate(NOVA_RANGE, NOVA_RANGE * 0.5, NOVA_RANGE);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> isFoe.test(e) && e.distanceTo(caster) <= NOVA_RANGE)) {
			StormFx.arc(level, hand(caster), StormFx.center(e), 1.2F);
			if (e.hurtServer(level, harm(level, caster), NOVA * power)) {
				StormShock.shock(e, caster, NOVA_STUN, true);
				Vec3 push = e.position().subtract(center).multiply(1.0, 0.0, 1.0);
				if (push.lengthSqr() > 1.0E-4) {
					e.knockback(0.75, -push.x, -push.z, harm(level, caster), NOVA * power);
				}
			}
		}
	}

	/** Lightning Strike: a bolt from the sky onto {@code target}, hurting everyone of the caster's foes round it. */
	static void strike(ServerLevel level, LivingEntity caster, LivingEntity target, float power, Predicate<LivingEntity> isFoe) {
		Vec3 ground = target.position();
		StormFx.strike(level, ground, 16.0F);
		level.playSound(null, ground.x, ground.y, ground.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 1.0F, 1.2F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(ground, ground).inflate(STRIKE_RADIUS),
			e -> (e == target || isFoe.test(e)) && e.position().distanceTo(ground) <= STRIKE_RADIUS)) {
			hit(level, caster, e, STRIKE * power, STRIKE_SHOCK);
		}
	}

	/** The Thunderstorms going on: each strikes once a second where its foe is (it drifts after them), till it's spent. */
	private static void tick(MinecraftServer server) {
		if (CLOUDS.isEmpty()) {
			return;
		}
		for (Iterator<Cloud> it = CLOUDS.iterator(); it.hasNext();) {
			Cloud c = it.next();
			if (!c.caster.isAlive() || c.caster.level() != c.level || c.left <= 0) {
				it.remove();
				continue;
			}
			if (c.follow != null && c.follow.isAlive() && c.follow.level() == c.level) {
				// it drifts after its foe, a block a second at most
				Vec3 to = c.follow.position();
				Vec3 step = to.subtract(c.at);
				double len = step.length();
				c.at = len <= 0.05 ? to : c.at.add(step.scale(Math.min(1.0, 0.05 / len)));
			}
			if (c.level.getGameTime() < c.next) {
				continue;
			}
			c.next = c.level.getGameTime() + CLOUD_EVERY;
			c.left--;
			List<LivingEntity> under = c.level.getEntitiesOfClass(LivingEntity.class, new AABB(c.at, c.at).inflate(CLOUD_RADIUS, 8.0, CLOUD_RADIUS),
				e -> c.isFoe.test(e) && Mth.square(e.getX() - c.at.x) + Mth.square(e.getZ() - c.at.z) <= CLOUD_RADIUS * CLOUD_RADIUS);
			under.sort((a, b) -> Double.compare(a.distanceToSqr(c.at), b.distanceToSqr(c.at)));
			if (under.isEmpty()) {
				BlockPos top = c.level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(c.at));
				StormFx.strike(c.level, Vec3.atBottomCenterOf(top), 10.0F);
				continue;
			}
			for (int i = 0; i < Math.min(CLOUD_TARGETS, under.size()); i++) {
				LivingEntity e = under.get(i);
				StormFx.strike(c.level, e.position(), 10.0F);
				hit(c.level, c.caster, e, c.damage, CLOUD_SHOCK);
			}
			c.level.playSound(null, c.at.x, c.at.y, c.at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.HOSTILE, 0.6F, 1.3F);
		}
	}
}
