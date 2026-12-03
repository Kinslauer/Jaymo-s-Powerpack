package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.UiStyle;
import com.jaymospowers.power.zfighter.ZFighterAtlas;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.ZFighterSpaceMissions;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.jaymospowers.power.zfighter.pod.PodClass;
import com.jaymospowers.power.zfighter.pod.PodFlight;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.62, Andy's NOEA picks) The space pod's star map, opened by right-clicking a pod. (0.18.4, Andy) Now a solar system: the sun
 * in the middle, Cinder, Home (with the Pale Moon going round it), Rustfall, Glacia and the Verdant World slowly turning on their
 * orbits, and the Maw burning off in the corner. Click a world for its card: everything about it (the whole text, never cut), its
 * gravity, how its mission stands, the fuel the trip burns against what the pod holds, and Launch; on a world with a mission, the
 * card of the world you are on also begins or gives up the mission. The future is not on the map, and a pod in the future shows
 * the map dark. The whole panel shrinks to fit small screens. Escape closes it.
 * (0.18.53) Only Home and the worlds whose star charts the pilot has read are on the map ({@link #read}); the server refuses the rest.
 * The blue giant sits on the Verdant World's orbit with the Verdant World going round it (its moon), on the map whenever the
 * Verdant World is.
 * The Hollow, a black hole past the outer orbits, sits in the far corner from the Maw: it can't be picked or flown to, and
 * trips to and from the worlds past it run long ({@link ZFighterSpace#skirtsHollow}).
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
	private static final int RED = 0xFFFF7060;
	private static final int BUTTON_H = 16;
	/** Each world's orbit (pixels from the sun), size, how fast it goes round (turns a minute) and where it starts (turns). */
	private static final float[][] ORBITS = {
		// index: radius, size, speed, start
		{0, 3, 4.0F, 0.1F}, // the moon, round Home
		{64, 6, 0.30F, 0.55F}, // Rustfall
		{80, 6, 0.22F, 0.85F}, // Glacia
		{26, 5, 0.65F, 0.30F}, // Cinder
		{0, 8, 0, 0}, // the Maw, still, in the corner
		{94, 7, 0.16F, 0.15F}, // the Verdant World
	};
	private static final float[] HOME_ORBIT = {46, 7, 0.42F, 0.70F};
	private static final float MOON_ORBIT = 11.0F;
	/** The blue giant's size on the map, and the Verdant World's orbit round it (pixels) and speed (turns a minute). */
	private static final float GIANT_SIZE = 9.0F, GIANT_MOON_ORBIT = 15.0F, GIANT_MOON_SPEED = 1.5F;
	/** The Hollow (the black hole past the outer worlds): where it hangs off the sun (pixels) and its size. No pod flies to it. */
	private static final float HOLLOW_X = -80.0F, HOLLOW_Y = 78.0F, HOLLOW_SIZE = 5.0F;
	/** The Black Reef, still, out past the Hollow in the far corner (pixels off the sun), and its size. */
	private static final float REEF_X = -66.0F, REEF_Y = 90.0F, REEF_SIZE = 6.0F;
	/** The map's order of worlds: Home first, then the destinations (the future left off). */
	private static final int[] BODIES = {ZFighterSpace.HOME_INDEX, ZFighterSpace.CINDER, ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA,
		ZFighterSpace.GIANT, ZFighterSpace.VERDANT, ZFighterSpace.MAW, ZFighterSpace.REEF};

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
		this.picked = ZFighterSpace.HOME_INDEX;
		for (int index : BODIES) {
			if (index != ZFighterSpace.HOME_INDEX && shown(index)) {
				this.picked = index;
				break;
			}
		}
		if (here != null) {
			for (int i = 0; i < ZFighterSpace.DESTS.length; i++) {
				if (ZFighterSpace.DESTS[i] == here && i != ZFighterSpace.FUTURE && shown(i)) {
					this.picked = i;
				}
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---------------------------------------------------------------- where things are (in panel pixels)

	/** (0.18.53) Whether {@code index} is on the map: Home, or a world whose chart is read. */
	private boolean shown(int index) {
		return index == ZFighterSpace.HOME_INDEX || ZFighterSpace.charted(this.read, index);
	}

	private float time() {
		return (System.currentTimeMillis() % 3_600_000L) / 60_000.0F;
	}

	private float[] at(int index) {
		float cx = 6 + MAP / 2.0F, cy = UiStyle.HEADER + MAP / 2.0F;
		if (index == ZFighterSpace.MAW) {
			return new float[] {cx + 78, cy - 76, ORBITS[ZFighterSpace.MAW][1]};
		}
		if (index == ZFighterSpace.REEF) {
			return new float[] {cx + REEF_X, cy + REEF_Y, REEF_SIZE};
		}
		float[] home = place(HOME_ORBIT, cx, cy);
		if (index == ZFighterSpace.HOME_INDEX) {
			return home;
		}
		if (index == ZFighterSpace.GIANT || index == ZFighterSpace.VERDANT) {
			float[] giant = place(ORBITS[ZFighterSpace.VERDANT], cx, cy);
			if (index == ZFighterSpace.GIANT) {
				return new float[] {giant[0], giant[1], GIANT_SIZE};
			}
			double a = Math.PI * 2.0 * (ORBITS[ZFighterSpace.VERDANT][3] + time() * GIANT_MOON_SPEED);
			return new float[] {giant[0] + (float)Math.cos(a) * GIANT_MOON_ORBIT, giant[1] + (float)Math.sin(a) * GIANT_MOON_ORBIT, 4.0F};
		}
		if (index == ZFighterSpace.MOON) {
			double a = Math.PI * 2.0 * (ORBITS[ZFighterSpace.MOON][3] + time() * ORBITS[ZFighterSpace.MOON][2]);
			return new float[] {home[0] + (float)Math.cos(a) * MOON_ORBIT, home[1] + (float)Math.sin(a) * MOON_ORBIT, ORBITS[ZFighterSpace.MOON][1]};
		}
		return place(ORBITS[index], cx, cy);
	}

	private float[] place(float[] orbit, float cx, float cy) {
		double a = Math.PI * 2.0 * (orbit[3] + time() * orbit[2]);
		return new float[] {cx + (float)Math.cos(a) * orbit[0], cy + (float)Math.sin(a) * orbit[0], orbit[1]};
	}

	private int bodyAt(double mx, double my) {
		int best = Integer.MIN_VALUE;
		double bestD = Double.MAX_VALUE;
		for (int index : BODIES) {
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

	/** Whether the way to {@code index} from here skirts the Hollow. */
	private boolean skirts(LocalPlayer player, int index) {
		ZFighterSpace.Dest here = ZFighterSpace.here(player.level());
		for (int i = 0; here != null && i < ZFighterSpace.DESTS.length; i++) {
			if (ZFighterSpace.DESTS[i] == here) {
				return ZFighterSpace.skirtsHollow(i, index);
			}
		}
		return ZFighterSpace.skirtsHollow(ZFighterSpace.HOME_INDEX, index);
	}

	// ---------------------------------------------------------------- what the card says

	private boolean inFuture(LocalPlayer player) {
		ZFighterSpace.Dest here = ZFighterSpace.here(player.level());
		return here != null && here.level() == ZFighterSpace.DESTS[ZFighterSpace.FUTURE].level();
	}

	private boolean isHere(LocalPlayer player, int index) {
		ZFighterSpace.Dest here = ZFighterSpace.here(player.level());
		if (index == ZFighterSpace.HOME_INDEX) {
			return here == null;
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
		if (index != ZFighterSpace.HOME_INDEX && isHere(player, index)) {
			return Component.translatable("screen.jaymospowers.zfighter_space.you_are_here");
		}
		if (needsStage(player) && !player.isCreative() && this.stages < 1) {
			return Component.translatable("screen.jaymospowers.zfighter_space.no_stage");
		}
		int cost = cost(player, index);
		if (this.fuel < cost) {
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

	/** Lifting off from a far world takes a return stage. */
	private boolean needsStage(LocalPlayer player) {
		return ZFighterSpace.needsStage(player.level().dimension());
	}

	private int cost(LocalPlayer player, int index) {
		if (player.isCreative()) {
			return 0;
		}
		int at = index == ZFighterSpace.HOME_INDEX ? this.there.size() - 1 : index;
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
		ZFighterSpaceArt.stars(graphics, x0, y0, MAP, MAP, 90, 4242);
		float cx = x0 + MAP / 2.0F, cy = y0 + MAP / 2.0F;
		if (dark) {
			// a lifetime on: the sun gone cold, nothing on the orbits
			ZFighterSpaceArt.disc(graphics, cx, cy, 8, 0xFF3A1810);
			return;
		}
		graphics.enableScissor(x0, y0, x0 + MAP, y0 + MAP);
		for (int index : new int[] {ZFighterSpace.CINDER, ZFighterSpace.HOME_INDEX, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.VERDANT}) {
			if (shown(index)) {
				ZFighterSpaceArt.orbit(graphics, cx, cy, (index == ZFighterSpace.HOME_INDEX ? HOME_ORBIT : ORBITS[index])[0], 0x40A0B0FF);
			}
		}
		ZFighterSpaceArt.sun(graphics, cx, cy, 9);
		ZFighterSpaceArt.hollow(graphics, cx + HOLLOW_X, cy + HOLLOW_Y, HOLLOW_SIZE, time() * 60.0F);
		int hover = bodyAt(mx, my);
		for (int index : BODIES) {
			if (!shown(index)) {
				continue;
			}
			float[] p = at(index);
			ZFighterSpaceArt.world(graphics, index, p[0], p[1], p[2], cx, cy);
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
		graphics.disableScissor();
		if (this.read == 0) {
			// (0.18.53) no chart read yet: only Home is on the map
			UiStyle.lineCentred(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.uncharted"), x0 + MAP / 2, y0 + MAP - 14, MAP - 12,
				UiStyle.HINT);
		}
		double hdx = mx - (cx + HOLLOW_X), hdy = my - (cy + HOLLOW_Y);
		if (hover == Integer.MIN_VALUE && hdx * hdx + hdy * hdy < (HOLLOW_SIZE + 5.0F) * (HOLLOW_SIZE + 5.0F)) {
			UiStyle.lineCentred(graphics, this.font, Component.translatable("space.jaymospowers.hollow"), Math.round(cx + HOLLOW_X),
				Math.round(cy + HOLLOW_Y + HOLLOW_SIZE + 6.0F), 90, UiStyle.TEXT);
		}
		if (hover != Integer.MIN_VALUE) {
			float[] p = at(hover);
			UiStyle.lineCentred(graphics, this.font, Component.translatable("space.jaymospowers.dest." + key(hover)), Math.round(p[0]),
				Math.round(p[1] + p[2] + 4), 90, UiStyle.TEXT);
		}
	}

	private void card(GuiGraphicsExtractor graphics, LocalPlayer player, double mx, double my, boolean dark) {
		int x = cardX(), y = UiStyle.HEADER, w = CARD_W;
		int index = this.picked;
		boolean here = isHere(player, index);
		ZFighterSpaceMissions.Data data = ZFighterSpaceMissions.of(player);
		// the world, big
		graphics.fill(x, y, x + w, y + 46, 0xFF05060E);
		ZFighterSpaceArt.stars(graphics, x, y, w, 46, 22, 77 + index);
		ZFighterSpaceArt.world(graphics, index, x + 26, y + 23, 18, x - 20, y);
		UiStyle.line(graphics, this.font, Component.translatable("space.jaymospowers.dest." + key(index)), x + 50, y + 8, w - 54, here ? GOLD : ACCENT);
		UiStyle.line(graphics, this.font, Component.translatable("space.jaymospowers." + key(index) + ".gravity"), x + 50, y + 20, w - 54, UiStyle.DIM);
		if (here) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.you_are_here"), x + 50, y + 32, w - 54, 0xFF7CFF7C);
		} else if (!dark) {
			// (0.18.50) the grade of fuel the trip needs
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.needs_grade", PodFuel.roman(PodFuel.needed(index))), x + 50,
				y + 32, w - 54, tooCoarse(player, index) ? RED : UiStyle.DIM);
		}
		// (Andy's menu picks, 2026-12-03) what the world is like is the hover box over its picture and name, not a block of text
		this.aboutHovered = mx >= x && mx < x + w && my >= y && my < y + 46;
		int ty = y + 52;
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
		if (index == ZFighterSpace.HOME_INDEX && !dark) {
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.pod_class", PodClass.values()[Math.max(0, Math.min(this.clazz, PodClass.values().length - 1))].displayName()), x + 2, ty, w - 6,
				UiStyle.DIM);
			ty += 10;
		}
		if (index != ZFighterSpace.HOME_INDEX && !here && !dark && index < this.back.size()) {
			// what it takes to lift off again from there: fuel for the way home, and a return stage
			int home = player.isCreative() ? 0 : this.back.get(index);
			int need = cost(player, index) + home;
			boolean shortFuel = this.maxFuel < need;
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.back", home, player.isCreative() ? 0 : 1, this.stages),
				x + 2, ty, w - 6, !player.isCreative() && (this.stages < 1 || this.fuel < need) ? RED : UiStyle.DIM);
			ty += 10;
			if (shortFuel) {
				UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.back_tank", need), x + 2, ty, w - 6, RED);
				ty += 10;
			}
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
		// the fuel and the launch
		int[] box = launchBox();
		Component why = blocked(player, index);
		int cost = cost(player, index);
		UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.burns", cost, this.fuel), x + 2, box[1] - 11, w - 6,
			this.fuel >= cost ? UiStyle.DIM : RED);
		if (!here) {
			int leagues = PodFlight.leagues(index, player.level().dimension());
			boolean hollow = skirts(player, index);
			float share = PodClass.values()[Math.max(0, Math.min(this.clazz, PodClass.values().length - 1))].flight;
			UiStyle.line(graphics, this.font, Component.translatable("screen.jaymospowers.zfighter_space.eta", leagues, PodFlight.cruiseTicks(leagues, hollow, share) / 20,
				PodFlight.boostTicks(leagues, hollow, share) / 20), x + 2, box[1] - 23, w - 6, UiStyle.DIM);
			int[] abox = autoBox();
			button(graphics, abox, Component.translatable(this.autopilot ? "screen.jaymospowers.zfighter_space.auto_on" : "screen.jaymospowers.zfighter_space.auto_off"),
				true, UiStyle.over((int)mx, (int)my, abox[0], abox[1], abox[2], abox[3]));
		}
		if (why == null) {
			button(graphics, box, Component.translatable("screen.jaymospowers.zfighter_space.launch", Component.translatable("space.jaymospowers.dest." + key(index))),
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
		if (UiStyle.over((int)mx, (int)my, mbox[0], mbox[1], mbox[2], mbox[3]) && !isHere(player, this.picked) && this.picked >= 0 && (this.marked & 1 << this.picked) != 0) {
			this.newSpot = !this.newSpot;
			click(1.0F);
			ClientPlayNetworking.send(new ZFighterSpace.Command(ZFighterSpace.TOGGLE_SPOT, 0));
			return true;
		}
		int planet = this.picked == ZFighterSpace.HOME_INDEX ? -1 : ZFighterSpaceMissions.planetAt(this.picked);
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
		this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, pitch));
	}
}
