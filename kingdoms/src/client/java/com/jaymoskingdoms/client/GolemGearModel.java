package com.jaymoskingdoms.client;

import com.jaymoskingdoms.GolemGear;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.bb.BbModel;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.animal.golem.IronGolemModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.IronGolemRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * One texture's worth of a town golem's gear ({@link GolemGear}, drawn by {@link GolemGearLayer}): its pieces hung on the
 * iron golem's own bones, taking the body's pose just before they are drawn (Entity Model Features' when it has animated
 * the body: {@link #keepBody}). It shows only the pieces the golem has on.
 * <p>
 * It poses the golem too: a shield brought up before it, still upright; and a golem with a great blade, standing idle,
 * plants it point down in front and rests both hands on it.
 */
final class GolemGearModel extends Model<IronGolemRenderState> {
	/** What a golem has on, as drawn this frame: the set, its pieces (bits), its own weapon and crest, its realm's colour, its shield up. */
	record Look(String set, int pieces, int weapon, int crest, int color, boolean raised) {
		boolean has(int piece) {
			return (this.pieces & piece) != 0;
		}
	}

	static final RenderStateDataKey<Look> LOOK = RenderStateDataKey.create(() -> "jaymoskingdoms:golem_gear");
	private static final RenderStateDataKey<PartPose[]> BODY = RenderStateDataKey.create(() -> "jaymoskingdoms:golem_body_pose");

	private static final String[] BONES = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};
	private static final int RIGHT_ARM = 2, LEFT_ARM = 3;
	/** The plain golem's own box on each of those bones, as the game builds it: its corner from the bone, then its size (pixels). */
	private static final float[][] BOXES = {{-4.0F, -12.0F, -5.5F, 8.0F, 10.0F, 8.0F}, {-9.0F, -2.0F, -6.0F, 18.0F, 12.0F, 11.0F},
		{-13.0F, -2.5F, -3.0F, 4.0F, 30.0F, 6.0F}, {9.0F, -2.5F, -3.0F, 4.0F, 30.0F, 6.0F},
		{-3.5F, -3.0F, -3.0F, 6.0F, 16.0F, 5.0F}, {-3.5F, -3.0F, -3.0F, 6.0F, 16.0F, 5.0F}};
	/** The game's own textures some pieces are drawn with, as the generator names them (gen_golem_gear.py's GAME). */
	private static final Map<String, String> GAME = Map.of("lantern", "block/lantern", "chain", "block/iron_chain", "keg", "block/barrel_side",
		"keg_top", "block/barrel_top", "bell", "entity/bell/bell_body", "bark", "block/spruce_log", "moss", "block/moss_block");

	/** The set that plants its blade; how far its arms reach out over it (radians), and in toward each other. */
	private static final String PLANTS = "noble_tyrant";
	private static final float PLANT_REACH = -1.62F, PLANT_IN = 0.41F;
	/** How far forward of upright a blade is held (radians; the generator's lean), and the walk speed at which it is all the way up. */
	private static final float LEAN = 40.0F * Mth.DEG_TO_RAD, WALKING = 0.12F;
	/** How far a shield arm comes up (radians); under Entity Model Features' pose the shield alone comes up and forward (pixels). */
	private static final float RAISE = -0.85F, RAISE_UP = -7.0F, RAISE_OUT = -5.0F;

	/** One of the set's bones: the golem's bone it hangs on, its piece, and which weapon or crest it is (-1: always worn). */
	private record Hung(ModelPart part, int piece, int variant) {
	}

	private final Supplier<IronGolemModel> golem;
	private final List<Hung> hung;
	private final ModelPart[] bones = new ModelPart[BONES.length];
	final Identifier texture;
	/** Cloth in the realm's colour; drawn with one of the game's textures; lit from within. */
	final boolean dyed, game, lit;

	private GolemGearModel(ModelPart root, List<Hung> hung, Supplier<IronGolemModel> golem, Identifier texture, boolean dyed, boolean game, boolean lit) {
		super(root, RenderTypes::entityCutout);
		this.golem = golem;
		this.hung = hung;
		this.texture = texture;
		this.dyed = dyed;
		this.game = game;
		this.lit = lit;
		for (int i = 0; i < BONES.length; i++) {
			this.bones[i] = root.getChild(BONES[i]);
		}
	}

	/** The set {@code name}'s models, one for each texture (and one for its dyed cloth), for bodies drawn as {@code golem}. */
	static List<GolemGearModel> load(String name, Supplier<IronGolemModel> golem) {
		BbModel model = BbModel.load(JaymosKingdoms.MOD_ID, "golem_gear_" + name);
		// (each bone is named <piece>[~<variant>].<golem bone>[.dye][@<game texture>])
		Map<String, Map<String, Map<String, ModelPart>>> sheets = new LinkedHashMap<>();
		Map<String, List<Hung>> hung = new HashMap<>();
		for (Map.Entry<String, ModelPart> e : model.bones().entrySet()) {
			String bone = e.getKey();
			int at = bone.indexOf('@');
			String sheet = at >= 0 ? bone.substring(at) : bone.endsWith(".dye") ? ".dye" : "";
			String[] words = (at >= 0 ? bone.substring(0, at) : bone).split("\\.");
			int tilde = words[0].indexOf('~');
			String piece = tilde < 0 ? words[0] : words[0].substring(0, tilde);
			sheets.computeIfAbsent(sheet, s -> new HashMap<>()).computeIfAbsent(words[1], s -> new LinkedHashMap<>()).put(bone, e.getValue());
			hung.computeIfAbsent(sheet, s -> new ArrayList<>()).add(new Hung(e.getValue(), piece(piece), tilde < 0 ? -1 : Integer.parseInt(words[0].substring(tilde + 1))));
		}
		List<GolemGearModel> out = new ArrayList<>();
		sheets.forEach((sheet, parts) -> {
			Map<String, ModelPart> bones = new LinkedHashMap<>();
			for (String bone : BONES) {
				bones.put(bone, new ModelPart(List.of(), parts.getOrDefault(bone, Map.of())));
			}
			boolean game = sheet.startsWith("@");
			Identifier texture = game ? Identifier.withDefaultNamespace("textures/" + GAME.get(sheet.substring(1)) + ".png") : model.texture;
			out.add(new GolemGearModel(new ModelPart(List.of(), bones), hung.get(sheet), golem, texture, sheet.equals(".dye"), game, sheet.equals("@lantern")));
		});
		return out;
	}

	private static int piece(String name) {
		return switch (name) {
			case "helm" -> GolemGear.HELM;
			case "chest" -> GolemGear.CHEST;
			case "shoulders" -> GolemGear.SHOULDERS;
			case "legs" -> GolemGear.LEGS;
			case "weapon" -> GolemGear.WEAPON;
			case "extra" -> GolemGear.EXTRA;
			case "cannon" -> GolemGear.CANNON;
			default -> throw new IllegalStateException("no golem piece " + name);
		};
	}

	private static boolean shows(Hung h, Look look) {
		return look.has(h.piece) && (h.variant < 0 || h.variant == (h.piece == GolemGear.WEAPON ? look.weapon() : look.crest()));
	}

	/** Whether {@code look} has anything on in this texture. */
	boolean worn(Look look) {
		for (Hung h : this.hung) {
			if (shows(h, look)) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void setupAnim(IronGolemRenderState state) {
		resetPose();
		Look look = state.getData(LOOK);
		if (look == null) {
			return;
		}
		PartPose[] kept = state.getData(BODY);
		if (kept == null) {
			IronGolemModel body = this.golem.get();
			body.setupAnim(state);
			pose(body, state);
			kept = store(body);
		} else {
			// (held out by the arm it hangs on, where the arm itself is another mod's to move)
			if (look.raised()) {
				raise(look, false);
			}
		}
		for (int i = 0; i < this.bones.length; i++) {
			this.bones[i].loadPose(kept[i]);
		}
		if (state.getData(BODY) == null) {
			if (look.raised()) {
				raise(look, true);
			}
			float planted = planted(look, state);
			if (planted > 0.0F) {
				for (Hung h : this.hung) {
					if (h.piece == GolemGear.WEAPON) {
						// point down, whatever the arm does
						h.part.xRot += planted * (Mth.PI - LEAN - this.bones[RIGHT_ARM].xRot);
					}
				}
			}
		}
		for (Hung h : this.hung) {
			h.part.visible = shows(h, look);
		}
	}

	/** Its shields before it: kept upright on the arms that bring them up ({@code byArm}), or brought up themselves. */
	private void raise(Look look, boolean byArm) {
		GolemGear.Kind kind = GolemGear.Kind.of(look.set());
		if (kind == null) {
			return;
		}
		for (Hung h : this.hung) {
			if ((h.piece & kind.shields) == 0) {
				continue;
			}
			if (byArm) {
				h.part.xRot -= this.bones[h.piece == GolemGear.EXTRA ? LEFT_ARM : RIGHT_ARM].xRot;
			} else {
				h.part.y += RAISE_UP;
				h.part.z += RAISE_OUT;
			}
		}
	}

	/** How far {@code state}'s golem is into resting on its blade, 0 to 1. */
	private static float planted(Look look, IronGolemRenderState state) {
		if (!look.set().equals(PLANTS) || !look.has(GolemGear.WEAPON) || state.attackTicksRemaining > 0.0F || state.offerFlowerTick > 0) {
			return 0.0F;
		}
		return 1.0F - Mth.clamp(state.walkAnimationSpeed / WALKING, 0.0F, 1.0F);
	}

	/** After an iron golem's body is posed (the body itself, its painted dress, and the copy its gear follows): its arms to its shield or its planted blade. */
	static void pose(Model<?> model, Object state) {
		if (!(model instanceof IronGolemModel body) || !(state instanceof IronGolemRenderState golem)) {
			return;
		}
		Look look = golem.getData(LOOK);
		if (look == null || golem.getData(BODY) != null) {
			return;
		}
		ModelPart right = body.root().getChild(BONES[RIGHT_ARM]), left = body.root().getChild(BONES[LEFT_ARM]);
		GolemGear.Kind kind = GolemGear.Kind.of(look.set());
		if (look.raised() && kind != null && golem.attackTicksRemaining <= 0.0F) {
			if ((kind.shields & look.pieces() & GolemGear.EXTRA) != 0) {
				left.xRot = RAISE;
			}
			if ((kind.shields & look.pieces() & GolemGear.WEAPON) != 0) {
				right.xRot = RAISE;
			}
		}
		float planted = planted(look, golem);
		if (planted > 0.0F) {
			right.xRot = Mth.lerp(planted, right.xRot, PLANT_REACH);
			left.xRot = Mth.lerp(planted, left.xRot, PLANT_REACH);
			right.yRot = -PLANT_IN * planted;
			left.yRot = PLANT_IN * planted;
		}
	}

	private static PartPose[] store(IronGolemModel body) {
		PartPose[] pose = new PartPose[BONES.length];
		for (int i = 0; i < BONES.length; i++) {
			pose[i] = body.root().getChild(BONES[i]).storePose();
		}
		return pose;
	}

	/** Just before the layers: the golem's pose as Entity Model Features animated it ({@code body}), or null when it didn't. */
	static void keepBody(EntityRenderState state, @Nullable IronGolemModel body) {
		if (state.getData(LOOK) != null) {
			state.setData(BODY, body == null ? null : drawn(body));
		}
	}

	/**
	 * {@code body}'s bones, each moved to where its box is drawn. Fresh Animations draws nothing on the arms', head's and left
	 * leg's own bones: both arms and the head hang on the body's, both legs on the right leg's, each in a part of its own that
	 * it moves, so gear on the bones alone stood beside the limbs. A box is known by its size, and of a pair, the left one is
	 * the one further left. A bone whose box isn't drawn anywhere keeps its pose as it is.
	 */
	private static PartPose[] drawn(IronGolemModel body) {
		Matrix4f[] found = new Matrix4f[BONES.length];
		float[] left = new float[BONES.length];
		body.root().visit(new PoseStack(), (pose, path, index, cube) -> {
			for (int i = 0; i < BONES.length; i++) {
				float[] box = BOXES[i];
				if (cube.maxX - cube.minX != box[3] || cube.maxY - cube.minY != box[4] || cube.maxZ - cube.minZ != box[5]) {
					continue;
				}
				float x = pose.pose().transformPosition((cube.minX + cube.maxX) / 32.0F, (cube.minY + cube.maxY) / 32.0F, (cube.minZ + cube.maxZ) / 32.0F,
					new Vector3f()).x;
				if (found[i] == null || i >= RIGHT_ARM && (i % 2 == 0 ? x < left[i] : x > left[i])) {
					left[i] = x;
					found[i] = new Matrix4f(pose.pose()).translate((cube.minX - box[0]) / 16.0F, (cube.minY - box[1]) / 16.0F, (cube.minZ - box[2]) / 16.0F);
				}
			}
		});
		PartPose[] drawn = store(body);
		for (int i = 0; i < drawn.length; i++) {
			if (found[i] != null) {
				Vector3f at = found[i].getTranslation(new Vector3f()).mul(16.0F), scale = found[i].getScale(new Vector3f());
				Vector3f turn = found[i].getNormalizedRotation(new Quaternionf()).getEulerAnglesZYX(new Vector3f());
				drawn[i] = new PartPose(at.x, at.y, at.z, turn.x, turn.y, turn.z, scale.x, scale.y, scale.z);
			}
		}
		return drawn;
	}
}
