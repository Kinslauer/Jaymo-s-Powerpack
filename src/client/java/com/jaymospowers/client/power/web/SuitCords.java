package com.jaymospowers.client.power.web;

import com.jaymospowers.client.finisher.ScenePose;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.power.web.SuitFinishers;
import com.jaymospowers.power.web.WebSymbioteStrain;
import com.jaymospowers.power.web.WebSymbioteStrains;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * The symbiote's tendrils in its finishers ({@link SuitFinishers}): out of the back of the shoulders and round whoever they
 * have, up through the floor under them, over them and into it, or hauling another one off. Each is a bent cord of flesh
 * ({@link WebTubes}) from one body to the other wherever the scene has the two of them ({@link ScenePose}).
 * <p>
 * Nothing but a look at each player's two attachments a frame unless one's being done; then at most {@link #MOST} cords of
 * {@link #PIECES} lengths for each doing it, none of it kept.
 */
final class SuitCords {
	/** Lengths to a cord, and to a loop round a body. */
	private static final int PIECES = 12, LOOP = 12;
	/** Not drawn past this (blocks). */
	private static final double FAR = 64.0;
	/** The cords' radius where they leave the back, and at the end (blocks). */
	private static final double THICK = 0.085, THIN = 0.045;
	/** Where they leave the back: pixels to each side, down from the neck, behind it. */
	private static final float[][] ROOTS = {{-3.5F, 2.0F, 2.0F}, {3.5F, 2.0F, 2.0F}, {-3.0F, 7.0F, 2.0F}, {3.0F, 7.0F, 2.0F}};
	/** At most this many cords and loops for one of these. */
	static final int MOST = 40;

	/** What was on whoever it's torn off, kept while it comes away. */
	private static final Map<LivingEntity, WebSymbioteStrain> TORN = new WeakHashMap<>();

	/** One cord: its points, how thick at the first and the last, and the swatch of it. */
	private record Cord(Vec3[] points, double from, double to, int swatch) {
	}

	private SuitCords() {
	}

	static void init() {
		LevelRenderEvents.COLLECT_SUBMITS.register(SuitCords::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		for (Player player : level.players()) {
			drawn(context, minecraft, level, player);
		}
		// (and a mob a symbiote has taken, doing one to somebody)
		ScenePose.mobs(mob -> drawn(context, minecraft, level, mob));
	}

	/** One of them's tendrils. */
	private static void drawn(LevelRenderContext context, Minecraft minecraft, ClientLevel level, LivingEntity player) {
		SuitFinishers.Others others = player.getAttached(SuitFinishers.OTHERS);
		Finishers.Finish finish = Stage.of(player) == null ? null : Finishers.of(player);
		boolean doing = finish != null && finish.type().tendrils();
		if (!doing && others == null) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		if (player.position().distanceToSqr(camera) > FAR * FAR) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		List<Cord> mine = new ArrayList<>(), theirs = new ArrayList<>();
		float time = level.getGameTime() + partial;
		if (doing && level.getEntity(finish.target()) instanceof LivingEntity foe) {
			float t = ScenePose.time(player, partial);
			if (t >= 0.0F) {
				doing(player, foe, finish.type(), t, time, partial, mine, theirs);
			}
		}
		if (others != null) {
			others(player, others, time, partial, doing, mine);
		}
		draw(context, level, camera, mine, WebSymbioteStrains.of(player));
		draw(context, level, camera, theirs, TORN.getOrDefault(player, WebSymbioteStrain.BLACK));
	}

	private static void doing(LivingEntity player, LivingEntity foe, Finishers.Kind kind, float t, float time, float partial, List<Cord> mine, List<Cord> theirs) {
		Stage stage = Stage.of(player);
		Vec3 middle = ScenePose.middle(foe, partial);
		if (stage == null || middle == null) {
			return;
		}
		switch (kind) {
			case Y_WHIRL -> wrapped(player, foe, t, time, partial, 2.0F, 6.0F, 48.0F, 55.0F, 3, 5.2F, mine);
			case Y_CRASH -> wrapped(player, foe, t, time, partial, 1.5F, 5.0F, 41.0F, 49.0F, 5, 8.6F, mine);
			case Y_SPIKES -> {
				float in = in(t, 7.0F, 10.0F) * (1.0F - in(t, 20.0F, 26.0F));
				if (in > 0.0F) {
					for (int side = -1; side <= 1; side += 2) {
						// out of each palm and down into the floor, and on under it
						Vec3 hand = ScenePose.hand(player, side < 0, partial);
						if (hand != null) {
							Vec3 into = stage.at(0.75, -0.1, -side * 0.35);
							bent(mine, hand, hand.lerp(into, 0.5).add(0.0, 0.25, 0.0), into, in, 0.11, 0.08, time, side, 0.03, WebTubes.SHEEN);
						}
					}
				}
				spikes(mine, new Vec3(middle.x, stage.y(), middle.z), middle, in(t, 11.0F, 14.0F) * (1.0F - in(t, 43.0F, 47.0F)), foe.getId(), time);
			}
			case Y_PIN -> {
				float in = in(t, 3.0F, 9.0F), out = 1.0F - in(t, 45.0F, 53.0F);
				Vec3 floor = new Vec3(middle.x, stage.y(), middle.z);
				held(mine, player, floor, in * out, time, partial);
				net(mine, floor, in(t, 9.0F, 12.0F) * out, foe.getId(), time);
				float last = in(t, 35.5F, 40.0F) * (1.0F - in(t, 46.0F, 52.0F));
				Vec3 root = ScenePose.torso(player, -2.0F, 0.0F, 2.5F, partial);
				if (last > 0.0F && root != null) {
					// one more, thicker, up over the shoulder and straight down through the middle of them
					bent(mine, root, root.lerp(floor, 0.45).add(0.0, 1.7, 0.0), floor.add(0.0, 0.05, 0.0), last, 0.14, 0.03, time, 9, 0.02, WebTubes.SHEEN);
				}
			}
			case T_SUIT_FIST, T_SUIT_HEEL, T_SUIT_WEAPON -> wrapped(player, foe, t, time, partial, 1.5F, 6.0F, 26.0F, 33.0F, 2, 5.2F, mine);
			case Y_TEAR -> tear(player, foe, t, time, partial, mine, theirs);
			default -> {
			}
		}
	}

	/** Four out of the back and round them, and {@code loops} loops of it about the body, {@code wide} pixels across from its middle. */
	private static void wrapped(LivingEntity player, LivingEntity foe, float t, float time, float partial, float from, float on, float off, float gone, int loops, float wide,
		List<Cord> out) {
		float grown = in(t, from, on) * (1.0F - in(t, off, gone));
		for (int i = 0; i < ROOTS.length; i++) {
			float side = Math.signum(ROOTS[i][0]);
			Vec3 root = ScenePose.torso(player, ROOTS[i][0], ROOTS[i][1], ROOTS[i][2], partial);
			Vec3 over = ScenePose.torso(player, side * (i < 2 ? 11.0F : 15.0F), i < 2 ? -9.0F : 3.0F, 1.0F, partial);
			Vec3 end = ScenePose.torso(foe, -side * 2.0F, i < 2 ? 3.5F : 9.0F, -2.4F, partial);
			if (root != null && over != null && end != null) {
				bent(out, root, over, end, grown, THICK, THIN, time, i, 0.06, i % 2);
			}
		}
		float round = in(t, on - 1.0F, on + 3.0F) * (1.0F - in(t, off - 1.0F, off + 2.0F));
		if (round <= 0.0F) {
			return;
		}
		for (int i = 0; i < loops; i++) {
			float down = loops == 1 ? 6.0F : Mth.lerp(i / (loops - 1.0F), 2.5F, 11.0F), slant = (i % 2 == 0 ? 1.0F : -1.0F) * 1.1F;
			int pieces = Mth.ceil(LOOP * round);
			Vec3[] points = new Vec3[pieces + 1];
			for (int n = 0; n <= pieces; n++) {
				double a = Math.PI * 2.0 * Math.min(n / (double) LOOP, round) + i * 1.3;
				Vec3 at = ScenePose.torso(foe, (float) Math.cos(a) * wide, down + (float) Math.sin(a + i) * slant, (float) Math.sin(a) * 3.1F, partial);
				if (at == null) {
					return;
				}
				points[n] = at;
			}
			out.add(new Cord(points, 0.05, 0.05, i % 2));
		}
	}

	/** Spikes of it up out of the floor round {@code foot}, in at {@code body}'s height and out past it. */
	private static void spikes(List<Cord> out, Vec3 foot, Vec3 body, float grown, int seed, float time) {
		if (grown <= 0.0F) {
			return;
		}
		for (int i = 0; i < 6; i++) {
			double a = seed * 1.7 + i * Math.PI / 3.0, far = i % 2 == 0 ? 0.75 : 0.45;
			Vec3 from = foot.add(Math.cos(a) * far, -0.15, Math.sin(a) * far);
			Vec3 to = new Vec3(body.x + Math.cos(a + 2.6) * 0.32, body.y + 0.3 + (i % 3) * 0.22, body.z + Math.sin(a + 2.6) * 0.32);
			bent(out, from, from.lerp(to, 0.5).add(Math.cos(a) * 0.3, 0.0, Math.sin(a) * 0.3), to, grown, 0.12, 0.012, time, i, 0.015, i % 3 == 0 ? WebTubes.SHEEN : WebTubes.BLACK);
		}
	}

	/** Two more over the shoulders and down beside whoever's lying at {@code floor}. */
	private static void held(List<Cord> out, LivingEntity player, Vec3 floor, float grown, float time, float partial) {
		for (int i = 0; i < 2; i++) {
			Vec3 root = ScenePose.torso(player, ROOTS[i][0], ROOTS[i][1], ROOTS[i][2], partial);
			Vec3 over = ScenePose.torso(player, Math.signum(ROOTS[i][0]) * 9.0F, -14.0F, -2.0F, partial);
			if (root != null && over != null) {
				Vec3 way = floor.subtract(player.position()).multiply(1.0, 0.0, 1.0).normalize();
				Vec3 end = floor.add(new Vec3(-way.z, 0.0, way.x).scale(i == 0 ? 0.55 : -0.55)).add(0.0, -0.05, 0.0);
				bent(out, root, over.lerp(end, 0.25).add(0.0, 0.8, 0.0), end, grown, THICK, THIN, time, i + (int) (floor.x * 7.0), 0.06, i);
			}
		}
	}

	/** Four lengths of it crossed over whoever's lying at {@code floor}, both ends in the ground. */
	private static void net(List<Cord> out, Vec3 floor, float grown, int seed, float time) {
		if (grown <= 0.0F) {
			return;
		}
		for (int i = 0; i < 4; i++) {
			double a = seed * 0.9 + i * Math.PI / 4.0 + 0.2 * Math.sin(i * 5.0), x = Math.cos(a) * 0.72, z = Math.sin(a) * 0.72;
			Vec3 from = floor.add(x, -0.06, z), to = floor.add(-x, -0.06, -z);
			// (bent through a point over the middle: twice as high as it lies over them)
			bent(out, from, floor.add(0.0, 0.95 + 0.04 * Math.sin(time * 0.25 + i), 0.0), to, grown, 0.055, 0.055, time, i, 0.02, i % 2);
		}
	}

	/** Two of your own on their shoulders, and what's on them drawn out in strings to both your hands till it comes away. */
	private static void tear(LivingEntity player, LivingEntity foe, float t, float time, float partial, List<Cord> mine, List<Cord> theirs) {
		if (t < 30.0F) {
			TORN.put(player, WebSymbioteStrains.of(foe));
		}
		float hold = in(t, 2.0F, 6.0F) * (1.0F - in(t, 33.0F, 39.0F));
		for (int i = 0; i < 2; i++) {
			Vec3 root = ScenePose.torso(player, ROOTS[i][0], ROOTS[i][1], ROOTS[i][2], partial);
			float side = Math.signum(ROOTS[i][0]);
			Vec3 over = ScenePose.torso(player, side * 9.0F, -10.0F, -3.0F, partial);
			Vec3 end = ScenePose.torso(foe, -side * 4.5F, 0.5F, 0.0F, partial);
			if (root != null && over != null && end != null) {
				bent(mine, root, over, end, hold, THICK, THIN, time, i, 0.05, i);
			}
		}
		// (rooted all over the front of them; once it's off, what's left of it springs back into your hands)
		float drawn = in(t, 5.0F, 9.0F) * (1.0F - in(t, 32.0F, 36.0F));
		if (drawn <= 0.0F) {
			return;
		}
		float strain = in(t, 9.0F, 31.0F);
		for (int i = 0; i < 12; i++) {
			Vec3 hand = ScenePose.hand(player, i % 2 == 0, partial);
			Vec3 on = ScenePose.torso(foe, ((i * 5) % 8 - 3.5F), (i * 7) % 12, -2.1F, partial);
			if (hand == null || on == null) {
				continue;
			}
			double sag = 0.12 * (1.0 - strain) * Math.sin(i * 2.3);
			bent(theirs, hand, hand.lerp(on, 0.5).add(0.0, sag, 0.0), on, drawn, 0.03 + 0.02 * strain, 0.05 + 0.05 * strain, time, i, 0.03 * strain, i % 2);
		}
	}

	private static void others(LivingEntity player, SuitFinishers.Others others, float time, float partial, boolean doing, List<Cord> out) {
		float age = time - others.since();
		for (int id : others.ids()) {
			if (!(player.level().getEntity(id) instanceof LivingEntity other) || other.isRemoved()) {
				continue;
			}
			Vec3 at = other.getPosition(partial);
			if (others.spikes()) {
				double floor = Stage.of(player) == null ? at.y : Stage.of(player).y();
				spikes(out, new Vec3(at.x, floor, at.z), at.add(0.0, other.getBbHeight() * 0.5, 0.0), in(age, 1.0F, 4.0F), id, time);
			} else {
				if (doing) {
					held(out, player, at, in(age, -4.0F, 0.0F) * (1.0F - in(age, 34.0F, 42.0F)), time, partial);
				}
				net(out, at, in(age, 0.0F, 3.0F) * (1.0F - in(age, SuitFinishers.PIN_TICKS - 8.0F, SuitFinishers.PIN_TICKS)), id, time);
			}
		}
	}

	/**
	 * A cord from {@code a} to {@code b}, bent toward {@code over}, {@code grown} of its way out (0 to 1), and writhing a little
	 * along its length where nothing holds it.
	 */
	private static void bent(List<Cord> out, Vec3 a, Vec3 over, Vec3 b, float grown, double from, double to, float time, int seed, double writhe, int swatch) {
		if (grown <= 0.0F || out.size() >= MOST) {
			return;
		}
		Vec3 way = b.subtract(a);
		Vec3 u = Math.abs(way.y) < 0.95 * way.length() ? way.cross(new Vec3(0.0, 1.0, 0.0)) : way.cross(new Vec3(1.0, 0.0, 0.0));
		if (u.lengthSqr() < 1.0E-8) {
			return;
		}
		u = u.normalize();
		Vec3 v = way.cross(u).normalize();
		Vec3[] points = new Vec3[PIECES + 1];
		for (int i = 0; i <= PIECES; i++) {
			double s = i / (double) PIECES * grown, free = Math.sin(Math.PI * s) * writhe, phase = time * 0.35 + seed * 2.1 - s * 7.0;
			points[i] = a.lerp(over, s).lerp(over.lerp(b, s), s).add(u.scale(Math.sin(phase) * free)).add(v.scale(Math.cos(phase * 1.3) * free));
		}
		out.add(new Cord(points, from, Mth.lerp(grown, 0.02, to), swatch));
	}

	private static float in(float t, float from, float to) {
		float k = Mth.clamp((t - from) / (to - from), 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static void draw(LevelRenderContext context, ClientLevel level, Vec3 camera, List<Cord> cords, WebSymbioteStrain strain) {
		if (cords.isEmpty()) {
			return;
		}
		// (lit a cord at a time, from its middle)
		int[] light = new int[cords.size()];
		for (int i = 0; i < light.length; i++) {
			Vec3[] points = cords.get(i).points();
			light[i] = LightCoordsUtil.getLightCoords(level, BlockPos.containing(points[points.length / 2].add(0.0, 0.2, 0.0)));
		}
		context.submitNodeCollector().submitCustomGeometry(context.poseStack(), RenderTypes.entityCutout(WebStrainLook.texture(WebTubes.TEXTURE, strain)), (pose, buffer) -> {
			for (int i = 0; i < light.length; i++) {
				cord(buffer, pose, cords.get(i), camera, light[i]);
			}
		});
	}

	private static void cord(VertexConsumer buffer, PoseStack.Pose pose, Cord cord, Vec3 camera, int light) {
		Vec3[] points = cord.points();
		int n = points.length - 1;
		for (int i = 0; i < n; i++) {
			WebTubes.cord(buffer, pose, points[i].subtract(camera), points[i + 1].subtract(camera), Mth.lerp(i / (double) n, cord.from(), cord.to()),
				Mth.lerp((i + 1) / (double) n, cord.from(), cord.to()), cord.swatch(), light);
		}
	}
}
