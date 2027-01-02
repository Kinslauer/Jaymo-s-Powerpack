package com.jaymospowers.test.flesh;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.test.flesh.Recorder.Box;
import com.jaymospowers.test.flesh.mixin.GoalsAccessor;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.AxisAngle4f;
import org.joml.Matrix3f;

/**
 * Test-only, before a job films anything: do GeckoLib's clips run at the speed of the game? A twinhorn plays its attack, which
 * turns its neck from one even key to the next, and the neck as drawn (its box against the body's) must stand at each tick
 * where the clip's own file has it: first as most films are drawn, then, if the job has such films, with pictures between the ticks. If not, the job ends here.
 */
final class FleshProof {
	private static final String BODY = "jaymospowers:twinhorn", FILE = "/assets/jaymospowers/geckolib/animations/entity/twinhorn.animation.json", CLIP = "attack", BONE = "neck";
	/** How far off an angle may be (degrees), and at which of the clip's times it's told in the log (seconds). */
	private static final double NEAR = 1.0;
	private static final double[] TOLD = {0.1, 0.2, 0.3, 0.4, 0.5};

	private FleshProof() {
	}

	static void clips(final FleshShots rig, final BlockPos at, final boolean between) {
		if (!BuiltInRegistries.ENTITY_TYPE.containsKey(Identifier.parse(BODY))) {
			System.out.println("[flesh] clip speed: not looked at, no " + BODY + " among these mods");
			return;
		}
		final Vec3 stand = new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		rig.server.runOnServer(s -> FleshShots.place(FleshShots.player(s), stand.add(0, 0, 12), 0.0F));
		rig.context.waitTicks(20);
		rig.server.runCommand("summon " + BODY + " " + stand.x + " " + stand.y + " " + stand.z + " {Tags:[\"flesh\"],Silent:1b,PersistenceRequired:1b,Rotation:[0f,0f]}");
		final int id = rig.server.computeOnServer(s -> {
			final ServerPlayer me = FleshShots.player(s);
			final Mob mob = (Mob) me.level().getEntitiesOfClass(Entity.class, new AABB(stand, stand).inflate(6.0), e -> e.entityTags().contains("flesh")).getFirst();
			((GoalsAccessor) mob).flesh$goals().removeAllGoals(goal -> true);
			((GoalsAccessor) mob).flesh$targets().removeAllGoals(goal -> true);
			mob.getBrain().removeAllBehaviors();
			return mob.getId();
		});
		rig.context.waitTicks(10);
		try {
			// (the game draws nobody whose ground it hasn't built yet, which takes a slow machine a while)
			for (int i = 0; i < 100 && !rig.context.computeOnClient(client -> shows(client, id)); i++) {
				rig.context.waitTicks(4);
			}
			final TreeMap<Double, Double> keys = keys();
			// how the neck stands with no clip on it
			final Matrix3f rest = rig.context.computeOnClient(client -> {
				final Map<String, AnimationController<?>> controllers = controllers(client, id);
				final Map<String, AnimationController<?>> kept = new HashMap<>(controllers);
				controllers.clear();
				final Matrix3f found = neck(client, id, 1.0F);
				controllers.putAll(kept);
				return found;
			});
			final List<String> wrong = new ArrayList<>();
			for (int subs : between ? new int[] {1, 2} : new int[] {1}) {
				rig.context.waitTicks(20);
				final int starts = rig.context.computeOnClient(client -> {
					final AnimationController<?> first = controllers(client, id).values().iterator().next();
					first.triggerableAnim("flesh", RawAnimation.begin().thenPlayAndHold(CLIP));
					if (!first.triggerAnimation("flesh")) {
						throw new IllegalStateException("The twinhorn's controller took no clip");
					}
					return first.getTransitionTicks();
				});
				final List<double[]> seen = new ArrayList<>();
				for (int f = 0; f < starts + 18; f++) {
					final int tick = f;
					rig.context.waitTicks(1);
					rig.context.runOnClient(client -> {
						for (int sub = 1; sub <= subs; sub++) {
							final float part = sub / (float) subs;
							FleshClock.part(part);
							final AxisAngle4f turn = new AxisAngle4f().set(new Matrix3f(rest).transpose().mul(neck(client, id, part)));
							seen.add(new double[] {tick - 1 + part, Math.toDegrees(turn.angle) * (turn.x < 0.0F ? 1.0 : -1.0)});
						}
					});
				}
				final String said = look(keys, seen, starts, subs, wrong);
				System.out.println("[flesh] clip speed, " + subs + " picture" + (subs == 1 ? "" : "s") + " a tick: " + said);
			}
			if (!wrong.isEmpty()) {
				throw new IllegalStateException("GeckoLib's clips don't run at the game's speed, nothing is filmed: " + wrong);
			}
		} catch (IOException e) {
			throw new IllegalStateException(e);
		} finally {
			rig.server.runOnServer(s -> {
				final Entity it = FleshShots.player(s).level().getEntity(id);
				if (it != null) {
					it.discard();
				}
			});
			rig.context.runOnClient(client -> Recorder.WATCHED.clear());
		}
	}

	/** The clip may begin up to three ticks before its controller's own easing in ends, or two after; from there each angle must be the file's, at its tick. */
	private static String look(final TreeMap<Double, Double> keys, final List<double[]> seen, final int starts, final int subs, final List<String> wrong) {
		double best = Double.MAX_VALUE, from = 0.0;
		for (double start = starts - 3.0; start <= starts + 2.0; start += 0.05) {
			final double off = off(keys, seen, start, 1.0);
			if (off < best) {
				best = off;
				from = start;
			}
		}
		final StringBuilder said = new StringBuilder(String.format(java.util.Locale.ROOT, "begins %.2f ticks in (%d of them eased in), at most %.2f degrees off over the whole clip;", from, starts, best));
		for (double time : TOLD) {
			final double tick = from + time * 20.0;
			double[] near = seen.getFirst();
			for (double[] each : seen) {
				near = Math.abs(each[0] - tick) < Math.abs(near[0] - tick) ? each : near;
			}
			said.append(String.format(java.util.Locale.ROOT, " %.1f s file %.1f drawn %.1f;", time, at(keys, (near[0] - from) / 20.0), near[1]));
		}
		if (best > NEAR) {
			double speed = 0.0, least = Double.MAX_VALUE;
			for (double s = 0.02; s <= 3.0; s += 0.01) {
				for (double start = -1.0; start <= starts / s + 3.0; start += 0.25) {
					final double off = off(keys, seen, start, s);
					if (off < least) {
						least = off;
						speed = s;
					}
				}
			}
			said.append(String.format(java.util.Locale.ROOT, " WRONG: nearest to the file at %.2f of its speed (%.2f degrees off)", speed, least));
			wrong.add(subs + " a tick: " + said);
		}
		return said.toString();
	}

	private static double off(final TreeMap<Double, Double> keys, final List<double[]> seen, final double start, final double speed) {
		double most = 0.0;
		for (double[] each : seen) {
			final double time = (each[0] - start) * speed / 20.0;
			if (time >= 0.0) {
				most = Math.max(most, Math.abs(each[1] - at(keys, time)));
			}
		}
		return most;
	}

	private static double at(final TreeMap<Double, Double> keys, final double time) {
		final Map.Entry<Double, Double> a = keys.floorEntry(time), b = keys.ceilingEntry(time);
		if (a == null || b == null) {
			return (a == null ? b : a).getValue();
		}
		return a.getKey().equals(b.getKey()) ? a.getValue() : a.getValue() + (b.getValue() - a.getValue()) * (time - a.getKey()) / (b.getKey() - a.getKey());
	}

	private static TreeMap<Double, Double> keys() throws IOException {
		try (InputStream in = FleshProof.class.getResourceAsStream(FILE)) {
			final JsonObject turns = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("animations").getAsJsonObject(CLIP)
				.getAsJsonObject("bones").getAsJsonObject(BONE).getAsJsonObject("rotation");
			final TreeMap<Double, Double> keys = new TreeMap<>();
			for (Map.Entry<String, JsonElement> each : turns.entrySet()) {
				final JsonElement value = each.getValue();
				keys.put(Double.parseDouble(each.getKey()), (value.isJsonArray() ? value.getAsJsonArray() : value.getAsJsonObject().getAsJsonArray("vector")).get(0).getAsDouble());
			}
			return keys;
		}
	}

	@SuppressWarnings("unchecked")
	static Map<String, AnimationController<?>> controllers(final Minecraft client, final int id) {
		return (Map<String, AnimationController<?>>) Mods.get(((GeoAnimatable) client.level.getEntity(id)).getAnimatableInstanceCache().getManagerForId(id), "animationControllers");
	}

	private static boolean shows(final Minecraft client, final int id) {
		try {
			neck(client, id, 1.0F);
			return true;
		} catch (IllegalStateException e) {
			return false;
		}
	}

	/** The neck's turn against the body, from the boxes of a picture drawn now. */
	private static Matrix3f neck(final Minecraft client, final int id, final float part) {
		FleshShots.tidy(client);
		Recorder.WATCHED.clear();
		Recorder.WATCHED.add(id);
		final Vec3 at = client.level.getEntity(id).position();
		FleshCamera.round(at.x, at.y + 1, at.z, 0.0F, -50, 12, 6);
		Recorder.begin();
		Film.draw(client, part, 1.0F);
		Recorder.end();
		return turn("geo/body").transpose().mul(turn("geo/body/" + BONE));
	}

	private static Matrix3f turn(final String path) {
		for (Box box : Recorder.BOXES) {
			if (box.path().equals(path) && box.n() == 0) {
				final double[] m = box.matrix();
				return new Matrix3f((float) m[0], (float) m[4], (float) m[8], (float) m[1], (float) m[5], (float) m[9], (float) m[2], (float) m[6], (float) m[10])
					.scale((float) (1.0 / Math.sqrt(m[0] * m[0] + m[4] * m[4] + m[8] * m[8])));
			}
		}
		throw new IllegalStateException("No " + path + " was drawn");
	}
}
