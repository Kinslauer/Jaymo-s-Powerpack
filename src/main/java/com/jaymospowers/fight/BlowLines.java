package com.jaymospowers.fight;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Where a monster with no weapon of the core's strikes from: its jaws, claws, fists, horns or the blade its model holds,
 * measured off that model ({@code data/<mod>/fight/blow_lines.json}, written by {@code tools/gen_blow_lines.py} from the
 * GeckoLib models and their attack animations; {@code blow_lines_vanilla.json} by {@code tools/VanillaBlowLines.java}
 * from the game's own). A row is the limb's root, its tip a moment before and its tip now, each right, up and ahead of
 * the monster's feet in blocks.
 */
public final class BlowLines {
	/** Ticks between two rows, and how many rows either side of the moment a blow is dealt its own motion is looked for. */
	static final int STEP = 2, NEAR = 2;
	/** The most of a limb's own path (blocks) that is followed up to the body. */
	static final double PATH = 2.5;

	private static final Logger LOG = LoggerFactory.getLogger("jaymospowers/fight");

	private static final class Blow {
		int at;
		float[][] lines = {};
	}

	private record Body(@Nullable Blow plain, Map<String, Blow> blows) {
	}

	private static final Body NONE = new Body(null, Map.of());
	/** Read the first time a blow asks. */
	private static final class Table {
		static final Map<String, Body> ALL = read();
	}

	private static final Map<EntityType<?>, Body> BY_TYPE = new java.util.IdentityHashMap<>();

	/** The move a monster is making as {@code name@tick}, or null: Kingdoms tells its own monsters' ({@link #moves}). */
	private static Function<LivingEntity, @Nullable String> moves = body -> null;

	private BlowLines() {
	}

	/** (Kingdoms, by reflection) Who knows which attack a monster is making: {@code name@tick} by its animation's name, or null. */
	public static void moves(Function<LivingEntity, @Nullable String> asked) {
		moves = asked;
	}

	private static Map<String, Body> read() {
		Map<String, Body> all = new HashMap<>();
		for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
			for (String file : new String[] {"blow_lines.json", "blow_lines_vanilla.json"}) {
				Path path = mod.findPath("data/" + mod.getMetadata().getId() + "/fight/" + file).orElse(null);
				if (path == null) {
					continue;
				}
				try (Reader reader = Files.newBufferedReader(path)) {
					Gson gson = new Gson();
					for (var e : gson.fromJson(reader, JsonObject.class).entrySet()) {
						JsonObject body = e.getValue().getAsJsonObject();
						Map<String, Blow> blows = new HashMap<>();
						body.getAsJsonObject("blows").entrySet().forEach(b -> blows.put(b.getKey(), gson.fromJson(b.getValue(), Blow.class)));
						all.put(e.getKey(), new Body(blows.get(body.get("plain").getAsString()), blows));
					}
				} catch (IOException | RuntimeException e) {
					LOG.error("Couldn't read {}: those monsters strike from a share of their height", path, e);
				}
			}
		}
		return all;
	}

	private static Body of(LivingEntity body) {
		return BY_TYPE.computeIfAbsent(body.getType(), type -> Table.ALL.getOrDefault(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(), NONE));
	}

	/** Whether {@code body}'s own model says where it strikes from. */
	static boolean known(LivingEntity body) {
		return of(body).plain() != null;
	}

	private static float @Nullable [] row(LivingEntity foe) {
		Body body = of(foe);
		String move = body.blows().size() > 1 ? moves.apply(foe) : null;
		int split = move == null ? -1 : move.lastIndexOf('@');
		Blow blow = split < 0 ? null : body.blows().get(move.substring(0, split));
		if (blow == null || blow.lines.length == 0) {
			blow = body.plain();
			return blow == null || blow.lines.length == 0 ? null : blow.lines[Math.min(blow.lines.length - 1, blow.at / STEP)];
		}
		// (a hit is dealt within a few ticks of the limb's own blow: the quickest moment about now is that blow)
		int now = Mth.clamp(Integer.parseInt(move.substring(split + 1)) / STEP, 0, blow.lines.length - 1);
		float[] best = blow.lines[now];
		for (int i = Math.max(0, now - NEAR); i <= Math.min(blow.lines.length - 1, now + NEAR); i++) {
			if (travel(blow.lines[i]) > travel(best)) {
				best = blow.lines[i];
			}
		}
		return best;
	}

	private static double travel(float[] row) {
		return Math.sqrt(Mth.square(row[6] - row[3]) + Mth.square(row[7] - row[4]) + Mth.square(row[8] - row[5]));
	}

	/**
	 * {@code foe}'s blow on {@code target} as its limb brings it: the limb a moment before and as it lands (each from its root
	 * to its tip), carried on to the body it lands on at the height the limb comes in at. Null when its model says nothing.
	 */
	static Vec3 @Nullable [][] path(LivingEntity foe, LivingEntity target) {
		float[] row = row(foe);
		if (row == null) {
			return null;
		}
		double size = foe.getScale();
		Vec3 ahead = target.position().subtract(foe.position()).multiply(1.0, 0.0, 1.0);
		ahead = ahead.lengthSqr() < 1.0E-6 ? Vec3.directionFromRotation(0.0F, foe.yBodyRot) : ahead.normalize();
		Vec3 right = new Vec3(-ahead.z, 0.0, ahead.x);
		Vec3 root = foe.position().add(right.scale(row[0] * size)).add(0.0, row[1] * size, 0.0).add(ahead.scale(row[2] * size));
		double tall = target.getBbHeight();
		Vec3 lands = new Vec3(target.getX(), target.getY() + Mth.clamp(foe.getY() + row[7] * size - target.getY(), tall * 0.15, tall * 0.95), target.getZ());
		Vec3 way = right.scale(row[6] - row[3]).add(0.0, row[7] - row[4], 0.0).add(ahead.scale(row[8] - row[5])).scale(size);
		double length = way.length();
		if (length > PATH) {
			way = way.scale(PATH / length);
		}
		return new Vec3[][] {{root, lands.subtract(way)}, {root, lands}};
	}
}
