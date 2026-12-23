package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Place;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The teaser's dawn, in three legs joined by cuts that hide in the dark. Outside: from the farmer's face round behind
 * him as he looks up from his row, to the gate as its portcullis goes up, and in under it. The market: down the lane to
 * the square, up over it, and down to the keep's door. The hall: up the aisle to the king, who is hearing his people.
 */
final class CityDawn {
	private CityDawn() {
	}

	/** The field before the gate, the gate, and in under it. */
	static final class Outside extends Scene {
		/** Where the farmer hoes, as the drawn film has him from its gate: ahead (he is outside: under zero) and to the right. */
		static final double FARM_AHEAD = -22.7, FARM_ASIDE = 6.9;
		/** The field tilled round him: this far back from him and on toward the gate, and to either side. */
		static final int FIELD_BACK = 10, FIELD_ON = 6, FIELD_LEFT = 9, FIELD_RIGHT = 11;
		/** The farmer's place: his feet, facing the gate. */
		Place farmer;

		Outside(TeaserCity city) {
			super(city, 0, TeaserCity.GATE_CUT);
			this.veilIn = this.veilOut = TeaserCity.WHITE;
			this.lifts = 10.0F;
		}

		@Override
		List<Vec3> needs() {
			Vec3 at = this.city.wayInAbout();
			List<Vec3> needs = new ArrayList<>(List.of(at));
			if (this.city.walled()) {
				Place a = this.city.wayIn();
				needs.add(a.at(FARM_AHEAD - FIELD_BACK, FARM_ASIDE + FIELD_RIGHT, 0.0));
				needs.add(a.at(FARM_AHEAD - FIELD_BACK, FARM_ASIDE - FIELD_LEFT, 0.0));
				needs.add(a.at(TeaserCity.PASSAGE + 6.0, 0.0, 0.0));
			} else {
				needs.add(TeaserCity.middle(this.city.bell));
			}
			return needs;
		}

		@Override
		long hour() {
			return TeaserCity.MORNING;
		}

		@Override
		void fit() {
			TeaserCity c = this.city;
			Place a = c.wayIn();
			// the farmer's ground: the nearest to where he was drawn that he can stand on
			double best = Double.MAX_VALUE, ff = FARM_AHEAD, fs = FARM_ASIDE, feet = c.over(a, ff, fs, 0.0).y;
			for (int df = -6; df <= 6; df++) {
				for (int ds = -5; ds <= 6; ds++) {
					Vec3 p = a.at(FARM_AHEAD + df, FARM_ASIDE + ds, 0.0);
					double there = c.footing(p.x, p.z, c.land(p.x, p.z), 2), far = df * df + ds * ds;
					if (!Double.isNaN(there) && far < best && Math.abs(there - a.y) <= 8.0) {
						best = far;
						ff = FARM_AHEAD + df;
						fs = FARM_ASIDE + ds;
						feet = there;
					}
				}
			}
			Vec3 stands = a.at(ff, fs, 0.0);
			this.farmer = new Place(Mth.floor(stands.x) + 0.5, feet, Mth.floor(stands.z) + 0.5, a.fx, a.fz);
			this.field(a, ff, fs);
			// (his feet again: the row he stands in is tilled now)
			double tilled = c.footing(this.farmer.x, this.farmer.z, feet, 2);
			if (!Double.isNaN(tilled)) {
				this.farmer = new Place(this.farmer.x, tilled, this.farmer.z, a.fx, a.fz);
			}
			double fy = this.farmer.y - a.y;
			Flight out = this.flight(0, TeaserCity.GATE_CUT);
			// (from his face: ahead of him is toward the gate)
			out.key(0, a.at(ff + 1.05, fs + 0.24, fy + 1.66), a.at(ff, fs, fy + 1.63), 34, 0.45);
			out.key(16, a.at(ff + 0.95, fs + 0.75, fy + 1.72), a.at(ff, fs, fy + 1.60), 36, 0.45);
			out.key(32, a.at(ff - 0.35, fs + 1.75, fy + 1.95), a.at(ff + 0.6, fs - 0.1, fy + 1.58), 44, 0.7);
			out.key(48, a.at(ff - 2.2, fs + 0.75, fy + 2.35), a.at(ff + 6.0, fs - 2.6, fy + 2.2), 54, 1.2);
			out.key(64, a.at(ff + 0.6, fs - 2.3, fy * 0.6 + 2.5), a.at(0.5, 0.4, 3.4), 58);
			out.key(84, c.over(a, -11.5, 0.8, 2.0), a.at(10.5, 0.2, 2.9), 62);
			out.key(102, a.at(-0.5, 0.1, 1.7), a.at(30.5, 0.0, 2.1), 64);
			out.key(TeaserCity.GATE_CUT + 5, a.at(8.5, 0.0, 1.6), a.at(38.0, 0.0, 2.0), 64);
			out.fly();
			if (c.walled()) {
				this.passage(a);
			}
		}

		/**
		 * The farmer's field, on this screen: the trees that stand in it and between it and the gate are gone, and the
		 * ground round him is tilled in beds, green wheat in most, the bed he is hoeing bare.
		 */
		private void field(Place a, double ff, double fs) {
			TeaserCity c = this.city;
			int f0 = Mth.floor(ff) - FIELD_BACK, f1 = Mth.floor(ff) + FIELD_ON, s0 = Mth.floor(fs) - FIELD_LEFT, s1 = Mth.floor(fs) + FIELD_RIGHT;
			// trees: every trunk in the field and on the way from it to the gate's causeway, with the leaves it carries
			List<BlockPos> trunks = new ArrayList<>();
			for (int df = f0 - 3; df <= -TeaserCity.PASSAGE; df++) {
				for (int ds = Math.min(s0, -6) - 3; ds <= s1 + 3; ds++) {
					Vec3 p = a.at(df, ds, 0.0);
					int x = Mth.floor(p.x), z = Mth.floor(p.z), base = Mth.floor(c.land(p.x, p.z));
					boolean tree = false;
					for (int y = base; y < base + 24; y++) {
						if (c.state(x, y, z).is(BlockTags.LOGS)) {
							c.put(x, y, z, Blocks.AIR.defaultBlockState());
							tree = true;
						}
					}
					if (tree) {
						trunks.add(new BlockPos(x, base, z));
					}
				}
			}
			for (BlockPos trunk : trunks) {
				for (int dx = -4; dx <= 4; dx++) {
					for (int dz = -4; dz <= 4; dz++) {
						for (int y = trunk.getY(); y < trunk.getY() + 28; y++) {
							BlockState state = c.state(trunk.getX() + dx, y, trunk.getZ() + dz);
							if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS) || state.is(Blocks.VINE)) {
								c.put(trunk.getX() + dx, y, trunk.getZ() + dz, Blocks.AIR.defaultBlockState());
							}
						}
					}
				}
			}
			// beds across the way to the gate, three rows to a bed and a path between
			for (int df = f0; df <= f1; df++) {
				int row = Math.floorMod(df - Mth.floor(ff), 4);
				for (int ds = s0; ds <= s1; ds++) {
					Vec3 p = a.at(df, ds, 0.0);
					int x = Mth.floor(p.x), z = Mth.floor(p.z), y = Mth.floor(c.land(p.x, p.z) - 0.01);
					BlockState ground = c.state(x, y, z), over = c.state(x, y + 1, z);
					if (!ground.is(BlockTags.DIRT) || ground.is(Blocks.MUD) || !(over.isAir() || over.canBeReplaced()) || !over.getFluidState().isEmpty()) {
						continue;
					}
					if (!c.state(x, y + 2, z).isAir()) {
						c.put(x, y + 2, z, Blocks.AIR.defaultBlockState());
					}
					if (row == 3) {
						// (the path between beds: trodden bare)
						c.put(x, y + 1, z, Blocks.AIR.defaultBlockState());
						c.put(x, y, z, Blocks.COARSE_DIRT.defaultBlockState());
						continue;
					}
					c.put(x, y, z, Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, 7));
					// (his own bed is the one he stands in, bare; the rest is up, the furthest beds highest)
					boolean his = Math.abs(df - Mth.floor(ff)) <= 1;
					int age = his ? 0 : Mth.clamp(2 + Math.floorMod(df * 7 + ds * 3, 3) + Math.abs(df - Mth.floor(ff)) / 4, 1, 5);
					c.put(x, y + 1, z, his ? Blocks.AIR.defaultBlockState() : Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, age));
				}
			}
		}

		/** The gate's passage stands open on this screen (a shut gate's leaves and bars are taken out of it: the film has its own portcullis). */
		private void passage(Place a) {
			TeaserCity c = this.city;
			for (int along = -1; along <= TeaserCity.PASSAGE; along++) {
				for (int aside = -2; aside <= 2; aside++) {
					Vec3 p = a.at(along, aside, 0.0);
					for (int up = 0; up < 5; up++) {
						int x = Mth.floor(p.x), y = Mth.floor(a.y) + up, z = Mth.floor(p.z);
						BlockState state = c.state(x, y, z);
						if (state.is(Blocks.IRON_BARS) || state.is(BlockTags.DOORS) || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.TRAPDOORS)) {
							c.put(x, y, z, Blocks.AIR.defaultBlockState());
						}
					}
				}
			}
		}
	}

	/** The lane from the gate, the square, and the castle's door. */
	static final class Market extends Scene {
		/** The square by its bell (facing the keep's door), the lane in to it from the gate, and the keep's door (facing in). */
		Place square, lane, porch;
		/** How far the lane's camera starts before the bell, and how far the door is past it. */
		double back, far;

		Market(TeaserCity city) {
			super(city, TeaserCity.GATE_CUT, TeaserCity.DOOR_CUT);
		}

		@Override
		List<Vec3> needs() {
			Vec3 bell = TeaserCity.middle(this.city.bell), door = TeaserCity.middle(this.city.door), in = this.city.wayInAbout();
			return List.of(bell, door, new Vec3((bell.x + door.x) / 2.0, bell.y, (bell.z + door.z) / 2.0), new Vec3((bell.x + in.x) / 2.0, bell.y, (bell.z + in.z) / 2.0));
		}

		@Override
		long hour() {
			return TeaserCity.MORNING;
		}

		@Override
		void fit() {
			TeaserCity c = this.city;
			Place a = c.wayIn(), q = this.square = c.square();
			Vec3 from = a.at(TeaserCity.PASSAGE + 2.0, 0.0, 0.0);
			double ix = q.x - from.x, iz = q.z - from.z, in = Math.max(1.0E-3, Math.hypot(ix, iz));
			this.back = Mth.clamp(in - 6.0, 10.0, 34.0);
			Place lane = this.lane = new Place(q.x, q.y, q.z, ix / in, iz / in);
			// the door: the way in through it is the way on to the hall, squared to the wall it is in
			double dx = c.door.getX() + 0.5, dz = c.door.getZ() + 0.5;
			Direction inward = Direction.getApproximateNearest(c.hallMid.getX() - c.door.getX(), 0, c.hallMid.getZ() - c.door.getZ());
			if (inward.getAxis() == Direction.Axis.Y) {
				inward = Direction.getApproximateNearest((float)q.fx, 0.0F, (float)q.fz);
			}
			Place porch = this.porch = new Place(dx, c.footingNear(dx, dz, c.door.getY()), dz, inward.getStepX(), inward.getStepZ());
			double far = this.far = Math.hypot(dx - q.x, dz - q.z), rise = porch.y - q.y, high = Mth.clamp(far * 0.14, 8.2, 18.0);
			// (a castle far from its square takes more of the leg to reach)
			double turn = Mth.clamp(0.47 - (far - 45.0) / 600.0, 0.36, 0.47);
			int span = this.to - this.from;
			Flight market = this.flight(this.from, this.to);
			market.key(this.from, c.over(lane, -this.back, 0.0, 2.3), c.over(lane, -this.back + 28.0, 0.0, 2.6), 62);
			market.key(this.from + 0.6 * turn * span, c.over(lane, -this.back * 0.45, 0.4, 2.5), c.over(lane, 12.0, 0.0, 2.7), 60);
			market.key(this.from + turn * span, c.over(lane, -4.0, 1.2, 4.2), q.at(22.0, 0.0, 2.6 + rise * 0.4), 60);
			double[] when = {0.32, 0.62}, lifted = {high, high + 0.3};
			for (int i = 0; i < when.length; i++) {
				// (eased: off the square slowly, and slowing again as the door comes up)
				double e = when[i] * when[i] * (3.0 - 2.0 * when[i]), on = -4.0 + (far - 6.0) * e;
				market.key(this.from + (turn + (1.0 - turn) * when[i]) * span, q.at(on, 0.6 - 0.4 * i, lifted[i] + rise * e), q.at(far + 8.0 * i, 0.0, rise + 4.5 - 2.3 * i), 60 - 2 * i);
			}
			market.key(this.from + (turn + (1.0 - turn) * 0.87) * span, porch.at(-10.0, 0.0, 3.2), porch.at(10.0, 0.0, 1.8), 60, 1.0);
			market.key(this.to, porch.at(-1.0, 0.0, 1.75), porch.at(14.0, 0.0, 1.7), 60, 0.0);
			market.flyOver(this.to - 18);
		}
	}

	/** Up the aisle to the king. */
	static final class Court extends Scene {
		Court(TeaserCity city) {
			super(city, TeaserCity.DOOR_CUT, TeaserCity.FEST);
		}

		@Override
		List<Vec3> needs() {
			return List.of(TeaserCity.middle(this.city.throne), TeaserCity.middle(this.city.hallMid));
		}

		@Override
		long hour() {
			return TeaserCity.MORNING;
		}

		@Override
		void fit() {
			CityHall hall = this.city.hall;
			hall.read();
			// the drawn film's came 29 blocks up the aisle; a shorter hall's is walked from its far end, and ends as near as leaves the court in the frame
			int span = this.to - this.from;
			double room = Math.max(2.0, hall.length() - 1.2), near = Math.min(9.05, Math.max(3.0, room * 0.45)), start = Math.min(29.35, room);
			double[] along = {29.35, 17.85, 10.75, 9.05}, when = {0.0, 0.375, 0.66, 1.0}, high = {1.5, 1.55, 1.7, 1.75}, aside = {0.0, -0.5, -1.2, -1.0};
			double[] lens = {60, 56, 50, 40};
			Flight up = this.flight(this.from, this.to);
			for (int i = 0; i < along.length; i++) {
				double d = near + (along[i] - 9.05) / (29.35 - 9.05) * (start - near), head = Math.min(high[i], hall.headroom(d) - 0.7);
				up.key(this.from + when[i] * span, hall.at(d, hall.within(d, aside[i]), head), hall.court.at(0.3, -0.1, CityHall.KING_FACE), lens[i]);
			}
			up.fly();
		}
	}
}
