package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Place;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.films.Moves;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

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

	/** The ring that dances round the fire and how fast it goes round (radians a tick); those inside it, cheering, going the other way; the children's run outside it. */
	static final double RING = 3.9, RING_TURN = 0.0275, INNER = 2.35, INNER_TURN = 0.04, RUN = 5.8, RUN_TURN = 0.031;
	/** The drum's beat (ticks), and how long a rocket climbs. */
	static final int BEAT = 10, CLIMB = 22;
	/**
	 * The rockets: when each bursts (ticks into the shot), then where: to the side of the line from the fire to the keep,
	 * over the fire's ground, and beyond the fire. (The drawn film's, brought in to half the distance: the game's bursts
	 * are a dozen blocks across, and further off they are specks.) Then its two colours and its shape.
	 */
	static final double[][] ROCKETS = {{44, -8, 27, 42}, {58, 7.5, 32, 46}, {68, -1, 25, 40}, {77, -15, 33, 48}, {86, 15.5, 27, 41}, {94, 1, 35, 44}, {105, -6, 30, 36},
		{114, 4, 31, 30}};
	static final int BLUE = 0x3C44AA, GOLD = 0xFED83D, PALE = 0xF9FFFE;
	static final int[][] DRESS = {{GOLD, BLUE, 0}, {BLUE, GOLD, 0}, {GOLD, PALE, 1}, {BLUE, PALE, 0}, {GOLD, BLUE, 2}, {BLUE, GOLD, 0}, {GOLD, BLUE, 2}, {GOLD, BLUE, 0}};
	private final List<CityFolk.Folk> ring = new ArrayList<>(), inner = new ArrayList<>(), kids = new ArrayList<>();
	private CityFolk.@Nullable Folk drummer, fool;
	private Vec3 foolTo = Vec3.ZERO;

	@Override
	void enter() {
		TeaserCity c = this.city;
		Place o = this.fire;
		int x = Mth.floor(o.x), y = TeaserCity.cell(o.y), z = Mth.floor(o.z);
		// the bonfire, on this screen for the night: a log stood up and burning, four fires laid round it
		this.lend(x, y, z, Blocks.OAK_LOG.defaultBlockState());
		this.lend(x, y + 1, z, Blocks.FIRE.defaultBlockState());
		for (Direction d : Direction.Plane.HORIZONTAL) {
			double feet = c.footing(x + d.getStepX(), z + d.getStepZ(), y, 0);
			if (!Double.isNaN(feet) && Math.abs(feet - o.y) < 0.2) {
				this.lend(x + d.getStepX(), y, z + d.getStepZ(), Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.LIT, true));
			}
		}
		// the ring that dances round it, and those inside the ring
		for (int i = 0; i < Scene.many(13); i++) {
			CityFolk.Folk p = this.add(CityFolk.put(this, CityFolk.anyone(i + 3), o.at(RING, 0.0, 0.0), 0.0F, 0.94F + 0.03F * (i % 4)));
			if (p != null) {
				p.led = true;
				this.ring.add(p);
			}
		}
		for (int i = 0; i < Scene.many(6); i++) {
			CityFolk.Folk p = this.add(CityFolk.put(this, CityFolk.anyone(i + 30), o.at(INNER, 0.0, 0.0), 0.0F, 0.95F + 0.03F * (i % 3)));
			if (p != null) {
				p.led = true;
				this.inner.add(p);
				this.act(p, "town_cheer");
			}
		}
		// the town, watching: all round but where the camera stands
		RandomSource r = RandomSource.create(77L);
		String[] jobs = {"town_cheer", "town_clap", "town_clap", "town_dance", "town_talk"}, cups = {"minecraft:honey_bottle", "minecraft:bread", "minecraft:potion"};
		List<Vec3> stood = new ArrayList<>();
		for (int i = 0, made = 0; i < 58 && made < Scene.many(46); i++) {
			double a = r.nextDouble() * Math.PI * 2.0, far = 7.2 + r.nextDouble() * 5.3, turn = (r.nextDouble() - 0.5) * 0.8;
			if (Math.abs(Mth.wrapDegrees(Math.toDegrees(a) - 180.0)) < 34.0) {
				continue;
			}
			Vec3 p = c.standing(o.at(Math.cos(a) * far * 0.85, Math.sin(a) * far * 1.25, 0.0), o.y, 2, 1);
			boolean free = p != null && !c.roofed(Mth.floor(p.x), TeaserCity.cell(p.y), Mth.floor(p.z), 8);
			for (Vec3 other : stood) {
				free &= p != null && other.distanceTo(p) >= 1.1;
			}
			if (!free) {
				continue;
			}
			stood.add(p);
			double hx = o.x - p.x, hz = o.z - p.z;
			CityFolk.Folk w = this.add(CityFolk.put(this, CityFolk.anyone(i + 40), p, CityFolk.yawTo(hx, hz) + (float)Math.toDegrees(turn), 0.93F + 0.03F * (i % 4),
				i % 4 == 0 ? cups[i % 3] : "", ""));
			this.act(w, jobs[i % jobs.length]);
			made++;
		}
		// the children, running round outside the ring
		for (int i = 0; i < Scene.many(4); i++) {
			CityFolk.Folk child = this.add(CityFolk.put(this, CityFolk.WOMEN[i % CityFolk.WOMEN.length] + "+wayfarer/" + new String[] {"kit", "hazel", "jory"}[i % 3], o.at(RUN, 0.0, 0.0), 0.0F,
				0.62F));
			if (child != null) {
				child.e.moving = Moves.RUN;
				child.led = true;
				this.kids.add(child);
			}
		}
		// the drum and the horn, off to one side
		Vec3 drum = c.standing(o.at(-3.9, -7.1, 0.0), o.y, 2, 2), horn = c.standing(o.at(-2.1, -7.9, 0.0), o.y, 2, 2);
		if (drum != null) {
			this.drummer = this.add(CityFolk.put(this, CityFolk.MEN[3] + "+wayfarer/corwin", drum, CityFolk.yawTo(o.x - drum.x, o.z - drum.z), 1.0F));
			if (this.drummer != null) {
				this.drummer.e.drum = true;
			}
		}
		if (horn != null && (drum == null || horn.distanceTo(drum) > 1.0)) {
			this.act(this.add(CityFolk.put(this, CityFolk.MEN[8] + "+wayfarer/linnet", horn, CityFolk.yawTo(o.x - horn.x, o.z - horn.z), 1.0F, "minecraft:goat_horn", "")), "horn_blow");
			LoreFilmClient.sound(this.f, horn, SoundEvents.GOAT_HORN_SOUND_VARIANTS.get(1).value(), 1.0F, 0.7F);
		}
		// the fool, out of his leap: he lands running and joins them
		Vec3 lands = o.at(-8.2, 0.3, 0.0);
		this.foolTo = o.at(-5.1, -0.3, 0.0);
		this.fool = this.add(CityFolk.put(this, CityFolk.MEN[10], new Vec3(lands.x, c.footingNear(lands.x, lands.z, o.y), lands.z), o.yaw(1.0, 0.0), 0.96F));
		if (this.fool != null) {
			this.fool.e.harness = CityDawn.Court.MOTLEY;
			this.fool.e.close = true;
			this.fool.e.moving = Moves.RUN;
			this.fool.go(CityFolk.RUN, this.foolTo);
		}
		this.round(this.from);
	}

	/** Everyone who goes round the fire, where the film's tick {@code t} has them. */
	private void round(int t) {
		Place o = this.fire;
		double u = t - this.from;
		for (int i = 0; i < this.ring.size(); i++) {
			double a = i * Math.PI * 2.0 / this.ring.size() + u * RING_TURN;
			this.lead(this.ring.get(i), o.at(Math.cos(a) * RING, Math.sin(a) * RING, 0.0), o.yaw(-Math.sin(a) - 0.35 * Math.cos(a), Math.cos(a) - 0.35 * Math.sin(a)));
		}
		for (int i = 0; i < this.inner.size(); i++) {
			double a = i * Math.PI * 2.0 / this.inner.size() - u * INNER_TURN;
			this.lead(this.inner.get(i), o.at(Math.cos(a) * INNER, Math.sin(a) * INNER, 0.0), o.yaw(Math.sin(a), -Math.cos(a)));
		}
		for (int i = 0; i < this.kids.size(); i++) {
			double a = i * 1.7 + u * RUN_TURN;
			this.lead(this.kids.get(i), o.at(Math.cos(a) * RUN * 0.93, Math.sin(a) * RUN, 0.0), o.yaw(-Math.sin(a), Math.cos(a)));
		}
	}

	private void lead(CityFolk.Folk p, Vec3 to, float yaw) {
		double feet = this.city.footing(to.x, to.z, p.y, 1);
		p.x = to.x;
		p.z = to.z;
		p.y += Mth.clamp((Double.isNaN(feet) ? this.fire.y : feet) - p.y, -0.25, 0.25);
		p.yaw = yaw;
	}

	@Override
	void tick(int t) {
		Place o = this.fire;
		int u = t - this.from;
		this.round(t);
		for (int i = 0; i < this.ring.size(); i++) {
			// (the ring takes up the dance by twos, a step apart)
			if (u == 1 + (i % 2) * 9) {
				this.act(this.ring.get(i), "town_dance");
			}
		}
		if (this.fool != null && !this.fool.led && this.fool.way != null && this.fool.way.isEmpty()) {
			this.fool.led = true;
			this.act(this.fool, "town_caper");
		}
		if (this.fool != null && this.fool.led) {
			this.fool.yaw += 5.0F;
		}
		this.walk();
		if (this.drummer != null && u % BEAT == 0) {
			boolean right = u / BEAT % 2 == 0;
			this.act(this.drummer, right ? "drum_right" : "drum_left");
			SoundEvent stroke = BuiltInRegistries.SOUND_EVENT.getOptional(Identifier.fromNamespaceAndPath(JaymosKingdoms.MOD_ID, right ? "war_drum.heavy" : "war_drum.light")).orElse(null);
			if (stroke != null) {
				LoreFilmClient.sound(this.f, this.drummer.at(), stroke, 1.25F, 0.6F);
			}
		}
		// the fire: taller than its blocks, its sparks going up
		RandomSource r = this.f.level.getRandom();
		Vec3 top = new Vec3(o.x, TeaserCity.cell(o.y) + 1.4, o.z);
		for (int i = 0; i < 3; i++) {
			LoreFilmClient.particle(this.f, ParticleTypes.FLAME, top.add((r.nextDouble() - 0.5) * 0.9, r.nextDouble() * 0.8, (r.nextDouble() - 0.5) * 0.9), (r.nextDouble() - 0.5) * 0.02,
				0.06 + r.nextDouble() * 0.07, (r.nextDouble() - 0.5) * 0.02);
		}
		if (u % 5 == 0) {
			LoreFilmClient.particle(this.f, ParticleTypes.LAVA, top, 0.0, 0.0, 0.0);
			LoreFilmClient.particle(this.f, ParticleTypes.CAMPFIRE_COSY_SMOKE, top.add(0.0, 1.0, 0.0), (r.nextDouble() - 0.5) * 0.01, 0.05, (r.nextDouble() - 0.5) * 0.01);
		}
		// the rockets, over the keep: each climbs on its spark, and bursts in the lion's blue and gold
		for (int i = 0; i < ROCKETS.length; i++) {
			double[] k = ROCKETS[i];
			int at = (int)k[0];
			Vec3 burst = o.at(k[3], k[1], k[2]), from = o.at(k[3] + 3.0, k[1] * 0.8, 2.0);
			if (u >= at - CLIMB && u < at) {
				double v = 1.0 - Math.pow(1.0 - (u - (at - CLIMB)) / (double)CLIMB, 1.7);
				Vec3 p = from.lerp(burst, v);
				LoreFilmClient.particle(this.f, ParticleTypes.FIREWORK, p, (r.nextDouble() - 0.5) * 0.04, -0.05, (r.nextDouble() - 0.5) * 0.04);
				if (u == at - CLIMB) {
					LoreFilmClient.sound(this.f, o.at(6.0, 0.0, 2.0), SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.0F, 0.6F);
				}
			} else if (u == at) {
				int[] dress = DRESS[i];
				FireworkExplosion.Shape second = dress[2] == 1 ? FireworkExplosion.Shape.STAR : dress[2] == 2 ? FireworkExplosion.Shape.BURST : FireworkExplosion.Shape.SMALL_BALL;
				this.f.level.createFireworks(burst.x, burst.y, burst.z, 0.0, 0.0, 0.0, List.of(
					new FireworkExplosion(FireworkExplosion.Shape.LARGE_BALL, IntList.of(dress[0]), IntList.of(PALE), dress[2] == 2, true),
					new FireworkExplosion(second, IntList.of(dress[1]), IntList.of(), true, false)), true);
			}
		}
	}

	@Override
	void leave() {
		super.leave();
		this.ring.clear();
		this.inner.clear();
		this.kids.clear();
		this.drummer = this.fool = null;
	}
}
