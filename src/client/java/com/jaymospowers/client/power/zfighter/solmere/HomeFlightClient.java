package com.jaymospowers.client.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.CrawlTaps;
import com.jaymospowers.client.FilmPrefs;
import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.client.sound.SceneMusic;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.solmere.ScoutFlight;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The flight home as a film (Andy's picks, 2026-12-25: about 45 seconds, black bars, the camera outside on the three of them, real
 * flying through the real worlds, the scouts talking on the way). The server flies it ({@code SolmereScouts}); here the same way
 * is flown on this game's own clock, so the three move smoothly whatever the network does, and the camera goes with them:
 * <ul>
 * <li><b>Up</b>: from the ground, watching them go; then over them, the land falling away and the clouds coming down past.</li>
 * <li><b>Away</b>: ahead of them, looking back at the world they leave.</li>
 * <li><b>In</b>: behind them, Solmere coming up out of the dark.</li>
 * <li><b>Down</b>: behind them over the sea, beside them over the roofs, and from the square as they come down into it; then into
 * your own eyes.</li>
 * </ul>
 * The skip key ends it in the city, as does the Films setting. Each crossing between worlds is a short dark.
 */
public final class HomeFlightClient {
	/** Each bar's height (share of the screen) and how much of the way they slide a tick. */
	private static final float BAR = 0.12F, BAR_EASE = 0.12F;
	/** Coming out of the dark after a crossing, going into it before one, and out of it after a skip (ticks). */
	private static final int DAWN = 14, DUSK = 10, AFTER_SKIP = 20;
	/** From the last shot into your own eyes (ticks). */
	private static final int HOME = 28;
	/** The clock waits this long at most for the far side of a crossing to be there (ticks); with no word from the server this long past a leg's end, it's over. */
	private static final int WAITS = 60, FORSAKEN = 200;
	/** The cuts within a leg (shares of it). */
	private static final double OVERHEAD = 0.42, BESIDE = 0.42, SQUARE = ScoutFlight.SETTLES;
	/** Kept this far off a wall (blocks). */
	private static final double WALL = 0.3;
	/** A line fades in and out (ticks); the skip key is named this long. */
	private static final int LINE_FADE = 8, HINT = 110;

	private static ScoutFlight.@Nullable Fly fly;
	private static int clock, waited, shown, easing = -1, blinded;
	private static boolean skipping;
	private static @Nullable CameraType viewBefore;
	private static double @Nullable [] last;
	private static float bars, barsO;
	private static @Nullable Wind wind;

	private HomeFlightClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ScoutFlight.Fly.TYPE, (payload, context) -> leg(context.client(), payload));
		ClientPlayNetworking.registerGlobalReceiver(ScoutFlight.Down.TYPE, (payload, context) -> down(context.client(), payload.eased()));
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			if (filming() && !minecraft.isPaused()) {
				if (fly != null && !skipping && FilmPrefs.skipped()) {
					skip();
				}
				// your hands are your own again once your feet are
				KeyMapping.releaseAll();
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				tick(minecraft);
				ScoutPose.tick(minecraft.level);
			}
		});
		HudElementRegistry.addLast(JaymosPowers.id("solmere_home_flight"), (HudElement)HomeFlightClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			stop(client);
			bars = barsO = 0.0F;
			blinded = 0;
		});
	}

	/** Whether the film has the camera. */
	public static boolean filming() {
		return fly != null || easing >= 0;
	}

	private static void skip() {
		skipping = true;
		if (ClientPlayNetworking.canSend(ScoutFlight.Skip.TYPE)) {
			ClientPlayNetworking.send(new ScoutFlight.Skip());
		}
	}

	private static void leg(Minecraft minecraft, ScoutFlight.Fly next) {
		LocalPlayer self = minecraft.player;
		if (self == null || skipping) {
			return;
		}
		if (fly == null) {
			// on your feet, for when they put you down
			CrawlTaps.getUp();
			if (!FilmPrefs.allows(true)) {
				skip();
				return;
			}
			if (minecraft.gui.screen() != null) {
				minecraft.gui.setScreen(null);
			}
			FilmPrefs.drain();
			viewBefore = minecraft.options.getCameraType();
			shown = 0;
			easing = -1;
		}
		fly = next;
		clock = -ScoutFlight.DARK[next.leg()];
		waited = 0;
	}

	private static void down(Minecraft minecraft, boolean eased) {
		boolean was = fly != null;
		fly = null;
		if (was && eased && !skipping && last != null) {
			easing = 0;
		} else {
			if (was) {
				blinded = AFTER_SKIP;
			}
			stop(minecraft);
		}
		skipping = false;
	}

	private static void stop(Minecraft minecraft) {
		boolean was = viewBefore != null;
		if (was) {
			minecraft.options.setCameraType(viewBefore);
		}
		fly = null;
		easing = -1;
		viewBefore = null;
		last = null;
		skipping = false;
		if (was) {
			// the keys still held down count again
			KeyMapping.setAll();
		}
	}

	private static void tick(Minecraft minecraft) {
		barsO = bars;
		if (blinded > 0) {
			blinded--;
		}
		LocalPlayer self = minecraft.player;
		ScoutFlight.Fly now = fly;
		if (now != null && self != null) {
			shown++;
			fly(self, now);
			if (clock > ScoutFlight.TICKS[now.leg()] + FORSAKEN) {
				stop(minecraft);
			}
		} else if (easing >= 0 && ++easing > HOME) {
			stop(minecraft);
		}
		if (filming() && minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
			// the body drawn, and no hand in view
			minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		}
		if (fly != null && (wind == null || wind.isStopped())) {
			wind = new Wind();
			minecraft.getSoundManager().play(wind);
		}
		SceneMusic.scene("solmere_home_flight", filming());
		bars += ((fly != null ? 1.0F : 0.0F) - bars) * BAR_EASE;
		if (fly == null && bars < 0.01F) {
			bars = 0.0F;
		}
	}

	/** Whether the world {@code leg} is flown through is the one here. */
	private static boolean there(LocalPlayer self, int leg) {
		return switch (leg) {
			case ScoutFlight.LIFT -> true;
			// (into Solmere, or back down into the world a camp is in)
			case ScoutFlight.DOWN -> self.level().dimension() != SpaceFlight.DEEP_SPACE;
			default -> self.level().dimension() == SpaceFlight.DEEP_SPACE;
		};
	}

	/** The clock on, and the three of them where it says, this tick and last. */
	private static void fly(LocalPlayer self, ScoutFlight.Fly now) {
		Entity carrier = self.level().getEntity(now.carrier()), lead = self.level().getEntity(now.lead());
		boolean ready = there(self, now.leg()) && carrier != null;
		if (clock < -1 || ready || ++waited > WAITS) {
			clock++;
		}
		if (!there(self, now.leg())) {
			return;
		}
		int ticks = ScoutFlight.TICKS[now.leg()];
		double u = Math.max(0.0, clock) / ticks, was = Math.max(0.0, clock - 1.0) / ticks;
		Vec3 at = ScoutFlight.at(now.way(), u), from = ScoutFlight.at(now.way(), was);
		put(self, at, from);
		put(carrier, at, from);
		put(lead, ScoutFlight.lead(now.way(), u, ticks), ScoutFlight.lead(now.way(), was, ticks));
		Vec3 heading = ScoutFlight.heading(now.way());
		float yaw = (float)(Mth.atan2(heading.z, heading.x) * Mth.RAD_TO_DEG) - 90.0F;
		self.setYRot(yaw);
		self.yRotO = yaw;
		self.setYHeadRot(yaw);
		self.setXRot(0.0F);
		self.xRotO = 0.0F;
	}

	private static void put(@Nullable Entity e, Vec3 at, Vec3 from) {
		if (e != null) {
			e.setPos(at.x, at.y, at.z);
			e.setOldPosAndRot(from, e.getYRot(), e.getXRot());
			e.setDeltaMovement(Vec3.ZERO);
			e.resetFallDistance();
		}
	}

	// ---- the camera ------------------------------------------------------------------------------------------------------

	/** Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}), or null when the film isn't running. */
	public static double @Nullable [] view(Minecraft minecraft, float partial) {
		LocalPlayer self = minecraft.player;
		if (!filming() || self == null || minecraft.getCameraEntity() != self) {
			return null;
		}
		ScoutFlight.Fly now = fly;
		if (now == null) {
			return home(self, partial);
		}
		if (!there(self, now.leg())) {
			return last;
		}
		last = shot(self, now, Mth.clamp((clock + partial) / ScoutFlight.TICKS[now.leg()], 0.0F, 1.0F));
		return last;
	}

	/** Into your own eyes. */
	private static double @Nullable [] home(LocalPlayer self, float partial) {
		double[] from = last;
		if (from == null) {
			return null;
		}
		float t = Mth.clamp((easing + partial) / HOME, 0.0F, 1.0F);
		// (Reduced motion: a cut, not a flight)
		float k = MotionSettings.reduced() ? (t < 0.5F ? 0.0F : 1.0F) : t * t * (3.0F - 2.0F * t);
		Vec3 eye = self.getEyePosition(partial);
		return new double[] {Mth.lerp(k, from[0], eye.x), Mth.lerp(k, from[1], eye.y), Mth.lerp(k, from[2], eye.z),
			from[3] + Mth.wrapDegrees(self.getYRot(partial) - from[3]) * k, Mth.lerp(k, from[4], self.getXRot(partial))};
	}

	private static double[] shot(LocalPlayer self, ScoutFlight.Fly now, double u) {
		List<Vec3> way = now.way();
		Vec3 heading = ScoutFlight.heading(way), right = ScoutFlight.right(heading), up = new Vec3(0.0, 1.0, 0.0);
		Vec3 on = ScoutFlight.at(way, u).add(0.0, 1.1, 0.0);
		// (a little drift in every shot, so none of them is nailed down; none with Reduced motion on)
		double drift = MotionSettings.reduced() ? 0.5 : u;
		Vec3 at, look, from;
		switch (now.leg()) {
			case ScoutFlight.LIFT -> {
				look = on.add(right.scale(0.9));
				if (u < OVERHEAD) {
					from = way.get(0).add(0.0, 1.2, 0.0);
					at = way.get(0).add(heading.scale(3.6)).subtract(right.scale(3.4 - drift)).add(0.0, 0.7, 0.0);
				} else {
					from = on;
					at = on.add(up.scale(4.2)).add(heading.scale(2.6)).subtract(right.scale(2.2));
				}
			}
			case ScoutFlight.OUT -> {
				Vec3 along = along(way);
				from = null;
				look = on.add(toward(on, now.mark()).scale(4.0));
				at = on.add(along.scale(5.5)).add(right.scale(0.4 + 1.6 * drift)).add(up.scale(1.5));
			}
			case ScoutFlight.IN -> {
				Vec3 along = along(way);
				from = null;
				look = on.add(toward(on, now.mark()).scale(12.0));
				at = on.subtract(along.scale(5.8)).add(up.scale(1.7)).subtract(right.scale(1.8 - 1.2 * drift));
			}
			default -> {
				if (u < BESIDE) {
					Vec3 motion = ScoutFlight.motion(way, u, ScoutFlight.TICKS[ScoutFlight.DOWN]);
					Vec3 along = motion.lengthSqr() < 1.0E-6 ? heading : motion.normalize();
					from = on;
					look = on.add(along.scale(9.0));
					at = on.subtract(heading.scale(6.6)).add(up.scale(2.6)).subtract(right.scale(1.4));
				} else if (u < SQUARE) {
					from = on;
					look = on.add(right.scale(0.8));
					at = on.subtract(right.scale(6.0)).add(heading.scale(3.4 - 3.0 * drift)).add(up.scale(0.9));
				} else {
					from = now.mark().add(0.0, 1.6, 0.0);
					look = on.add(right.scale(0.8));
					at = now.mark().add(heading.scale(6.4)).subtract(right.scale(2.4)).add(up.scale(1.5));
				}
			}
		}
		if (from != null) {
			at = clipped(self, from, at);
		}
		Vec3 to = look.subtract(at);
		to = to.lengthSqr() < 1.0E-6 ? heading : to.normalize();
		return new double[] {at.x, at.y, at.z, Math.toDegrees(Math.atan2(-to.x, to.z)), Math.toDegrees(-Math.asin(Mth.clamp(to.y, -1.0, 1.0)))};
	}

	private static Vec3 along(List<Vec3> way) {
		return toward(way.get(0), way.get(way.size() - 1));
	}

	private static Vec3 toward(Vec3 from, Vec3 to) {
		Vec3 d = to.subtract(from);
		return d.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : d.normalize();
	}

	/** {@code want}, or short of it where a wall stands between it and {@code from}. */
	private static Vec3 clipped(LocalPlayer self, Vec3 from, Vec3 want) {
		HitResult hit = self.level().clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self));
		if (hit.getType() == HitResult.Type.MISS) {
			return want;
		}
		Vec3 back = hit.getLocation().subtract(from);
		double length = back.length();
		return length > WALL ? from.add(back.scale((length - WALL) / length)) : from;
	}

	// ---- the bars, the dark, the words -----------------------------------------------------------------------------------

	private static float dark(float partial) {
		ScoutFlight.Fly now = fly;
		if (now == null) {
			return blinded > 0 ? Mth.clamp((blinded - partial) / AFTER_SKIP, 0.0F, 1.0F) : 0.0F;
		}
		if (skipping) {
			return 1.0F;
		}
		float t = clock + partial;
		if (t < 0.0F) {
			// (the first is a blink; every other leg ended in the dark)
			return now.leg() == ScoutFlight.LIFT ? Mth.clamp((t + ScoutFlight.DARK[0]) / 6.0F, 0.0F, 1.0F) : 1.0F;
		}
		float out = 1.0F - Mth.clamp(t / DAWN, 0.0F, 1.0F);
		float in = now.leg() == ScoutFlight.DOWN ? 0.0F : Mth.clamp((t - (ScoutFlight.TICKS[now.leg()] - DUSK)) / DUSK, 0.0F, 1.0F);
		return Math.max(out, in);
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float partial = delta.getGameTimeDeltaPartialTick(false);
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		float dark = dark(partial);
		if (dark > 0.0F) {
			graphics.fill(0, 0, width, height, Math.round(dark * 255.0F) << 24);
		}
		float in = Mth.lerp(partial, barsO, bars);
		if (in <= 0.0F) {
			return;
		}
		int bar = Math.round(height * BAR * in);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
		ScoutFlight.Fly now = fly;
		if (now == null || skipping) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		if (shown < HINT) {
			Component hint = Component.translatable("hud.jaymospowers.solmere_flight.skip", FilmPrefs.skipKey());
			int alpha = Math.round(150.0F * Mth.clamp((HINT - shown) / 20.0F, 0.0F, 1.0F) * in);
			if (alpha > 8) {
				graphics.text(font, hint, width - font.width(hint) - 8, Math.max(2, (bar - 8) / 2), alpha << 24 | 0xFFFFFF, false);
			}
		}
		for (ScoutFlight.Line line : now.lines()) {
			float t = clock + partial - line.at();
			if (t < 0.0F || t > line.ticks()) {
				continue;
			}
			int alpha = Math.round(255.0F * Mth.clamp(Math.min(t, line.ticks() - t) / LINE_FADE, 0.0F, 1.0F));
			if (alpha <= 8) {
				continue;
			}
			Component words = Component.empty().append(line.who().copy().withStyle(ChatFormatting.GOLD)).append(Component.literal("  ")).append(line.words());
			List<FormattedCharSequence> rows = font.split(words, Math.round(width * 0.72F));
			int y = height - bar + Math.max(2, (bar - rows.size() * (font.lineHeight + 1)) / 2);
			if (rows.size() * (font.lineHeight + 1) > bar) {
				// (a small screen: up off the bar's foot, over the picture)
				y = height - 2 - rows.size() * (font.lineHeight + 1);
			}
			for (FormattedCharSequence row : rows) {
				graphics.text(font, row, (width - font.width(row)) / 2, y, alpha << 24 | 0xFFFFFF, true);
				y += font.lineHeight + 1;
			}
		}
	}

	/** The rush of air: none out in the dark between worlds. */
	private static final class Wind extends AbstractTickableSoundInstance {
		private static final float LOUD = 0.55F;

		Wind() {
			super(SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			this.looping = true;
			this.delay = 0;
			this.volume = 0.0001F;
			this.pitch = 0.9F;
			this.relative = true;
			this.attenuation = SoundInstance.Attenuation.NONE;
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		@Override
		public void tick() {
			ScoutFlight.Fly now = fly;
			float want = 0.0F;
			if (now != null && clock > 0 && !skipping && (now.leg() == ScoutFlight.LIFT || now.leg() == ScoutFlight.DOWN)) {
				int ticks = ScoutFlight.TICKS[now.leg()];
				want = LOUD * (float)Mth.clamp(ScoutFlight.motion(now.way(), (double)clock / ticks, ticks).length() / 1.6, 0.0, 1.0);
			}
			this.volume = Math.max(0.0001F, this.volume + (want - this.volume) * 0.1F);
			if (now == null && this.volume < 0.005F) {
				this.stop();
			}
		}
	}
}
