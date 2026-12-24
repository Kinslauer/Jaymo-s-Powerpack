package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.MotionPrefs;
import com.jaymoskingdoms.client.films.LoreFilmClient.Actor;
import com.jaymoskingdoms.client.films.LoreFilmClient.Film;
import com.jaymoskingdoms.client.films.LoreFilmClient.Flesh;
import com.jaymoskingdoms.client.films.LoreFilmClient.Role;
import com.jaymoskingdoms.films.FilmActor;
import com.jaymoskingdoms.films.LoreFilms;
import com.jaymoskingdoms.dragons.DragonPart;
import com.jaymoskingdoms.dragons.Dragons;
import com.jaymoskingdoms.dragons.NotusDragon;
import com.jaymoskingdoms.equestrian.Breed;
import com.jaymoskingdoms.equestrian.Equestrian;
import com.jaymoskingdoms.equestrian.Equine;
import com.jaymoskingdoms.films.FilmFields;
import com.jaymoskingdoms.films.Moves;
import com.mojang.math.Transformation;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BannerPatterns;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The teaser's frozen field, staged where you stand: two hosts run at each other across the world's own ground at dawn,
 * the orcs' drums and horns behind them; a breath before the lines meet a knight in the front rank stops time (a
 * Chrono's Time Stop, as it looks and sounds in play), and everything hangs. He walks the gap between the lines,
 * lifts his helm off, sheathes his sword and lets his shield fall. Then, past the last of them, he opens his hand and
 * time starts: the lines meet.
 *
 * <p>The stage is measured from where you stood: {@code f} ahead (the men come from behind you, the orcs from ahead),
 * {@code s} to your right; the camera keeps to the right of the lines. Its timings and places are the drawn film's.
 * Nothing here is taped: each playing is staged afresh, and no two fall out quite alike.
 */
final class TeaserField implements LoreFilmClient.Script {
	/** The hour this game's clocks read while it plays: the sun a little up, behind the orcs when you face east. */
	static final long HOUR = 600L;
	/** The film's beats (ticks): time stops; the tick freeze goes on; the opening ends; time starts; black; the end. */
	static final int STOP = 180, FREEZE = 182, OPEN_END = 528, GO = 580, CUT = 648, END = LoreFilms.TEASER_TICKS;
	/** The knight's own beats: his helm leaves his head, his sword is home in its scabbard. */
	static final int HELM_OFF = 286, SWORD_HOME = 354;
	static final double RUN = 4.9, MARCH = 2.3, STOP_S = STOP / 20.0;
	/** How far the stage reaches from where you stood: behind and ahead, to the left and to the right (blocks). */
	static final double BACK = -FilmFields.BACK, AHEAD = FilmFields.AHEAD, LEFT = -FilmFields.LEFT, RIGHT = FilmFields.RIGHT;
	/** The camera never comes lower over the ground than this. */
	static final double EYE_LOW = 0.45;

	// ---- who is on the field ---------------------------------------------------------------------------------------------

	static final String[] FACES = {"guard/temperate_0", "guard/temperate_1", "guard/temperate_2", "guard/temperate_3", "guard/cold_0", "guard/cold_1",
		"guard/cold_2", "guard/cold_3", "guard/sunny_0", "guard/sunny_1", "guard/sunny_2", "guard/sunny_3"};
	static final String[] HELMS = {"kettle_hat", "nasal_helm", "sallet", "kettle_hat", "skullcap", "broad_kettle", "nasal_helm", "barbute", "kettle_sallet",
		"spangenhelm"};
	static final String[][] MORE = {{"plate_greaves"}, {}, {"plate_spaulders"}, {"gorget"}, {}, {"plate_spaulders", "plate_greaves"}};
	static final String[] ARMS = {"jaymospowers:iron_longsword", "jaymospowers:iron_war_axe", "jaymospowers:iron_flanged_mace"};
	static final String SPEAR = "jaymospowers:leaf_spear";
	/** The blue lion's colours: the tabard's cloth, and the arms laid over it. */
	static final String BLUE = "24468C", GOLD = "E2AE2C";
	static final String[] ORC_ARMS = {"jaymospowers:iron_cleaver", "jaymospowers:iron_war_axe", "jaymospowers:iron_flanged_mace",
		"jaymospowers:stone_war_axe", "jaymospowers:stone_cleaver"};
	/** What an orc wears: helm, chest, legs, boots (Kingdoms' own armour, painted onto its skin as the film's cast wears any armour). */
	static final String[][] WEARS = {
		{"", "riveted_hide_chestplate", "riveted_hide_leggings", "riveted_hide_boots"},
		{"northman_bone_helm", "northman_bone_jerkin", "", ""},
		{"", "riveted_hide_chestplate", "", "riveted_hide_boots"},
		{"", "grave_cuirass", "grave_greaves", ""},
		{"", "northman_fur_coat", "northman_fur_breeches", "northman_fur_boots"},
		{"warlord_helmet", "warlord_chestplate", "", ""},
		{"", "", "", ""}};
	static final String[] WARLORD = {"warlord_helmet", "warlord_chestplate", "warlord_leggings", "warlord_boots"};
	static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	/** The knight's plate, bright; his helm and its plume; and what is on his hip. */
	static final String PLATE = "BDB8BA";
	static final String[] KNIGHT = {"plate_cuisses::" + PLATE, "plate_greaves::" + PLATE, "plate_sabatons::" + PLATE, "faulds_and_tassets::" + PLATE,
		"plate_cuirass::" + PLATE, "plate_arm_harness::" + PLATE, "plate_gauntlets::" + PLATE, "gorget::" + PLATE, "pauldrons::" + PLATE, "scabbard"};
	static final String[] KNIGHT_HELM = {"close_helm::" + PLATE + ":1.02", "crest_plume::2A2630:1.02"};
	/** Where the ones who make the noise start, up the far end: drummers, horn blowers, standard bearers ({f, s}). */
	static final double[][] DRUMS = {{57.0, 0.6}, {58.2, -3.2}, {59.4, -7.4}, {60.0, -13.5}, {61.5, 3.6}};
	static final double[][] HORNS = {{57.6, 2.7}, {57.2, -5.2}, {59.8, -10.4}};
	static final double[][] BEARERS = {{58.4, -1.4}, {60.4, 1.6}, {58.6, -9.0}, {61.4, -5.2}};
	/** What a runner's upper half does as he comes: nothing, a spear levelled, a weapon held high, the farmer's hoe couched. */
	static final String[] CARRY = {null, "charge_level", "charge_raise", "charge_fork"};
	/** The blows the front ranks are caught in the middle of, and how long each takes (ticks). */
	static final String[] BLOWS = {"wind_high", "overhead", "wind_side", "lunge"};
	static final int[] BLOW_TICKS = {7, 8, 7, 14};
	/** What they do once the lines have met, and how long the deaths' shove lasts (ticks). */
	static final String[] ATTACKS = {"swing_across", "swing_down", "hew", "chop", "thrust", "overhead", "swing_back", "lunge"};
	static final int SHOVE = 8;

	/** The knights' helms (each a helm, and what is on it), by which of the four a rider wears. */
	static final String[][] RIDER_HELMS = {{"great_helm", "crest_lion"}, {"houndskull_bascinet"}, {"armet"}, {"great_helm", "crest_plume"}};
	/** The standards along the two lines ({f, s} as the stopped clock finds them): the blue lion's four, then the horde's. */
	static final double[][] STANDARDS = {{-6.6, -9.4}, {-8.2, -21.0}, {-7.4, 1.4}, {-7.0, -33.0}, {7.6, -11.6}, {8.8, -25.0}, {7.2, -1.2}, {9.4, -38.0}};
	/** How tall a banner stands as an item is shown (blocks), and how tall the lines' and the bearers' are here. */
	static final float BANNER_TALL = 2.0F, STANDARD = 3.9F, BORNE = 4.6F;
	/** Arrows in the air when the clock stops, and five set where the knight walks by them: {f, up, s, and their speed the same way}. */
	static final int ARROWS = 330;
	static final double[][] SET_ARROWS = {{0.62, 1.72, -7.4, 20, -8, 0.6}, {-0.66, 2.05, -5.3, -19, -10, -0.5}, {-0.9, 1.5, 0.2, 19, -9, -0.8},
		{-0.35, 2.35, -9.6, -20, -11, 0.4}, {1.15, 2.2, -3.6, -18, -12, 0.7}};
	/** How long before the clock stops the first arrows are seen (ticks), and how hard things fall (blocks a second, each second). */
	static final int ARROWS_FROM = 38;
	static final double FALL = 9.8;
	/** How high a rider's own feet are over his horse's, in the saddle; and the turn that sets the game's shield as the drawn one lay. */
	static final double SEAT = 0.73;
	static final Quaternionf SHIELD_SET = new Quaternionf().rotateY(Mth.HALF_PI);
	/**
	 * Notus over the field at the end, a rider on its back: the film tick it is over the knight, where that is
	 * ({f, up, s}), the way it is going (down the line and sinking) and how fast (blocks a second); when it is first
	 * there to see (far back, so its wings have settled into their glide before the camera finds it); and its rider's
	 * seat over its feet and ahead of its middle. It is over him five ticks sooner than it was drawn: the game's camera
	 * stands further in toward the lines than the drawn one did, and what is seen of the cast is two ticks behind the
	 * clock, so on the drawn timing it was still overhead, out of the picture, when the picture went black.
	 */
	static final double PASS_AT = CUT - 17.4, WING = 22.0;
	static final double[] PASS = {1.1, 7.4, 11.6}, DOWN = {-0.0293, -0.2054, -0.9783};
	static final int DRAGON_FROM = GO + 7;
	static final double DRAGON_SEAT = 1.1, DRAGON_SEAT_AHEAD = 0.3;
	/** Turf kicked up by the lines at the run: at most this many bits a tick (120 a second; low-end mode shows half). */
	static final int DUST = 6;

	/** An arrow: where the stopped clock finds it ({@code y}: the world's height) and how it was flying then. */
	private static final class Shot {
		final double f, s, vf, vup, vs;
		double y;
		@Nullable FilmArrow e;
		boolean done;

		Shot(double f, double up, double s, double vf, double vup, double vs) {
			this.f = f;
			this.y = up;
			this.s = s;
			this.vf = vf;
			this.vup = vup;
			this.vs = vs;
		}
	}

	/** A standard: carried with one of the lines, or by one of the horde's bearers. */
	private static final class Flag {
		final Display.ItemDisplay e;
		final double f0, s0;
		final int side;
		final @Nullable Man bearer;
		double stopF;

		Flag(Display.ItemDisplay e, double f0, double s0, int side, @Nullable Man bearer) {
			this.e = e;
			this.f0 = this.stopF = f0;
			this.s0 = s0;
			this.side = side;
			this.bearer = bearer;
		}
	}

	/** A knight and his horse: where the stopped clock finds them, how fast they come, and whether this is the one in the air over the front rank. */
	private static final class Rider {
		final Man man;
		final Horse horse;
		final double f0, s0, speed;
		final boolean leaps;
		double f;

		Rider(Man man, Horse horse, double f0, double s0, double speed, boolean leaps) {
			this.man = man;
			this.horse = horse;
			this.f0 = this.f = f0;
			this.s0 = s0;
			this.speed = speed;
			this.leaps = leaps;
		}
	}

	/** One of the hosts: where the stopped clock finds him, and what he does when it starts again. */
	private static final class Man {
		final Actor a;
		final FilmActor e;
		/** 1 the blue lion's (they run the way you face), -1 the orcs. */
		int side = 1;
		int rank;
		double stopF, s0, lag, off, f, s;
		/** Runs dead straight (the knight), not weaving as the rest do. */
		boolean straight;
		@Nullable String carry, blow;
		int blowAt = -1;
		boolean readied, low, big, spared;
		/** The meeting: how far he runs, the tick after GO he is on the enemy, his blows and how long each takes, when he dies (-1: he doesn't). */
		double adv, push;
		int contact, each = 14, dieAt = -1;
		String[] blows = ATTACKS;
		@Nullable String death;
		boolean fallen;
		double fellF;

		Man(Actor a, FilmActor e) {
			this.a = a;
			this.e = e;
		}
	}

	private final Film f;
	private final RandomSource rnd = RandomSource.create(4027L);
	/** The world's ground under the stage, a column at a time, and the same smoothed for the camera to ride over. */
	private int groundX, groundZ, wide, deep;
	private double[] high = new double[0], soft = new double[0];
	private final List<Man> runners = new ArrayList<>(), marchers = new ArrayList<>(), drummers = new ArrayList<>();
	private @Nullable Man knight;
	private final List<Shot> shots = new ArrayList<>();
	private final List<Flag> flags = new ArrayList<>();
	private final List<Rider> riders = new ArrayList<>();
	/** The knight's shield: on his arm, and then on the ground. */
	private ItemStack knightShield = ItemStack.EMPTY;
	private Display.@Nullable ItemDisplay dropped;
	private @Nullable NotusDragon dragon;
	private @Nullable Man dragonRider;
	private final List<Double> beats = new ArrayList<>();
	private int beat;
	/** What is still sounding of the hosts' noise: cut dead when time stops. */
	private final List<SoundInstance> ringing = new ArrayList<>();
	private boolean frozen, stopped, gone;
	private final FilmCamera opening, ending;

	TeaserField(Film f) {
		this.f = f;
		this.opening = FilmCamera.through(OPENING, OPEN_END + 1);
		this.ending = FilmCamera.through(ENDING, END + 1);
		for (double t = 0.35; t < STOP_S; t += Mth.lerp(smooth(1.0, STOP_S, t), 0.60, 0.235)) {
			this.beats.add(t);
		}
	}

	// ---- the ground -----------------------------------------------------------------------------------------------------

	/** Reads the world's ground under the whole stage, once: the film goes by this, however the land lies. */
	private void survey() {
		Film f = this.f;
		double x0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, z0 = Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
		for (double fw : new double[] {BACK, AHEAD}) {
			for (double s : new double[] {LEFT, RIGHT}) {
				double x = f.origin.x + f.fwd.x * fw + f.right.x * s, z = f.origin.z + f.fwd.z * fw + f.right.z * s;
				x0 = Math.min(x0, x);
				x1 = Math.max(x1, x);
				z0 = Math.min(z0, z);
				z1 = Math.max(z1, z);
			}
		}
		this.groundX = Mth.floor(x0) - 2;
		this.groundZ = Mth.floor(z0) - 2;
		this.wide = Mth.floor(x1) + 3 - this.groundX;
		this.deep = Mth.floor(z1) + 3 - this.groundZ;
		this.high = new double[this.wide * this.deep];
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int iz = 0; iz < this.deep; iz++) {
			for (int ix = 0; ix < this.wide; ix++) {
				this.high[iz * this.wide + ix] = this.top(pos, this.groundX + ix, this.groundZ + iz);
			}
		}
		this.soft = this.blurred(this.blurred(this.high));
		// (the engine's own things, what's sent flying and what bleeds, fall to the same ground)
		f.landX = this.groundX;
		f.landZ = this.groundZ;
		f.landWide = this.wide;
		f.landY = this.high;
		f.base = Mth.floor(f.origin.y);
	}

	/** How long the knight's shield takes to fall from his arm to the ground (ticks). */
	static final int SHIELD_FALLS = 8;

	/** How far over (and under) where the lines meet the field's ground is looked for. */
	static final int OVERHEAD = 40;

	/** The ground a man can stand on in the column {@code x, z}: under the trees' crowns and through anything he'd walk through. */
	private double top(BlockPos.MutableBlockPos pos, int x, int z) {
		// (from no higher than a hill could stand over the field: a cloud bank or an island far overhead isn't its ground)
		int y = Math.min(this.f.level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), Mth.floor(this.f.origin.y) + OVERHEAD);
		for (int i = 0; i < OVERHEAD * 2 && y > this.f.level.getMinY(); i++) {
			pos.set(x, --y, z);
			BlockState state = this.f.level.getBlockState(pos);
			if (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) {
				continue;
			}
			VoxelShape shape = state.getCollisionShape(this.f.level, pos);
			if (!shape.isEmpty()) {
				return y + shape.max(Direction.Axis.Y);
			}
		}
		return this.f.origin.y;
	}

	private double[] blurred(double[] from) {
		int reach = 3;
		double[] across = new double[from.length], out = new double[from.length];
		for (int iz = 0; iz < this.deep; iz++) {
			for (int ix = 0; ix < this.wide; ix++) {
				double sum = 0.0;
				for (int d = -reach; d <= reach; d++) {
					sum += from[iz * this.wide + Mth.clamp(ix + d, 0, this.wide - 1)];
				}
				across[iz * this.wide + ix] = sum / (reach * 2 + 1);
			}
		}
		for (int iz = 0; iz < this.deep; iz++) {
			for (int ix = 0; ix < this.wide; ix++) {
				double sum = 0.0;
				for (int d = -reach; d <= reach; d++) {
					sum += across[Mth.clamp(iz + d, 0, this.deep - 1) * this.wide + ix];
				}
				out[iz * this.wide + ix] = sum / (reach * 2 + 1);
			}
		}
		return out;
	}

	/** {@code table}'s height at the world's {@code x, z}, sloped between the middles of its columns (so nothing steps as it crosses one). */
	private double read(double[] table, double x, double z) {
		double fx = Mth.clamp(x - 0.5 - this.groundX, 0.0, this.wide - 1.001), fz = Mth.clamp(z - 0.5 - this.groundZ, 0.0, this.deep - 1.001);
		int ix = (int)fx, iz = (int)fz, i = iz * this.wide + ix;
		double u = fx - ix, w = fz - iz;
		return Mth.lerp(w, Mth.lerp(u, table[i], table[i + 1]), Mth.lerp(u, table[i + this.wide], table[i + this.wide + 1]));
	}

	/** The stage point {@code fw} ahead and {@code s} aside, {@code up} over the ground there. */
	Vec3 at(double fw, double s, double up) {
		double x = this.f.origin.x + this.f.fwd.x * fw + this.f.right.x * s, z = this.f.origin.z + this.f.fwd.z * fw + this.f.right.z * s;
		return new Vec3(x, this.read(this.high, x, z) + up, z);
	}

	/**
	 * How near the knight the camera and what it looks at keep their heights by the ground under his feet, and from how
	 * far by the land under themselves (blocks; between the two, part of each). A close shot of him is framed on him:
	 * on a bank or a step in the land it would otherwise look up at his belt from the lower side.
	 */
	static final double BY_HIM = 4.0, BY_THE_LAND = 10.0;

	/**
	 * The same over the smoothed ground: where the camera and what it looks at are. {@code him} is the knight's place and
	 * the ground under him ({@link #him}), or null while he hasn't walked out.
	 */
	private Vec3 over(double fw, double s, double up, double @Nullable [] him) {
		double x = this.f.origin.x + this.f.fwd.x * fw + this.f.right.x * s, z = this.f.origin.z + this.f.fwd.z * fw + this.f.right.z * s;
		double ground = this.read(this.soft, x, z);
		if (him != null) {
			double far = Math.hypot(fw - him[0], s - him[1]);
			ground = Mth.lerp(Mth.clamp((BY_THE_LAND - far) / (BY_THE_LAND - BY_HIM), 0.0, 1.0), ground, him[2]);
		}
		return new Vec3(x, ground + up, z);
	}

	/** Where the knight is at the film's time {@code at} and the ground under his feet: {ahead, aside, height}; null before he walks out. */
	private double @Nullable [] him(double at, boolean out) {
		float[] track = out ? TeaserKnight.OUT : TeaserKnight.WALK;
		double i = at - (out ? OPEN_END : TeaserKnight.FROM);
		if (i < 0.0 || this.knight == null) {
			return null;
		}
		int last = track.length / 3 - 1, a = Math.min((int)i, last), b = Math.min(a + 1, last);
		double u = Mth.clamp(i - a, 0.0, 1.0), fw = Mth.lerp(u, track[a * 3], track[b * 3]), s = Mth.lerp(u, track[a * 3 + 1], track[b * 3 + 1]);
		return new double[] {fw, s, this.at(fw, s, 0.0).y};
	}

	// ---- the cast -------------------------------------------------------------------------------------------------------

	/** How much of a rank of the drawn film's crowd is here, by how far back it is and how far down the line: the front as thick as drawn, thinner behind. */
	private static double share(int rank, double s) {
		boolean near = s > -22.0;
		double share = switch (rank) {
			case 0 -> 1.0;
			case 1 -> near ? 1.0 : 0.6;
			case 2 -> near ? 0.45 : 0.2;
			case 3 -> near ? 0.25 : 0.1;
			case 4 -> near ? 0.12 : 0.05;
			default -> near ? 0.06 : 0.03;
		};
		// (low-end mode: about half of them, the front rank thinned least)
		return LoreFilmClient.lowEnd() ? share * (rank == 0 ? 0.6 : 0.45) : share;
	}

	void stage() {
		this.survey();
		Film f = this.f;
		RandomSource r = this.rnd;
		ItemStack lion = this.painted(new ItemStack(Items.SHIELD), DyeColor.BLUE, key("lion"), DyeColor.YELLOW, BannerPatterns.BORDER, DyeColor.YELLOW);
		// the two lines, six ranks deep where the drawn film had them
		for (int rank = 0; rank < 6; rank++) {
			for (double z = -50.0; z <= 10.2; z += 1.18) {
				for (int way = 1; way >= -1; way -= 2) {
					double s = z + (r.nextDouble() - 0.5) * 0.44 + (rank % 2) * 0.55;
					double x = -way * (2.45 - 0.75 * smooth(-19.0, -30.0, z) + rank * 1.55 + Mth.lerp(r.nextDouble(), -0.25, 0.3));
					int kit = r.nextInt(20);
					double thin = r.nextDouble(), kept = r.nextDouble(), does = r.nextDouble(), lag = (r.nextDouble() - 0.5) * 0.5 + rank * 0.05,
						off = r.nextDouble() * 7.0;
					int pick = r.nextInt(6);
					if (rank > 0 && thin < 0.06 * rank) {
						continue;
					}
					// room for the horse that leaps the line, for the knight, for the warlord and for the farmer
					if (way == 1 && Math.abs(x + 3.4) < 2.4 && Math.abs(s + 4.4) < 1.5 || way == 1 && rank == 0 && Math.abs(s + 10.4) < 0.8
						|| way == -1 && rank < 2 && Math.abs(s + 6.6) < 1.1 || way == 1 && rank == 0 && Math.abs(s - 2.35) < 0.9) {
						continue;
					}
					if (kept >= share(rank, z)) {
						continue;
					}
					Man m = way == 1 ? this.man(kit, x, s, lion) : this.orc(kit, x, s, 1.08F + 0.02F * (kit % 5));
					if (m == null) {
						continue;
					}
					m.side = way;
					m.rank = rank;
					m.lag = lag;
					m.off = off;
					if (rank >= 3) {
						m.carry = does < 0.45 ? CARRY[2] : null;
					} else if (way == 1 && kit % 2 == 0 && rank < 2) {
						m.carry = CARRY[1];
					} else {
						// (a weapon held high; four in six are caught in the middle of a blow)
						m.carry = CARRY[2];
						int blow = switch (pick) {
							case 1 -> 0;
							case 2 -> 1;
							case 3 -> 2;
							case 5 -> 3;
							default -> -1;
						};
						if (blow >= 0 && rank < 2) {
							m.blow = BLOWS[blow];
							m.blowAt = FREEZE - Math.round(BLOW_TICKS[blow] * (0.55F + 0.37F * (float)does));
						}
					}
					this.runners.add(m);
				}
			}
		}
		// their warlord, half as tall again, his cleaver coming down
		Man lord = this.put("orc_0", 2, Role.HOST, Flesh.ORC, "jaymospowers:warchief_cleaver", "", 2.9, -6.6, 180.0F, 1.42F, false);
		if (lord != null) {
			lord.side = -1;
			lord.big = lord.spared = true;
			this.wear(lord, WARLORD);
			lord.carry = CARRY[2];
			lord.blow = BLOWS[1];
			lord.blowAt = FREEZE - 6;
			this.runners.add(lord);
		}
		// the farmer, in the front rank with a hoe
		Man farmer = this.put(FACES[3], 0, Role.SOLDIER, Flesh.MAN, "minecraft:iron_hoe", "", -2.35, 2.35, 0.0F, 1.0F, false);
		if (farmer != null) {
			farmer.spared = true;
			farmer.e.harness = new String[] {"wool_tunic::6B5740", "leg_wraps::998766"};
			farmer.e.close = true;
			farmer.carry = CARRY[3];
			farmer.blows = new String[] {"thrust", "lunge"};
			farmer.each = 18;
			this.runners.add(farmer);
		}
		// the knight, in bright plate under a dark cloak, in the front rank until he stops it all
		Man k = this.put(FACES[7], 0, Role.SOLDIER, Flesh.MAN, ARMS[0], "", -2.35, -10.4, 0.0F, 1.04F, true);
		if (k != null) {
			k.spared = k.straight = true;
			List<String> worn = new ArrayList<>(List.of(KNIGHT));
			worn.addAll(List.of(KNIGHT_HELM));
			k.e.harness = worn.toArray(String[]::new);
			k.e.close = true;
			k.e.cloth = 0x9E99B3;
			k.e.free = true;
			this.knightShield = this.painted(new ItemStack(Items.SHIELD), DyeColor.BLACK, BannerPatterns.CIRCLE_MIDDLE, DyeColor.LIGHT_GRAY, BannerPatterns.BORDER, DyeColor.GRAY);
			k.e.setItemSlot(EquipmentSlot.OFFHAND, this.knightShield.copy());
			k.carry = CARRY[2];
			this.knight = k;
			this.runners.add(k);
		}
		// the ones who make the noise, coming over the far end at a walk: drummers, horn blowers, standard bearers
		for (int n = 0; n < DRUMS.length; n++) {
			Man m = this.orc(n * 2, DRUMS[n][0], DRUMS[n][1], 1.2F);
			if (m != null) {
				m.e.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BONE));
				m.e.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.BONE));
				m.e.drum = true;
				this.marchers.add(m);
				this.drummers.add(m);
			}
		}
		for (int n = 0; n < HORNS.length; n++) {
			Man m = this.orc(n * 2 + 1, HORNS[n][0], HORNS[n][1], 1.18F);
			if (m != null) {
				m.e.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOAT_HORN));
				m.e.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
				m.carry = "horn_blow";
				this.marchers.add(m);
			}
		}
		ItemStack blue = this.painted(new ItemStack(Items.BANNER.pick(DyeColor.BLUE)), null, key("lion"), DyeColor.YELLOW, BannerPatterns.BORDER, DyeColor.YELLOW);
		ItemStack[] red = {
			this.painted(new ItemStack(Items.BANNER.pick(DyeColor.BLACK)), null, key("boar"), DyeColor.RED, BannerPatterns.TRIANGLES_BOTTOM, DyeColor.RED),
			this.painted(new ItemStack(Items.BANNER.pick(DyeColor.RED)), null, BannerPatterns.SKULL, DyeColor.BLACK, BannerPatterns.TRIANGLES_BOTTOM, DyeColor.BLACK),
			this.painted(new ItemStack(Items.BANNER.pick(DyeColor.BROWN)), null, key("boar"), DyeColor.BLACK, BannerPatterns.TRIANGLES_BOTTOM, DyeColor.BLACK)};
		for (int n = 0; n < BEARERS.length; n++) {
			Man m = this.orc(n * 3 + 2, BEARERS[n][0], BEARERS[n][1], 1.15F);
			if (m != null) {
				m.e.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				m.e.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
				m.carry = "bear_standard";
				this.marchers.add(m);
				this.flags.add(new Flag(this.standard(red[n % 3], BORNE, -1), m.f, m.s, -1, m));
			}
		}
		// the standards down the two lines
		for (int n = 0; n < STANDARDS.length; n++) {
			int side = n < 4 ? 1 : -1;
			this.flags.add(new Flag(this.standard(side > 0 ? blue : red[n % 3], STANDARD, side), STANDARDS[n][0], STANDARDS[n][1], side, null));
		}
		// ten knights: one whose horse is in the air over the front rank when it all stops, nine coming up the far end of the line
		this.rider(0, 0, -3.1, -4.4, 9.4, true, lion);
		for (int i = 0; i < 9; i++) {
			this.rider(1 + i * 3 % 5, 1 + i % 3, -9.0 - Math.abs(i - 4) * 2.2 - (i % 2) * 2.4, -31.0 - 1.9 * i, 8.2, false, lion);
		}
		this.nock();
		// and the host still coming up behind them
		double here = LoreFilmClient.lowEnd() ? 0.16 : 0.31;
		for (int i = 0; i < 84; i++) {
			double x = 57.6 + (i / 12) * 1.45 + (r.nextDouble() - 0.5) * 0.8, s = -17.0 + (i % 12) * 1.95 + (r.nextDouble() - 0.5), kept = r.nextDouble(),
				does = r.nextDouble();
			int kit = r.nextInt(20);
			if (kept >= here) {
				continue;
			}
			Man m = this.orc(kit, x, s, 1.08F + 0.02F * (kit % 5));
			if (m != null) {
				m.carry = does < 0.6 ? "host_shake" : null;
				this.marchers.add(m);
			}
		}
		for (Man m : this.marchers) {
			m.side = -1;
			m.e.moving = Moves.WALK;
			if (m.carry != null) {
				LoreFilmClient.act(f, m.a, m.carry);
			}
		}
		this.run(0);
		JaymosKingdoms.LOGGER.info("lore film teaser: {} in the lines, {} coming over the far end", this.runners.size(), this.marchers.size());
	}

	/** One of the blue lion's foot: mail, a tabard with the lion on it, one of ten helms, a spear or a hand weapon, and most with a shield. */
	private @Nullable Man man(int kit, double x, double s, ItemStack lion) {
		Man m = this.put(FACES[kit * 5 % 12], 0, Role.SOLDIER, Flesh.MAN, kit % 2 == 0 ? SPEAR : ARMS[kit / 2 % 3], "", x, s, 0.0F, 0.97F + 0.012F * (kit % 6), false);
		if (m == null) {
			return null;
		}
		List<String> worn = new ArrayList<>(List.of("mail_chausses", "mail_hauberk", "tabard::" + BLUE, "tabard:tabard_arms_0:" + GOLD + ":1.006",
			kit % 3 == 0 ? "mail_coif" : "mail_skirt", HELMS[kit % 10]));
		worn.addAll(List.of(MORE[kit % 6]));
		m.e.harness = worn.toArray(String[]::new);
		m.e.close = true;
		if (kit % 5 != 0) {
			m.e.setItemSlot(EquipmentSlot.OFFHAND, lion.copy());
		}
		return m;
	}

	/** One of the horde, in whatever it has. */
	private @Nullable Man orc(int kit, double x, double s, float size) {
		Man m = this.put("orc_" + kit % 3, 1 + kit % 2, Role.HOST, Flesh.ORC, ORC_ARMS[kit * 3 % 5], kit % 3 == 0 ? "jaymoskingdoms:red_iron_shield" : "", x, s, 180.0F,
			size, false);
		if (m != null) {
			m.side = -1;
			this.wear(m, WEARS[kit % 7]);
		}
		return m;
	}

	private void wear(Man m, String[] pieces) {
		for (int i = 0; i < WORN.length; i++) {
			if (!pieces[i].isEmpty()) {
				LoreFilmClient.hold(this.f, m.a, WORN[i], JaymosKingdoms.MOD_ID + ":" + pieces[i]);
			}
		}
	}

	private @Nullable Man put(String skin, int orc, Role role, Flesh flesh, String main, String off, double fw, double s, float turn, float size, boolean cloak) {
		Actor a = LoreFilmClient.cast(this.f, new FilmTape.Cast(0, skin, FilmActor.WIDE, orc, cloak, role.ordinal(), flesh.ordinal(), false, main, off,
			new float[] {(float)fw, (float)s, 0.0F, turn, size}));
		if (a == null || !(a.e instanceof FilmActor e)) {
			return null;
		}
		a.scripted = true;
		Man m = new Man(a, e);
		m.stopF = m.f = fw;
		m.s0 = m.s = s;
		m.big = size > 1.3F;
		return m;
	}

	private static ResourceKey<BannerPattern> key(String ours) {
		return ResourceKey.create(Registries.BANNER_PATTERN, Identifier.fromNamespaceAndPath(JaymosKingdoms.MOD_ID, ours));
	}

	/** A knight in harness on a war horse, a lance couched. */
	private void rider(int mount, int helm, double fw, double s, double speed, boolean leaps, ItemStack lion) {
		Horse horse = EntityTypes.HORSE.create(this.f.level, EntitySpawnReason.LOAD);
		Man m = this.put(FACES[(mount + helm * 3) % 12], 0, Role.SOLDIER, Flesh.MAN, "jaymospowers:iron_lance", "", fw, s, 0.0F, 1.0F, false);
		if (horse == null || m == null) {
			return;
		}
		// the destriers black in iron, iron-grey in knight's barding, dark bay in iron, and liver chestnut bare; two coursers, bay and black
		Breed breed = mount < 4 ? Breed.DESTRIER : Breed.COURSER;
		int coat = new int[] {0, 2, 1, 4, 0, 4}[mount];
		horse.setAttached(Equestrian.EQUINE, new Equine(breed, coat, 0.5F, 0.5F, 0.5F, 0.5F, 0.5F));
		horse.setTamed(true);
		horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
		if (mount == 0 || mount == 2) {
			horse.setItemSlot(EquipmentSlot.BODY, new ItemStack(Items.IRON_HORSE_ARMOR));
		} else if (mount == 1) {
			BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id("knight_barding")).ifPresent(item -> horse.setItemSlot(EquipmentSlot.BODY, new ItemStack(item)));
		}
		Vec3 p = this.at(fw, s, 0.0);
		float yaw = this.f.yawOf(1.0, 0.0);
		horse.setId(LoreFilmClient.propId());
		horse.snapTo(p.x, p.y, p.z, yaw, 0.0F);
		horse.yBodyRot = horse.yBodyRotO = horse.yHeadRot = horse.yHeadRotO = yaw;
		this.f.level.addEntity(horse);
		this.f.props.add(horse);
		List<String> worn = new ArrayList<>(List.of("mail_hauberk", "plate_cuisses", "plate_greaves", "plate_sabatons", "plate_cuirass", "plate_arm_harness",
			"plate_spaulders", "plate_gauntlets", "tabard::" + BLUE, "tabard:tabard_arms_0:" + GOLD + ":1.006"));
		worn.addAll(List.of(RIDER_HELMS[helm % RIDER_HELMS.length]));
		m.e.harness = worn.toArray(String[]::new);
		m.e.close = true;
		m.e.pace = 0.0F;
		m.e.setItemSlot(EquipmentSlot.OFFHAND, lion.copy());
		m.spared = true;
		LoreFilmClient.act(this.f, m.a, "ride");
		this.riders.add(new Rider(m, horse, fw, s, speed, leaps));
	}

	/** A banner as an item is shown, stood {@code tall}: one of the lines' standards, or one a bearer of the horde carries. */
	private Display.ItemDisplay standard(ItemStack banner, float tall, int side) {
		Display.ItemDisplay e = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, this.f.level);
		float size = tall / BANNER_TALL;
		e.setItemStack(banner.copy());
		e.setItemTransform(ItemDisplayContext.NONE);
		e.setTransformation(new Transformation(new Vector3f(0.0F, tall * 0.5F, 0.0F), null, new Vector3f(size), null));
		e.setViewRange(6.0F);
		e.setId(LoreFilmClient.propId());
		Vec3 p = this.at(0.0, 0.0, 0.0);
		// (its cloth faces down the line, toward the camera's side)
		e.snapTo(p.x, p.y, p.z, this.f.yawOf(0.0, side > 0 ? 1.0 : -1.0), 0.0F);
		this.f.level.addEntity(e);
		this.f.props.add(e);
		return e;
	}

	/** The arrows, each where the stopped clock will find it. */
	private void nock() {
		RandomSource r = RandomSource.create(77L);
		int most = LoreFilmClient.lowEnd() ? ARROWS / 2 : ARROWS;
		while (this.shots.size() < most) {
			int way = r.nextDouble() < 0.62 ? 1 : -1;
			double s = Mth.lerp(r.nextDouble(), -52.0, 9.0), up = 1.0 + 11.0 * Math.pow(r.nextDouble(), 1.5), x = Mth.lerp(r.nextDouble(), -20.0, 20.0);
			boolean falling = way * x > -6.0;
			double vf = way * Mth.lerp(r.nextDouble(), 17.0, 23.0), vup = falling ? Mth.lerp(r.nextDouble(), -15.0, -5.0) : Mth.lerp(r.nextDouble(), -2.0, 9.0),
				vs = Mth.lerp(r.nextDouble(), -1.4, 1.4);
			// none in the gap the knight walks down, none where the camera ends by the farmer, none low behind the near ranks
			if (Math.abs(x) < 0.75 && up < 2.6 && s > -14.0 && s < 3.0 || Math.hypot(x - 0.6, s - 3.0) < 2.2 && up < 3.4 || up < 2.3 && Math.abs(x) > 2.2 && s > -30.0) {
				continue;
			}
			this.shots.add(new Shot(x, up, s, vf, vup, vs));
		}
		for (double[] a : SET_ARROWS) {
			this.shots.add(new Shot(a[0], a[1], a[2], a[3], a[4], a[5]));
		}
		for (Shot a : this.shots) {
			a.y += this.at(a.f, a.s, 0.0).y;
		}
	}

	/**
	 * The arrows {@code u} seconds from the instant the clock stopped: on their way in before it, or (once it has
	 * started again, {@code landing}) on their way down: each sticks where it comes to ground, and one that comes down
	 * on a man kills him.
	 */
	private void fly(double u, boolean landing, int since) {
		for (Shot a : this.shots) {
			if (a.done) {
				continue;
			}
			double fw = a.f + a.vf * u, s = a.s + a.vs * u, y = a.y + a.vup * u - FALL / 2.0 * u * u, vy = a.vup - FALL * u;
			Vec3 ground = this.at(fw, s, 0.0), way = this.f.way(a.vf, a.vs, vy);
			float yaw = (float)Math.toDegrees(Mth.atan2(way.x, way.z)), pitch = (float)Math.toDegrees(Mth.atan2(way.y, Math.sqrt(way.x * way.x + way.z * way.z)));
			if (y < ground.y - 0.1 && !landing) {
				continue;
			}
			if (a.e == null) {
				a.e = new FilmArrow(this.f.level);
				a.e.setId(LoreFilmClient.propId());
				a.e.snapTo(ground.x, y, ground.z, yaw, pitch);
				this.f.level.addEntity(a.e);
				this.f.props.add(a.e);
			}
			if (landing && y <= ground.y) {
				// stuck in the turf, its point a little under
				Vec3 on = way.normalize().scale(0.16);
				a.e.setPos(ground.x + on.x, ground.y + 0.12, ground.z + on.z);
				a.done = true;
				continue;
			}
			a.e.setPos(ground.x, y, ground.z);
			a.e.setYRot(yaw);
			a.e.setXRot(pitch);
			if (landing && vy < 0.0 && y - ground.y < 1.25) {
				for (Man m : this.runners) {
					if (!m.fallen && !m.spared && Math.abs(m.f - fw) < 0.7 && Math.abs(m.s - s) < 0.7) {
						m.death = "death_back";
						m.push = 0.3;
						this.fell(m, since);
						this.f.level.removeEntity(a.e.getId(), Entity.RemovalReason.DISCARDED);
						a.done = true;
						break;
					}
				}
			}
		}
	}

	/** {@code stack} painted as a banner is: its field (a shield's; a banner is its own colour), then each charge and its colour in turn. */
	@SuppressWarnings("unchecked")
	private ItemStack painted(ItemStack stack, @Nullable DyeColor field, Object... charges) {
		if (field != null) {
			stack.set(DataComponents.BASE_COLOR, field);
		}
		Registry<BannerPattern> patterns = this.f.level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN);
		BannerPatternLayers.Builder layers = new BannerPatternLayers.Builder();
		for (int i = 0; i + 1 < charges.length; i += 2) {
			DyeColor dye = (DyeColor)charges[i + 1];
			patterns.get((ResourceKey<BannerPattern>)charges[i]).ifPresent(pattern -> layers.add(pattern, dye));
		}
		stack.set(DataComponents.BANNER_PATTERNS, layers.build());
		return stack;
	}

	// ---- the run-up, and the clock running down ---------------------------------------------------------------------------

	static double smooth(double from, double to, double x) {
		double u = Mth.clamp((x - from) / (to - from), 0.0, 1.0);
		return u * u * (3.0 - 2.0 * u);
	}

	/** How fast the lines come at {@code t} seconds: a walk, then breaking into the run. */
	static double pace(double t) {
		return 1.35 + 3.55 * smooth(2.4, 4.2, t);
	}

	/** How far a runner has come by {@code t} seconds ({@link #pace} summed). */
	static double gone(double t) {
		double u = Mth.clamp((t - 2.4) / 1.8, 0.0, 1.0);
		return 1.35 * t + 3.55 * (t <= 4.2 ? 1.8 * (u * u * u - u * u * u * u / 2.0) : 0.9 + t - 4.2);
	}

	/** The hosts' own clock at {@code t} seconds: it runs down to nothing over the eighth of a second before time stops, and stays there. */
	static double clock(double t) {
		double from = STOP_S - 0.12;
		return t < from ? t : from + 0.12 * (1.0 - Math.exp(-(t - from) / 0.12));
	}

	static double rate(double t) {
		double from = STOP_S - 0.12;
		return t < from ? 1.0 : Math.exp(-(t - from) / 0.12);
	}

	private static double strideOf(String loop) {
		return Moves.WALK.equals(loop) ? 1.4 : Moves.RUN.equals(loop) ? 3.5 : 5.6;
	}

	private void set(Man m, double fw, double s) {
		Vec3 p = this.at(fw, s, 0.0);
		m.f = m.a.f = fw;
		m.s = m.a.s = s;
		m.e.setPos(p.x, p.y, p.z);
	}

	/** Everyone where the tick {@code t} has them, as long as the clock runs. */
	private void run(int t) {
		double now = t / 20.0, tw = clock(now), slowed = rate(now);
		for (Man m : this.runners) {
			if (m == this.knight && t >= TeaserKnight.FROM) {
				continue;
			}
			double at = tw + m.lag, dist = gone(at), speed = pace(at) * slowed;
			this.set(m, m.stopF - m.side * (gone(STOP_S + m.lag) - dist), m.s0 + (m.straight ? 0.0 : 0.25 * Math.sin(dist * 0.21 + m.off)));
			String loop = speed < 2.3 ? Moves.WALK : speed < 4.4 ? Moves.RUN : Moves.SPRINT;
			m.e.moving = loop;
			m.e.pace = (float)(speed / (strideOf(loop) * m.a.scale));
			if (m.carry != null && pace(at) > 2.5) {
				// (a levelled spear is held against the lean of the run he is in: lower in the sprint)
				boolean low = CARRY[1].equals(m.carry) && Moves.SPRINT.equals(loop) && speed > 4.4;
				if (!m.readied || low != m.low) {
					m.readied = true;
					m.low = low;
					LoreFilmClient.act(this.f, m.a, low ? "charge_level_low" : m.carry);
				}
			}
			if (m.blow != null && t == m.blowAt) {
				LoreFilmClient.act(this.f, m.a, m.blow);
			}
		}
		for (Man m : this.marchers) {
			this.set(m, m.stopF - MARCH * tw, m.s0);
			m.e.pace = (float)(MARCH * slowed / (1.4 * m.a.scale));
		}
		double line = gone(STOP_S) - gone(tw);
		for (Flag flag : this.flags) {
			this.plant(flag, flag.bearer != null ? flag.bearer.f : flag.f0 - flag.side * line, 0.06 * Math.sin(3.0 * line + flag.s0));
		}
		for (Rider r : this.riders) {
			// (they come on at the gallop once the lines break into their run)
			double lift = 0.0;
			if (r.leaps) {
				double leap = Mth.clamp((tw - (STOP_S - 0.42)) / 0.84, 0.0, 1.0);
				lift = 1.35 * 4.0 * leap * (1.0 - leap);
				if (t == STOP - 9) {
					r.horse.setStanding(40);
					LoreFilmClient.act(this.f, r.man.a, "ride_leap");
				}
			}
			this.ride(r, r.f0 - r.speed * (STOP_S - Math.max(tw, 2.4)), lift);
		}
		// turf kicked up along the front, hung in the air with everything else when the clock stops
		for (int i = 0; i < DUST && slowed > 0.5 && !this.runners.isEmpty(); i++) {
			Man m = this.runners.get(this.rnd.nextInt(this.runners.size()));
			if (m.rank > 1 || pace(tw + m.lag) < 2.5) {
				continue;
			}
			this.kick(m);
		}
	}

	/** A bit of the ground under {@code m}'s feet, thrown up behind him. */
	private void kick(Man m) {
		Vec3 p = this.at(m.f - m.side * 0.2, m.s + (this.rnd.nextDouble() - 0.5) * 0.4, 0.1);
		BlockState under = this.f.level.getBlockState(BlockPos.containing(p.x, p.y - 0.6, p.z));
		if (!under.isAir()) {
			Vec3 back = this.f.way(-m.side * 0.06, (this.rnd.nextDouble() - 0.5) * 0.04, 0.1);
			LoreFilmClient.particle(this.f, new BlockParticleOption(ParticleTypes.BLOCK, under), p, back.x, back.y, back.z);
		}
	}

	/** Sets a standard at {@code fw} down the stage, its foot {@code up} off the ground (a bearer's beside his fist). */
	private void plant(Flag flag, double fw, double up) {
		Vec3 p = flag.bearer != null ? this.at(fw - 0.45, flag.bearer.s - 0.38, 0.35) : this.at(fw, flag.s0, 0.5 + up);
		flag.e.setPos(p.x, p.y, p.z);
	}

	/** Sets a knight's horse at {@code fw}, {@code lift} off the ground, and him in its saddle. */
	private void ride(Rider r, double fw, double lift) {
		Vec3 p = this.at(fw, r.s0, lift);
		r.f = fw;
		r.horse.setPos(p.x, p.y, p.z);
		r.man.f = r.man.a.f = fw;
		r.man.e.setPos(p.x, p.y + SEAT, p.z);
	}

	/** The orcs' drums: a stroke on every beat, the beats closing up as the lines do; and their horns over them. */
	private void noise(int t) {
		if (t == 6) {
			this.play("jaymoskingdoms:camp_alarm.orc", 1.0F, 0.9F);
		} else if (t == 50) {
			this.play("jaymoskingdoms:camp_alarm.orc_answer", 1.0F, 0.7F);
		} else if (t == 96) {
			this.play("jaymoskingdoms:camp_alarm.orc_crest", 1.0F, 0.8F);
		} else if (t == 70) {
			this.play(SoundEvents.RAID_HORN.value(), 0.8F, 0.5F);
		}
		// (a stroke's stick is down a tenth of a second after it starts)
		while (this.beat < this.beats.size() && this.beats.get(this.beat) * 20.0 - 2.0 <= t) {
			boolean right = this.beat % 2 == 0;
			for (Man m : this.drummers) {
				LoreFilmClient.act(this.f, m.a, right ? "drum_right" : "drum_left");
			}
			this.beat++;
		}
		for (int i = Math.max(0, this.beat - 3); i < this.beats.size() && i <= this.beat; i++) {
			if (Math.round(this.beats.get(i) * 20.0) == t) {
				float build = (float)smooth(0.0, STOP_S, t / 20.0);
				this.play(i % 2 == 0 ? "jaymoskingdoms:war_drum.heavy" : "jaymoskingdoms:war_drum.light", 1.0F, 0.55F + 0.45F * build);
			}
		}
	}

	private void play(String sound, float pitch, float volume) {
		Identifier id = Identifier.tryParse(sound);
		SoundEvent event = id == null ? null : BuiltInRegistries.SOUND_EVENT.getOptional(id).orElse(null);
		if (event != null) {
			this.play(event, pitch, volume);
		}
	}

	private void play(SoundEvent sound, float pitch, float volume) {
		SoundInstance made = SimpleSoundInstance.forUI(sound, pitch, volume);
		Minecraft.getInstance().getSoundManager().play(made);
		this.ringing.add(made);
	}

	/** Every drum and horn cut dead. */
	private void hush() {
		for (SoundInstance sound : this.ringing) {
			Minecraft.getInstance().getSoundManager().stop(sound);
		}
		this.ringing.clear();
	}

	// ---- the film, tick by tick -------------------------------------------------------------------------------------------

	@Override
	public void tick(int t) {
		if (t < STOP) {
			this.noise(t);
		}
		if (t > 0 && t <= FREEZE) {
			this.run(t);
		}
		if (t >= STOP - ARROWS_FROM && t <= FREEZE) {
			this.fly(clock(t / 20.0) - STOP_S, false, 0);
		}
		if (t == STOP) {
			// time stops: the hosts' noise with it, and a Chrono's stopped clock on the screen and in the ears
			this.hush();
			this.stopped = true;
			stopClock(true);
			if (this.knight != null) {
				glyphs(this.knight.e, true);
			}
			LoreFilmClient.flash(this.f, 0.13F);
		}
		if (t == FREEZE) {
			this.freeze(true);
		}
		this.knight(t);
		this.shield(t);
		if (t >= GO && !this.gone) {
			// (a skipped film jumps past the tick the clock starts on: it still starts, or the world would be left stopped)
			this.gone = true;
			this.go();
		}
		if (t > GO) {
			this.meet(t - GO);
			this.fly((t - GO) / 20.0, true, t - GO);
		}
		if (t >= DRAGON_FROM && t <= CUT + 2) {
			this.wing(t);
		}
	}

	/** Notus comes down the line over everyone's heads, the game's own dragon on its own wings (it glides when it goes fast and sinks, as this does). */
	private void wing(int t) {
		double along = WING * (t - PASS_AT) / 20.0;
		Vec3 over = this.at(PASS[0], PASS[2], 0.0), p = this.at(PASS[0] + DOWN[0] * along, PASS[2] + DOWN[2] * along, 0.0);
		double y = over.y + PASS[1] + DOWN[1] * along;
		float yaw = this.f.yawOf(DOWN[0], DOWN[2]);
		if (this.dragon == null) {
			NotusDragon d = Dragons.NOTUS_DRAGON.create(this.f.level, EntitySpawnReason.LOAD);
			Man m = this.put(FACES[3], 0, Role.SOLDIER, Flesh.MAN, "", "", 0.0, 0.0, 0.0F, 1.0F, true);
			if (d == null) {
				return;
			}
			d.setId(LoreFilmClient.propId());
			// (its parts are named by the server when it sends a dragon; this one never came from there)
			for (DragonPart part : d.parts()) {
				part.setId(LoreFilmClient.propId());
			}
			d.setNoGravity(true);
			d.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
			d.snapTo(p.x, y, p.z, yaw, 0.0F);
			this.f.level.addEntity(d);
			this.f.props.add(d);
			this.dragon = d;
			if (m != null) {
				m.e.harness = new String[] {"quilted_coat::6B3329", "leg_wraps", "hood::6B3329"};
				m.e.close = true;
				m.e.cloth = 0x6B3329;
				m.e.pace = 0.0F;
				m.spared = true;
				LoreFilmClient.act(this.f, m.a, "ride");
				this.dragonRider = m;
			}
		}
		NotusDragon d = this.dragon;
		d.setPos(p.x, y, p.z);
		d.setYRot(yaw);
		d.yBodyRot = d.yHeadRot = yaw;
		Man m = this.dragonRider;
		if (m != null) {
			Vec3 ahead = this.f.way(DOWN[0], DOWN[2], 0.0).normalize().scale(DRAGON_SEAT_AHEAD);
			m.e.setPos(p.x + ahead.x, y + DRAGON_SEAT, p.z + ahead.z);
			m.e.setYRot(yaw);
			m.e.yBodyRot = m.e.yHeadRot = yaw;
		}
		if (t == CUT + 2) {
			// the screen is black by now
			this.f.level.removeEntity(d.getId(), Entity.RemovalReason.DISCARDED);
			this.f.props.remove(d);
			this.dragon = null;
		}
	}

	/**
	 * The knight's shield through his performance: strapped along his forearm as it was drawn (the game hangs a shield
	 * from the fist, which with these moves put it across his face), then let go: it falls, turns flat and rocks to
	 * rest. He alone moves in the stopped clock, and what he lets fall.
	 */
	private void shield(int t) {
		// (called after the knight has been walked to this tick's place)
		int i = t - TeaserKnight.FROM;
		if (i < 0 || i >= TeaserKnight.SHIELD.length / 7 || this.knightShield.isEmpty()) {
			return;
		}
		float[] v = TeaserKnight.SHIELD;
		int j = i * 7;
		Vec3 p = this.at(v[j], v[j + 2], v[j + 1]);
		Man k = this.knight;
		if (k != null && t < TeaserKnight.DROP + SHIELD_FALLS) {
			// (on his arm it keeps its height by the ground under his feet, not under itself; let go, it falls to its own)
			double his = this.at(k.f, k.s, v[j + 1]).y;
			p = new Vec3(p.x, Mth.lerp(Mth.clamp((t - TeaserKnight.DROP) / (double)SHIELD_FALLS, 0.0, 1.0), his, p.y), p.z);
		}
		Quaternionf turn = new Quaternionf().setFromNormalized(new Matrix3f(new Vector3f((float)this.f.fwd.x, 0.0F, (float)this.f.fwd.z), new Vector3f(0.0F, 1.0F, 0.0F),
			new Vector3f((float)this.f.right.x, 0.0F, (float)this.f.right.z))).mul(new Quaternionf(v[j + 3], v[j + 4], v[j + 5], v[j + 6])).mul(SHIELD_SET);
		Display.ItemDisplay e = this.dropped;
		if (e == null) {
			e = this.dropped = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, this.f.level);
			e.setItemStack(this.knightShield.copy());
			e.setItemTransform(ItemDisplayContext.NONE);
			e.setId(LoreFilmClient.propId());
			e.snapTo(p.x, p.y, p.z, 0.0F, 0.0F);
			FilmActor.LOOSE.add(e);
			this.f.level.addEntity(e);
			this.f.props.add(e);
		} else {
			e.setPos(p.x, p.y, p.z);
		}
		e.setTransformationInterpolationDuration(1);
		e.setTransformationInterpolationDelay(0);
		e.setTransformation(new Transformation(new Vector3f(), turn, new Vector3f(1.04F), null));
	}

	/** Everything in this game's world held where it is, or let go (the knight alone walks through it, {@link FilmActor#free}). */
	private void freeze(boolean on) {
		if (this.frozen != on) {
			this.frozen = on;
			this.f.level.tickRateManager().setFrozen(on);
		}
	}

	/** The knight, once the clock has stopped: his performance is one baked move; here he is only walked along its path, and his things change hands. */
	private void knight(int t) {
		Man k = this.knight;
		if (k == null) {
			return;
		}
		if (t == TeaserKnight.FROM) {
			k.e.pace = 0.0F;
			LoreFilmClient.act(this.f, k.a, "teaser_knight");
			// (his shield rides its own track from here)
			k.e.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		if (t >= TeaserKnight.FROM && t < OPEN_END) {
			int i = Math.min(t - TeaserKnight.FROM, TeaserKnight.WALK.length / 3 - 1) * 3;
			this.walk(k, TeaserKnight.WALK[i], TeaserKnight.WALK[i + 1], TeaserKnight.WALK[i + 2], false);
		} else if (t >= OPEN_END) {
			// the ending: out past the last of them, his helm in his hand
			if (t == OPEN_END) {
				LoreFilmClient.act(this.f, k.a, "teaser_knight_out");
			}
			int i = Math.min(t - OPEN_END, TeaserKnight.OUT.length / 3 - 1) * 3;
			this.walk(k, TeaserKnight.OUT[i], TeaserKnight.OUT[i + 1], TeaserKnight.OUT[i + 2], t == OPEN_END);
		}
		if (t == HELM_OFF) {
			// his helm is in his hand from here: it rides the bone his move carries it on, which has it on his head until it is lifted
			List<String> worn = new ArrayList<>(List.of(KNIGHT));
			for (String piece : KNIGHT_HELM) {
				worn.add(piece + "@prop");
			}
			k.e.harness = worn.toArray(String[]::new);
		}
		if (t == SWORD_HOME) {
			k.e.sheathed = true;
		}
	}

	/** Sets the knight at {@code fw, s} facing {@code way} (radians, 0 along the stage): moved there over the tick, or set down there at once. */
	private void walk(Man k, double fw, double s, double way, boolean snap) {
		Vec3 p = this.at(fw, s, 0.0);
		float yaw = this.f.yawOf(Math.cos(way), Math.sin(way));
		k.f = k.a.f = fw;
		k.s = k.a.s = s;
		if (snap) {
			k.e.snapTo(p.x, p.y, p.z, yaw, 0.0F);
			k.e.yBodyRotO = k.e.yHeadRotO = yaw;
		} else {
			k.e.setPos(p.x, p.y, p.z);
		}
		k.e.setYRot(yaw);
		k.e.setYHeadRot(yaw);
		k.e.setYBodyRot(yaw);
	}

	// ---- time starts ------------------------------------------------------------------------------------------------------

	/** He lets go: the clock runs, and everyone has his way to the enemy, his blows, and whether he lives through them. */
	private void go() {
		this.freeze(false);
		if (this.stopped) {
			this.stopped = false;
			stopClock(false);
		}
		if (this.knight != null) {
			glyphs(this.knight.e, false);
		}
		RandomSource r = this.rnd;
		for (Man m : this.runners) {
			if (m == this.knight) {
				continue;
			}
			m.stopF = m.f;
			m.s0 = m.s;
			double gap = (m.big ? 0.9 : 0.5) + m.rank * 1.02 + Mth.lerp(r.nextDouble(), -0.1, 0.12);
			m.adv = Math.max(0.15, Math.abs(m.f) - gap);
			m.contact = (int)Math.ceil(m.adv / RUN * 20.0);
			if (m.blows == ATTACKS) {
				// four of the eight, one of them a block or a stagger
				String[] seq = new String[5];
				int from = r.nextInt(ATTACKS.length), parry = 1 + r.nextInt(3);
				for (int i = 0, j = 0; i < 5; i++) {
					seq[i] = i == parry ? (r.nextDouble() < 0.6 ? "block" : "stagger") : ATTACKS[(from + 3 * j++) % ATTACKS.length];
				}
				m.blows = seq;
				m.each = 12 + r.nextInt(6);
			}
			double fate = r.nextDouble(), how = r.nextDouble(), when = r.nextDouble();
			if (!m.spared && m.rank == 0 && fate < 0.4) {
				m.dieAt = m.contact + (int)(Mth.lerp(when, 0.05, 1.9) * 20.0);
				m.death = how < 0.7 ? "death_back" : "death_drop";
				m.push = Mth.lerp(how, 0.2, 0.7);
			} else if (!m.spared && m.rank == 1 && fate < 0.16) {
				m.dieAt = m.contact + (int)(Mth.lerp(when, 0.7, 2.6) * 20.0);
				m.death = how < 0.5 ? "death_back" : "death_front";
				m.push = 0.2;
			}
			m.e.pace = -1.0F;
			m.e.moving = Moves.SPRINT;
			m.e.still = Moves.GUARD;
		}
		for (Man m : this.marchers) {
			m.stopF = m.f;
			m.e.pace = -1.0F;
		}
		this.play(SoundEvents.RAVAGER_ROAR, 0.7F, 0.5F);
	}

	/** The lines meeting, {@code since} ticks after time started. */
	private void meet(int since) {
		Film f = this.f;
		for (Man m : this.runners) {
			if (m == this.knight) {
				continue;
			}
			if (m.fallen) {
				// shoved back as he goes down
				int into = since - m.dieAt;
				if (into <= SHOVE) {
					this.set(m, m.fellF - m.side * m.push * smooth(0.0, SHOVE, into), m.s);
				}
				continue;
			}
			if (since <= m.contact) {
				this.set(m, m.stopF + m.side * Math.min(m.adv, RUN * since / 20.0), m.s0);
			}
			if (m.dieAt >= 0 && since >= m.dieAt) {
				this.fell(m, since);
				continue;
			}
			int into = since - m.contact;
			if (into >= 0 && into % m.each == 0) {
				String blow = m.blows[into / m.each % m.blows.length];
				LoreFilmClient.act(f, m.a, blow);
				if (m.rank == 0 && this.rnd.nextInt(3) == 0) {
					boolean stopped = "block".equals(blow);
					LoreFilmClient.sound(f, this.at(m.f, m.s, 1.2), stopped ? SoundEvents.SHIELD_BLOCK.value() : SoundEvents.PLAYER_ATTACK_STRONG, 0.8F + this.rnd.nextFloat() * 0.4F, 0.8F);
				}
			}
		}
		for (Man m : this.marchers) {
			this.set(m, m.stopF - MARCH * since / 20.0, m.s0);
		}
		double u = since / 20.0;
		for (Flag flag : this.flags) {
			this.plant(flag, flag.bearer != null ? flag.bearer.f : flag.f0 + flag.side * RUN * 0.45 * (1.0 - Math.exp(-u / 0.45)), 0.0);
		}
		for (Rider r : this.riders) {
			// on into them, slowing as the press takes the horse; the one in the air comes down among the orcs
			double air = r.leaps ? 0.42 : 0.0, slows = r.leaps ? 0.55 : 0.3, leap = r.leaps ? Mth.clamp(0.5 + u / 0.84, 0.0, 1.0) : 1.0;
			this.ride(r, r.f0 + r.speed * Math.min(u, air) + r.speed * slows * (1.0 - Math.exp(-Math.max(0.0, u - air) / slows)), 1.35 * 4.0 * leap * (1.0 - leap));
			if (r.leaps) {
				if (since == 9) {
					r.horse.setStanding(0);
					LoreFilmClient.act(this.f, r.man.a, "ride");
				}
				for (Man m : this.runners) {
					if (m.side < 0 && !m.fallen && !m.spared && Math.abs(m.s + 4.4) < 1.25 && Math.abs(m.f) < 7.5 && m.f < r.f + 1.2) {
						m.death = "death_back";
						m.push = 1.5;
						this.fell(m, since);
					}
				}
			}
		}
		// the turf torn up where the lines go in
		for (int i = 0; i < DUST && since < 30 && !this.runners.isEmpty(); i++) {
			Man m = this.runners.get(this.rnd.nextInt(this.runners.size()));
			if (m.rank < 2 && !m.fallen) {
				this.kick(m);
			}
		}
	}

	/** {@code m} goes down, {@code since} ticks after time started: his death, the shove that goes with it, and his blood. */
	private void fell(Man m, int since) {
		Film f = this.f;
		m.fallen = true;
		m.dieAt = since;
		m.fellF = m.f;
		LoreFilmClient.act(f, m.a, m.death == null ? "death_back" : m.death);
		m.a.e.hurtTime = m.a.e.hurtDuration = 10;
		Vec3 chest = this.at(m.f, m.s, 1.2 * m.a.scale);
		LoreFilmClient.blood(f, chest, f.way(-m.side, 0.0, 0.2), 9, m.side < 0);
		LoreFilmClient.sound(f, chest, SoundEvents.PLAYER_ATTACK_CRIT, 0.8F, 0.9F);
	}

	/** The film is over, or cut short: the world's clock is let go, and nothing of the stopped one is left on the screen. */
	@Override
	public void end() {
		this.hush();
		if (this.frozen) {
			this.frozen = false;
			this.f.level.tickRateManager().setFrozen(false);
		}
		if (this.stopped) {
			this.stopped = false;
			stopClock(false);
		}
		if (this.knight != null) {
			glyphs(this.knight.e, false);
		}
		FilmActor.LOOSE.clear();
	}

	// ---- a Chrono's stopped clock (Jaymo's Powers, where it is here) ----------------------------------------------------------

	private static @Nullable MethodHandle clockHook, glyphHook;
	private static boolean looked;

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			clockHook = lookup.findStatic(Class.forName("com.jaymospowers.client.power.chrono.ChronoTimeStopClient"), "film", MethodType.methodType(void.class, boolean.class));
			glyphHook = lookup.findStatic(Class.forName("com.jaymospowers.client.power.chrono.ChronoGlyphs"), "mark", MethodType.methodType(void.class, Entity.class, boolean.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.info("lore film teaser: Jaymo's Powers isn't here, so the stopped clock has none of a Chrono's look");
		}
	}

	/** Time Stop's own look and sound on this screen (the tint, the bell, the ticking; and its flash and chime as it lets go). */
	private static void stopClock(boolean on) {
		look();
		if (clockHook != null) {
			try {
				clockHook.invoke(on);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("lore film teaser: the stopped clock's look failed", e);
				clockHook = null;
			}
		}
	}

	/** The glyphs that turn about whoever holds the clock, on {@code who}. */
	private static void glyphs(Entity who, boolean on) {
		look();
		if (glyphHook != null) {
			try {
				glyphHook.invoke(who, on);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("lore film teaser: the glyphs failed", e);
				glyphHook = null;
			}
		}
	}

	@Override
	public long hour() {
		return HOUR;
	}

	/** Whether the film keeps the screen filter {@code id} on (every other is put by while a film plays): the stopped clock's drained gold. */
	@Override
	public boolean keeps(Identifier id) {
		return "jaymospowers".equals(id.getNamespace()) && id.getPath().equals("chrono_slow");
	}

	@Override
	public boolean alone() {
		return true;
	}

	// ---- the camera -------------------------------------------------------------------------------------------------------

	/**
	 * The opening, one move: {tick, eye (f, s, up over the ground there), what it looks at (f, s, up), lens}. From among
	 * the drummers at the far end, up and down the field to the lines as they close, in on the knight as he stops it, and
	 * then with him down the gap between them.
	 */
	static final double[][] OPENING = {
		{0, 45.8, 6.2, 1.43, 53.0, -1.6, 1.64, 47},
		{68, 44.4, 7.0, 2.04, 52.0, -2.0, 1.75, 45},
		{94, 36.5, 6.5, 4.0, 19.0, -7.0, 2.6, 54},
		{120, 23.4, 3.6, 4.7, -4.0, -9.5, 1.6, 58},
		{142, 12.6, 5.4, 4.5, -6.0, -9.5, 1.3, 58},
		{162, 3.6, 8.0, 3.9, -0.9, -10.0, 1.4, 54},
		{180, 0.8, 5.2, 2.25, -0.9, -9.6, 1.6, 50},
		{214, 0.42, 3.9, 1.62, -0.35, -9.6, 1.35, 38},
		{276, 0.42, 0.4, 1.5, -0.10, -5.6, 1.42, 36},
		// (from here it is close on the knight: each key says how far it may be moved in, so it keeps about two blocks off him.
		// Nearer than that a wide field of view bends him, and what he holds toward the eye hides him)
		{298, 0.82, -1.15, 1.66, -0.04, -3.9, 1.62, 36, 1.1},
		{322, 1.02, -1.25, 1.6, -0.04, -3.9, 1.55, 35, 0.95},
		{354, 1.05, -0.9, 1.42, -0.05, -3.9, 1.22, 36, 1.3},
		{376, 0.95, -0.5, 1.3, -0.15, -3.85, 1.02, 37, 1.6},
		{404, 0.90, 0.9, 1.55, -0.15, -2.4, 1.42, 38, 1.8},
		{434, 0.98, 2.5, 1.66, -0.45, 0.2, 1.55, 40, 1.3},
		// (he walks by between the eye and the farmer: it stays where it was drawn, then goes in on the farmer's face)
		{460, 0.95, 3.0, 1.66, -1.2, 2.1, 1.62, 38, 0.2},
		{478, 0.80, 2.95, 1.66, -2.1, 2.4, 1.62, 36, 0.0},
		{528, -1.25, 2.62, 1.66, -2.3, 2.38, 1.63, 34, 0.2}};
	/** The ending: he comes out past the last of them toward it; as time starts it lifts over him to the lines meeting. */
	static final double[][] ENDING = {
		{528, 1.25, 16.5, 1.52, 0.2, 9.5, 1.42, 40},
		{558, 1.3, 16.6, 1.5, 0.3, 11.6, 1.5, 38},
		{580, 1.35, 16.6, 1.55, 0.4, 12.9, 1.58, 37},
		// (he walks out under it here: moved in no further than keeps it beside and over him)
		{598, 1.8, 16.2, 2.3, 0.3, 9.0, 1.6, 44, 0.6},
		{618, 1.6, 14.6, 4.2, 0.0, 2.0, 1.3, 50, 2.0},
		{638, 1.2, 12.4, 5.4, 0.0, -6.0, 1.4, 54},
		{648, 1.0, 11.2, 5.7, 0.0, -9.0, 2.6, 54}};
	/** What jolts it: {tick, how hard (radians), how long it rings}: the clock stopping, and starting. */
	static final double[][] SHAKES = {{STOP, 0.02, 0.3}, {GO + 8.4, 0.012, 0.5}};
	/** What is drawn of the cast is two ticks behind the film's clock (set at a tick's end, moved there over the next): the camera keeps to that. */
	static final double BEHIND = 2.0;

	@Override
	public double[] view(Minecraft minecraft, float t) {
		// (between ticks by the game's real clock: a frozen game says every frame is the tick's end)
		double at = this.f.tick + (this.f.held ? 0.0 : minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true)) - BEHIND;
		boolean out = this.f.tick > OPEN_END;
		double[] shot = out ? this.ending.at(Math.max(at, OPEN_END)) : this.opening.at(Mth.clamp(at, 0.0, OPEN_END));
		double[] eye = FilmCamera.eye(shot, minecraft.options.fov().get());
		double[] him = this.him(out ? Math.max(at, OPEN_END) : Mth.clamp(at, 0.0, OPEN_END), out);
		Vec3 pos = this.over(eye[0], eye[1], eye[2], him), look = this.over(shot[3], shot[4], shot[5], him);
		pos = new Vec3(pos.x, Math.max(pos.y, this.read(this.high, pos.x, pos.z) + EYE_LOW), pos.z);
		this.f.eye = pos;
		Vec3 dir = look.subtract(pos);
		dir = dir.lengthSqr() < 1.0E-6 ? this.f.fwd : dir.normalize();
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z)), pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)));
		float shaken = MotionPrefs.shake();
		if (shaken > 0.0F) {
			for (double[] shake : SHAKES) {
				double u = (at - shake[0]) / 20.0;
				if (u >= 0.0 && u < shake[2] * 2.5) {
					double k = shake[1] * Math.exp(-u / shake[2] * 2.3) * Math.min(1.0, 30.0 * u) * shaken;
					yaw += Math.toDegrees(k * 0.5 * Math.sin(47.0 * u));
					pitch += Math.toDegrees(k * 0.6 * Math.sin(53.0 * u + 1.0));
				}
			}
			// the drums, felt, while the camera is among them
			for (int i = 0; i < this.beats.size() && this.beats.get(i) < 4.0; i += 2) {
				double u = at / 20.0 - this.beats.get(i);
				if (u >= 0.0 && u < 0.4) {
					double k = 0.0035 * Math.exp(-u / 0.16 * 2.3) * Math.min(1.0, 30.0 * u) * shaken;
					yaw += Math.toDegrees(k * 0.5 * Math.sin(47.0 * u));
					pitch += Math.toDegrees(k * 0.6 * Math.sin(53.0 * u + 1.0));
				}
			}
		}
		return new double[] {pos.x, pos.y, pos.z, yaw, pitch};
	}

	// ---- the screen -------------------------------------------------------------------------------------------------------

	static final Identifier LOGO = Identifier.fromNamespaceAndPath("jaymospowers", "textures/gui/title/reason.png");
	static final int LOGO_WIDE = 1024, LOGO_HIGH = 320;
	static final String LINE = "what's yours";

	/** Its fades, the light as the clock stops, the white it goes out on, and the card it ends on: black, the title, and the line beside it. */
	@Override
	public void screen(GuiGraphicsExtractor graphics, float t, int width, int height, int bar) {
		Minecraft minecraft = Minecraft.getInstance();
		float at = this.f.tick + (this.f.held ? 0.0F : minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true));
		if (this.f.tick > CUT) {
			this.card(graphics, minecraft.font, at - CUT - 1.0F, width, height);
			return;
		}
		if (at < 14.0F) {
			graphics.fill(0, 0, width, height, ARGB.color(Math.round((1.0F - at / 14.0F) * 255.0F), 0x05060C));
		}
		float white = this.f.tick <= OPEN_END ? (float)smooth(OPEN_END - 8.0, OPEN_END + 0.5, at) : 1.0F - (at - OPEN_END - 1.0F) / 10.0F;
		float light = Math.max(Mth.clamp(white, 0.0F, 1.0F), at >= STOP + BEHIND ? 0.13F * (float)Math.exp(-(at - STOP - BEHIND) / 1.4) : 0.0F);
		if (light > 0.01F) {
			graphics.fill(0, 0, width, height, ARGB.color(Math.round(light * 255.0F), 0xFFF6DC));
		}
	}

	/** {@code since} ticks into the black: the title comes up out of it, a faint cold light behind, and then the line, set as the title screen sets its own. */
	private void card(GuiGraphicsExtractor graphics, Font font, float since, int width, int height) {
		graphics.fill(0, 0, width, height, 0xFF000000);
		float shown = (float)smooth(11.0, 26.0, since);
		if (shown <= 0.0F) {
			return;
		}
		int w = Math.round(width * 0.58F * (1.0F + 0.010F * since / 20.0F)), h = w * LOGO_HIGH / LOGO_WIDE, x = (width - w) / 2, y = Math.round(height * 0.47F - h * 0.56F);
		int glow = ARGB.color(Math.round(shown * 70.0F), 0x222C4E), none = ARGB.color(0, 0x222C4E), mid = y + h / 2;
		graphics.fillGradient(0, mid - h, width, mid, none, glow);
		graphics.fillGradient(0, mid, width, mid + h, glow, none);
		graphics.blit(RenderPipelines.GUI_TEXTURED, LOGO, x, y, 0.0F, 0.0F, w, h, w, h, ARGB.white(shown));
		float line = (float)smooth(30.0, 36.0, since);
		if (line > 0.02F) {
			// (the title screen's splash: beside the logo's right end, tilted, breathing)
			float size = (1.8F - Mth.abs(Mth.sin((System.currentTimeMillis() % 1000L) / 1000.0F * Mth.TWO_PI) * 0.1F)) * 100.0F / (font.width(LINE) + 32) * w / 256.0F;
			graphics.pose().pushMatrix();
			graphics.pose().translate(x + w * 251.0F / 256.0F, y + h * 67.0F / 80.0F);
			graphics.pose().rotate(-0.34906584F);
			graphics.pose().scale(size, size);
			graphics.centeredText(font, LINE, 0, -8, ARGB.color(Math.round(line * 255.0F), 0xFFFF00));
			graphics.pose().popMatrix();
		}
	}
}
