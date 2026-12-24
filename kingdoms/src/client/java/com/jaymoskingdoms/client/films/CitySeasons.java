package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Place;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import com.jaymoskingdoms.films.Moves;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * The teaser's year: one walk down a street of the capital while spring, summer, autumn and winter pass over it. Each
 * season sets off from the lens and runs away down the street: the game's own colours of leaf and grass for that part of
 * the year (Kitchen's {@code SeasonTints}, shown on this screen only), pumpkins on the stoops and leaves coming down in
 * autumn, and in winter the snow lying where the game's own would, flakes in the air, and furs and cloaks on everyone
 * the cold has reached. Nothing in the world changes: the day, the weather and every block stay as they were.
 */
final class CitySeasons extends Scene {
	/** When (ticks into the shot) summer, autumn and winter set off, and the parts of the game's year shown (season * 3 + part): early spring, high summer, mid autumn, midwinter. */
	static final int[] TURNS = {23, 52, 80};
	static final int[] YEAR = {0, 4, 7, 10};
	/** How far round the street the seasons' colours are turned (chunks), and how far up and down from it (blocks); less in low-end mode. */
	static final int TURNED = 8, TURNED_LOW = 5, TURNED_UNDER = 24, TURNED_OVER = 72;
	/** Snow: how far either side of the street it is laid (blocks; less in low-end mode), how far before and past the camera's walk, and the most columns a tick. */
	static final int SNOW_WIDE = 16, SNOW_WIDE_LOW = 9, SNOW_BEFORE = 8, SNOW_PAST = 40, SNOW_COLUMNS = 220;
	/** Leaves and flakes made in a tick, at most (the engine halves them in low-end mode), in the box they fall through ahead of the lens. */
	static final int LEAVES = 3, FLAKES = 9;
	static final double FALL_AHEAD = 26.0, FALL_ASIDE = 9.0, FALL_UNDER = 3.0, FALL_OVER = 9.0;
	/** The colours of the game's autumn (the three parts of it in {@code SeasonTints}), for the leaves that come down. */
	static final int[] RUST = {0xD9A23A, 0xD0742C, 0xA8502A};
	/** The people of the street, the children who run down it, the lion's standards along it, and the pumpkins set out in autumn. */
	static final int WALKERS = 34, CHILDREN = 3, STATIONS = 4, PUMPKINS = 6;
	static final String[] CLOAKS = {"733329", "384D6B", "4D573D", "66523D"};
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

	/**
	 * The street's own level {@code d} blocks down it: followed out from where it starts a step at a time, so that a roof,
	 * a stair head or a scaffold standing over it further on is not taken for the street.
	 */
	private double level(double d) {
		Place s = this.street;
		double y = s.y;
		for (int i = 1, n = (int)Math.abs(d), way = d < 0.0 ? -1 : 1; i <= n; i++) {
			Vec3 p = s.at(i * way, 0.0, 0.0);
			double there = this.city.footing(p.x, p.z, y, 1);
			if (!Double.isNaN(there) && Math.abs(there - y) <= 1.05) {
				y = there;
			}
		}
		return y;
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

	/** How far ahead of where the lens was when it set off a season's front is, {@code seconds} later (blocks): it leaves at a walk and runs. */
	static double front(double seconds) {
		return seconds < 0.0 ? -1.0E9 : 1.0 + 12.0 * seconds + 34.0 * seconds * seconds;
	}

	private final RandomSource random = RandomSource.create(90L);
	/** The chunk columns round the street by how far along it they lie, and how many of them each season has turned. */
	private final List<double[]> columns = new ArrayList<>();
	private final int[] turned = new int[TURNS.length];
	/** Where along the street the lens was when each season set off. */
	private final double[] setOff = new double[TURNS.length];
	/** How far along the street the snow has been laid. */
	private int snowed = Integer.MIN_VALUE;
	/** The autumn's pumpkins: where, and whether each is out. */
	private final List<BlockPos> pumpkins = new ArrayList<>();
	private final List<Boolean> out = new ArrayList<>();
	/** Whose winter things are on. */
	private final List<CityFolk.Folk> walkers = new ArrayList<>();
	private final List<Boolean> wrapped = new ArrayList<>();

	private double along(double x, double z) {
		return (x - this.street.x) * this.street.fx + (z - this.street.z) * this.street.fz;
	}

	@Override
	void enter() {
		TeaserCity c = this.city;
		Place s = this.street;
		double walk = Math.min(WALK, this.runs - 3.0), k = walk / WALK;
		RandomSource r = this.random;
		// spring, under the white the shot comes in by: everything round the street drawn again in its colours
		int far = LoreFilmClient.lowEnd() ? TURNED_LOW : TURNED, cx = Mth.floor(s.x) >> 4, cz = Mth.floor(s.z) >> 4;
		far = Math.min(far, Minecraft.getInstance().options.getEffectiveRenderDistance());
		for (int dx = -far; dx <= far; dx++) {
			for (int dz = -far; dz <= far; dz++) {
				this.columns.add(new double[] {cx + dx, cz + dz, this.along((cx + dx) * 16 + 8.0, (cz + dz) * 16 + 8.0)});
			}
		}
		this.columns.sort(Comparator.comparingDouble(col -> col[2]));
		TeaserCity.year(YEAR[0]);
		c.yearShown = true;
		for (double[] col : this.columns) {
			this.redraw(col);
		}
		// the street's people, down both its sides, going about their day all year
		int n = Scene.many(WALKERS);
		for (int i = 0; i < n; i++) {
			int side = i % 2 == 1 ? 1 : -1, way = r.nextBoolean() ? 1 : -1;
			double d = (-2.5 + (i / 2) * 4.4 * WALKERS / n + (r.nextDouble() - 0.5) * 2.8) * k, aside = side * (1.2 + r.nextDouble() * 2.3);
			// (on the street's own level: a stair head or a stall's roof is standing room too, and nobody should be up there)
			Vec3 about = s.at(d, aside, 0.0), feet = c.standing(about, this.level(d), 2, 2);
			if (feet == null) {
				continue;
			}
			boolean carries = i % 4 == 2;
			CityFolk.Folk w = this.add(CityFolk.put(this, CityFolk.anyone(i + 3), feet, s.yaw(way, 0.0), 0.93F + 0.033F * (i % 4), carries ? CityDawn.Market.CARRIED[i / 4 % CityDawn.Market.CARRIED.length] : "", ""));
			if (w == null) {
				continue;
			}
			w.wander(CityFolk.WALK * (0.8 + 0.35 * r.nextDouble()), s.fx * way, s.fz * way);
			if (carries) {
				this.act(w, "town_carry");
			}
			this.walkers.add(w);
			this.wrapped.add(false);
		}
		// children, running down it ahead of the lens
		for (int i = 0; i < Scene.many(CHILDREN); i++) {
			Vec3 from = c.along(s, (5.5 + i * 1.3) * k, 1.4, 0.0);
			CityFolk.Folk child = this.add(CityFolk.put(this, CityFolk.WOMEN[i % 5] + "+wayfarer/" + new String[] {"kit", "hazel", "jory"}[i % 3], from, s.yaw(1.0, -0.3), 0.62F));
			if (child != null) {
				child.e.moving = Moves.RUN;
				child.go(CityFolk.RUN * 1.25, c.along(s, 13.5 * k, -1.2, 0.0), c.along(s, 21.5 * k, 1.2, 0.0), c.along(s, 29.5 * k, -1.0, 0.0), c.along(s, 37.5 * k, 1.5, 0.0), c.along(s, 51.5 * k, -2.0, 0.0));
				this.walkers.add(child);
				this.wrapped.add(false);
			}
		}
		// the lion's standards down both sides, and where the autumn's pumpkins will sit
		for (int i = 0; i < STATIONS; i++) {
			for (int side = -1; side <= 1; side += 2) {
				Vec3 about = s.at((6.5 + i * 11.0) * k, side * 4.6, 0.0), feet = c.standing(about, this.level((6.5 + i * 11.0) * k), 2, 2);
				if (feet != null) {
					this.standard(feet, s.yaw(-1.0, 0.0), 3.4F);
				}
			}
		}
		double[][] stoops = {{10.5, -3.9}, {16.5, 3.8}, {22.5, -3.8}, {28.5, 3.9}, {33.5, -3.9}, {10.9, 3.4}};
		for (int i = 0; i < Math.min(PUMPKINS, stoops.length); i++) {
			Vec3 about = s.at(stoops[i][0] * k, stoops[i][1], 0.0), feet = c.standing(about, this.level(stoops[i][0] * k), 1, 2);
			if (feet != null) {
				this.pumpkins.add(BlockPos.containing(feet.x, feet.y + 0.01, feet.z));
				this.out.add(false);
			}
		}
	}

	/** Has the chunks of the column {@code col} near the street's height drawn again, in whatever colours the year now shows. */
	private void redraw(double[] col) {
		int low = Math.max(this.f.level.getMinY(), Mth.floor(this.street.y) - TURNED_UNDER) >> 4, high = Mth.floor(this.street.y + TURNED_OVER) >> 4;
		for (int y = low; y <= high; y++) {
			Minecraft.getInstance().levelExtractor.setSectionDirty((int)col[0], y, (int)col[1]);
		}
	}

	/** Snow on the column {@code x, z} for as long as {@code scene} lasts: a layer where the game's own would lie, on whatever is uppermost there and has a whole top, or is leaves. */
	static void snow(Scene scene, int x, int z) {
		TeaserCity c = scene.city;
		int top = scene.f.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
		BlockState under = c.state(x, top - 1, z);
		boolean bears = under.is(BlockTags.LEAVES) || under.isFaceSturdy(scene.f.level, new BlockPos(x, top - 1, z), Direction.UP);
		if (!c.state(x, top, z).isAir() || !bears || under.is(Blocks.SNOW) || under.is(BlockTags.ICE) || !under.getFluidState().isEmpty()) {
			return;
		}
		scene.lend(x, top, z, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 1 + (x * 31 + z * 17 & 7) / 6));
	}

	@Override
	void tick(int t) {
		TeaserCity c = this.city;
		Place s = this.street;
		int in = t - this.from;
		double[] shot = this.flights.get(0).shot(t);
		Vec3 eye = new Vec3(this.f.origin.x + shot[0], this.f.origin.y + shot[1], this.f.origin.z + shot[2]);
		double lens = this.along(eye.x, eye.z);
		for (int i = 0; i < TURNS.length; i++) {
			if (in == TURNS[i]) {
				this.setOff[i] = lens;
				TeaserCity.year(YEAR[i + 1]);
			}
			if (in < TURNS[i]) {
				continue;
			}
			double reached = this.setOff[i] + front((in - TURNS[i]) / 20.0);
			// the land's colours, chunk by chunk as the season reaches each
			while (this.turned[i] < this.columns.size() && this.columns.get(this.turned[i])[2] - 8.0 <= reached) {
				this.redraw(this.columns.get(this.turned[i]++));
			}
			if (i == 1 || i == 2) {
				// pumpkins out on the stoops for the autumn, and in again before the snow
				for (int n = 0; n < this.pumpkins.size(); n++) {
					BlockPos at = this.pumpkins.get(n);
					if (this.along(at.getX() + 0.5, at.getZ() + 0.5) <= reached && this.out.get(n) == (i == 2)) {
						this.out.set(n, i == 1);
						if (i == 1 && c.state(at.getX(), at.getY(), at.getZ()).isAir()) {
							this.lend(at.getX(), at.getY(), at.getZ(), Blocks.PUMPKIN.defaultBlockState());
						} else if (i == 2) {
							this.unlend(at);
						}
					}
				}
			}
			if (i == 2) {
				// the snow, row by row across the street; and everyone it reaches is in furs
				int wide = LoreFilmClient.lowEnd() ? SNOW_WIDE_LOW : SNOW_WIDE, last = (int)Math.min(reached, Math.min(WALK, this.runs) + SNOW_PAST), laid = 0;
				this.snowed = Math.max(this.snowed, -SNOW_BEFORE - 1);
				while (this.snowed < last && laid < SNOW_COLUMNS) {
					this.snowed++;
					for (double aside = -wide; aside <= wide; aside += 0.7) {
						Vec3 p = s.at(this.snowed, aside, 0.0);
						snow(this, Mth.floor(p.x), Mth.floor(p.z));
						laid++;
					}
				}
				for (int n = 0; n < this.walkers.size(); n++) {
					CityFolk.Folk w = this.walkers.get(n);
					if (!this.wrapped.get(n) && this.along(w.x, w.z) <= reached) {
						this.wrapped.set(n, true);
						List<String> worn = new ArrayList<>(List.of(w.e.harness));
						worn.add(n % 2 == 0 ? "fur_hood" : "fur_hat");
						if (n % 3 != 0) {
							worn.add("cloak::" + CLOAKS[n % CLOAKS.length]);
							w.e.cloth = Integer.parseInt(CLOAKS[n % CLOAKS.length], 16);
						}
						w.e.harness = worn.toArray(String[]::new);
					}
				}
			}
		}
		// what comes down: the autumn's leaves, then the snow, wherever ahead of the lens their season has reached
		boolean autumn = in >= TURNS[1] && in < TURNS[2] + 30, winter = in >= TURNS[2];
		double ahead = winter ? this.setOff[2] + front((in - TURNS[2]) / 20.0) - lens : autumn ? this.setOff[1] + front((in - TURNS[1]) / 20.0) - lens : 0.0;
		for (int n = 0; n < (winter ? FLAKES : autumn ? LEAVES : 0); n++) {
			double d = 1.0 + this.random.nextDouble() * Math.min(FALL_AHEAD, Math.max(2.0, ahead)), aside = (this.random.nextDouble() - 0.5) * 2.0 * FALL_ASIDE;
			Vec3 p = s.at(lens + d, aside, 0.0);
			double y = eye.y + FALL_UNDER + this.random.nextDouble() * (FALL_OVER - FALL_UNDER);
			if (winter) {
				LoreFilmClient.particle(this.f, ParticleTypes.SNOWFLAKE, new Vec3(p.x, y, p.z), 0.04 + 0.03 * this.random.nextDouble(), -0.09 - 0.05 * this.random.nextDouble(), 0.03 * (this.random.nextDouble() - 0.5));
			} else {
				LoreFilmClient.particle(this.f, ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, ARGB.opaque(RUST[n % RUST.length])), new Vec3(p.x, y, p.z), 0.0, 0.0, 0.0);
			}
		}
		this.walk();
	}

	@Override
	void leave() {
		super.leave();
		this.walkers.clear();
		this.wrapped.clear();
		this.pumpkins.clear();
		this.out.clear();
		// (the year stays at midwinter on this screen until the film is over: the dragon sleeps in this snow)
	}
}
