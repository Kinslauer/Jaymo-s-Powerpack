import com.mojang.blaze3d.vertex.PoseStack;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.model.geom.LayerDefinitions;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector3f;

/**
 * Where the game's own monsters strike from, read off their models: writes data/jaymospowers/fight/blow_lines_vanilla.json.
 * Their attacks are posed in code, not in animation files, so a blow is the limb brought from raised (or drawn back) to
 * straight ahead, at the shoulder, neck or tail its model gives it, as long as its model draws it.
 *
 * Run once after a Minecraft update with the game and its libraries on the class path:
 *   java -cp <minecraft-merged-deobf jar;libraries> tools/VanillaBlowLines.java <file to write>
 */
public class VanillaBlowLines {
	/** ARM: a fist or claw brought down ahead; PAW: a forepaw from a reared body; HEAD: a snapping head; STING: a body part straight ahead. */
	enum Kind { ARM, PAW, HEAD, STING }

	record Limb(String model, String part, Kind kind) { }

	static final Map<String, Limb> LIMBS = new TreeMap<>();

	static void limb(Kind kind, String part, String... types) {
		for (String type : types) {
			LIMBS.put(type, new Limb(type, part, kind));
		}
	}

	public static void main(String[] args) throws Exception {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
		limb(Kind.ARM, "right_arm", "zombie", "husk", "drowned", "zombie_villager", "zombified_piglin", "piglin", "piglin_brute", "skeleton", "stray", "bogged",
			"parched", "wither_skeleton", "vindicator", "enderman", "iron_golem", "warden", "creaking", "vex", "copper_golem", "giant");
		limb(Kind.PAW, "right_front_leg", "polar_bear", "panda");
		limb(Kind.HEAD, "head", "spider", "cave_spider", "fox", "cat", "ocelot", "hoglin", "zoglin", "goat", "ravager", "dolphin", "axolotl",
			"phantom", "ender_dragon", "blaze");
		limb(Kind.HEAD, "real_head", "wolf");
		limb(Kind.STING, "segment0", "silverfish", "endermite");
		limb(Kind.STING, "stinger", "bee");
		Map<String, ModelPart> models = new TreeMap<>();
		for (var e : LayerDefinitions.createRoots().entrySet()) {
			ModelLayerLocation at = e.getKey();
			if (at.layer().equals("main") && at.model().getNamespace().equals("minecraft")) {
				models.put(at.model().getPath(), e.getValue().bakeRoot());
			}
		}
		List<String> rows = new ArrayList<>();
		for (var e : LIMBS.entrySet()) {
			ModelPart model = models.get(e.getKey());
			if (model == null) {
				System.err.println("no model: " + e.getKey());
				continue;
			}
			float[] line = line(model, e.getValue());
			if (line == null) {
				System.err.println("no " + e.getValue().part() + ": " + e.getKey());
				continue;
			}
			StringBuilder row = new StringBuilder(" \"minecraft:" + e.getKey() + "\": {\"plain\": \"blow\", \"blows\": {\"blow\": {\"at\":0,\"lines\":[[");
			for (int i = 0; i < line.length; i++) {
				row.append(i == 0 ? "" : ",").append(String.format(Locale.ROOT, "%.2f", line[i]));
			}
			rows.add(row + "]]}}}");
		}
		Files.writeString(Path.of(args[0]), "{\n" + String.join(",\n", rows) + "\n}\n");
	}

	static float[] line(ModelPart model, Limb limb) {
		float[] root = new float[3];
		boolean[] found = {false};
		List<float[]> corners = new ArrayList<>();
		model.visit(new PoseStack(), (pose, path, index, cube) -> {
			boolean own = path.endsWith("/" + limb.part()), under = path.contains("/" + limb.part() + "/");
			if (!own && !under) {
				return;
			}
			if (own && !found[0]) {
				found[0] = true;
				put(root, pose.pose().transformPosition(new Vector3f()));
			}
			for (ModelPart.Polygon side : cube.polygons) {
				for (ModelPart.Vertex v : side.vertices()) {
					float[] at = new float[3];
					put(at, pose.pose().transformPosition(new Vector3f(v.worldX(), v.worldY(), v.worldZ())));
					corners.add(at);
				}
			}
		});
		if (!found[0]) {
			return null;
		}
		double length = 0.0, low = 99.0, high = -99.0, front = -99.0;
		for (float[] c : corners) {
			length = Math.max(length, Math.hypot(Math.hypot(c[0] - root[0], c[1] - root[1]), c[2] - root[2]));
			low = Math.min(low, c[1]);
			high = Math.max(high, c[1]);
			front = Math.max(front, c[2]);
		}
		double x = root[0], y = root[1], z = root[2];
		return switch (limb.kind()) {
			case ARM -> of(x, y, z, x, y + 0.87 * length, z + 0.5 * length, x * 0.5, y - 0.26 * length, z + 0.97 * length);
			case PAW -> of(x, y + 0.6 * length, z, x, y + 1.4 * length, z + 0.5 * length, x * 0.5, y + 0.3 * length, z + 0.95 * length);
			case HEAD -> of(x, y, z, 0.0, low + 0.7 * (high - low), front - 0.4, 0.0, low + 0.3 * (high - low), front);
			case STING -> of(x, (low + high) / 2.0, z, 0.0, (low + high) / 2.0, front - 0.3, 0.0, (low + high) / 2.0, front);
		};
	}

	/** Model space (y down from 1.501 blocks up, facing -z, the right side at -x) to right, up, ahead. */
	static void put(float[] to, Vector3f from) {
		to[0] = -from.x;
		to[1] = 1.501F - from.y;
		to[2] = -from.z;
	}

	static float[] of(double... all) {
		float[] out = new float[all.length];
		for (int i = 0; i < all.length; i++) {
			out[i] = (float) (Math.abs(all[i]) < 0.005 ? 0.0 : all[i]);
		}
		return out;
	}
}
