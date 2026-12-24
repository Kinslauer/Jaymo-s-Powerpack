package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.LoreFilmClient.Actor;
import com.jaymoskingdoms.client.films.LoreFilmClient.Film;
import com.jaymoskingdoms.client.films.LoreFilmClient.Flesh;
import com.jaymoskingdoms.client.films.LoreFilmClient.Role;
import com.jaymoskingdoms.client.films.TeaserCity.Scene;
import com.jaymoskingdoms.films.FilmActor;
import com.jaymoskingdoms.films.Moves;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people of the teaser's city: the film's own actor bodies with the pack's faces, in clothes from the wardrobe its
 * villagers are dressed from ({@link FilmGear}'s dressed skins), stood about their work or walked along the real
 * ground. The guards are the blue lion's, in the harness the men on the frozen field wear.
 */
final class CityFolk {
	/** Faces: the pack's twelve, and the game's own women. */
	static final String[] MEN = TeaserField.FACES;
	static final String[] WOMEN = {"minecraft:player/wide/alex", "minecraft:player/wide/makena", "minecraft:player/wide/noor", "minecraft:player/wide/sunny",
		"minecraft:player/wide/zuri"};
	/** The wardrobe: what the women of the street wear, and the men; and the dyes a lord's or a lady's clothes come in. */
	static final String[] HERS = {"agnes", "beatrix", "elspeth", "hazel", "linnet", "mabel", "margery", "maud", "rosamund", "rowena", "tansy", "wren"};
	static final String[] HIS = {"bertrand", "brennan", "corwin", "edmund", "gideon", "jory", "kit", "lambert", "odo", "piers", "silas", "aldous"};
	static final String[] DYES = {"blue", "yellow", "red", "green", "purple", "cyan", "magenta", "orange", "white", "light_blue", "brown", "lime", "gray", "pink"};
	/** How fast someone walks, and a child runs (blocks a tick). */
	static final double WALK = 0.07, RUN = 0.17;

	private CityFolk() {
	}

	/** Someone from the street, by number: every other one a woman. */
	static String anyone(int i) {
		return i % 2 == 0 ? MEN[(i / 2 * 5 + 1) % MEN.length] + "+wayfarer/" + HIS[(i / 2 * 7 + 2) % HIS.length]
			: WOMEN[(i / 2 * 3 + 1) % WOMEN.length] + "+wayfarer/" + HERS[(i / 2 * 5 + 3) % HERS.length];
	}

	/** One of the court, by number: a lord or a lady in the realm's dyes. */
	static String courtier(int i) {
		boolean lady = i % 2 == 1;
		return (lady ? WOMEN[(i / 2 * 2 + 2) % WOMEN.length] : MEN[(i / 2 * 5 + 3) % MEN.length]) + (lady ? "+lady/" : "+lord/") + DYES[i % DYES.length] + "_" + (i * 3 % 4);
	}

	/** How far over or under where they set out a wanderer will go (blocks): up a kerb or a doorstep, not up a stair onto a scaffold or a wall. */
	static final double STRAY = 1.6;

	/** One of the city's people: the actor, where they are, the way they face, and their walk. */
	static final class Folk {
		final Actor a;
		final FilmActor e;
		double x, y, z;
		float yaw;
		/** Walking: where to (null: nowhere, or wherever the way is clear), how fast, and the way they go now. */
		@Nullable List<Vec3> way;
		double speed, hx, hz;
		boolean wanders;
		/** The height a wanderer set out at: they keep to within {@link #STRAY} of it. */
		double level;
		/** Left where the scene puts them every tick (a dancer on the ring, a fool in the air). */
		boolean led;

		Folk(Actor a, FilmActor e) {
			this.a = a;
			this.e = e;
		}

		Vec3 at() {
			return new Vec3(this.x, this.y, this.z);
		}

		/** Sets out along {@code way}, point after point. */
		void go(double speed, Vec3... way) {
			this.way = new ArrayList<>(List.of(way));
			this.speed = speed;
			this.wanders = false;
		}

		/** Walks on the way {@code hx, hz}, turning aside at whatever stops them. */
		void wander(double speed, double hx, double hz) {
			double far = Math.max(1.0E-3, Math.hypot(hx, hz));
			this.hx = hx / far;
			this.hz = hz / far;
			this.speed = speed;
			this.wanders = true;
			this.level = this.y;
			this.way = null;
		}
	}

	/** Someone new in {@code scene}, stood with their feet at {@code feet}; null if the game can't make them. */
	static @Nullable Folk put(Scene scene, String skin, Vec3 feet, float yaw, float size, String main, String off) {
		Film f = scene.f;
		// (the engine's own measure of where they are: ahead and aside of where the film began)
		float ahead = (float)((feet.x - f.origin.x) * f.fwd.x + (feet.z - f.origin.z) * f.fwd.z), aside = (float)((feet.x - f.origin.x) * f.right.x + (feet.z - f.origin.z) * f.right.z);
		Actor a = LoreFilmClient.cast(f, new FilmTape.Cast(0, skin, FilmActor.WIDE, 0, false, Role.MAGE.ordinal(), Flesh.MAN.ordinal(), false, main, off,
			new float[] {ahead, aside, 0.0F, 0.0F, size}));
		if (a == null || !(a.e instanceof FilmActor e)) {
			return null;
		}
		a.scripted = true;
		e.still = Moves.IDLE;
		e.moving = Moves.WALK;
		Folk p = new Folk(a, e);
		p.x = feet.x;
		p.y = feet.y;
		p.z = feet.z;
		p.yaw = yaw;
		e.snapTo(p.x, p.y, p.z, yaw, 0.0F);
		e.yBodyRotO = e.yHeadRotO = yaw;
		set(p);
		scene.cast.add(a);
		return p;
	}

	static @Nullable Folk put(Scene scene, String skin, Vec3 feet, float yaw, float size) {
		return put(scene, skin, feet, yaw, size, "", "");
	}

	/** One of the blue lion's guards: mail, the tabard with the lion, a helm, a spear grounded at his side. */
	static @Nullable Folk guard(Scene scene, int kit, Vec3 feet, float yaw) {
		Folk p = put(scene, MEN[kit * 5 % MEN.length], feet, yaw, 0.98F + 0.01F * (kit % 4), TeaserField.SPEAR, "");
		if (p == null) {
			return null;
		}
		List<String> worn = new ArrayList<>(List.of("mail_chausses", "mail_hauberk", "tabard::" + TeaserField.BLUE, "tabard:tabard_arms_0:" + TeaserField.GOLD + ":1.006",
			kit % 3 == 0 ? "mail_coif" : "mail_skirt", TeaserField.HELMS[kit % TeaserField.HELMS.length]));
		worn.addAll(List.of(TeaserField.MORE[kit % TeaserField.MORE.length]));
		p.e.harness = worn.toArray(String[]::new);
		p.e.close = true;
		return p;
	}

	/** Puts {@code p}'s body where they are. */
	static void set(Folk p) {
		p.e.setPos(p.x, p.y, p.z);
		p.e.setYRot(p.yaw);
		p.e.setYHeadRot(p.yaw);
		p.e.setYBodyRot(p.yaw);
	}

	static float yawTo(double dx, double dz) {
		return (float)Math.toDegrees(Math.atan2(-dx, dz));
	}

	/** One tick of {@code p}'s walk over the city's real ground. */
	static void step(TeaserCity city, Folk p) {
		if (p.led) {
			set(p);
			return;
		}
		if (p.way != null && !p.way.isEmpty()) {
			Vec3 to = p.way.get(0);
			double dx = to.x - p.x, dz = to.z - p.z, far = Math.hypot(dx, dz);
			if (far <= p.speed) {
				p.way.remove(0);
			} else {
				p.hx = dx / far;
				p.hz = dz / far;
				move(city, p, false);
			}
		} else if (p.wanders) {
			move(city, p, true);
		}
		set(p);
	}

	private static void move(TeaserCity city, Folk p, boolean turns) {
		double nx = p.x + p.hx * p.speed, nz = p.z + p.hz * p.speed, feet = city.footing(nx + p.hx * 0.3, nz + p.hz * 0.3, p.y, 1);
		if (Double.isNaN(feet) || Math.abs(feet - p.y) > 1.05 || turns && Math.abs(feet - p.level) > STRAY) {
			if (!turns) {
				// (a way laid for them goes on: over whatever it is, at the height they have)
				feet = p.y;
			} else {
				// aside, the first way that is clear, by the right hand and then the left
				for (int i = 1; i <= 6; i++) {
					double turn = Math.toRadians(35.0 * ((i + 1) / 2) * (i % 2 == 0 ? -1 : 1));
					double hx = p.hx * Math.cos(turn) - p.hz * Math.sin(turn), hz = p.hx * Math.sin(turn) + p.hz * Math.cos(turn);
					double there = city.footing(p.x + hx * (p.speed + 0.3), p.z + hz * (p.speed + 0.3), p.y, 1);
					if (!Double.isNaN(there) && Math.abs(there - p.y) <= 1.05 && Math.abs(there - p.level) <= STRAY) {
						p.hx = hx;
						p.hz = hz;
						break;
					}
				}
				p.yaw = Mth.rotLerp(0.3F, p.yaw, yawTo(p.hx, p.hz));
				return;
			}
		}
		p.x = nx;
		p.z = nz;
		// (a step up or down is taken over a few ticks, not at once)
		p.y += Mth.clamp(feet - p.y, -0.25, 0.25);
		p.yaw = Mth.rotLerp(0.3F, p.yaw, yawTo(p.hx, p.hz));
	}
}
