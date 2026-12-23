package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Place;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** The teaser's dragon: asleep on the keep in the snow the year left, its tamer walking up to it. */
final class CityRoost extends Scene {
	CityRoost(TeaserCity city) {
		super(city, TeaserCity.ROOST, TeaserCity.END);
		this.veilIn = this.veilOut = TeaserCity.WHITE;
	}

	@Override
	List<Vec3> needs() {
		return List.of(TeaserCity.middle(this.city.hallMid), TeaserCity.middle(this.city.door));
	}

	@Override
	long hour() {
		return TeaserCity.EVENING;
	}

	@Override
	void fit() {
		TeaserCity c = this.city;
		Place q = c.square();
		double far = Math.hypot(c.door.getX() + 0.5 - q.x, c.door.getZ() + 0.5 - q.z);
		Flight last = this.flight(this.from, this.to);
		last.key(this.from, q.at(far * 0.3, 2.0, 14.0), q.at(far + 6.0, 0.0, 12.0), 60);
		last.key(this.to, q.at(far * 0.5, 1.0, 13.0), q.at(far + 6.0, 0.0, 12.0), 56);
		last.flyOver(this.to + 1);
	}
}
