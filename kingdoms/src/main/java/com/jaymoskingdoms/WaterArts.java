package com.jaymoskingdoms;

import com.jaymoskingdoms.monsters.WetCreepers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Water's eight arts ({@link ElementArts}, RPG classes patch 7, E1 to E8; Andy: "mostly the water magic"):
 * <ul>
 * <li><b>Bubble Spray</b> (E1, held): a cone of bubbles from the hand for {@link #SPRAY_TICKS}: foes in it are stung and
 * soaked, friends in it healed.</li>
 * <li><b>Water Orbs</b> (E2): four orbs of water in a spread, each stinging and soaking the foe it meets.</li>
 * <li><b>Spring Burst</b> (E3): a spring bursts up round the caster: friends are washed clean of what ails them ({@link ElementArts#cleanse})
 * and healed, foes are struck and thrown up, and every fire near is put out, real fire blocks too (as the townsfolk beat a
 * fire out, {@link Firefighting}: the block simply goes, and a lit campfire goes dark).</li>
 * <li><b>Pressure Jet</b> (E4, held): a beam of water that shoves and soaks whatever it meets first, and puts out the fire it
 * plays on.</li>
 * <li><b>Rain Cloud</b> (E5, held): a cloud over where you look; its rain heals friends, stings and soaks foes and puts out the
 * fires under it.</li>
 * <li><b>Tidal Wave</b> (E6): a wave rolls out ahead and back again; it knocks down the foes it meets, each way, and carries the
 * dropped things it meets with it (so it brings them back).</li>
 * <li><b>Water Whip</b> (E7): a lash at the foe in sight that soaks it and drags it to you.</li>
 * <li><b>Bubble Ward</b> (E8): a bubble round the friend in sight (or you) that soaks one blow, and lets them breathe under
 * water while it holds.</li>
 * </ul>
 * Soaked is Jaymo's Powers' Soaked where there is Powers (wet creepers fizzle, {@link WetCreepers}), and always a short slow
 * and the fire put out; what fears water (an enderman, a blaze) takes more.
 */
public final class WaterArts {
	/** The water's colours: the arts, and the rain cloud's grey. */
	static final int COLOUR = ElementArts.WATER, CLOUD_COLOUR = 0x5C6A82;
	/** Soaked: how long Powers' Soaked lasts, the slow (ticks), and the bite on what fears water. */
	static final int SOAK_TICKS = 20 * 15, SOAK_SLOW = 40;
	static final float SOAK_FEARED = 3.0F;

	/** Bubble Spray: how long it is held, how often it hits (ticks), its reach and width (the cosine of the half angle), its sting and heal. */
	static final int SPRAY_TICKS = 20 * 5, SPRAY_EVERY = 5;
	static final double SPRAY_REACH = 7.0, SPRAY_COS = 0.8;
	static final float SPRAY_STING = 1.5F, SPRAY_HEAL = 1.0F;

	/** Water Orbs: how many, the angle between them (radians), their speed, flight (ticks) and fall, and each one's sting. */
	static final int ORBS = 4, ORB_FLIGHT = 22;
	static final double ORB_SPREAD = 0.14, ORB_SPEED = 1.2, ORB_DROP = 0.01;
	static final float ORB_DAMAGE = 3.5F;

	/** Spring Burst: its reach, the heal and the blow, the throw up, and how far fires are put out (blocks). */
	static final double SPRING_RADIUS = 4.0, SPRING_LIFT = 0.5, DOUSE_RADIUS = 6.0;
	static final float SPRING_HEAL = 4.0F, SPRING_DAMAGE = 4.0F;

	/** Pressure Jet: how long it is held, its reach, the shove a tick, and the sting every {@link #JET_STING_EVERY} ticks. */
	static final int JET_TICKS = 20 * 4, JET_STING_EVERY = 10;
	static final double JET_REACH = 12.0, JET_PUSH = 0.35, JET_WIDTH = 0.7;
	static final float JET_DAMAGE = 1.0F;

	/** Rain Cloud: how far it is set, how long it is held, how wide, how high, how often it rains its heal and sting (ticks). */
	static final double CLOUD_REACH = 20.0, CLOUD_RADIUS = 4.5, CLOUD_HEIGHT = 5.0;
	static final int CLOUD_TICKS = 20 * 12, CLOUD_EVERY = 20;
	static final float CLOUD_HEAL = 1.5F, CLOUD_STING = 1.5F;

	/** Tidal Wave: how far it rolls, how long out (and as long back), how wide, its blow, the knock and the stun (ticks). */
	static final double WAVE_REACH = 10.0, WAVE_WIDTH = 3.0, WAVE_DEPTH = 1.3, WAVE_KNOCK = 0.9;
	static final int WAVE_TICKS = 20;
	static final float WAVE_DAMAGE = 5.0F;
	static final int WAVE_DOWN = 25;
	/**
	 * Tidal Wave: how high over the caster's feet it looks for a wall that stops it (a step lower than this it rolls over), how far
	 * down a dropped thing it carries must have ground (or it is left where it is, not rolled off a ledge or into the void), and
	 * the hop it gives a dropped thing on the ground.
	 */
	static final double WAVE_WALL = 1.2, WAVE_GROUND = 4.0, WAVE_HOP = 0.12;

	/** Water Whip: its reach, the blow, and how hard it drags. */
	static final double WHIP_REACH = 12.0, WHIP_DRAG = 1.1;
	static final float WHIP_DAMAGE = 4.0F;

	/** Bubble Ward: how far a friend may be, and how long it holds (ticks). */
	static final double WARD_REACH = 16.0;
	static final int WARD_TICKS = 20 * 30;
	/** Water Torrent (spectacle): duration, reach, width, damage per pulse, knockback, and wet bonus multiplier. */
	static final int TORRENT_TICKS = 20 * 4, TORRENT_EVERY = 5;
	static final double TORRENT_REACH = 16.0, TORRENT_WIDTH = 1.4, TORRENT_PUSH = 0.55;
	static final float TORRENT_DAMAGE = 2.5F, TORRENT_BURST = 6.0F;
	/** Focus Heal & Healing Cloud: aqua healing colour, reach, heal amounts, cloud radius/duration. */
	static final int HEAL_COLOUR = 0x5CE6FF;
	static final double FOCUS_HEAL_REACH = 12.0, HEAL_CLOUD_RADIUS = 5.0;
	static final float FOCUS_HEAL_AMOUNT = 7.0F, HEAL_CLOUD_AMOUNT = 2.0F;
	static final int HEAL_CLOUD_TICKS = 20 * 8, HEAL_CLOUD_EVERY = 20;

	/** A held spray, jet or cloud: whose, until when, and (a cloud) where. */
	private static final class Held {
		final ServerLevel level;
		final String spell;
		final long until;
		final float power;
		final Vec3 at;

		Held(ServerLevel level, String spell, long until, float power, Vec3 at) {
			this.level = level;
			this.spell = spell;
			this.until = until;
			this.power = power;
			this.at = at;
		}
	}

	/** A tidal wave rolling: where it started, which way, how far (to the first wall), when, and who it has knocked each way. */
	private static final class Wave {
		final ServerLevel level;
		final UUID caster;
		final Vec3 from, way;
		final double reach;
		final long start;
		final float power;
		final Set<UUID> out = new HashSet<>(), back = new HashSet<>();

		Wave(ServerLevel level, UUID caster, Vec3 from, Vec3 way, double reach, long start, float power) {
			this.level = level;
			this.caster = caster;
			this.from = from;
			this.way = way;
			this.reach = reach;
			this.start = start;
			this.power = power;
		}
	}

	private static final Map<UUID, Held> HELD = new HashMap<>();
	private static final List<Wave> WAVES = new ArrayList<>();
	/** Who wears a bubble, until when. */
	private static final Map<UUID, Long> WARDS = new HashMap<>();
	private static @Nullable Holder<MobEffect> soaked;
	private static boolean lookedForSoaked;

	private WaterArts() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WaterArts::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
		// the bubble takes one blow (not one its hurt time would turn away anyway)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> {
			Long until = WARDS.get(victim.getUUID());
			if (until == null || amount <= 0.0F || victim.hurtTime > 0 || source.getEntity() == null && source.getDirectEntity() == null
				|| !(victim.level() instanceof ServerLevel level)) {
				return true;
			}
			WARDS.remove(victim.getUUID());
			Vec3 at = victim.getBoundingBox().getCenter();
			Fx.blast(level, at, 1.2F, COLOUR);
			level.sendParticles(ParticleTypes.SPLASH, at.x, at.y, at.z, 30, 0.5, 0.6, 0.5, 0.1);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.BUBBLE_POP, SoundSource.PLAYERS, 1.2F, 0.8F);
			return false;
		});
	}

	static void clear() {
		HELD.clear();
		WAVES.clear();
		WARDS.clear();
	}

	static boolean ours(String spell) {
		return switch (spell) {
			case ElementArts.BUBBLE_SPRAY, ElementArts.WATER_ORBS, ElementArts.SPRING_BURST, ElementArts.PRESSURE_JET, ElementArts.RAIN_CLOUD,
				ElementArts.TIDAL_WAVE, ElementArts.WATER_WHIP, ElementArts.BUBBLE_WARD, ElementArts.WATER_TORRENT, ElementArts.FOCUS_HEAL,
				ElementArts.HEALING_CLOUD -> true;
			default -> false;
		};
	}

	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		return switch (spell) {
			case ElementArts.BUBBLE_SPRAY -> hold(level, caster, spell, SPRAY_TICKS, power, caster.position(), SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT);
			case ElementArts.WATER_ORBS -> orbs(level, caster, power);
			case ElementArts.SPRING_BURST -> spring(level, caster, power);
			case ElementArts.PRESSURE_JET -> hold(level, caster, spell, JET_TICKS, power, caster.position(), SoundEvents.BUCKET_EMPTY);
			case ElementArts.RAIN_CLOUD -> hold(level, caster, spell, Math.round(CLOUD_TICKS * Math.max(0.5F, power)), power,
				NewSpells.aim(level, caster, CLOUD_REACH), SoundEvents.WEATHER_RAIN_ABOVE);
			case ElementArts.TIDAL_WAVE -> wave(level, caster, power);
			case ElementArts.WATER_WHIP -> whip(level, caster, power);
			case ElementArts.BUBBLE_WARD -> ward(level, caster, power);
			case ElementArts.WATER_TORRENT -> startTorrent(level, caster, power);
			case ElementArts.FOCUS_HEAL -> focusHeal(level, caster, power);
			case ElementArts.HEALING_CLOUD -> hold(level, caster, spell, Math.round(HEAL_CLOUD_TICKS * Math.max(0.6F, power)), power,
				caster.position(), SoundEvents.BEACON_ACTIVATE);
			default -> false;
		};
	}

	// ---- soaked, and fires put out -------------------------------------------------------------------------------------------

	/** {@code target} soaked by {@code by}: the fire out, Powers' Soaked, a short slow, a creeper's fuse damp; what fears water hurts. */
	static void soak(ServerLevel level, @Nullable Player by, LivingEntity target) {
		target.clearFire();
		if (!lookedForSoaked) {
			lookedForSoaked = true;
			soaked = BuiltInRegistries.MOB_EFFECT.get(Identifier.fromNamespaceAndPath("jaymospowers", "soaked")).<Holder<MobEffect>>map(h -> h).orElse(null);
		}
		if (soaked != null) {
			target.addEffect(new MobEffectInstance(soaked, SOAK_TICKS, 0), by);
		}
		target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, SOAK_SLOW, 0), by);
		if (target instanceof Creeper creeper) {
			WetCreepers.soak(creeper);
		}
		if (by != null && (target.isSensitiveToWater() || target.fireImmune()) && ElementArts.foe(by, target)) {
			ElementArts.harm(level, by, target, SOAK_FEARED);
		}
	}

	/** Every fire within {@code radius} of {@code at} put out: fire blocks go, lit campfires go dark. How many. */
	static int douse(ServerLevel level, Vec3 at, double radius) {
		int out = 0;
		int r = (int) Math.ceil(radius);
		BlockPos centre = BlockPos.containing(at);
		for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-r, -2, -r), centre.offset(r, 3, r))) {
			if (pos.distToCenterSqr(at) > radius * radius || !Loaded.made(level, pos)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (state.is(BlockTags.FIRE)) {
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				out++;
			} else if (state.is(BlockTags.CAMPFIRES) && state.getValue(CampfireBlock.LIT)) {
				level.setBlock(pos, state.setValue(CampfireBlock.LIT, false), Block.UPDATE_ALL);
				out++;
			} else {
				continue;
			}
			level.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 3, 0.2, 0.1, 0.2, 0.01);
		}
		if (out > 0) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.8F, 1.2F);
		}
		return out;
	}

	// ---- the held ones: spray, jet, cloud ------------------------------------------------------------------------------------

	private static boolean hold(ServerLevel level, Player caster, String spell, int ticks, float power, Vec3 at, net.minecraft.sounds.SoundEvent sound) {
		UUID id = caster.getUUID();
		Held held = new Held(level, spell, level.getGameTime() + ticks, power, at);
		HELD.put(id, held);
		// only this cast's own hold: an older hold of the same spell, ended as this one begins, leaves this one be
		Concentration.hold(caster, spell, ticks, () -> HELD.remove(id, held));
		if (spell.equals(ElementArts.RAIN_CLOUD)) {
			Fx.sigil(level, at.add(0.0, 0.05, 0.0), (float) CLOUD_RADIUS, COLOUR, 30);
		}
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), sound, SoundSource.PLAYERS, 1.0F, 1.2F);
		return true;
	}

	private static void spray(Held h, Player caster, long now) {
		ServerLevel level = h.level;
		Vec3 eye = caster.getEyePosition().add(0.0, -0.3, 0.0), look = caster.getLookAngle();
		for (int i = 0; i < 6; i++) {
			Vec3 way = look.add((level.getRandom().nextDouble() - 0.5) * 0.6, (level.getRandom().nextDouble() - 0.5) * 0.4,
				(level.getRandom().nextDouble() - 0.5) * 0.6).normalize();
			Vec3 p = eye.add(way.scale(1.0 + level.getRandom().nextDouble() * SPRAY_REACH));
			level.sendParticles(Fx.mote(COLOUR, 0.6F + level.getRandom().nextFloat() * 0.5F), p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.0);
		}
		if (now % SPRAY_EVERY != 0) {
			return;
		}
		Fx.orb(level, eye.add(look.scale(0.9)), 0.3F, COLOUR, SPRAY_EVERY);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(SPRAY_REACH), e -> e != caster && e.isAlive())) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double far = to.length();
			if (far > SPRAY_REACH || far > 0.5 && to.scale(1.0 / far).dot(look) < SPRAY_COS || !caster.hasLineOfSight(e)) {
				continue;
			}
			if (ElementArts.foe(caster, e)) {
				e.damageCooldownTime = 0;
				ElementArts.harm(level, caster, e, SPRAY_STING * h.power);
				soak(level, caster, e);
			} else if (ElementArts.friend(caster, e)) {
				ElementArts.heal(level, caster, e, SPRAY_HEAL * h.power, "water");
				e.clearFire();
			}
		}
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.BUBBLE_POP, SoundSource.PLAYERS, 0.6F, 1.3F);
	}

	private static void jet(Held h, Player caster, long now) {
		ServerLevel level = h.level;
		Vec3 eye = caster.getEyePosition().add(0.0, -0.3, 0.0), look = caster.getLookAngle();
		Vec3 end = eye.add(look.scale(JET_REACH));
		net.minecraft.world.phys.BlockHitResult wall = level.clip(new net.minecraft.world.level.ClipContext(eye, end,
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, caster));
		Vec3 stop = wall.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? end : wall.getLocation();
		LivingEntity first = null;
		double best = stop.distanceTo(eye);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, stop).inflate(1.0), e -> e != caster && e.isAlive() && !e.isSpectator())) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double along = to.dot(look);
			if (along > 0.0 && along < best && to.subtract(look.scale(along)).length() <= e.getBbWidth() * 0.5 + JET_WIDTH) {
				first = e;
				best = along;
			}
		}
		Vec3 tip = eye.add(look.scale(best));
		if (now % 2 == 0) {
			Fx.beam(level, eye.add(look.scale(0.6)), tip, 0.22F, COLOUR, 3);
			level.sendParticles(ParticleTypes.SPLASH, tip.x, tip.y, tip.z, 8, 0.3, 0.3, 0.3, 0.1);
		}
		if (first != null) {
			if (!ElementArts.friend(caster, first) || ElementArts.foe(caster, first)) {
				first.setDeltaMovement(first.getDeltaMovement().add(look.x * JET_PUSH, 0.04, look.z * JET_PUSH));
				first.syncVelocity = true;
				if (now % JET_STING_EVERY == 0 && ElementArts.foe(caster, first)) {
					ElementArts.harm(level, caster, first, JET_DAMAGE * h.power);
					soak(level, caster, first);
				}
			}
			first.clearFire();
		}
		if (now % 10 == 0) {
			douse(level, tip, 1.5);
		}
	}

	private static void cloud(Held h, Player caster, long now) {
		ServerLevel level = h.level;
		Vec3 sky = h.at.add(0.0, CLOUD_HEIGHT, 0.0);
		if (now % 10 == 0) {
			Fx.pool(level, sky, (float) CLOUD_RADIUS, CLOUD_COLOUR, 12);
			level.sendParticles(ParticleTypes.CLOUD, sky.x, sky.y, sky.z, 8, CLOUD_RADIUS * 0.4, 0.2, CLOUD_RADIUS * 0.4, 0.0);
		}
		level.sendParticles(ParticleTypes.FALLING_WATER, sky.x, sky.y - 0.3, sky.z, 10, CLOUD_RADIUS * 0.5, 0.1, CLOUD_RADIUS * 0.5, 0.0);
		if (now % CLOUD_EVERY != 0) {
			return;
		}
		AABB under = new AABB(h.at.x - CLOUD_RADIUS, h.at.y - 2.0, h.at.z - CLOUD_RADIUS, h.at.x + CLOUD_RADIUS, sky.y, h.at.z + CLOUD_RADIUS);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, under, LivingEntity::isAlive)) {
			double dx = e.getX() - h.at.x, dz = e.getZ() - h.at.z;
			if (dx * dx + dz * dz > CLOUD_RADIUS * CLOUD_RADIUS) {
				continue;
			}
			if (ElementArts.foe(caster, e)) {
				e.damageCooldownTime = 0;
				ElementArts.harm(level, caster, e, CLOUD_STING * h.power);
				soak(level, caster, e);
			} else if (ElementArts.friend(caster, e)) {
				ElementArts.heal(level, caster, e, CLOUD_HEAL * h.power, "water");
				e.clearFire();
			}
		}
		douse(level, h.at, CLOUD_RADIUS);
	}

	// ---- orbs ----------------------------------------------------------------------------------------------------------------

	private static boolean orbs(ServerLevel level, Player caster, float power) {
		Vec3 from = caster.getEyePosition().add(caster.getLookAngle().scale(0.7)).add(0.0, -0.25, 0.0);
		for (int i = 0; i < ORBS; i++) {
			double angle = (i - (ORBS - 1) / 2.0) * ORB_SPREAD;
			Vec3 way = caster.getLookAngle().yRot((float) angle).normalize();
			ArtFlights.fly(level, caster, from, way.scale(ORB_SPEED), ORB_DROP, ORB_FLIGHT,
				at -> {
					Fx.orb(level, at, 0.25F, COLOUR, 2);
					level.sendParticles(Fx.mote(COLOUR, 0.7F), at.x, at.y, at.z, 1, 0.05, 0.05, 0.05, 0.0);
				},
				(target, at) -> {
					Fx.blast(level, at, 0.7F, COLOUR);
					target.damageCooldownTime = 0;
					ElementArts.harm(level, caster, target, ORB_DAMAGE * power);
					soak(level, caster, target);
					level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 0.6F, 1.4F);
				},
				at -> {
					Fx.blast(level, at, 0.5F, COLOUR);
					douse(level, at, 1.2);
				});
		}
		level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 0.8F, 1.5F);
		return true;
	}

	// ---- spring --------------------------------------------------------------------------------------------------------------

	private static boolean spring(ServerLevel level, Player caster, float power) {
		Vec3 at = caster.position();
		Fx.ring(level, at.add(0.0, 0.05, 0.0), (float) SPRING_RADIUS, COLOUR);
		Fx.wave(level, at, new Vec3(0.0, 1.0, 0.0), 2.5, 1.2F, COLOUR, 12);
		level.sendParticles(ParticleTypes.SPLASH, at.x, at.y + 0.3, at.z, 60, SPRING_RADIUS * 0.4, 0.3, SPRING_RADIUS * 0.4, 0.2);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(SPRING_RADIUS, 2.0, SPRING_RADIUS), LivingEntity::isAlive)) {
			if (ElementArts.foe(caster, e)) {
				ElementArts.harm(level, caster, e, SPRING_DAMAGE * power);
				e.setDeltaMovement(e.getDeltaMovement().add(0.0, SPRING_LIFT, 0.0));
				e.syncVelocity = true;
				soak(level, caster, e);
			} else if (ElementArts.friend(caster, e)) {
				ElementArts.cleanse(e);
				ElementArts.heal(level, caster, e, SPRING_HEAL * power, "water");
				level.sendParticles(Fx.mote(COLOUR, 0.9F), e.getX(), e.getY(0.6), e.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
			}
		}
		douse(level, at, DOUSE_RADIUS);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.2F, 0.9F);
		return true;
	}

	// ---- tidal wave ----------------------------------------------------------------------------------------------------------

	private static boolean wave(ServerLevel level, Player caster, float power) {
		Vec3 look = caster.getLookAngle();
		Vec3 way = new Vec3(look.x, 0.0, look.z);
		way = way.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, caster.getYRot()) : way.normalize();
		Vec3 from = caster.position().add(way.scale(1.0));
		// it rolls no further than the first wall in its way: nothing behind a wall is struck or carried, nothing pushed into one
		Vec3 high = from.add(0.0, WAVE_WALL, 0.0);
		net.minecraft.world.phys.BlockHitResult wall = level.clip(new net.minecraft.world.level.ClipContext(high, high.add(way.scale(WAVE_REACH)),
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, caster));
		double reach = wall.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? WAVE_REACH : Math.max(1.0, high.distanceTo(wall.getLocation()) - 0.5);
		WAVES.add(new Wave(level, caster.getUUID(), from, way, reach, level.getGameTime(), power));
		Fx.wave(level, from, way, reach, (float) WAVE_WIDTH * 2.0F, COLOUR, WAVE_TICKS);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.5F, 0.6F);
		return true;
	}

	/** One tick of a wave: false once it is home. */
	private static boolean rollWave(Wave w, Player caster, long now) {
		long age = now - w.start;
		if (age > WAVE_TICKS * 2L) {
			return false;
		}
		boolean back = age > WAVE_TICKS;
		if (age == WAVE_TICKS + 1L) {
			// and back again
			Fx.wave(w.level, w.from.add(w.way.scale(w.reach)), w.way.scale(-1.0), w.reach, (float) WAVE_WIDTH * 2.0F, COLOUR, WAVE_TICKS);
			w.level.playSound(null, caster.getX(), caster.getY(), caster.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.2F, 0.7F);
		}
		double d = back ? w.reach * (1.0 - (age - WAVE_TICKS) / (double) WAVE_TICKS) : w.reach * (age / (double) WAVE_TICKS);
		Vec3 front = w.from.add(w.way.scale(d));
		Vec3 going = w.way.scale(back ? -w.reach / WAVE_TICKS : w.reach / WAVE_TICKS);
		Vec3 side = new Vec3(-w.way.z, 0.0, w.way.x);
		AABB box = new AABB(front, front).inflate(WAVE_WIDTH + WAVE_DEPTH, 2.0, WAVE_WIDTH + WAVE_DEPTH);
		for (LivingEntity e : w.level.getEntitiesOfClass(LivingEntity.class, box, e -> ElementArts.foe(caster, e))) {
			Vec3 off = e.position().subtract(front);
			if (Math.abs(off.dot(w.way)) > WAVE_DEPTH || Math.abs(off.dot(side)) > WAVE_WIDTH || !(back ? w.back : w.out).add(e.getUUID())) {
				continue;
			}
			e.damageCooldownTime = 0;
			ElementArts.harm(w.level, caster, e, WAVE_DAMAGE * w.power);
			Vec3 knock = going.normalize().scale(WAVE_KNOCK);
			e.setDeltaMovement(knock.x, 0.35, knock.z);
			e.syncVelocity = true;
			// knocked off their feet a moment
			ElementArts.hold(e, caster, "spell_engine:stun", WAVE_DOWN);
			soak(w.level, caster, e);
		}
		// what lies on the ground goes with it
		for (ItemEntity item : w.level.getEntitiesOfClass(ItemEntity.class, box, ItemEntity::isAlive)) {
			Vec3 off = item.position().subtract(front);
			if (Math.abs(off.dot(w.way)) <= WAVE_DEPTH && Math.abs(off.dot(side)) <= WAVE_WIDTH) {
				// only ever moved, never copied; and only on over firm ground, so nothing is washed off a ledge, into lava or the void
				boolean on = ground(w.level, item.position().add(going.x, 0.0, going.z));
				item.setDeltaMovement(on ? going.x : 0.0, item.onGround() ? WAVE_HOP : item.getDeltaMovement().y, on ? going.z : 0.0);
				item.syncVelocity = true;
			}
		}
		if (age % 3 == 0) {
			w.level.sendParticles(ParticleTypes.SPLASH, front.x, front.y + 0.5, front.z, 20, side.x * WAVE_WIDTH * 0.5 + 0.2, 0.3, side.z * WAVE_WIDTH * 0.5 + 0.2, 0.1);
			douse(w.level, front, WAVE_WIDTH);
		}
		return true;
	}

	/** Whether there is firm ground (no lava) within {@link #WAVE_GROUND} under {@code at}, above the bottom of the world. */
	private static boolean ground(ServerLevel level, Vec3 at) {
		BlockPos pos = BlockPos.containing(at);
		for (int i = 0; i <= WAVE_GROUND; i++) {
			BlockPos p = pos.below(i);
			if (p.getY() < level.getMinY() || !Loaded.made(level, p) || level.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA)) {
				return false;
			}
			if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	// ---- whip and ward -------------------------------------------------------------------------------------------------------

	private static boolean whip(ServerLevel level, Player caster, float power) {
		LivingEntity target = Arcana.sighted(caster);
		if (target == null || caster.distanceTo(target) > WHIP_REACH || !ElementArts.foe(caster, target)) {
			return false;
		}
		Vec3 hand = caster.getEyePosition().add(0.0, -0.35, 0.0).add(caster.getLookAngle().scale(0.5));
		Vec3 at = target.getBoundingBox().getCenter();
		Fx.stroke(level, hand, at, 0.25F, COLOUR);
		Fx.beam(level, hand, at, 0.08F, COLOUR, 6);
		ElementArts.harm(level, caster, target, WHIP_DAMAGE * power);
		soak(level, caster, target);
		Vec3 pull = caster.position().subtract(target.position());
		double far = pull.length();
		if (far > 2.0) {
			Vec3 drag = pull.normalize().scale(Math.min(WHIP_DRAG * Math.sqrt(far / 4.0), 2.2));
			target.setDeltaMovement(drag.x, 0.3 + drag.y * 0.2, drag.z);
			target.syncVelocity = true;
		}
		level.sendParticles(ParticleTypes.SPLASH, at.x, at.y, at.z, 16, 0.3, 0.3, 0.3, 0.1);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.PLAYERS, 1.0F, 1.2F);
		return true;
	}

	private static boolean ward(ServerLevel level, Player caster, float power) {
		LivingEntity sighted = Arcana.sighted(caster);
		LivingEntity friend = sighted != null && caster.distanceTo(sighted) <= WARD_REACH && ElementArts.friend(caster, sighted) ? sighted : caster;
		WARDS.put(friend.getUUID(), level.getGameTime() + Math.round(WARD_TICKS * Math.max(0.5F, power)));
		Fx.orb(level, friend.getBoundingBox().getCenter(), friend.getBbHeight() * 0.75F, COLOUR, 30);
		level.playSound(null, friend.getX(), friend.getY(), friend.getZ(), SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.PLAYERS, 1.0F, 1.0F);
		if (caster instanceof ServerPlayer sp && friend != caster) {
			Avatar.landed(sp, level, friend, "water");
		}
		return true;
	}

	/** Whether {@code e} wears a bubble ward now. */
	public static boolean warded(LivingEntity e) {
		return WARDS.containsKey(e.getUUID());
	}

	// ---- torrent (spectacle) & healing water (FocusHeal, HealingCloud) -------------------------------------------------------

	private static boolean startTorrent(ServerLevel level, Player caster, float power) {
		float wetBonus = caster.isInWaterOrRain() ? 1.25F : 1.0F;
		Fx.spectacle("av-water-torrent", level, caster.position().add(0.0, 1.0, 0.0), "andrewfm01/actionlines_shockwave",
			1.8F, COLOUR, 20, Fx.RING, Vec3.ZERO, 3.2F);
		Fx.shardBurst(level, caster.getEyePosition(), 6, 2.0F, 0.85F, COLOUR, 10);
		return hold(level, caster, ElementArts.WATER_TORRENT, TORRENT_TICKS, power * wetBonus, caster.position(), SoundEvents.PLAYER_SPLASH_HIGH_SPEED);
	}

	/** Steerable curving ribbon of water guided by the caster's crosshair; bursts on impact. */
	private static void torrent(Held h, Player caster, long now) {
		ServerLevel level = h.level;
		Vec3 eye = caster.getEyePosition().add(0.0, -0.25, 0.0);
		Vec3 look = caster.getLookAngle();
		Vec3 right = new Vec3(-look.z, 0.0, look.x);
		if (right.lengthSqr() > 1.0E-4) {
			right = right.normalize();
		}
		Vec3 end = eye.add(look.scale(TORRENT_REACH));
		net.minecraft.world.phys.BlockHitResult wall = level.clip(new net.minecraft.world.level.ClipContext(eye, end,
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, caster));
		Vec3 tip = wall.getType() == net.minecraft.world.phys.HitResult.Type.MISS ? end : wall.getLocation();
		double dist = eye.distanceTo(tip);
		// Curving ribbon built from two joined water segments sweeping gently with a sinusoidal arc
		double sway = Math.sin(now * 0.35) * Math.min(1.4, dist * 0.14);
		Vec3 mid = eye.lerp(tip, 0.5).add(right.scale(sway)).add(0.0, Math.cos(now * 0.35) * 0.45, 0.0);
		if (now % 2 == 0) {
			Fx.beam(level, eye.add(look.scale(0.6)), mid, 0.28F, COLOUR, 3);
			Fx.beam(level, mid, tip, 0.32F, 0xCFE8FF, 3);
			Fx.shard(level, mid, tip, 0.8F, COLOUR, 5);
			level.sendParticles(Fx.mote(0xCFE8FF, 0.9F), tip.x, tip.y, tip.z, 6, 0.35, 0.35, 0.35, 0.08);
		}
		if (now % TORRENT_EVERY != 0) {
			return;
		}
		boolean hitAny = false;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, tip).inflate(TORRENT_WIDTH + 0.8),
			e -> e != caster && e.isAlive() && !e.isSpectator() && ElementArts.foe(caster, e))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double along = to.dot(look);
			if (along < 0.0 || along > dist + 1.0) {
				continue;
			}
			double perp = to.subtract(look.scale(along)).length();
			if (perp <= e.getBbWidth() * 0.5 + TORRENT_WIDTH) {
				e.damageCooldownTime = 0;
				ElementArts.harm(level, caster, e, TORRENT_DAMAGE * h.power);
				e.setDeltaMovement(e.getDeltaMovement().add(look.x * TORRENT_PUSH, 0.22, look.z * TORRENT_PUSH));
				e.syncVelocity = true;
				soak(level, caster, e);
				hitAny = true;
			}
		}
		if (hitAny || wall.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
			Fx.blast(level, tip, 1.8F, COLOUR);
			Fx.ring(level, tip.add(0.0, 0.1, 0.0), 2.4F, 0xCFE8FF);
			Fx.shardBurst(level, tip, 5, 2.2F, 0.75F, COLOUR, 8);
			douse(level, tip, 2.5);
		}
		if (now + TORRENT_EVERY >= h.until) {
			// Final impact spectacle burst at the end of the torrent
			Fx.wave(level, tip, look, 4.0, 3.2F, COLOUR, 12);
			Fx.blast(level, tip, 2.6F, COLOUR);
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(tip, tip).inflate(3.0), e -> ElementArts.foe(caster, e))) {
				ElementArts.harm(level, caster, e, TORRENT_BURST * h.power);
				soak(level, caster, e);
			}
			level.playSound(null, tip.x, tip.y, tip.z, SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 1.6F, 0.7F);
		}
	}

	/** Single-target glowing blue healing water wrap (targets ally in sight, or self when sneaking / no ally aimed). */
	private static boolean focusHeal(ServerLevel level, Player caster, float power) {
		LivingEntity sighted = caster.isShiftKeyDown() ? null : Arcana.sighted(caster);
		LivingEntity target = sighted != null && caster.distanceTo(sighted) <= FOCUS_HEAL_REACH && ElementArts.friend(caster, sighted)
			? sighted : caster;
		ElementArts.cleanse(target);
		ElementArts.heal(level, caster, target, FOCUS_HEAL_AMOUNT * power, "water");
		target.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 100, 1, false, true), caster);
		Vec3 center = target.getBoundingBox().getCenter();
		Fx.orb(level, center, target.getBbHeight() * 0.65F, HEAL_COLOUR, 18);
		Fx.ring(level, target.position().add(0.0, 0.1, 0.0), 1.8F, HEAL_COLOUR);
		level.sendParticles(Fx.mote(HEAL_COLOUR, 0.9F), center.x, center.y, center.z, 18, 0.4, 0.6, 0.4, 0.04);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 1.25F);
		level.playSound(null, center.x, center.y, center.z, SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.PLAYERS, 0.9F, 1.3F);
		return true;
	}

	/** Area healing water mist that continuously heals and cleanses allies while soaking foes. */
	private static void healingCloud(Held h, Player caster, long now) {
		ServerLevel level = h.level;
		Vec3 at = caster.position();
		if (now % 10 == 0) {
			Fx.pool(level, at, (float) HEAL_CLOUD_RADIUS, HEAL_COLOUR, 14);
			Fx.ring(level, at.add(0.0, 0.12, 0.0), (float) HEAL_CLOUD_RADIUS, HEAL_COLOUR);
		}
		if (now % 2 == 0) {
			level.sendParticles(Fx.mote(HEAL_COLOUR, 0.8F), at.x, at.y + 0.8, at.z, 6, HEAL_CLOUD_RADIUS * 0.45, 0.5, HEAL_CLOUD_RADIUS * 0.45, 0.02);
		}
		if (now % HEAL_CLOUD_EVERY != 0) {
			return;
		}
		AABB box = new AABB(at, at).inflate(HEAL_CLOUD_RADIUS, 2.5, HEAL_CLOUD_RADIUS);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, LivingEntity::isAlive)) {
			if (e.position().distanceToSqr(at) > HEAL_CLOUD_RADIUS * HEAL_CLOUD_RADIUS) {
				continue;
			}
			if (ElementArts.friend(caster, e)) {
				ElementArts.cleanse(e);
				ElementArts.heal(level, caster, e, HEAL_CLOUD_AMOUNT * h.power, "water");
			} else if (ElementArts.foe(caster, e)) {
				soak(level, caster, e);
			}
		}
		douse(level, at, HEAL_CLOUD_RADIUS);
	}

	// ---- the tick ------------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!HELD.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Held>> it = HELD.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Held> e = it.next();
				Held h = e.getValue();
				Player caster = h.level.getPlayerByUUID(e.getKey());
				long now = h.level.getGameTime();
				if (caster == null || !caster.isAlive() || caster.level() != h.level || now >= h.until) {
					it.remove();
					continue;
				}
				switch (h.spell) {
					case ElementArts.BUBBLE_SPRAY -> spray(h, caster, now);
					case ElementArts.PRESSURE_JET -> jet(h, caster, now);
					case ElementArts.RAIN_CLOUD -> cloud(h, caster, now);
					case ElementArts.WATER_TORRENT -> torrent(h, caster, now);
					case ElementArts.HEALING_CLOUD -> healingCloud(h, caster, now);
					default -> it.remove();
				}
			}
		}
		for (Iterator<Wave> it = WAVES.iterator(); it.hasNext();) {
			Wave w = it.next();
			Player caster = w.level.getPlayerByUUID(w.caster);
			if (caster == null || !rollWave(w, caster, w.level.getGameTime())) {
				it.remove();
			}
		}
		if (!WARDS.isEmpty() && server.getTickCount() % 5 == 0) {
			for (Iterator<Map.Entry<UUID, Long>> it = WARDS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Long> e = it.next();
				LivingEntity who = null;
				for (ServerLevel level : server.getAllLevels()) {
					if (level.getEntity(e.getKey()) instanceof LivingEntity l) {
						who = l;
						break;
					}
				}
				if (who == null || !who.isAlive() || who.level().getGameTime() >= e.getValue()) {
					it.remove();
					continue;
				}
				// breath under water while the bubble holds
				who.setAirSupply(who.getMaxAirSupply());
				if (server.getTickCount() % 20 == 0 && who.level() instanceof ServerLevel level) {
					Fx.orb(level, who.getBoundingBox().getCenter(), who.getBbHeight() * 0.75F, COLOUR, 22);
				}
			}
		}
	}
}
