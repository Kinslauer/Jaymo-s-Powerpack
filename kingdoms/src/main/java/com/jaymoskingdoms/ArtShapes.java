package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.CombatArts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jspecify.annotations.Nullable;

/**
 * The shapes the seven other elements' arts take ({@link SevenArts}, RPG classes patch 8, E19 and E20: "a held beam or cone, a
 * field, a wave, and a summon"), shared by {@link FireArts}, {@link IceArts}, {@link LightningArts}, {@link RestorationArts},
 * {@link DeathArts}, {@link BloodArts} and {@link WildArts}. The summon is {@link ArtSpirit}'s.
 * <ul>
 * <li><b>Held</b> ({@link #hold}): a beam, a cone or a field kept up with {@link Concentration} and worked each tick until it
 * ends, breaks, or its caster goes.</li>
 * <li><b>A cone</b> ({@link #cone}): the living things in a cone from the hand, in sight.</li>
 * <li><b>A beam</b> ({@link #ray}): the first living thing a straight beam from the hand meets, and where it stops.</li>
 * <li><b>A field</b> ({@link #inside}): the living things standing in a circle on the ground.</li>
 * <li><b>A wave</b> ({@link #wave}): a wave that rolls out ahead and touches each thing in its way once.</li>
 * </ul>
 * And what each element does to whom it touches ({@link #touch}: burn, chill, shock, sear, wither, cut, soak, stagger, lift),
 * which the arts use and the wild ones pick among; and the rule for real fire ({@link #kindle}): set only where the caster
 * may build and the game lets fire spread, never in a realm's settlement, and the forest fires take it from there.
 * Effects go through {@link Fx}.
 */
final class ArtShapes {
	/** A real fire is never set within this far of a realm's settlement (as the stone ring is never raised there). */
	static final double CLAIMED_REACH = EarthArts.CLAIMED_REACH;
	/** How long a soft touch's slow lasts (ticks), and the freeze it lays (ticks) and the most it builds to. */
	static final int TOUCH_SLOW = 40, TOUCH_FREEZE = 60, FREEZE_MOST = 300;
	/** A burn's seconds, a cut's bleeding seconds, a wither's ticks. */
	static final int BURN_SECONDS = 3, CUT_SECONDS = 3, WITHER_TICKS = 60;
	/** A shock's chance on a touch, and how much harder the undead take a searing. */
	static final double SHOCK_CHANCE = 0.15;
	static final float SEAR_UNDEAD = 1.5F;
	/** How long a wave takes to roll its reach (ticks) unless told, and how deep its front is (blocks). */
	static final int WAVE_TICKS = 14;
	static final double WAVE_DEPTH = 1.3;

	/** One tick of a held working. */
	interface Tick {
		void tick(Held h, Player caster, long now);
	}

	/** What a shape does to one thing it touches, at the working's {@code power}. */
	interface Touch {
		void touch(ServerLevel level, Player caster, LivingEntity e, float power);
	}

	/** A held working: its spell, when it began and ends, its power, where it was set (a field), and its tick. */
	static final class Held {
		final ServerLevel level;
		final String spell;
		final long start, until;
		final float power;
		final Vec3 at;
		final Tick tick;
		/** Whom it has touched already, for those that touch each once. */
		final Set<UUID> touched = new HashSet<>();

		Held(ServerLevel level, String spell, long start, long until, float power, Vec3 at, Tick tick) {
			this.level = level;
			this.spell = spell;
			this.start = start;
			this.until = until;
			this.power = power;
			this.at = at;
			this.tick = tick;
		}

		long age(long now) {
			return now - this.start;
		}
	}

	/** A wave rolling out: where from, which way, how far and wide, and what it does. */
	private static final class Wave {
		final ServerLevel level;
		final UUID caster;
		final Vec3 from, way;
		final double reach, width;
		final int ticks;
		final long start;
		final float power;
		final Touch foe;
		final @Nullable Touch friend;
		final @Nullable Consumer<Vec3> front;
		final Set<UUID> met = new HashSet<>();

		Wave(ServerLevel level, UUID caster, Vec3 from, Vec3 way, double reach, double width, int ticks, long start, float power, Touch foe,
			@Nullable Touch friend, @Nullable Consumer<Vec3> front) {
			this.level = level;
			this.caster = caster;
			this.from = from;
			this.way = way;
			this.reach = reach;
			this.width = width;
			this.ticks = ticks;
			this.start = start;
			this.power = power;
			this.foe = foe;
			this.friend = friend;
			this.front = front;
		}
	}

	/** What the beam met: the first living thing (or none), and where the beam starts and stops. */
	record Ray(@Nullable LivingEntity first, Vec3 from, Vec3 tip) {
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();
	private static final List<Wave> WAVES = new ArrayList<>();

	private ArtShapes() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ArtShapes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	static void clear() {
		HELD.clear();
		WAVES.clear();
	}

	// ---- held -----------------------------------------------------------------------------------------------------------------

	/**
	 * {@code caster} holds {@code spell} for {@code ticks} ({@link Concentration}: another held spell or a hard blow ends it),
	 * worked by {@code tick} every tick, at {@code at} (a field's ground; the caster's feet for a beam or cone).
	 */
	static boolean hold(ServerLevel level, Player caster, String spell, int ticks, float power, Vec3 at, Tick tick) {
		UUID id = caster.getUUID();
		long now = level.getGameTime();
		Held held = new Held(level, spell, now, now + ticks, power, at, tick);
		// whatever they held before ends first (its end must not take this one down)
		Concentration.hold(caster, spell, ticks, () -> HELD.remove(id, held));
		HELD.put(id, held);
		return true;
	}

	/** Whether {@code caster} holds {@code spell} now. */
	static boolean holding(Player caster, String spell) {
		Held h = HELD.get(caster.getUUID());
		return h != null && h.spell.equals(spell);
	}

	// ---- cone, beam, field ------------------------------------------------------------------------------------------------------

	/** Where a beam or a cone leaves the hand. */
	static Vec3 hand(Player caster) {
		return caster.getEyePosition().add(0.0, -0.3, 0.0);
	}

	/** The living things (not the caster) in a cone {@code reach} long from the hand, {@code cos} the cosine of its half angle, in sight. */
	static List<LivingEntity> cone(ServerLevel level, Player caster, double reach, double cos) {
		Vec3 eye = hand(caster), look = caster.getLookAngle();
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(reach), e -> e != caster && e.isAlive() && !e.isSpectator())) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double far = to.length();
			if (far > reach || far > 0.5 && to.scale(1.0 / far).dot(look) < cos || !caster.hasLineOfSight(e)) {
				continue;
			}
			out.add(e);
		}
		return out;
	}

	/** Motes along a cone from the hand: {@code count} of them in {@code colour}. */
	static void drawCone(ServerLevel level, Player caster, double reach, double spread, int count, int colour) {
		Vec3 eye = hand(caster), look = caster.getLookAngle();
		var random = level.getRandom();
		for (int i = 0; i < count; i++) {
			Vec3 way = look.add((random.nextDouble() - 0.5) * spread, (random.nextDouble() - 0.5) * spread * 0.7, (random.nextDouble() - 0.5) * spread).normalize();
			Vec3 p = eye.add(way.scale(0.8 + random.nextDouble() * reach));
			level.sendParticles(Fx.mote(colour, 0.6F + random.nextFloat() * 0.6F), p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.0);
		}
	}

	/** A beam {@code reach} long from the hand along the look, {@code width} wide: the first living thing {@code meets} lets stop it, or the wall. */
	static Ray ray(ServerLevel level, Player caster, double reach, double width, Predicate<LivingEntity> meets) {
		Vec3 eye = hand(caster), look = caster.getLookAngle();
		Vec3 end = eye.add(look.scale(reach));
		BlockHitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster));
		Vec3 stop = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation();
		LivingEntity first = null;
		double best = stop.distanceTo(eye);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, stop).inflate(1.0), e -> e != caster && e.isAlive() && !e.isSpectator()
			&& meets.test(e))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double along = to.dot(look);
			if (along > 0.0 && along < best && to.subtract(look.scale(along)).length() <= e.getBbWidth() * 0.5 + width) {
				first = e;
				best = along;
			}
		}
		return new Ray(first, eye.add(look.scale(0.6)), first != null ? first.getBoundingBox().getCenter() : eye.add(look.scale(best)));
	}

	/** The living things standing within {@code radius} of {@code at} on the ground (up to {@code height} over it). */
	static List<LivingEntity> inside(ServerLevel level, Vec3 at, double radius, double height) {
		AABB box = new AABB(at.x - radius, at.y - 1.5, at.z - radius, at.x + radius, at.y + height, at.z + radius);
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator())) {
			double dx = e.getX() - at.x, dz = e.getZ() - at.z;
			if (dx * dx + dz * dz <= radius * radius) {
				out.add(e);
			}
		}
		return out;
	}

	// ---- wave ----------------------------------------------------------------------------------------------------------------

	/**
	 * A wave rolls out from in front of {@code caster} along their look (level), {@code reach} far over {@code ticks},
	 * {@code width} to each side: each foe it meets is touched by {@code foe} once, each friend by {@code friend} (if any), and
	 * {@code front} (if any) is told where its front is every few ticks.
	 */
	static boolean wave(ServerLevel level, Player caster, double reach, double width, int ticks, float power, int colour, Touch foe, @Nullable Touch friend,
		@Nullable Consumer<Vec3> front) {
		Vec3 look = caster.getLookAngle();
		Vec3 way = new Vec3(look.x, 0.0, look.z);
		way = way.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, caster.getYRot()) : way.normalize();
		Vec3 from = caster.position().add(way);
		WAVES.add(new Wave(level, caster.getUUID(), from, way, reach, width, ticks, level.getGameTime(), power, foe, friend, front));
		Fx.wave(level, from, way, reach, (float) width * 2.0F, colour, ticks);
		return true;
	}

	/** One tick of a wave: false once it has rolled its reach. */
	private static boolean roll(Wave w, Player caster, long now) {
		long age = now - w.start;
		if (age > w.ticks) {
			return false;
		}
		Vec3 front = w.from.add(w.way.scale(w.reach * (age / (double) w.ticks)));
		Vec3 side = new Vec3(-w.way.z, 0.0, w.way.x);
		AABB box = new AABB(front, front).inflate(w.width + WAVE_DEPTH, 2.0, w.width + WAVE_DEPTH);
		for (LivingEntity e : w.level.getEntitiesOfClass(LivingEntity.class, box, e -> e != caster && e.isAlive() && !e.isSpectator())) {
			Vec3 off = e.position().subtract(front);
			if (Math.abs(off.dot(w.way)) > WAVE_DEPTH || Math.abs(off.dot(side)) > w.width || w.met.contains(e.getUUID())) {
				continue;
			}
			if (ElementArts.foe(caster, e)) {
				w.met.add(e.getUUID());
				e.damageCooldownTime = 0;
				w.foe.touch(w.level, caster, e, w.power);
			} else if (w.friend != null && ElementArts.friend(caster, e)) {
				w.met.add(e.getUUID());
				w.friend.touch(w.level, caster, e, w.power);
			}
		}
		if (w.front != null && age % 3 == 0) {
			w.front.accept(front);
		}
		return true;
	}

	/** {@code e} knocked along {@code way} (level) by {@code knock}, a little up. */
	static void knock(LivingEntity e, Vec3 way, double knock) {
		Vec3 k = new Vec3(way.x, 0.0, way.z).normalize().scale(knock);
		e.setDeltaMovement(e.getDeltaMovement().add(k.x, 0.25, k.z));
		e.syncVelocity = true;
	}

	/** The way from {@code caster} to {@code e}, level. */
	static Vec3 away(Player caster, LivingEntity e) {
		Vec3 d = e.position().subtract(caster.position());
		return d.lengthSqr() < 1.0E-4 ? caster.getLookAngle() : d;
	}

	// ---- what each element does --------------------------------------------------------------------------------------------

	/** The colour {@code element}'s arts are drawn in (blood's own red, where the reserve bars have none). */
	static int colour(String element) {
		return switch (element) {
			case "blood" -> BloodArts.COLOUR;
			case "wild" -> WildArts.COLOUR;
			default -> Absorption.colour(element);
		};
	}

	/** {@code e} touched by {@code element} for {@code amount}: the element's own bite, by {@code caster}. True if it bit. */
	static boolean touch(String element, ServerLevel level, Player caster, LivingEntity e, float amount) {
		return switch (element) {
			case "fire" -> burn(level, caster, e, amount, BURN_SECONDS);
			case "ice" -> chill(level, caster, e, amount, TOUCH_FREEZE);
			case "lightning" -> shock(level, caster, e, amount, SHOCK_CHANCE);
			case "restoration" -> sear(level, caster, e, amount);
			case "death" -> wither(level, caster, e, amount);
			case "blood" -> cut(level, caster, e, amount, CUT_SECONDS);
			case "water" -> {
				boolean bit = ElementArts.harm(level, caster, e, amount);
				WaterArts.soak(level, caster, e);
				yield bit;
			}
			case "earth" -> {
				boolean bit = ElementArts.harm(level, caster, e, amount);
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, TOUCH_SLOW, 1), caster);
				e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, TOUCH_SLOW, 0), caster);
				yield bit;
			}
			case "air" -> {
				boolean bit = ElementArts.harm(level, caster, e, amount);
				e.setDeltaMovement(e.getDeltaMovement().add(0.0, 0.55, 0.0));
				e.syncVelocity = true;
				yield bit;
			}
			default -> ElementArts.harm(level, caster, e, amount);
		};
	}

	/** Fire: the blow, and alight for {@code seconds} (what fire can't hurt only takes the blow). */
	static boolean burn(ServerLevel level, Player caster, LivingEntity e, float amount, int seconds) {
		boolean bit = ElementArts.harm(level, caster, e, amount);
		if (!e.fireImmune() && !e.isInWaterOrRain()) {
			e.igniteForSeconds(seconds);
		}
		level.sendParticles(ParticleTypes.FLAME, e.getX(), e.getY(0.6), e.getZ(), 6, 0.25, 0.3, 0.25, 0.02);
		return bit;
	}

	/** Ice: the blow, frost laid on ({@code freeze} ticks more, to {@link #FREEZE_MOST}) and a slow, harder once frozen through. */
	static boolean chill(ServerLevel level, Player caster, LivingEntity e, float amount, int freeze) {
		boolean bit = ElementArts.harm(level, caster, e, amount);
		e.setTicksFrozen(Math.min(FREEZE_MOST, Math.max(e.getTicksFrozen(), 0) + freeze));
		e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, TOUCH_SLOW, e.isFullyFrozen() ? 2 : 0), caster);
		level.sendParticles(ParticleTypes.SNOWFLAKE, e.getX(), e.getY(0.6), e.getZ(), 6, 0.25, 0.3, 0.25, 0.02);
		return bit;
	}

	/** Lightning: the blow (harder on the shocked), and a chance to shock ({@code storm.StormShock}); a Stormborn takes none. */
	static boolean shock(ServerLevel level, Player caster, LivingEntity e, float amount, double chance) {
		if (com.jaymoskingdoms.storm.StormShock.lightningProof(e)) {
			return false;
		}
		boolean bit = ElementArts.harm(level, caster, e, amount * com.jaymoskingdoms.storm.StormShock.bonus(e));
		com.jaymoskingdoms.storm.StormShock.roll(e, caster, chance);
		level.sendParticles(Fx.CRACKLE, e.getX(), e.getY(0.6), e.getZ(), 8, 0.25, 0.3, 0.25, 0.2);
		return bit;
	}

	/** Restoration's light: it sears the undead (harder, and they smoulder); on a living foe it only stings. */
	static boolean sear(ServerLevel level, Player caster, LivingEntity e, float amount) {
		boolean undead = Restoration.undead(e);
		boolean bit = ElementArts.harm(level, caster, e, undead ? amount * SEAR_UNDEAD : amount * 0.5F);
		if (undead && !e.fireImmune()) {
			e.igniteForSeconds(2.0F);
		}
		level.sendParticles(Restoration.GOLD_MOTE, e.getX(), e.getY(0.6), e.getZ(), 6, 0.25, 0.3, 0.25, 0.02);
		return bit;
	}

	/** Death: the blow, a withering (the undead are past it) and weakness. */
	static boolean wither(ServerLevel level, Player caster, LivingEntity e, float amount) {
		boolean bit = ElementArts.harm(level, caster, e, amount);
		if (!Restoration.undead(e)) {
			e.addEffect(new MobEffectInstance(MobEffects.WITHER, WITHER_TICKS, 0), caster);
		}
		e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, WITHER_TICKS, 0), caster);
		level.sendParticles(Necromancy.VIOLET_MOTE, e.getX(), e.getY(0.6), e.getZ(), 6, 0.25, 0.3, 0.25, 0.02);
		return bit;
	}

	/** Blood: the blow, and a wound that bleeds {@code seconds} if it bit (what has no blood only takes the blow). */
	static boolean cut(ServerLevel level, Player caster, LivingEntity e, float amount, int seconds) {
		boolean bit = ElementArts.harm(level, caster, e, amount);
		if (bit && !bloodless(e) && caster instanceof ServerPlayer sp && seconds > 0) {
			CombatArts.bleed(level, sp, e, seconds);
		}
		return bit;
	}

	/** Whether {@code e} has no blood to draw: the undead, golems and what is made of stone or iron. */
	static boolean bloodless(LivingEntity e) {
		return Restoration.undead(e) || e instanceof AbstractGolem || e instanceof net.minecraft.world.entity.monster.Blaze
			|| e instanceof net.minecraft.world.entity.monster.Shulker || e instanceof ArtSpirit;
	}

	/** {@code caster} drinks {@code amount} back (death's and blood's draw). */
	static void drink(Player caster, float amount) {
		if (amount > 0.0F && caster.isAlive() && caster.getHealth() < caster.getMaxHealth()) {
			caster.heal(amount);
		}
	}

	// ---- real fire and frost --------------------------------------------------------------------------------------------------

	/** Whether the ground round {@code at} is a realm's settlement, where no art sets fire. */
	static boolean settled(ServerLevel level, Vec3 at) {
		BlockPos centre = BlockPos.containing(at);
		return TownWork.realm(level, centre) != null || Factions.around(level.getServer(), level, centre, CLAIMED_REACH) != null;
	}

	/** Whether {@code caster} may change the block at {@code pos}: they may build, it's theirs to touch, in the border and loaded. */
	static boolean mayTouch(ServerLevel level, Player caster, BlockPos pos) {
		return caster.mayBuild() && level.mayInteract(caster, pos) && level.getWorldBorder().isWithinBounds(pos) && Loaded.made(level, pos);
	}

	/**
	 * Up to {@code most} real fires on the free ground within {@code radius} of {@code at}, each with {@code chance}: only where
	 * {@code caster} may build, the game lets fire spread, a fire can stand, and not in a realm's settlement. How many were set.
	 */
	static int kindle(ServerLevel level, Player caster, Vec3 at, double radius, int most, float chance) {
		if (most <= 0 || settled(level, at)) {
			return 0;
		}
		BlockPos centre = BlockPos.containing(at);
		int reach = (int) Math.ceil(radius), lit = 0;
		var random = level.getRandom();
		for (int dy = -1; dy <= 1 && lit < most; dy++) {
			for (int dx = -reach; dx <= reach && lit < most; dx++) {
				for (int dz = -reach; dz <= reach && lit < most; dz++) {
					BlockPos pos = centre.offset(dx, dy, dz);
					if (dx * dx + dz * dz > radius * radius || random.nextFloat() >= chance || !mayTouch(level, caster, pos) || !level.canSpreadFireAround(pos)
						|| !level.getBlockState(pos).isAir() || !BaseFireBlock.canBePlacedAt(level, pos, Direction.UP)) {
						continue;
					}
					level.setBlock(pos, BaseFireBlock.getState(level, pos), Block.UPDATE_ALL);
					lit++;
				}
			}
		}
		if (lit > 0) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.7F, 1.1F);
		}
		return lit;
	}

	/**
	 * Still water within {@code radius} of {@code at} skinned with frosted ice (as frost-walking boots leave, and it melts back the
	 * same way), only where {@code caster} may build. How many.
	 */
	static int frost(ServerLevel level, Player caster, Vec3 at, double radius) {
		BlockPos centre = BlockPos.containing(at);
		int reach = (int) Math.ceil(radius), done = 0;
		var random = level.getRandom();
		for (int dy = -2; dy <= 1; dy++) {
			for (int dx = -reach; dx <= reach; dx++) {
				for (int dz = -reach; dz <= reach; dz++) {
					BlockPos pos = centre.offset(dx, dy, dz);
					if (dx * dx + dz * dz > radius * radius || !level.getBlockState(pos.above()).isAir() || !mayTouch(level, caster, pos)) {
						continue;
					}
					var state = level.getBlockState(pos);
					// (and, as frost-walking boots, never round something standing in the water)
					if (!(state.getBlock() instanceof LiquidBlock) || !state.getFluidState().is(FluidTags.WATER) || !state.getFluidState().isSource()
						|| !level.isUnobstructed(Blocks.FROSTED_ICE.defaultBlockState(), pos, CollisionContext.empty())) {
						continue;
					}
					level.setBlock(pos, Blocks.FROSTED_ICE.defaultBlockState(), Block.UPDATE_ALL);
					level.scheduleTick(pos, Blocks.FROSTED_ICE, 60 + random.nextInt(60));
					done++;
				}
			}
		}
		return done;
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!HELD.isEmpty()) {
			// over a copy: a tick's blow can break its caster's hold (a thorn, a ward struck back), which takes it out of HELD
			for (Map.Entry<UUID, Held> e : new ArrayList<>(HELD.entrySet())) {
				Held h = e.getValue();
				if (HELD.get(e.getKey()) != h) {
					continue;
				}
				Player caster = h.level.getPlayerByUUID(e.getKey());
				long now = h.level.getGameTime();
				if (caster == null || !caster.isAlive() || caster.level() != h.level || now >= h.until) {
					HELD.remove(e.getKey(), h);
					continue;
				}
				h.tick.tick(h, caster, now);
			}
		}
		if (!WAVES.isEmpty()) {
			for (Wave w : new ArrayList<>(WAVES)) {
				Player caster = w.level.getPlayerByUUID(w.caster);
				if (caster == null || !roll(w, caster, w.level.getGameTime())) {
					WAVES.remove(w);
				}
			}
		}
	}
}
