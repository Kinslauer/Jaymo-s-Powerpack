package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.HandsOff;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.client.music.SceneMusic;
import java.util.Map;
import java.util.Set;
import com.jaymoskingdoms.films.BossIntros;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A great foe's entrance ({@link BossIntros}) on your own game, in the way of the handshake's and the clash's films:
 * black bars slide in, the HUD and the boss bar clear, the movement keys go dead, and one free camera flies the film
 * without a cut. Andy, 2026-12-04 (the intro films' questions page): out to the creature as it roars, then back over your
 * shoulder and into your eyes.
 * <ol>
 * <li><b>Out:</b> the camera leaves your eyes, turning from where you looked to it, and flies to the ground in front of it.</li>
 * <li><b>The creature:</b> alone, from near the ground in front of it, pushing slowly in; it roars and the frame shakes
 * (a calm one only calls, and nothing shakes).</li>
 * <li><b>Back:</b> back the same side to over your shoulder, still on it, then into your eyes as the bars go. You aren't
 * drawn while the camera is at your head ({@link #hidesSelf}).</li>
 * </ol>
 * A creature's turn or fall ({@code BossTurns}) is still the creature's own shot throughout.
 * Andy's rules for our films hold: the camera stays on one side of the line between you and it (the 180 degree rule),
 * subjects sit on the thirds, and the shots are low. Every distance grows with the creature's size. A fresh attack or use
 * press, or holding sneak, skips it; a hit taken, its death, or yours ends it. Andy, 2026-12-20: "right or left click
 * should cancel the location and intro cutscenes, playing the zoom back into pov". A skip (a click, held sneak, Powers' skip
 * key) hands you back at once, keys and all, and the camera glides from wherever it is back into your eyes ({@link #GLIDE})
 * as the bars go; a hit, a death or the Films setting still cut straight back.
 * <p>
 * Andy: "it just needs music. it should fade in with the letterboxing and out as it ends. lingering for 5s." Every film
 * here has music ({@link SceneMusic}): the aerwhale's is Featherfall, the rest draw a music disc.
 */
public final class BossIntroClient {
	/** Each bar's height as a share of the screen's; how much of the way they slide a tick; how long before the end they go (ticks). */
	static final float BAR_SHARE = 0.12F, BAR_EASE = 0.25F;
	static final int BARS_OUT = 10;
	/** Where the legs end, as shares of the film: out to it, its shot, back over your shoulder; the rest is into your eyes. */
	static final float OUT_END = 0.3F, HERO_END = 0.72F, BACK_END = 0.86F;
	/** Over your shoulder: behind, across, over your eyes (blocks). */
	static final double SHOULDER_BACK = 2.4, SHOULDER_SIDE = 1.2, SHOULDER_UP = 0.25;
	/** How high the legs out and back bow over the straight line: this share of their length, at most these blocks, plus this. */
	static final double BOW_SHARE = 0.2, BOW_MAX = 3.0, BOW_PLUS = 0.5;
	/** How soon on the way out the camera has turned from where you looked to it (share of that leg). */
	static final double TURN_SHARE = 0.6;
	/** You aren't drawn while the camera is this near your eyes (blocks). */
	static final double HIDE_NEAR = 1.2;
	/** The creature's shot: out in front of it and to the side, in its sizes plus these (blocks); how much nearer it ends; how high over its feet, in its heights. */
	static final double HERO_OUT = 1.7, HERO_OUT_PLUS = 2.5, HERO_SIDE = 0.8, HERO_SIDE_PLUS = 1.0, HERO_PUSH = 0.3, HERO_UP = 0.12;
	/** It never comes nearer the creature than this share of the way from it to you. */
	static final double HERO_MAX_SHARE = 0.7;
	/** How far its frame is turned off the creature, as a share of the camera's distance (puts it on a third). */
	static final double THIRD = 0.14;
	/** The roar's shake: how long (ticks), and how hard at its height (blocks). */
	static final int SHAKE_TICKS = 30;
	static final double SHAKE = 0.07;
	/** Kept this far off a wall the camera would otherwise sink into (blocks). */
	static final double WALL_MARGIN = 0.3;
	/** How long sneak is held to skip (ticks). */
	static final int SKIP_HOLD = 12;
	/** A skip: how long the camera takes to glide back into your eyes (ticks). */
	static final int GLIDE = 14;
	/** The vanilla HUD hidden while it runs (the boss bar too: it comes up as the film ends). */
	private static final Identifier[] HIDDEN = {VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR, VanillaHudElements.ARMOR_BAR,
		VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH,
		VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS,
		VanillaHudElements.BOSS_BAR};

	private static boolean running, calm;
	private static int boss = -1, tick, length, roarAt, sneak, hurtBefore;
	/** Which film this is ({@link BossIntros.Play#INTRO}, a turn or a fall: those two are the creature's own shot throughout). */
	private static int mode;
	private static boolean handsBefore;
	/** The tick it was skipped at (-1: it wasn't): the film's own shot is held there while the camera glides home. */
	private static int skippedAt = -1;
	/** The world it was skipped in: another (death, a portal) ends the glide. */
	private static @Nullable ClientLevel glideWorld;
	private static @Nullable CameraType viewBefore;
	private static float side = 1.0F, bars, barsO;
	/** Where the creature's feet were last seen, and its size (width, height). */
	private static Vec3 bossAt = Vec3.ZERO;
	private static double wide = 1.0, tall = 2.0;
	/** The film's music ({@link SceneMusic}): the creature's own track, or null for a random disc. */
	private static @Nullable Identifier music;
	/** Great creatures with a track of their own (by entity id): the aerwhale rises to Featherfall. */
	static final Map<String, Identifier> OWN_MUSIC = Map.of("jaymospowers:aerwhale", JaymosKingdoms.id("scene_music.aerwhale"));
	/** Andy: "What if we played a loud whale breech". Great creatures whose call in the film is a breach instead (by entity id;
	 * the server leaves their own call out: {@code BossIntros.BREACHERS}). It plays at full loudness wherever the camera is,
	 * from where the creature is, starting {@link #BREACH_LEAD} ticks before the call so the crash lands on it. */
	static final Set<String> BREACHERS = Set.of("jaymospowers:aerwhale");
	/**
	 * Creatures drawn far bigger than their hit box: their drawn size (width, height in blocks) and how far their middle is
	 * above their feet, so every shot is set back from what you see, not from the box. Halcyon is a 100 block whale on a 6
	 * block box: framed by the box the creature's shot sat inside her. The Nethermaw is some 31 blocks long on an 8 block box,
	 * its back standing about 11 blocks over its feet, which sit under the lava.
	 */
	static final Map<String, double[]> DRAWN = Map.of("jaymospowers:halcyon", new double[] {100.0, 30.0, -15.0},
		"jaymoskingdoms:nethermaw", new double[] {31.0, 11.0, 3.0});
	/** A creature this big (blocks) is never filmed from nearer than this share of its size, whatever the gap to you. */
	static final double HUGE = 12.0, HUGE_CLEAR = 0.8;
	static final int BREACH_LEAD = 12;
	static final float BREACH_VOLUME = 1.0F;
	private static final Identifier BREACH = JaymosKingdoms.id("film.whale_breach");
	/** Whether this film's creature breaches. */
	private static boolean breaches;
	/** Which way you looked as it began; whether the camera was at your head last frame ({@link #hidesSelf}). */
	private static Vec3 lookedAt = new Vec3(0, 0, 1);
	private static boolean nearEyes;
	private static double @Nullable [] drawn;

	private BossIntroClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(BossIntros.Play.TYPE, (payload, context) -> start(context.client(), payload));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				tick(minecraft);
			}
		});
		for (Identifier id : HIDDEN) {
			HudElementRegistry.replaceElement(id, old -> (graphics, delta) -> {
				if (!running) {
					old.extractRenderState(graphics, delta);
				}
			});
		}
		HudElementRegistry.addLast(JaymosKingdoms.id("boss_intro"), (HudElement)BossIntroClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			stop(client, false);
			bars = 0.0F;
			barsO = 0.0F;
		});
	}

	/** Whether the movement keys are dead: the film is on (and not skipped: its glide home leaves you your keys). */
	public static boolean locked() {
		return running && skippedAt < 0;
	}

	/** Whether the camera is still this film's: on, or gliding home after a skip (other films wait for it). */
	public static boolean filming() {
		return running;
	}

	private static void start(Minecraft minecraft, BossIntros.Play play) {
		LocalPlayer self = minecraft.player;
		Entity it = self == null || minecraft.level == null ? null : minecraft.level.getEntity(play.entity());
		// another film, a screen, or nothing to film: not now (the server offers it again later)
		boolean gliding = running && skippedAt >= 0;
		if (running && !gliding || it == null || minecraft.gui.screen() != null || LoreFilmClient.locked() || PlaceIntroClient.locked()
			|| com.jaymoskingdoms.client.spirits.ClashCinematic.locked() || minecraft.getCameraEntity() != self) {
			if (!(running && boss == play.entity())) {
				ClientPlayNetworking.send(new BossIntros.State(play.entity(), BossIntros.State.REFUSED));
			}
			return;
		}
		if (gliding) {
			// (a new film of it, a turn or a fall, takes over a skipped one still gliding home)
			stop(minecraft, false);
		}
		running = true;
		skippedAt = -1;
		glideWorld = null;
		calm = play.calm();
		mode = play.mode();
		boss = play.entity();
		tick = 0;
		length = Math.max(20, play.ticks());
		roarAt = play.roarAt();
		sneak = 0;
		handsBefore = true;
		hurtBefore = self.hurtTime;
		viewBefore = minecraft.options.getCameraType();
		side = self.getRandom().nextBoolean() ? 1.0F : -1.0F;
		String kind = BuiltInRegistries.ENTITY_TYPE.getKey(it.getType()).toString();
		music = OWN_MUSIC.get(kind);
		breaches = BREACHERS.contains(kind) && play.roarAt() >= 0 && mode == BossIntros.Play.INTRO;
		drawn = DRAWN.get(kind);
		lookedAt = self.getViewVector(1.0F);
		nearEyes = false;
		seen(it);
		ClientPlayNetworking.send(new BossIntros.State(boss, BossIntros.State.BEGAN));
	}

	/** A move's progress, cut (held, then its end from halfway) with Reduced motion on (Andy's accessibility picks, 2026-12-19). */
	private static double cut(double s) {
		return com.jaymoskingdoms.client.MotionPrefs.filmCut((float)s);
	}

	private static void seen(Entity it) {
		bossAt = feet(it, it.position());
		wide = drawn != null ? drawn[0] : Math.max(0.6, it.getBbWidth());
		tall = drawn != null ? drawn[1] : Math.max(0.9, it.getBbHeight());
	}

	/** Where the bottom of what you see of it is: its feet, or for a drawn-big creature, under its drawn middle. */
	private static Vec3 feet(Entity it, Vec3 at) {
		return drawn != null ? at.add(0.0, drawn[2], 0.0) : at;
	}

	private static void tick(Minecraft minecraft) {
		barsO = bars;
		LocalPlayer self = minecraft.player;
		if (running) {
			Entity it = self == null || minecraft.level == null ? null : minecraft.level.getEntity(boss);
			// (read as they are: HandsOff has them dead to everything else while the film runs)
			boolean hands = HandsOff.raw(minecraft.options.keyAttack) || HandsOff.raw(minecraft.options.keyUse);
			sneak = minecraft.options.keyShift.isDown() ? sneak + 1 : 0;
			// a skip (a fresh click, held sneak, Powers' skip key) glides back into your eyes; a hit taken, or a Films setting
			// that leaves out films you only witness (Andy's accessibility picks, 2026-12-19), cuts straight back
			boolean skipped = hands && !handsBefore || sneak >= SKIP_HOLD || com.jaymoskingdoms.client.MotionPrefs.filmSkipped();
			boolean cut = self != null && self.hurtTime > hurtBefore || !com.jaymoskingdoms.client.MotionPrefs.filmAllows(false);
			handsBefore = hands;
			// (a fall is filmed through the creature's death: the camera stays where it was last seen)
			boolean gone = mode != BossIntros.Play.DEATH && (it == null || it instanceof LivingEntity living && !living.isAlive());
			if (skippedAt >= 0) {
				// gliding home after a skip: the film is already over for the server and your keys are yours
				if (self == null || !self.isAlive() || minecraft.level != glideWorld || ++tick - skippedAt >= GLIDE) {
					stop(minecraft, true);
				} else if (it != null) {
					seen(it);
				}
			} else if (self == null || !self.isAlive() || gone || cut || ++tick >= length) {
				stop(minecraft, true);
			} else if (skipped) {
				// Andy, 2026-12-20: a click cancels it, "playing the zoom back into pov": the creature carries on at once, and
				// the camera flies back into your eyes from wherever it is
				skippedAt = tick;
				glideWorld = minecraft.level;
				ClientPlayNetworking.send(new BossIntros.State(boss, BossIntros.State.ENDED));
			} else if (it == null) {
				hurtBefore = self.hurtTime;
			} else {
				hurtBefore = self.hurtTime;
				seen(it);
				if (breaches && tick == Math.max(1, roarAt - BREACH_LEAD)) {
					Vec3 at = it.getBoundingBox().getCenter();
					minecraft.getSoundManager().play(new SimpleSoundInstance(BREACH, SoundSource.NEUTRAL, BREACH_VOLUME, 1.0F,
						SoundInstance.createUnseededRandom(), false, 0, SoundInstance.Attenuation.NONE, at.x, at.y, at.z, false));
				}
				if (minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
					minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				}
				// you face it, so the film hands the view back looking at it
				Vec3 to = it.getBoundingBox().getCenter().subtract(self.getEyePosition());
				float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
				float pitch = (float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
				self.setYRot(yaw);
				self.setYHeadRot(yaw);
				self.setXRot(Mth.clamp(pitch, -60.0F, 60.0F));
			}
		}
		boolean up = running && skippedAt < 0 && tick < length - BARS_OUT;
		// the music comes in with the bars and lingers after them
		SceneMusic.scene("boss_intro", up, music);
		bars += ((up ? 1.0F : 0.0F) - bars) * BAR_EASE;
		if (!up && bars < 0.01F) {
			bars = 0.0F;
		}
	}

	private static void stop(Minecraft minecraft, boolean tell) {
		if (!running) {
			return;
		}
		if (viewBefore != null) {
			minecraft.options.setCameraType(viewBefore);
		}
		running = false;
		viewBefore = null;
		nearEyes = false;
		// (a skipped film told the server as it was skipped)
		if (tell && skippedAt < 0 && minecraft.getConnection() != null) {
			ClientPlayNetworking.send(new BossIntros.State(boss, BossIntros.State.ENDED));
		}
		boss = -1;
		skippedAt = -1;
		glideWorld = null;
	}

	private static double smooth(double k) {
		k = Mth.clamp(k, 0.0, 1.0);
		return k * k * (3.0 - 2.0 * k);
	}

	/** Whether you aren't drawn this frame ({@code FilmHidesViewerMixin}): the camera is at your head, leaving or coming back. */
	public static boolean hidesSelf(Entity entity) {
		return running && nearEyes && entity == Minecraft.getInstance().player;
	}

	/** Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}), or null when the film isn't running. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		if (!running || self == null || minecraft.getCameraEntity() != self || minecraft.level == null) {
			nearEyes = false;
			return null;
		}
		Entity it = minecraft.level.getEntity(boss);
		Vec3 me = self.getPosition(partialTicks);
		Vec3 eyes = self.getEyePosition(partialTicks);
		Vec3 feet = it != null ? feet(it, it.getPosition(partialTicks)) : bossAt;
		Vec3 body = feet.add(0.0, tall * 0.6, 0.0);
		Vec3 flat = new Vec3(feet.x - me.x, 0.0, feet.z - me.z);
		double gap = Math.max(0.5, flat.length());
		Vec3 axis = flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, self.getYRot()) : flat.normalize();
		// (one side of the line between you for the whole film: the 180 degree rule)
		Vec3 across = new Vec3(axis.z, 0.0, -axis.x).scale(side);
		float now = tick + partialTicks;
		// (the film's own shot, held where it was skipped while the camera glides home)
		float t = skippedAt >= 0 ? skippedAt : now;
		Vec3 pos;
		Vec3 look;
		if (mode != BossIntros.Play.INTRO) {
			// (a turn or a fall is the creature's own shot from first frame to last)
			Vec3[] hero = hero(self, feet, axis, across, gap, Math.min(0.999, cut(t / length)));
			pos = hero[0];
			look = hero[1];
		} else {
			double k = t / length;
			Vec3 ahead = Vec3.directionFromRotation(self.getViewXRot(partialTicks), self.getViewYRot(partialTicks));
			if (k < OUT_END) {
				// out of your eyes to the ground in front of it, turning from where you looked to it
				double s = cut(smooth(k / OUT_END));
				Vec3[] hero = hero(self, feet, axis, across, gap, 0.0);
				pos = bowed(eyes, hero[0], s);
				look = eyes.add(lookedAt.scale(Math.max(8.0, eyes.distanceTo(body)))).lerp(hero[1], smooth(s / TURN_SHARE));
			} else if (k < HERO_END) {
				// the creature alone, pushing in; it roars
				Vec3[] hero = hero(self, feet, axis, across, gap, cut((k - OUT_END) / (HERO_END - OUT_END)));
				pos = hero[0];
				look = hero[1];
			} else {
				Vec3 shoulder = clipped(self, eyes, eyes.add(axis.scale(-SHOULDER_BACK)).add(across.scale(SHOULDER_SIDE)).add(0.0, SHOULDER_UP, 0.0));
				if (k < BACK_END) {
					// back the same side to over your shoulder, still on it
					double s = cut(smooth((k - HERO_END) / (BACK_END - HERO_END)));
					Vec3[] hero = hero(self, feet, axis, across, gap, 1.0);
					pos = bowed(hero[0], shoulder, s);
					look = hero[1].lerp(body, smooth(s * 2.0));
				} else {
					// into your eyes, looking where you look (at it)
					double s = cut(smooth((k - BACK_END) / (1.0 - BACK_END)));
					pos = shoulder.lerp(eyes, s);
					look = body.lerp(eyes.add(ahead.scale(Math.max(8.0, eyes.distanceTo(body)))), s);
				}
			}
		}
		double home = 0.0;
		if (skippedAt >= 0) {
			// skipped: straight back into your eyes from wherever the camera is, looking where you look, kept on your side of
			// any wall between
			home = cut(smooth((now - skippedAt) / GLIDE));
			Vec3 ahead = Vec3.directionFromRotation(self.getViewXRot(partialTicks), self.getViewYRot(partialTicks));
			pos = clipped(self, eyes, pos.lerp(eyes, home));
			look = look.lerp(eyes.add(ahead.scale(Math.max(8.0, eyes.distanceTo(body)))), home);
		}
		// the roar's shake (dying away as a skip glides home)
		double shake = 0.0;
		float since = now - roarAt;
		if (!calm && since >= 0.0F && since < SHAKE_TICKS) {
			shake = SHAKE * (1.0 - since / SHAKE_TICKS) * Math.min(1.0, since / 3.0) * com.jaymoskingdoms.client.MotionPrefs.shake() * (1.0 - home);
			pos = pos.add(Math.sin(now * 2.7) * shake, Math.sin(now * 3.9 + 1.0) * shake, Math.cos(now * 3.1) * shake);
		}
		nearEyes = pos.distanceToSqr(eyes) < HIDE_NEAR * HIDE_NEAR;
		Vec3 dir = look.subtract(pos);
		dir = dir.lengthSqr() < 1.0E-6 ? axis : dir.normalize();
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z)) + Math.sin(now * 4.3) * shake * 20.0;
		double pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0))) + Math.sin(now * 5.1) * shake * 20.0;
		return new double[] {pos.x, pos.y, pos.z, yaw, pitch};
	}

	/**
	 * The creature's own shot, {@code s} of the way through its push-in: from the ground in front of it, it stands on the
	 * far third, looking into the frame. {where the camera is, what it looks at}.
	 */
	private static Vec3[] hero(LocalPlayer self, Vec3 feet, Vec3 axis, Vec3 across, double gap, double k) {
		double s = smooth(k);
		double size = Math.max(wide, tall);
		double out = Math.min((size * HERO_OUT + HERO_OUT_PLUS) * (1.0 - HERO_PUSH * s), gap * HERO_MAX_SHARE);
		if (size > HUGE) {
			// a creature this big is shot from outside itself, even when you stand right under it
			out = Math.max(out, size * HUGE_CLEAR * (1.0 - HERO_PUSH * 0.5 * s));
		}
		Vec3 pos = feet.add(axis.scale(-out)).add(across.scale(size * HERO_SIDE + HERO_SIDE_PLUS)).add(0.0, Math.max(0.4, tall * HERO_UP), 0.0);
		Vec3 head = feet.add(0.0, tall * 0.75, 0.0);
		Vec3 look = head.add(across.scale(pos.distanceTo(head) * THIRD));
		Vec3 kept = clipped(self, head, pos);
		// (pulled in by an island between, a huge creature's shot would end up inside it: past the island is better)
		return new Vec3[] {size > HUGE && kept.distanceTo(head) < size * 0.5 ? pos : kept, look};
	}

	/** {@code s} of the way from {@code a} to {@code b} on a curve bowed up over the straight line (a free camera's flight). */
	private static Vec3 bowed(Vec3 a, Vec3 b, double s) {
		Vec3 mid = a.lerp(b, 0.5).add(0.0, Math.min(BOW_MAX, a.distanceTo(b) * BOW_SHARE) + BOW_PLUS, 0.0);
		double u = 1.0 - s;
		return a.scale(u * u).add(mid.scale(2.0 * u * s)).add(b.scale(s * s));
	}

	/** {@code want}, or short of it where a wall stands between it and what it's looking at. */
	private static Vec3 clipped(LocalPlayer self, Vec3 from, Vec3 want) {
		HitResult hit = self.level().clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self));
		if (hit.getType() == HitResult.Type.MISS) {
			return want;
		}
		Vec3 back = hit.getLocation().subtract(from);
		double far = back.length();
		return far > WALL_MARGIN ? from.add(back.scale((far - WALL_MARGIN) / far)) : from;
	}

	/** The bars. */
	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float shown = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), barsO, bars);
		if (shown <= 0.0F) {
			return;
		}
		if (running) {
			// the film is up (vanilla HUD hidden): hide the zoned HUD too
			HudZones.hideFor(100);
		}
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		int bar = Math.round(height * BAR_SHARE * shown);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
	}
}
