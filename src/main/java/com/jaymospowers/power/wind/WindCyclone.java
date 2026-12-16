package com.jaymospowers.power.wind;

import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Soundscape;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Cyclone (hold X, the power skill key; a tap is still the Tempest Kick): you drop into a superhero landing and a
 * column of wind rises round you for as long as you hold. It's a "get off me", not a weapon: each creature it catches
 * is swept into orbit round you, spiralling up and out for {@link #ORBIT_TICKS} ticks while the wind nicks at it
 * ({@link #DAMAGE} every {@link #DAMAGE_INTERVAL} ticks, {@link #DAMAGE_ASCENDED} ascended or corrupted; corrupted, as
 * shock), then hurled away ({@link #FLING}). A thrown creature can't be caught again for {@link #RECATCH_TICKS}. The vortex steals your breath too: {@link #SELF_DAMAGE} suffocation every
 * {@link #SELF_INTERVAL} ticks ({@link #SELF_INTERVAL_ASCENDED}), which is what limits how long you can hold it.
 * Available from the first unlocked ability; its radius and height grow with mastery. It draws up what's round it
 * (fire, water, snow, sand, a thunderstorm) and carries it: see {@link WindCycloneElement}.
 */
public final class WindCyclone {
	/** The cyclone's roar: a whirl at uneven beats with gusts over it, deeper and louder as it grows. */
	static final Soundscape.Layer ROAR = Soundscape.Layer.of(1.1F, 1.3F, 0.45F, 0.7F, SoundEvents.BREEZE_WHIRL);
	static final Soundscape.Layer ROAR_GUST = Soundscape.Layer.of(0.6F, 0.9F, 0.5F, 0.8F, SoundEvents.BREEZE_IDLE_AIR, SoundEvents.BREEZE_IDLE_GROUND)
		.chance(0.5F);

	/** How long X must be held before it's a Cyclone rather than a kick (ticks, ~0.4 s). The client decides it. */
	public static final int HOLD_TICKS = 8;
	/** The fewest unlocked abilities that give the Cyclone (a fresh awakening has only its starter). */
	public static final int MIN_MASTERY = 1;
	/** After you let go (ticks). */
	public static final int COOLDOWN = 60;
	/** Corrupted: how long the shock sets a creature alight (seconds). */
	static final int SHOCK_BURN_SECONDS = 2;
	/** The funnel at the least and the most mastery: radius and height (blocks). */
	static final double RADIUS_MIN = 3.0, RADIUS_MAX = 6.0;
	static final double HEIGHT_MIN = 6.0, HEIGHT_MAX = 12.0;
	/** The funnel's foot, as a share of its top's radius. */
	static final double FOOT_SHARE = 0.35;
	/** How long the funnel takes to rise to full size, while you drop into the stance (ticks). */
	public static final int FORM_TICKS = 8;
	/** Light damage to everything else in orbit (ascended or corrupted: more), and how often (ticks). */
	static final float DAMAGE = 1.5F, DAMAGE_ASCENDED = 2.5F;
	static final int DAMAGE_INTERVAL = 10;
	/** The vortex's toll on you (suffocation), and how often (ticks). */
	static final float SELF_DAMAGE = 1.0F;
	static final int SELF_INTERVAL = 40, SELF_INTERVAL_ASCENDED = 80;
	/** Hunger per tick while held (full sonic flight is about 0.105). */
	static final float EXHAUSTION_PER_TICK = 0.06F;
	/** How long a caught creature orbits before it's thrown (ticks, 2 s). */
	static final int ORBIT_TICKS = 40;
	/** The orbit: speed along the circle (blocks/tick), and its radius from start to throw (the end as a share of the funnel's). */
	static final double SPIN_SPEED = 0.45, ORBIT_START = 1.8, ORBIT_END_SHARE = 0.65;
	/** How high the orbit carries a creature above your feet by the throw (blocks; never above the funnel), and how fast it may climb. */
	static final double RISE_HEIGHT = 4.0, RISE_SPEED = 0.35;
	/** The throw: outward and up (blocks/tick), and how much of the spin it keeps, like a sling. */
	static final double FLING = 1.4, FLING_UP = 0.5, FLING_SPIN = 0.4;
	/** After a throw, how long before the same creature can be caught again (ticks). */
	static final int RECATCH_TICKS = 30;
	/** The funnel's particles: rings up its height, points on each ring per tick, and how fast it turns (radians/tick). */
	static final int RINGS = 6, RING_POINTS = 3;
	static final double TURN_RATE = 0.55;
	/** The roar layered over the client's loop (ticks between). */
	static final int ROAR_INTERVAL = 16;
	/** How often the funnel blows out the fire it sweeps (ticks). */
	static final int DOUSE_EVERY = 5;
	private static final ParticleOptions STORM_DUST = MagicFx.wisp(0xB070FF, 1.2F);
	private static final Identifier ROOT = JaymosPowers.id("wind_cyclone_root");

	/**
	 * A Cyclone under way: when it began (game time), which side kneels ({@code left}: the stance mirrored), and the
	 * {@link WindCycloneElement} it has drawn up.
	 */
	public record Stance(long start, boolean left, int element, float radius, float height) {
		public static final Codec<Stance> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("start").forGetter(Stance::start),
			Codec.BOOL.fieldOf("left").forGetter(Stance::left),
			Codec.INT.optionalFieldOf("element", 0).forGetter(Stance::element),
			Codec.FLOAT.optionalFieldOf("radius", (float)RADIUS_MIN).forGetter(Stance::radius),
			Codec.FLOAT.optionalFieldOf("height", (float)HEIGHT_MIN).forGetter(Stance::height)
		).apply(i, Stance::new));
		public static final StreamCodec<ByteBuf, Stance> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Stance::start,
			ByteBufCodecs.BOOL, Stance::left,
			ByteBufCodecs.VAR_INT, Stance::element,
			ByteBufCodecs.FLOAT, Stance::radius,
			ByteBufCodecs.FLOAT, Stance::height,
			Stance::new);

		/** How far the funnel has risen out of the landing (0-1) at this game time. */
		public float grown(float gameTime) {
			float grow = Mth.clamp((gameTime - this.start + 1.0F) / FORM_TICKS, 0.0F, 1.0F);
			return grow * grow * (3.0F - 2.0F * grow);
		}

		/** The funnel's radius {@code h} blocks up (full size), narrow at the foot and widening to the top. */
		public float radiusAt(float h) {
			return (float)Mth.lerp(Mth.clamp(h / this.height, 0.0F, 1.0F), this.radius * FOOT_SHARE, this.radius);
		}
	}

	/**
	 * The funnel's look, drawn by each client round the player (see the client's {@code WindCycloneFunnel}): wisps
	 * like a Jaymo's Kingdoms tornado's, but white.
	 */
	public static final net.minecraft.core.particles.SimpleParticleType FUNNEL_WISP = net.minecraft.core.Registry.register(
		net.minecraft.core.registries.BuiltInRegistries.PARTICLE_TYPE, JaymosPowers.id("cyclone_wisp"),
		net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(true));

	/** On a player holding a Cyclone: the stance. Synced to everyone, who see the landing pose and hear the roar. */
	public static final AttachmentType<Stance> CYCLONE = AttachmentRegistry.create(JaymosPowers.id("wind_cyclone"),
		builder -> builder.syncWith(Stance.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Client → server: X held long enough ({@code down}), or let go. */
	public record Hold(boolean down) implements CustomPacketPayload {
		public static final Type<Hold> TYPE = new Type<>(JaymosPowers.id("wind_cyclone"));
		public static final StreamCodec<ByteBuf, Hold> CODEC = ByteBufCodecs.BOOL.map(Hold::new, Hold::down);

		@Override
		public Type<Hold> type() {
			return TYPE;
		}
	}

	private static final class Active {
		final ResourceKey<Level> dimension;
		final long start;
		long nextHit;
		long nextSelf;
		/** Who's in orbit, and since when (game time). */
		final Map<UUID, Long> orbiting = new HashMap<>();
		/** Who was just thrown, and until when they can't be caught again. */
		final Map<UUID, Long> thrown = new HashMap<>();
		/** What the funnel has drawn up into itself. */
		WindCycloneElement element = WindCycloneElement.NONE;

		Active(ResourceKey<Level> dimension, long start, long nextHit, long nextSelf) {
			this.dimension = dimension;
			this.start = start;
			this.nextHit = nextHit;
			this.nextSelf = nextSelf;
		}
	}

	private static final Map<UUID, Active> ACTIVE = new HashMap<>();
	private static final Map<UUID, Long> READY_AT = new HashMap<>();

	private WindCyclone() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (payload, ctx) -> com.jaymospowers.combat.strings.AbilityLinks.waits(ctx.player(), payload.down(), () -> {
			if (payload.down()) {
				start(ctx.player());
			} else {
				stop(ctx.player());
			}
		}));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ACTIVE.remove(handler.player.getUUID());
			READY_AT.remove(handler.player.getUUID());
			unroot(handler.player);
			handler.player.removeAttached(CYCLONE);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	static void clear() {
		ACTIVE.clear();
		READY_AT.clear();
	}

	/** Holding a Cyclone now (either side: the client reads the synced stance). */
	public static boolean isActive(Player player) {
		return player.getAttached(CYCLONE) != null;
	}

	/** The funnel's top radius at this player's mastery (blocks). */
	public static double radius(Player player) {
		return Mth.lerp(masteryShare(player), AbilityPower.size(player, RADIUS_MIN), AbilityPower.size(player, RADIUS_MAX));
	}

	/** The funnel's height at this player's mastery (blocks). */
	public static double height(Player player) {
		return Mth.lerp(masteryShare(player), HEIGHT_MIN, HEIGHT_MAX);
	}

	/** Whether this player has grown into the Cyclone (both sides). */
	public static boolean isAvailable(Player player) {
		return Mastery.unlocked(player) >= MIN_MASTERY;
	}

	private static double masteryShare(Player player) {
		return Mth.clamp((Mastery.unlocked(player) - MIN_MASTERY) / (double)(Mastery.ALL - MIN_MASTERY), 0.0, 1.0);
	}

	private static void start(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (!Powers.has(player, WindPower.INSTANCE) || !player.isAlive() || player.isSpectator() || ACTIVE.containsKey(player.getUUID())) {
			return;
		}
		if (!isAvailable(player) || !player.onGround() || WindPower.INSTANCE.flewRecently(player, 0) || Carry.isCarried(player)
			|| Carry.isCarrying(player) || player.isPassenger() || now < READY_AT.getOrDefault(player.getUUID(), 0L)) {
			// the wind won't gather: a sigh, nothing more
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_IDLE_GROUND, SoundSource.PLAYERS, 0.25F, 0.6F);
			return;
		}
		boolean fast = Fate.isAscended(player) || Fate.isCorrupted(player);
		ACTIVE.put(player.getUUID(), new Active(level.dimension(), now, now + DAMAGE_INTERVAL, now + (fast ? SELF_INTERVAL_ASCENDED : SELF_INTERVAL)));
		player.setAttached(CYCLONE, new Stance(now, player.getRandom().nextBoolean(), 0, (float)radius(player), (float)height(player)));
		root(player);
		Mastery.used(player);
		WindFumble.onCast(player);
		WindStorm.onCast(player);
		WindModes.onCast(player);
		// the landing: a thump into the ground and a ring of dust kicked out
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_LAND, SoundSource.PLAYERS, 1.2F, 0.6F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 0.8F, 0.8F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, player.getX(), player.getY() + 0.1, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		com.jaymospowers.core.Shakes.heavy(player, player.position(), 10.0, 0.9F);
		for (int i = 0; i < 16; i++) {
			double a = i * Math.PI * 2.0 / 16.0;
			level.sendParticles(ParticleTypes.POOF, player.getX() + Math.cos(a) * 0.5, player.getY() + 0.1, player.getZ() + Math.sin(a) * 0.5,
				0, Math.cos(a) * 0.3, 0.02, Math.sin(a) * 0.3, 1.0);
		}
	}

	/** Let go (or forced to): the funnel bursts outward, flinging what it held, and the cooldown starts. */
	static void stop(ServerPlayer player) {
		Active active = ACTIVE.remove(player.getUUID());
		WindRide.stop(player);
		unroot(player);
		player.removeAttached(CYCLONE);
		if (active == null) {
			return;
		}
		ServerLevel level = player.level();
		READY_AT.put(player.getUUID(), level.getGameTime() + WindCold.cooldown(player, COOLDOWN));
		if (level.dimension() != active.dimension) {
			return;
		}
		double radius = radius(player);
		for (LivingEntity target : caught(player, level, radius, height(player))) {
			if (active.orbiting.containsKey(target.getUUID())) {
				fling(player, level, target, active.element == WindCycloneElement.GALE ? WindCycloneElement.GALE_FLING : 1.0);
			}
		}
		level.sendParticles(ParticleTypes.GUST_EMITTER_LARGE, player.getX(), player.getY() + 0.5, player.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST, SoundSource.PLAYERS, 1.2F, 0.7F);
		com.jaymospowers.core.Shakes.heavy(player, player.position(), 12.0, 1.1F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_DEATH, SoundSource.PLAYERS, 0.5F, 0.6F);
	}

	/** From the power's server tick (alive or not), while the player has Wind. */
	static void tick(ServerPlayer player) {
		Active active = ACTIVE.get(player.getUUID());
		if (active == null) {
			if (player.getAttached(CYCLONE) != null) {
				// (a stale stance, e.g. after a reload)
				unroot(player);
				player.removeAttached(CYCLONE);
			}
			return;
		}
		ServerLevel level = player.level();
		if (!player.isAlive() || player.isSpectator() || level.dimension() != active.dimension || Carry.isCarried(player)
			|| player.isPassenger() || WindPower.INSTANCE.flewRecently(player, 0)) {
			stop(player);
			return;
		}
		long now = level.getGameTime();
		long age = now - active.start;
		boolean corrupted = Fate.isCorrupted(player);
		boolean fast = Fate.isAscended(player) || corrupted;
		// the funnel rises out of the landing
		double grow = Mth.clamp((age + 1) / (double)FORM_TICKS, 0.0, 1.0);
		grow = grow * grow * (3.0 - 2.0 * grow);
		double radius = Math.max(1.0, radius(player) * grow);
		double height = Math.max(1.5, height(player) * grow);
		if (!player.isCreative()) {
			player.causeFoodExhaustion(EXHAUSTION_PER_TICK);
		}
		// (Awakening pick) Sneak's tap steps up into the funnel to ride it, and again steps down
		WindRide.tick(player);
		if (age % WindCycloneElement.SAMPLE_EVERY == 0) {
			// what it draws up from round about (before the douse below sweeps up the flames it would feed on)
			java.util.List<LivingEntity> held = new java.util.ArrayList<>();
			for (LivingEntity target : caught(player, level, radius, height)) {
				com.jaymospowers.core.trials.PowerTrials.count(player, "wind.cyclone", age % 20 == 0 ? 1 : 0);
				if (active.orbiting.containsKey(target.getUUID())) {
					held.add(target);
				}
			}
			WindCycloneElement element = WindCycloneElement.sample(player, level, radius, held, active.element);
			if (element != active.element) {
				element.announce(player, level, active.element, height);
				active.element = element;
				Stance stance = player.getAttached(CYCLONE);
				if (stance != null) {
					player.setAttached(CYCLONE, new Stance(stance.start(), stance.left(), element.ordinal(), stance.radius(), stance.height()));
				}
			}
		}
		WindCycloneElement element = active.element;
		boolean shocking = corrupted || element == WindCycloneElement.STORM;
		funnel(player, level, age, radius, height, shocking, element);
		element.funnelExtras(player, level, age, radius, height);
		if (age % DOUSE_EVERY == 0) {
			// the funnel blows out the fire it sweeps (a Stormbound one's shocks, or a fire tornado, still set what it
			// batters alight; the fire tornado has drawn the flames up into itself)
			WindDouse.douse(level, player.position().add(0.0, Math.min(height * 0.5, radius), 0.0), radius, player,
				!shocking && element != WindCycloneElement.FIRE);
		}
		if (Soundscape.due(player, "wind.cyclone", ROAR_INTERVAL * 2 / 3, ROAR_INTERVAL * 4 / 3)) {
			Soundscape.play(level, player.position(), SoundSource.PLAYERS, ROAR, ROAR_GUST);
		}

		boolean hit = now >= active.nextHit;
		if (hit) {
			active.nextHit = now + DAMAGE_INTERVAL;
		}
		active.thrown.values().removeIf(until -> now >= until);
		java.util.Set<UUID> inside = new java.util.HashSet<>();
		for (LivingEntity target : caught(player, level, radius, height)) {
			UUID id = target.getUUID();
			if (active.thrown.containsKey(id)) {
				continue;
			}
			inside.add(id);
			long since = active.orbiting.computeIfAbsent(id, k -> now);
			if (now - since >= ORBIT_TICKS) {
				// round and up, and off it goes
				fling(player, level, target, element == WindCycloneElement.GALE ? WindCycloneElement.GALE_FLING : 1.0);
				active.orbiting.remove(id);
				active.thrown.put(id, now + RECATCH_TICKS);
				continue;
			}
			orbit(player, target, (now - since) / (double)ORBIT_TICKS, radius, height);
			if (hit) {
				batter(player, level, target, shocking, (fast ? DAMAGE_ASCENDED : DAMAGE) + element.bonus(target));
				element.batter(player, level, target);
			}
		}
		// (anything that slipped out of the funnel starts over if it's caught again)
		active.orbiting.keySet().retainAll(inside);

		if (now >= active.nextSelf) {
			if (player.isCreative()) {
				active.nextSelf = now + (fast ? SELF_INTERVAL_ASCENDED : SELF_INTERVAL);
			} else if (suffocate(player, level)) {
				active.nextSelf = now + (fast ? SELF_INTERVAL_ASCENDED : SELF_INTERVAL);
			}
			// (blocked by a fresh hit's invulnerability: it lands next tick instead)
		}
	}

	/** Everything else alive inside the funnel (wider toward the top). */
	private static java.util.List<LivingEntity> caught(ServerPlayer player, ServerLevel level, double radius, double height) {
		// (riding it, the funnel's foot is still on the ground under you)
		double baseY = player.getY() - (WindRide.riding(player) ? WindRide.HEIGHT : 0.0);
		AABB box = new AABB(player.getX() - radius, baseY - 0.5, player.getZ() - radius, player.getX() + radius, baseY + height, player.getZ() + radius);
		return level.getEntitiesOfClass(LivingEntity.class, box, e -> {
			if (e == player || !e.isAlive() || e.isSpectator() || Carry.isCarried(e) || e == player.getVehicle()) {
				return false;
			}
			double up = Mth.clamp((e.getY() - baseY) / height, 0.0, 1.0);
			double reach = Mth.lerp(up, radius * FOOT_SHARE, radius) + e.getBbWidth() * 0.5;
			// (the foot is narrow, but anything within the full radius at ground level is still dragged in)
			reach = Math.max(reach, radius * 0.8);
			double dx = e.getX() - player.getX(), dz = e.getZ() - player.getZ();
			return dx * dx + dz * dz <= reach * reach;
		});
	}

	/**
	 * Round and round you, spiralling out from {@link #ORBIT_START} to most of the funnel's radius and climbing to
	 * {@link #RISE_HEIGHT} as {@code progress} runs 0 → 1. Knockback resistance holds a creature back in proportion.
	 */
	private static void orbit(ServerPlayer player, LivingEntity target, double progress, double radius, double height) {
		double resist = 1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
		if (resist <= 0.0) {
			return;
		}
		Vec3 out = new Vec3(target.getX() - player.getX(), 0.0, target.getZ() - player.getZ());
		double distance = out.length();
		out = distance < 1.0E-3 ? player.getLookAngle().horizontal().normalize() : out.scale(1.0 / distance);
		// counter-clockwise seen from above
		Vec3 tangent = new Vec3(-out.z, 0.0, out.x);
		// held on the spiral: pulled in or pushed out toward this moment's ring
		double ring = Mth.lerp(progress, ORBIT_START, Math.max(ORBIT_START, radius * ORBIT_END_SHARE));
		Vec3 radial = out.scale(Mth.clamp((ring - distance) * 0.3, -0.3, 0.3));
		double top = Math.min(RISE_HEIGHT, height - target.getBbHeight());
		double want = player.getY() + 0.3 + Math.max(0.0, top - 0.3) * progress;
		double lift = Mth.clamp((want - target.getY()) * 0.4, -0.15, RISE_SPEED);
		Vec3 v = target.getDeltaMovement();
		Vec3 swirl = tangent.scale(SPIN_SPEED).add(radial);
		target.setDeltaMovement(Mth.lerp(resist, v.x, swirl.x), Mth.lerp(resist, v.y, lift), Mth.lerp(resist, v.z, swirl.z));
		target.syncVelocity = true;
		target.fallDistance = 0.0;
	}

	/** Thrown clear: outward, up, and a little along the spin, with a gust where it leaves. */
	private static void fling(ServerPlayer player, ServerLevel level, LivingEntity target, double strength) {
		double resist = (1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * strength;
		if (resist <= 0.0) {
			return;
		}
		Vec3 away = new Vec3(target.getX() - player.getX(), 0.0, target.getZ() - player.getZ());
		away = away.lengthSqr() < 1.0E-4 ? player.getLookAngle().horizontal().normalize() : away.normalize();
		Vec3 tangent = new Vec3(-away.z, 0.0, away.x);
		Vec3 throwDir = away.add(tangent.scale(FLING_SPIN)).normalize();
		target.setDeltaMovement(throwDir.x * FLING * resist, FLING_UP * resist, throwDir.z * FLING * resist);
		target.syncVelocity = true;
		target.fallDistance = 0.0;
		double y = target.getY() + target.getBbHeight() * 0.5;
		level.sendParticles(ParticleTypes.GUST, target.getX(), y, target.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, target.getX(), y, target.getZ(), SoundEvents.WIND_CHARGE_BURST, SoundSource.PLAYERS, 0.6F, 1.1F);
	}

	private static void batter(ServerPlayer player, ServerLevel level, LivingEntity target, boolean corrupted, float damage) {
		double y = target.getY() + target.getBbHeight() * 0.5;
		if (corrupted) {
			DamageSource shock = player.damageSources().source(DamageTypes.LIGHTNING_BOLT, player);
			target.hurtServer(level, shock, damage);
			com.jaymospowers.core.Flames.touch(level, target, SHOCK_BURN_SECONDS, player);
			level.sendParticles(MagicFx.CRACKLE, target.getX(), y, target.getZ(), 12, target.getBbWidth() * 0.6, target.getBbHeight() * 0.4,
				target.getBbWidth() * 0.6, 0.3);
			level.playSound(null, target.getX(), y, target.getZ(), SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 0.4F, 1.6F);
		} else {
			target.hurtServer(level, player.damageSources().windCharge(player, player), damage);
			level.sendParticles(ParticleTypes.SMALL_GUST, target.getX(), y, target.getZ(), 1, 0.1, 0.1, 0.1, 0.0);
		}
	}

	/**
	 * The vortex steals your breath: suffocation, which ignores armour. Resistance (the Gale Barrier's, or any other) is
	 * made up for, so Wind's own protections never shield you from your own storm. False if the hit didn't land.
	 */
	private static boolean suffocate(ServerPlayer player, ServerLevel level) {
		float amount = SELF_DAMAGE;
		MobEffectInstance resistance = player.getEffect(MobEffects.RESISTANCE);
		if (resistance != null) {
			// vanilla takes a fifth off per level
			float kept = 1.0F - 0.2F * (resistance.getAmplifier() + 1);
			if (kept > 0.0F) {
				amount /= kept;
			}
		}
		boolean landed = player.hurtServer(level, player.damageSources().inWall(), amount);
		if (landed) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_HURT_DROWN, SoundSource.PLAYERS, 0.7F, 0.8F);
		}
		return landed;
	}

	/**
	 * The column's extras: the white funnel itself is drawn by each client (see {@link #FUNNEL_WISP}); here, what it
	 * has drawn up turning in rings round you, wider toward the top, with gusts and (corrupted) sparks.
	 */
	private static void funnel(ServerPlayer player, ServerLevel level, long age, double radius, double height, boolean corrupted,
		WindCycloneElement element) {
		ParticleOptions carried = element.particle(level);
		double x0 = player.getX(), y0 = player.getY(), z0 = player.getZ();
		for (int ring = 0; ring < RINGS; ring++) {
			double up = (ring + 0.5) / RINGS;
			double r = Mth.lerp(up, radius * FOOT_SHARE, radius);
			// each ring a little ahead of the one below, so the column twists
			double turn = age * TURN_RATE + ring * 0.7;
			for (int i = 0; i < RING_POINTS; i++) {
				double a = turn + i * Math.PI * 2.0 / RING_POINTS;
				double x = x0 + Math.cos(a) * r, z = z0 + Math.sin(a) * r;
				double y = y0 + up * height + (player.getRandom().nextDouble() - 0.5) * height / RINGS;
				// count 0: (dx, dy, dz) is the velocity, along the circle and rising
				double speed = 0.25 + 0.25 * up;
				// (one point a ring is what it has drawn up)
				ParticleOptions particle = carried != null && i == 0 ? carried : corrupted && i == 0 ? STORM_DUST : null;
				if (particle == null) {
					continue;
				}
				level.sendParticles(particle, x, y, z, 0, -Math.sin(a) * speed, 0.06, Math.cos(a) * speed, 1.0);
			}
		}
		// dust and leaves dragged round at the foot
		double a = age * TURN_RATE * 1.3;
		level.sendParticles(ParticleTypes.POOF, x0 + Math.cos(a) * radius * 0.5, y0 + 0.1, z0 + Math.sin(a) * radius * 0.5,
			0, -Math.sin(a) * 0.3, 0.05, Math.cos(a) * 0.3, 1.0);
		if (age % 4 == 0) {
			double h = player.getRandom().nextDouble() * height;
			double b = player.getRandom().nextDouble() * Math.PI * 2.0;
			double r = Mth.lerp(h / height, radius * FOOT_SHARE, radius);
			level.sendParticles(ParticleTypes.SMALL_GUST, x0 + Math.cos(b) * r, y0 + h, z0 + Math.sin(b) * r, 1, 0.0, 0.0, 0.0, 0.0);
		}
		if (corrupted) {
			// static crawling up the column
			for (int i = 0; i < 3; i++) {
				double h = player.getRandom().nextDouble() * height;
				double b = player.getRandom().nextDouble() * Math.PI * 2.0;
				double r = Mth.lerp(h / height, radius * FOOT_SHARE, radius);
				level.sendParticles(MagicFx.CRACKLE, x0 + Math.cos(b) * r, y0 + h, z0 + Math.sin(b) * r, 2, 0.2, 0.2, 0.2, 0.2);
			}
			if (age % 23 == 0) {
				level.playSound(null, x0, y0 + height * 0.5, z0, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.WEATHER, 0.5F, 1.6F);
			}
		}
	}

	/** Rooted in the stance: no walking, no jumping (attribute changes reach the client, which moves the player). */
	private static void root(ServerPlayer player) {
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.addOrUpdateTransientModifier(new AttributeModifier(ROOT, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		AttributeInstance jump = player.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump != null) {
			jump.addOrUpdateTransientModifier(new AttributeModifier(ROOT, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	private static void unroot(ServerPlayer player) {
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(ROOT);
		}
		AttributeInstance jump = player.getAttribute(Attributes.JUMP_STRENGTH);
		if (jump != null) {
			jump.removeModifier(ROOT);
		}
	}
}
