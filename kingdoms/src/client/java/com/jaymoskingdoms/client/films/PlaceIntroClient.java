package com.jaymoskingdoms.client.films;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.client.music.SceneMusic;
import com.jaymoskingdoms.films.PlaceIntros;
import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.CameraType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A place's entrance ({@link PlaceIntros}) on your own game: one establishing drift, in the way of {@link BossIntroClient}
 * (black bars, the HUD cleared, skippable). Andy, 2026-12-02: the movement keys are never dead in it for long. It holds
 * you still for its first second ({@link #HOLD_TICKS}, Andy 2026-12-03: a key already held as it began used to end it at
 * once); after that, walk, and the camera glides back to you and the bars go while its name and music play on. The skip
 * buttons answer from the start.
 * <ul>
 * <li><b>Out in the open</b>: the camera starts high and wide on the place's far side, swings slowly round on one side
 * of the line between you and it, coming down as it goes, and settles behind your shoulder looking in.</li>
 * <li><b>Covered or underground</b> (most of its box under the ground): a low, slow push-in from behind you toward it.</li>
 * <li>As the bars go, the place's name is written on, letter by letter, low on the third, in the journal's hand
 * (the {@code jaymoskingdoms:hand} font) and the journal's ink, lightened to read on the picture.</li>
 * <li>Its music: the kind's own track from {@code assets/<ns>/place_music.json} (structure id to sound event; a pack can
 * add to it), else the music of the biome it stands in, else the game's own.</li>
 * </ul>
 * The light is the real time of day. Every camera point stays above the ground, out of walls, and inside your view distance.
 */
public final class PlaceIntroClient {
	// ---- tuning ----
	/** Each bar's height as a share of the screen's; how much of the way they slide a tick; how long before the end they go (ticks). */
	static final float BAR_SHARE = 0.12F, BAR_EASE = 0.2F;
	static final int BARS_OUT = 30;
	/** The aerial: how far out from the place's middle, in its half-widths plus these blocks; how high over its top at the start, in those, and at the end. */
	static final double ORBIT_SIZE = 1.5, ORBIT_PLUS = 14.0, HIGH_SHARE = 0.7, HIGH_MIN = 12.0;
	/** The last stretch: from this share of the film, it eases in behind your shoulder (behind, across, up: blocks). */
	static final double SETTLE_FROM = 0.72, SHOULDER_BACK = 2.6, SHOULDER_SIDE = 1.1, SHOULDER_UP = 0.9;
	/** The push-in on a covered place: starts this far behind you and this high, ends this much nearer it. */
	static final double PUSH_BACK = 6.0, PUSH_UP = 1.2, PUSH_IN = 5.0;
	/** A place this much under the ground (share of its box below the surface at its middle) is covered. */
	static final double COVERED_SHARE = 0.6;
	/** Kept this far over the ground and off walls (blocks); camera points stay this far inside the view distance. */
	static final double GROUND_MARGIN = 3.0, WALL_MARGIN = 0.3, VIEW_MARGIN = 24.0;
	/** How long you're held still as it begins (ticks): no step, and walking doesn't end it yet. */
	static final int HOLD_TICKS = 20;
	/** How long sneak is held to skip (ticks). */
	static final int SKIP_HOLD = 12;
	/** Walking off: how long the camera takes to glide back to you (ticks). */
	static final int WALK_OUT = 14;
	/** The name: ticks per letter as it's written, how long it stays once written, how long it fades; its scale on screen. */
	static final int LETTER_TICKS = 2, NAME_HOLD = 50, NAME_FADE = 25;
	static final float NAME_SCALE = 2.2F;
	/** The journal's ink ({@code ScrapScreen.INK}, 0x2B1A0C) lightened to read on the picture, and its shadow. */
	static final int NAME_INK = 0xE6D3B3, NAME_SHADOW = 0x2B1A0C;
	static final FontDescription HAND = new FontDescription.Resource(JaymosKingdoms.id("hand"));
	/** The vanilla HUD hidden while it runs. */
	private static final Identifier[] HIDDEN = {VanillaHudElements.CROSSHAIR, VanillaHudElements.HOTBAR, VanillaHudElements.ARMOR_BAR,
		VanillaHudElements.HEALTH_BAR, VanillaHudElements.FOOD_BAR, VanillaHudElements.AIR_BAR, VanillaHudElements.MOUNT_HEALTH,
		VanillaHudElements.INFO_BAR, VanillaHudElements.EXPERIENCE_LEVEL, VanillaHudElements.HELD_ITEM_TOOLTIP, VanillaHudElements.MOB_EFFECTS};

	private static boolean running, covered, handsBefore;
	private static String kind = "";
	private static String name = "";
	private static int tick, length, sneak, hurtBefore;
	/** The tick you walked off at (-1: you haven't); the film's music still to play after it ends early (ticks). */
	private static int walkedAt = -1, musicLeft;
	/** Ticks since the name began to be written (-1: not now). */
	private static int nameTick = -1;
	private static @Nullable CameraType viewBefore;
	private static float side = 1.0F, bars, barsO;
	private static AABB box = new AABB(0, 0, 0, 1, 1, 1);
	/** Where you stood when it began, and the line from there to the place (flat). */
	private static Vec3 from = Vec3.ZERO, axis = new Vec3(0, 0, 1);
	private static @Nullable Identifier music;
	/** The kinds' own tracks, read from the resource packs once. */
	private static @Nullable Map<String, Identifier> ownMusic;

	private PlaceIntroClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(PlaceIntros.Play.TYPE, (payload, context) -> start(context.client(), payload));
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
		HudElementRegistry.addLast(JaymosKingdoms.id("place_intro"), (HudElement)PlaceIntroClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			stop(client, false);
			bars = 0.0F;
			barsO = 0.0F;
			nameTick = -1;
			ownMusic = null;
		});
	}

	/** Whether the film is on (other films wait for it; the movement keys still answer, after {@link #holding()}). */
	public static boolean locked() {
		return running;
	}

	/** Whether the film has just begun and holds you still ({@code ClashInputMixin}): its first second, unless you've walked off. */
	public static boolean holding() {
		return running && walkedAt < 0 && tick < HOLD_TICKS;
	}

	private static void start(Minecraft minecraft, PlaceIntros.Play play) {
		LocalPlayer self = minecraft.player;
		if (running || self == null || minecraft.level == null || minecraft.gui.screen() != null || BossIntroClient.locked() || LoreFilmClient.locked()
			|| com.jaymoskingdoms.client.spirits.ClashCinematic.locked() || minecraft.getCameraEntity() != self) {
			if (!(running && kind.equals(play.kind()))) {
				ClientPlayNetworking.send(new PlaceIntros.State(play.kind(), PlaceIntros.State.REFUSED));
			}
			return;
		}
		running = true;
		walkedAt = -1;
		musicLeft = 0;
		kind = play.kind();
		name = play.name();
		tick = 0;
		length = PlaceIntros.FILM_TICKS;
		sneak = 0;
		handsBefore = true;
		hurtBefore = self.hurtTime;
		nameTick = -1;
		viewBefore = minecraft.options.getCameraType();
		side = self.getRandom().nextBoolean() ? 1.0F : -1.0F;
		box = new AABB(play.min().getX(), play.min().getY(), play.min().getZ(), play.max().getX() + 1, play.max().getY() + 1, play.max().getZ() + 1);
		from = self.position();
		Vec3 flat = new Vec3(box.getCenter().x - from.x, 0.0, box.getCenter().z - from.z);
		axis = flat.lengthSqr() < 1.0 ? Vec3.directionFromRotation(0.0F, self.getYRot()) : flat.normalize();
		BlockPos middle = BlockPos.containing(box.getCenter());
		double ground = minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle.getX(), middle.getZ());
		covered = (Math.min(ground, box.maxY) - box.minY) / Math.max(1.0, box.getYsize()) > COVERED_SHARE && ground > box.minY + 3;
		music = music(minecraft, kind, middle);
		ClientPlayNetworking.send(new PlaceIntros.State(kind, PlaceIntros.State.BEGAN));
	}

	/** The kind's own track, else its biome's music, else the game's. */
	private static Identifier music(Minecraft minecraft, String kind, BlockPos at) {
		if (ownMusic == null) {
			ownMusic = new HashMap<>();
			for (String namespace : minecraft.getResourceManager().getNamespaces()) {
				for (Resource resource : minecraft.getResourceManager().getResourceStack(Identifier.fromNamespaceAndPath(namespace, "place_music.json"))) {
					try (Reader reader = resource.openAsReader()) {
						JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
						for (Map.Entry<String, com.google.gson.JsonElement> entry : json.entrySet()) {
							Identifier track = Identifier.tryParse(entry.getValue().getAsString());
							if (track != null) {
								ownMusic.put(entry.getKey(), track);
							}
						}
					} catch (Exception e) {
						JaymosKingdoms.LOGGER.warn("bad place_music.json in {}: {}", resource.sourcePackId(), e.toString());
					}
				}
			}
		}
		Identifier own = ownMusic.get(kind);
		if (own != null) {
			return own;
		}
		if (minecraft.level != null) {
			var biome = minecraft.level.environmentAttributes().getValue(EnvironmentAttributes.BACKGROUND_MUSIC, at).defaultMusic();
			if (biome.isPresent()) {
				return biome.get().sound().value().location();
			}
		}
		return Identifier.withDefaultNamespace("music.game");
	}

	private static void tick(Minecraft minecraft) {
		barsO = bars;
		LocalPlayer self = minecraft.player;
		if (running) {
			boolean hands = minecraft.options.keyAttack.isDown() || minecraft.options.keyUse.isDown();
			sneak = minecraft.options.keyShift.isDown() ? sneak + 1 : 0;
			boolean skipped = hands && !handsBefore || sneak >= SKIP_HOLD || self != null && self.hurtTime > hurtBefore;
			handsBefore = hands;
			// (held still for its first second: a key already down as it began doesn't end it)
			boolean walking = tick >= HOLD_TICKS && (minecraft.options.keyUp.isDown() || minecraft.options.keyDown.isDown() || minecraft.options.keyLeft.isDown()
				|| minecraft.options.keyRight.isDown() || minecraft.options.keyJump.isDown());
			if (walking && walkedAt < 0) {
				// (you walk on: the camera comes back to you, the bars go, the name and the music carry on)
				walkedAt = tick;
				if (nameTick < 0) {
					nameTick = 0;
				}
			}
			if (self == null || !self.isAlive() || skipped || ++tick >= length || walkedAt >= 0 && tick - walkedAt >= WALK_OUT) {
				if (walkedAt >= 0 && tick < length) {
					musicLeft = length - BARS_OUT - tick;
				}
				stop(minecraft, true);
			} else if (walkedAt >= 0) {
				hurtBefore = self.hurtTime;
			} else {
				hurtBefore = self.hurtTime;
				if (minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
					minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
				}
				// you face the place, so the film hands the view back looking at it
				Vec3 to = box.getCenter().subtract(self.getEyePosition());
				float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
				self.setYRot(yaw);
				self.setYHeadRot(yaw);
				self.setXRot(Mth.clamp((float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG), -30.0F, 30.0F));
				if (tick == length - BARS_OUT && nameTick < 0) {
					nameTick = 0;
				}
			}
		}
		if (nameTick >= 0) {
			nameTick++;
			if (nameTick > name.length() * LETTER_TICKS + NAME_HOLD + NAME_FADE) {
				nameTick = -1;
			}
		}
		boolean up = running && tick < length - BARS_OUT && walkedAt < 0;
		if (musicLeft > 0) {
			musicLeft--;
		}
		SceneMusic.scene("place_intro", running && tick < length - BARS_OUT || musicLeft > 0, music);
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
		if (tell && minecraft.getConnection() != null) {
			ClientPlayNetworking.send(new PlaceIntros.State(kind, PlaceIntros.State.ENDED));
		}
	}

	private static double smooth(double k) {
		k = Mth.clamp(k, 0.0, 1.0);
		return k * k * (3.0 - 2.0 * k);
	}

	/** Where the camera is and which way it looks this frame ({x, y, z, yaw, pitch}), or null when the film isn't running. */
	public static double @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		if (!running || self == null || minecraft.getCameraEntity() != self || minecraft.level == null) {
			return null;
		}
		double k = (tick + partialTicks) / length;
		Vec3 me = self.getPosition(partialTicks);
		Vec3 middle = box.getCenter();
		Vec3 across = new Vec3(axis.z, 0.0, -axis.x).scale(side);
		// how far the camera may go from you and still see the world loaded
		double reach = Math.max(32.0, minecraft.options.getEffectiveRenderDistance() * 16.0 - VIEW_MARGIN);
		Vec3 shoulder = me.add(axis.scale(-SHOULDER_BACK)).add(across.scale(SHOULDER_SIDE)).add(0.0, SHOULDER_UP, 0.0);
		Vec3 look;
		Vec3 pos;
		if (covered) {
			// a low push-in from behind you toward its way in
			double s = smooth(k);
			Vec3 low = new Vec3(middle.x, Math.max(me.y + 1.0, box.minY + 1.0), middle.z);
			pos = me.add(axis.scale(-PUSH_BACK + PUSH_IN * s)).add(across.scale(SHOULDER_SIDE)).add(0.0, PUSH_UP, 0.0);
			look = low;
			pos = clipped(self, self.getEyePosition(partialTicks), pos);
		} else {
			double half = Math.max(box.getXsize(), box.getZsize()) * 0.5;
			double radius = half * ORBIT_SIZE + ORBIT_PLUS;
			double top = box.maxY;
			// round from the far side (0) through one side to your side (pi), coming down as it goes
			double swing = smooth(Math.min(1.0, k / SETTLE_FROM)) * Math.PI;
			Vec3 round = axis.scale(Math.cos(swing)).add(across.scale(Math.sin(swing)));
			double high = Math.max(HIGH_MIN, radius * HIGH_SHARE) * (1.0 - 0.6 * smooth(k));
			Vec3 orbit = new Vec3(middle.x, top, middle.z).add(round.scale(radius)).add(0.0, high, 0.0);
			// pulled in toward you if it would leave the loaded world
			Vec3 off = orbit.subtract(me);
			if (off.length() > reach) {
				orbit = me.add(off.scale(reach / off.length()));
			}
			orbit = overGround(minecraft, orbit);
			Vec3 lookAt = new Vec3(middle.x, (box.minY + box.maxY) * 0.5, middle.z);
			if (k < SETTLE_FROM) {
				pos = orbit;
				look = lookAt;
			} else {
				double s = smooth((k - SETTLE_FROM) / (1.0 - SETTLE_FROM));
				Vec3 settled = clipped(self, self.getEyePosition(partialTicks), shoulder);
				pos = orbit.lerp(settled, s);
				look = lookAt.lerp(lookAt.add(0.0, -box.getYsize() * 0.25, 0.0), s);
			}
		}
		if (walkedAt >= 0) {
			// walking off: glide back to just behind you, looking where you look
			double s = smooth((tick - walkedAt + partialTicks) / WALK_OUT);
			Vec3 eyes = self.getEyePosition(partialTicks);
			Vec3 ahead = Vec3.directionFromRotation(self.getViewXRot(partialTicks), self.getViewYRot(partialTicks));
			Vec3 behind = clipped(self, eyes, eyes.subtract(ahead.scale(SHOULDER_BACK)).add(0.0, 0.3, 0.0));
			pos = pos.lerp(behind, s);
			look = look.lerp(eyes.add(ahead.scale(8.0)), s);
		}
		Vec3 dir = look.subtract(pos);
		dir = dir.lengthSqr() < 1.0E-6 ? axis : dir.normalize();
		double yaw = Math.toDegrees(Math.atan2(-dir.x, dir.z));
		double pitch = Math.toDegrees(-Math.asin(Mth.clamp(dir.y, -1.0, 1.0)));
		return new double[] {pos.x, pos.y, pos.z, yaw, pitch};
	}

	/** {@code at}, raised clear of the ground under it. */
	private static Vec3 overGround(Minecraft minecraft, Vec3 at) {
		int ground = minecraft.level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(at.x), Mth.floor(at.z));
		return at.y < ground + GROUND_MARGIN ? new Vec3(at.x, ground + GROUND_MARGIN, at.z) : at;
	}

	/** {@code want}, or short of it where a wall stands between it and {@code from}. */
	private static Vec3 clipped(LocalPlayer self, Vec3 from, Vec3 want) {
		HitResult hit = self.level().clip(new ClipContext(from, want, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, self));
		if (hit.getType() == HitResult.Type.MISS) {
			return want;
		}
		Vec3 back = hit.getLocation().subtract(from);
		double far = back.length();
		return far > WALL_MARGIN ? from.add(back.scale((far - WALL_MARGIN) / far)) : from;
	}

	/** The bars, and the name written on as they go. */
	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float shown = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), barsO, bars);
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (shown > 0.0F) {
			if (running) {
				HudZones.hideFor(100);
			}
			int bar = Math.round(height * BAR_SHARE * shown);
			graphics.fill(0, 0, width, bar, 0xFF000000);
			graphics.fill(0, height - bar, width, height, 0xFF000000);
		}
		if (nameTick < 0 || name.isEmpty()) {
			return;
		}
		int letters = Math.min(name.length(), nameTick / LETTER_TICKS + 1);
		int fadeFrom = name.length() * LETTER_TICKS + NAME_HOLD;
		float alpha = nameTick < fadeFrom ? 1.0F : 1.0F - (nameTick - fadeFrom) / (float)NAME_FADE;
		if (alpha <= 0.02F) {
			return;
		}
		Font font = Minecraft.getInstance().font;
		Style hand = Style.EMPTY.withFont(HAND);
		Component whole = Component.literal(name).withStyle(hand);
		Component written = Component.literal(name.substring(0, letters)).withStyle(hand);
		int a = Math.round(alpha * 255.0F) << 24;
		// low on the left third, where the whole name will end up starting
		float x = width / 3.0F - font.width(whole) * NAME_SCALE * 0.5F;
		float y = height * (2.0F / 3.0F) + height * 0.06F;
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(NAME_SCALE, NAME_SCALE);
		graphics.text(font, written, 1, 1, a | NAME_SHADOW, false);
		graphics.text(font, written, 0, 0, a | NAME_INK, false);
		graphics.pose().popMatrix();
	}
}
