package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterAtlas;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.ZFighterSpaceMissions;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.outer.Outer;
import com.jaymospowers.power.zfighter.outer.OuterPeople;
import com.jaymospowers.power.zfighter.outer.OuterTrouble;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.pod.PodClass;
import com.jaymospowers.power.zfighter.pod.PodFlight;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.62, Andy's NOEA picks) The space pod's star map, opened by right-clicking a pod. (0.18.4, Andy) Now a solar system: the sun
 * in the middle, Cinder, Home (with the Pale Moon going round it), Rustfall, Glacia and the Verdant World slowly turning on their
 * orbits, and the Maw burning off in the corner. (Andy's solar-day-6 picks) Every world now stands where it really is
 * ({@link Solar#mapPlace}): seen from home, at the same bearing as its light in the sky and its place in deep space; the Pale
 * Moon goes round home on its month and the Verdant World round its giant, and the Maw, the Hollow and the Black Reef stand
 * at their true bearings. Click a world for its card: everything about it (the whole text, never cut), its
 * gravity, how its mission stands, the fuel the trip burns against what the pod holds, and Launch; on a world with a mission, the
 * card of the world you are on also begins or gives up the mission. The future is not on the map, and a pod in the future shows
 * the map dark. The whole panel shrinks to fit small screens. Escape closes it.
 * (0.18.53) Only Home and the worlds whose star charts the pilot has read are on the map ({@link #read}); the server refuses the rest.
 * The blue giant sits on the Verdant World's orbit with the Verdant World going round it (its moon), on the map whenever the
 * Verdant World is.
 * The Hollow, a black hole past the outer orbits, sits in the far corner from the Maw: it can't be picked or flown to, and
 * trips to and from the worlds past it run long ({@link ZFighterSpace#skirtsHollow}).
 * Under way in deep space the same map opens ({@link ZFighterSpace.Open#FLYING}), and picking somewhere sets the ship's course. The places out
 * there that the pilot knows of ({@link SpacePlaces}: belts, wrecks, trade stops, tears) are on it too, as small diamonds.
 * The atlas ({@link ZFighterAtlas}): a world you've come down on wears a small gold pin on the map, and its card says how often
 * you've landed there, where you last did, and where your bed is if your respawn point is there.
 */
public class ZFighterStarMapScreen extends Screen {
	private static final int MAP = 200;
	private static final int CARD_W = 172;
	private static final int PANEL_W = 6 + MAP + 8 + CARD_W + 6;
	private static final int PANEL_H = UiStyle.HEADER + MAP + 8;
	private static final int ACCENT = 0xFF9FB8FF;
	private static final int GOLD = 0xFFFFD866;
	private static final int PARTHENON = 0xFFE0A060;
	private static final int RED = 0xFFFF7060;
	private static final int BUTTON_H = 16;
	/** How far off the world it falls on an incursion's world starts on the map (pixels). */
	private static final double FALLING_FROM = 34.0;
	/** Each world's size on the map (pixels), by destination index (the Verdant World is the small moon round its giant). */
	private static final float[] SIZES = {3, 6, 6, 5, 8, 4};
	private static final float HOME_SIZE = 7.0F, GIANT_SIZE = 9.0F, HOLLOW_SIZE = 5.0F, REEF_SIZE = 26.0F, SOLMERE_SIZE = 6.0F;
	/**
	 * The map is the solar system as {@link Solar#mapPlace} lays it out (deep space's way round, x east and z south), turned
	 * this far (degrees) so every world and the Hollow fit inside the square map. Only the picture turns: bearings from
	 * home stay true.
	 */
	private static final double MAP_TURN = -155.0;
	/** The map's order of worlds: Home first, then the destinations (the future left off). */
	private static final int[] BODIES = {ZFighterSpace.HOME_INDEX, ZFighterSpace.CINDER, ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA,
		ZFighterSpace.GIANT, ZFighterSpace.VERDANT, ZFighterSpace.MAW, ZFighterSpace.SOLMERE};
	/** The other map: the Far Shore's six, round the red sun. */
	private static final int[] SHORE = {ZFighterSpace.HALFDAY, ZFighterSpace.FATHOM, ZFighterSpace.TWAIN, ZFighterSpace.CULLET, ZFighterSpace.LONGBONE, ZFighterSpace.WORKS};
	/** And the last: what's through the Hollow, the Black Reef, and Dimmet for whoever knows of it. */
	private static final int[] REEF = {ZFighterSpace.REEF, ZFighterSpace.DIMMET};
	private static final int SHORE_SUN = 0xFFDA4826, SHORE_ORBIT = 0x40FF8A5A;

	/** Whether the map up isn't our own sun's (for whoever has been, or may go, anywhere else: {@link #turnBox}): the Far Shore's, or if {@link #reef} the Black Reef's. */
	private boolean shore, reef;
	/** Whichever of the other Overworlds' suns the map up is round, or null ({@link #shore} is set with it). */
	private @org.jspecify.annotations.Nullable OtherSun other;

	/** Whichever of the galaxies that only the dark leads to the map up is of, or null ({@link #shore} is set with it). */
	private @org.jspecify.annotations.Nullable Galaxy fresh;

	private final int fuel;
	/** The tank's size, the return stages packed, the pod's class, the worlds with a remembered landing, and whether the next landing is to be somewhere new. */
	private final int maxFuel, stages, clazz, marked;
	private boolean newSpot;
	/** Whether the launch engages the autopilot (the pilot can switch it in flight either way). */
	private boolean autopilot = true;
	/** What a trip from here to each world burns (the last: home), and what the way home from each world burns. */
	private final List<Integer> there, back;
	/** (0.18.50) The grade of the fuel in the tank (0: empty). */
	private final int grade;
	/** (0.18.53) The star charts read: bit w is destination w. */
	private final int read;
	/** Whether the ship is under way out in deep space, and the places out there the pilot knows (a bit each). */
	private final boolean flying;
	private final int places;
	/** What is picked: a world's index, or a place's ({@link SpacePlaces#COURSE} and its number). */
	private int picked;
	private float scale = 1.0F;
	private int ox, oy;

	public ZFighterStarMapScreen(ZFighterSpace.Open open) {
		super(Component.translatable("screen.jaymospowers.zfighter_space"));
		this.fuel = open.fuel();
		this.maxFuel = open.maxFuel();
		this.grade = open.grade();
		this.read = open.read();
		this.stages = open.stages();
		this.clazz = open.clazz();
		this.marked = open.marked();
		this.newSpot = (open.flags() & ZFighterSpace.Open.NEW_SPOT) != 0;
		this.there = open.there();
		this.back = open.back();
		this.places = open.places();
		this.flying = (open.flags() & ZFighterSpace.Open.FLYING) != 0;
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ZFighterSpace.Open.TYPE,
			(payload, ctx) -> ctx.client().gui.setScreen(new ZFighterStarMapScreen(payload)));
	}

	@Override
	protected void init() {
		this.scale = Math.min(1.0F, Math.min((this.width - 8) / (float)PANEL_W, (this.height - 8) / (float)PANEL_H));
		this.ox = Math.round((this.width - PANEL_W * this.scale) / 2.0F);
		this.oy = Math.round((this.height - PANEL_H * this.scale) / 2.0F);
		LocalPlayer player = this.minecraft.player;
		ZFighterSpace.Dest here = player == null ? null : ZFighterSpace.here(player.level());
		this.reef = player != null && ZFighterSpace.charted(this.read, ZFighterSpace.REEF) && Hollow.there(player);
		this.other = player == null ? null : player.level().dimension() == SpaceFlight.DEEP_SPACE ? OtherSun.at(player.position()) : OtherSun.of(player.level());
		if (this.other != null && !shown(this.other.dest())) {
			this.other = null;
		}
		this.fresh = player == null ? null : player.level().dimension() == SpaceFlight.DEEP_SPACE ? Galaxy.at(player.position()) : OuterWorld.of(player) != null ? OuterWorld.of(player).galaxy : null;
		if (this.fresh != null && !this.fresh.fresh()) {
			this.fresh = null;
		}
		this.shore = this.reef || this.other != null || this.fresh != null || player != null && ZFighterSpace.charted(this.read, ZFighterSpace.HALFDAY) && com.jaymospowers.power.zfighter.farshore.FarShore.there(player);
		first();
		if (here != null) {
			for (int i = 0; i < ZFighterSpace.DESTS.length; i++) {
				if (ZFighterSpace.DESTS[i] == here && i != ZFighterSpace.FUTURE && shown(i)) {
					this.picked = i;
				}
			}
		}
	}

	/** The first world of the map that's up, picked. */
	private void first() {
		this.picked = ZFighterSpace.HOME_INDEX;
		for (int index : bodies()) {
			if (index != ZFighterSpace.HOME_INDEX && shown(index)) {
				this.picked = index;
				break;
			}
		}
	}

	private int[] bodies() {
		if (this.fresh != null || !this.shore) {
			// (those found out on the rim, or by the sun of one of the new galaxies, which can be flown to itself)
			Galaxy galaxy = this.fresh != null ? this.fresh : Galaxy.OURS;
			java.util.stream.IntStream found = java.util.Arrays.stream(OuterWorld.values()).filter(world -> world.galaxy == galaxy && shown(world.course())).mapToInt(OuterWorld::course);
			return java.util.stream.IntStream.concat(this.fresh != null ? java.util.stream.IntStream.of(SpacePlaces.course(galaxy)) : java.util.Arrays.stream(BODIES), found).toArray();
		}
		return this.reef ? REEF : this.other != null ? new int[] {this.other.dest()} : this.shore ? SHORE : BODIES;
	}

	/** The button that turns the map over to the next galaxy's, in its corner. */
	private int[] turnBox() {
		return new int[] {8, UiStyle.HEADER + 2, 92, 13};
	}

	private boolean turns() {
		return true;
	}

	/** Which map is next: the Far Shore's after ours, then the Reef's, then each of the other Overworlds', then ours again; those not known passed over. */
	private int next() {
		if (this.fresh != null) {
			int on = this.fresh.ordinal() + 1;
			return on < Galaxy.values().length ? on : 0;
		}
		int up = !this.shore ? 0 : this.reef ? 2 : this.other != null ? 3 + this.other.ordinal() : 1;
		for (int next = up + 1; next < 3 + OtherSun.values().length; next++) {
			if (shown(next == 1 ? ZFighterSpace.HALFDAY : next == 2 ? ZFighterSpace.REEF : OtherSun.values()[next - 3].dest())) {
				return next;
			}
		}
		return Galaxy.CORVID.ordinal();
	}

	private static final String[] NEXT = {"our_sun", "far_shore", "reef_dark", "hush_sun", "wroth_sun", "spared_sun", "corvid_sun", "tessaly_sun", "crown_sun"};

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---------------------------------------------------------------- where things are (in panel pixels)

	/** (0.18.53) Whether {@code index} is on the map: Home, or a world whose chart is read. */
	private boolean shown(int index) {
		return SpacePlaces.galaxy(index) != null || this.minecraft != null && this.minecraft.player != null && Outer.knows(this.minecraft.player, index) || index == ZFighterSpace.HOME_INDEX || ZFighterSpace.charted(this.read, index);
	}

	/** Wall-clock minutes, for the Hollow's swirl. */
	private float time() {
		return (System.currentTimeMillis() % 3_600_000L) / 60_000.0F;
	}

	/** Home's clock, which the moon's month and the Verdant World's turn round its giant run on. */
	private long clock() {
		return this.minecraft == null || this.minecraft.level == null ? 0L : this.minecraft.level.getOverworldClockTime();
	}

	/** Where {@code index} (or {@link Solar#HOLLOW}) is drawn on the map, and its size: {x, y, size}. */
	private float[] at(int index) {
		float cx = 6 + MAP / 2.0F, cy = UiStyle.HEADER + MAP / 2.0F;
		if (SpacePlaces.is(index) || OuterTrouble.is(index)) {
			return place(cx, cy, index);
		}
		if (SpacePlaces.galaxy(index) != null) {
			return new float[] {cx, cy, 10.0F};
		}
		if (OuterWorld.is(index)) {
			float[] p = place(cx, cy, index);
			p[2] = this.fresh != null ? 7.0F : 4.0F;
			return p;
		}
		double[] p = Solar.mapPlace(index, clock());
		if (p == null) {
			return new float[] {cx, cy, 0.0F};
		}
		double turn = Math.toRadians(MAP_TURN), c = Math.cos(turn), s = Math.sin(turn);
		float size = index == ZFighterSpace.HOME_INDEX ? HOME_SIZE : index == ZFighterSpace.GIANT ? GIANT_SIZE : index == ZFighterSpace.REEF ? REEF_SIZE
			: index == ZFighterSpace.SOLMERE ? SOLMERE_SIZE : index > ZFighterSpace.SOLMERE ? (float) (SpaceFlight.size(index) / (OtherSun.is(index) ? 12.0 : 22.0))
			: index == Solar.HOLLOW ? HOLLOW_SIZE : SIZES[index];
		if (index == Solar.HOLLOW && this.reef) {
			// (its other end)
			p = new double[] {(Hollow.FAR.x - Hollow.REEF.x) / Solar.SCALE, (Hollow.FAR.z - Hollow.REEF.z) / Solar.SCALE};
		}
		return new float[] {cx + (float)(p[0] * c - p[1] * s), cy + (float)(p[0] * s + p[1] * c), size};
	}

	/** How far out from the middle a place can be drawn (pixels): one that's farther stands at the map's edge, the way it lies. */
	private static final float EDGE = MAP / 2.0F - 5.0F;

	private static final double FRESH_SCALE = 62.0;

	private float[] place(float cx, float cy, int index) {
		Vec3 off = SpacePlaces.centre(index).subtract(middle());
		// (the new galaxies' worlds go farther out: their map is drawn smaller)
		double turn = Math.toRadians(MAP_TURN), c = Math.cos(turn), s = Math.sin(turn), scale = this.fresh != null ? FRESH_SCALE : Solar.SCALE, x = off.x / scale, z = off.z / scale;
		float px = (float) (x * c - z * s), py = (float) (x * s + z * c), far = Math.max(Math.abs(px), Math.abs(py)), in = far > EDGE ? EDGE / far : 1.0F;
		return new float[] {cx + px * in, cy + py * in, 2.0F};
	}

	/** The middle of the galaxy whose map is up. */
	private Vec3 middle() {
		return this.fresh != null ? this.fresh.centre() : this.reef ? Hollow.REEF : this.other != null ? this.other.sun : this.shore ? com.jaymospowers.power.zfighter.farshore.FarShore.SUN : Vec3.ZERO;
	}

	/** The places on the map that's up (their courses). */
	private List<Integer> placesHere() {
		List<Integer> here = new java.util.ArrayList<>();
		Vec3 middle = middle();
		for (int i = 0; i < SpacePlaces.ALL.size(); i++) {
			// (the Hollow has a picture of its own, and is only picked as what leads to the Reef)
			if ((this.places & 1 << i) != 0 && SpacePlaces.ALL.get(i).kind() != SpacePlaces.Kind.HOLLOW
				&& com.jaymospowers.power.zfighter.farshore.FarShore.together(SpacePlaces.ALL.get(i).centre(), middle)) {
				here.add(SpacePlaces.COURSE + i);
			}
		}
		if (this.fresh != null || !this.shore) {
			for (OuterTrouble one : OuterTrouble.in(this.fresh != null ? this.fresh : Galaxy.OURS)) {
				here.add(one.course());
			}
		}
		return here;
	}

	private int bodyAt(double mx, double my) {
		int best = Integer.MIN_VALUE;
		double bestD = Double.MAX_VALUE;
		for (int index : bodies()) {
			if (!shown(index)) {
				continue;
			}
			float[] p = at(index);
			double dx = mx - p[0], dy = my - p[1];
			double d = dx * dx + dy * dy;
			double reach = p[2] + 5.0;
			if (d < reach * reach && d < bestD) {
				bestD = d;
				best = index;
			}
		}
		if (best == Integer.MIN_VALUE) {
			for (int index : placesHere()) {
				float[] p = at(index);
				double d = (mx - p[0]) * (mx - p[0]) + (my - p[1]) * (my - p[1]);
				if (d < 25.0 && d < bestD) {
					bestD = d;
					best = index;
				}
			}
		}
		return best;
	}

	private int cardX() {
		return 6 + MAP + 8;
	}

	/** The card's action buttons: launch, and begin or give up a mission. */
	private int[] launchBox() {
		return new int[] {cardX(), PANEL_H - 8 - BUTTON_H, CARD_W, BUTTON_H};
	}

	private int[] missionBox() {
		return new int[] {cardX(), PANEL_H - 8 - BUTTON_H * 2 - 45, CARD_W, BUTTON_H};
	}

	/** The autopilot switch above the launch button. */
	private int[] autoBox() {
		return new int[] {cardX(), PANEL_H - 8 - BUTTON_H - 36, CARD_W, 12};
	}

	/** How far off the air of {@code index} is from the world you are on (blocks of deep space), or -1 when either isn't out there. */
	private static double way(LocalPlayer player, int index) {
		boolean out = player.level().dimension() == SpaceFlight.DEEP_SPACE;
		int from = Outer.index(player.level(), player.getX());
		Vec3 here = out ? player.position() : SpaceFlight.centre(from), there = SpacePlaces.centre(index);
		return here == null || there == null ? -1.0 : Math.max(0.0, com.jaymospowers.power.zfighter.farshore.FarShore.way(here, there) - (out ? 0.0 : SpaceFlight.size(from)) - SpacePlaces.size(index));
	}

	// ---------------------------------------------------------------- what the card says

	private boolean inFuture(LocalPlayer player) {
		ZFighterSpace.Dest here = ZFighterSpace.here(player.level());
		return here != null && here.level() == ZFighterSpace.DESTS[ZFighterSpace.FUTURE].level();
	}

	private boolean isHere(LocalPlayer player, int index) {
		if (SpacePlaces.only(index)) {
			return false;
		}
		if (OuterWorld.is(index)) {
			return Outer.index(player.level(), player.getX()) == index;
		}
		ZFighterSpace.Dest here = ZFighterSpace.here(player.level());
		if (index == ZFighterSpace.HOME_INDEX) {
			// (out on a trade stop, home is somewhere to go)
			return here == null && player.level().dimension() != SpaceFlight.DEEP_SPACE && !OuterWorld.on(player.level());
		}
		return here == ZFighterSpace.DESTS[index];
	}

	private String key(int index) {
		return index == ZFighterSpace.HOME_INDEX ? "home" : ZFighterSpace.DESTS[index].key();
	}

	/** Why the pod can't fly to {@code index} now, or null if it can. */
	private @Nullable Component blocked(LocalPlayer player, int index) {
		if (inFuture(player)) {
			return Component.translatable("screen.jaymospowers.zfighter_space.dead");
		}
		if (LostWorlds.seen(index)) {
			return Component.translatable("screen.jaymospowers.zfighter_space.gone");
		}
		if (this.flying) {
			// (whether a world will have the ship is the server's to say)
			return null;
		}
		if (index != ZFighterSpace.HOME_INDEX && isHere(player, index)) {
			return Component.translatable("screen.jaymospowers.zfighter_space.you_are_here");
		}
		int cost = cost(player, index);
		if (this.fuel < cost && !(spareLift(player) && this.stages > 0)) {
			return Component.translatable("screen.jaymospowers.zfighter_space.short", cost - this.fuel);
		}
		if (tooCoarse(player, index)) {
			return Component.translatable("screen.jaymospowers.zfighter_space.grade_short", PodFuel.roman(PodFuel.needed(index)));
		}
		return null;
	}

	/** (0.18.50) Whether the tank's fuel is too poor a grade to reach {@code index} (a creative pilot needs no grade). */
	private boolean tooCoarse(LocalPlayer player, int index) {
		return !player.isCreative() && this.grade < PodFuel.needed(index);
	}

	/** Whether a return stage would lift the pod off this world with a dry tank. */
	private boolean spareLift(LocalPlayer player) {
		return ZFighterSpace.needsStage(player.level().dimension());
	}

	private int cost(LocalPlayer player, int index) {
		if (player.isCreative()) {
			return 0;
		}
		int at = index == ZFighterSpace.HOME_INDEX || index >= SpacePlaces.COURSE ? this.there.size() - 1 : index;
		return at >= 0 && at < this.there.size() ? this.there.get(at) : ZFighterSpace.cost(index, player.level().dimension());
	}

	private Component status(int index, ZFighterSpaceMissions.Data data) {
		int planet = ZFighterSpaceMissions.planetAt(index);
		if (planet < 0) {
			return Component.empty();
		}
		if (data.freedPlanet(planet)) {
			return ZFighterSpaceMissions.title(planet, ZFighterSpaceMissions.FREE);
		}
		if (data.conqueredPlanet(planet)) {
			return ZFighterSpaceMissions.title(planet, ZFighterSpaceMissions.CONQUER);
		}
		int value = data.of(planet);
		if (ZFighterSpaceMissions.mode(value) != 0) {
			boolean free = ZFighterSpaceMissions.mode(value) == ZFighterSpaceMissions.FREE;
			if (ZFighterSpaceMissions.phase(value) == 0) {
				return Component.translatable(free ? "screen.jaymospowers.zfighter_space.captains" : "screen.jaymospowers.zfighter_space.champions",
					ZFighterSpaceMissions.count(value), ZFighterSpaceMissions.CAPTAINS);
			}
			return Component.translatable(free ? "screen.jaymospowers.zfighter_space.boss" : "screen.jaymospowers.zfighter_space.flag");
		}
		return Component.translatable("screen.jaymospowers.zfighter_space.mission_open");
	}

	// ---------------------------------------------------------------- drawing

	/** Whether the mouse is on the picked world's picture and name (its hover box tells what it's like). */
	private boolean aboutHovered;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		LocalPlayer player = this.minecraft.player;
		if (player == null) {
			return;
		}
		double mx = (mouseX - this.ox) / this.scale, my = (mouseY - this.oy) / this.scale;
		graphics.pose().pushMatrix();
		graphics.pose().translate(this.ox, this.oy);
		graphics.pose().scale(this.scale, this.scale);
		boolean dark = inFuture(player);
		UiStyle.panel(graphics, 0, 0, PANEL_W, PANEL_H, ACCENT);
		UiStyle.header(graphics, this.font, 0, 0, PANEL_W, null, this.title,
			Component.translatable(dark ? "screen.jaymospowers.zfighter_space.dead" : "screen.jaymospowers.zfighter_space.sub"), ACCENT, PANEL_W - 110);
		fuelGauge(graphics);
		map(graphics, player, mx, my, dark);
		card(graphics, player, mx, my, dark);
		graphics.pose().popMatrix();
		super.extractRenderState(graphics, mouseX, mouseY, a);
		if (this.aboutHovered) {
			UiStyle.hover(graphics, this.font, Component.translatable("space.jaymospowers.dest." + key(this.picked)),
				Component.translatable("space.jaymospowers." + key(this.picked) + ".about"), mouseX, mouseY);
		}
	}

	private void fuelGauge(GuiGraphicsExtractor graphics) {
		int right = PANEL_W - 8;
		UiStyle.lineRight(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.fuel_grade", this.fuel, this.maxFuel,
			PodFuel.roman(this.grade)), right, 7, 96, GOLD);
		UiStyle.bar(graphics, right - 96, 19, 96, 5, this.fuel / (float)this.maxFuel, 0xFFFF9A30);
	}

	private void map(GuiGraphicsExtractor graphics, LocalPlayer player, double mx, double my, boolean dark) {
		int x0 = 6, y0 = UiStyle.HEADER;
		graphics.fill(x0, y0, x0 + MAP, y0 + MAP, 0xFF05060E);
		if (this.reef && !dark) {
			graphics.fill(x0, y0, x0 + MAP, y0 + MAP, 0xFF020204);
		}
		ZFighterSpaceArt.stars(graphics, x0, y0, MAP, MAP, this.reef && !dark ? 5 : 90, 4242);
		float cx = x0 + MAP / 2.0F, cy = y0 + MAP / 2.0F;
		if (dark) {
			// a lifetime on: the sun gone cold, nothing on the orbits
			ZFighterSpaceArt.disc(graphics, cx, cy, 8, 0xFF3A1810);
			return;
		}
		graphics.enableScissor(x0, y0, x0 + MAP, y0 + MAP);
		if (this.fresh != null) {
			for (int index : bodies()) {
				float[] p = at(index);
				if (OuterWorld.is(index)) {
					ZFighterSpaceArt.orbit(graphics, cx, cy, (float) Math.hypot(p[0] - cx, p[1] - cy), 0x40000000 | this.fresh.rgb());
				}
			}
			float r = (float) (this.fresh.sunRadius() / 50.0);
			ZFighterSpaceArt.disc(graphics, cx, cy, r + 5.0F, 0x30000000 | this.fresh.rgb());
			ZFighterSpaceArt.disc(graphics, cx, cy, r + 1.0F, 0xFF000000 | this.fresh.rgb());
			ZFighterSpaceArt.disc(graphics, cx, cy, r, 0xFF000000 | this.fresh.core());
		} else if (this.other != null) {
			float[] p = at(this.other.dest());
			int light = this.other.rgb();
			ZFighterSpaceArt.orbit(graphics, cx, cy, (float) Math.hypot(p[0] - cx, p[1] - cy), 0x40000000 | light);
			float r = (float) (this.other.sunRadius() / 32.0);
			ZFighterSpaceArt.disc(graphics, cx, cy, r + 4.0F, 0x30000000 | light);
			ZFighterSpaceArt.disc(graphics, cx, cy, r, 0xFF000000 | light);
			ZFighterSpaceArt.disc(graphics, cx, cy, r * 0.65F, 0x70FFFFFF);
		} else if (this.shore && !this.reef) {
			for (int index : SHORE) {
				float[] p = at(index);
				ZFighterSpaceArt.orbit(graphics, cx, cy, (float) Math.hypot(p[0] - cx, p[1] - cy), SHORE_ORBIT);
			}
			ZFighterSpaceArt.disc(graphics, cx, cy, 20, 0x30FF5226);
			ZFighterSpaceArt.disc(graphics, cx, cy, 16, SHORE_SUN);
			ZFighterSpaceArt.disc(graphics, cx, cy, 11, 0xFFFF9A48);
		}
		int[] orbiting = {ZFighterSpace.CINDER, ZFighterSpace.HOME_INDEX, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.VERDANT};
		double[] orbits = {Solar.CINDER_ORBIT, Solar.HOME_ORBIT, Solar.RUSTFALL_ORBIT, Solar.GLACIA_ORBIT, Solar.VERDANT_ORBIT};
		for (int i = 0; !this.shore && i < orbiting.length; i++) {
			if (shown(orbiting[i])) {
				ZFighterSpaceArt.orbit(graphics, cx, cy, (float)orbits[i], 0x40A0B0FF);
			}
		}
		float[] hollow = at(Solar.HOLLOW);
		if (!this.shore) {
			ZFighterSpaceArt.sun(graphics, cx, cy, 9);
		}
		if (!this.shore || this.reef) {
			ZFighterSpaceArt.hollow(graphics, hollow[0], hollow[1], HOLLOW_SIZE, time() * 60.0F);
		}
		int hover = bodyAt(mx, my);
		for (int index : placesHere()) {
			float[] p = at(index);
			diamond(graphics, p[0], p[1], index == this.picked ? GOLD : index == hover ? 0xFFFFFFFF : !OuterTrouble.is(index) ? 0xFFB8C4D8 : System.currentTimeMillis() / 500L % 2L == 0L ? 0xFFFF7A4A : 0xFFA04A30);
		}
		for (int index : bodies()) {
			if (!shown(index)) {
				continue;
			}
			float[] p = at(index);
			if (SpacePlaces.galaxy(index) != null) {
				// (its sun is drawn: only whether it's picked)
				if (index == this.picked || index == hover) {
					ZFighterSpaceArt.ring(graphics, p[0], p[1], p[2] + 4.0F, index == this.picked ? GOLD : 0xA0FFFFFF, 1);
				}
				continue;
			}
			ZFighterSpaceArt.world(graphics, LostWorlds.seen(index) ? ZFighterSpace.MAW : index, p[0], p[1], p[2], cx, cy);
			if (index != ZFighterSpace.HOME_INDEX && !isHere(player, index) && tooCoarse(player, index)) {
				// (0.18.50) the tank's fuel can't reach it: greyed over
				ZFighterSpaceArt.disc(graphics, p[0], p[1], p[2], 0xB0101018);
			}
			if (index == this.picked) {
				ZFighterSpaceArt.ring(graphics, p[0], p[1], p[2] + 3.0F, GOLD, 1);
			} else if (index == hover) {
				ZFighterSpaceArt.ring(graphics, p[0], p[1], p[2] + 3.0F, 0xA0FFFFFF, 1);
			}
			if (ZFighterAtlas.of(player, index) != null) {
				// the atlas: you've been down there
				int px = Math.round(p[0] + p[2]), py = Math.round(p[1] - p[2]) - 2;
				graphics.fill(px, py, px + 2, py + 2, GOLD);
				graphics.fill(px, py + 2, px + 1, py + 4, GOLD);
			}
			if (isHere(player, index)) {
				// you are here: a small marker over the world
				int tx = Math.round(p[0]), ty = Math.round(p[1] - p[2] - 7);
				graphics.fill(tx - 2, ty, tx + 3, ty + 1, 0xFF7CFF7C);
				graphics.fill(tx - 1, ty + 1, tx + 2, ty + 2, 0xFF7CFF7C);
				graphics.fill(tx, ty + 2, tx + 1, ty + 3, 0xFF7CFF7C);
			}
		}
		falling(graphics);
		parthenon(graphics);
		graphics.disableScissor();
		if (turns()) {
			int[] box = turnBox();
			button(graphics, box, Component.translatable("screen.jaymospowers.zfighter_space." + NEXT[next()]), true,
				UiStyle.over((int) mx, (int) my, box[0], box[1], box[2], box[3]));
		}
		if (this.read == 0) {
			// (0.18.53) no chart read yet: only Home is on the map
			UiStyle.lineCentred(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.uncharted"), x0 + MAP / 2, y0 + MAP - 14, MAP - 12,
				UiStyle.HINT);
		}
		double hdx = mx - hollow[0], hdy = my - hollow[1];
		if ((!this.shore || this.reef) && hover == Integer.MIN_VALUE && hdx * hdx + hdy * hdy < (HOLLOW_SIZE + 5.0F) * (HOLLOW_SIZE + 5.0F)) {
			UiStyle.lineCentred(graphics, this.font, Component.translatable("space.jaymospowers.hollow"), Math.round(hollow[0]),
				Math.round(hollow[1] + HOLLOW_SIZE + 6.0F), 90, UiStyle.TEXT);
		}
		if (hover != Integer.MIN_VALUE) {
			float[] p = at(hover);
			// (one by the edge is named inside it)
			UiStyle.lineCentred(graphics, this.font, FlightClient.place(hover), Mth.clamp(Math.round(p[0]), x0 + 46, x0 + MAP - 46),
				Math.min(Math.round(p[1] + p[2] + 4), y0 + MAP - 10), 90, UiStyle.TEXT);
		}
	}

	private static void diamond(GuiGraphicsExtractor graphics, float cx, float cy, int colour) {
		int x = Math.round(cx), y = Math.round(cy);
		for (int i = -2; i <= 2; i++) {
			int half = 2 - Math.abs(i);
			graphics.fill(x - half, y + i, x + half + 1, y + i + 1, colour);
		}
	}

	/** A place's card: its name, what kind of place it is, how far it is, and the course. */
	private void placeCard(GuiGraphicsExtractor graphics, LocalPlayer player, double mx, double my) {
		int x = cardX(), y = UiStyle.HEADER, w = CARD_W;
		this.aboutHovered = false;
		OuterWorld outer = OuterWorld.of(this.picked);
		Galaxy galaxy = SpacePlaces.galaxy(this.picked);
		if (outer != null || galaxy != null) {
			boolean here = isHere(player, this.picked);
			String about = outer != null ? "space.jaymospowers.outer.kind." + outer.kind.key : "space.jaymospowers.galaxy.about";
			graphics.fill(x, y, x + w, y + 46, 0xFF05060E);
			ZFighterSpaceArt.stars(graphics, x, y, w, 46, 22, 77 + this.picked);
			if (outer != null) {
				ZFighterSpaceArt.world(graphics, this.picked, x + 26, y + 23, 18, x - 20, y);
			} else {
				ZFighterSpaceArt.disc(graphics, x + 26, y + 23, 15.0F, 0x30000000 | galaxy.rgb());
				ZFighterSpaceArt.disc(graphics, x + 26, y + 23, 9.0F, 0xFF000000 | galaxy.core());
			}
			UiStyle.line(graphics, this.font, FlightClient.place(this.picked), x + 50, y + 8, w - 54, here ? GOLD : ACCENT);
			UiStyle.line(graphics, this.font, here ? Component.translatable("screen.jaymospowers.zfighter_space.you_are_here") : outer != null ? outer.galaxy.title()
				: Component.translatable("space.jaymospowers.galaxy.far"), x + 50, y + 20, w - 54, here ? 0xFF7CFF7C : UiStyle.DIM);
			if (outer != null) {
				UiStyle.line(graphics, this.font, Component.translatable("space.jaymospowers.outer.weight", Math.round(outer.gravity * 100.0)), x + 50, y + 32, w - 54, UiStyle.DIM);
			}
			OuterPeople people = outer == null ? null : OuterPeople.of(outer);
			UiStyle.wrapped(graphics, this.font, people == null ? Component.translatable(about) : Component.translatable("space.jaymospowers.outer.home", people.title(), Component.translatable(about)), x + 2, y + 52, w - 8, 8, 9, UiStyle.DIM, true);
			go(graphics, player, mx, my, here);
			return;
		}
		OuterTrouble trouble = OuterTrouble.of(this.picked);
		String kind = trouble != null ? "trouble." + trouble.what().key() : OuterTrouble.is(this.picked) ? "trouble.over" : SpacePlaces.at(this.picked).kind().name().toLowerCase(java.util.Locale.ROOT);
		graphics.fill(x, y, x + w, y + 46, 0xFF05060E);
		ZFighterSpaceArt.stars(graphics, x, y, w, 46, 22, 77 + this.picked);
		diamond(graphics, x + 24, y + 23, GOLD);
		ZFighterSpaceArt.ring(graphics, x + 24, y + 23, 9.0F, 0x60FFD866, 1);
		UiStyle.line(graphics, this.font, FlightClient.place(this.picked), x + 50, y + 8, w - 54, ACCENT);
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.place." + kind), x + 50, y + 20, w - 54, UiStyle.DIM);
		UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.place." + kind + ".about"), x + 2, y + 52, w - 8, 6, 9, UiStyle.DIM, true);
		go(graphics, player, mx, my, false);
	}

	/** Each world an incursion is falling on, ringed in red, and the other world coming in at it from its own side. */
	private void falling(GuiGraphicsExtractor graphics) {
		Incursion.seen().forEach(state -> falling(graphics, state));
	}

	private void falling(GuiGraphicsExtractor graphics, Incursion.State state) {
		Vec3 from = Incursion.centre(state), to = state.on() ? SpaceFlight.centre(state.target()) : null;
		if (from == null || to == null || !shown(state.target()) || this.reef || this.fresh != null || OtherSun.of(state.target()) != this.other
			|| this.other == null && com.jaymospowers.power.zfighter.farshore.ShoreWorld.is(state.target()) != this.shore) {
			return;
		}
		float[] p = at(state.target());
		double turn = Math.toRadians(MAP_TURN), c = Math.cos(turn), s = Math.sin(turn);
		double dx = from.x - to.x, dz = from.z - to.z, length = Math.max(1.0E-3, Math.sqrt(dx * dx + dz * dz));
		double off = p[2] + 4.0 + FALLING_FROM * (1.0 - state.near());
		float x = p[0] + (float)((dx * c - dz * s) / length * off), y = p[1] + (float)((dx * s + dz * c) / length * off);
		ZFighterSpaceArt.ring(graphics, p[0], p[1], p[2] + 1.5F + (float)Math.abs(Math.sin(System.currentTimeMillis() / 600.0)) * 1.5F, RED, 1);
		ZFighterSpaceArt.disc(graphics, x, y, 3.0F, 0xFF6A2A22);
		ZFighterSpaceArt.disc(graphics, x, y, 1.5F, RED);
	}

	/** The world the Parthenon is over, ringed, and the Parthenon beside it with its roots down. */
	private void parthenon(GuiGraphicsExtractor graphics) {
		Parthenon.Star star = Parthenon.seen();
		if (!star.on() || this.shore || !shown(star.world())) {
			return;
		}
		float[] p = at(star.world());
		float x = p[0] + p[2] + 5.0F + 14.0F * (1.0F - star.near()), y = p[1] - p[2] - 3.0F - 8.0F * (1.0F - star.near());
		if (star.holds()) {
			ZFighterSpaceArt.ring(graphics, p[0], p[1], p[2] + 1.5F, PARTHENON, 1);
		}
		ZFighterSpaceArt.disc(graphics, x, y, 3.5F, 0xFF3A332E);
		ZFighterSpaceArt.disc(graphics, x, y, 1.5F, PARTHENON);
	}

	private void card(GuiGraphicsExtractor graphics, LocalPlayer player, double mx, double my, boolean dark) {
		int x = cardX(), y = UiStyle.HEADER, w = CARD_W;
		int index = this.picked;
		if (index >= SpacePlaces.COURSE) {
			placeCard(graphics, player, mx, my);
			return;
		}
		boolean here = isHere(player, index);
		ZFighterSpaceMissions.Data data = ZFighterSpaceMissions.of(player);
		// the world, big
		graphics.fill(x, y, x + w, y + 46, 0xFF05060E);
		ZFighterSpaceArt.stars(graphics, x, y, w, 46, 22, 77 + index);
		ZFighterSpaceArt.world(graphics, LostWorlds.seen(index) ? ZFighterSpace.MAW : index, x + 26, y + 23, 18, x - 20, y);
		UiStyle.line(graphics, this.font, Component.translatable("space.jaymospowers.dest." + key(index)), x + 50, y + 8, w - 54, here ? GOLD : ACCENT);
		UiStyle.line(graphics, this.font, Component.translatable("space.jaymospowers." + key(index) + ".gravity"), x + 50, y + 20, w - 54, UiStyle.DIM);
		if (here) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.you_are_here"), x + 50, y + 32, w - 54, 0xFF7CFF7C);
		} else if (!dark && !this.flying) {
			// (0.18.50) the grade of fuel the trip needs
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.needs_grade", PodFuel.roman(PodFuel.needed(index))), x + 50,
				y + 32, w - 54, tooCoarse(player, index) ? RED : UiStyle.DIM);
		}
		// (Andy's menu picks, 2026-12-03) what the world is like is the hover box over its picture and name, not a block of text
		this.aboutHovered = mx >= x && mx < x + w && my >= y && my < y + 46;
		int ty = y + 52;
		Parthenon.Star star = Parthenon.seen();
		if (star.on() && star.world() == index) {
			UiStyle.line(graphics, this.font, star.holds() ? Component.translatable("screen.jaymospowers.zfighter_space.parthenon", star.day(), Parthenon.HOLD_DAYS)
				: Component.translatable("screen.jaymospowers.zfighter_space.parthenon_coming"), x + 2, ty, w - 6, PARTHENON);
			ty += 11;
		}
		int planet = index == ZFighterSpace.HOME_INDEX ? -1 : ZFighterSpaceMissions.planetAt(index);
		if (planet >= 0) {
			UiStyle.line(graphics, this.font, status(index, data), x + 2, ty, w - 6, GOLD);
			ty += 11;
		}
		ZFighterAtlas.Pin pin = index == ZFighterSpace.HOME_INDEX ? null : ZFighterAtlas.of(player, index);
		if (pin != null) {
			UiStyle.line(graphics, this.font, pin.landings() == 1
				? Component.translatable("screen.jaymospowers.zfighter_space.atlas_landed_once", pin.landed().getX(), pin.landed().getZ())
				: Component.translatable("screen.jaymospowers.zfighter_space.atlas_landed", pin.landings(), pin.landed().getX(), pin.landed().getZ()),
				x + 2, ty, w - 6, UiStyle.DIM);
			ty += 10;
			if (pin.bed().isPresent()) {
				UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.atlas_bed", pin.bed().get().getX(), pin.bed().get().getZ()),
					x + 2, ty, w - 6, UiStyle.DIM);
				ty += 10;
			}
		}
		if (index == ZFighterSpace.HOME_INDEX && !dark && !this.flying) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.pod_class", PodClass.values()[Math.max(0, Math.min(this.clazz, PodClass.values().length - 1))].displayName()), x + 2, ty, w - 6,
				UiStyle.DIM);
			ty += 10;
		}
		if (index != ZFighterSpace.HOME_INDEX && !here && !dark && !this.flying && index < this.back.size()) {
			// what it takes to lift off again from there: fuel, or a return stage
			int home = player.isCreative() ? 0 : this.back.get(index);
			int need = cost(player, index) + home;
			boolean shortFuel = this.maxFuel < need;
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.back", home, this.stages),
				x + 2, ty, w - 6, !player.isCreative() && this.stages < 1 && this.fuel < need ? RED : UiStyle.DIM);
			ty += 10;
			if (shortFuel) {
				UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.back_tank", need), x + 2, ty, w - 6, RED);
				ty += 10;
			}
		}
		if (com.jaymospowers.power.zfighter.outer.OuterLaw.owes(player)) {
			// how they stand with the law out here
			com.jaymospowers.power.zfighter.outer.OuterLaw.Name law = com.jaymospowers.power.zfighter.outer.OuterLaw.name(player);
			UiStyle.line(graphics, this.font, Component.translatable(law.written() ? "screen.jaymospowers.zfighter_space.wanted" : "screen.jaymospowers.zfighter_space.warm", (int) Math.ceil(law.heat())),
				x + 2, ty, w - 6, law.written() ? RED : UiStyle.DIM);
			ty += 10;
		}
		List<Component> titles = ZFighterSpaceMissions.titles(player);
		if (!titles.isEmpty() && index == ZFighterSpace.HOME_INDEX) {
			StringBuilder joined = new StringBuilder();
			for (Component title : titles) {
				joined.append(joined.length() == 0 ? "" : ", ").append(title.getString());
			}
			UiStyle.wrapped(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.titles", joined.toString()), x + 2, ty, w - 8, 2, 9,
				GOLD, true);
		}
		// the mission here: begin or give up
		int[] mbox = missionBox();
		if (here && planet >= 0 && !data.settled(planet)) {
			boolean running = ZFighterSpaceMissions.mode(data.of(planet)) != 0;
			button(graphics, mbox, Component.translatable(running ? "screen.jaymospowers.zfighter_space.abandon" : "screen.jaymospowers.zfighter_space.begin"),
				true, UiStyle.over((int)mx, (int)my, mbox[0], mbox[1], mbox[2], mbox[3]));
		}
		if (!here && index != ZFighterSpace.HOME_INDEX && index >= 0 && (this.marked & 1 << index) != 0) {
			button(graphics, mbox, Component.translatable(this.newSpot ? "screen.jaymospowers.zfighter_space.spot_new" : "screen.jaymospowers.zfighter_space.spot_marked"),
				true, UiStyle.over((int)mx, (int)my, mbox[0], mbox[1], mbox[2], mbox[3]));
		}
		go(graphics, player, mx, my, here);
	}

	/** The foot of the card: the fuel, how far it is, the autopilot, and the launch (or, under way, the course). */
	private void go(GuiGraphicsExtractor graphics, LocalPlayer player, double mx, double my, boolean here) {
		int x = cardX(), w = CARD_W, index = this.picked;
		int[] box = launchBox();
		Component why = blocked(player, index);
		int cost = cost(player, index);
		if (!this.flying) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.burns", cost, this.fuel), x + 2, box[1] - 11, w - 6,
				this.fuel >= cost ? UiStyle.DIM : RED);
		}
		if (!here) {
			double way = way(player, index);
			if (way >= 0.0) {
				float share = PodClass.values()[Math.max(0, Math.min(this.clazz, PodClass.values().length - 1))].flight;
				UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.eta", Math.round(way),
					PodFlight.runTicks(way, PodFlight.CRUISE * PodFlight.classSpeed(share)) / 20), x + 2, box[1] - 23, w - 6, UiStyle.DIM);
			}
			int[] abox = autoBox();
			button(graphics, abox, Component.translatable(this.autopilot ? "screen.jaymospowers.zfighter_space.auto_on" : "screen.jaymospowers.zfighter_space.auto_off"),
				true, UiStyle.over((int)mx, (int)my, abox[0], abox[1], abox[2], abox[3]));
		}
		if (why == null) {
			button(graphics, box, Component.translatable(this.flying ? "screen.jaymospowers.zfighter_space.course" : "screen.jaymospowers.zfighter_space.launch", FlightClient.place(index)),
				true, UiStyle.over((int)mx, (int)my, box[0], box[1], box[2], box[3]));
		} else {
			button(graphics, box, why, false, false);
		}
	}

	private void button(GuiGraphicsExtractor graphics, int[] box, Component label, boolean active, boolean hover) {
		int colour = !active ? 0x50202028 : hover ? 0xFF4A5A9A : 0xFF33406E;
		graphics.fill(box[0], box[1], box[0] + box[2], box[1] + box[3], colour);
		graphics.fill(box[0], box[1], box[0] + box[2], box[1] + 1, active ? ACCENT : 0x40FFFFFF);
		UiStyle.lineCentred(graphics, this.font, label, box[0] + box[2] / 2, box[1] + 4, box[2] - 6, active ? UiStyle.TEXT : UiStyle.HINT);
	}

	// ---------------------------------------------------------------- clicks

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		LocalPlayer player = this.minecraft.player;
		if (player == null || event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) {
			return super.mouseClicked(event, doubleClick);
		}
		double mx = (event.x() - this.ox) / this.scale, my = (event.y() - this.oy) / this.scale;
		int[] turn = turnBox();
		if (turns() && !inFuture(player) && UiStyle.over((int) mx, (int) my, turn[0], turn[1], turn[2], turn[3])) {
			int next = next();
			this.shore = next != 0;
			this.reef = next == 2;
			this.fresh = next >= Galaxy.CORVID.ordinal() ? Galaxy.values()[next] : null;
			this.other = next < 3 || this.fresh != null ? null : OtherSun.values()[next - 3];
			first();
			click(1.2F);
			return true;
		}
		int hit = inFuture(player) ? Integer.MIN_VALUE : bodyAt(mx, my);
		if (hit != Integer.MIN_VALUE) {
			this.picked = hit;
			click(1.4F);
			return true;
		}
		int[] box = launchBox();
		if (UiStyle.over((int)mx, (int)my, box[0], box[1], box[2], box[3]) && blocked(player, this.picked) == null) {
			click(0.8F);
			ClientPlayNetworking.send(new ZFighterSpace.Command(this.autopilot ? ZFighterSpace.GO : ZFighterSpace.GO_MANUAL, this.picked));
			this.onClose();
			return true;
		}
		int[] abox = autoBox();
		if (!isHere(player, this.picked) && UiStyle.over((int)mx, (int)my, abox[0], abox[1], abox[2], abox[3])) {
			this.autopilot = !this.autopilot;
			click(1.0F);
			return true;
		}
		int[] mbox = missionBox();
		if (UiStyle.over((int)mx, (int)my, mbox[0], mbox[1], mbox[2], mbox[3]) && !isHere(player, this.picked) && this.picked >= 0 && this.picked < SpacePlaces.COURSE && (this.marked & 1 << this.picked) != 0) {
			this.newSpot = !this.newSpot;
			click(1.0F);
			ClientPlayNetworking.send(new ZFighterSpace.Command(ZFighterSpace.TOGGLE_SPOT, 0));
			return true;
		}
		int planet = this.picked == ZFighterSpace.HOME_INDEX || this.picked >= SpacePlaces.COURSE ? -1 : ZFighterSpaceMissions.planetAt(this.picked);
		if (UiStyle.over((int)mx, (int)my, mbox[0], mbox[1], mbox[2], mbox[3]) && planet >= 0 && isHere(player, this.picked)) {
			ZFighterSpaceMissions.Data data = ZFighterSpaceMissions.of(player);
			if (!data.settled(planet)) {
				boolean running = ZFighterSpaceMissions.mode(data.of(planet)) != 0;
				click(1.0F);
				ClientPlayNetworking.send(new ZFighterSpace.Command(running ? ZFighterSpace.ABANDON_MISSION : ZFighterSpace.BEGIN_MISSION, 0));
				return true;
			}
		}
		return super.mouseClicked(event, doubleClick);
	}

	private void click(float pitch) {
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(com.jaymospowers.core.RetroSounds.WHEEL_TICK, pitch, 0.25F));
	}
}
