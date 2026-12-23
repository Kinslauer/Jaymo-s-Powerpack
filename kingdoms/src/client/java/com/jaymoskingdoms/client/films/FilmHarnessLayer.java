package com.jaymoskingdoms.client.films;

import com.geckolib.cache.model.GeoBone;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.renderer.base.GeoRenderer;
import com.geckolib.renderer.base.PerBoneRender;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.GeoRenderLayer;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.WaistDrum;
import com.jaymoskingdoms.films.FilmActor;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The pack's harness on a film's actor ({@link FilmActor#harness}): the same baked models the game hangs on a player or
 * a villager ({@code HeraldryLayer}, {@code bbmodels/heraldry_<piece>.json}), here laid onto the actor's own bones. A
 * player's arm and leg are one part each and the actor's are two, so a sleeve or a greave made in one piece is cut at
 * the elbow (18 up), the knee (6 up) and the waist (15 up), and the lower part rides the forearm, the shin or the hips:
 * the harness bends where the body does.
 * <p>
 * The game's models are laid out in a player model's measure (sixteenths, down from the neck, each part from its own
 * joint); the actor's are up from the feet with its right hand at +x. A piece is turned into the actor's measure once,
 * the first time it is drawn.
 */
final class FilmHarnessLayer extends GeoRenderLayer<FilmActor, Void, LivingEntityRenderState> {
	static final DataTicket<String[]> HARNESS = DataTicket.create("jaymoskingdoms_film_harness", String[].class);
	static final DataTicket<Boolean> DRUM = DataTicket.create("jaymoskingdoms_film_drum", Boolean.class);
	/** The game's bones of a piece, and the actor's bone each is hung on. */
	private static final Map<String, String> RIDES = Map.of("Head", "head", "Body", "body", "RightArm", "right_arm", "LeftArm", "left_arm",
		"RightLeg", "right_leg", "LeftLeg", "left_leg", "RightBoot", "right_leg", "LeftBoot", "left_leg");
	/** Where each of the actor's limbs bends: the bone, the bone below the joint, and how high the joint is (sixteenths up from the feet). */
	private static final Object[][] JOINTS = {{"right_arm", "right_forearm", 18.0F}, {"left_arm", "left_forearm", 18.0F}, {"right_leg", "right_shin", 6.0F},
		{"left_leg", "left_shin", 6.0F}, {"body", "waist", 15.0F}};
	/** A quad's numbers: four corners of {x, y, z, u, v}, then its normal. */
	private static final int CORNER = 5, QUAD = 23;
	/** The scabbard at a hip: a wool sheath with iron at its mouth and its tip, made here (it is no piece of the harness). */
	static final String SCABBARD = "scabbard";
	private static final Identifier WOOL = Identifier.withDefaultNamespace("textures/block/black_wool.png"), IRON = Identifier.withDefaultNamespace("textures/block/iron_block.png");

	/** One piece as an actor wears it: its quads by the actor's bone, what they are drawn with and in what colour. */
	record Piece(Map<String, float[][]> quads, Identifier texture, int colour) {
	}

	private static final Map<String, Map<String, float[][]>> MODELS = new HashMap<>();
	private static final Map<String, List<Piece>> PIECES = new HashMap<>();

	FilmHarnessLayer(GeoRenderer<FilmActor, Void, LivingEntityRenderState> renderer) {
		super(renderer);
	}

	@Override
	public void addRenderData(FilmActor actor, Void related, LivingEntityRenderState state, float partialTick) {
		state.addGeckolibData(HARNESS, actor.harness.length == 0 ? null : actor.harness);
		state.addGeckolibData(DRUM, actor.drum);
	}

	@Override
	public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> info, BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
		String[] harness = info.getOrDefaultGeckolibData(HARNESS, null);
		if (!info.willRender()) {
			return;
		}
		if (info.getOrDefaultGeckolibData(DRUM, false)) {
			info.model().getBone("waist").ifPresent(bone -> consumer.accept(bone, (pass, at, collector) -> {
				PoseStack stack = pass.poseStack();
				stack.pushPose();
				at.translateAwayFromPivotPoint(stack);
				// (into a player model's measure: down from the neck, turned about)
				stack.translate(0.0F, 1.5F, 0.0F);
				stack.scale(-1.0F, -1.0F, 1.0F);
				WaistDrum.submit(stack, collector, pass.packedLight());
				stack.popPose();
			}));
		}
		if (harness == null) {
			return;
		}
		for (String entry : harness) {
			for (Piece piece : PIECES.computeIfAbsent(entry, FilmHarnessLayer::pieces)) {
				for (Map.Entry<String, float[][]> part : piece.quads().entrySet()) {
					float[][] quads = part.getValue();
					info.model().getBone(part.getKey()).ifPresent(bone -> consumer.accept(bone, (pass, at, collector) -> {
						int light = pass.packedLight(), overlay = pass.packedOverlay(), colour = piece.colour();
						collector.submitCustomGeometry(pass.poseStack(), RenderTypes.armorCutoutNoCull(piece.texture()), (pose, buffer) -> {
							PoseStack stack = new PoseStack();
							stack.last().set(pose);
							// (the bone hands this its pivot: back to the model's own space, where the piece is laid out)
							at.translateAwayFromPivotPoint(stack);
							PoseStack.Pose last = stack.last();
							for (float[] q : quads) {
								for (int v = 0; v < 4; v++) {
									int i = v * CORNER;
									buffer.addVertex(last, q[i], q[i + 1], q[i + 2]).setColor(colour).setUv(q[i + 3], q[i + 4]).setOverlay(overlay).setLight(light)
										.setNormal(last, q[20], q[21], q[22]);
								}
							}
						});
					}));
				}
			}
		}
	}

	/** What {@code entry} of an actor's harness is drawn as ({@link FilmActor#harness} has its form). */
	private static List<Piece> pieces(String entry) {
		int carried = entry.indexOf('@');
		String carry = carried < 0 ? null : entry.substring(carried + 1);
		String[] asked = (carried < 0 ? entry : entry.substring(0, carried)).split(":", -1);
		String model = asked[0];
		int colour = asked.length > 2 && !asked[2].isEmpty() ? 0xFF000000 | Integer.parseUnsignedInt(asked[2], 16) : -1;
		float grow = asked.length > 3 && !asked[3].isEmpty() ? Float.parseFloat(asked[3]) : 1.0F;
		if (model.equals(SCABBARD)) {
			String bone = carry == null ? "waist" : carry;
			return List.of(new Piece(Map.of(bone, sheath(0.0F, 1.02F, 0.085F, 0.04F)), WOOL, colour),
				new Piece(Map.of(bone, join(sheath(0.0F, 0.09F, 0.095F, 0.05F), sheath(0.96F, 1.06F, 0.095F, 0.05F))), IRON, 0xFF666673));
		}
		Map<String, float[][]> cut = MODELS.computeIfAbsent(model, FilmHarnessLayer::cut);
		Map<String, float[][]> quads = new LinkedHashMap<>();
		// about the neck for what is worn on the head, else about the piece's own middle
		float[] middle = {0.0F, 1.5F, 0.0F};
		if (grow != 1.0F && !model.contains("helm") && !model.contains("crest")) {
			middle = middle(cut);
		}
		for (Map.Entry<String, float[][]> part : cut.entrySet()) {
			float[][] own = new float[part.getValue().length][];
			for (int n = 0; n < own.length; n++) {
				float[] q = part.getValue()[n].clone();
				for (int v = 0; v < 4 && grow != 1.0F; v++) {
					for (int k = 0; k < 3; k++) {
						q[v * CORNER + k] = (q[v * CORNER + k] - middle[k]) * grow + middle[k];
					}
				}
				own[n] = q;
			}
			quads.merge(carry == null ? part.getKey() : carry, own, FilmHarnessLayer::join);
		}
		String texture = asked.length > 1 && !asked[1].isEmpty() ? asked[1] : model;
		return List.of(new Piece(quads, JaymosKingdoms.id("textures/entity/bb/heraldry_" + texture + ".png"), colour));
	}

	private static float[][] join(float[][] a, float[][] b) {
		float[][] out = java.util.Arrays.copyOf(a, a.length + b.length);
		System.arraycopy(b, 0, out, a.length, b.length);
		return out;
	}

	private static float[] middle(Map<String, float[][]> cut) {
		float[] sum = new float[3];
		int count = 0;
		for (float[][] quads : cut.values()) {
			for (float[] q : quads) {
				for (int v = 0; v < 4; v++) {
					for (int k = 0; k < 3; k++) {
						sum[k] += q[v * CORNER + k];
					}
					count++;
				}
			}
		}
		return new float[] {sum[0] / Math.max(1, count), sum[1] / Math.max(1, count), sum[2] / Math.max(1, count)};
	}

	/**
	 * The sheath's quads between {@code from} and {@code to} along it (blocks from its mouth), {@code wide} and
	 * {@code deep} either side of its middle: hung at the left hip, its mouth forward and up, its tip back and down, in
	 * the hips' own space (so it swings with them).
	 */
	private static float[][] sheath(float from, float to, float wide, float deep) {
		// the mouth, and the way the blade lies in it (hilt to point), as the film's sword is brought home
		Vector3f mouth = new Vector3f(-5.6F / 16.0F, 13.6F / 16.0F, -3.4F / 16.0F), along = new Vector3f(-0.16F, -0.50F, 0.85F).normalize();
		Vector3f flat = new Vector3f(1.0F, 0.1F, 0.3F);
		Vector3f across = new Vector3f(along).cross(flat).normalize();
		flat = new Vector3f(across).cross(along).normalize();
		float[][] out = new float[6][];
		int n = 0;
		for (int axis = 0; axis < 3; axis++) {
			for (int side = -1; side <= 1; side += 2) {
				float[] q = new float[QUAD];
				for (int v = 0; v < 4; v++) {
					float a = v == 0 || v == 3 ? -1.0F : 1.0F, b = v < 2 ? -1.0F : 1.0F;
					// (two of the box's three measures run over the face, the third is the side it is on)
					float x = axis == 0 ? side : a, y = axis == 1 ? side : axis == 0 ? a : b, z = axis == 2 ? side : b;
					Vector3f p = new Vector3f(mouth).add(new Vector3f(across).mul(x * wide)).add(new Vector3f(along).mul(y < 0 ? from : to))
						.add(new Vector3f(flat).mul(z * deep));
					q[v * CORNER] = p.x;
					q[v * CORNER + 1] = p.y;
					q[v * CORNER + 2] = p.z;
					q[v * CORNER + 3] = (a + 1.0F) / 2.0F;
					q[v * CORNER + 4] = (b + 1.0F) / 2.0F;
				}
				Vector3f normal = new Vector3f(axis == 0 ? across : axis == 1 ? along : flat).mul(side);
				q[20] = normal.x;
				q[21] = normal.y;
				q[22] = normal.z;
				out[n++] = q;
			}
		}
		return out;
	}

	/** The baked model {@code heraldry_<name>} in the actor's measure (blocks), cut at its joints: its quads by the actor's bone. */
	private static Map<String, float[][]> cut(String name) {
		Map<String, List<float[]>> by = new LinkedHashMap<>();
		String path = "/assets/" + JaymosKingdoms.MOD_ID + "/bbmodels/heraldry_" + name + ".json";
		try (InputStream in = FilmHarnessLayer.class.getResourceAsStream(path)) {
			if (in == null) {
				JaymosKingdoms.LOGGER.warn("A film's actor wears {}, and there is no such piece", name);
				return Map.of();
			}
			JsonArray bones = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("bones");
			Matrix4f[] place = new Matrix4f[bones.size()];
			String[] on = new String[bones.size()];
			for (int i = 0; i < bones.size(); i++) {
				JsonObject bone = bones.get(i).getAsJsonObject();
				int parent = bone.get("parent").getAsInt();
				float[] pivot = floats(bone.getAsJsonArray("pivot")), rot = floats(bone.getAsJsonArray("rot"));
				// a player model's part: set at its joint, then turned (z, y, x); x and y run the other way in the actor's measure
				Matrix4f own = new Matrix4f().translate(-pivot[0], -pivot[1], pivot[2]).rotateZYX(rot[2], -rot[1], -rot[0]);
				place[i] = parent < 0 ? new Matrix4f().translate(0.0F, 24.0F, 0.0F).mul(own) : new Matrix4f(place[parent]).mul(own);
				String bare = bone.get("name").getAsString().replace("armor", "").replace("biped", "");
				on[i] = RIDES.containsKey(bare) ? RIDES.get(bare) : parent < 0 ? "body" : on[parent];
				for (JsonElement quad : bone.getAsJsonArray("quads")) {
					float[] q = floats(quad.getAsJsonArray());
					if (q.length < QUAD) {
						continue;
					}
					Vector3f at = new Vector3f();
					for (int v = 0; v < 4; v++) {
						place[i].transformPosition(-q[v * CORNER], -q[v * CORNER + 1], q[v * CORNER + 2], at);
						q[v * CORNER] = at.x;
						q[v * CORNER + 1] = at.y;
						q[v * CORNER + 2] = at.z;
					}
					place[i].transformDirection(-q[20], -q[21], q[22], at).normalize();
					q[20] = at.x;
					q[21] = at.y;
					q[22] = at.z;
					by.computeIfAbsent(on[i], k -> new ArrayList<>()).add(q);
				}
			}
		} catch (java.io.IOException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("A film's actor wears {}, which couldn't be read", name, e);
			return Map.of();
		}
		for (Object[] joint : JOINTS) {
			bend(by, (String)joint[0], (String)joint[1], (Float)joint[2]);
		}
		Map<String, float[][]> out = new LinkedHashMap<>();
		for (Map.Entry<String, List<float[]>> part : by.entrySet()) {
			float[][] quads = new float[part.getValue().size()][];
			for (int n = 0; n < quads.length; n++) {
				float[] q = part.getValue().get(n);
				for (int v = 0; v < 4; v++) {
					for (int k = 0; k < 3; k++) {
						q[v * CORNER + k] /= 16.0F;
					}
				}
				quads[n] = q;
			}
			if (quads.length > 0) {
				out.put(part.getKey(), quads);
			}
		}
		return out;
	}

	/**
	 * What is on {@code bone} and reaches below its joint at {@code y} goes to {@code below}: a quad wholly under it is
	 * moved there, one that stands across it (its top and bottom edges level) is cut in two along it, and any other goes
	 * by where its middle is.
	 */
	private static void bend(Map<String, List<float[]>> by, String bone, String below, float y) {
		List<float[]> quads = by.get(bone);
		if (quads == null) {
			return;
		}
		List<float[]> kept = new ArrayList<>(), lower = by.computeIfAbsent(below, k -> new ArrayList<>());
		for (float[] q : quads) {
			boolean over = false, under = false;
			float mean = 0.0F;
			for (int v = 0; v < 4; v++) {
				float h = q[v * CORNER + 1];
				over |= h > y + 0.01F;
				under |= h < y - 0.01F;
				mean += h / 4.0F;
			}
			if (!over) {
				lower.add(q);
			} else if (!under) {
				kept.add(q);
			} else if (Math.abs(q[1] - q[CORNER + 1]) < 0.4F && Math.abs(q[2 * CORNER + 1] - q[3 * CORNER + 1]) < 0.4F && Math.abs(q[1] - q[3 * CORNER + 1]) > 0.5F) {
				// corners 0 and 1 are one edge, 3 and 2 the other: a new edge between them at the joint
				float f = Math.clamp((q[1] - y) / (q[1] - q[3 * CORNER + 1]), 0.0F, 1.0F);
				float[] first = q.clone(), second = q.clone();
				for (int k = 0; k < CORNER; k++) {
					float m0 = q[k] + (q[3 * CORNER + k] - q[k]) * f, m1 = q[CORNER + k] + (q[2 * CORNER + k] - q[CORNER + k]) * f;
					first[3 * CORNER + k] = m0;
					first[2 * CORNER + k] = m1;
					second[k] = m0;
					second[CORNER + k] = m1;
				}
				// (the half that has corner 0 is the upper one if corner 0 is over the joint)
				(q[1] > y ? kept : lower).add(first);
				(q[1] > y ? lower : kept).add(second);
			} else {
				(mean < y ? lower : kept).add(q);
			}
		}
		by.put(bone, kept);
	}

	private static float[] floats(JsonArray array) {
		float[] out = new float[array.size()];
		for (int i = 0; i < out.length; i++) {
			out[i] = array.get(i).getAsFloat();
		}
		return out;
	}
}
