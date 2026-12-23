package com.jaymospowers.client.power.chrono;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.chrono.ChronoPower;
import com.jaymospowers.power.chrono.ChronoSlowTime;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.Iterator;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * The glyphs that mark a Chrono while he holds the clock, in Time Stop ({@link ChronoTimeStopClient}) and while he slows
 * time ({@link ChronoSlowTime#SLOWING}). Andy (2026-12-23): "The glyphs should follow him as he moves as that should be a
 * new way to signify the chrono within timestop [...] There should also be a slight shimmer as they move, heard louder
 * whenever the camera is close" ({@link ChronoShimmer}).
 *
 * <p>About two dozen gold runes circle him loosely. Each is drawn toward its own place round him, some quickly and some
 * slowly, so they stream out behind as he walks and gather back in when he stops. When time runs on they burst outward and
 * fade. Everyone sees them, held players too. In his own first person only the few at the edges of the view are drawn.
 *
 * <p>They are drawn here and not as particles, because the stopped clock holds every particle still. Speedsters and
 * implants that slow time without being a Chrono don't have them.
 */
public final class ChronoGlyphs {
	/** How many, and how many in low-end mode; how far away (blocks) they're drawn. */
	static final int COUNT = 24, COUNT_LOW = 12;
	static final double VIEW_DISTANCE = 64.0;
	/** Half a glyph's width (blocks), its colour (whiter than the gold of the held blows' marks) and strongest alpha. */
	static final float SIZE = 0.13F;
	static final int COLOR = 0xFFDC8C, ALPHA = 0xF0;
	/** Their circles round him: radius (blocks, for a body 1.8 tall), height (shares of his), turn (radians a tick), bob. */
	static final double RADIUS_MIN = 0.75, RADIUS_MAX = 1.5, LOW = 0.12, HIGH = 1.15, TURN_MIN = 0.025, TURN_MAX = 0.06, BOB = 0.08;
	/** One in this many circles the other way. */
	static final int REVERSED = 4;
	/** How much of the way to its place a glyph goes each tick (slowest, quickest), and the furthest it can fall behind (blocks). */
	static final double PULL_MIN = 0.06, PULL_MAX = 0.25, LEASH = 4.5;
	/** Moving further than this in a tick (blocks) is a blink, not a run: the glyphs go with him. */
	static final double BLINK = 8.0;
	/** Ticks to fade in, and to burst away when time runs on; the burst's speed (blocks a tick) and how much of it is kept each tick. */
	static final int FADE_IN = 12, BURST = 16;
	static final double BURST_MIN = 0.2, BURST_MAX = 0.36, BURST_KEEP = 0.86;
	/** In his own eyes: none nearer the crosshair than the first angle, full past the second (degrees), smaller, and hardly trailing. */
	static final float OWN_CLEAR = 28.0F, OWN_FULL = 36.0F, OWN_SIZE = 0.6F;
	static final double OWN_TRAIL = 0.2;

	private static final Identifier[] TEXTURES = new Identifier[6];
	static {
		for (int i = 0; i < TEXTURES.length; i++) {
			TEXTURES[i] = JaymosPowers.id("textures/particle/magic/rune_" + i + ".png");
		}
	}

	private static final Int2ObjectMap<Swarm> SWARMS = new Int2ObjectOpenHashMap<>();
	/** Who else holds the clock here, by entity id: a film's Chrono, who is an actor and no player ({@link #mark}). */
	private static final it.unimi.dsi.fastutil.ints.IntSet MARKED = new it.unimi.dsi.fastutil.ints.IntOpenHashSet();
	private static @Nullable ClientLevel level;

	private ChronoGlyphs() {
	}

	/** Called once from {@link ChronoPowerClient#init()}. */
	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(ChronoGlyphs::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(ChronoGlyphs::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
	}

	/** Whether {@code player} is a Chrono holding the clock (stopped, or slowed), as this client knows it. */
	static boolean holdsClock(Player player) {
		return ChronoTimeStopClient.isOwner(player) || player.hasAttached(ChronoSlowTime.SLOWING) && Powers.has(player, ChronoPower.INSTANCE);
	}

	/**
	 * A film's Chrono (Kingdoms' teaser): {@code entity} has the glyphs and their shimmer from now on as a Chrono holding
	 * the clock does, or, {@code holding} false, lets them go (they burst outward and fade).
	 */
	public static void mark(Entity entity, boolean holding) {
		if (holding) {
			MARKED.add(entity.getId());
		} else {
			MARKED.remove(entity.getId());
		}
	}

	private static boolean holds(Entity entity) {
		return entity instanceof Player player ? holdsClock(player) : MARKED.contains(entity.getId());
	}

	private static void clear() {
		MARKED.clear();
		for (Swarm swarm : SWARMS.values()) {
			swarm.live = false; // (its shimmer fades itself out)
		}
		SWARMS.clear();
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level != level) {
			clear();
			level = minecraft.level;
		}
		if (level == null || minecraft.isPaused()) {
			return;
		}
		for (Player player : level.players()) {
			if (holdsClock(player) && shown(player) && !SWARMS.containsKey(player.getId())) {
				SWARMS.put(player.getId(), new Swarm(player.position(), LowEndMode.on() ? COUNT_LOW : COUNT, level.getRandom()));
			}
		}
		for (var it = MARKED.iterator(); it.hasNext();) {
			int id = it.nextInt();
			Entity marked = level.getEntity(id);
			if (marked == null) {
				it.remove();
			} else if (shown(marked) && !SWARMS.containsKey(id)) {
				SWARMS.put(id, new Swarm(marked.position(), LowEndMode.on() ? COUNT_LOW : COUNT, level.getRandom()));
			}
		}
		if (SWARMS.isEmpty()) {
			return;
		}
		for (Iterator<Int2ObjectMap.Entry<Swarm>> it = SWARMS.int2ObjectEntrySet().iterator(); it.hasNext();) {
			Int2ObjectMap.Entry<Swarm> entry = it.next();
			Swarm swarm = entry.getValue();
			Entity player = level.getEntity(entry.getIntKey());
			if (player != null && !shown(player)) {
				// gone unseen: nothing may give him away
				swarm.live = false;
				it.remove();
				continue;
			}
			swarm.step(player == null ? swarm.feet : player.position(), player == null ? swarm.height : player.getBbHeight(),
				player != null && player.isAlive() && holds(player));
			if (swarm.done()) {
				it.remove();
			} else if (swarm.live) {
				ChronoShimmer.keep(swarm);
			}
		}
	}

	private static boolean shown(Entity player) {
		return !player.isInvisible() && !player.isSpectator();
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.level != level || SWARMS.isEmpty()) {
			return;
		}
		// (true: the real share of the tick, which a stopped clock would otherwise hold at 1)
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true);
		Vec3 eye = context.levelState().cameraRenderState.pos;
		Camera camera = minecraft.gameRenderer.mainCamera();
		boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
		for (Int2ObjectMap.Entry<Swarm> entry : SWARMS.int2ObjectEntrySet()) {
			Swarm swarm = entry.getValue();
			if (swarm.feet.distanceToSqr(eye) > VIEW_DISTANCE * VIEW_DISTANCE) {
				continue;
			}
			boolean own = firstPerson && minecraft.player != null && entry.getIntKey() == minecraft.player.getId();
			draw(swarm, own, partial, eye, camera.forwardVector(), camera.leftVector(), camera.upVector(), context.poseStack(),
				context.submitNodeCollector());
		}
	}

	private static void draw(Swarm swarm, boolean own, float partial, Vec3 eye, Vector3fc forward, Vector3fc left, Vector3fc up, PoseStack poseStack,
		SubmitNodeCollector collector) {
		int count = swarm.glyphs.length;
		float fade = swarm.fade(partial);
		// where each one is from the eye, and how strongly it shows
		float[] at = new float[count * 4];
		for (int i = 0; i < count; i++) {
			Vec3 p = swarm.at(i, partial, own).subtract(eye);
			float alpha = fade * (own ? edge(p, forward) : 1.0F);
			at[i * 4] = (float)p.x;
			at[i * 4 + 1] = (float)p.y;
			at[i * 4 + 2] = (float)p.z;
			at[i * 4 + 3] = alpha;
		}
		float half = SIZE * swarm.scale() * (own ? OWN_SIZE : 1.0F);
		// (copied: the camera's own vectors may turn before this is drawn)
		float lx = left.x() * half, ly = left.y() * half, lz = left.z() * half;
		float ux = up.x() * half, uy = up.y() * half, uz = up.z() * half;
		for (int t = 0; t < TEXTURES.length; t++) {
			int first = t;
			collector.submitCustomGeometry(poseStack, RenderTypes.beaconBeam(TEXTURES[t], true), (pose, buffer) -> {
				for (int i = first; i < count; i += TEXTURES.length) {
					int alpha = Math.round(ALPHA * at[i * 4 + 3]);
					if (alpha > 3) {
						float s = swarm.glyphs[i].size;
						card(buffer, pose, at[i * 4], at[i * 4 + 1], at[i * 4 + 2], lx * s, ly * s, lz * s, ux * s, uy * s, uz * s, ARGB.color(alpha, COLOR));
					}
				}
			});
		}
	}

	/** How much of a glyph at {@code p} (from the eye) the Chrono himself sees: nothing round the crosshair, all of it out at the edges. */
	static float edge(Vec3 p, Vector3fc forward) {
		double length = p.length();
		if (length < 0.05) {
			return 0.0F;
		}
		double cos = (p.x * forward.x() + p.y * forward.y() + p.z * forward.z()) / length;
		float degrees = (float)Math.toDegrees(Math.acos(Mth.clamp(cos, -1.0, 1.0)));
		return Mth.clamp((degrees - OWN_CLEAR) / (OWN_FULL - OWN_CLEAR), 0.0F, 1.0F);
	}

	/** One glyph, a square facing the eye. */
	private static void card(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float lx, float ly, float lz, float ux, float uy,
		float uz, int color) {
		vertex(buffer, pose, x + lx + ux, y + ly + uy, z + lz + uz, 0.0F, 0.0F, color);
		vertex(buffer, pose, x + lx - ux, y + ly - uy, z + lz - uz, 0.0F, 1.0F, color);
		vertex(buffer, pose, x - lx - ux, y - ly - uy, z - lz - uz, 1.0F, 1.0F, color);
		vertex(buffer, pose, x - lx + ux, y - ly + uy, z - lz + uz, 1.0F, 0.0F, color);
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v, int color) {
		buffer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
			.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	/** One glyph: its own circle and pace, where it is, and (once time runs on) where it's flying. */
	static final class Glyph {
		final double radius, height, turn, pull;
		final float size;
		double angle;
		final double bob;
		/** Its place on its circle, from his feet; now and a tick ago. */
		Vec3 place = Vec3.ZERO, placeO = Vec3.ZERO;
		/** Where it is; now and a tick ago. */
		Vec3 pos = Vec3.ZERO, posO = Vec3.ZERO;
		Vec3 burst = Vec3.ZERO;

		Glyph(RandomSource random) {
			this.radius = Mth.lerp(random.nextDouble(), RADIUS_MIN, RADIUS_MAX);
			this.height = Mth.lerp(random.nextDouble(), LOW, HIGH);
			this.turn = Mth.lerp(random.nextDouble(), TURN_MIN, TURN_MAX) * (random.nextInt(REVERSED) == 0 ? -1.0 : 1.0);
			this.pull = Mth.lerp(random.nextDouble(), PULL_MIN, PULL_MAX);
			this.size = 0.8F + random.nextFloat() * 0.4F;
			this.angle = random.nextDouble() * Mth.TWO_PI;
			this.bob = random.nextDouble() * Mth.TWO_PI;
		}

		Vec3 circle(double bodyHeight, int age) {
			double scale = bodyHeight / 1.8;
			return new Vec3(Math.cos(this.angle) * this.radius * scale, this.height * bodyHeight + Math.sin(age * 0.07 + this.bob) * BOB * scale,
				Math.sin(this.angle) * this.radius * scale);
		}
	}

	/** One Chrono's glyphs. */
	static final class Swarm {
		final Glyph[] glyphs;
		private final RandomSource random;
		Vec3 feet, feetO;
		double height = 1.8;
		/** How far he moved this tick (blocks), smoothed: the shimmer rises with it. */
		double speed;
		/** Whether he still holds the clock; once he doesn't, how long ago he let go. */
		boolean live = true;
		int age, ended;
		@Nullable ChronoShimmer shimmer;

		Swarm(Vec3 feet, int count, RandomSource random) {
			this.feet = this.feetO = feet;
			this.random = random;
			this.glyphs = new Glyph[count];
			for (int i = 0; i < count; i++) {
				Glyph glyph = this.glyphs[i] = new Glyph(random);
				glyph.place = glyph.placeO = glyph.circle(this.height, 0);
				glyph.pos = glyph.posO = feet.add(glyph.place);
			}
		}

		float scale() {
			return (float)(this.height / 1.8);
		}

		/** The middle of his body, where the shimmer comes from. */
		Vec3 middle() {
			return this.feet.add(0.0, this.height * 0.55, 0.0);
		}

		boolean done() {
			return this.ended >= BURST;
		}

		float fade(float partial) {
			return this.live ? Mth.clamp((this.age + partial) / FADE_IN, 0.0F, 1.0F) : Mth.clamp(1.0F - (this.ended + partial) / BURST, 0.0F, 1.0F);
		}

		/** Where glyph {@code i} is this frame; in his own eyes ({@code own}) it hardly trails, so some stay in view as he walks on. */
		Vec3 at(int i, float partial, boolean own) {
			Glyph glyph = this.glyphs[i];
			Vec3 pos = glyph.posO.lerp(glyph.pos, partial);
			if (!own || !this.live) {
				return pos;
			}
			Vec3 place = this.feetO.lerp(this.feet, partial).add(glyph.placeO.lerp(glyph.place, partial));
			return place.lerp(pos, OWN_TRAIL);
		}

		/** A tick: he is at {@code now}, this tall, and holds the clock or has let it go. */
		void step(Vec3 now, double bodyHeight, boolean holding) {
			this.age++;
			Vec3 moved = now.subtract(this.feet);
			this.feetO = this.feet;
			this.feet = now;
			this.height = bodyHeight;
			boolean blink = moved.lengthSqr() > BLINK * BLINK;
			this.speed += ((blink ? 0.0 : moved.length()) - this.speed) * 0.35;
			if (this.live && !holding) {
				this.live = false;
				Vec3 middle = this.middle();
				for (Glyph glyph : this.glyphs) {
					Vec3 out = glyph.pos.subtract(middle);
					out = out.lengthSqr() > 1.0E-4 ? out.normalize() : new Vec3(0.0, 1.0, 0.0);
					glyph.burst = out.scale(Mth.lerp(this.random.nextDouble(), BURST_MIN, BURST_MAX) * this.scale());
				}
			}
			if (!this.live) {
				this.ended++;
				for (Glyph glyph : this.glyphs) {
					glyph.posO = glyph.pos;
					glyph.pos = glyph.pos.add(glyph.burst);
					glyph.burst = glyph.burst.scale(BURST_KEEP);
				}
				return;
			}
			if (blink) {
				this.feetO = now;
			}
			double leash = LEASH * this.scale();
			for (Glyph glyph : this.glyphs) {
				glyph.angle += glyph.turn;
				glyph.placeO = glyph.place;
				glyph.place = glyph.circle(bodyHeight, this.age);
				if (blink) {
					glyph.pos = glyph.pos.add(moved);
				}
				glyph.posO = glyph.pos;
				Vec3 to = now.add(glyph.place);
				Vec3 pos = glyph.pos.lerp(to, glyph.pull);
				Vec3 behind = pos.subtract(to);
				if (behind.lengthSqr() > leash * leash) {
					pos = to.add(behind.normalize().scale(leash));
				}
				glyph.pos = pos;
			}
		}
	}
}
