package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.FlashSettings;
import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.incursion.Impact;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Worlds coming apart, and together (Andy, of videos of worlds colliding: "after the impact both, (or up to three planets) expand
 * then implode then reconvene into pangeaea"). Each world is a ball of blocks cut from its own picture.
 * <ul>
 * <li><b>They meet.</b> A white light, a pale ring going out past you, cracks of fire, and the blocks fly apart, those by the
 * blow first, and hang there drifting.</li>
 * <li><b>They fall in</b> on each other and melt into one ball of molten rock, whose crust breaks and folds in under a cloud of what's still
 * falling (Andy's Pangaea picks, 2026-12-31: "melts, folds in, rains back"; no new moon, no rings).</li>
 * <li><b>It cools</b>, block by block, into the one world that's left, whose own land each then wears.</li>
 * </ul>
 * The same is seen from the ground, with the one that fell coming apart over your head, and when one is broken before it lands.
 * Drawn on the sky's dome as everything out there is, each block as big as it would look, so it costs a few thousand faces for
 * some seconds and nothing otherwise; a third of the blocks in low-end mode.
 */
final class WorldsBurst {
	// ---- tuning ----
	private static final int BLOCKS = 420, BLOCKS_LOW = 140;
	/** How wide a block of the outside is, of its world's radius, and how much of the blocks are inside it. */
	private static final double WIDE = 0.23, INSIDE = 0.35;
	/** The joining: how long the worlds take to touch, to fall in, to churn, and to cool (ticks). The last three fit in what the server waits ({@code PangaeaSwitch}). */
	static final int TOUCH = 45, FALL_IN = 60, CHURN = 75, COOL = 75;
	/** Molten: how far its bands slide past each other (radians, all of it), how much it heaves (of the radius), and how much of the outside hangs over it as a cloud, how far out. */
	private static final double FOLDS = 2.6, HEAVES = 0.05, CLOUD = 0.2, CLOUD_FAR = 0.65;
	private static final int CRUST = 0x2B1510, LAVA = 0xFF8A26;
	/** The molten rock's own look: plain, on the sky's sheet. */
	private static final World MOLTEN = new World(Vec3.ZERO, 1.0, HighSkyClient.ATLAS, HighSkyClient.WHITE_U, HighSkyClient.WHITE_V, 0.0F, 0.0F, false);
	/** How far a block flies (of its world's radius: least, and up to this much more), how quickly, and how fast it goes on drifting (a tick). */
	private static final double FLIES = 0.35, FLIES_MORE = 1.75, SPEED = 0.03, DRIFTS = 0.0009;
	/** The light: how long it takes to come, stays and goes (ticks). The ring: how long it runs, how far (of the radius) and how wide. */
	private static final float LIT = 2.0F, STAYS = 7.0F, FADES = 30.0F, RING = 70.0F;
	private static final double RING_FAR = 6.0, RING_WIDE = 0.35;
	private static final int FIRE = 0xFF7A1E, PALE = 0xBFE4FF, HOT = 0xFFF0C8;

	/** One world: where, how big, whose picture (its middle and how far it reaches), and whether that's laid on from above, as home's map is. */
	record World(Vec3 centre, double radius, Identifier picture, float midU, float midV, float spreadU, float spreadV, boolean map) {
		float[] uv(Vec3 n) {
			if (this.map) {
				return n.y < 0.0 ? new float[] {HomeMapClient.DEEP_U, HomeMapClient.DEEP_V} : HomeMapClient.uv(n);
			}
			return new float[] {this.midU + (float) n.x * this.spreadU, this.midV - (float) n.y * this.spreadV};
		}
	}

	/** The lands' joining as last told, and how long each part of it has gone on (ticks, drawn between them); null for none. */
	private static Impact.@Nullable Meet meet;
	private static float bursts, joins = -1.0F;
	/** How big home was as they came apart: it's another size once they've joined. */
	private static double was = SpaceFlight.HOME_RADIUS;
	/** The light over everything: how long since it came (ticks), and how strong. */
	private static float flash = 1000.0F, bright;
	private static long last;

	private WorldsBurst() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Impact.Meet.TYPE, (payload, ctx) -> {
			if (payload.stage() == Impact.DONE) {
				meet = null;
			} else if (payload.stage() == Impact.JOINS && meet != null) {
				joins = 0.0F;
			} else {
				if (meet == null) {
					was = SpaceFlight.homeRadius();
				}
				meet = payload;
				bursts = 0.0F;
				joins = payload.stage() == Impact.JOINS ? 0.0F : -1.0F;
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			meet = null;
			flash = 1000.0F;
		});
		HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR, JaymosPowers.id("worlds_burst"), (graphics, delta) -> {
			float share = FlashSettings.flash(light());
			if (share > 0.01F) {
				graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), Math.round(share * 255.0F) << 24 | 0xFFFBF0);
			}
		});
	}

	private static float light() {
		float t = flash;
		return bright * (t < LIT ? t / LIT : t < LIT + STAYS ? 1.0F : Math.max(0.0F, 1.0F - (t - LIT - STAYS) / FADES));
	}

	/** Everything goes white. */
	static void flash(float strength) {
		flash = 0.0F;
		bright = strength;
	}

	/** Every client tick. */
	static void tick() {
		flash += 1.0F;
		if (meet == null) {
			return;
		}
		if (joins >= 0.0F) {
			joins += 1.0F;
			if (joins == FALL_IN) {
				flash(0.4F);
			}
		} else if (++bursts == TOUCH) {
			flash(1.0F);
		}
	}

	/** Whether home's own ball is away just now, in pieces. */
	static boolean apart() {
		return meet != null && (joins >= 0.0F ? joins < FALL_IN + CHURN + COOL : bursts >= TOUCH);
	}

	// ---------------------------------------------------------------- the worlds

	static World home(Vec3 centre, double radius) {
		if (HomeMapClient.ready()) {
			return new World(centre, radius, HomeMapClient.sheet(), 0.5F, 0.5F, 0.5F, 0.5F, true);
		}
		return cell(centre, radius, HighSkyClient.HOME_CELL);
	}

	/** One with its picture on the sky's own sheet. */
	static World cell(Vec3 centre, double radius, int[] cell) {
		float across = 0.125F * HighSkyClient.BALL_RIM;
		return new World(centre, radius, HighSkyClient.ATLAS, (cell[0] + 0.5F) * 0.25F, (cell[1] + 0.5F) * 0.25F, across, across, false);
	}

	/** Which picture the world {@code index} has; its own, though it's lost. */
	static @Nullable World world(int index, Vec3 centre, double radius) {
		if (index == SpaceFlight.HOME) {
			return home(centre, radius);
		}
		if (index >= 0 && index < HighSkyClient.FAR_CELLS.length) {
			return cell(centre, radius, HighSkyClient.FAR_CELLS[index]);
		}
		for (int i = 0; i < HighSkyClient.POD_WORLDS.length; i++) {
			if (HighSkyClient.POD_WORLDS[i] == index) {
				return cell(centre, radius, HighSkyClient.POD_CELLS[i]);
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- the lands' joining, in deep space

	/** All of it, on the sky at {@code shell}. */
	static void joining(LevelRenderContext context, PoseStack poseStack, Vec3 camera, float shell, float partial) {
		Impact.Meet now = meet;
		if (now == null) {
			return;
		}
		Vec3 middle = SpaceFlight.homeCentre();
		double radius = was;
		// (they come in from either side as you see it, so none hides another)
		Vec3 view = new Vec3(0.55, 0.62, 0.56).normalize(), side = view.cross(new Vec3(0.0, 1.0, 0.0)).normalize(), up = side.cross(view).normalize();
		float age = bursts + (joins >= 0.0F ? 0.0F : partial);
		double apart = 2.0 + 1.6 * Math.pow(Math.max(0.0, 1.0 - age / TOUCH), 1.6);
		List<World> worlds = new ArrayList<>();
		worlds.add(home(middle, radius));
		if (!now.back()) {
			worlds.add(FallingWorldClient.picture(Incursion.Kind.values()[Mth.clamp(now.kind(), 0, Incursion.Kind.values().length - 1)], middle.add(side.scale(radius * apart)), radius));
			World third = now.third() == Incursion.NONE ? null : world(now.third(), middle.add(side.scale(-radius * apart * 0.8)).add(up.scale(radius * apart * 0.6)), radius);
			if (third != null) {
				worlds.add(third);
			}
		}
		if (joins < 0.0F && age < TOUCH) {
			// (home itself is still drawn as it always is)
			for (World world : worlds.subList(1, worlds.size())) {
				context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(world.picture()), (pose, buffer) ->
					HighSkyClient.ball(buffer, pose, world.centre(), world.radius(), world.midU(), world.midV(), world.spreadU(), world.spreadV(), camera, shell - 0.5F, 255, true, 0.0));
			}
			return;
		}
		if (joins < 0.0F) {
			for (World world : worlds) {
				apart(context, poseStack, world, world == worlds.getFirst() && worlds.size() > 1 ? side : middle.subtract(world.centre()), age - TOUCH, camera, shell);
			}
			ring(context, poseStack, middle, radius, view, age - TOUCH, camera, shell);
			return;
		}
		float join = joins + partial;
		if (join >= FALL_IN + CHURN + COOL) {
			return;
		}
		int from = 0, all = worlds.size() * blocks();
		World one = home(middle, SpaceFlight.homeRadius());
		double melted = Mth.clamp(join / FALL_IN, 0.0F, 1.0F), cooled = Mth.clamp((join - FALL_IN - CHURN) / COOL, 0.0F, 1.0F);
		double size = Mth.lerp(ease(melted), radius, one.radius());
		for (World world : worlds) {
			together(context, poseStack, world, world == worlds.getFirst() && worlds.size() > 1 ? side : middle.subtract(world.centre()), join, from, all, one, size, camera, shell);
			from += blocks();
		}
		// (its own light, behind and round it, for as long as it's molten)
		float burn = (float) (ease(melted) * (1.0 - ease(cooled)));
		glow(context, poseStack, middle, size * 1.7, FIRE, Math.round(120 * burn), camera, shell);
		glow(context, poseStack, middle, size * 0.7, HOT, Math.round(60 * burn), camera, shell * 0.79F);
	}

	private static double ease(double t) {
		return t * t * (3.0 - 2.0 * t);
	}

	private static int blocks() {
		return LowEndMode.on() ? BLOCKS_LOW : BLOCKS;
	}

	// ---------------------------------------------------------------- one world's blocks

	/** One block: which way it lies from the middle, how far (of the radius), how wide, and its own number (0-1). */
	private record Bit(Vec3 way, double far, double wide, double own) {
		static Bit of(int i, int all) {
			int inner = (int) (all * INSIDE);
			boolean in = i < inner;
			int n = in ? inner : all - inner, k = in ? i : i - inner;
			double y = 1.0 - 2.0 * (k + 0.5) / n, round = k * 2.399963, flat = Math.sqrt(1.0 - y * y), own = (i * 0.618034) % 1.0;
			// (as few as there are, they still close up into a ball)
			double wide = WIDE * Math.sqrt(BLOCKS / (double) all);
			return new Bit(new Vec3(Math.cos(round) * flat, y, Math.sin(round) * flat), in ? 0.3 + 0.35 * own : 0.9, wide * (0.85 + 0.4 * ((i * 0.7548777) % 1.0)), own);
		}
	}

	/** Where a block of {@code world} is {@code age} ticks after the blow, which came from {@code blow}'s way. */
	private static Vec3 flown(World world, Bit bit, Vec3 blow, double age) {
		// the side that's hit goes first
		double late = (1.0 - bit.way().dot(blow)) * 9.0, t = Math.max(0.0, age - late);
		double out = (FLIES + FLIES_MORE * bit.own() * bit.own()) * (1.0 - Math.exp(-SPEED * t * (1.0 + bit.own()))) + DRIFTS * t;
		return world.centre().add(bit.way().scale(world.radius() * (bit.far() + out))).add(blow.scale(-world.radius() * out * 0.25));
	}

	/** {@code world} flying apart, on the sky at {@code shell}. */
	static void apart(LevelRenderContext context, PoseStack poseStack, World world, Vec3 toward, float age, Vec3 camera, float shell) {
		Vec3 blow = toward.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 1.0, 0.0) : toward.normalize();
		int all = blocks();
		float hot = Mth.clamp(1.0F - age / 90.0F, 0.0F, 1.0F);
		context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(world.picture()), (pose, buffer) -> {
			for (int i = 0; i < all; i++) {
				Bit bit = Bit.of(i, all);
				cube(buffer, pose, flown(world, bit, blow, age), bit, world.radius() * bit.wide(), age * (0.01 + 0.03 * bit.own()), world, hot * (bit.far() < 0.8 ? 1.0F : 0.55F), 0, camera, shell, world.radius());
			}
		});
		glow(context, poseStack, world.centre(), world.radius() * (0.7 + age * 0.004), FIRE, Math.round(170 * Math.max(0.25F, hot)), camera, shell * 1.0F);
	}

	/**
	 * Its blocks fall in on {@code one}, {@code size} big by now, melting as they come; there they slide round in bands, sink and rise with a share of them
	 * still flying over it, which come down again; and each cools into its place on {@code one}.
	 */
	private static void together(LevelRenderContext context, PoseStack poseStack, World world, Vec3 toward, float join, int from, int all, World one, double size, Vec3 camera, float shell) {
		Vec3 blow = toward.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 1.0, 0.0) : toward.normalize();
		double in = Mth.clamp(join / FALL_IN, 0.0F, 1.0F), fall = in * in * in;
		// (all its sliding is spent by the time the first of it is hard)
		double slides = 1.0 - ease(Mth.clamp(join / (FALL_IN + CHURN + COOL * 0.25), 0.0, 1.0));
		double rains = Mth.clamp((join - FALL_IN * 0.7) / (CHURN + COOL * 0.3 + FALL_IN * 0.3), 0.0, 1.0);
		int mine = blocks();
		List<Drawn> rock = new ArrayList<>(), own = new ArrayList<>(), land = new ArrayList<>();
		for (int i = 0; i < mine; i++) {
			Bit bit = Bit.of(i, mine), slot = Bit.of(from + i, all);
			boolean outside = slot.far() > 0.8;
			Vec3 way = turned(slot.way(), new Vec3(0.0, 1.0, 0.0), FOLDS * slides * Math.sin(slot.way().y * 7.0 + 0.8));
			double far = slot.far() + (slides > 0.0 ? HEAVES * Math.min(1.0, slides * 4.0) * Math.sin(join * 0.11 + slot.own() * 40.0) : 0.0);
			if (outside && slot.own() > 1.0 - CLOUD) {
				// up in a slow arc and down again
				far += CLOUD_FAR * (0.4 + 0.6 * bit.own()) * Math.sin(Math.PI * rains);
			}
			Vec3 at = one.centre().add(way.scale(size * far));
			if (in < 1.0) {
				at = flown(world, bit, blow, Math.max(0.0F, bursts - TOUCH) + join).lerp(at, fall);
			}
			double wide = Mth.lerp(fall, world.radius() * bit.wide(), size * slot.wide()), tumbles = (bursts + join) * (0.01 + 0.03 * bit.own());
			double melts = 0.45 + 0.5 * bit.own(), sets = FALL_IN + CHURN + COOL * (0.15 + 0.6 * slot.own());
			if (in < melts) {
				own.add(new Drawn(at, bit, wide, tumbles, (float) (in / melts), 0));
			} else if (join < sets) {
				// (dark crust, broken through to what's bright under it; darker as it sets)
				double open = outside ? 0.5 + 0.5 * Math.sin(slot.own() * 60.0 + way.y * 5.0 + join * 0.06) : 1.0, set = Mth.clamp((sets - join) / 40.0, 0.0, 1.0);
				rock.add(new Drawn(at, new Bit(way, slot.far(), slot.wide(), slot.own()), wide, tumbles * slides, (float) (open * set), HighSkyClient.mix(CRUST, LAVA, (float) (open * open * set))));
			} else {
				land.add(new Drawn(at, slot, wide, 0.0, (float) (0.5 * Mth.clamp(1.0 - (join - sets) / 15.0, 0.0, 1.0)), 0));
			}
		}
		draw(context, poseStack, world, own, camera, shell, one.radius());
		draw(context, poseStack, MOLTEN, rock, camera, shell, one.radius());
		draw(context, poseStack, one, land, camera, shell, one.radius());
	}

	/** A block as it is this frame; {@code rgb}: the colour of it molten, 0 for its picture's own. */
	private record Drawn(Vec3 at, Bit bit, double wide, double turn, float hot, int rgb) {
	}

	private static void draw(LevelRenderContext context, PoseStack poseStack, World wears, List<Drawn> blocks, Vec3 camera, float shell, double radius) {
		if (!blocks.isEmpty()) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(wears.picture()), (pose, buffer) -> {
				for (Drawn b : blocks) {
					cube(buffer, pose, b.at(), b.bit(), b.wide(), b.turn(), wears, b.hot(), b.rgb(), camera, shell, radius);
				}
			});
		}
	}

	/** One block, {@code wide} across, its faces cut from {@code world}'s picture where it came from; {@code hot}: how far it glows (0-1); {@code rgb}: molten, this colour (0: not). */
	private static void cube(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, Bit bit, double wide, double turn, World world, float hot, int rgb, Vec3 camera, float shell, double radius) {
		Vec3 to = at.subtract(camera);
		double far = to.length();
		if (far < wide) {
			return;
		}
		// on the sky's dome, the farther ones a little farther, each as big as it looks
		double scale = shell * (0.8 + 0.2 * Math.min(1.0, far / (radius * 8.0))) / far, h = wide * 0.5;
		// (square to its own way out, then tumbling about a line of its own)
		Vec3 z = bit.way(), x = (Math.abs(z.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0)).cross(z).normalize(), y = z.cross(x);
		if (turn > 0.0) {
			Vec3 line = new Vec3(bit.own() - 0.5, (bit.own() * 7.0) % 1.0 - 0.5, (bit.own() * 13.0) % 1.0 - 0.5).normalize();
			x = turned(x, line, turn);
			y = turned(y, line, turn);
			z = turned(z, line, turn);
		}
		Vec3 sun = HighSkyClient.sunFrom(at);
		Vec3[] axes = {x, y, z};
		float[] mid = world.uv(bit.way());
		float du = (float) (bit.wide() * 0.5) * world.spreadU(), dv = (float) (bit.wide() * 0.5) * world.spreadV();
		if (world.map() && bit.way().y < 0.0) {
			du = dv = 0.0F;
		}
		for (int f = 0; f < 6; f++) {
			Vec3 n = axes[f / 2].scale(f % 2 == 0 ? 1.0 : -1.0);
			if (n.dot(to) + h >= 0.0) {
				// (it faces away)
				continue;
			}
			Vec3 a = axes[(f / 2 + 1) % 3].scale(h), b = axes[(f / 2 + 2) % 3].scale(f % 2 == 0 ? h : -h);
			float lit = (float) Mth.clamp(0.42 + 0.58 * n.dot(sun), 0.22, 1.0);
			// (what's molten is its own light)
			int grey = Math.round(255.0F * lit), colour = 0xFF000000 | (rgb == 0 ? HighSkyClient.mix(grey << 16 | grey << 8 | grey, FIRE, hot * 0.75F) : HighSkyClient.mix(0, rgb, Mth.lerp(hot, lit, 1.0F)));
			Vec3 face = to.add(n.scale(h));
			corner(buffer, pose, face.subtract(a).subtract(b), scale, colour, mid[0] - du, mid[1] + dv);
			corner(buffer, pose, face.add(a).subtract(b), scale, colour, mid[0] + du, mid[1] + dv);
			corner(buffer, pose, face.add(a).add(b), scale, colour, mid[0] + du, mid[1] - dv);
			corner(buffer, pose, face.subtract(a).add(b), scale, colour, mid[0] - du, mid[1] - dv);
		}
	}

	private static Vec3 turned(Vec3 v, Vec3 line, double turn) {
		double c = Math.cos(turn), s = Math.sin(turn);
		return v.scale(c).add(line.cross(v).scale(s)).add(line.scale(line.dot(v) * (1.0 - c)));
	}

	private static void corner(VertexConsumer buffer, PoseStack.Pose pose, Vec3 at, double scale, int colour, float u, float v) {
		buffer.addVertex(pose, (float) (at.x * scale), (float) (at.y * scale), (float) (at.z * scale)).setColor(colour).setUv(Mth.clamp(u, 0.001F, 0.999F), Mth.clamp(v, 0.001F, 0.999F))
			.setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	// ---------------------------------------------------------------- the ring and the glow

	/** The blow's ring, going out round {@code middle} square to {@code axis}. */
	static void ring(LevelRenderContext context, PoseStack poseStack, Vec3 middle, double radius, Vec3 axis, float age, Vec3 camera, float shell) {
		if (age < 0.0F || age > RING) {
			return;
		}
		float gone = age / RING;
		double out = radius * (0.6 + RING_FAR * (1.0 - Math.pow(1.0 - gone, 2.0)));
		int alpha = Math.round(200.0F * (1.0F - gone));
		// (leaning, so it's seen as a ring and not a circle)
		Vec3 lean = axis.normalize().add(0.0, 0.9, 0.0).normalize();
		Vec3 x = lean.cross(new Vec3(0.3, 0.2, 1.0)).normalize(), y = lean.cross(x).normalize();
		context.submitNodeCollector().order(2).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(HighSkyClient.ATLAS), (pose, buffer) -> {
			int pieces = 64;
			for (int i = 0; i < pieces; i++) {
				Vec3 a = round(x, y, i, pieces), b = round(x, y, i + 1, pieces);
				band(buffer, pose, middle, a, b, out * (1.0 - RING_WIDE), out, 0, alpha, camera, shell);
				band(buffer, pose, middle, a, b, out, out * 1.05, alpha, 0, camera, shell);
			}
		});
	}

	private static Vec3 round(Vec3 x, Vec3 y, int i, int pieces) {
		double a = Math.PI * 2.0 * i / pieces;
		return x.scale(Math.cos(a)).add(y.scale(Math.sin(a)));
	}

	private static void band(VertexConsumer buffer, PoseStack.Pose pose, Vec3 middle, Vec3 a, Vec3 b, double in, double out, int alphaIn, int alphaOut, Vec3 camera, float shell) {
		Vec3[] at = {middle.add(a.scale(in)).subtract(camera), middle.add(b.scale(in)).subtract(camera), middle.add(b.scale(out)).subtract(camera), middle.add(a.scale(out)).subtract(camera)};
		soft(buffer, pose, at, new int[] {alphaIn << 24 | PALE, alphaIn << 24 | PALE, alphaOut << 24 | PALE, alphaOut << 24 | PALE}, shell * 0.78F);
	}

	/** A round soft light at {@code middle}. */
	private static void glow(LevelRenderContext context, PoseStack poseStack, Vec3 middle, double radius, int rgb, int alpha, Vec3 camera, float shell) {
		Vec3 to = middle.subtract(camera);
		if (alpha <= 2 || to.length() < 1.0) {
			return;
		}
		Vec3 n = to.normalize(), x = n.cross(Math.abs(n.y) > 0.95 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 1.0, 0.0)).normalize(), y = x.cross(n);
		context.submitNodeCollector().order(1).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(HighSkyClient.ATLAS), (pose, buffer) -> {
			int pieces = 24, middleColour = alpha << 24 | rgb, half = alpha * 2 / 5 << 24 | rgb, edge = rgb;
			for (int i = 0; i < pieces; i++) {
				Vec3 a = round(x, y, i, pieces), b = round(x, y, i + 1, pieces);
				soft(buffer, pose, new Vec3[] {to, to, to.add(b.scale(radius * 0.5)), to.add(a.scale(radius * 0.5))}, new int[] {middleColour, middleColour, half, half}, shell);
				soft(buffer, pose, new Vec3[] {to.add(a.scale(radius * 0.5)), to.add(b.scale(radius * 0.5)), to.add(b.scale(radius)), to.add(a.scale(radius))}, new int[] {half, half, edge, edge}, shell);
			}
		});
	}

	/** Four corners laid on the dome, turned to face the camera. */
	static void soft(VertexConsumer buffer, PoseStack.Pose pose, Vec3[] at, int[] colour, double shell) {
		Vec3 n = at[1].subtract(at[0]).lengthSqr() < 1.0E-9 ? at[2].subtract(at[0]).cross(at[3].subtract(at[0])) : at[1].subtract(at[0]).cross(at[2].subtract(at[0]));
		boolean front = n.dot(at[0]) < 0.0;
		for (int i = 0; i < 4; i++) {
			int k = front ? i : 3 - i;
			corner(buffer, pose, at[k], shell / Math.max(1.0, at[k].length()), colour[k], HighSkyClient.WHITE_U, HighSkyClient.WHITE_V);
		}
	}
}
