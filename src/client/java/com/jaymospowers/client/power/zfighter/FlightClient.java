package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.UiStyle;
import com.jaymospowers.client.hud.HudZones;
import com.jaymospowers.client.power.zfighter.pod.ShipView;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodFlight;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.jaymospowers.power.zfighter.pod.PodSpace;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Patch 9, tr_cockpit) The client's side of flying the pod: what the server last said ({@link PodFlight.State}) and the canopy
 * cockpit drawn over the view, in the climb through the sky bands and out in deep space. The client decides nothing: it draws,
 * and the pod is flown with the game's own keys as any rider's (look to steer, forward the engine, sprint to boost, back to brake;
 * in deep space jump fires, sneak works the beam, strips a wreck or docks). Only the autopilot key ({@link #autoCode()}), the
 * slide key, the jump key and the star map's are read here. A ring marks where the nose points and a cross the way the ship slides, when they part. In deep space the cockpit marks the world ahead (and points the way to it when
 * it is behind you), raiders, a derelict pod, the Patrol post, and the Maw's pull; the pod's surroundings themselves are drawn in
 * the world ({@code PodSpaceClient}).
 */
public final class FlightClient {
	/** The autopilot key, rebindable (default I; T would open the chat), read in the climb and in deep space. */
	private static @Nullable KeyMapping autoKey;
	/** The slide key, rebindable (default left Alt, the dodge, which does nothing in a seat): held, the ship keeps the way it goes while its nose turns. */
	private static @Nullable KeyMapping slideKey;
	/** The jump key, rebindable (default G): held in deep space, the drive winds up and leaps to the world you are set for. */
	private static @Nullable KeyMapping jumpKey;
	/** The star map's key, rebindable (default V): opens the map under way, to set the course by it. */
	private static @Nullable KeyMapping mapKey;
	/** The power keys, rebindable (default the arrow keys): a point to the engines (up), the guns (left) or the shields (right), or all even again (down). */
	private static final KeyMapping[] POWER_KEYS = new KeyMapping[4];
	private static final String[] POWER_NAMES = {"engines", "guns", "shields", "even"};
	private static final int[] POWER_CODES = {InputConstants.KEY_UP, InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT, InputConstants.KEY_DOWN};
	private static int powerWas;
	/** Ticks without word from the server after which the flight is taken to be over. */
	static final int SILENCE = 40;
	/** How long (ticks) a line of notice stays up, and the red of a hit. */
	static final int NOTICE_TICKS = 90, HIT_TICKS = 6;
	/** How far off the nose and the slide are marked (blocks), the least speed a slide is marked at (blocks a tick), and how near the nose it isn't (cosine). */
	static final double AIM_AT = 200.0, SLIDE_COS = 0.995;
	static final float SLIDE_SHOWN = 0.2F;
	static final int FRAME = 0xFF14161C, FRAME_LIGHT = 0xFF2C313C, FRAME_DARK = 0xFF08090C, LIT = 0xFF9FB8FF, WARN = 0xFFFF7060, FUEL = 0xFFFF9A30;
	/** The cockpit's brass edge; how much of the nose's distance from the middle of the view the frame swings by, and at most (share of the view). */
	static final int BRASS = 0xFF9A7434;
	static final float SWING = 0.22F, SWING_MOST = 0.05F;
	/** A ship's bars: how wide, and how far apart down the dock; and how long into a flight the keys are shown (ticks). */
	static final int GAUGE_W = 92, GAUGE_ROW = 17, HINT_TICKS = 500;
	/** Under this height the ground is near (blocks), and a landing slower than this is gentle (blocks a tick, as {@code PodClimb}'s). */
	static final float LOW = 32.0F, GENTLE = 0.6F;
	static final int GOLD = HudStyle.GOLD, GREEN = 0xFF7CFC9A, POST = 0xFFB8C4D8, MAW_PULL = 0x60FF8040, MAW_BAND = 0xA0FFD866, SIGNAL = 0xFFB890FF;
	/** A place is named within this share of the view's height from its middle. */
	static final float NAMED = 0.22F;

	static PodFlight.@Nullable State last, prev;
	/** Ticks since the last state came. */
	static int age;
	private static boolean autoWas, slideWas, jumpWas, mapWas;
	/** Whether the world flown to has been told to the night sky this trip. */
	private static boolean told;
	private static int lastNotice = -1, noticeAge = NOTICE_TICKS, noticeId, noticeArg, hitFlash, ticks;
	/** The leap's light over the glass (0 to 1), and how long it takes to come up and clear (ticks). */
	private static float veil;
	static final int VEIL_IN = 34, VEIL_OUT = 14;
	/** The most of the view the leap's light covers. */
	static final int VEIL_MOST = 0xD0;
	/** Ticks into this flight. */
	private static int flown;

	private FlightClient() {
	}

	/** The crossing as the server last told it, or null when there is none. */
	public static PodFlight.@Nullable State state() {
		return last;
	}

	/** The state before it (to smooth between), or the last one. */
	public static PodFlight.@Nullable State previous() {
		return prev == null ? last : prev;
	}

	/** How far (0 to 1) this frame is from the state before to the last one. */
	public static float between(float partial) {
		return Mth.clamp(age + partial, 0.0F, 1.0F);
	}

	/** Whether {@code minecraft}'s player is flying a pod through deep space right now. */
	public static boolean inSpace() {
		PodFlight.State state = last;
		return state != null && state.phase() == PodFlight.PHASE_SPACE;
	}

	/** The key code the autopilot key is bound to now. */
	static int autoCode() {
		return autoKey == null ? InputConstants.KEY_I : KeyMappingHelper.getBoundKeyOf(autoKey).getValue();
	}

	private static int slideCode() {
		return slideKey == null ? InputConstants.KEY_LALT : KeyMappingHelper.getBoundKeyOf(slideKey).getValue();
	}

	private static Component keyName(int power) {
		return POWER_KEYS[power] == null ? Component.empty() : KeyMappingHelper.getBoundKeyOf(POWER_KEYS[power]).getDisplayName();
	}

	private static Component jumpName() {
		return InputConstants.Type.KEYBOARD.getOrCreate(jumpCode()).getDisplayName();
	}

	private static int mapCode() {
		return mapKey == null ? InputConstants.KEY_V : KeyMappingHelper.getBoundKeyOf(mapKey).getValue();
	}

	private static int jumpCode() {
		return jumpKey == null ? InputConstants.KEY_G : KeyMappingHelper.getBoundKeyOf(jumpKey).getValue();
	}

	static void init() {
		for (int i = 0; i < POWER_KEYS.length; i++) {
			POWER_KEYS[i] = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.ship_power_" + POWER_NAMES[i], POWER_CODES[i],
				com.jaymospowers.client.JaymosPowersClient.CATEGORY));
		}
		jumpKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.ship_jump", InputConstants.KEY_G,
			com.jaymospowers.client.JaymosPowersClient.CATEGORY));
		mapKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.ship_map", InputConstants.KEY_V,
			com.jaymospowers.client.JaymosPowersClient.CATEGORY));
		autoKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.pod_autopilot", InputConstants.KEY_I,
			com.jaymospowers.client.JaymosPowersClient.CATEGORY));
		slideKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymospowers.ship_slide", InputConstants.KEY_LALT,
			com.jaymospowers.client.JaymosPowersClient.CATEGORY));
		ClientPlayNetworking.registerGlobalReceiver(PodFlight.State.TYPE, (payload, ctx) -> receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(FlightClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("pod_cockpit"), FlightClient::hud);
		DuelClient.init();
		com.jaymospowers.client.power.zfighter.pod.PodSpaceClient.init();
		com.jaymospowers.client.power.zfighter.pod.ShipView.init();
		com.jaymospowers.client.power.zfighter.pod.ShipEngine.init();
	}

	private static void receive(PodFlight.State state) {
		prev = last;
		last = state;
		age = 0;
		if (state.phase() == PodFlight.PHASE_END) {
			forget();
			return;
		}
		if (state.phase() == PodFlight.PHASE_SPACE) {
			if (!told && state.to() < SpacePlaces.COURSE) {
				told = true;
				// (0.18.53) the world flown to (or from, on the way home) shines brighter in the night sky for a while
				com.jaymospowers.client.power.zfighter.sky.SkyPlanets.glow(state.to() == ZFighterSpace.HOME_INDEX ? state.from() : state.to());
			}
			if (state.notice() != lastNotice) {
				lastNotice = state.notice();
				if ((state.notice() & 255) != 0) {
					noticeId = state.notice() & 255;
					noticeArg = state.noticeArg();
					noticeAge = 0;
				}
			}
			if ((state.flags() & PodFlight.F_HIT) != 0) {
				hitFlash = HIT_TICKS;
			}
		}
	}

	private static void forget() {
		last = null;
		prev = null;
		told = false;
		lastNotice = -1;
		noticeAge = NOTICE_TICKS;
		hitFlash = 0;
		slideWas = jumpWas = mapWas = false;
		veil = 0.0F;
		flown = 0;
	}

	private static void tick(Minecraft minecraft) {
		if (last == null) {
			return;
		}
		if (minecraft.player == null || ++age > SILENCE) {
			forget();
			return;
		}
		ticks++;
		flown++;
		if (noticeAge < NOTICE_TICKS) {
			noticeAge++;
		}
		if (hitFlash > 0) {
			hitFlash--;
		}
		if ((last.flags() & PodFlight.F_DECK) != 0) {
			// (somebody else is at the wheel, or nobody)
			autoWas = slideWas = jumpWas = mapWas = false;
			powerWas = 0;
			veil = (last.flags() & PodFlight.F_LEAP) != 0 ? Math.min(1.0F, veil + 1.0F / VEIL_IN) : Math.max(0.0F, veil - 1.0F / VEIL_OUT);
			return;
		}
		boolean free = minecraft.gui.screen() == null;
		boolean auto = free ? held(autoCode()) : autoWas, slide = free && held(slideCode()), jump = free && held(jumpCode());
		int power = 0;
		for (int i = 0; free && i < POWER_KEYS.length; i++) {
			if (POWER_KEYS[i] != null && held(KeyMappingHelper.getBoundKeyOf(POWER_KEYS[i]).getValue())) {
				power |= PodFlight.POWER_ENGINES << i;
			}
		}
		int pressed = power & ~powerWas;
		powerWas = power;
		if (pressed != 0 || auto && !autoWas || slide != slideWas || jump != jumpWas) {
			ClientPlayNetworking.send(new PodFlight.Input(0, 0, (auto && !autoWas ? PodFlight.AUTO_KEY : 0) | (slide ? PodFlight.SLIDE_KEY : 0)
				| (jump ? PodFlight.JUMP_KEY : 0) | pressed));
		}
		boolean map = free ? held(mapCode()) : mapWas;
		if (map && !mapWas && last.phase() == PodFlight.PHASE_SPACE) {
			ClientPlayNetworking.send(new ZFighterSpace.Command(ZFighterSpace.MAP, 0));
		}
		mapWas = map;
		autoWas = auto;
		slideWas = slide;
		jumpWas = jump;
		// the leap whites out, and clears as you come out of it
		veil = (last.flags() & PodFlight.F_LEAP) != 0 ? Math.min(1.0F, veil + 1.0F / VEIL_IN) : Math.max(0.0F, veil - 1.0F / VEIL_OUT);
	}

	/** Whether the key of code {@code code} is down (never for one left unbound). */
	private static boolean held(int code) {
		return code > 0 && InputConstants.isKeyDown(code);
	}

	// ---------------------------------------------------------------- the cockpit

	private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		PodFlight.State state = last;
		if (state == null || state.phase() == PodFlight.PHASE_END || minecraft.gui.screen() != null || minecraft.player == null) {
			return;
		}
		int w = graphics.guiWidth(), h = graphics.guiHeight();
		if (state.phase() == PodFlight.PHASE_SPACE) {
			space(minecraft, graphics, state, w, h, delta.getGameTimeDeltaPartialTick(false));
			return;
		}
		float partial = delta.getGameTimeDeltaPartialTick(false);
		if (minecraft.options.getCameraType().isFirstPerson()) {
			canopy(graphics, View.of(minecraft, w, h, partial), state, w, h, partial);
		}
		Font font = minecraft.font;
		boolean landing = (state.flags() & PodFlight.F_LANDING) != 0;
		List<Gauge> gauges = new ArrayList<>();
		if (!landing) {
			gauges.add(new Gauge("climb", state.progress(), LIT));
		}
		gauges.add(new Gauge("speed", state.speed() / (float) PodFlight.CLIMB_BOOST, (state.flags() & PodFlight.F_BOOST) != 0 ? FUEL : LIT));
		gauges.add(new Gauge("fuel", state.fuel(), state.fuel() < 0.15F ? WARN : FUEL));
		gauges(graphics, font, gauges);
		boolean auto = (state.flags() & PodFlight.F_AUTO) != 0;
		UiStyle.lineCentred(graphics, font, autoLine(state), w / 2, 24, w - 80, auto ? GREEN : HudStyle.DIM);
		if (!landing) {
			UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.eta", Math.max(0, state.eta() / 20)), w / 2, 14, w - 80, HudStyle.DIM);
		}
		if (state.rel() >= 0.0F && (landing || state.rel() < LOW)) {
			// how high over the ground, and whether you'd set down gently now
			boolean fast = state.rel() < LOW && state.speed() > GENTLE;
			UiStyle.lineCentred(graphics, font, Component.translatable(fast ? "screen.jaymospowers.pod_flight.height_fast" : "screen.jaymospowers.pod_flight.height",
				Math.round(state.rel())), w / 2, 14, w - 80, fast ? WARN : state.rel() < LOW ? GREEN : LIT);
		}
		hints(graphics, font, List.of(Component.translatable("screen.jaymospowers.pod_flight.key.fly"),
			Component.translatable("screen.jaymospowers.pod_flight.key.boost"), Component.translatable("screen.jaymospowers.pod_flight.key.brake"),
			Component.translatable("screen.jaymospowers.pod_flight.key.lift"),
			Component.translatable(landing ? "screen.jaymospowers.pod_flight.key.land" : "screen.jaymospowers.pod_flight.key.auto", autoName())));
	}

	/** One of the ship's bars: its name's key, how full it is and its colour. */
	private record Gauge(String name, float share, int colour) {
	}

	/** The ship's bars, stacked beside the hotbar in the right dock ({@link HudZones}; row 40, where a mount's go). */
	private static void gauges(GuiGraphicsExtractor graphics, Font font, List<Gauge> gauges) {
		int[] at = HudZones.place(HudZones.DOCK_RIGHT, "jaymospowers:ship_gauges", 42, GAUGE_W + 2, gauges.size() * GAUGE_ROW);
		if (at == null) {
			return;
		}
		int y = at[1] + 9;
		for (Gauge g : gauges) {
			gauge(graphics, font, at[0] + 1, y, GAUGE_W, Component.translatable("screen.jaymospowers.pod_flight." + g.name()), g.share(), g.colour());
			y += GAUGE_ROW;
		}
	}

	/** Where the ship's power goes: a column each for the engines, the guns and the shields, four points high, beside its bars; and under them what a lost fin does. */
	private static void power(GuiGraphicsExtractor graphics, Font font, int power) {
		PodEntity ship = ShipView.ship();
		boolean left = ship != null && !ship.has(PodPart.FIN, 0), right = ship != null && !ship.has(PodPart.FIN, 1);
		int[] at = HudZones.place(HudZones.DOCK_RIGHT, "jaymospowers:ship_power", 43, GAUGE_W + 2, left || right ? 34 : 24);
		if (at == null) {
			return;
		}
		int wide = GAUGE_W / 3;
		for (int i = 0; i < 3; i++) {
			int x = at[0] + 1 + i * wide, halves = power >> 4 * i & 15;
			graphics.text(font, Component.translatable("screen.jaymospowers.pod_flight.power." + POWER_NAMES[i]), x, at[1], halves > 4 ? 0xFFFFFFFF : HudStyle.DIM, true);
			for (int point = 0; point < 4; point++) {
				int px = x + point * 7;
				graphics.fill(px, at[1] + 11, px + 6, at[1] + 16, FRAME_DARK);
				int lit = Mth.clamp(halves - point * 2, 0, 2) * 3;
				if (lit > 0) {
					graphics.fill(px, at[1] + 11, px + lit, at[1] + 16, i == 0 ? LIT : i == 1 ? WARN : 0xFF60C0FF);
				}
			}
		}
		if (left || right) {
			graphics.text(font, Component.translatable("screen.jaymospowers.pod_flight.lost." + (left && right ? "both" : left ? "left" : "right")), at[0] + 1, at[1] + 22, WARN, true);
		}
	}

	/** What the keys do, a line each at the left ({@link HudZones#RAIL}, where move hints go), for the first {@link #HINT_TICKS} of a flight. */
	private static void hints(GuiGraphicsExtractor graphics, Font font, List<Component> lines) {
		int left = HINT_TICKS - flown;
		if (left <= 0) {
			return;
		}
		int wide = 0;
		for (Component line : lines) {
			wide = Math.max(wide, font.width(line));
		}
		int[] at = HudZones.place(HudZones.RAIL, "jaymospowers:ship_keys", 41, wide, lines.size() * 10);
		if (at == null) {
			return;
		}
		int colour = Math.max(8, Math.min(255, left * 6)) << 24 | 0xC0C8D8;
		for (int i = 0; i < lines.size(); i++) {
			graphics.text(font, lines.get(i), at[0], at[1] + i * 10, colour, true);
		}
	}

	private static Component autoLine(PodFlight.State state) {
		return Component.translatable((state.flags() & PodFlight.F_AUTO) != 0 ? "screen.jaymospowers.pod_flight.auto_on" : "screen.jaymospowers.pod_flight.auto_off",
			autoName());
	}

	private static Component autoName() {
		return InputConstants.Type.KEYBOARD.getOrCreate(autoCode()).getDisplayName();
	}

	/** Where the nose points (a ring), and, when the ship slides another way, where it is going (a cross; dim when that is behind you). */
	private static void heading(GuiGraphicsExtractor graphics, Font font, PodFlight.State s, View view) {
		Vec3 nose = Vec3.directionFromRotation(s.pitch(), s.yaw());
		float[] p = view.project(view.eye.add(nose.scale(AIM_AT)));
		if (p != null) {
			ZFighterSpaceArt.ring(graphics, p[0], p[1], 5.0F, 0xC0FFFFFF, 1);
		}
		PodFlight.State before = previous();
		if (before == null || s.speed() < SLIDE_SHOWN) {
			return;
		}
		Vec3 going = new Vec3(s.x() - before.x(), s.y() - before.y(), s.z() - before.z());
		if (going.lengthSqr() < 1.0E-4) {
			return;
		}
		going = going.normalize();
		if (going.dot(nose) > SLIDE_COS) {
			return;
		}
		boolean behind = going.dot(view.forward) <= 0.05;
		// (sliding backward, the spot you come from is marked instead)
		float[] at = view.project(view.eye.add(going.scale(behind ? -AIM_AT : AIM_AT)));
		if (at == null || at[0] < 0 || at[0] > view.w || at[1] < 0 || at[1] > view.h) {
			return;
		}
		int x = Math.round(at[0]), y = Math.round(at[1]), colour = behind ? 0x80FFB040 : 0xFFFFB040;
		graphics.fill(x - 6, y, x - 1, y + 1, colour);
		graphics.fill(x + 2, y, x + 7, y + 1, colour);
		graphics.fill(x, y - 6, x + 1, y - 1, colour);
		graphics.fill(x, y + 2, x + 1, y + 7, colour);
		UiStyle.lineCentred(graphics, font, Component.translatable(behind ? "screen.jaymospowers.pod_flight.sliding_back" : "screen.jaymospowers.pod_flight.sliding"),
			x, y + 9, 120, colour);
	}

	/** The cockpit out in deep space: what is near marked on the glass, the way ahead, the gauges and the keys. */
	private static void space(Minecraft minecraft, GuiGraphicsExtractor graphics, PodFlight.State s, int w, int h, float partial) {
		Font font = minecraft.font;
		if ((s.flags() & PodFlight.F_DECK) != 0) {
			deck(graphics, font, s, w, h);
			return;
		}
		View view = View.of(minecraft, w, h, partial);
		if (view != null) {
			marks(graphics, font, s, view);
			course(graphics, font, s, view);
			heading(graphics, font, s, view);
			jump(graphics, font, s, view);
		}
		if (veil > 0.0F) {
			// (slow to come up, so the streaks are seen; reduced motion keeps it dim)
			int most = com.jaymospowers.client.MotionSettings.reduced() ? VEIL_MOST / 3 : VEIL_MOST;
			graphics.fill(0, 0, w, h, Math.round(most * veil * veil * veil) << 24 | 0xDCE8FF);
		}
		if (hitFlash > 0) {
			graphics.fill(0, 0, w, h, (hitFlash * 12) << 24 | 0xFF2010);
		}
		boolean walked = ShipView.wheel() != null;
		if (minecraft.options.getCameraType().isFirstPerson() && !walked) {
			canopy(graphics, view, s, w, h, partial);
		}
		// where to
		Component name = place(s.to());
		UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.zfighter_flight.to", name), w / 2, 12, w - 80, GOLD);
		int barW = Math.min(240, w - 120);
		UiStyle.bar(graphics, (w - barW) / 2, 24, barW, 4, s.progress(), LIT);
		UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.eta", Math.max(0, s.eta() / 20)), w / 2, 31, w - 80, HudStyle.DIM);
		boolean auto = (s.flags() & PodFlight.F_AUTO) != 0;
		UiStyle.lineCentred(graphics, font, autoLine(s), w / 2, 41, w - 80, auto ? GREEN : HudStyle.DIM);
		if ((s.flags() & PodFlight.F_ALERT) != 0 && ticks / 6 % 2 == 0) {
			UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.alert"), w / 2, 52, w - 80, WARN);
		}
		if ((s.flags() & PodFlight.F_THROWN) != 0) {
			UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.thrown"), w / 2, 62, w - 80, GREEN);
		} else if ((s.flags() & PodFlight.F_SKIM) != 0) {
			UiStyle.lineCentred(graphics, font, Component.translatable((s.flags() & PodFlight.F_BOOST) != 0 ? "screen.jaymospowers.pod_flight.skim"
				: "screen.jaymospowers.pod_flight.pull"), w / 2, 62, w - 80, 0xFFFFB040);
		}
		List<Gauge> gauges = new ArrayList<>();
		boolean gear = (s.flags() & PodFlight.F_GEAR) != 0 || s.speed() > PodFlight.BOOST * 1.2F;
		gauges.add(new Gauge(gear ? "speed_fast" : (s.flags() & PodFlight.F_COAST) != 0 ? "speed_off" : "speed",
			s.speed() / (float) (gear ? PodFlight.CRUISE * PodSpace.GEAR : PodFlight.BOOST), gear ? GOLD : (s.flags() & PodFlight.F_BOOST) != 0 ? FUEL : LIT));
		gauges.add(new Gauge("boost", s.boost(), LIT));
		gauges.add(new Gauge("fuel", s.fuel(), s.fuel() < 0.15F ? WARN : (s.flags() & PodFlight.F_DRINK) != 0 ? GOLD : FUEL));
		if (s.heat() > 0.02F) {
			gauges.add(new Gauge("heat", s.heat(), s.heat() > 0.75F ? WARN : 0xFFFFB040));
		}
		if ((s.flags() & PodFlight.F_SHIELD) != 0) {
			gauges.add(new Gauge("shield", s.shield(), 0xFF60C0FF));
		}
		gauges.add(new Gauge("hull", s.hull(), s.hull() < 0.3F ? WARN : GREEN));
		gauges(graphics, font, gauges);
		power(graphics, font, s.power());
		// what the keys do, only for what is fitted
		List<Component> keys = new ArrayList<>();
		keys.add(Component.translatable("screen.jaymospowers.pod_flight.key.engine"));
		keys.add(Component.translatable("screen.jaymospowers.pod_flight.key.boost"));
		keys.add(Component.translatable("screen.jaymospowers.pod_flight.key.brake"));
		keys.add(Component.translatable("screen.jaymospowers.pod_flight.key.slide", InputConstants.Type.KEYBOARD.getOrCreate(slideCode()).getDisplayName()));
		keys.add(Component.translatable("screen.jaymospowers.pod_flight.key.course", autoName()));
		keys.add(Component.translatable("screen.jaymospowers.pod_flight.key.map", InputConstants.Type.KEYBOARD.getOrCreate(mapCode()).getDisplayName()));
		keys.add(Component.translatable("screen.jaymospowers.pod_flight.key.jump", jumpName()));
		keys.add(Component.translatable("screen.jaymospowers.pod_flight.key.power", keyName(0), keyName(1), keyName(2), keyName(3)));
		if ((s.flags() & PodFlight.F_CANNON) != 0) {
			keys.add(Component.translatable("screen.jaymospowers.pod_flight.keys_fire"));
		}
		if (walked) {
			keys.add(Component.translatable("screen.jaymospowers.pod_flight.keys_wheel"));
		} else {
			keys.add(Component.translatable((s.flags() & PodFlight.F_BEAM) != 0 ? "screen.jaymospowers.pod_flight.keys_beam" : "screen.jaymospowers.pod_flight.keys_strip"));
			keys.add(Component.translatable("screen.jaymospowers.pod_flight.keys_dock"));
		}
		hints(graphics, font, keys);
		if (s.toolTarget() >= 0) {
			int bw = 60;
			boolean rock = false;
			for (PodFlight.Obj o : s.objs()) {
				if (o.id() == s.toolTarget()) {
					rock = o.kind() == PodFlight.ROCK;
				}
			}
			UiStyle.bar(graphics, w / 2 - bw / 2, Math.round(h * 0.58F), bw, 4, s.toolProgress(), rock ? GOLD : GREEN);
			if (s.rel() > 0.0F) {
				UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.rel", String.format("%.1f", s.rel() * 20.0F)), w / 2,
					Math.round(h * 0.70F), w - 80, s.rel() <= 0.7F ? GREEN : 0xFFFFB040);
			}
		}
		line(graphics, font, w, h);
	}

	/** Aboard a ship you walk about in and not at her wheel: where she's bound, a fight, and her hull once it's hurt. */
	private static void deck(GuiGraphicsExtractor graphics, Font font, PodFlight.State s, int w, int h) {
		if (veil > 0.0F) {
			int most = com.jaymospowers.client.MotionSettings.reduced() ? VEIL_MOST / 3 : VEIL_MOST;
			graphics.fill(0, 0, w, h, Math.round(most * veil * veil * veil) << 24 | 0xDCE8FF);
		}
		if ((s.flags() & PodFlight.F_ALERT) != 0 && ticks / 6 % 2 == 0) {
			UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.alert"), w / 2, 12, w - 80, WARN);
		}
		if ((s.flags() & PodFlight.F_ALERT) != 0 || s.hull() < 0.999F) {
			gauges(graphics, font, List.of(new Gauge("shield", s.shield(), 0xFF60C0FF), new Gauge("hull", s.hull(), s.hull() < 0.3F ? WARN : GREEN)));
		}
		line(graphics, font, w, h);
	}

	/** The line to show. */
	private static void line(GuiGraphicsExtractor graphics, Font font, int w, int h) {
		if (noticeAge < NOTICE_TICKS) {
			int fade = noticeAge > NOTICE_TICKS - 20 ? 255 * (NOTICE_TICKS - noticeAge) / 20 : 255;
			Object arg = PodSpace.namesWorld(noticeId) ? place(noticeArg - 1)
				: PodSpace.namesPart(noticeId) ? Component.translatable("screen.jaymospowers.pod_flight.part." + noticeArg) : noticeArg;
			UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.notice." + noticeId, arg),
				w / 2, Math.round(h * 0.62F), w - 80, Math.max(0, fade) << 24 | GOLD & 0xFFFFFF);
		}
	}

	static Component place(int index) {
		if (index == PodSpace.SUN_ORE) {
			return Component.translatable("space.jaymospowers.sun");
		}
		if (index == SpacePlaces.STAR) {
			return Component.translatable("space.jaymospowers.parthenon");
		}
		if (SpacePlaces.falls(index)) {
			return Component.translatable("space.jaymospowers.falling_world");
		}
		if (SpacePlaces.post(index)) {
			return Component.translatable("space.jaymospowers.place.post", place(index - SpacePlaces.POSTS));
		}
		OuterWorld outer = OuterWorld.of(index);
		if (outer != null) {
			return outer.title();
		}
		if (SpacePlaces.galaxy(index) != null) {
			return SpacePlaces.galaxy(index).title();
		}
		if (com.jaymospowers.power.zfighter.outer.OuterTrouble.is(index)) {
			return com.jaymospowers.power.zfighter.outer.OuterTrouble.title(index);
		}
		if (SpacePlaces.is(index)) {
			return Component.translatable("space.jaymospowers.place." + SpacePlaces.at(index).key());
		}
		return Component.translatable("space.jaymospowers.dest." + (index < 0 || index >= ZFighterSpace.DESTS.length ? "home" : ZFighterSpace.DESTS[index].key()));
	}

	/** Raiders, a derelict, rocks in the beam, the post, and the Maw's reach, marked on the glass. */
	private static void marks(GuiGraphicsExtractor graphics, Font font, PodFlight.State s, View view) {
		for (PodFlight.Obj o : s.objs()) {
			Vec3 at = new Vec3(o.x(), o.y(), o.z());
			float[] p = view.project(at);
			if (p == null) {
				continue;
			}
			float r = Math.max(4.0F, o.r() * p[2]);
			switch (o.kind()) {
				case PodFlight.RAIDER -> bracket(graphics, p[0], p[1], r * 1.4F + 4.0F, o.f() >= 0.99F ? WARN : 0xFFFFB040);
				case PodFlight.WRECK -> {
					if (o.f() > 0.0F || o.id() == s.toolTarget() || o.tag() >= 2 && p[3] < 300.0F) {
						bracket(graphics, p[0], p[1], r * 1.4F + 3.0F, GREEN);
					} else if (o.f() == 0.0F && o.r() > 0.0F && p[3] < 300.0F) {
						bracket(graphics, p[0], p[1], r * 1.4F + 3.0F, 0x807CFC9A);
					}
				}
				case PodFlight.ROCK -> {
					if (o.id() == s.toolTarget()) {
						ZFighterSpaceArt.ring(graphics, p[0], p[1], Math.min(400.0F, r + 3.0F), GOLD, 1);
					}
				}
				case PodFlight.PLACE -> {
					if (s.to() != SpacePlaces.COURSE + o.tag() - 1) {
						// (the course has a mark of its own; the rest are named only near the middle of the view)
						diamond(graphics, p[0], p[1], 4, POST);
						named(graphics, font, view, p, place(SpacePlaces.COURSE + o.tag() - 1), POST);
					}
				}
				case PodFlight.SIGNAL -> {
					if (ticks / 8 % 3 != 0) {
						diamond(graphics, p[0], p[1], 5, SIGNAL);
					}
					UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.signal", Math.round(p[3])), Math.round(p[0]), Math.round(p[1] + 9), 160, SIGNAL);
				}
				case PodFlight.CUTTER -> bracket(graphics, p[0], p[1], r * 1.4F + 4.0F, (o.tag() & 15) == 1 ? WARN : LIT);
				case PodFlight.LINER -> {
					bracket(graphics, p[0], p[1], r * 1.3F + 4.0F, 0xFFE08850);
					named(graphics, font, view, p, Component.translatable("space.jaymospowers.raid_ship"), 0xFFE08850);
				}
				case PodFlight.BREACHER -> {
					if (ticks / 4 % 2 == 0) {
						bracket(graphics, p[0], p[1], r * 1.4F + 6.0F, WARN);
					}
					named(graphics, font, view, p, Component.translatable("space.jaymospowers.breacher"), WARN);
				}
				case PodFlight.RAID_SHIP -> {
					int look = o.tag() & 15, colour = look == 0 ? WARN : GREEN;
					bracket(graphics, p[0], p[1], r * 1.3F + 4.0F, colour);
					named(graphics, font, view, p, Component.translatable("space.jaymospowers.raiders_ship" + (look == 0 ? "" : look == 1 ? ".dead" : ".taken")), colour);
				}
				case PodFlight.HAULER -> bracket(graphics, p[0], p[1], r * 1.4F + 4.0F, GREEN);
				case PodFlight.POST -> {
					boolean dock = (s.flags() & PodFlight.F_CAN_DOCK) != 0;
					bracket(graphics, p[0], p[1], r * 2.4F + 6.0F, dock ? GREEN : 0x80B8C4D8);
				}
				case PodFlight.MAW -> {
					// how far its pull reaches, and the band to skim
					float pull = (float) (o.r() * PodSpace.MAW_REACH) * p[2], skim = (float) (o.r() * PodSpace.MAW_SKIM) * p[2];
					if (pull < 1500.0F) {
						ZFighterSpaceArt.ring(graphics, p[0], p[1], pull, MAW_PULL, 1);
					}
					if (skim < 1500.0F) {
						ZFighterSpaceArt.ring(graphics, p[0], p[1], skim, MAW_BAND, 1);
					}
				}
				default -> {
				}
			}
		}
	}

	/** A name and how far, under a mark near the middle of the view. */
	private static void named(GuiGraphicsExtractor graphics, Font font, View view, float[] p, Component name, int colour) {
		float dx = p[0] - view.w / 2.0F, dy = p[1] - view.h / 2.0F;
		if (dx * dx + dy * dy < view.h * view.h * NAMED * NAMED) {
			UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.course", name, Math.round(p[3])), Math.round(p[0]), Math.round(p[1] + 8), 180, colour);
		}
	}

	/** A small diamond, {@code r} pixels out each way. */
	static void diamond(GuiGraphicsExtractor graphics, float cx, float cy, int r, int colour) {
		int x = Math.round(cx), y = Math.round(cy);
		for (int i = 0; i <= r; i++) {
			graphics.fill(x - r + i, y - i, x - r + i + 1, y - i + 1, colour);
			graphics.fill(x + r - i, y - i, x + r - i + 1, y - i + 1, colour);
			graphics.fill(x - r + i, y + i, x - r + i + 1, y + i + 1, colour);
			graphics.fill(x + r - i, y + i, x + r - i + 1, y + i + 1, colour);
		}
	}

	/** A jump winding up: the ring round the nose closing as it charges, with the count to the leap. Held in a snare: the ring to keep the nose on, and how near you are to free. */
	private static void jump(GuiGraphicsExtractor graphics, Font font, PodFlight.State s, View view) {
		if ((s.flags() & PodFlight.F_LEAP) != 0) {
			return;
		}
		int mid = Math.round(view.w / 2.0F);
		for (PodFlight.Obj o : s.objs()) {
			if (o.kind() != PodFlight.RING) {
				continue;
			}
			Vec3 at = new Vec3(o.x(), o.y(), o.z());
			float[] p = view.project(at);
			boolean on = at.subtract(s.x(), s.y(), s.z()).normalize().dot(Vec3.directionFromRotation(s.pitch(), s.yaw())) >= PodSpace.RING_COS;
			int colour = on ? GREEN : WARN;
			Component hold = Component.translatable("screen.jaymospowers.pod_flight.snare");
			if (p != null && p[0] >= 0 && p[0] <= view.w && p[1] >= 0 && p[1] <= view.h) {
				float r = Math.max(12.0F, (float) Math.tan(Math.acos(PodSpace.RING_COS)) * (float) view.focal);
				ZFighterSpaceArt.ring(graphics, p[0], p[1], r, colour, 2);
			} else {
				arrow(graphics, view, at.subtract(view.eye), colour);
			}
			int y = Math.round(view.h * 0.30F);
			UiStyle.lineCentred(graphics, font, hold, mid, y, view.w - 80, colour);
			UiStyle.bar(graphics, mid - 60, y + 12, 120, 5, o.f(), colour);
			return;
		}
		if (s.charge() <= 0.01F) {
			return;
		}
		float[] p = view.project(view.eye.add(Vec3.directionFromRotation(s.pitch(), s.yaw()).scale(AIM_AT)));
		float x = p == null ? view.w / 2.0F : p[0], y = p == null ? view.h / 2.0F : p[1];
		ZFighterSpaceArt.ring(graphics, x, y, 34.0F - 26.0F * s.charge(), GOLD, s.charge() > 0.75F ? 2 : 1);
		int left = (int) Math.ceil((1.0F - s.charge()) * PodSpace.WIND_UP / 20.0F);
		UiStyle.lineCentred(graphics, font, Component.translatable("screen.jaymospowers.pod_flight.jump_in", Math.max(1, left)), Math.round(x), Math.round(y + 40), 200, GOLD);
	}

	/** An arrow round the middle of the glass, pointing toward something out of sight; where it stands. */
	private static float[] arrow(GuiGraphicsExtractor graphics, View view, Vec3 to, int colour) {
		double x = -to.dot(view.left), y = to.dot(view.up);
		double angle = Math.atan2(-y, x);
		float reach = Math.min(view.w, view.h) * 0.3F;
		float ax = view.w / 2.0F + (float) Math.cos(angle) * reach, ay = view.h / 2.0F + (float) Math.sin(angle) * reach;
		for (int i = 0; i < 6; i++) {
			float back = i * 1.6F;
			float bx = ax - (float) Math.cos(angle) * back, by = ay - (float) Math.sin(angle) * back;
			float half = 1.0F + i * 0.8F;
			float nx = -(float) Math.sin(angle) * half, ny = (float) Math.cos(angle) * half;
			line(graphics, bx - nx, by - ny, bx + nx, by + ny, colour);
		}
		return new float[] {ax, ay};
	}

	/** The world ahead: bracketed with how far its air is, or, out of sight, an arrow at the glass's edge pointing the way. */
	private static void course(GuiGraphicsExtractor graphics, Font font, PodFlight.State s, View view) {
		Vec3 there = SpacePlaces.centre(s.to());
		if (there == null) {
			return;
		}
		// (bound for something in another galaxy: it's the tear or the Hollow that's ahead)
		Vec3 centre = FarShore.toward(view.eye, there);
		double size = centre == there ? SpacePlaces.size(s.to()) : 0.0;
		int far = (int) Math.max(0.0, centre.distanceTo(view.eye) - size);
		Component label = Component.translatable("screen.jaymospowers.pod_flight.course", centre == there ? place(s.to()) : Galaxy.dark(view.eye, there) ? Galaxy.at(there).title()
			: place(SpacePlaces.COURSE + SpacePlaces.gate(centre)), centre != there && Galaxy.dark(view.eye, there) ? (int) FarShore.way(view.eye, there) : far);
		float[] p = view.project(centre);
		if (p != null && p[0] >= 0 && p[0] <= view.w && p[1] >= 0 && p[1] <= view.h) {
			float r = (float) Mth.clamp(size * p[2] + 3.0, 7.0, view.h / 3.0);
			bracket(graphics, p[0], p[1], r, GOLD);
			UiStyle.lineCentred(graphics, font, label, Math.round(p[0]), Math.round(p[1] + r + 4), 200, GOLD);
			return;
		}
		// off the glass: an arrow round the middle, pointing toward it
		float[] at = arrow(graphics, view, centre.subtract(view.eye), GOLD);
		UiStyle.lineCentred(graphics, font, label, Math.round(at[0]), Math.round(at[1] + 8), 200, GOLD);
	}

	/** The camera's view, for finding where a point in the world is on the glass. */
	record View(Vec3 eye, Vec3 forward, Vec3 left, Vec3 up, double focal, int w, int h) {
		static @Nullable View of(Minecraft minecraft, int w, int h, float partial) {
			Camera camera = minecraft.gameRenderer.mainCamera();
			double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
			if (tan <= 0.0 || w <= 0 || h <= 0) {
				return null;
			}
			Vec3[] axes = ShipView.axes(vec(camera.leftVector()), vec(camera.upVector()), partial);
			return new View(camera.position(), vec(camera.forwardVector()), axes[0], axes[1], h / 2.0 / tan, w, h);
		}

		/** (screen x, screen y, pixels per block, depth) of {@code at}, or null behind the camera. */
		float @Nullable [] project(Vec3 at) {
			Vec3 to = at.subtract(this.eye);
			double depth = to.dot(this.forward);
			if (depth < 1.0) {
				return null;
			}
			double sx = -to.dot(this.left) / depth, sy = to.dot(this.up) / depth;
			return new float[] {(float) (this.w / 2.0 + sx * this.focal), (float) (this.h / 2.0 - sy * this.focal), (float) (this.focal / depth), (float) depth};
		}

		private static Vec3 vec(org.joml.Vector3fc v) {
			return new Vec3(v.x(), v.y(), v.z());
		}
	}

	static void bracket(GuiGraphicsExtractor graphics, float cx, float cy, float r, int colour) {
		r = Math.min(r, 600.0F);
		int x0 = Math.round(cx - r), x1 = Math.round(cx + r), y0 = Math.round(cy - r), y1 = Math.round(cy + r);
		int len = Math.max(3, Math.round(r * 0.4F));
		graphics.fill(x0, y0, x0 + len, y0 + 1, colour);
		graphics.fill(x0, y0, x0 + 1, y0 + len, colour);
		graphics.fill(x1 - len, y0, x1, y0 + 1, colour);
		graphics.fill(x1 - 1, y0, x1, y0 + len, colour);
		graphics.fill(x0, y1 - 1, x0 + len, y1, colour);
		graphics.fill(x0, y1 - len, x0 + 1, y1, colour);
		graphics.fill(x1 - len, y1 - 1, x1, y1, colour);
		graphics.fill(x1 - 1, y1 - len, x1, y1, colour);
	}

	private static void line(GuiGraphicsExtractor graphics, float x0, float y0, float x1, float y1, int colour) {
		int steps = Math.max(1, Math.min(400, (int) Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0))));
		for (int i = 0; i <= steps; i++) {
			int x = Math.round(Mth.lerp(i / (float) steps, x0, x1)), y = Math.round(Mth.lerp(i / (float) steps, y0, y1));
			graphics.fill(x, y, x + 1, y + 1, colour);
		}
	}

	/** A bar with its name over its left end. */
	static void gauge(GuiGraphicsExtractor graphics, Font font, int x, int y, int w, Component label, float share, int colour) {
		graphics.text(font, label, x, y - 9, 0xFFC0C8D8, true);
		graphics.fill(x - 1, y - 1, x + w + 1, y + 5, FRAME_DARK);
		UiStyle.bar(graphics, x, y, w, 4, Mth.clamp(share, 0.0F, 1.0F), colour);
	}

	/**
	 * The cockpit's frame seen from the seat: a thin rail over the glass, a slim post slanting down each side, and a low coaming
	 * along the foot, brass-edged and riveted as the Tinkerer builds. It is the ship's, not the view's: it leans with the ship
	 * and swings toward where the nose points, so you feel the nose come round after your look.
	 */
	private static void canopy(GuiGraphicsExtractor graphics, @Nullable View view, PodFlight.State s, int w, int h, float partial) {
		float dx = 0.0F, dy = 0.0F;
		PodEntity ship = ShipView.ship();
		if (view != null && ship != null) {
			float[] nose = view.project(view.eye.add(Vec3.directionFromRotation(ship.getXRot(partial), ship.getYRot(partial)).scale(AIM_AT)));
			if (nose != null) {
				dx = Mth.clamp((nose[0] - w / 2.0F) * SWING, -w * SWING_MOST, w * SWING_MOST);
				dy = Mth.clamp((nose[1] - h / 2.0F) * SWING, -h * SWING_MOST, h * SWING_MOST);
			}
		}
		float cx = w / 2.0F, cy = h / 2.0F;
		graphics.pose().pushMatrix();
		graphics.pose().translate(cx + dx, cy + dy);
		graphics.pose().rotate((float) Math.toRadians(-ShipView.frameLean(partial)));
		graphics.pose().translate(-cx, -cy);
		// (drawn well past the glass's edges, so no gap shows as it leans)
		int over = Math.round(Math.max(w, h) * 0.25F);
		int top = Math.max(3, Math.round(h * 0.022F)), foot = Math.max(8, Math.round(h * 0.055F));
		graphics.fill(-over, -over, w + over, top, FRAME);
		graphics.fill(-over, top, w + over, top + 1, BRASS);
		graphics.fill(-over, h - foot, w + over, h + over, FRAME);
		graphics.fill(-over, h - foot, w + over, h - foot + 1, BRASS);
		// the coaming's hump ahead of the seat
		int hump = Math.round(w * 0.13F), rise = Math.max(3, Math.round(h * 0.018F));
		for (int i = 0; i < rise; i++) {
			int half = hump - i * 5;
			graphics.fill(Math.round(cx) - half, h - foot - i - 1, Math.round(cx) + half, h - foot - i, i == rise - 1 ? BRASS : FRAME);
		}
		// the posts, slanting out toward the top
		float thick = Math.max(3.0F, w * 0.011F);
		post(graphics, w * 0.045F, h - foot, -w * 0.01F, 0.0F, thick);
		post(graphics, w * 0.955F, h - foot, w * 1.01F, 0.0F, thick);
		// rivets
		for (int x = Math.round(w * 0.08F); x < w * 0.92F; x += 24) {
			graphics.fill(x, h - foot + 4, x + 2, h - foot + 6, FRAME_LIGHT);
		}
		graphics.pose().popMatrix();
	}

	/** A post {@code thick} pixels wide from (x0, y0) to (x1, y1), with a lit edge. */
	private static void post(GuiGraphicsExtractor graphics, float x0, float y0, float x1, float y1, float thick) {
		float dx = x1 - x0, dy = y1 - y0;
		int length = Math.round((float) Math.sqrt(dx * dx + dy * dy)), half = Math.round(thick / 2.0F);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x0, y0);
		graphics.pose().rotate((float) Math.atan2(dy, dx));
		graphics.fill(-4, -half, length + 40, half, FRAME);
		graphics.fill(-4, -half, length + 40, -half + 1, FRAME_LIGHT);
		graphics.fill(-4, half - 1, length + 40, half, FRAME_DARK);
		graphics.pose().popMatrix();
	}
}
