package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** The teaser's stolen crown: the king alone on his throne at night, the camera closing on his face until it slips; then the true king, chained in a vault under his own keep. */
final class CityCrown {
	private CityCrown() {
	}

	/** The king alone. */
	static final class Alone extends Scene {
		Alone(TeaserCity city) {
			super(city, TeaserCity.CROWN_A, TeaserCity.CROWN_B);
		}

		@Override
		List<Vec3> needs() {
			return List.of(TeaserCity.middle(this.city.throne), TeaserCity.middle(this.city.hallMid));
		}

		@Override
		long hour() {
			return TeaserCity.NIGHT;
		}

		@Override
		void fit() {
			CityHall hall = this.city.hall;
			hall.read();
			double room = Math.max(1.5, hall.length() - 1.2), face = CityHall.KING_FACE - 1.07;
			Flight alone = this.flight(this.from, this.to);
			// {ticks in, out from the chair, aside, the eye's height, what it looks at's height, the lens}
			double[][] keys = {{0, 6.3, 1.5, 0.6, 0.95, 42}, {24, 2.9, 0.6, 0.95, 1.0, 36}, {42, 1.4, 0.1, 1.1, 1.05, 34}, {55, 0.9, -0.05, 1.09, 1.07, 34}, {66, 0.35, -0.125, 1.075, 1.072, 34}};
			for (double[] k : keys) {
				double d = Math.min(k[1] + 0.3, room);
				alone.key(this.from + k[0], hall.court.at(d, -hall.within(d, k[2]), k[3] + face), hall.court.at(0.3, 0.0, k[4] + face), k[5], 0.2);
			}
			alone.fly();
		}
	}

	/** The vault under the keep. */
	static final class Vault extends Scene {
		Vault(TeaserCity city) {
			super(city, TeaserCity.CROWN_B, TeaserCity.ROOST);
		}

		@Override
		List<Vec3> needs() {
			return List.of(TeaserCity.middle(this.city.throne), TeaserCity.middle(this.city.hallMid));
		}

		@Override
		long hour() {
			return TeaserCity.NIGHT;
		}

		@Override
		void fit() {
			CityHall hall = this.city.hall;
			hall.read();
			double room = Math.max(1.5, hall.length() - 1.2);
			Flight vault = this.flight(this.from, this.to);
			vault.key(this.from, hall.at(Math.min(4.0, room), 0.0, 1.5), hall.court.at(0.3, 0.0, CityHall.KING_FACE), 60);
			vault.key(this.to, hall.at(Math.min(6.0, room), 0.0, 1.6), hall.court.at(0.3, 0.0, CityHall.KING_FACE), 60);
			vault.fly();
		}
	}
}
