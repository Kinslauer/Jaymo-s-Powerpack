package com.jaymospowers.power.gravity;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Lens;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The <b>Dying Star</b>, Gravity's god-tier ultimate (Andy's pick, 2026-12-27, after God Wand's Supernova): for one both ascended and
 * corrupted, at the last rank ({@link GodTier}). The two powers they hold by then, the black hole and the falling star, in one move.
 * <ol>
 * <li>A black hole opens over the ground aimed at and grows for seven seconds ({@link #BURST}), dragging in every foe within
 * {@link #PULL_FAR} blocks, the reach growing with it, and grinding those it has.</li>
 * <li>It falls in on itself, there is a breath of quiet ({@link #QUIET}), and it bursts: {@link #DAMAGE} at the middle, twice the
 * Meteor's, falling off to nothing at {@link #RADIUS}, everything thrown outward, and a crater that stays.</li>
 * </ol>
 * Nothing hurts the caster meanwhile, and nothing pulls at them. The crater is the Meteor's own digging
 * ({@link GravityMeteorCrater}), leaving ores and chests, only where mobs may grief and never by a settlement.
 *
 * <p>How a pulled foe's speed is worked out ({@link #pulled}) is ported from God Wand 1.11.2's {@code SupernovaManager} (MIT, Copyright
 * (c) 2026 HyIsNoob, {@code licenses/god-wand/LICENSE}); the look, the sounds and the name are our own.
 *
 * <p>Cost: one record a caster, synced once; foes looked for every other tick while it pulls; the torn ground flying in is drawn by
 * each client alone ({@code GravityDyingStarRenderer}).
 */
public final class GravityDyingStar {
	// ---- tuning ----
	/** Ticks: the hole pulls until it bursts, the breath of quiet before that, and the light's fading after. */
	public static final int BURST = 140, QUIET = 10, END = 190;
	/** How far off it is aimed, how high over the ground it hangs, and the least it does under a roof. */
	static final double RANGE = 64.0, HEIGHT = 16.0, LEAST_HEIGHT = 4.0;
	/** Its pull reaches this far at first and at the last. */
	static final double PULL_NEAR = 10.0, PULL_FAR = 40.0;
	/** Within this of the middle it grinds, this often and this hard. */
	static final double GRIND_WITHIN = 5.0;
	static final int GRIND_EVERY = 10;
	static final float GRIND = 4.0F;
	/** The burst: its reach (120 blocks across), what it does at the middle, and how hard it throws. */
	public static final double RADIUS = 60.0;
	static final float DAMAGE = 120.0F;
	static final double THROW = 3.0;
	/** The crater's half-width and the fires left in it. */
	static final double CRATER = 30.0;
	static final int FIRES = 60;
	static final int FILM_TICKS = 60;
	private static final float LENS = 14.0F;
	/** Its light, and the edge of its dark. */
	public static final int FIRE = 0xFF9A3C, WHITE = 0xFFF1D6, DARK = 0x2A1040;

	/** One hanging: since when, its middle, the ground under it, and the seed every client lays the torn ground out by. */
	public record Star(long start, Vec3 at, float ground, int seed) {
		static final StreamCodec<ByteBuf, Star> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Star::start,
			Vec3.STREAM_CODEC, Star::at,
			ByteBufCodecs.FLOAT, Star::ground,
			ByteBufCodecs.INT, Star::seed,
			Star::new);
	}

	public static final AttachmentType<Star> STAR = AttachmentRegistry.create(JaymosPowers.id("gravity_dying_star"),
		builder -> builder.syncWith(Star.STREAM_CODEC, AttachmentSyncPredicate.all()));

	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("dying_star", "power.jaymospowers.gravity.dying_star.name",
		player -> Fate.isAscended(player) && Fate.isCorrupted(player) && Mastery.rank(player) >= Training.RANKS,
		GravityDyingStar::busy, FIRE, RANGE, 12.0, GravityDyingStar::open));

	private static final Map<UUID, Map<UUID, Float>> TAKEN = new HashMap<>();

	private GravityDyingStar() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> TAKEN.clear());
	}

	/** Whether {@code player}'s star is out. */
	public static boolean busy(Player player) {
		return player.hasAttached(STAR);
	}

	/** Sneak + C: held, this; tapped, Nothing Stops Me as before. While the star is out C does nothing. */
	static boolean key(ServerPlayer player, boolean down) {
		return busy(player) || GodTier.key(player, down, MOVE, () -> GravityPicks.unstoppable(player));
	}

	private static void open(ServerPlayer player, Vec3 at, boolean first) {
		ServerLevel level = player.level();
		var roof = level.clip(new ClipContext(at.add(0.0, 0.5, 0.0), at.add(0.0, HEIGHT + 2.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double height = roof.getType() == HitResult.Type.MISS ? HEIGHT : Math.max(LEAST_HEIGHT, roof.getLocation().y - at.y - 2.0);
		Vec3 middle = at.add(0.0, height, 0.0);
		player.setAttached(STAR, new Star(level.getGameTime(), middle, (float)at.y, player.getRandom().nextInt()));
		TAKEN.put(player.getUUID(), new HashMap<>());
		Lens.open(level, middle, LENS, BURST - QUIET);
		if (first) {
			UltimateFilm.play(player, UltimateFilm.PUSH_IN, FILM_TICKS, middle, null, RADIUS);
		}
		level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 6.0F, 0.3F);
		level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.END_PORTAL_SPAWN, SoundSource.PLAYERS, 4.0F, 0.5F);
	}

	/** Every tick for the caster. */
	static void tick(ServerPlayer player) {
		GodTier.tick(player, MOVE);
		Star star = player.getAttached(STAR);
		if (star == null) {
			return;
		}
		ServerLevel level = player.level();
		int t = (int)(level.getGameTime() - star.start());
		Map<UUID, Float> taken = TAKEN.get(player.getUUID());
		if (taken == null || t < 0 || t >= END || !player.isAlive() || player.position().distanceToSqr(star.at()) > 200.0 * 200.0) {
			lost(player);
			return;
		}
		if (t < BURST) {
			pull(player, level, star.at(), taken, t);
		} else if (t == BURST) {
			burst(player, level, star, taken);
		}
	}

	private static void pull(ServerPlayer player, ServerLevel level, Vec3 at, Map<UUID, Float> taken, int t) {
		float grown = t / (float)BURST;
		if (t % 28 == 14) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_HEARTBEAT, SoundSource.PLAYERS, 6.0F, 0.5F + 0.3F * grown);
			Shakes.around(level, at, 64.0, 0.8F + 1.6F * grown);
		}
		if (t == BURST - QUIET) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 6.0F, 0.5F);
		}
		if (t % 2 != 0) {
			return;
		}
		double reach = PULL_NEAR + (PULL_FAR - PULL_NEAR) * grown;
		boolean grind = t % GRIND_EVERY == 0;
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach), e -> !GodTier.spared(player, e))) {
			Vec3 toward = at.subtract(foe.getBoundingBox().getCenter());
			double distance = toward.length();
			if (distance > reach) {
				continue;
			}
			double give = 1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
			if (give > 0.0) {
				foe.setDeltaMovement(foe.getDeltaMovement().lerp(pulled(foe.getDeltaMovement(), toward, grown), Math.min(1.0, give)));
				foe.resetFallDistance();
				foe.syncVelocity = true;
			}
			if (grind && distance <= GRIND_WITHIN) {
				GodTier.harm(player, level, foe, GRIND, GRIND, taken, null);
			}
		}
	}

	/**
	 * The speed a foe {@code toward} the middle is dragged to (God Wand's sum, MIT: see the class): quicker the nearer the burst is, eased into
	 * from what it had, never so fast that it shoots out the other side.
	 */
	static Vec3 pulled(Vec3 now, Vec3 toward, double grown) {
		double distance = toward.length();
		double speed = Math.min(distance * 0.18, 0.5 + grown * 1.6);
		Vec3 wanted = distance < 1.0E-6 ? Vec3.ZERO : toward.scale(speed / distance);
		Vec3 result = now.lerp(wanted, 0.3 + grown * 0.2);
		double most = Math.min(2.4, distance * 0.65);
		return result.lengthSqr() > most * most ? result.normalize().scale(most) : result;
	}

	private static void burst(ServerPlayer player, ServerLevel level, Star star, Map<UUID, Float> taken) {
		Vec3 at = star.at();
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(RADIUS), e -> !GodTier.spared(player, e))) {
			Vec3 away = foe.getBoundingBox().getCenter().subtract(at);
			double distance = away.length();
			if (distance > RADIUS) {
				continue;
			}
			float damage = damage(distance);
			GodTier.harm(player, level, foe, damage, GodTier.PLAYER_MOST, taken, null);
			double give = (1.0 - distance / RADIUS) * (1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
			Vec3 out = distance < 0.1 ? new Vec3(0.0, 1.0, 0.0) : away.scale(1.0 / distance);
			foe.push(out.x * THROW * give, 0.6 * give + Math.max(0.0, out.y) * give, out.z * THROW * give);
			foe.syncVelocity = true;
		}
		Vec3 ground = new Vec3(at.x, star.ground(), at.z);
		GravityMeteorCrater.dig(level, player, ground, CRATER, FIRES, true);
		MagicFx.blast(level, at, 14.0F, WHITE, 20);
		MagicFx.ring(level, ground.add(0.0, 1.0, 0.0), null, (float)RADIUS, FIRE, 24);
		Shakes.around(level, at, 192.0, 10.0F, Shakes.MAX_TICKS, null);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 12.0F, 0.35F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 10.0F, 0.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 10.0F, 0.5F);
	}

	/** What the burst does {@code distance} blocks out: the Meteor's own falling off, from twice its height. */
	static float damage(double distance) {
		float share = (float)Math.max(0.0, 1.0 - distance / RADIUS);
		return DAMAGE * share * share + 2.0F * share;
	}

	/** It is over, or they are down, or the power went away. */
	static void lost(ServerPlayer player) {
		GodTier.forget(player);
		Star star = player.getAttached(STAR);
		if (star != null) {
			Lens.close(player.level(), star.at());
			player.removeAttached(STAR);
		}
		TAKEN.remove(player.getUUID());
	}
}
