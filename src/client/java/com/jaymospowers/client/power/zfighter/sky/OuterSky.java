package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.outer.OuterKind;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The {@link OuterWorld}s as they hang in deep space, each in the colours of its kind and turning, and the suns of the galaxies that are all theirs. */
@Environment(EnvType.CLIENT)
final class OuterSky {
	/** How far a world turns in a tick (radians): once a day. */
	private static final double SPINS = Math.PI * 2.0 / 24000.0;
	private static final int NIGHT = 0x06070E;

	private OuterSky() {
	}

	/** The sun of {@code galaxy}, one of the {@link Galaxy#fresh} ones. */
	static void sun(VertexConsumer buffer, PoseStack.Pose pose, Galaxy galaxy, Vec3 camera, float time) {
		OtherSky.sun(buffer, pose, galaxy.centre(), galaxy.sunRadius(), galaxy.core(), camera, time);
	}

	/** Every one of them in the galaxy {@code camera} is in, solid, the nearer in front. */
	static void worlds(VertexConsumer buffer, PoseStack.Pose pose, Vec3 camera, float time) {
		Galaxy here = Galaxy.at(camera);
		List<OuterWorld> all = new ArrayList<>();
		for (OuterWorld world : OuterWorld.values()) {
			if (world.galaxy == here) {
				all.add(world);
			}
		}
		if (all.isEmpty()) {
			return;
		}
		all.sort(Comparator.comparingDouble(world -> depth(world.centre(), world.radius(), camera)));
		boolean first = here.fresh() || depth(all.getFirst().centre(), all.getFirst().radius(), camera) < ours(camera);
		for (int i = 0; i < all.size(); i++) {
			// (among our own: in front of all of them, if you're out by it, or behind)
			ball(buffer, pose, all.get(i), camera, here.fresh() ? HighSkyClient.FAR_NEAR + i * 0.9F : i == 0 && first ? HighSkyClient.FAR_NEAR - 1.0F : HighSkyClient.BODY_R + 0.3F + i * 0.12F, time);
		}
	}

	private static double depth(Vec3 centre, double radius, Vec3 camera) {
		return centre.distanceToSqr(camera) - radius * radius;
	}

	/** How far off the nearest of our own worlds is, as {@link #depth}. */
	private static double ours(Vec3 camera) {
		double nearest = Double.MAX_VALUE;
		for (int world = SpaceFlight.HOME; world <= ZFighterSpace.SOLMERE; world++) {
			Vec3 centre = world == ZFighterSpace.REEF ? null : SpaceFlight.centre(world);
			if (centre != null) {
				nearest = Math.min(nearest, depth(centre, SpaceFlight.size(world), camera));
			}
		}
		return nearest;
	}

	private static void ball(VertexConsumer buffer, PoseStack.Pose pose, OuterWorld world, Vec3 camera, float at, float time) {
		Vec3 centre = world.centre();
		HighSkyClient.Disc disc = HighSkyClient.disc(centre, world.radius(), camera, at);
		if (disc.to().length() <= world.radius()) {
			return;
		}
		Vec3 sun = FarShore.sun(centre).subtract(centre).normalize();
		double turn = time * SPINS + world.ordinal(), c = Math.cos(turn), s = Math.sin(turn);
		OtherSky.ball(buffer, pose, disc, world.radius(), (facing, look) -> {
			Vec3 own = new Vec3(facing.x * c - facing.z * s, facing.y, facing.x * s + facing.z * c);
			float lit = (float) Mth.clamp(facing.dot(sun) * 1.5 + 0.24, 0.07, 1.0);
			int face = face(world, own);
			// (fire shines by itself)
			return world.kind == OuterKind.VOLCANIC && face == world.kind.sea ? face : HighSkyClient.mix(NIGHT, face, lit);
		});
	}

	/** The colour of the part of it that faces {@code own} (its own way round). */
	static int face(OuterWorld world, Vec3 own) {
		OuterKind kind = world.kind;
		int[] of = world.colours();
		int low = of[0], high = of[1], sea = of[2];
		double off = world.ordinal() * 5.3;
		float land = HighSkyClient.cloudNoise(own.x * 2.4 + off, own.y * 2.4, own.z * 2.4 - off), rough = HighSkyClient.cloudNoise(own.x * 7.5 - off, own.y * 7.5 + off, own.z * 7.5),
			cloud = HighSkyClient.cloudNoise(own.x * 3.8 + off, own.y * 8.5, own.z * 3.8 - off);
		int rgb = switch (kind) {
			case MESA -> {
				// (banded round, as its cliffs are)
				float band = 0.5F + 0.5F * (float) Math.sin(own.y * 26.0 + land * 7.0);
				yield Math.abs(land - 0.5F) < 0.018F ? sea : HighSkyClient.mix(low, high, band * 0.8F + rough * 0.2F);
			}
			case GIANT -> {
				// (bands of wind, the edges of them curling, and one storm that never blows out)
				double turn = off * 0.37, sx = own.x * Math.cos(turn) + own.z * Math.sin(turn), sy = (own.y + 0.32) * 2.1, sz = -own.x * Math.sin(turn) + own.z * Math.cos(turn);
				double eye = sx > 0.0 ? Math.sqrt(sz * sz + sy * sy) : 9.0;
				if (eye < 0.34) {
					yield HighSkyClient.mix(sea, high, 0.5F + 0.5F * (float) Math.sin(eye * 60.0 + Math.atan2(sy, sz) * 2.0) * (float) (eye / 0.34));
				}
				float band = 0.5F + 0.5F * (float) Math.sin(own.y * 19.0 + off + (rough - 0.5F) * 2.2F + (cloud - 0.5F) * 3.0F);
				yield HighSkyClient.mix(HighSkyClient.mix(low, high, band), of[3], Math.max(0.0F, (float) Math.sin(own.y * 7.0 + off * 2.0)) * 0.45F);
			}
			case VOLCANIC -> Math.abs(land - 0.5F) < 0.02F + 0.015F * rough || rough > 0.8F ? sea : HighSkyClient.mix(low, high, rough);
			case SHARD -> Math.abs(rough - 0.5F) < 0.02F ? of[3] : HighSkyClient.mix(low, high, land * 0.6F + rough * 0.4F);
			case HONEY -> {
				// (cells, seen from far off)
				double u = Math.atan2(own.z, own.x) * 9.0, v = own.y * 13.0, row = Math.floor(v);
				double du = Math.abs(u + row * 0.5 - Math.floor(u + row * 0.5) - 0.5), dv = Math.abs(v - row - 0.5);
				yield Math.max(du, dv) > 0.42 ? sea : HighSkyClient.mix(low, high, rough);
			}
			case DESERT -> HighSkyClient.mix(low, high, 0.5F + 0.5F * (float) Math.sin(land * 22.0 + own.y * 5.0));
			case ICE, GLASS -> Math.abs((kind == OuterKind.GLASS ? land : rough) - 0.5F) < 0.03F ? sea : HighSkyClient.mix(high, low, land * 0.7F + rough * 0.3F);
			case MARSH -> rough < 0.5F ? sea : HighSkyClient.mix(low, high, land);
			case CORAL -> rough > 0.62F && land > 0.5F ? high : HighSkyClient.mix(sea, low, land);
			// (its folds)
			case LIVING -> Math.abs((land * 7.0F) % 1.0F - 0.5F) < 0.09F ? sea : HighSkyClient.mix(low, high, rough);
			case BLOSSOM, GROVE, SLIME -> land < 0.36F ? sea : HighSkyClient.mix(low, high, rough);
			default -> land < 0.45F ? HighSkyClient.mix(sea, 0x000000, 0.2F * rough) : HighSkyClient.mix(low, high, rough);
		};
		float over = switch (kind) {
			case GIANT, SHARD, HONEY -> 2.0F;
			case DESERT, MESA, GLASS -> 0.72F;
			case MARSH, JUNGLE -> 0.54F;
			default -> 0.62F;
		};
		return cloud > over ? HighSkyClient.mix(rgb, of[3], Math.min(0.75F, (cloud - over) * 5.0F)) : rgb;
	}
}
