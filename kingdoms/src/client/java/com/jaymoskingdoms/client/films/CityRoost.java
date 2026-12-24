package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.TeaserCity.Flight;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import com.jaymoskingdoms.dragons.BoreasDragon;
import com.jaymoskingdoms.dragons.DragonPart;
import com.jaymoskingdoms.dragons.Dragons;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The teaser's dragon: Boreas, the game's own at his true size, asleep on the keep's roof in the snow the year left, and
 * the one person who walks up to him and holds out a hand. He is on this screen only, like the snow.
 */
final class CityRoost extends Scene {
	/** How far round the hall's middle a roof for him is looked for, how big a flat he wants (half its width), and how much its top may rise or fall. */
	static final int LOOK = 22, FLAT = 3;
	static final double ROUGH = 1.0;
	/** Snow laid round him this far (blocks; less in low-end mode), the colours of winter turned this far (chunks), and flakes a tick at most. */
	static final int SNOW = 20, SNOW_LOW = 12, TURNED = 4, FLAKES = 7;
	/** Where his head lies from the middle of him, sat: ahead and up (blocks). */
	static final double HEAD_AHEAD = 2.7, HEAD_UP = 1.0;
	/** The tamer: comes from this far off, stops this far short of the head; when he stops and holds out his hand, and when the dragon turns its head to him and for how long (ticks into the shot). */
	static final double COMES_FROM = 6.5, STOPS = 1.5;
	static final int REACHES = 53, WAKES = 60, WAKES_FOR = 14;
	static final float WAKES_TURN = 28.0F;

	/** The middle of where he lies, the way he faces, and his right. */
	private Vec3 lies = Vec3.ZERO, faces = new Vec3(0.0, 0.0, 1.0), right = new Vec3(1.0, 0.0, 0.0);
	private @Nullable BoreasDragon dragon;
	private CityFolk.@Nullable Folk tamer;
	private float yaw;
	private final RandomSource random = RandomSource.create(61L);

	CityRoost(TeaserCity city) {
		super(city, TeaserCity.ROOST, TeaserCity.END);
		this.veilIn = this.veilOut = TeaserCity.WHITE;
		// (the white at the top of the vault's ladder, and the white of the day it comes out into)
		this.falls = 11.0F;
		this.lifts = 10.0F;
	}

	@Override
	List<Vec3> needs() {
		return List.of(TeaserCity.middle(this.city.hallMid), TeaserCity.middle(this.city.door));
	}

	@Override
	long hour() {
		return TeaserCity.EVENING;
	}

	private int top(int x, int z) {
		return this.f.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
	}

	private Vec3 head() {
		return this.lies.add(this.faces.scale(HEAD_AHEAD)).add(0.0, HEAD_UP, 0.0);
	}

	/** A point by his head: {@code ahead} of it the way he faces, {@code aside} to his right, {@code up}. */
	private Vec3 by(double ahead, double aside, double up) {
		return this.head().add(this.faces.scale(ahead)).add(this.right.scale(aside)).add(0.0, up, 0.0);
	}

	@Override
	void fit() {
		TeaserCity c = this.city;
		BlockPos h = c.hallMid;
		// the highest flat roof of the keep that has room for him
		double best = -1.0E9;
		int bx = h.getX(), bz = h.getZ(), by = this.top(bx, bz);
		for (int dx = -LOOK; dx <= LOOK; dx += 2) {
			for (int dz = -LOOK; dz <= LOOK; dz += 2) {
				int x = h.getX() + dx, z = h.getZ() + dz, y = this.top(x, z), rough = 0;
				for (int ax = -FLAT; ax <= FLAT; ax++) {
					for (int az = -FLAT; az <= FLAT; az++) {
						rough += Math.abs(this.top(x + ax, z + az) - y) > ROUGH ? 1 : 0;
					}
				}
				double score = y - rough * 1.5 - Math.hypot(dx, dz) * 0.12;
				if (score > best) {
					best = score;
					bx = x;
					bz = z;
					by = y;
				}
			}
		}
		this.lies = new Vec3(bx + 0.5, by, bz + 0.5);
		// he faces out over the city
		Vec3 bell = TeaserCity.middle(c.bell);
		double fx = bell.x - this.lies.x, fz = bell.z - this.lies.z, far = Math.max(1.0E-3, Math.hypot(fx, fz));
		this.faces = new Vec3(fx / far, 0.0, fz / far);
		this.right = new Vec3(-this.faces.z, 0.0, this.faces.x);
		this.yaw = CityFolk.yawTo(this.faces.x, this.faces.z);
		Flight last = this.flight(this.from, this.to);
		// up out of the white: the sky, down onto him asleep, in to his head as the hand comes, and past it out over the land
		last.key(this.from, this.lies.add(this.faces.scale(6.4)).add(this.right.scale(1.2)).add(0.0, 4.4, 0.0), this.lies.add(0.0, 9.0, 0.0), 60);
		last.key(this.from + 14, this.lies.add(this.faces.scale(6.6)).add(this.right.scale(1.0)).add(0.0, 4.0, 0.0), this.lies.add(0.0, 3.4, 0.0), 60);
		last.key(this.from + 30, this.lies.add(this.faces.scale(6.9)).add(this.right.scale(-0.4)).add(0.0, 2.5, 0.0), this.lies.add(0.0, 0.9, 0.0), 60);
		last.key(this.from + 52, this.by(3.3, 1.3, 0.9), this.by(-0.1, 0.0, 0.15), 60);
		last.key(this.from + 66, this.by(2.7, 1.5, 0.6), this.by(-0.4, 0.0, 0.1), 60);
		last.key(this.from + 75, this.by(2.5, 1.2, 0.6), this.by(-0.5, 0.0, 0.2), 60);
		last.key(this.to, this.by(0.9, -1.5, 1.0), this.by(-2.4, 1.6, 1.3), 60);
		last.flyOver(this.to + 1);
	}

	@Override
	void enter() {
		TeaserCity c = this.city;
		// winter on the keep: its colours, and snow on everything round him
		if (c.yearShown) {
			c.redraw(this.lies.x, this.lies.z, TURNED, Mth.floor(this.lies.y) - 48, Mth.floor(this.lies.y) + 32);
		}
		int snow = LoreFilmClient.lowEnd() ? SNOW_LOW : SNOW;
		for (int dx = -snow; dx <= snow; dx++) {
			for (int dz = -snow; dz <= snow; dz++) {
				if (dx * dx + dz * dz <= snow * snow) {
					CitySeasons.snow(this, Mth.floor(this.lies.x) + dx, Mth.floor(this.lies.z) + dz);
				}
			}
		}
		BoreasDragon d = Dragons.BOREAS_DRAGON.create(this.f.level, EntitySpawnReason.LOAD);
		if (d != null) {
			d.setId(LoreFilmClient.propId());
			// (its parts are named by the server when it sends a dragon; this one never came from there)
			for (DragonPart part : d.parts()) {
				part.setId(LoreFilmClient.propId());
			}
			d.setNoGravity(true);
			double y = this.top(Mth.floor(this.lies.x), Mth.floor(this.lies.z));
			d.snapTo(this.lies.x, y, this.lies.z, this.yaw, 0.0F);
			d.yBodyRot = d.yBodyRotO = d.yHeadRot = d.yHeadRotO = this.yaw;
			d.sitAnim = d.sitAnimO = 1.0F;
			this.f.level.addEntity(d);
			this.f.props.add(d);
			this.props.add(d);
			this.dragon = d;
		}
		// his tamer, coming across the roof to his head
		Vec3 stops = c.standing(this.by(STOPS, 0.9, -HEAD_UP), this.lies.y, 3, 3), from = c.standing(this.by(COMES_FROM, 3.0, -HEAD_UP), this.lies.y, 4, 4);
		if (stops != null) {
			from = from != null ? from : stops.add(this.faces.scale(2.0));
			this.tamer = this.add(CityFolk.put(this, CityFolk.MEN[5] + "+wayfarer/silas", from, CityFolk.yawTo(stops.x - from.x, stops.z - from.z), 1.0F));
			if (this.tamer != null) {
				this.tamer.e.harness = new String[] {"fur_hood", "cloak::66523D"};
				this.tamer.e.cloth = 0x66523D;
				this.tamer.e.close = true;
				// (to be at the head when the hand goes out)
				this.tamer.go(from.distanceTo(stops) / Math.max(1.0, REACHES - 4.0), stops);
			}
		}
	}

	@Override
	void tick(int t) {
		int in = t - this.from;
		BoreasDragon d = this.dragon;
		if (d != null) {
			// held asleep where he lies; his head comes round to the hand
			float turn = WAKES_TURN * Mth.clamp((in - WAKES) / (float)WAKES_FOR, 0.0F, 1.0F);
			d.setPos(d.xo, d.yo, d.zo);
			d.setYRot(this.yaw);
			d.yBodyRotO = d.yBodyRot = this.yaw;
			d.yHeadRotO = d.yHeadRot;
			d.yHeadRot = this.yaw + turn;
			d.sitAnim = d.sitAnimO = 1.0F;
		}
		CityFolk.Folk man = this.tamer;
		if (man != null && in == REACHES) {
			Vec3 head = this.head();
			man.way = null;
			man.yaw = CityFolk.yawTo(head.x - man.x, head.z - man.z);
			this.act(man, "town_tame");
		}
		double[] shot = this.flights.get(0).shot(t);
		for (int n = 0; n < FLAKES; n++) {
			Vec3 p = new Vec3(this.f.origin.x + shot[0] + (this.random.nextDouble() - 0.5) * 22.0, this.f.origin.y + shot[1] + 2.0 + this.random.nextDouble() * 7.0,
				this.f.origin.z + shot[2] + (this.random.nextDouble() - 0.5) * 22.0);
			LoreFilmClient.particle(this.f, ParticleTypes.SNOWFLAKE, p, 0.05 + 0.03 * this.random.nextDouble(), -0.1 - 0.05 * this.random.nextDouble(), 0.03 * (this.random.nextDouble() - 0.5));
		}
		this.walk();
	}

	@Override
	void leave() {
		super.leave();
		this.dragon = null;
		this.tamer = null;
	}
}
