package com.jaymospowers.client.power.zfighter.pod;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.outer.OuterShips;
import com.jaymospowers.power.zfighter.outer.OuterShips.Ship;
import com.jaymospowers.power.zfighter.outer.OuterShips.Where;
import com.jaymospowers.power.zfighter.outer.OuterTrouble;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The {@link OuterShips} as they're seen, by anybody out in deep space, in a ship of their own or none: built of the block skins that
 * {@code tools/gen_outer_ships.py} gives each, their engines burning while they're under way and their lamps lit always.
 */
@Environment(EnvType.CLIENT)
public final class TraderShips {
	// ---- tuning ----
	/** Seen from this far off (blocks), and from further than this share of the way to the sky laid nearer and smaller, so they're always inside it. */
	private static final double SEEN = 1800.0, LAID = 0.6;
	/** One skin of a block is laid over this many blocks of a ship. */
	private static final float TILE = 2.0F;
	/** How soon a ship drawn catches up with where it is (share of the way a tick): so that it slows for you, rather than stops dead. */
	private static final double EASE = 0.08;

	/** One box: its skin, a corner, its size. */
	private record Box(Identifier skin, float x, float y, float z, float w, float h, float d) {
	}

	private record Lamp(float x, float y, float z, float size, int rgb) {
	}

	/** One ship's shape: its boxes by skin, its lamps, and its engines' mouths (and how big their fires are). */
	private record Shape(Map<Identifier, List<Box>> boxes, List<Lamp> lamps, List<float[]> engines) {
	}

	/** Where one is drawn, a tick ago and now; which way it points (radians), as well; and how hard its engines burn. */
	private static final class Drawn {
		Vec3 was, is;
		double turnWas, turn;
		float burnWas, burn;
		boolean there;
	}

	private static Map<String, Shape> shapes = Map.of();
	private static final Drawn[] DRAWN = new Drawn[OuterShips.ALL.size()];

	private TraderShips() {
	}

	public static void init() {
		shapes = read();
		ClientPlayNetworking.registerGlobalReceiver(OuterShips.Late.TYPE, (payload, ctx) -> OuterShips.seen(payload));
		ClientPlayNetworking.registerGlobalReceiver(OuterTrouble.Sync.TYPE, (payload, ctx) -> OuterTrouble.set(payload.all()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
			OuterShips.SEEN.clear();
			OuterTrouble.set(List.of());
			java.util.Arrays.fill(DRAWN, null);
		}));
		ClientTickEvents.END_CLIENT_TICK.register(TraderShips::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(TraderShips::render);
	}

	private static Map<String, Shape> read() {
		try (InputStream in = TraderShips.class.getResourceAsStream("/assets/jaymospowers/outer_ships/shapes.json")) {
			Map<String, Shape> out = new HashMap<>();
			for (Map.Entry<String, JsonElement> one : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet()) {
				JsonObject shape = one.getValue().getAsJsonObject();
				Map<Identifier, List<Box>> boxes = new HashMap<>();
				for (JsonElement e : shape.getAsJsonArray("boxes")) {
					JsonArray b = e.getAsJsonArray();
					Identifier skin = Identifier.withDefaultNamespace("textures/block/" + b.get(0).getAsString() + ".png");
					boxes.computeIfAbsent(skin, k -> new ArrayList<>()).add(new Box(skin, b.get(1).getAsFloat(), b.get(2).getAsFloat(), b.get(3).getAsFloat(), b.get(4).getAsFloat(), b.get(5).getAsFloat(), b.get(6).getAsFloat()));
				}
				List<Lamp> lamps = new ArrayList<>();
				for (JsonElement e : shape.getAsJsonArray("lamps")) {
					JsonArray l = e.getAsJsonArray();
					lamps.add(new Lamp(l.get(0).getAsFloat(), l.get(1).getAsFloat(), l.get(2).getAsFloat(), l.get(3).getAsFloat(), l.get(4).getAsInt()));
				}
				List<float[]> engines = new ArrayList<>();
				for (JsonElement e : shape.getAsJsonArray("engines")) {
					JsonArray m = e.getAsJsonArray();
					engines.add(new float[] {m.get(0).getAsFloat(), m.get(1).getAsFloat(), m.get(2).getAsFloat(), m.get(3).getAsFloat()});
				}
				out.put(one.getKey(), new Shape(boxes, lamps, engines));
			}
			return out;
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	private static boolean out(Minecraft minecraft) {
		return minecraft.level != null && minecraft.level.dimension() == SpaceFlight.DEEP_SPACE;
	}

	private static void tick(Minecraft minecraft) {
		if (!out(minecraft) || minecraft.player == null) {
			return;
		}
		Vec3 eye = minecraft.player.position();
		long now = minecraft.level.getGameTime();
		for (Ship ship : OuterShips.ALL) {
			Where where = OuterShips.SEEN.at(ship, now);
			Drawn d = DRAWN[ship.number()];
			if (!where.there() || where.at().distanceTo(eye) > SEEN * 1.3) {
				DRAWN[ship.number()] = null;
				continue;
			}
			double turn = Math.atan2(where.way().x, where.way().z);
			if (d == null || d.is.distanceTo(where.at()) > 200.0) {
				d = DRAWN[ship.number()] = new Drawn();
				d.is = where.at();
				d.turn = turn;
			}
			d.was = d.is;
			d.turnWas = d.turn;
			d.burnWas = d.burn;
			Vec3 gap = where.at().subtract(d.is);
			d.is = gap.length() < 0.02 ? where.at() : d.is.add(gap.scale(EASE));
			d.turn += Math.IEEEremainder(turn - d.turn, Math.PI * 2.0) * EASE;
			d.burn += ((float) Math.min(1.4, d.is.distanceTo(d.was)) - d.burn) * 0.1F;
			d.there = true;
		}
	}

	/** Where {@code ship} is drawn now, or null with nothing drawn of it: for the marks on the glass. */
	public static @Nullable Vec3 at(Ship ship, float partial) {
		Drawn d = DRAWN[ship.number()];
		return d == null || !d.there ? null : d.was.lerp(d.is, partial);
	}

	/** Tells {@code each} of every ship drawn, and where. */
	public static void each(float partial, BiConsumer<Ship, Vec3> each) {
		for (Ship ship : OuterShips.ALL) {
			Vec3 at = at(ship, partial);
			if (at != null) {
				each.accept(ship, at);
			}
		}
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!out(minecraft)) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float time = minecraft.level.getGameTime() + partial;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		double most = minecraft.options.getEffectiveRenderDistance() * 16.0 * LAID;
		each(partial, (ship, at) -> {
			Shape shape = shapes.get(ship.key());
			Vec3 rel = at.subtract(camera);
			double far = rel.length();
			if (shape == null || far > SEEN) {
				return;
			}
			float scale = (float) Math.min(1.0, most / Math.max(1.0, far));
			draw(context.submitNodeCollector(), context.poseStack(), shape, rel.scale(scale), scale, DRAWN[ship.number()], partial, time + ship.number() * 13.0F);
		});
		for (OuterTrouble one : OuterTrouble.all()) {
			trouble(context.submitNodeCollector(), context.poseStack(), one, one.at().subtract(camera), most, time);
		}
	}

	/** How far off the light over some trouble is seen (blocks), and how small it may look (a share of how far off it's laid). */
	private static final double CALLS = 5000.0, LEAST = 0.006;

	/** Some {@link OuterTrouble}: a ship lying dead or in pieces, and the light over it that calls whoever's near, whatever they have to see by. */
	private static void trouble(SubmitNodeCollector collector, PoseStack poseStack, OuterTrouble one, Vec3 rel, double most, float time) {
		double far = rel.length();
		if (far > CALLS) {
			return;
		}
		float scale = (float) Math.min(1.0, most / Math.max(1.0, far));
		boolean wreck = one.what() == OuterTrouble.What.WRECK, over = one.state() == OuterTrouble.OVER;
		Shape shape = wreck || one.what() == OuterTrouble.What.DISTRESS ? shapes.get(one.whose().key()) : null;
		if (shape != null && far < SEEN) {
			poseStack.pushPose();
			Vec3 at = rel.scale(scale);
			poseStack.translate(at.x, at.y, at.z);
			poseStack.scale(scale, scale, scale);
			if (wreck) {
				poseStack.rotate(Axis.YP.rotation(one.id() * 2.4F + time * 0.0012F));
				poseStack.rotate(Axis.ZP.rotation(0.5F + 0.03F * Mth.sin(time * 0.01F)));
				poseStack.rotate(Axis.XP.rotation(-0.25F));
			}
			int tint = wreck ? 0xFF8A8480 : over ? 0xFFFFFFFF : 0xFFB0B0B8;
			for (Map.Entry<Identifier, List<Box>> skin : shape.boxes.entrySet()) {
				collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(skin.getKey()), (pose, buffer) -> {
					for (Box b : skin.getValue()) {
						if (!wreck) {
							box(buffer, pose, b, tint);
							continue;
						}
						// (some of it's gone, and the rest has come away)
						int chance = Math.floorMod(Float.hashCode(b.x * 31.0F + b.y * 7.0F + b.z) * 31 + one.id(), 10);
						if (chance > 1) {
							float away = chance > 6 ? 1.0F + chance * 0.35F : 0.0F;
							box(buffer, pose, new Box(b.skin, b.x + Math.signum(b.x + b.w * 0.5F) * away, b.y + (chance % 2 == 0 ? away : -away) * 0.5F, b.z + Math.signum(b.z + b.d * 0.5F) * away, b.w, b.h, b.d), tint);
						}
					}
				});
			}
			poseStack.popPose();
		}
		if (over) {
			return;
		}
		// (three short and a wait; an outlaw's burns steady)
		float beat = time % 60.0F;
		if (one.what() == OuterTrouble.What.OUTLAW || beat < 6.0F || beat > 12.0F && beat < 18.0F || beat > 24.0F && beat < 30.0F) {
			double laid = Math.min(far, most);
			Vec3 at = rel.add(0.0, 11.0, 0.0);
			PodSpaceClient.lamp(collector, poseStack, at.scale(laid / Math.max(1.0, at.length())), (float) Math.max(1.8 * scale, laid * LEAST), one.what() == OuterTrouble.What.OUTLAW ? 0xFF4A30 : one.what() == OuterTrouble.What.WRECK ? 0xFFC060 : 0xFF7040);
		}
	}

	private static void draw(SubmitNodeCollector collector, PoseStack poseStack, Shape shape, Vec3 rel, float scale, Drawn d, float partial, float time) {
		double turn = d.turnWas + Math.IEEEremainder(d.turn - d.turnWas, Math.PI * 2.0) * partial;
		poseStack.pushPose();
		poseStack.translate(rel.x, rel.y, rel.z);
		poseStack.scale(scale, scale, scale);
		poseStack.rotate(Axis.YP.rotation((float) turn));
		for (Map.Entry<Identifier, List<Box>> one : shape.boxes.entrySet()) {
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(one.getKey()), (pose, buffer) -> {
				for (Box b : one.getValue()) {
					box(buffer, pose, b, 0xFFFFFFFF);
				}
			});
		}
		float burn = Mth.lerp(partial, d.burnWas, d.burn);
		if (burn > 0.04F) {
			for (float[] engine : shape.engines) {
				poseStack.pushPose();
				poseStack.translate(engine[0], engine[1], engine[2]);
				poseStack.scale(engine[3], engine[3], engine[3]);
				ShipEngine.flame(collector, poseStack, burn, time + engine[0]);
				poseStack.popPose();
			}
		}
		poseStack.popPose();
		double cos = Math.cos(turn), sin = Math.sin(turn);
		for (Lamp lamp : shape.lamps) {
			Vec3 at = rel.add(new Vec3(lamp.x * cos + lamp.z * sin, lamp.y, lamp.z * cos - lamp.x * sin).scale(scale));
			PodSpaceClient.lamp(collector, poseStack, at, lamp.size * scale * (1.0F + 0.08F * Mth.sin(time * 0.2F + lamp.x)), lamp.rgb);
		}
	}

	private static void box(VertexConsumer buffer, PoseStack.Pose pose, Box b, int tint) {
		float x = b.x, y = b.y, z = b.z, w = b.w, h = b.h, d = b.d;
		// (each side a corner, the way across, the way up, and out)
		side(buffer, pose, x, y, z + d, w, 0, 0, 0, h, 0, w, h, 0, 0, 1, tint);
		side(buffer, pose, x + w, y, z, -w, 0, 0, 0, h, 0, w, h, 0, 0, -1, tint);
		side(buffer, pose, x + w, y, z + d, 0, 0, -d, 0, h, 0, d, h, 1, 0, 0, tint);
		side(buffer, pose, x, y, z, 0, 0, d, 0, h, 0, d, h, -1, 0, 0, tint);
		side(buffer, pose, x, y + h, z + d, w, 0, 0, 0, 0, -d, w, d, 0, 1, 0, tint);
		side(buffer, pose, x, y, z, w, 0, 0, 0, 0, d, w, d, 0, -1, 0, tint);
	}

	/** One side, from its corner across ({@code a}) and up ({@code u}), {@code wide} by {@code high} blocks, laid with tiles of the skin. */
	private static void side(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float ax, float ay, float az, float ux, float uy, float uz, float wide, float high, float nx, float ny, float nz, int tint) {
		for (float i = 0.0F; i < wide - 1.0E-3F; i += TILE) {
			float i1 = Math.min(wide, i + TILE);
			for (float j = 0.0F; j < high - 1.0E-3F; j += TILE) {
				float j1 = Math.min(high, j + TILE), s = (i1 - i) / TILE, t = 1.0F - (j1 - j) / TILE;
				corner(buffer, pose, x, y, z, ax, ay, az, ux, uy, uz, i / wide, j / high, 0.0F, 1.0F, nx, ny, nz, tint);
				corner(buffer, pose, x, y, z, ax, ay, az, ux, uy, uz, i1 / wide, j / high, s, 1.0F, nx, ny, nz, tint);
				corner(buffer, pose, x, y, z, ax, ay, az, ux, uy, uz, i1 / wide, j1 / high, s, t, nx, ny, nz, tint);
				corner(buffer, pose, x, y, z, ax, ay, az, ux, uy, uz, i / wide, j1 / high, 0.0F, t, nx, ny, nz, tint);
			}
		}
	}

	private static void corner(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float ax, float ay, float az, float ux, float uy, float uz, float a, float b, float u, float v, float nx,
		float ny, float nz, int tint) {
		PodSpaceClient.vertex(buffer, pose, new float[] {x + ax * a + ux * b, y + ay * a + uy * b, z + az * a + uz * b}, tint, u, v, nx, ny, nz);
	}
}
