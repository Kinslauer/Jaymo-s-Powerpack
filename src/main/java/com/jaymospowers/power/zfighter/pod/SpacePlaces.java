package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farwatch.hold.Fold;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.outer.OuterTrouble;
import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The places out in deep space that stay put (Andy's pick: "rock belts, wrecks, a raider hideout, trade stops that stay put"), in the
 * gaps between the worlds' ways round the sun, so none is ever swept up by one: rock belts holding one world's ores, two old
 * hulks to strip, the raiders' rock with its guard, and two trade stops ({@link SpaceStops}); and round the Black Reef, four worlds it
 * has put out, broken and dead, their insides there to be mined. What is taken from one stays taken for {@link #BACK_DAYS} days
 * ({@link #SPENT}, kept on deep space itself). A pilot who has been near one has it marked on the glass from then on
 * ({@link #KNOWN}), and can set course for it as for a world ({@link #COURSE} and its number).
 */
public final class SpacePlaces {
	// ---- tuning ----
	/** A course for place n is this and n (the worlds' indexes are all below it). */
	public static final int COURSE = 100;
	/** The course numbers of the worlds that are falling on ours ({@code incursion.Incursion}) are this and up ({@link #falling}). */
	public static final int FALLING = 300;
	/** The course number of the Parthenon ({@code parthenon.Parthenon}), while it's over one of the worlds. */
	public static final int STAR = 299;
	/** The course to a galaxy with nowhere in it named is this and its number. */
	public static final int GALAXIES = 500;
	/** A course for the Patrol's post by world n is this and n. */
	public static final int POSTS = 200;
	/** What is taken from a place comes back after this many days. */
	static final int BACK_DAYS = 8;
	private static final long DAY = 24000L;
	/** A belt's rocks: how many, how wide the belt lies and how thick it is (blocks, each way). */
	static final int BELT_ROCKS = 34;
	static final double BELT_WIDE = 260.0, BELT_THICK = 70.0;
	/** The raiders' rock: how many guard it (and how many are at the lost Wayfarer), and how far off it they circle. */
	static final int GUARDS = 4, LOOTERS = 2;
	static final double GUARD_OFF = 110.0;

	/** The pieces of a dead world: how many, and how far out from its middle they hang (times its own size), nearest and farthest. */
	static final int SHARDS = 42;
	static final double SHARDS_FROM = 1.35, SHARDS_TO = 2.7;

	/** What kind of place. */
	public enum Kind {
		BELT, HULK, HIDEOUT, STOP,
		/** The Tinkerer's first ship of blocks, long lost: a wreck to walk about in ({@link SpaceStops}), her star engine still in her, with raiders round her. */
		DERELICT,
		/** An end of the tear to the Far Shore ({@code farshore.FarShore}): flown into, not stopped at. */
		TEAR,
		/** An end of the Hollow ({@code hollow.Hollow}), the way to the Black Reef's galaxy and back: flown into. */
		HOLLOW,
		/** One of the worlds the Black Reef put out: a grey, broken ball with its pieces hanging round it, to be mined from a ship. */
		DEAD,
		/** The Farwatch's post at the Far Shore: a stop of theirs, in a lump of rock ({@link SpaceStops}). */
		WATCH,
		/** The fold the Farwatch's hold is hidden in ({@code farwatch.hold.Fold}): only a ship with a Waydial drive sees it, and it's flown into. */
		FOLD
	}

	/**
	 * One place: its lang key's end, how far round the sun and off it (degrees, blocks), how high, how big it is itself (blocks; a
	 * belt has no body), whose ores its rocks hold, and what it lies round: our sun, the Far Shore's, or the Black Reef.
	 */
	public record Place(Kind kind, String key, double angle, double off, double y, double r, int ore, Vec3 round) {
		Place(Kind kind, String key, double angle, double off, double y, double r, int ore) {
			this(kind, key, angle, off, y, r, ore, Vec3.ZERO);
		}

		/** One lying {@code at}, of {@code round}'s galaxy. */
		static Place at(Kind kind, String key, Vec3 at, Vec3 round) {
			Vec3 off = at.subtract(round);
			return new Place(kind, key, Math.toDegrees(Math.atan2(off.x, off.z)), Math.hypot(off.x, off.z), off.y, 0.0, ZFighterSpace.HOME_INDEX, round);
		}

		public Vec3 centre() {
			double a = Math.toRadians(this.angle);
			return this.round.add(Math.sin(a) * this.off, this.y, Math.cos(a) * this.off);
		}

		/** Whether it's built of blocks, with somewhere to set down and air to walk about in ({@link SpaceStops}). */
		boolean decked() {
			return this.kind == Kind.STOP || this.kind == Kind.DERELICT || this.kind == Kind.WATCH;
		}

		/** How near its middle a ship on its way there stops (blocks). */
		double stand() {
			return this.kind == Kind.TEAR || this.kind == Kind.HOLLOW || this.kind == Kind.FOLD ? 0.0 : this.kind == Kind.BELT ? 120.0 : this.r + (decked() ? 30.0 : 60.0);
		}
	}

	/** Never reorder: what is spent, known and set as a course goes by number. The gaps: 920 between Cinder's way and the moon's, 2160 between Rustfall's and Glacia's, and anywhere under home's. */
	public static final List<Place> ALL = List.of(
		new Place(Kind.BELT, "cinder_belt", 40.0, 920.0, -40.0, 0.0, ZFighterSpace.CINDER),
		new Place(Kind.BELT, "rust_belt", 200.0, 2160.0, 20.0, 0.0, ZFighterSpace.RUSTFALL),
		new Place(Kind.BELT, "frost_belt", 75.0, 2160.0, 300.0, 0.0, ZFighterSpace.GLACIA),
		new Place(Kind.HULK, "old_hauler", 300.0, 2160.0, -120.0, 14.0, ZFighterSpace.HOME_INDEX),
		new Place(Kind.HULK, "sun_hulk", 250.0, 600.0, -60.0, 14.0, ZFighterSpace.CINDER),
		new Place(Kind.HIDEOUT, "hideout", 140.0, 2160.0, -260.0, 40.0, ZFighterSpace.RUSTFALL),
		new Place(Kind.STOP, "halfway_stop", 10.0, 1800.0, -330.0, 28.0, ZFighterSpace.HOME_INDEX),
		new Place(Kind.STOP, "lamplight_stop", 215.0, 920.0, 60.0, 28.0, ZFighterSpace.CINDER),
		new Place(Kind.DERELICT, "first_wayfarer", 345.0, 2160.0, 80.0, 28.0, ZFighterSpace.HOME_INDEX),
		// (the tear's ends are where FarShore has them)
		new Place(Kind.TEAR, "far_tear", 90.0, FarShore.NEAR.x, FarShore.NEAR.y, 0.0, ZFighterSpace.HOME_INDEX),
		new Place(Kind.TEAR, "shore_tear", 270.0, FarShore.SUN.x - FarShore.FAR.x, FarShore.FAR.y, 0.0, ZFighterSpace.HOME_INDEX, FarShore.SUN),
		new Place(Kind.WATCH, "shore_watch", 262.0, 3180.0, 60.0, 28.0, ZFighterSpace.HOME_INDEX, FarShore.SUN),
		Place.at(Kind.HOLLOW, "hollow", Hollow.NEAR, Vec3.ZERO),
		Place.at(Kind.HOLLOW, "hollow_home", Hollow.FAR, Hollow.REEF),
		// (the other Overworlds' tears: each one's end here and its own, in OtherSun's order)
		Place.at(Kind.TEAR, "hush_tear", OtherSun.HUSH.near, Vec3.ZERO), Place.at(Kind.TEAR, "hush_home", OtherSun.HUSH.far, OtherSun.HUSH.sun),
		Place.at(Kind.TEAR, "wroth_tear", OtherSun.WROTH.near, Vec3.ZERO), Place.at(Kind.TEAR, "wroth_home", OtherSun.WROTH.far, OtherSun.WROTH.sun),
		Place.at(Kind.TEAR, "spared_tear", OtherSun.SPARED.near, Vec3.ZERO), Place.at(Kind.TEAR, "spared_home", OtherSun.SPARED.far, OtherSun.SPARED.sun),
		new Place(Kind.DEAD, "dead_ember", 35.0, 3900.0, 260.0, 120.0, ZFighterSpace.CINDER, Hollow.REEF),
		new Place(Kind.DEAD, "dead_rust", 118.0, 4700.0, -420.0, 150.0, ZFighterSpace.RUSTFALL, Hollow.REEF),
		new Place(Kind.DEAD, "dead_frost", 196.0, 5400.0, 340.0, 105.0, ZFighterSpace.GLACIA, Hollow.REEF),
		new Place(Kind.DEAD, "dead_twin", 318.0, 4300.0, -180.0, 135.0, ZFighterSpace.MOON, Hollow.REEF),
		Place.at(Kind.FOLD, "farwatch_fold", Fold.AT, Vec3.ZERO));
	/** Which of them the tear's two ends are, the post at the Far Shore, and the Hollow's two ends. */
	public static final int TEAR = 9, SHORE_TEAR = 10, SHORE_WATCH = 11, HOLLOW = 12, HOLLOW_HOME = 13;
	/** The first of the other Overworlds' tears, two for each; and all of them, a bit each: they're marked from the start. */
	public static final int OTHER_TEARS = 14, OTHERS_KNOWN = 0b111111 << OTHER_TEARS;

	/** The fold the Farwatch's hold is in. */
	public static final int FOLD = 24;

	/** The end of {@code other}'s tear on this side of it, or on its own. */
	public static int tear(OtherSun other, boolean theirs) {
		return OTHER_TEARS + other.ordinal() * 2 + (theirs ? 1 : 0);
	}

	/** Whether place {@code index} is an end of the Far Shore's own tear, which can close. */
	public static boolean farTear(int index) {
		return index == TEAR || index == SHORE_TEAR;
	}

	/** Whichever of them {@code gate} is: an end of the tear or of the Hollow, as {@link FarShore#toward} has the way go. */
	public static int gate(Vec3 gate) {
		for (OtherSun other : OtherSun.values()) {
			if (gate == other.near || gate == other.far) {
				return tear(other, gate == other.far);
			}
		}
		return gate == FarShore.NEAR ? TEAR : gate == FarShore.FAR ? SHORE_TEAR : gate == Hollow.NEAR ? HOLLOW : HOLLOW_HOME;
	}

	/** What has been taken from place {@code place}: which of its things, and since when (home's game time). */
	record Spent(int place, List<Integer> slots, long since) {
		static final Codec<Spent> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("place").forGetter(Spent::place),
			Codec.INT.listOf().fieldOf("slots").forGetter(Spent::slots),
			Codec.LONG.fieldOf("since").forGetter(Spent::since)).apply(i, Spent::new));
	}

	/** On deep space: what is spent. */
	static final AttachmentType<List<Spent>> SPENT = AttachmentRegistry.create(JaymosPowers.id("space_places_spent"), b -> b.persistent(Spent.CODEC.listOf()));
	/** On a player: the places they have been near, a bit for each. */
	static final AttachmentType<Integer> KNOWN = AttachmentRegistry.create(JaymosPowers.id("space_places_known"), b -> b.persistent(Codec.INT).copyOnDeath());

	private SpacePlaces() {
	}

	static void init() {
		// (loads the class, so both attachments are there before any world is)
	}

	/** Whether course {@code index} is a place rather than a world. */
	public static boolean is(int index) {
		return index >= COURSE && index < COURSE + ALL.size();
	}

	public static Place at(int index) {
		return ALL.get(index - COURSE);
	}

	/** The course to the one that's falling on {@code world}. */
	public static int falling(int world) {
		return FALLING + world - Incursion.NONE;
	}

	/** Whether course {@code index} is to a falling world. */
	public static boolean falls(int index) {
		return index >= FALLING && index < GALAXIES;
	}

	/** The galaxy course {@code index} goes to, with nowhere in it named, or null. */
	public static @Nullable Galaxy galaxy(int index) {
		return index >= GALAXIES && index < GALAXIES + Galaxy.values().length ? Galaxy.values()[index - GALAXIES] : null;
	}

	/** The course to {@code galaxy} itself: in past its edge, no further. */
	public static int course(Galaxy galaxy) {
		return GALAXIES + galaxy.ordinal();
	}

	/** The world that the one course {@code index} goes to is falling on. */
	public static int under(int index) {
		return index - FALLING + Incursion.NONE;
	}

	/** Whether course {@code index} is a Patrol post. */
	public static boolean post(int index) {
		return index >= POSTS && index < STAR;
	}

	/** Whether course {@code index} is somewhere a ship docks: a post or a trade stop. */
	public static boolean docks(int index) {
		return post(index) || is(index) && at(index).decked();
	}

	/** The middle of course {@code index}: a world, a place or a post (null for a world that isn't out there). */
	public static @Nullable Vec3 centre(int index) {
		Galaxy galaxy = galaxy(index);
		return OuterTrouble.is(index) ? OuterTrouble.centre(index) : galaxy != null ? galaxy.centre() : index == STAR ? Parthenon.centre(Parthenon.now()) : falls(index) ? Incursion.centre(Incursion.now(under(index))) : post(index) ? PodSpace.postAt(index - POSTS) : is(index) ? at(index).centre() : SpaceFlight.centre(index);
	}

	/** Whether there's nothing at course {@code index} to land on or dock with: the ship comes near and stops. */
	public static boolean only(int index) {
		return is(index) || galaxy(index) != null || OuterTrouble.is(index);
	}

	/** How big some trouble is (a ship, about). */
	private static final double TROUBLE_R = 14.0;

	/** How big course {@code index} is, itself (blocks). */
	public static double size(int index) {
		return OuterTrouble.is(index) ? TROUBLE_R : index == STAR ? Parthenon.now().radius() : falls(index) ? Incursion.now(under(index)).radius() : post(index) ? PodSpace.POST_R : is(index) ? at(index).r() : SpaceFlight.size(index);
	}

	/** How far from its middle course {@code index} is reached (blocks): a world's air, or as near anything else as a ship stops. */
	static double reach(int index) {
		return OuterTrouble.is(index) ? TROUBLE_R * 2.0 : galaxy(index) != null ? Galaxy.EDGE - 900.0 : post(index) ? PodSpace.POST_R + 25.0 : is(index) ? at(index).stand() : SpaceFlight.size(index);
	}

	/** The places {@code player} has marked on the glass, a bit each: those they've been near, and the ways out that anyone can see. */
	public static int known(ServerPlayer player) {
		int all = (player.isCreative() ? (1 << ALL.size()) - 1 : player.getAttachedOrElse(KNOWN, 0) | OTHERS_KNOWN) & ~(1 << FOLD);
		return FarShore.open() ? all : all & ~(1 << TEAR | 1 << SHORE_TEAR);
	}

	/** The same, for {@code player} in a ship with a Waydial drive ({@code drive}) or without: nothing else shows the fold. */
	public static int known(ServerPlayer player, boolean drive) {
		return drive ? known(player) | 1 << FOLD : known(player);
	}

	/** Whether course {@code index} is the fold. */
	public static boolean fold(int index) {
		return index == COURSE + FOLD;
	}

	/** Whether course {@code index} is a place that {@code player} knows of. */
	public static boolean knows(ServerPlayer player, int index) {
		return is(index) && (known(player) & 1 << index - COURSE) != 0;
	}

	/** {@code player} has it marked on the glass from now on. */
	public static void know(ServerPlayer player, int place) {
		player.setAttached(KNOWN, player.getAttachedOrElse(KNOWN, 0) | 1 << place);
	}

	// ---------------------------------------------------------------- what is there

	/** What has gone from place {@code place} and isn't back yet. */
	private static List<Integer> spent(ServerLevel space, int place) {
		long now = space.getServer().overworld().getGameTime();
		for (Spent spent : space.getAttachedOrElse(SPENT, List.of())) {
			if (spent.place() == place && now - spent.since() < BACK_DAYS * DAY) {
				return spent.slots();
			}
		}
		return List.of();
	}

	/** Thing {@code slot} of place {@code place} is gone: it comes back with all the rest, some days after the first of them went. */
	static void spend(ServerLevel space, int place, int slot) {
		long now = space.getServer().overworld().getGameTime();
		List<Integer> slots = new ArrayList<>(spent(space, place));
		if (slots.contains(slot)) {
			return;
		}
		long since = now;
		List<Spent> all = new ArrayList<>();
		for (Spent spent : space.getAttachedOrElse(SPENT, List.of())) {
			if (spent.place() != place) {
				all.add(spent);
			} else if (!slots.isEmpty()) {
				since = spent.since();
			}
		}
		slots.add(slot);
		all.add(new Spent(place, List.copyOf(slots), since));
		space.setAttached(SPENT, List.copyOf(all));
	}

	/** Everything at place {@code index} that hasn't been taken, put out in {@code field}. A belt's rocks lie the same way every time. */
	static void fill(SpaceField field, ServerLevel space, int index) {
		Place place = ALL.get(index);
		Vec3 centre = place.centre();
		List<Integer> gone = spent(space, index);
		RandomSource random = RandomSource.create(space.getSeed() ^ 0x5370616365L * (index + 1));
		switch (place.kind()) {
			case BELT -> {
				Vec3 out = new Vec3(centre.x, 0.0, centre.z).normalize(), round = new Vec3(-out.z, 0.0, out.x);
				for (int i = 0; i < BELT_ROCKS; i++) {
					// a stretch of a ring round the sun, thickest in the middle
					double along = (random.nextDouble() + random.nextDouble() - 1.0) * BELT_WIDE, across = (random.nextDouble() + random.nextDouble() - 1.0) * BELT_WIDE * 0.35;
					double up = (random.nextDouble() + random.nextDouble() - 1.0) * BELT_THICK;
					// (a few great ones among them)
					double r = PodSpace.ROCK_R_MIN + Math.pow(random.nextDouble(), 2.0) * (PodSpace.ROCK_R_MAX * 1.7 - PodSpace.ROCK_R_MIN);
					if (gone.contains(i)) {
						continue;
					}
					Vec3 at = centre.add(round.scale(along)).add(out.scale(across - along * along / (2.0 * place.off()))).add(0.0, up, 0.0);
					SpaceBody rock = field.rock(at, r, place.ore());
					rock.place = index;
					rock.slot = i;
				}
			}
			case DEAD -> {
				for (int i = 0; i < SHARDS; i++) {
					// (all round it, most of them near, flung off the side it broke open on)
					double turn = random.nextDouble() * Math.PI * 2.0, up = random.nextDouble() * 1.6 - 0.8, out = Mth.lerp(random.nextDouble() * random.nextDouble(), SHARDS_FROM, SHARDS_TO) * place.r();
					double r = PodSpace.ROCK_R_MIN + Math.pow(random.nextDouble(), 1.6) * (PodSpace.ROCK_R_MAX * 1.9 - PodSpace.ROCK_R_MIN), flat = Math.sqrt(1.0 - up * up);
					if (gone.contains(i)) {
						continue;
					}
					SpaceBody rock = field.rock(centre.add(Math.cos(turn) * flat * out, up * out, Math.sin(turn) * flat * out), r, place.ore());
					rock.place = index;
					rock.slot = i;
				}
			}
			case HULK -> {
				SpaceBody hulk = field.add(PodFlight.WRECK, centre.x, centre.y, centre.z, place.r());
				hulk.look = SpaceSignals.LOOK_HULK;
				hulk.place = index;
				hulk.slot = 0;
				hulk.maxHp = hulk.hp = 1.0;
				hulk.done = gone.contains(0);
			}
			case TEAR, HOLLOW, FOLD, STOP, WATCH -> {
				// (nothing loose there: a stop is built of blocks, SpaceStops)
			}
			case HIDEOUT, DERELICT -> {
				if (gone.contains(0)) {
					return;
				}
				int guards = place.kind() == Kind.DERELICT ? LOOTERS : GUARDS;
				for (int i = 0; i < guards; i++) {
					double a = Math.PI * 2.0 * i / guards;
					SpaceBody guard = field.raider(centre.add(Math.cos(a) * GUARD_OFF, 0.0, Math.sin(a) * GUARD_OFF), i == 0);
					guard.keeps = centre;
					guard.place = index;
					guard.slot = i;
				}
			}
		}
	}
}
