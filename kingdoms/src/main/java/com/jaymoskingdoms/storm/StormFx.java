package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.Fx;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * The storm's looks on the server, drawn through our typed effects ({@link Fx}, Powers' MagicFx) instead of Stormcaller's
 * own packets and client: an arc is a bolt, a flash a blast, a strike from the sky a bolt and the scorch it leaves, the
 * Nova's ring a ring. The building blocks and their sizes are Stormcaller's StormcallerFx (MIT, Drehverschluss).
 */
public final class StormFx {
	/** A pale flash, nearly white with a touch of the storm's yellow. */
	static final int FLASH = 0xFFFDE0;
	/** What a strike's scorch cools to: char. */
	static final int CHAR = 0x2A2622;
	/** How long an arc flickers, and a strike's (ticks). */
	static final int ARC_TICKS = 6, STRIKE_TICKS = 8, SCORCH_TICKS = 120;
	/** A normal arc's width (blocks). */
	static final float ARC_WIDTH = 0.35F;

	private StormFx() {
	}

	/** A jagged arc from {@code from} to {@code to}; {@code scale} 1 is a normal arc, more is thicker. */
	public static void arc(ServerLevel level, Vec3 from, Vec3 to, float scale) {
		Fx.bolt(level, from, to, ARC_WIDTH * scale, StormSpells.COLOR, ARC_TICKS);
	}

	/** A short bright flash {@code size} blocks across (0.5 small, 1 normal, 2 big). */
	public static void flash(ServerLevel level, Vec3 at, float size) {
		Fx.blast(level, at, size, FLASH);
	}

	/** A flash and {@code arcs} short arcs jumping off it in every direction, longer with {@code size}. */
	public static void impact(ServerLevel level, Vec3 at, float size, int arcs) {
		flash(level, at, size);
		RandomSource random = level.getRandom();
		for (int i = 0; i < Math.min(8, arcs); i++) {
			Vec3 dir = new Vec3(random.nextDouble() - 0.5, random.nextDouble() - 0.4, random.nextDouble() - 0.5);
			if (dir.lengthSqr() < 1.0E-4) {
				continue;
			}
			arc(level, at, at.add(dir.normalize().scale(size * (0.8 + random.nextDouble() * 0.8))), 0.6F);
		}
	}

	/** A strike from {@code height} blocks up onto {@code ground}: the bolt, a flash, and a scorch cooling to char. */
	public static void strike(ServerLevel level, Vec3 ground, float height) {
		Vec3 top = ground.add((level.getRandom().nextDouble() - 0.5) * 1.5, height, (level.getRandom().nextDouble() - 0.5) * 1.5);
		Fx.bolt(level, top, ground, 0.6F, StormSpells.COLOR, STRIKE_TICKS);
		flash(level, ground.add(0.0, 0.3, 0.0), 1.2F);
		Fx.scorch(level, ground.add(0.0, 0.02, 0.0), new Vec3(0.0, 1.0, 0.0), 1.3F, StormSpells.COLOR, CHAR, SCORCH_TICKS);
	}

	/** A ring of lightning running out over the ground from {@code center} to {@code radius}. */
	public static void ring(ServerLevel level, Vec3 center, float radius) {
		Fx.ring(level, center, radius, StormSpells.COLOR);
	}

	/** The middle of {@code entity}'s box. */
	public static Vec3 center(Entity entity) {
		return entity.getBoundingBox().getCenter();
	}
}
