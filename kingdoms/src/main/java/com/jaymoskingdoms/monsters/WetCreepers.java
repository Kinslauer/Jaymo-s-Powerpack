package com.jaymoskingdoms.monsters;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Wet creepers fizzle (Andy's blast effects picks, c-wet; our own take on Creeper's Dislikes' idea, which is All Rights
 * Reserved, so none of its code). A creeper out in the rain, in water, or splashed with a bottle of water (or soaked through
 * by Jaymo's Powers) is soaked for a while after: it looks darker and drenched ({@code client.mixin.WetCreeperTintMixin}),
 * its fuse sputters and steams as it swells, and when it goes off it's a damp, weak blast ({@link #BLAST_SHARE} of its
 * reach) with a hiss and a puff of steam. A soaked creeper struck by lightning only sizzles: lightning charges a dry one.
 * <p>Wet-down lasts {@link #DRY_TICKS} after it last got wet. Kept on the creeper (saved), and sent to everyone near so they
 * see it soaked.
 */
public final class WetCreepers {
	/** How long a creeper stays soaked once it's out of the wet (ticks: half a minute). */
	static final long DRY_TICKS = 20L * 30L;
	/** It's told again only when its soaking would last this much longer than last told (ticks), not every tick in the rain. */
	static final long RESEND = 40L;
	/** A soaked creeper's blast reaches this share as far. */
	public static final float BLAST_SHARE = 0.5F;

	/** Until when (game time) a creeper is soaked. Saved, and sent to all who can see it. */
	public static final AttachmentType<Long> SOAKED = AttachmentRegistry.create(JaymosKingdoms.id("soaked_until"),
		builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	private WetCreepers() {
	}

	/** Loads the attachment type (called once at start). */
	public static void register() {
	}

	/** Whether {@code creeper} is soaked just now (both sides). */
	public static boolean soaked(Creeper creeper) {
		Long until = creeper.getAttached(SOAKED);
		return until != null && until > creeper.level().getGameTime();
	}

	/** {@code creeper} is wet now (rain, water, a splash): soaked for {@link #DRY_TICKS} more. */
	public static void soak(Creeper creeper) {
		long until = creeper.level().getGameTime() + DRY_TICKS;
		Long was = creeper.getAttached(SOAKED);
		if (was == null || until - was >= RESEND) {
			creeper.setAttached(SOAKED, until);
		}
	}

	/** Each tick of a creeper (server): in the wet, it soaks; soaked and swelling, its fuse sputters. */
	public static void tick(Creeper creeper) {
		if (!(creeper.level() instanceof ServerLevel level)) {
			return;
		}
		if (creeper.isInWaterOrRain() || PowersCompat.soaked(creeper)) {
			soak(creeper);
		}
		if (creeper.getSwellDir() > 0 && soaked(creeper) && creeper.tickCount % 4 == 0) {
			// a damp fuse: it sputters and steams
			level.sendParticles(ParticleTypes.SMOKE, creeper.getX(), creeper.getY() + 1.4, creeper.getZ(), 2, 0.15, 0.1, 0.15, 0.01);
			if (creeper.tickCount % 12 == 0) {
				level.playSound(null, creeper.getX(), creeper.getY(), creeper.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE,
					0.35F, 1.6F + creeper.getRandom().nextFloat() * 0.3F);
			}
		}
	}

	/** The reach a creeper's blast of {@code radius} has: less if it's soaked, and then it hisses and steams as it goes. */
	public static float blast(Creeper creeper, float radius) {
		if (!soaked(creeper) || !(creeper.level() instanceof ServerLevel level)) {
			return radius;
		}
		level.playSound(null, creeper.getX(), creeper.getY(), creeper.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.2F, 0.7F);
		level.sendParticles(ParticleTypes.CLOUD, creeper.getX(), creeper.getY() + 0.8, creeper.getZ(), 14, 0.5, 0.4, 0.5, 0.03);
		return radius * BLAST_SHARE;
	}

	/** A bottle of water burst at {@code at}: the creepers it splashes are soaked. */
	public static void splashed(ServerLevel level, Vec3 at, double range) {
		for (Creeper creeper : level.getEntitiesOfClass(Creeper.class, new AABB(at, at).inflate(range),
			c -> c.isAlive() && c.distanceToSqr(at) <= range * range)) {
			soak(creeper);
		}
	}

	/** A bolt struck a soaked creeper: no charge, only a sizzle and steam. */
	public static void sizzle(Creeper creeper) {
		if (creeper.level() instanceof ServerLevel level) {
			level.playSound(null, creeper.getX(), creeper.getY(), creeper.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.0F, 1.2F);
			level.sendParticles(ParticleTypes.CLOUD, creeper.getX(), creeper.getY() + 1.0, creeper.getZ(), 10, 0.3, 0.5, 0.3, 0.02);
		}
	}
}
