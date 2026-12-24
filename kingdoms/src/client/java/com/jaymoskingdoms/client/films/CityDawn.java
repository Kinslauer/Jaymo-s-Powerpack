package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Place;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import com.jaymoskingdoms.equestrian.Breed;
import com.jaymoskingdoms.equestrian.Equestrian;
import com.jaymoskingdoms.equestrian.Equine;
import com.jaymoskingdoms.films.Moves;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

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
		/** The farmer's place: his feet, facing the gate; and where he is from the way in (ahead, aside). */
		Place farmer;
		private double ff, fs;
		/** The portcullis: from this tick it is wound up, this long, this far (blocks). */
		static final int WOUND_FROM = 18, WOUND_FOR = 60;
		static final double WOUND = 5.2;
		private CityFolk.@Nullable Folk man;
		private final List<CityFolk.Folk> hoers = new ArrayList<>();
		private final List<Display.BlockDisplay> bars = new ArrayList<>();
		private double barsY;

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
			this.ff = ff;
			this.fs = fs;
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

		@Override
		void enter() {
			TeaserCity c = this.city;
			Place a = c.wayIn(), me = this.farmer;
			// the man from the field, at home: his hoe grounded, his sleeve across his brow, his head round to the gate
			this.man = this.add(CityFolk.put(this, CityFolk.MEN[3], new Vec3(me.x, me.y, me.z), a.yaw(1.0, 0.0), 1.0F, "minecraft:iron_hoe", ""));
			if (this.man != null) {
				// (as he stands in the line on the frozen field)
				this.man.e.harness = new String[] {"wool_tunic::6B5740", "leg_wraps::998766"};
				this.man.e.close = true;
			}
			this.act(this.man, "town_look_up");
			// the others at their rows
			double[][] rows = {{-8, -5}, {-8, 6}, {-4, -7}, {-5, 4}, {4, 7}, {5, -4}};
			for (int i = 0; i < Scene.many(rows.length); i++) {
				Vec3 p = a.at(Mth.floor(this.ff) + rows[i][0], Mth.floor(this.fs) + rows[i][1], 0.0);
				double feet = c.footing(p.x, p.z, me.y, 3);
				if (Double.isNaN(feet)) {
					continue;
				}
				CityFolk.Folk hoer = this.add(CityFolk.put(this, CityFolk.anyone(i + 4), new Vec3(Mth.floor(p.x) + 0.5, feet, Mth.floor(p.z) + 0.5),
					a.yaw(0.2, i % 2 == 0 ? 1.0 : -1.0), 0.95F + 0.02F * (i % 4), "minecraft:iron_hoe", ""));
				if (hoer != null) {
					this.hoers.add(hoer);
				}
			}
			if (!c.walled()) {
				return;
			}
			// the gate's guards: two before it, two within (never in the camera's way through)
			for (int i = 0; i < 4; i++) {
				boolean before = i < 2;
				Vec3 p = c.standing(a.at(before ? -3.4 : TeaserCity.PASSAGE + 1.6, i % 2 == 0 ? -3.4 : 3.4, 0.0), a.y, 6, 2);
				if (p != null && Math.abs(-(p.x - a.x) * a.fz + (p.z - a.z) * a.fx) >= 2.0) {
					this.add(CityFolk.guard(this, i, p, a.yaw(before ? -1.0 : 1.0, i % 2 == 0 ? 0.25 : -0.25)));
				}
			}
			// and the wall's, on its walk: the lowest of the wall's top there, its merlons standing over it
			double[] along = {-10.0, 10.0, -17.0, 17.0, 0.0};
			for (int i = 0; i < Scene.many(along.length); i++) {
				Vec3 best = null;
				for (double in = -1.5; in <= TeaserCity.PASSAGE + 1.5; in += 1.0) {
					Vec3 p = a.at(in, along[i], 0.0);
					double top = c.footing(p.x, p.z, c.land(p.x, p.z), 1);
					if (!Double.isNaN(top) && top >= a.y + 4.0 && (best == null || top < best.y - 0.01)) {
						best = new Vec3(Mth.floor(p.x) + 0.5, top, Mth.floor(p.z) + 0.5);
					}
				}
				if (best != null) {
					this.add(CityFolk.guard(this, i + 4, best, a.yaw(-1.0, i % 2 == 0 ? 0.3 : -0.3)));
				}
			}
			// the portcullis, down: iron bars across the passage, to be wound up into the gatehouse
			BlockState bar = Blocks.IRON_BARS.defaultBlockState();
			bar = Math.abs(a.fx) > 0.5 ? bar.setValue(BlockStateProperties.NORTH, true).setValue(BlockStateProperties.SOUTH, true)
				: bar.setValue(BlockStateProperties.EAST, true).setValue(BlockStateProperties.WEST, true);
			this.barsY = Mth.floor(a.y + 0.01);
			for (int aside = -2; aside <= 2; aside++) {
				Vec3 p = a.at(0.0, aside, 0.0);
				for (int up = 0; up < 5; up++) {
					this.bars.add(this.block(bar, Mth.floor(p.x), this.barsY + up, Mth.floor(p.z)));
				}
			}
		}

		@Override
		void tick(int t) {
			this.walk();
			for (int i = 0; i < this.hoers.size(); i++) {
				if (t == this.from + 1 + i * 5) {
					this.act(this.hoers.get(i), "town_hoe");
				}
			}
			if (this.bars.isEmpty()) {
				return;
			}
			float u = LoreFilmClient.smooth((t - WOUND_FROM) / (float)WOUND_FOR);
			double rise = WOUND * u + (u > 0.0F && u < 1.0F ? 0.04 * Math.sin(t * 1.05) : 0.0);
			for (int i = 0; i < this.bars.size(); i++) {
				Display.BlockDisplay e = this.bars.get(i);
				e.setPos(e.getX(), this.barsY + i % 5 + rise, e.getZ());
			}
			Place a = this.city.wayIn();
			if (t >= WOUND_FROM && t < WOUND_FROM + WOUND_FOR && (t - WOUND_FROM) % 5 == 0) {
				LoreFilmClient.sound(this.f, a.at(0.0, 0.0, 3.0), SoundEvents.CHAIN_PLACE, 0.6F + 0.1F * ((t / 5) % 3), 0.9F);
			} else if (t == WOUND_FROM + WOUND_FOR) {
				LoreFilmClient.sound(this.f, a.at(0.0, 0.0, 3.0), SoundEvents.IRON_DOOR_OPEN, 0.6F, 1.0F);
			}
		}

		@Override
		void leave() {
			super.leave();
			this.hoers.clear();
			this.bars.clear();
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
					if (!(ground.is(BlockTags.GRASS_BLOCKS) || ground.is(BlockTags.DIRT)) || !(over.isAir() || over.canBeReplaced()) || !over.getFluidState().isEmpty()) {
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

		/** Whether the castle is no walk from the square: this leg ends in the sky over the square, and {@link Approach} comes down before the castle. */
		final boolean sky;

		Market(TeaserCity city) {
			super(city, TeaserCity.GATE_CUT, city.farCastle() ? TeaserCity.SKY_CUT : TeaserCity.DOOR_CUT);
			this.sky = city.farCastle();
		}

		@Override
		List<Vec3> needs() {
			Vec3 bell = TeaserCity.middle(this.city.bell), door = TeaserCity.middle(this.city.door), in = this.city.wayInAbout();
			Vec3 lane = new Vec3((bell.x + in.x) / 2.0, bell.y, (bell.z + in.z) / 2.0);
			return this.sky ? List.of(bell, lane) : List.of(bell, door, new Vec3((bell.x + door.x) / 2.0, bell.y, (bell.z + door.z) / 2.0), lane);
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
			int span = this.to - this.from;
			Flight market = this.flight(this.from, this.to);
			if (this.sky) {
				// up the lane and over the square, then up off it into the morning sky toward where the castle stands
				market.key(this.from, c.over(lane, -this.back, 0.0, 2.3), c.over(lane, -this.back + 28.0, 0.0, 2.6), 62);
				market.key(this.from + 0.36 * span, c.over(lane, -this.back * 0.45, 0.4, 2.5), c.over(lane, 12.0, 0.0, 2.7), 60);
				market.key(this.from + 0.7 * span, c.over(lane, -6.0, 1.0, 3.3), q.at(16.0, 0.0, 4.6), 60);
				Vec3 up = c.over(lane, 0.5, 1.2, 5.4);
				market.key(this.to + 3, up, up.add(q.fx * 3.0, 9.0, q.fz * 3.0), 60, 0.0);
				market.flyOver(this.to);
				return;
			}
			Place porch = this.porch = c.porch();
			double far = this.far = Math.hypot(porch.x - q.x, porch.z - q.z), rise = porch.y - q.y, high = Mth.clamp(far * 0.14, 8.2, 18.0);
			// (a castle far from its square takes more of the leg to reach)
			double turn = Mth.clamp(0.47 - (far - 45.0) / 600.0, 0.36, 0.47);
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

		private Horse horse;
		private CityFolk.@Nullable Folk groom;

		@Override
		void enter() {
			TeaserCity c = this.city;
			Place lane = this.lane, q = this.square;
			RandomSource r = RandomSource.create(41L);
			// up and down the lane, leaving the middle to the camera
			int walkers = Scene.many(30);
			double runs = this.back + 10.0;
			for (int i = 0; i < walkers; i++) {
				int side = i % 2 == 0 ? -1 : 1, way = r.nextBoolean() ? 1 : -1;
				Vec3 p = lane.at(-this.back + 3.0 + (i / 2) * runs / Math.max(1, walkers / 2) + (r.nextDouble() - 0.5) * 2.4, side * (1.7 + r.nextDouble() * 2.0), 0.0);
				double feet = c.footing(p.x, p.z, lane.y, 4);
				if (Double.isNaN(feet)) {
					continue;
				}
				boolean carries = i % 4 == 2;
				CityFolk.Folk w = this.add(CityFolk.put(this, CityFolk.anyone(i + 10), new Vec3(p.x, feet, p.z), lane.yaw(way, 0.0), 0.93F + 0.033F * (i % 4),
					carries ? CARRIED[i / 4 % CARRIED.length] : "", ""));
				if (w != null) {
					w.wander(CityFolk.WALK * (0.85 + 0.35 * r.nextDouble()), lane.fx * way, lane.fz * way);
					if (carries) {
						this.act(w, "town_carry");
					}
				}
			}
			// children, running in and out of them
			for (int i = 0; i < Scene.many(4); i++) {
				double x = new double[] {1.2, 0.9, -1.5, -1.0}[i], along = -this.back + (i < 2 ? 14.0 : 30.0) + (i % 2) * 1.4;
				Vec3 p = lane.at(along - 5.0, x + 6.0, 0.0);
				double feet = c.footing(p.x, p.z, lane.y, 4);
				CityFolk.Folk child = Double.isNaN(feet) ? null : this.add(CityFolk.put(this, CityFolk.WOMEN[i % CityFolk.WOMEN.length] + "+wayfarer/" + new String[] {"kit", "hazel", "jory"}[i % 3],
					new Vec3(p.x, feet, p.z), lane.yaw(1.0, -1.0), 0.62F));
				if (child != null) {
					child.e.moving = Moves.RUN;
					child.go(CityFolk.RUN, lane.at(along, x, 0.0), lane.at(along + 9.0, -0.8 * x, 0.0), lane.at(along + 24.0, 1.6 * x - 1.0, 0.0), lane.at(along + 40.0, 6.0, 0.0));
				}
			}
			// about the square, in twos: one who sells, talks or hammers, and one who hears them out
			String[] jobs = {"town_sell", "town_talk", "town_sell", "town_hammer", "town_talk"};
			int pairs = Scene.many(13), made = 0;
			for (int i = 0; i < 60 && made < pairs; i++) {
				double turn = i * 2.39996, far = 4.5 + (i % 5) * 2.1;
				double x = q.x + Math.cos(turn) * far, z = q.z + Math.sin(turn) * far, feet = c.footing(x, z, q.y, 3);
				// (not in the lens's way down the lane, nor under a roof)
				double ax = (x - lane.x) * lane.fx + (z - lane.z) * lane.fz, as = -(x - lane.x) * lane.fz + (z - lane.z) * lane.fx;
				if (Double.isNaN(feet) || ax < 6.0 && Math.abs(as) < 4.2 || c.roofed(Mth.floor(x), TeaserCity.cell(feet), Mth.floor(z), 6)) {
					continue;
				}
				double hx = (q.x - x) / far, hz = (q.z - z) / far, bx = x + hx * 1.45, bz = z + hz * 1.45, feet2 = c.footing(bx, bz, feet, 1);
				CityFolk.Folk first = this.add(CityFolk.put(this, CityFolk.anyone(made * 2 + 41), new Vec3(x, feet, z), CityFolk.yawTo(hx, hz), 0.94F + 0.03F * (made % 4),
					jobs[made % jobs.length].equals("town_hammer") ? "minecraft:iron_pickaxe" : jobs[made % jobs.length].equals("town_sell") ? SOLD[made % SOLD.length] : "", ""));
				this.act(first, jobs[made % jobs.length]);
				if (!Double.isNaN(feet2)) {
					CityFolk.Folk second = this.add(CityFolk.put(this, CityFolk.anyone(made * 2 + 42), new Vec3(bx, feet2, bz), CityFolk.yawTo(-hx, -hz), 0.93F + 0.03F * ((made + 2) % 4)));
					if (made % 3 == 1) {
						this.act(second, "town_talk");
					}
				}
				made++;
			}
			// a draft horse led up the lane
			Vec3 at = lane.at(-this.back + 7.0, -2.7, 0.0);
			double feet = c.footing(at.x, at.z, lane.y, 4);
			Horse horse = Double.isNaN(feet) ? null : EntityTypes.HORSE.create(this.f.level, EntitySpawnReason.LOAD);
			if (horse != null) {
				// (bay, with a blaze)
				horse.setAttached(Equestrian.EQUINE, new Equine(Breed.DRAFT, 1, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F));
				horse.setTamed(true);
				float yaw = lane.yaw(1.0, 0.0);
				horse.setId(LoreFilmClient.propId());
				horse.snapTo(at.x, feet, at.z, yaw, 0.0F);
				horse.yBodyRot = horse.yBodyRotO = horse.yHeadRot = horse.yHeadRotO = yaw;
				this.f.level.addEntity(horse);
				this.f.props.add(horse);
				this.props.add(horse);
				this.horse = horse;
				Vec3 led = lane.at(-this.back + 8.9, -2.0, 0.0);
				this.groom = this.add(CityFolk.put(this, CityFolk.MEN[5] + "+wayfarer/odo", new Vec3(led.x, feet, led.z), yaw, 1.0F));
				if (this.groom != null) {
					this.groom.wander(CityFolk.WALK, lane.fx, lane.fz);
					this.act(this.groom, "town_lead");
				}
			}
			// the lion's standards where the lane comes into the square
			for (int side = -1; side <= 1; side += 2) {
				Vec3 by = lane.at(-7.0, side * 4.6, 0.0);
				double low = c.footing(by.x, by.z, lane.y, 3);
				if (!Double.isNaN(low)) {
					this.standard(new Vec3(by.x, low, by.z), lane.yaw(-1.0, 0.0), TeaserField.STANDARD);
				}
			}
			if (!this.sky) {
				doorway(this, this.porch);
			}
		}

		/** What a seller holds out, and what a walker carries. */
		static final String[] SOLD = {"minecraft:bread", "minecraft:apple", "minecraft:cooked_chicken", "minecraft:carrot", "minecraft:cod"};
		static final String[] CARRIED = {"minecraft:hay_block", "minecraft:barrel", "minecraft:pumpkin", "minecraft:white_wool"};

		@Override
		void tick(int t) {
			this.walk();
			if (this.horse != null && this.groom != null) {
				// (the horse comes on behind the man who leads it, at his pace)
				Place lane = this.lane;
				double x = this.groom.x - lane.fx * 1.9 + lane.fz * 0.7, z = this.groom.z - lane.fz * 1.9 - lane.fx * 0.7, feet = this.city.footing(x, z, this.horse.getY(), 1);
				this.horse.setPos(x, Double.isNaN(feet) ? this.horse.getY() : this.horse.getY() + Mth.clamp(feet - this.horse.getY(), -0.25, 0.25), z);
				float yaw = this.groom.yaw;
				this.horse.setYRot(yaw);
				this.horse.setYBodyRot(yaw);
				this.horse.setYHeadRot(yaw);
			}
		}

		@Override
		void leave() {
			super.leave();
			this.horse = null;
			this.groom = null;
		}
	}

	/** Up the aisle to the king. */
	/** The castle's door dressed for the film: the lion's standards either side of it, and its two guards. */
	static void doorway(Scene scene, Place porch) {
		TeaserCity c = scene.city;
		for (int side = -1; side <= 1; side += 2) {
			Vec3 flag = c.standing(porch.at(-2.2, side * 3.4, 0.0), porch.y, 2, 1), post = c.standing(porch.at(-1.4, side * 2.2, 0.0), porch.y, 2, 1);
			if (flag != null) {
				scene.standard(flag, porch.yaw(-1.0, 0.0), TeaserField.STANDARD);
			}
			if (post != null && Math.abs(-(post.x - porch.x) * porch.fz + (post.z - porch.z) * porch.fx) >= 1.6) {
				scene.add(CityFolk.guard(scene, side + 9, post, porch.yaw(-1.0, side * -0.2)));
			}
		}
	}

	/**
	 * The castle that stands off from its town (further than {@link TeaserCity#FAR_CASTLE} from the bell): out of the
	 * morning sky the market leg went up into, down before its door and in at it. The cut between the two is hidden in
	 * the sky, under a moment of the sun's white.
	 */
	static final class Approach extends Scene {
		Place porch;

		Approach(TeaserCity city) {
			super(city, TeaserCity.SKY_CUT, TeaserCity.DOOR_CUT);
			this.veilIn = this.veilOut = TeaserCity.WHITE;
			this.lifts = 6.0F;
			this.falls = 5.0F;
		}

		@Override
		List<Vec3> needs() {
			Vec3 door = TeaserCity.middle(this.city.door), hall = TeaserCity.middle(this.city.hallMid);
			double far = Math.max(1.0E-3, Math.hypot(door.x - hall.x, door.z - hall.z));
			return List.of(door, new Vec3(door.x + (door.x - hall.x) / far * 24.0, door.y, door.z + (door.z - hall.z) / far * 24.0));
		}

		@Override
		long hour() {
			return TeaserCity.MORNING;
		}

		@Override
		void fit() {
			TeaserCity c = this.city;
			Place porch = this.porch = c.porch();
			int span = this.to - this.from;
			Flight down = this.flight(this.from, this.to);
			// (down out of the sky from over whatever stands before the castle: a town's wall, an outwork)
			double crest = porch.y, nearer = porch.y;
			for (int back = 6; back <= 32; back++) {
				Vec3 p = porch.at(-back, 0.0, 0.0);
				crest = Math.max(crest, c.land(p.x, p.z));
				nearer = back <= 20 ? Math.max(nearer, c.land(p.x, p.z)) : nearer;
			}
			Vec3 high = porch.at(-30.0, 0.0, Math.max(13.0, crest - porch.y + 5.0));
			down.key(this.from - 3, high, high.add(porch.fx * 3.0, 9.0, porch.fz * 3.0), 60, 0.0);
			down.key(this.from + 0.42 * span, porch.at(-20.0, 0.4, Math.max(7.0, nearer - porch.y + 3.5)), porch.at(4.0, 0.0, 3.6), 60);
			down.key(this.from + 0.8 * span, porch.at(-10.0, 0.0, 3.2), porch.at(10.0, 0.0, 1.8), 60, 1.0);
			down.key(this.to, porch.at(-1.0, 0.0, 1.75), porch.at(14.0, 0.0, 1.7), 60, 0.0);
			down.flyOver(this.to - 18);
		}

		@Override
		void enter() {
			doorway(this, this.porch);
		}
	}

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
			boolean table = hall.table();
			this.side = hall.room(2.0, 1) >= hall.room(2.0, -1) ? 1 : -1;
			// the drawn film's came 29 blocks up the aisle to end nine from the king; a shorter hall's is walked from its far end, and ends with room before it for those who come to ask
			int span = this.to - this.from;
			double room = Math.max(2.0, hall.length() - 0.6), start = Math.min(29.35, room);
			double near = this.near = table ? Mth.clamp(room - 2.4, 3.2, 5.0) : Math.min(9.05, Math.max(4.2, room * 0.55));
			this.starts = start;
			double[] along = {29.35, 17.85, 10.75, 9.05}, when = {0.0, 0.375, 0.66, 1.0}, lens = {60, 56, 50, 40}, most = {FilmCamera.DOLLY_MOST, FilmCamera.DOLLY_MOST, 1.2, 0.5};
			// (over the board of a king who sits at the head of his table, at a seated man's eye; else up the aisle's one side, his people keeping the other)
			double[] high = table ? new double[] {1.3, 1.25, 1.15, 1.1} : new double[] {1.5, 1.55, 1.7, 1.75};
			double[] aside = table ? new double[] {0.0, -0.05, -0.2, -0.15} : new double[] {0.3, 0.7, 1.2, 1.0};
			Flight up = this.flight(this.from, this.to);
			for (int i = 0; i < along.length; i++) {
				double d = near + (along[i] - 9.05) / (29.35 - 9.05) * (start - near), head = Math.min(high[i], hall.headroom(d) - 0.7);
				double s = table ? hall.boardMid() + aside[i] * this.side : hall.within(d, -this.side * aside[i]);
				up.key(this.from + when[i] * span, hall.at(d, s, head), hall.court.at(0.3, -0.1, CityHall.KING_FACE), lens[i], most[i]);
			}
			up.fly();
		}

		/** The court's beats (ticks): the man who has had his answer goes, the woman comes up, the king's hand is lifted and let fall, the fool leaps. */
		static final int ANSWERED = 250, COMES_UP = 268, HAND_UP = 272, HAND_DOWN = 320, LEAPS = 345;
		/** At a board the fool vaults up onto it this long before he leaps (ticks). */
		static final int VAULTS = 13;
		private CityFolk.@Nullable Folk king, asked, asks, fool;
		private Vec3 caper = Vec3.ZERO, hop = Vec3.ZERO, hopFrom = Vec3.ZERO, leapFrom = Vec3.ZERO, leapTo = Vec3.ZERO, kneels = Vec3.ZERO;
		private boolean knelt, onBoard;
		/** How far from the king the camera sets out. */
		private double starts = 29.35;
		/** The side of the aisle the king's people keep to (1: the right of someone walking up to him), the camera keeping the other; and how near him the camera ends. */
		private int side = 1;
		private double near = 9.05;

		@Override
		void enter() {
			TeaserCity c = this.city;
			CityHall hall = c.hall;
			Place k = hall.court;
			boolean table = hall.table();
			int side = this.side;
			double room = Math.max(2.0, hall.length() - 0.4);
			float out = k.yaw(1.0, 0.0);
			List<Vec3> taken = new ArrayList<>();
			// the king on his throne, crowned
			this.king = this.add(CityFolk.put(this, CityHall.KING, hall.throne(), out, 1.0F));
			if (this.king != null) {
				LoreFilmClient.hold(this.f, this.king.a, EquipmentSlot.HEAD, CityHall.CROWN);
				this.act(this.king, "town_sit");
			}
			// his steward at his shoulder, the roll open in his hands
			Vec3 by = hall.stand(table ? 0.0 : 0.45, -side * (table ? hall.room(0.0, -side) > 1.6 ? 1.3 : -1.3 : 1.5));
			if (by != null) {
				taken.add(by);
				this.act(this.add(CityFolk.put(this, CityFolk.MEN[1] + "+wayfarer/aldous", by, CityFolk.yawTo(hall.at(3.0, 0.0, 0.0).x - by.x, hall.at(3.0, 0.0, 0.0).z - by.z), 1.0F, "",
					"minecraft:writable_book")), "town_read");
			}
			// those who have come to ask: one has had his answer and bows; one will come up and kneel; one waits. They keep their side
			// of the aisle (or stand along one side of the board, where the king can turn to them), and the camera the other
			double mid = table ? hall.boardMid() : 0.0, bows = table ? 1.9 : Mth.clamp(this.near - 3.3, 1.9, 5.75);
			Vec3 before = hall.stand(bows, table ? mid + side * 2.6 : side * 0.9);
			if (before != null) {
				taken.add(before);
				this.asked = this.add(CityFolk.put(this, CityFolk.MEN[7] + "+poor/rags_4", before, CityFolk.yawTo(k.x - before.x, k.z - before.z), 1.0F));
				this.act(this.asked, "town_bow");
			}
			// (beside a board no one stands level with the camera's way or behind it: they would fill its picture)
			double waits = table ? Math.min(this.near - 1.6, bows + 1.5) : Math.min(room, bows + 2.4), last = table ? Math.min(this.near - 0.5, bows + 2.6) : Math.min(room, bows + 4.2);
			Vec3 kneels = hall.stand(bows + 0.3, table ? mid + side * 2.5 : side * 0.5), back = hall.stand(waits, table ? mid + side * 3.0 : side * 1.5);
			if (kneels != null && back != null) {
				this.kneels = kneels;
				taken.add(kneels);
				taken.add(back);
				this.asks = this.add(CityFolk.put(this, CityFolk.WOMEN[3] + "+poor/rags_2", back, CityFolk.yawTo(k.x - back.x, k.z - back.z), 0.95F));
			}
			Vec3 third = hall.stand(last, table ? mid + side * 3.7 : side * 2.3);
			if (third != null && (back == null || third.distanceTo(back) >= 1.2)) {
				taken.add(third);
				this.add(CityFolk.put(this, CityFolk.MEN[9] + "+wayfarer/silas", third, CityFolk.yawTo(k.x - third.x, k.z - third.z), 1.0F));
			}
			// the fool, in motley: capering along the carpet's edge on the camera's side; at a board, in the room behind its chairs
			// across from those who ask, till he vaults onto it
			Vec3 floor = table ? hall.stand(2.2, mid - side * 2.6) : null;
			this.onBoard = table && floor == null;
			this.caper = floor != null ? floor : table ? hall.at(Math.min(1.5, hall.board() - 0.6), mid, 0.0)
				: hall.at(Math.max(1.6, this.near - 1.4), -side * Mth.clamp(hall.room(this.near - 1.4, -side) - 0.9, 1.9, 2.6), 0.0);
			this.hop = table ? hall.at(Math.min(2.0, hall.board() - 0.4), mid, 0.0) : this.caper;
			for (double along = -1.0; along <= 1.0; along += 1.0) {
				taken.add(this.caper.add(k.fx * along, 0.0, k.fz * along));
			}
			this.fool = this.add(CityFolk.put(this, CityFolk.MEN[10], this.caper, out, 0.96F));
			if (this.fool != null) {
				this.fool.e.harness = MOTLEY;
				this.fool.e.close = true;
				this.fool.led = true;
				this.act(this.fool, "town_caper");
			}
			// the court: sat wherever the hall has seats (its benches, the chairs at the king's board)...
			int courtiers = 0, guards = 0, most = Scene.many(16);
			for (int d = 0; d <= hall.length() + 1 && courtiers < most; d++) {
				for (int over = -6; over <= 6 && courtiers < most; over++) {
					Vec3 p = hall.at(d, over, 0.0);
					int x = Mth.floor(p.x), y = TeaserCity.cell(hall.ground()), z = Mth.floor(p.z);
					BlockState seat = c.state(x, y, z);
					if (!(seat.getBlock() instanceof StairBlock) || seat.getValue(StairBlock.HALF) != Half.BOTTOM || c.top(x, y + 1, z) > 0.0 || c.top(x, y + 2, z) > 0.0
						|| over < -hall.room(d, -1) - 1.0 || over > hall.room(d, 1) + 1.0 || table && d >= this.starts - 1.2 && Math.abs(over - mid) < 2.2) {
						// (not a seat, or one right under the camera where it sets out)
						continue;
					}
					Direction faces = seat.getValue(StairBlock.FACING).getOpposite();
					Vec3 sits = new Vec3(x + 0.5 + faces.getStepX() * 0.18, y, z + 0.5 + faces.getStepZ() * 0.18);
					taken.add(sits);
					this.act(this.add(CityFolk.put(this, CityFolk.courtier(courtiers), sits, faces.toYRot(), courtiers % 2 == 1 ? 0.95F : 1.0F)), "town_sit");
					courtiers++;
				}
			}
			// ...and stood down both its sides, a step off the aisle; and the guard along its walls
			for (int pass = 0; pass < 2; pass++) {
				for (int d = hall.length(); d >= 1; d--) {
					for (int way = -1; way <= 1; way += 2) {
						double wide = hall.room(d, way);
						// (pass 0: the guard, hard by the wall at the hall's ends and its middle; pass 1: the court)
						double over = pass == 0 ? wide - 0.7 : Math.min(wide - 0.9, (table ? Math.abs(way * 2.7 + mid) : 2.6) + (d % 2) * 1.1);
						boolean post = table ? d == 1 : d == hall.length() || d == 2 || d == (hall.length() + 2) / 2;
						if (over < 1.6 || pass == 0 && !post || pass == 1 && (courtiers >= most || d % 2 == 1 && hall.length() > 10) || table && d > this.near - 1.5) {
							continue;
						}
						Vec3 p = hall.stand(d, way * over);
						boolean free = p != null;
						for (Vec3 other : taken) {
							free &= p != null && other.distanceTo(p) >= 1.2;
						}
						if (!free) {
							continue;
						}
						taken.add(p);
						Vec3 looks = hall.at(Math.max(0.0, d - 2.0), 0.0, 0.0);
						if (pass == 0) {
							Vec3 across = hall.at(d, 0.0, 0.0);
							this.add(CityFolk.guard(this, guards++, p, CityFolk.yawTo(across.x - p.x, across.z - p.z)));
						} else {
							CityFolk.Folk one = this.add(CityFolk.put(this, CityFolk.courtier(courtiers), p, CityFolk.yawTo(looks.x - p.x, looks.z - p.z), courtiers % 2 == 1 ? 0.95F : 1.0F));
							if (courtiers % 3 == 0) {
								this.act(one, "town_talk");
							}
							courtiers++;
						}
					}
				}
			}
			// the lion's standards either side of the throne, where there is room for them
			for (int way = -1; way <= 1; way += 2) {
				Vec3 p = hall.stand(-0.1, way * (table ? 2.4 : 1.9));
				boolean free = p != null;
				for (Vec3 other : taken) {
					free &= p != null && other.distanceTo(p) >= 0.9;
				}
				if (free) {
					this.standard(p, out, (float)Math.min(TeaserField.STANDARD, hall.headroom(1.0) + hall.court.y + hall.floor(1.0) - hall.ground() - 0.4));
				}
			}
		}

		/** The fool's motley and his hood: red and gold. */
		static final String[] MOTLEY = {"jesters_motley::E63329", "jesters_motley:jesters_motley_second:FACC38", "jesters_motley:jesters_motley_fixed", "jesters_hood::E63329",
			"jesters_hood:jesters_hood_second:FACC38", "jesters_hood:jesters_hood_fixed"};

		@Override
		void tick(int t) {
			CityHall hall = this.city.hall;
			double room = Math.max(2.0, hall.length() - 0.4);
			if (t == ANSWERED && this.asked != null) {
				// his answer given, he goes: away from the king's side and down the hall by its wall
				this.rest(this.asked);
				double mine = -(this.asked.x - hall.court.x) * hall.court.fz + (this.asked.z - hall.court.z) * hall.court.fx, wall = -Math.signum(mine) * (hall.room(room, mine < 0.0 ? 1 : -1) - 0.9);
				// (at a board: down his own side of it, hard by the wall behind those still waiting)
				double out = hall.table() ? -Math.signum(mine) * (hall.room(Math.min(room, 3.2), mine < 0.0 ? 1 : -1) - 0.6) : wall;
				Vec3 off = hall.at(Math.min(room, 3.2), out, 0.0), gone = hall.at(room, out, 0.0);
				this.asked.go(CityFolk.WALK * 1.05, new Vec3(off.x, this.asked.y, off.z), new Vec3(gone.x, this.asked.y, gone.z));
			}
			if (t == COMES_UP && this.asks != null) {
				this.asks.go(CityFolk.WALK * 0.96, this.kneels);
			}
			if (this.asks != null && !this.knelt && t > COMES_UP && this.asks.way != null && this.asks.way.isEmpty()) {
				this.knelt = true;
				this.act(this.asks, "kneel");
			}
			if (t == HAND_UP) {
				this.act(this.king, "town_sit_hand");
			} else if (t == HAND_DOWN) {
				this.act(this.king, "town_sit");
			}
			if (this.fool != null) {
				double s = t / 20.0;
				boolean table = hall.table();
				int vaults = table && !this.onBoard ? LEAPS - VAULTS : LEAPS;
				if (t < vaults) {
					Place k = hall.court;
					// (along the carpet's edge and back, turning as he goes; behind a board's chairs there is only room to go up and down)
					double along = (table ? 0.8 : 1.2) * Math.sin(s * 0.9), over = table ? 0.0 : 0.5 * Math.sin(s * 1.3);
					Vec3 p = this.caper.add(k.fx * along - k.fz * over, 0.0, k.fz * along + k.fx * over);
					this.fool.x = p.x;
					this.fool.z = p.z;
					this.fool.yaw = (float)Math.toDegrees(s * 2.2);
				} else if (t < LEAPS) {
					// up onto the king's own board, between him and whoever watches
					if (t == vaults) {
						this.hopFrom = this.fool.at();
					}
					double v = (t - vaults + 1) / (double)VAULTS, ease = v * v * (3.0 - 2.0 * v);
					this.fool.x = Mth.lerp(ease, this.hopFrom.x, this.hop.x);
					this.fool.z = Mth.lerp(ease, this.hopFrom.z, this.hop.z);
					this.fool.y = Mth.lerp(Math.min(1.0, v * 1.6), this.hopFrom.y, this.hop.y) + 0.45 * Math.sin(Math.PI * Math.min(1.0, v * 1.6));
					this.fool.yaw = CityFolk.yawTo(hall.court.fx, hall.court.fz);
				} else {
					if (t == LEAPS) {
						// at whoever is watching: up and into the lens
						this.act(this.fool, "town_leap");
						double[] shot = this.flights.get(0).shot(this.to);
						this.leapFrom = this.fool.at();
						this.leapTo = new Vec3(this.f.origin.x + shot[0], this.f.origin.y + shot[1] - 1.25, this.f.origin.z + shot[2]);
					}
					double v = Math.min(1.0, (t - LEAPS) / (double)(this.to - LEAPS + 1));
					this.fool.x = Mth.lerp(v, this.leapFrom.x, this.leapTo.x);
					this.fool.z = Mth.lerp(v, this.leapFrom.z, this.leapTo.z);
					this.fool.y = Mth.lerp(v, this.leapFrom.y, this.leapTo.y) + 0.5 * Math.sin(Math.PI * v);
					this.fool.yaw = CityFolk.yawTo(this.leapTo.x - this.leapFrom.x, this.leapTo.z - this.leapFrom.z);
				}
			}
			this.walk();
		}

		@Override
		void leave() {
			super.leave();
			this.king = this.asked = this.asks = this.fool = null;
		}
	}
}
