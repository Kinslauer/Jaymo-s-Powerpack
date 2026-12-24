package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Place;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import java.util.List;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The teaser's year: one walk down a street of the capital while spring, summer, autumn and winter pass over it. */
final class CitySeasons extends Scene {
	/** How far from the bell a street is looked for, how far the drawn film's camera walks down its street, and the least a street here must run to be taken. */
	static final int LOOK = 28;
	static final double WALK = 38.0, WALK_LEAST = 14.0;
	/** The street: where the camera's walk begins, facing down it; and how far it runs clear (blocks). */
	Place street;
	double runs;

	CitySeasons(TeaserCity city) {
		super(city, TeaserCity.STREET, TeaserCity.CROWN_A);
		this.veilIn = this.veilOut = TeaserCity.WHITE;
		this.lifts = 6.0F;
		this.falls = 4.0F;
	}

	@Override
	List<Vec3> needs() {
		Vec3 b = TeaserCity.middle(this.city.bell);
		double far = LOOK + WALK * 0.5;
		return List.of(b, b.add(far, 0.0, far), b.add(-far, 0.0, far), b.add(far, 0.0, -far), b.add(-far, 0.0, -far));
	}

	/** Whether the ground in the column {@code x, z} under feet at {@code feet} is a street's (laid, or trodden: not grass, earth or sand). */
	private boolean paved(double x, double z, double feet) {
		BlockState state = this.city.state(Mth.floor(x), Mth.floor(feet - 0.5), Mth.floor(z));
		return !state.isAir() && !state.is(BlockTags.SUBSTRATE_OVERWORLD) && !state.is(BlockTags.SAND) && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.SNOW);
	}

	/** Whether a building stands beside the street at {@code x, z}: within eight blocks the way {@code sx, sz}, something three blocks over the street that isn't a tree. */
	private boolean lined(double x, double z, double feet, double sx, double sz) {
		for (int k = 2; k <= 8; k++) {
			if (this.city.land(x + sx * k, z + sz * k) >= feet + 3.0) {
				return true;
			}
		}
		return false;
	}

	@Override
	void fit() {
		TeaserCity c = this.city;
		Place q = c.square();
		double bestScore = -1.0E9;
		this.street = new Place(q.x, q.y, q.z, -q.fx, -q.fz);
		this.runs = WALK_LEAST;
		for (int dx = -LOOK; dx <= LOOK; dx += 4) {
			for (int dz = -LOOK; dz <= LOOK; dz += 4) {
				double x = Mth.floor(q.x + dx) + 0.5, z = Mth.floor(q.z + dz) + 0.5, feet = c.footing(x, z, q.y, 4);
				if (Double.isNaN(feet) || c.roofed(Mth.floor(x), TeaserCity.cell(feet), Mth.floor(z), 16)) {
					continue;
				}
				for (int turn = 0; turn < 16; turn++) {
					double ax = Math.cos(turn * Math.PI / 8.0), az = Math.sin(turn * Math.PI / 8.0), run = c.run(x, z, feet, ax, az, WALK + 6.0);
					if (run < WALK_LEAST) {
						continue;
					}
					// a street: laid underfoot, and houses down both sides of it
					int paved = 0, lined = 0, n = 0;
					for (double d = 1.0; d <= run; d += 3.0, n++) {
						double px = x + ax * d, pz = z + az * d, there = c.footing(px, pz, feet, 6);
						there = Double.isNaN(there) ? feet : there;
						paved += this.paved(px, pz, there) ? 1 : 0;
						lined += (this.lined(px, pz, there, -az, ax) ? 1 : 0) + (this.lined(px, pz, there, az, -ax) ? 1 : 0);
					}
					double score = Math.min(run, WALK) / WALK * 10.0 + 12.0 * paved / Math.max(1, n) + 9.0 * lined / Math.max(1, n) - Math.hypot(dx, dz) * 0.06;
					if (score > bestScore) {
						bestScore = score;
						this.street = new Place(x, feet, z, ax, az);
						this.runs = run;
					}
				}
			}
		}
		Place s = this.street;
		double walk = Math.min(WALK, this.runs - 3.0), k = walk / WALK;
		Flight year = this.flight(this.from, this.to);
		year.key(this.from, c.along(s, 0.0, 0.3, 2.0), c.along(s, 31.5 * k + 2.0, 0.2, 2.6), 60);
		year.key(this.from + 40, c.along(s, 10.5 * k, -0.6, 1.8), c.along(s, 41.5 * k + 2.0, 0.2, 2.6), 60);
		year.key(this.from + 84, c.along(s, 24.5 * k, 0.5, 2.1), c.along(s, 55.5 * k + 2.0, -0.2, 3.0), 60);
		year.key(this.to, c.along(s, 38.0 * k, 0.0, 2.7), c.along(s, 71.5 * k + 2.0, 0.0, 4.2), 60);
		year.flyOver(this.to + 1);
	}
}
