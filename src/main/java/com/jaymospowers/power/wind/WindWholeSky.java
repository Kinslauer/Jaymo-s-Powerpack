package com.jaymospowers.power.wind;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.GodTier;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Training;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.gravity.GravityMeteorCrater;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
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
 * <b>The Whole Sky</b>, Wind Control's god-tier ultimate (Andy's pick, 2026-12-27, after God Wand's I am Atomic): for a Stormborn,
 * ascended, at the last rank ({@link GodTier}). They stand in the eye of the storm while every wind for a long way round comes in to
 * them ({@link #STILL} ticks); then all of it stops at once, for a breath; then the whole sky's lightning comes down as one column where
 * they opened it. {@link #DAMAGE} at the middle, twice the Meteor's, bosses the same as anyone, falling off to nothing at
 * {@link #RADIUS}.
 * <p>
 * The winds drag at foes as they come in, less than the Dying Star does: this one is for a caster already surrounded. The crater is the
 * Meteor's own digging, leaving ores and chests, only where mobs may grief and never by a settlement.
 *
 * <p>Cost: one record a caster, synced once; foes looked for every fourth tick while it gathers and once as it strikes. No lightning
 * entity is made, so nothing is set alight or turned into anything. The look is drawn by each client alone
 * ({@code WindWholeSkyRenderer}). The code is our own.
 */
public final class WindWholeSky {
	// ---- tuning ----
	/** Ticks: the winds stop, the sky comes down, and the last of its light is gone. */
	public static final int STILL = 90, STRIKE = STILL + 16, END = STRIKE + 60;
	/** Its reach, and how wide either side the column of light is. */
	public static final double RADIUS = 52.0, COLUMN = 24.0;
	static final float DAMAGE = 120.0F;
	static final double DRAG = 0.22, THROW = 2.4, CRATER = 24.0;
	/** Forks along the ground to this many of those it hits. */
	static final int FORKS = 16;
	static final int FILM_TICKS = 60;
	public static final int BLUE = 0x7FB8FF, WHITE = 0xF4FAFF;

	/** One called: since when, where, and the seed clients lay the winds out by. */
	public record Sky(long start, Vec3 at, int seed) {
		static final StreamCodec<ByteBuf, Sky> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Sky::start,
			Vec3.STREAM_CODEC, Sky::at,
			ByteBufCodecs.INT, Sky::seed,
			Sky::new);
	}

	public static final AttachmentType<Sky> SKY = AttachmentRegistry.create(JaymosPowers.id("wind_whole_sky"),
		builder -> builder.syncWith(Sky.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private static final String STORMBORN = "jaymoskingdoms_heritage_stormborn";

	static final GodTier.Move MOVE = GodTier.register(new GodTier.Move("whole_sky", "power.jaymospowers.wind.whole_sky.name",
		player -> player.entityTags().contains(STORMBORN) && Fate.isAscended(player) && Mastery.rank(player) >= Training.RANKS,
		WindWholeSky::busy, BLUE, 0.0, 8.0, WindWholeSky::open));

	private WindWholeSky() {
	}

	public static boolean busy(Player player) {
		return player.hasAttached(SKY);
	}

	/** Sneak + C held, this; {@code tap}: what C does otherwise, still done by a tap. While it runs C does nothing. */
	static boolean key(ServerPlayer player, boolean down, Runnable tap) {
		return busy(player) || GodTier.key(player, down, MOVE, tap);
	}

	private static void open(ServerPlayer player, Vec3 at, boolean first) {
		ServerLevel level = player.level();
		player.setAttached(SKY, new Sky(level.getGameTime(), at, player.getRandom().nextInt()));
		if (first) {
			UltimateFilm.play(player, UltimateFilm.SKYWARD, FILM_TICKS, RADIUS);
		}
		MagicFx.sigil(level, at.add(0.0, 0.05, 0.0), 7.0F, BLUE, STRIKE);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 6.0F, 0.4F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 6.0F, 0.5F);
	}

	/** Every tick for the caster. */
	static void tick(ServerPlayer player) {
		GodTier.tick(player, MOVE);
		Sky sky = player.getAttached(SKY);
		if (sky == null) {
			return;
		}
		ServerLevel level = player.level();
		int t = (int)(level.getGameTime() - sky.start());
		if (t < 0 || t >= END || !player.isAlive() || player.position().distanceToSqr(sky.at()) > 200.0 * 200.0) {
			lost(player);
			return;
		}
		// the ground goes from under them as it strikes: they come down softly
		player.resetFallDistance();
		Vec3 at = sky.at();
		if (t < STILL) {
			float grown = t / (float)STILL;
			if (t % 4 == 0) {
				drag(player, level, at, grown);
			}
			if (t % 18 == 9) {
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_WHIRL, SoundSource.PLAYERS, 4.0F, 0.5F + 0.6F * grown);
				Shakes.around(level, at, RADIUS, 0.5F + 1.5F * grown);
			}
		} else if (t == STILL) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 4.0F, 0.6F);
		} else if (t == STRIKE) {
			strike(player, level, at);
		}
	}

	private static List<LivingEntity> foes(ServerPlayer player, ServerLevel level, Vec3 at) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(RADIUS),
			e -> e.getBoundingBox().getCenter().distanceToSqr(at) <= RADIUS * RADIUS && !GodTier.spared(player, e));
	}

	private static void drag(ServerPlayer player, ServerLevel level, Vec3 at, float grown) {
		for (LivingEntity foe : foes(player, level, at)) {
			Vec3 in = at.subtract(foe.position()).multiply(1.0, 0.0, 1.0);
			double give = 1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
			if (in.lengthSqr() < 16.0 || give <= 0.0) {
				continue;
			}
			in = in.normalize();
			// in, and round
			foe.push((in.x - in.z * 0.6) * DRAG * grown * give, 0.02, (in.z + in.x * 0.6) * DRAG * grown * give);
			foe.syncVelocity = true;
		}
	}

	private static void strike(ServerPlayer player, ServerLevel level, Vec3 at) {
		Map<UUID, Float> taken = new HashMap<>();
		int forks = 0;
		for (LivingEntity foe : foes(player, level, at)) {
			Vec3 middle = foe.getBoundingBox().getCenter(), away = middle.subtract(at);
			double distance = away.length();
			if (forks < FORKS && distance > 6.0) {
				forks++;
				MagicFx.bolt(level, at.add(0.0, 1.5, 0.0), middle, 0.35F, BLUE, 12);
			}
			GodTier.harm(player, level, foe, damage(distance), GodTier.PLAYER_MOST, taken, null);
			double give = (1.0 - distance / RADIUS) * (1.0 - foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
			Vec3 out = away.multiply(1.0, 0.0, 1.0).lengthSqr() < 0.01 ? Vec3.ZERO : away.multiply(1.0, 0.0, 1.0).normalize();
			foe.push(out.x * THROW * give, 0.9 * give, out.z * THROW * give);
			foe.syncVelocity = true;
		}
		GravityMeteorCrater.dig(level, player, at, CRATER, 0, true);
		MagicFx.ring(level, at.add(0.0, 1.0, 0.0), null, (float)RADIUS, BLUE, 20);
		Shakes.around(level, at, 192.0, 10.0F, Shakes.MAX_TICKS, null);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 12.0F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.PLAYERS, 12.0F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 10.0F, 0.4F);
	}

	/** What it does {@code distance} blocks from where it comes down: the same all through the heart of the column, then falling off. */
	static float damage(double distance) {
		float share = (float)Math.clamp(1.0 - (distance - 4.0) / (RADIUS - 4.0), 0.0, 1.0);
		return DAMAGE * share * share;
	}

	/** Over, downed, gone, or the power went away. */
	static void lost(ServerPlayer player) {
		GodTier.forget(player);
		player.removeAttached(SKY);
	}
}
