package com.jaymospowers.power.smoke;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.gravity.GravityMeteorCrater;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * <b>Cinderwing</b>, Smoke's god-tier ultimate (Andy's pick, 2026-12-27, after God Wand's Fuga): for a corrupted Emberborn at the last
 * rank ({@link GodTier}). A bow of flame looses one arrow that opens into a great bird of ash and smog.
 * <ol>
 * <li>It flies to where they aimed, up to {@link #RANGE} blocks, and burns whoever it passes through ({@link #BIRD_DAMAGE}).</li>
 * <li>Where it lands it calls a burning stone down after it: {@link #STONE_DAMAGE} at the middle, falling off to nothing
 * {@link #RADIUS} blocks out, and a crater that stays, with fires in it.</li>
 * <li>A pillar of fire stands there for three seconds, and the crater smokes for {@link #SMOKES} ticks after: real smoke, that hides and
 * drifts and that rain washes away, but plain, not the caster's poisonous smog, since it is still there long after the fight.</li>
 * </ol>
 * 120 in all to a foe in the middle, twice the Meteor.
 *
 * <p>Cost: one record a caster, synced once; foes looked for each tick the bird flies (a second and a half at most), once as the stone
 * lands and every tenth tick of the pillar; one puff of smoke a second from each of at most {@link #VENTS} craters. The rest is drawn by
 * each client alone ({@code SmokeCinderwingRenderer}). The code is our own.
 */
public final class SmokeCinderwing {
	// ---- tuning ----
	static final double RANGE = 96.0;
	/** How fast the bird flies (blocks a tick), and how far either side it burns. */
	public static final double SPEED = 3.2;
	static final double WINGS = 3.5;
	/** Ticks: the bow is drawn; the stone falls; the pillar stands; its last light. */
	public static final int DRAW = 8, FALL = 30, PILLAR = 60, FADE = 20;
	static final float BIRD_DAMAGE = 24.0F, STONE_DAMAGE = 80.0F, PILLAR_DAMAGE = 4.0F;
	static final int PILLAR_EVERY = 14;
	public static final double RADIUS = 30.0, PILLAR_RADIUS = 6.0;
	static final double CRATER = 16.0, THROW = 1.8;
	static final int FIRES = 30, BURN_SECONDS = 8;
	/** Three minutes of smoke. */
	static final int SMOKES = 3600, VENTS = 4;
	static final float SMOKE = 5.0F, SOOT = 0.8F;
	static final int FILM_TICKS = 50;
	public static final int EMBER = 0xFF7A2A, ASH = 0x3A3431;

	/** One loosed: since when, from where to where, and the seed clients draw its ash by. */
	public record Bird(long start, Vec3 from, Vec3 to, int seed) {
		static final StreamCodec<ByteBuf, Bird> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Bird::start,
			Vec3.STREAM_CODEC, Bird::from,
			Vec3.STREAM_CODEC, Bird::to,
			ByteBufCodecs.INT, Bird::seed,
			Bird::new);

		/** The tick it lands, and the tick the stone does. */
		public int lands() {
			return DRAW + Math.max(4, (int)Math.ceil(this.from.distanceTo(this.to) / SPEED));
		}

		public int struck() {
			return this.lands() + FALL;
		}

		public int over() {
			return this.struck() + PILLAR + FADE;
		}

		/** Where it is, {@code t} ticks on: a low arc, up off the bow and down onto its place. */
		public Vec3 where(float t) {
			double share = Math.clamp((t - DRAW) / (double)(this.lands() - DRAW), 0.0, 1.0);
			return this.from.lerp(this.to, share).add(0.0, Math.sin(share * Math.PI) * Math.min(9.0, this.from.distanceTo(this.to) * 0.12), 0.0);
		}
	}

	public static final AttachmentType<Bird> BIRD = AttachmentRegistry.create(JaymosPowers.id("smoke_cinderwing"),
		builder -> builder.syncWith(Bird.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private static final String EMBERBORN = "jaymoskingdoms_heritage_emberborn";

	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("cinderwing", "power.jaymospowers.smoke.cinderwing.name",
		player -> player.entityTags().contains(EMBERBORN) && Fate.isCorrupted(player) && Mastery.rank(player) >= Training.RANKS,
		SmokeCinderwing::busy, EMBER, RANGE, 8.0, SmokeCinderwing::loose));

	private static final class Live {
		final Map<UUID, Float> taken = new HashMap<>();
		final Set<UUID> burned = new HashSet<>();
	}

	/** A crater still smoking. */
	private record Vent(ServerLevel level, Vec3 at, long until) {
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();
	private static final List<Vent> SMOKING = new ArrayList<>();

	private SmokeCinderwing() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> smoke());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			LIVE.clear();
			SMOKING.clear();
		});
	}

	public static boolean busy(Player player) {
		return player.hasAttached(BIRD);
	}

	/**
	 * Sneak + C held, this; {@code tap}: what a tap of it did before. With both fates and a storm to feed overhead, a held Sneak + C is
	 * still the feeding ({@link SmokeAshStorm#canFeed}).
	 */
	static boolean key(ServerPlayer player, boolean down, Runnable tap) {
		if (busy(player)) {
			return true;
		}
		return !(down && SmokeAshStorm.both(player) && SmokeAshStorm.canFeed(player)) && GodTier.key(player, down, MOVE, tap);
	}

	private static void loose(ServerPlayer player, Vec3 at, boolean first) {
		ServerLevel level = player.level();
		Vec3 from = player.getEyePosition().add(player.getViewVector(1.0F).scale(1.2));
		Bird bird = new Bird(level.getGameTime(), from, at, player.getRandom().nextInt());
		player.setAttached(BIRD, bird);
		LIVE.put(player.getUUID(), new Live());
		if (first) {
			UltimateFilm.play(player, UltimateFilm.PROFILE, FILM_TICKS, at, null, 64.0);
		}
		level.playSound(null, from.x, from.y, from.z, SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.PLAYERS, 3.0F, 0.5F);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 3.0F, 0.5F);
	}

	/** Every tick for the caster. */
	static void tick(ServerPlayer player) {
		GodTier.tick(player, MOVE);
		Bird bird = player.getAttached(BIRD);
		if (bird == null) {
			return;
		}
		ServerLevel level = player.level();
		Live live = LIVE.get(player.getUUID());
		int t = (int)(level.getGameTime() - bird.start());
		if (live == null || t < 0 || t >= bird.over() || !player.isAlive()) {
			lost(player);
			return;
		}
		Vec3 to = bird.to();
		int lands = bird.lands(), struck = bird.struck();
		if (t == DRAW) {
			level.playSound(null, bird.from().x, bird.from().y, bird.from().z, SoundEvents.ENDER_DRAGON_FLAP, SoundSource.PLAYERS, 6.0F, 0.6F);
			level.playSound(null, bird.from().x, bird.from().y, bird.from().z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 4.0F, 0.4F);
		}
		if (t > DRAW && t <= lands) {
			fly(player, level, bird, live, t);
		}
		if (t == lands) {
			MagicFx.blast(level, to.add(0.0, 1.0, 0.0), 5.0F, EMBER, 12);
			MagicFx.beam(level, to, to.add(0.0, 60.0, 0.0), 0.5F, EMBER, 12);
			level.playSound(null, to.x, to.y, to.z, SoundEvents.TRIDENT_RIPTIDE_3.value(), SoundSource.PLAYERS, 8.0F, 0.5F);
		} else if (t == struck) {
			strike(player, level, to, live);
		} else if (t > struck && t < struck + PILLAR && (t - struck) % PILLAR_EVERY == 0) {
			for (LivingEntity foe : around(player, level, to, PILLAR_RADIUS + 1.0, 30.0)) {
				foe.igniteForSeconds(BURN_SECONDS);
				GodTier.harm(player, level, foe, PILLAR_DAMAGE, GodTier.PLAYER_MOST, live.taken, null);
			}
			level.playSound(null, to.x, to.y, to.z, SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 5.0F, 0.5F);
		}
	}

	private static void fly(ServerPlayer player, ServerLevel level, Bird bird, Live live, int t) {
		Vec3 a = bird.where(t - 1), b = bird.where(t);
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(a, b).inflate(WINGS), e -> !live.burned.contains(e.getUUID()) && !GodTier.spared(player, e))) {
			live.burned.add(foe.getUUID());
			foe.igniteForSeconds(BURN_SECONDS);
			GodTier.harm(player, level, foe, BIRD_DAMAGE, GodTier.PLAYER_MOST, live.taken, null);
		}
		level.sendParticles(ParticleTypes.LARGE_SMOKE, b.x, b.y, b.z, 6, 1.2, 0.4, 1.2, 0.02);
		level.sendParticles(ParticleTypes.ASH, b.x, b.y, b.z, 10, 2.0, 0.6, 2.0, 0.02);
	}

	private static List<LivingEntity> around(ServerPlayer player, ServerLevel level, Vec3 at, double out, double up) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at.x - out, at.y - 8.0, at.z - out, at.x + out, at.y + up, at.z + out), e -> {
			double dx = e.getX() - at.x, dz = e.getZ() - at.z;
			return dx * dx + dz * dz <= out * out && !GodTier.spared(player, e);
		});
	}

	private static void strike(ServerPlayer player, ServerLevel level, Vec3 at, Live live) {
		for (LivingEntity foe : around(player, level, at, RADIUS, RADIUS)) {
			Vec3 away = foe.position().subtract(at);
			double distance = away.length();
			float damage = damage(distance);
			if (damage <= 0.0F) {
				continue;
			}
			foe.igniteForSeconds(BURN_SECONDS);
			// one the bird missed takes its share from the stone
			GodTier.harm(player, level, foe, live.burned.contains(foe.getUUID()) || distance > PILLAR_RADIUS ? damage : damage + BIRD_DAMAGE, GodTier.PLAYER_MOST, live.taken, null);
			double give = (1.0 - distance / RADIUS) * (1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
			Vec3 flat = away.multiply(1.0, 0.0, 1.0), out = flat.lengthSqr() < 0.01 ? Vec3.ZERO : flat.normalize();
			foe.push(out.x * THROW * give, 0.7 * give, out.z * THROW * give);
			foe.syncVelocity = true;
		}
		GravityMeteorCrater.dig(level, player, at, CRATER, FIRES, true);
		if (SMOKING.size() >= VENTS) {
			SMOKING.removeFirst();
		}
		SMOKING.add(new Vent(level, at, level.getGameTime() + SMOKES));
		MagicFx.ring(level, at.add(0.0, 1.0, 0.0), null, (float)RADIUS, EMBER, 16);
		Shakes.around(level, at, 128.0, 8.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 10.0F, 0.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.DRAGON_FIREBALL_EXPLODE, SoundSource.PLAYERS, 8.0F, 0.5F);
	}

	/** What the stone does {@code distance} blocks out. */
	static float damage(double distance) {
		float share = (float)Math.clamp(1.0 - (distance - 3.0) / (RADIUS - 3.0), 0.0, 1.0);
		return STONE_DAMAGE * share * share;
	}

	/** The craters go on smoking, once a second each, thinner toward the end. */
	private static void smoke() {
		if (SMOKING.isEmpty()) {
			return;
		}
		SMOKING.removeIf(vent -> {
			long left = vent.until() - vent.level().getGameTime();
			if (left <= 0) {
				return true;
			}
			if (left % 20 == 0 && Loaded.made(vent.level(), BlockPos.containing(vent.at())) && vent.level().isPositionEntityTicking(BlockPos.containing(vent.at()))) {
				SmokeField.puffSooty(vent.level(), vent.at().add(0.0, 1.5, 0.0), SMOKE * Math.min(1.0F, 0.3F + left / (float)SMOKES), null, SOOT);
				vent.level().sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, true, vent.at().x, vent.at().y + 2.0, vent.at().z, 2, 2.0, 0.5, 2.0, 0.02);
			}
			return false;
		});
	}

	/** Over, downed, gone, or the power went away. The crater smokes on. */
	static void lost(ServerPlayer player) {
		GodTier.forget(player);
		LIVE.remove(player.getUUID());
		player.removeAttached(BIRD);
	}
}
