package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Place;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** The teaser's festival night: the square round a bonfire, from among the dancers up over the fire, the castle beyond and the rockets over it. */
final class CityFest extends Scene {
	/** How far from the bell the fire's ground is looked for, and how wide the open ground round it is counted. */
	static final int LOOK = 14, OPEN = 9;
	/** Where the bonfire burns: the most open ground near the bell. Its place faces the keep (the rockets go up over it). */
	Place fire;

	CityFest(TeaserCity city) {
		super(city, TeaserCity.FEST, TeaserCity.STREET);
	}

	@Override
	List<Vec3> needs() {
		Vec3 b = TeaserCity.middle(this.city.bell);
		return List.of(b, b.add(LOOK + OPEN, 0.0, LOOK + OPEN), b.add(-LOOK - OPEN, 0.0, LOOK + OPEN), b.add(LOOK + OPEN, 0.0, -LOOK - OPEN), b.add(-LOOK - OPEN, 0.0, -LOOK - OPEN));
	}

	@Override
	long hour() {
		return TeaserCity.NIGHT;
	}

	@Override
	void fit() {
		TeaserCity c = this.city;
		Place q = c.square();
		int bestOpen = -1;
		double bx = q.x, bz = q.z, by = q.y;
		for (int dx = -LOOK; dx <= LOOK; dx += 2) {
			for (int dz = -LOOK; dz <= LOOK; dz += 2) {
				double x = q.x + dx, z = q.z + dz, feet = c.footing(x, z, q.y, 3);
				if (Double.isNaN(feet) || dx * dx + dz * dz < 9) {
					continue;
				}
				int open = 0;
				for (int ax = -OPEN; ax <= OPEN; ax += 2) {
					for (int az = -OPEN; az <= OPEN; az += 2) {
						if (ax * ax + az * az <= OPEN * OPEN) {
							double there = c.footing(x + ax, z + az, feet, 2);
							open += !Double.isNaN(there) && !c.roofed(Mth.floor(x + ax), TeaserCity.cell(there), Mth.floor(z + az), 12) ? 1 : 0;
						}
					}
				}
				// (the nearer the bell the better, of two as open)
				open = open * 4 - (Math.abs(dx) + Math.abs(dz)) / 4;
				if (open > bestOpen) {
					bestOpen = open;
					bx = Mth.floor(x) + 0.5;
					bz = Mth.floor(z) + 0.5;
					by = feet;
				}
			}
		}
		double kx = c.hallMid.getX() + 0.5 - bx, kz = c.hallMid.getZ() + 0.5 - bz, k = Math.max(1.0E-3, Math.hypot(kx, kz));
		Place o = this.fire = new Place(bx, by, bz, kx / k, kz / k);
		Flight night = this.flight(this.from, this.to);
		night.key(this.from, o.at(-9.1, 0.25, 1.45), o.at(0.5, 0.1, 1.3), 58);
		night.key(this.from + 14, o.at(-8.9, 0.4, 1.7), o.at(3.5, 0.0, 1.6), 58);
		night.key(this.from + 34, o.at(-9.7, 1.0, 4.4), o.at(1.5, -0.1, 0.9), 60);
		night.key(this.from + 52, o.at(-11.1, 1.7, 6.6), o.at(11.5, -0.3, 4.0), 62);
		night.key(this.from + 74, o.at(-12.7, 2.2, 8.6), o.at(41.5, -0.5, 24.0), 64);
		night.key(this.from + 104, o.at(-13.3, 2.3, 9.6), o.at(41.5, -0.5, 30.0), 64);
		night.key(this.to, o.at(-13.0, 2.1, 10.0), o.at(41.5, -0.5, 33.0), 60);
		night.flyOver(this.to + 1);
	}
}
