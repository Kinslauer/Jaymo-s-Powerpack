package com.jaymoskingdoms.client;

import com.jaymoskingdoms.BioBuilt;
import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageHold;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.313, Andy: "I also want the forms to be drastically different from each other. with the third form becoming the
 * most powerful, and stable ... more akin to Cell from dragon ball ... the first form shouldnt necessarily be larval, but
 * intensely grotesque and with a tail") A Bio-built player's three forms ({@link BioBuilt#form}), each a body of its own
 * over theirs (textures and the parts table from {@code tools/gen_bio_forms.py}, in the palette of their variant: the
 * seamed green, the Brassbound's bronze, the Opaline's pearl). Brassbound grows from a furnace automaton into
 * a siege engine and then a winged seraph. Opaline grows from a mantis into a geode colossus and then a haloed
 * sovereign. The original Seamed progression follows:
 * <ul>
 * <li><b>Imperfect</b> (the first): hunched ({@link #apply}: the head thrust forward and low, the arms hanging forward),
 * a spotted carapace with black chest plates and an orange segmented belly, an insect face with a beak and pink slit
 * eyes, V horns, stubby wing cases, claws, a spine ridge and a growth on one shoulder, a steel bracer on each forearm, and a
 * long segmented tail with a stinger, swaying.</li>
 * <li><b>Semi-Perfect</b> (the second): big and bulked (wider body and arms, and a size up, {@link BioBuilt#SIZE}),
 * black forearms and shins, heavy lips and no nose, a crown of horns, pauldrons; (Andy: "the steel plating ... mostly
 * around the fists and tail") steel gauntlets over the fists and steel plates down a short thick tail.</li>
 * <li><b>Perfect</b> (the third): as tall as the second but sleek, a pale face with purple cheek stripes, the spotted
 * skin under a black chest; (Andy: "no wings, and instead the armor plates") the old steel plating from shoulder to
 * wrist and over the cheekbones, slim steel over the shoulders and the shoulder blades, slim crown horns, and the tail
 * folded away to a steel stinger nub (it unfurls to absorb, {@link BioTailEngulf}).</li>
 * </ul>
 * Down the spine of every form run twelve beads, one in each heritage's colour (their blood in them), lit. Drawn instead
 * of their marks in {@link HeritageLooks}; MCA's face, clothes and hair are left off (the form is all of them), and so are
 * a vanilla skin's hat and sleeves. Under a costume nothing of the body shows, and under a hood no horns.
 */
public final class BioForms {
	/** The palettes, by variant: the first look, the Brassbound, the Opaline. */
	static final String[] PALETTES = {"seamed", "brassbound", "opaline", "hearthwoven", "dreadplate"};
	/** The second form's bulk (body and arms, wide and deep) and how far out its arms sit (model pixels). */
	static final float BULK = 1.14F, BULK_SHOULDER = 0.98F;
	/** The first form's hunch: the head forward and down (pixels), the arms forward (pixels) and swung forward (radians). */
	static final float HUNCH_HEAD_DOWN = 1.2F, HUNCH_HEAD_FORWARD = 1.6F, HUNCH_ARMS_FORWARD = 0.8F, HUNCH_ARMS_SWING = 0.25F;

	/** A form's idle tail: each segment's length (pixels), the first one's thickness, how much each gets thinner, how far it sways (radians), and the bends. */
	record Tail(float length, float thick, float taper, float sway, float[] bends, int u, int v, int[][] sting) {
	}

	/** The tails of the first two forms (the third's is folded away). */
	static final Tail[] TAILS = {
		new Tail(2.8F, 2.6F, 0.93F, 0.12F, new float[] {-0.72F, -0.12F, -0.08F, 0.0F, 0.08F, 0.14F, 0.22F, 0.3F, 0.38F, 0.42F}, 46, 24,
			new int[][] {{0, 35}, {10, 35}}),
		new Tail(2.8F, 3.0F, 0.9F, 0.16F, new float[] {-1.0F, 0.1F, 0.25F, 0.35F, 0.45F, 0.5F, 0.5F}, 42, 16, new int[][] {{0, 24}, {10, 24}}),
		null};
	private static final Tail[][] DESIGN_TAILS = {
		TAILS,
		{
			new Tail(2.8F, 1.8F, 0.96F, 0.09F, new float[] {-0.95F, -0.1F, 0, 0.12F, 0.23F, 0.32F, 0.32F, 0.24F, 0.14F, 0.1F},
				12, 21, new int[][] {{26, 21}, {36, 21}}),
			new Tail(3.2F, 3.2F, 0.95F, 0.1F, new float[] {-0.35F, 0.19F, 0.32F, 0.42F, 0.43F, 0.47F, 0.47F},
				24, 33, new int[][] {{38, 33}, {48, 33}}),
			null
		},
		{
			new Tail(2.9F, 2.1F, 0.95F, 0.14F, new float[] {-0.27F, 0.12F, 0.18F, 0.23F, 0.28F, 0.31F, 0.33F, 0.39F, 0.43F, 0.45F},
				44, 11, new int[][] {{0, 20}, {10, 20}}),
			new Tail(3.1F, 3.4F, 0.94F, 0.09F, new float[] {-0.58F, 0.18F, 0.27F, 0.32F, 0.35F, 0.4F, 0.43F},
				40, 21, new int[][] {{54, 21}, {0, 29}}),
			null
		},
		{null, null, null}, // Hearthwoven only unfurls its tail to feed.
		{null, null, null} // Dreadplate feeds through the gauntlet.
	};
	/** A tail segment's box (pixels, scaled to each tail), where it starts on the body, and the stinger's two boxes. */
	static final float[] SEGMENT = {4.0F, 4.0F, 3.0F}, TAIL_ROOT = {0.0F, 10.5F, 1.8F};
	static final float[][] STING = {{2, 2, 3, -1, -1, 0}, {1, 1, 3, -0.5F, -0.5F, 2.6F}};
	/** How fast the tail sways (radians a tick). */
	static final float SWAY_SPEED = 0.07F;

	/** What a Bio-built player being drawn looks like: their form, palette, and whether the tail is off absorbing. */
	record Shape(int form, int palette, boolean absorbing) {
	}

	public static final RenderStateDataKey<Shape> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:bio_form");
	/** (Andy's tail fighting picks, 2026-12-14) A tail move under way ({@link TailStrikeLook}), or null. */
	static final RenderStateDataKey<float[]> STRIKE = RenderStateDataKey.create(() -> "jaymoskingdoms:bio_tail_strike");

	enum Attach { HEAD, BODY, RIGHT_ARM, LEFT_ARM, RIGHT_LEG, LEFT_LEG, REAR_LEG, SHIN, FOOT }

	/** One box of a part: its place on the parts sheet, its corner and size (pixels). */
	record Box(int u, int v, float x, float y, float z, float w, float h, float d) {
	}

	/** One part of a form: on which bone, its name, the part it hangs from (or none), its pivot and turn, its boxes. */
	record Part(int form, Attach attach, String name, @Nullable String parent, float px, float py, float pz, float rx, float ry, float rz, Box... boxes) {
	}

	private static Box box(int u, int v, float x, float y, float z, float w, float h, float d) {
		return new Box(u, v, x, y, z, w, h, d);
	}

	private static Part part(int form, Attach attach, String name, @Nullable String parent, float px, float py, float pz, float rx, float ry, float rz,
		Box... boxes) {
		return new Part(form, attach, name, parent, px, py, pz, rx, ry, rz, boxes);
	}

	/** Every form's parts ({@code tools/gen_bio_forms.py --java}). */
	static final Part[] PARTS = {
			part(0, Attach.HEAD, "horn_r", null, -2.4F, -7.0F, -1.5F, -0.55F, 0.0F, -0.42F, box(0, 0, -1.0F, -7.0F, -1.0F, 2.0F, 7.0F, 2.0F)),
			part(0, Attach.HEAD, "horn_tip_r", "horn_r", 0.0F, -6.6F, 0.0F, -0.45F, 0.0F, -0.1F, box(8, 0, -0.5F, -6.0F, -0.5F, 1.0F, 6.0F, 1.0F)),
			part(0, Attach.BODY, "wing_r", null, -0.6F, 0.6F, 2.05F, 0.14F, 0.0F, 0.07F, box(12, 0, -4.0F, 0.0F, 0.0F, 4.0F, 11.0F, 1.0F)),
			part(0, Attach.RIGHT_ARM, "claw_r", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(22, 0, -2.6F, 9.5F, -2.4F, 1.0F, 2.0F, 1.0F), box(26, 0, -0.8F, 9.5F, -2.4F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.RIGHT_LEG, "toes_r", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(30, 0, -2.2F, 11.0F, -3.4F, 1.0F, 1.0F, 2.0F), box(36, 0, -0.5F, 11.0F, -3.6F, 1.0F, 1.0F, 2.0F), box(42, 0, 1.2F, 11.0F, -3.4F, 1.0F, 1.0F, 2.0F), box(48, 0, -0.5F, 9.5F, 2.0F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.HEAD, "horn_l", null, 2.4F, -7.0F, -1.5F, -0.55F, 0.0F, 0.42F, box(52, 0, -1.0F, -7.0F, -1.0F, 2.0F, 7.0F, 2.0F)),
			part(0, Attach.HEAD, "horn_tip_l", "horn_l", 0.0F, -6.6F, 0.0F, -0.45F, 0.0F, 0.1F, box(60, 0, -0.5F, -6.0F, -0.5F, 1.0F, 6.0F, 1.0F)),
			part(0, Attach.BODY, "wing_l", null, 0.6F, 0.6F, 2.05F, 0.14F, 0.0F, -0.07F, box(0, 12, 0.0F, 0.0F, 0.0F, 4.0F, 11.0F, 1.0F)),
			part(0, Attach.LEFT_ARM, "claw_l", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(10, 12, 1.6F, 9.5F, -2.4F, 1.0F, 2.0F, 1.0F), box(14, 12, -0.2F, 9.5F, -2.4F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.LEFT_LEG, "toes_l", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(18, 12, -2.2F, 11.0F, -3.4F, 1.0F, 1.0F, 2.0F), box(24, 12, -0.5F, 11.0F, -3.6F, 1.0F, 1.0F, 2.0F), box(30, 12, 1.2F, 11.0F, -3.4F, 1.0F, 1.0F, 2.0F), box(36, 12, -0.5F, 9.5F, 2.0F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.HEAD, "beak", null, 0.0F, -2.6F, -4.0F, 0.28F, 0.0F, 0.0F, box(40, 12, -1.5F, -1.0F, -3.0F, 3.0F, 2.0F, 3.0F), box(52, 12, -1.0F, 1.0F, -2.4F, 2.0F, 1.0F, 2.0F)),
			part(0, Attach.HEAD, "brow", null, 0.0F, -5.4F, -4.0F, 0.0F, 0.0F, 0.0F, box(0, 24, -4.0F, -0.5F, -0.6F, 8.0F, 1.0F, 1.0F)),
			part(0, Attach.BODY, "ridge", null, 0.0F, 0.0F, 2.0F, 0.0F, 0.0F, 0.0F, box(18, 24, -0.5F, 0.8F, 0.0F, 1.0F, 10.0F, 1.0F)),
			part(0, Attach.RIGHT_ARM, "growth", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(22, 24, -3.4F, -3.0F, -1.0F, 3.0F, 2.0F, 3.0F), box(34, 24, -2.8F, -4.4F, 0.2F, 2.0F, 2.0F, 2.0F)),
			part(0, Attach.LEFT_ARM, "spur", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(42, 24, 1.6F, 4.0F, 1.6F, 1.0F, 3.0F, 1.0F)),
			part(1, Attach.HEAD, "crown_r", null, -3.2F, -7.4F, -0.6F, -0.12F, 0.0F, -0.3F, box(0, 0, -1.0F, -6.0F, -1.0F, 2.0F, 6.0F, 2.0F)),
			part(1, Attach.HEAD, "crown_tip_r", "crown_r", 0.0F, -5.6F, 0.0F, 0.05F, 0.0F, 0.42F, box(8, 0, -0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F)),
			part(1, Attach.HEAD, "crown_back_r", null, -2.0F, -7.6F, 2.4F, -0.35F, 0.0F, -0.18F, box(12, 0, -0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F)),
			part(1, Attach.RIGHT_ARM, "pauldron_r", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(16, 0, -3.5F, -2.7F, -2.5F, 5.0F, 3.0F, 5.0F)),
			part(1, Attach.RIGHT_ARM, "gauntlet_r", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(36, 0, -3.5F, 7.5F, -2.5F, 5.0F, 3.0F, 5.0F), box(0, 8, -3.0F, 9.6F, -2.9F, 4.0F, 2.0F, 1.0F)),
			part(1, Attach.HEAD, "crown_l", null, 3.2F, -7.4F, -0.6F, -0.12F, 0.0F, 0.3F, box(10, 8, -1.0F, -6.0F, -1.0F, 2.0F, 6.0F, 2.0F)),
			part(1, Attach.HEAD, "crown_tip_l", "crown_l", 0.0F, -5.6F, 0.0F, 0.05F, 0.0F, -0.42F, box(18, 8, -0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F)),
			part(1, Attach.HEAD, "crown_back_l", null, 2.0F, -7.6F, 2.4F, -0.35F, 0.0F, 0.18F, box(22, 8, -0.5F, -4.0F, -0.5F, 1.0F, 4.0F, 1.0F)),
			part(1, Attach.LEFT_ARM, "pauldron_l", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(26, 8, -1.5F, -2.7F, -2.5F, 5.0F, 3.0F, 5.0F)),
			part(1, Attach.LEFT_ARM, "gauntlet_l", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 16, -1.5F, 7.5F, -2.5F, 5.0F, 3.0F, 5.0F), box(20, 16, -1.0F, 9.6F, -2.9F, 4.0F, 2.0F, 1.0F)),
			part(1, Attach.HEAD, "ball", null, 0.0F, -7.6F, -4.0F, 0.0F, 0.0F, 0.0F, box(30, 16, -1.0F, -0.4F, -0.7F, 2.0F, 2.0F, 1.0F)),
			part(1, Attach.BODY, "ridge", null, 0.0F, 0.0F, 2.0F, 0.0F, 0.0F, 0.0F, box(36, 16, -1.0F, 0.5F, 0.0F, 2.0F, 6.0F, 1.0F)),
			part(2, Attach.HEAD, "crown_r", null, -3.3F, -7.4F, -0.4F, -0.1F, 0.0F, -0.22F, box(0, 0, -0.5F, -6.0F, -0.5F, 1.0F, 6.0F, 1.0F)),
			part(2, Attach.HEAD, "crown_tip_r", "crown_r", 0.0F, -5.6F, 0.0F, 0.05F, 0.0F, 0.38F, box(4, 0, -0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F)),
			part(2, Attach.HEAD, "crown_back_r", null, -1.8F, -7.6F, 2.6F, -0.3F, 0.0F, -0.15F, box(8, 0, -0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F)),
			part(2, Attach.RIGHT_ARM, "shoulder_r", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, -0.12F, box(12, 0, -3.5F, -2.4F, -2.5F, 5.0F, 2.0F, 5.0F)),
			part(2, Attach.BODY, "blade_r", null, -2.5F, 1.0F, 2.0F, 0.06F, 0.0F, 0.0F, box(32, 0, -1.5F, 0.0F, 0.0F, 3.0F, 7.0F, 1.0F)),
			part(2, Attach.HEAD, "crown_l", null, 3.3F, -7.4F, -0.4F, -0.1F, 0.0F, 0.22F, box(40, 0, -0.5F, -6.0F, -0.5F, 1.0F, 6.0F, 1.0F)),
			part(2, Attach.HEAD, "crown_tip_l", "crown_l", 0.0F, -5.6F, 0.0F, 0.05F, 0.0F, -0.38F, box(44, 0, -0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F)),
			part(2, Attach.HEAD, "crown_back_l", null, 1.8F, -7.6F, 2.6F, -0.3F, 0.0F, 0.15F, box(48, 0, -0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F)),
			part(2, Attach.LEFT_ARM, "shoulder_l", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.12F, box(0, 8, -1.5F, -2.4F, -2.5F, 5.0F, 2.0F, 5.0F)),
			part(2, Attach.BODY, "blade_l", null, 2.5F, 1.0F, 2.0F, 0.06F, 0.0F, 0.0F, box(20, 8, -1.5F, 0.0F, 0.0F, 3.0F, 7.0F, 1.0F)),
			part(2, Attach.HEAD, "ball", null, 0.0F, -7.6F, -4.0F, 0.0F, 0.0F, 0.0F, box(28, 8, -1.0F, -0.4F, -0.7F, 2.0F, 2.0F, 1.0F)),
			part(2, Attach.BODY, "stinger", null, 0.0F, 9.5F, 2.0F, 0.5F, 0.0F, 0.0F, box(34, 8, -1.0F, -1.0F, 0.0F, 2.0F, 2.0F, 2.0F), box(42, 8, -0.5F, -0.5F, 1.8F, 1.0F, 1.0F, 2.0F))
	};

	// Generated by gen_bio_forms.py --java along with the matching parts sheets.
	private static final Part[] BRASSBOUND = {
			part(0, Attach.BODY, "body_strand", null, 0.0F, 0.0F, 2.2F, 0.0F, 0.0F, 0.0F, box(0, 0, -0.5F, 0.0F, 0.0F, 1.0F, 10.0F, 1.0F)),
			part(0, Attach.HEAD, "head_stack", null, -2.7F, -7.0F, 0.0F, 0.0F, 0.0F, -0.28F, box(4, 0, -1.0F, -6.0F, -1.0F, 2.0F, 6.0F, 2.0F), box(12, 0, -1.5F, -7.0F, -1.5F, 3.0F, 1.0F, 3.0F)),
			part(0, Attach.HEAD, "head_key", null, 4.0F, -4.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(24, 0, 0.0F, 0.0F, -0.5F, 2.0F, 1.0F, 1.0F), box(30, 0, 2.0F, -1.0F, -0.5F, 1.0F, 3.0F, 1.0F), box(34, 0, 2.0F, -2.0F, -1.5F, 1.0F, 1.0F, 3.0F), box(42, 0, 2.0F, 2.0F, -1.5F, 1.0F, 1.0F, 3.0F)),
			part(0, Attach.HEAD, "head_lens", null, 0.0F, -4.0F, -4.0F, 0.0F, 0.0F, 0.0F, box(50, 0, -2.0F, -1.0F, -1.0F, 4.0F, 3.0F, 1.0F)),
			part(0, Attach.BODY, "body_turbine", null, 1.9F, 4.0F, 2.0F, 0.0F, 0.0F, 0.0F, box(0, 11, -2.5F, -3.0F, 0.0F, 5.0F, 6.0F, 3.0F), box(16, 11, -2.5F, -2.5F, 3.0F, 5.0F, 5.0F, 1.0F)),
			part(0, Attach.RIGHT_ARM, "rarm_hammer", null, -1.0F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(28, 11, -2.5F, 0.0F, -2.5F, 5.0F, 5.0F, 5.0F), box(48, 11, -2.0F, 5.0F, -2.0F, 4.0F, 2.0F, 4.0F)),
			part(0, Attach.LEFT_ARM, "larm_pincer", null, 1.0F, 9.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 21, -2.0F, 0.0F, -1.0F, 1.0F, 4.0F, 2.0F), box(6, 21, 1.0F, 0.0F, -1.0F, 1.0F, 3.0F, 2.0F)),
			// tail segment uv 12,21; stinger [(26, 21), (36, 21)]
			part(1, Attach.BODY, "body_strand", null, 0.0F, 0.0F, 2.2F, 0.0F, 0.0F, 0.0F, box(0, 0, -0.5F, 0.0F, 0.0F, 1.0F, 10.0F, 1.0F)),
			part(1, Attach.HEAD, "head_hood", null, 0.0F, -7.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(4, 0, -4.5F, -1.5F, -4.5F, 9.0F, 2.0F, 9.0F), box(40, 0, -4.0F, 0.5F, -5.0F, 8.0F, 1.0F, 2.0F)),
			part(1, Attach.RIGHT_ARM, "rarm_mortar", null, -1.0F, -2.0F, 0.0F, -0.24F, 0.0F, -0.32F, box(0, 11, -1.5F, -4.0F, -1.5F, 3.0F, 5.0F, 3.0F), box(12, 11, -2.0F, -5.0F, -2.0F, 4.0F, 1.0F, 4.0F)),
			part(1, Attach.RIGHT_ARM, "rarm_gauntlet", null, -1.0F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(28, 11, -2.5F, 0.0F, -2.5F, 5.0F, 5.0F, 5.0F), box(48, 11, -3.5F, 0.0F, -2.5F, 1.0F, 5.0F, 5.0F)),
			part(1, Attach.BODY, "body_boilerrarm", null, -2.3F, 0.0F, 2.0F, 0.0F, 0.0F, 0.0F, box(0, 21, -1.5F, 0.0F, 0.0F, 3.0F, 9.0F, 3.0F)),
			part(1, Attach.LEFT_ARM, "larm_mortar", null, 1.0F, -2.0F, 0.0F, -0.24F, 0.0F, 0.32F, box(12, 21, -1.5F, -4.0F, -1.5F, 3.0F, 5.0F, 3.0F), box(24, 21, -2.0F, -5.0F, -2.0F, 4.0F, 1.0F, 4.0F)),
			part(1, Attach.LEFT_ARM, "larm_gauntlet", null, 1.0F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(40, 21, -2.5F, 0.0F, -2.5F, 5.0F, 5.0F, 5.0F), box(0, 33, 2.5F, 0.0F, -2.5F, 1.0F, 5.0F, 5.0F)),
			part(1, Attach.BODY, "body_boilerlarm", null, 2.3F, 0.0F, 2.0F, 0.0F, 0.0F, 0.0F, box(12, 33, -1.5F, 0.0F, 0.0F, 3.0F, 9.0F, 3.0F)),
			// tail segment uv 24,33; stinger [(38, 33), (48, 33)]
			part(2, Attach.BODY, "body_strand", null, 0.0F, 0.0F, 2.2F, 0.0F, 0.0F, 0.0F, box(0, 0, -0.5F, 0.0F, 0.0F, 1.0F, 10.0F, 1.0F)),
			part(2, Attach.HEAD, "head_diadem", null, 0.0F, -7.0F, -4.0F, 0.0F, 0.0F, 0.0F, box(4, 0, -4.0F, -1.0F, -0.7F, 8.0F, 1.0F, 1.0F), box(22, 0, -1.0F, -2.0F, -1.2F, 2.0F, 2.0F, 1.0F)),
			part(2, Attach.HEAD, "head_zenith", null, 0.0F, -8.0F, -3.5F, 0.0F, 0.0F, 0.0F, box(28, 0, -1.0F, -3.0F, -0.5F, 2.0F, 3.0F, 1.0F), box(34, 0, -0.5F, -5.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(2, Attach.BODY, "body_folded", null, 0.0F, 10.0F, 2.0F, 0.26F, 0.0F, 0.0F, box(38, 0, -1.5F, -1.0F, 0.0F, 3.0F, 3.0F, 2.0F), box(48, 0, -0.5F, 2.0F, 0.5F, 1.0F, 3.0F, 1.0F)),
			part(2, Attach.HEAD, "head_sunrarm", null, -2.0F, -7.0F, -3.5F, 0.0F, 0.0F, -0.65F, box(52, 0, -1.0F, -3.0F, -0.5F, 2.0F, 3.0F, 1.0F), box(58, 0, -0.5F, -5.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(2, Attach.BODY, "body_pinionrarm", null, -2.0F, 4.0F, 3.8F, -0.28F, 0.0F, -0.91F, box(0, 11, -1.5F, -12.0F, -0.5F, 3.0F, 12.0F, 1.0F), box(8, 11, -0.5F, -14.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(2, Attach.BODY, "body_vanerarm", null, -2.0F, 5.0F, 3.4F, -0.34F, 0.0F, -1.97F, box(12, 11, -1.0F, -10.0F, -0.5F, 2.0F, 10.0F, 1.0F), box(18, 11, -0.5F, -12.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(2, Attach.RIGHT_ARM, "rarm_blade", null, -3.0F, 9.0F, 0.0F, -0.24F, 0.0F, -0.37F, box(22, 11, -0.5F, -5.0F, -0.5F, 1.0F, 5.0F, 1.0F), box(26, 11, -0.5F, -7.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(2, Attach.HEAD, "head_sunlarm", null, 2.0F, -7.0F, -3.5F, 0.0F, 0.0F, 0.65F, box(30, 11, -1.0F, -3.0F, -0.5F, 2.0F, 3.0F, 1.0F), box(36, 11, -0.5F, -5.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(2, Attach.BODY, "body_pinionlarm", null, 2.0F, 4.0F, 3.8F, -0.28F, 0.0F, 0.91F, box(40, 11, -1.5F, -12.0F, -0.5F, 3.0F, 12.0F, 1.0F), box(48, 11, -0.5F, -14.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(2, Attach.BODY, "body_vanelarm", null, 2.0F, 5.0F, 3.4F, -0.34F, 0.0F, 1.97F, box(52, 11, -1.0F, -10.0F, -0.5F, 2.0F, 10.0F, 1.0F), box(58, 11, -0.5F, -12.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(2, Attach.LEFT_ARM, "larm_blade", null, 3.0F, 9.0F, 0.0F, -0.24F, 0.0F, 0.37F, box(0, 24, -0.5F, -5.0F, -0.5F, 1.0F, 5.0F, 1.0F), box(4, 24, -0.5F, -7.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
	};
	private static final Part[] OPALINE = {
			part(0, Attach.BODY, "body_strand", null, 0.0F, 0.0F, 2.2F, 0.0F, 0.0F, 0.0F, box(0, 0, -0.5F, 0.0F, 0.0F, 1.0F, 10.0F, 1.0F)),
			part(0, Attach.HEAD, "head_crest", null, 2.0F, -7.0F, 0.0F, -0.22F, 0.0F, 0.35F, box(4, 0, -1.0F, -5.0F, -0.5F, 2.0F, 5.0F, 1.0F), box(10, 0, -0.5F, -7.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.HEAD, "head_shard", null, -2.0F, -7.0F, 1.0F, 0.0F, 0.0F, -0.45F, box(14, 0, -1.0F, -2.0F, -0.5F, 2.0F, 2.0F, 1.0F), box(20, 0, -0.5F, -4.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.HEAD, "head_brow", null, 0.0F, -6.0F, -4.0F, 0.0F, 0.0F, 0.0F, box(24, 0, -4.0F, -1.0F, -0.7F, 8.0F, 1.0F, 1.0F)),
			part(0, Attach.BODY, "body_spirerarm", null, -1.0F, 5.0F, 3.7F, -0.32F, 0.0F, -0.72F, box(42, 0, -1.0F, -8.0F, -0.5F, 2.0F, 8.0F, 1.0F), box(48, 0, -0.5F, -10.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.BODY, "body_prismrarm", null, -1.0F, 7.0F, 3.6F, -0.38F, 0.0F, -1.37F, box(52, 0, -1.0F, -6.0F, -0.5F, 2.0F, 6.0F, 1.0F), box(58, 0, -0.5F, -8.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.HEAD, "head_fangrarm", null, -3.0F, -3.0F, -4.0F, -0.42F, 0.0F, -0.36F, box(0, 11, -0.5F, 0.0F, -1.0F, 1.0F, 3.0F, 1.0F)),
			part(0, Attach.RIGHT_ARM, "rarm_blade", null, -3.0F, 9.0F, 0.0F, -0.24F, 0.0F, -0.37F, box(4, 11, -0.5F, -5.0F, -0.5F, 1.0F, 5.0F, 1.0F), box(8, 11, -0.5F, -7.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.BODY, "body_spirelarm", null, 1.0F, 5.0F, 3.7F, -0.32F, 0.0F, 0.72F, box(12, 11, -1.0F, -8.0F, -0.5F, 2.0F, 8.0F, 1.0F), box(18, 11, -0.5F, -10.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.BODY, "body_prismlarm", null, 1.0F, 7.0F, 3.6F, -0.38F, 0.0F, 1.37F, box(22, 11, -1.0F, -6.0F, -0.5F, 2.0F, 6.0F, 1.0F), box(28, 11, -0.5F, -8.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(0, Attach.HEAD, "head_fanglarm", null, 3.0F, -3.0F, -4.0F, -0.42F, 0.0F, 0.36F, box(32, 11, -0.5F, 0.0F, -1.0F, 1.0F, 3.0F, 1.0F)),
			part(0, Attach.LEFT_ARM, "larm_blade", null, 3.0F, 9.0F, 0.0F, -0.24F, 0.0F, 0.37F, box(36, 11, -0.5F, -5.0F, -0.5F, 1.0F, 5.0F, 1.0F), box(40, 11, -0.5F, -7.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			// tail segment uv 44,11; stinger [(0, 20), (10, 20)]
			part(1, Attach.BODY, "body_strand", null, 0.0F, 0.0F, 2.2F, 0.0F, 0.0F, 0.0F, box(0, 0, -0.5F, 0.0F, 0.0F, 1.0F, 10.0F, 1.0F)),
			part(1, Attach.HEAD, "head_crest", null, 2.0F, -7.0F, 0.0F, -0.22F, 0.0F, 0.35F, box(4, 0, -1.5F, -6.0F, -0.5F, 3.0F, 6.0F, 1.0F), box(12, 0, -0.5F, -8.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(1, Attach.HEAD, "head_shard", null, -2.0F, -7.0F, 1.0F, 0.0F, 0.0F, -0.45F, box(16, 0, -1.0F, -2.0F, -0.5F, 2.0F, 2.0F, 1.0F), box(22, 0, -0.5F, -4.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(1, Attach.HEAD, "head_brow", null, 0.0F, -6.0F, -4.0F, 0.0F, 0.0F, 0.0F, box(26, 0, -4.0F, -1.0F, -0.7F, 8.0F, 1.0F, 1.0F)),
			part(1, Attach.HEAD, "head_jaw", null, 0.0F, -1.0F, -4.0F, 0.0F, 0.0F, 0.0F, box(44, 0, -3.0F, -1.0F, -0.6F, 6.0F, 2.0F, 1.0F)),
			part(1, Attach.BODY, "body_spirerarm", null, -1.0F, 5.0F, 3.7F, -0.32F, 0.0F, -0.72F, box(0, 11, -1.5F, -9.0F, -0.5F, 3.0F, 9.0F, 1.0F), box(8, 11, -0.5F, -11.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(1, Attach.BODY, "body_prismrarm", null, -1.0F, 7.0F, 3.6F, -0.38F, 0.0F, -1.37F, box(12, 11, -1.0F, -7.0F, -0.5F, 2.0F, 7.0F, 1.0F), box(18, 11, -0.5F, -9.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(1, Attach.RIGHT_ARM, "rarm_bracer", null, -1.0F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(22, 11, -2.5F, 0.0F, -2.5F, 5.0F, 5.0F, 5.0F)),
			part(1, Attach.BODY, "body_spirelarm", null, 1.0F, 5.0F, 3.7F, -0.32F, 0.0F, 0.72F, box(42, 11, -1.5F, -9.0F, -0.5F, 3.0F, 9.0F, 1.0F), box(50, 11, -0.5F, -11.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(1, Attach.BODY, "body_prismlarm", null, 1.0F, 7.0F, 3.6F, -0.38F, 0.0F, 1.37F, box(54, 11, -1.0F, -7.0F, -0.5F, 2.0F, 7.0F, 1.0F), box(60, 11, -0.5F, -9.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(1, Attach.LEFT_ARM, "larm_geode", null, 1.0F, -2.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 21, -3.0F, -1.0F, -3.0F, 6.0F, 2.0F, 6.0F), box(24, 21, -2.0F, -3.0F, -2.0F, 4.0F, 2.0F, 4.0F)),
			// tail segment uv 40,21; stinger [(54, 21), (0, 29)]
			part(2, Attach.BODY, "body_strand", null, 0.0F, 0.0F, 2.2F, 0.0F, 0.0F, 0.0F, box(0, 0, -0.5F, 0.0F, 0.0F, 1.0F, 10.0F, 1.0F)),
			part(2, Attach.HEAD, "head_halorarm-1", null, -3.5F, -9.5F, 4.8F, 0.0F, 0.0F, 0.785F, box(4, 0, -0.5F, -5.0F, -0.5F, 1.0F, 10.0F, 1.0F)),
			part(2, Attach.HEAD, "head_halorarm1", null, -3.5F, -2.5F, 4.8F, 0.0F, 0.0F, -0.785F, box(8, 0, -0.5F, -5.0F, -0.5F, 1.0F, 10.0F, 1.0F)),
			part(2, Attach.BODY, "body_rootrarm", null, -0.75F, 10.0F, 2.6F, 0.0F, 0.0F, -0.18F, box(12, 0, -0.5F, -8.0F, -0.5F, 1.0F, 9.0F, 1.0F), box(16, 0, -1.0F, -8.0F, -1.0F, 2.0F, 2.0F, 2.0F)),
			part(2, Attach.RIGHT_ARM, "rarm_collar", null, -1.0F, -2.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(24, 0, -2.5F, -1.0F, -2.5F, 5.0F, 2.0F, 5.0F)),
			part(2, Attach.RIGHT_ARM, "rarm_blade", null, -3.0F, 9.0F, 0.0F, -0.24F, 0.0F, -0.37F, box(44, 0, -0.5F, -5.0F, -0.5F, 1.0F, 5.0F, 1.0F), box(48, 0, -0.5F, -7.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
			part(2, Attach.HEAD, "head_halolarm-1", null, 3.5F, -9.5F, 4.8F, 0.0F, 0.0F, -0.785F, box(52, 0, -0.5F, -5.0F, -0.5F, 1.0F, 10.0F, 1.0F)),
			part(2, Attach.HEAD, "head_halolarm1", null, 3.5F, -2.5F, 4.8F, 0.0F, 0.0F, 0.785F, box(56, 0, -0.5F, -5.0F, -0.5F, 1.0F, 10.0F, 1.0F)),
			part(2, Attach.BODY, "body_rootlarm", null, 0.75F, 10.0F, 2.6F, 0.0F, 0.0F, 0.18F, box(60, 0, -0.5F, -8.0F, -0.5F, 1.0F, 9.0F, 1.0F), box(0, 11, -1.0F, -8.0F, -1.0F, 2.0F, 2.0F, 2.0F)),
			part(2, Attach.LEFT_ARM, "larm_collar", null, 1.0F, -2.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(8, 11, -2.5F, -1.0F, -2.5F, 5.0F, 2.0F, 5.0F)),
			part(2, Attach.LEFT_ARM, "larm_blade", null, 3.0F, 9.0F, 0.0F, -0.24F, 0.0F, 0.37F, box(28, 11, -0.5F, -5.0F, -0.5F, 1.0F, 5.0F, 1.0F), box(32, 11, -0.5F, -7.0F, -0.5F, 1.0F, 2.0F, 1.0F)),
	};
	private static final Part[] HEARTHWOVEN = {
			part(0, Attach.HEAD, "temple", null, -4.0F, -4.0F, -2.0F, 0.0F, 0.0F, 0.0F, box(0, 0, -0.7F, -2.0F, -1.0F, 1.0F, 4.0F, 3.0F)),
			part(0, Attach.RIGHT_ARM, "socket", null, -1.0F, -2.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(8, 0, -2.5F, -0.6F, -2.5F, 5.0F, 3.0F, 5.0F)),
			part(0, Attach.BODY, "vertebrae", null, 0.0F, 1.0F, 2.0F, 0.0F, 0.0F, 0.0F, box(28, 0, -1.0F, 0.0F, 0.0F, 2.0F, 8.0F, 1.0F)),
			part(0, Attach.RIGHT_ARM, "cuff", null, -1.0F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(34, 0, -2.5F, 0.0F, -2.5F, 5.0F, 2.0F, 5.0F)),
			part(1, Attach.RIGHT_ARM, "cuff", null, -1.0F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 0, -2.5F, 0.0F, -2.5F, 5.0F, 2.0F, 5.0F)),
	};
	private static final Part[] DREADPLATE = {
			part(0, Attach.REAR_LEG, "rear_thigh", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 0, -2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F)),
			part(0, Attach.SHIN, "knee_and_shin", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(16, 0, -3.0F, -1.0F, -3.0F, 6.0F, 2.0F, 6.0F), box(40, 0, -1.5F, 0.0F, -1.5F, 3.0F, 7.0F, 3.0F), box(52, 0, -0.5F, 1.0F, 1.75F, 1.0F, 5.0F, 1.0F)),
			part(0, Attach.FOOT, "shoe", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 16, -3.0F, -1.0F, -4.0F, 6.0F, 2.0F, 7.0F)),
			part(0, Attach.BODY, "yoke", null, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(26, 16, -5.5F, 0.0F, -0.5F, 11.0F, 1.0F, 1.0F), box(50, 16, -3.0F, 9.6F, -0.5F, 6.0F, 1.0F, 1.0F)),
			part(0, Attach.BODY, "cell", null, 0.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 25, -1.5F, 0.0F, -1.5F, 3.0F, 4.0F, 3.0F)),
			part(0, Attach.BODY, "rleg_rail", null, -2.35F, 10.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(12, 25, -0.5F, 0.0F, -3.5F, 1.0F, 2.0F, 7.0F)),
			part(0, Attach.BODY, "rarm_rib", null, -3.5F, 1.5F, 0.0F, 0.0F, 0.0F, -0.35F, box(28, 25, -0.5F, 0.0F, -0.5F, 1.0F, 6.0F, 1.0F)),
			part(0, Attach.RIGHT_ARM, "rarm_pins", null, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(16, 0, -3.0F, -1.5F, -3.0F, 6.0F, 2.0F, 6.0F), box(32, 25, -2.5F, 3.0F, -2.5F, 5.0F, 1.0F, 5.0F), box(16, 0, -3.0F, 7.9F, -3.0F, 6.0F, 2.0F, 6.0F), box(52, 25, -3.5F, 0.0F, -0.5F, 1.0F, 8.0F, 1.0F)),
			part(0, Attach.BODY, "lleg_rail", null, 2.35F, 10.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(12, 25, -0.5F, 0.0F, -3.5F, 1.0F, 2.0F, 7.0F)),
			part(0, Attach.BODY, "larm_rib", null, 3.5F, 1.5F, 0.0F, 0.0F, 0.0F, 0.35F, box(28, 25, -0.5F, 0.0F, -0.5F, 1.0F, 6.0F, 1.0F)),
			part(0, Attach.LEFT_ARM, "larm_pins", null, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(16, 0, -3.0F, -1.5F, -3.0F, 6.0F, 2.0F, 6.0F), box(32, 25, -2.5F, 3.0F, -2.5F, 5.0F, 1.0F, 5.0F), box(16, 0, -3.0F, 7.9F, -3.0F, 6.0F, 2.0F, 6.0F), box(52, 25, 2.5F, 0.0F, -0.5F, 1.0F, 8.0F, 1.0F)),
			part(1, Attach.REAR_LEG, "rear_thigh", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 0, -2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F)),
			part(1, Attach.SHIN, "knee_and_shin", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(16, 0, -3.0F, -1.0F, -3.0F, 6.0F, 2.0F, 6.0F), box(40, 0, -1.5F, 0.0F, -1.5F, 3.0F, 7.0F, 3.0F), box(52, 0, -0.5F, 1.0F, 1.75F, 1.0F, 5.0F, 1.0F), box(0, 16, -2.0F, 1.0F, -2.25F, 4.0F, 5.0F, 1.0F)),
			part(1, Attach.FOOT, "shoe", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(10, 16, -3.0F, -1.0F, -4.0F, 6.0F, 2.0F, 7.0F)),
			part(1, Attach.BODY, "rleg_rail", null, -2.35F, 10.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(36, 16, -0.5F, 0.0F, -3.5F, 1.0F, 2.0F, 7.0F)),
			part(1, Attach.RIGHT_ARM, "rarm_pins", null, -1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(16, 0, -3.0F, -1.5F, -3.0F, 6.0F, 2.0F, 6.0F), box(0, 25, -2.5F, 3.0F, -2.5F, 5.0F, 1.0F, 5.0F), box(16, 0, -3.0F, 7.9F, -3.0F, 6.0F, 2.0F, 6.0F), box(20, 25, -3.5F, 0.0F, -0.5F, 1.0F, 8.0F, 1.0F)),
			part(1, Attach.RIGHT_ARM, "rarm_cap", null, -1.0F, -1.5F, 0.0F, 0.0F, 0.0F, -0.18F, box(24, 25, -4.0F, -1.0F, -3.5F, 8.0F, 2.0F, 7.0F)),
			part(1, Attach.RIGHT_ARM, "rarm_cuff", null, -1.0F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 34, -3.0F, 0.0F, -2.5F, 6.0F, 4.0F, 5.0F)),
			part(1, Attach.BODY, "lleg_rail", null, 2.35F, 10.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(36, 16, -0.5F, 0.0F, -3.5F, 1.0F, 2.0F, 7.0F)),
			part(1, Attach.LEFT_ARM, "larm_pins", null, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(16, 0, -3.0F, -1.5F, -3.0F, 6.0F, 2.0F, 6.0F), box(0, 25, -2.5F, 3.0F, -2.5F, 5.0F, 1.0F, 5.0F), box(16, 0, -3.0F, 7.9F, -3.0F, 6.0F, 2.0F, 6.0F), box(20, 25, 2.5F, 0.0F, -0.5F, 1.0F, 8.0F, 1.0F)),
			part(1, Attach.LEFT_ARM, "larm_cap", null, 1.0F, -1.5F, 0.0F, 0.0F, 0.0F, 0.18F, box(24, 25, -4.0F, -1.0F, -3.5F, 8.0F, 2.0F, 7.0F)),
			part(1, Attach.LEFT_ARM, "larm_cuff", null, 1.0F, 5.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 34, -3.0F, 0.0F, -2.5F, 6.0F, 4.0F, 5.0F)),
			part(1, Attach.BODY, "breastplate", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(22, 34, -5.0F, 0.0F, -3.0F, 10.0F, 2.0F, 6.0F), box(54, 34, -1.5F, 2.0F, -3.5F, 3.0F, 4.0F, 1.0F), box(0, 43, -5.0F, 8.0F, -3.0F, 10.0F, 2.0F, 6.0F)),
			part(1, Attach.BODY, "backplate", null, 0.0F, 1.0F, 2.0F, 0.0F, 0.0F, 0.0F, box(32, 43, -4.0F, 0.0F, 0.5F, 8.0F, 6.0F, 2.0F)),
			part(1, Attach.BODY, "cell", null, 0.0F, 2.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(52, 43, -1.5F, 0.0F, -1.5F, 3.0F, 4.0F, 3.0F)),
			part(1, Attach.BODY, "rarm_rib", null, -5.5F, 1.5F, 0.0F, 0.0F, 0.0F, -0.35F, box(0, 51, -0.5F, 0.0F, -0.5F, 1.0F, 6.0F, 1.0F)),
			part(1, Attach.BODY, "rarm_shield", null, -3.4F, 1.5F, -2.8F, 0.0F, 0.0F, -0.16F, box(4, 51, -2.0F, 0.0F, -1.0F, 4.0F, 5.0F, 2.0F)),
			part(1, Attach.BODY, "larm_rib", null, 5.5F, 1.5F, 0.0F, 0.0F, 0.0F, 0.35F, box(0, 51, -0.5F, 0.0F, -0.5F, 1.0F, 6.0F, 1.0F)),
			part(1, Attach.BODY, "larm_shield", null, 3.4F, 1.5F, -2.8F, 0.0F, 0.0F, 0.16F, box(4, 51, -2.0F, 0.0F, -1.0F, 4.0F, 5.0F, 2.0F)),
			part(1, Attach.BODY, "rarm_hump", null, -3.0F, 0.0F, 2.6F, 0.26F, 0.0F, 0.28F, box(4, 51, -2.0F, -2.0F, -1.0F, 4.0F, 5.0F, 2.0F), box(4, 51, -2.0F, -0.5F, 0.8F, 4.0F, 5.0F, 2.0F)),
			part(1, Attach.BODY, "larm_hump", null, 3.0F, 0.0F, 2.6F, 0.26F, 0.0F, -0.28F, box(4, 51, -2.0F, -2.0F, -1.0F, 4.0F, 5.0F, 2.0F), box(4, 51, -2.0F, -0.5F, 0.8F, 4.0F, 5.0F, 2.0F)),
			part(1, Attach.HEAD, "rarm_jaw", null, -2.8F, -1.3F, -4.1F, 0.0F, 0.0F, -0.35F, box(16, 51, -1.0F, -1.0F, -1.4F, 2.0F, 3.0F, 2.0F), box(24, 51, -0.5F, -2.5F, -2.0F, 1.0F, 3.0F, 1.0F)),
			part(1, Attach.HEAD, "larm_jaw", null, 2.8F, -1.3F, -4.1F, 0.0F, 0.0F, 0.35F, box(16, 51, -1.0F, -1.0F, -1.4F, 2.0F, 3.0F, 2.0F), box(24, 51, -0.5F, -2.5F, -2.0F, 1.0F, 3.0F, 1.0F)),
			part(1, Attach.RIGHT_ARM, "rarm_knuckles", null, -1.0F, 8.0F, -2.0F, 0.0F, 0.0F, 0.0F, box(28, 51, -2.5F, 0.0F, -1.5F, 5.0F, 2.0F, 2.0F)),
			part(1, Attach.LEFT_ARM, "larm_knuckles", null, 1.0F, 8.0F, -2.0F, 0.0F, 0.0F, 0.0F, box(28, 51, -2.5F, 0.0F, -1.5F, 5.0F, 2.0F, 2.0F)),
			part(1, Attach.HEAD, "visor", null, 0.0F, -6.0F, -4.0F, 0.0F, 0.0F, 0.0F, box(42, 51, -4.5F, 0.0F, -1.0F, 9.0F, 1.0F, 2.0F)),
			part(1, Attach.BODY, "yoke", null, 0.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 58, -7.0F, 0.0F, -0.5F, 14.0F, 1.0F, 1.0F), box(30, 58, -3.0F, 9.6F, -0.5F, 6.0F, 1.0F, 1.0F)),
			part(2, Attach.REAR_LEG, "rear_thigh", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 0, -2.0F, 0.0F, -2.0F, 4.0F, 12.0F, 4.0F)),
			part(2, Attach.BODY, "rarm_train", null, -2.3F, 1.0F, 4.3F, 0.34F, 0.0F, 0.13F, box(16, 0, -2.0F, 0.0F, 0.0F, 4.0F, 14.0F, 1.0F)),
			part(2, Attach.BODY, "larm_train", null, 2.3F, 1.0F, 4.3F, 0.34F, 0.0F, -0.13F, box(16, 0, -2.0F, 0.0F, 0.0F, 4.0F, 14.0F, 1.0F)),
			part(2, Attach.BODY, "rarm_tasset", null, -3.7F, 9.0F, 0.0F, 0.0F, 0.0F, 0.18F, box(26, 0, -0.5F, 0.0F, -2.5F, 1.0F, 8.0F, 5.0F)),
			part(2, Attach.BODY, "larm_tasset", null, 3.7F, 9.0F, 0.0F, 0.0F, 0.0F, -0.18F, box(26, 0, -0.5F, 0.0F, -2.5F, 1.0F, 8.0F, 5.0F)),
			part(2, Attach.RIGHT_ARM, "rarm_fist", null, -1.0F, 4.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(38, 0, -2.5F, 0.0F, -2.5F, 5.0F, 6.0F, 5.0F)),
			part(2, Attach.LEFT_ARM, "larm_fist", null, 1.0F, 4.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(38, 0, -2.5F, 0.0F, -2.5F, 5.0F, 6.0F, 5.0F)),
			part(2, Attach.SHIN, "knee_and_shin", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 16, -2.5F, -1.0F, -2.5F, 5.0F, 2.0F, 5.0F), box(20, 16, -1.5F, 0.0F, -1.5F, 3.0F, 7.0F, 3.0F), box(32, 16, -0.5F, 1.0F, 1.75F, 1.0F, 5.0F, 1.0F), box(36, 16, -2.0F, 1.0F, -2.25F, 4.0F, 5.0F, 1.0F)),
			part(2, Attach.BODY, "reactor", null, 0.0F, 1.0F, 2.0F, 0.0F, 0.0F, 0.0F, box(46, 16, -2.0F, 0.0F, 0.0F, 4.0F, 8.0F, 2.0F)),
			part(2, Attach.HEAD, "rarm_crest", null, -3.8F, -6.0F, 2.0F, -0.38F, 0.0F, -0.22F, box(0, 26, -0.5F, -5.0F, -1.5F, 1.0F, 6.0F, 3.0F)),
			part(2, Attach.RIGHT_ARM, "rarm_mantle", null, -1.0F, -2.0F, 0.0F, 0.0F, 0.0F, -0.29F, box(8, 26, -3.0F, -1.0F, -3.0F, 6.0F, 3.0F, 6.0F), box(32, 26, -3.5F, -2.0F, -3.0F, 7.0F, 1.0F, 6.0F)),
			part(2, Attach.HEAD, "larm_crest", null, 3.8F, -6.0F, 2.0F, -0.38F, 0.0F, 0.22F, box(0, 26, -0.5F, -5.0F, -1.5F, 1.0F, 6.0F, 3.0F)),
			part(2, Attach.LEFT_ARM, "larm_mantle", null, 1.0F, -2.0F, 0.0F, 0.0F, 0.0F, 0.29F, box(8, 26, -3.0F, -1.0F, -3.0F, 6.0F, 3.0F, 6.0F), box(32, 26, -3.5F, -2.0F, -3.0F, 7.0F, 1.0F, 6.0F)),
			part(2, Attach.BODY, "gorget", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(0, 35, -4.5F, -0.6F, -3.0F, 9.0F, 2.0F, 6.0F)),
			part(2, Attach.HEAD, "rarm_cheek", null, -4.0F, -3.0F, -2.0F, 0.0F, 0.0F, -0.12F, box(30, 35, -0.5F, -1.5F, -2.3F, 1.0F, 4.0F, 4.0F)),
			part(2, Attach.HEAD, "larm_cheek", null, 4.0F, -3.0F, -2.0F, 0.0F, 0.0F, 0.12F, box(30, 35, -0.5F, -1.5F, -2.3F, 1.0F, 4.0F, 4.0F)),
			part(2, Attach.FOOT, "shoe", null, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, box(40, 35, -2.0F, -1.0F, -3.0F, 4.0F, 2.0F, 5.0F)),
			part(2, Attach.BODY, "keel", null, 0.0F, 2.0F, -2.0F, 0.0F, 0.0F, 0.0F, box(0, 43, -2.0F, 0.0F, -1.0F, 4.0F, 5.0F, 1.0F)),
			part(2, Attach.HEAD, "seal", null, 0.0F, -7.0F, -4.0F, 0.0F, 0.0F, 0.0F, box(10, 43, -1.0F, -2.0F, -0.7F, 2.0F, 3.0F, 1.0F)),
	};
	private static final Part[][] DESIGNS = {PARTS, BRASSBOUND, OPALINE, HEARTHWOVEN, DREADPLATE};

	/** Per palette, form and bone: its parts, baked (null: none on that bone). */
	private static final List<Map<Attach, ModelPart>> BAKED = new ArrayList<>();
	private static final ModelPart[] segment = new ModelPart[PALETTES.length * 2], stinger = new ModelPart[PALETTES.length * 2];
	/** The textures, by palette and form. */
	private static final Map<String, Identifier> TEXTURES = new HashMap<>();

	private BioForms() {
	}

	/** {@code entity} is Bio-built (a player, or anyone carrying the heritage). */
	public static boolean bio(Entity entity) {
		return Heritage.Kind.BIOBUILT.key().equals(entity.getAttached(Heritage.HERITAGE));
	}

	static Identifier texture(int palette, String name) {
		return TEXTURES.computeIfAbsent(PALETTES[palette] + "_" + name,
			key -> JaymosKingdoms.id("textures/entity/heritage/bioform/" + key + ".png"));
	}

	/** {@code entity}'s palette: by its variant. */
	static int palette(@Nullable Entity entity) {
		return entity == null ? 0 : BioBuilt.palette(entity);
	}

	/** Hearthwoven grows over the player's own face and clothes. */
	public static boolean replacesSkin(LivingEntityRenderState state, @Nullable Entity source) {
		Shape shape = state.getData(KEY);
		return shape != null ? shape.palette() != BioBuilt.HEARTHWOVEN
			: source instanceof Player && bio(source) && palette(source) != BioBuilt.HEARTHWOVEN;
	}

	/** Render-state extraction (after {@link HeritageLooks#extract}): a Bio-built player's form, and their wear hidden under it. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		OpalineWings.extract(entity, state);
		SeamedPlates.extract(entity, state);
		if (!(entity instanceof Player)) {
			// (0.7.363) a Bio-built player's corpse: MCA's villager look of them, wearing the tags they died with (Kitchen
			// puts them on it while it's taken), keeps the form and palette they died in
			// Living villagers also carry heritage tags. Their synced design and form take priority.
			if (bio(entity)) {
				int palette = palette(entity);
				if (palette == BioBuilt.HEARTHWOVEN || palette == BioBuilt.DREADPLATE) {
					state.setData(KEY, new Shape(BioBuilt.form(entity), palette, false));
					return;
				}
			}
			state.setData(KEY, fromTags(entity));
			return;
		}
		if (!bio(entity)) {
			state.setData(KEY, null);
			return;
		}
		int palette = palette(entity);
		state.setData(KEY, new Shape(BioBuilt.form(entity), palette, entity.hasAttached(HeritageHold.ABSORBING)));
		if (palette == BioBuilt.HEARTHWOVEN) {
			return;
		}
		state.setData(STRIKE, DESIGN_TAILS[palette][BioBuilt.form(entity)] == null ? null : TailStrikeLook.of(entity, state.ageInTicks));
		if (state instanceof AvatarRenderState avatar) {
			// (the form is the whole body: a skin's own hat, jacket and sleeves would stand out of it)
			avatar.showHat = false;
			avatar.showJacket = false;
			avatar.showLeftSleeve = false;
			avatar.showRightSleeve = false;
			avatar.showLeftPants = false;
			avatar.showRightPants = false;
		}
	}

	/** (0.7.363) The form an entity's tags give (a corpse's look), or null if it carries no Bio-built's. */
	private static @Nullable Shape fromTags(Entity entity) {
		java.util.Set<String> tags = entity.entityTags();
		if (!tags.contains(Heritage.TAG + Heritage.Kind.BIOBUILT.key())) {
			return null;
		}
		int form = 0, palette = 0;
		for (int i = 0; i < TAILS.length; i++) {
			if (tags.contains(BioBuilt.FORM_TAG + i)) {
				form = i;
			}
		}
		for (int i = 0; i < PALETTES.length; i++) {
			if (tags.contains(BioBuilt.PALETTE_TAG + i)) {
				palette = i;
			}
		}
		return new Shape(form, palette, false);
	}

	/** Right after a model was posed for this state: the first form hunched, the second bulked. */
	public static void apply(Model<?> model, Object state) {
		if (!(state instanceof HumanoidRenderState living) || !(model instanceof HumanoidModel<?> m)) {
			return;
		}
		if (living instanceof BioBudRenderer.State bud && bud.palette == BioBuilt.DREADPLATE) {
			frontLegs(m, living, BioBudRenderer.FORM);
			return;
		}
		Shape shape = living.getData(KEY);
		if (shape == null) {
			return;
		}
		if (shape.form() == 1) {
			heavyFrame(m, shape.palette());
		}
		if (shape.palette() == BioBuilt.HEARTHWOVEN) {
			return;
		}
		if (shape.palette() == BioBuilt.DREADPLATE) {
			frontLegs(m, living, shape.form());
			switch (shape.form()) {
				case 0, 1 -> openFrame(m, shape.form());
				case 2 -> width(m, 1.12F, 1.08F, 1.08F, 0.72F);
			}
			return;
		}
		if (shape.form() == 0) {
			m.head.y += HUNCH_HEAD_DOWN;
			m.head.z -= HUNCH_HEAD_FORWARD;
			for (ModelPart arm : new ModelPart[] {m.rightArm, m.leftArm}) {
				arm.z -= HUNCH_ARMS_FORWARD;
				arm.xRot -= HUNCH_ARMS_SWING;
			}
		}
		if (shape.palette() == 0) {
			if (shape.form() == 1) {
				width(m, BULK, BULK, BULK, BULK_SHOULDER);
			}
		} else if (shape.palette() == 1) {
			switch (shape.form()) {
				case 0 -> width(m, 1, 1.14F, 0.90F, 0);
				case 1 -> width(m, 1.20F, 1.18F, 1.18F, 1.16F);
				case 2 -> width(m, 1.04F, 1.04F, 1.04F, 0.24F);
			}
		} else {
			switch (shape.form()) {
				case 0 -> width(m, 0.94F, 0.90F, 0.90F, -0.34F);
				case 1 -> width(m, 1.16F, 1.14F, 1.14F, 0.92F);
				case 2 -> width(m, 1, 0.96F, 0.96F, 0);
			}
		}
	}

	// The shoulder girdle grows before the spine straightens. Keep the arm pivots
	// attached to the shoulders so held items and the absorption port follow the hands.
	private static void heavyFrame(HumanoidModel<?> model, int palette) {
		boolean woven = palette == BioBuilt.HEARTHWOVEN;
		boolean tank = palette == BioBuilt.DREADPLATE;
		float mass = woven ? 0.5F : 1.0F;
		model.head.z -= (tank ? 3.3F : 2.2F) * mass;
		model.head.y += (tank ? 1.65F : 1.1F) * mass;
		model.rightArm.y -= 1.25F * mass;
		model.leftArm.y -= 0.55F * mass;
		model.rightArm.z -= 1.2F * mass;
		model.leftArm.z -= 0.7F * mass;
		model.rightArm.yScale *= 1 + 0.23F * mass;
		model.leftArm.yScale *= 1 + 0.14F * mass;
		model.rightArm.xScale *= 1 + 0.14F * mass;
		model.rightArm.zScale *= 1 + 0.14F * mass;
		if (woven) {
			width(model, 1.12F, 1.18F, 1.04F, 0.76F);
		} else if (!tank) {
			width(model, 1.08F, 1.04F, 1.04F, 0.48F);
		}
	}

	// The skin forms the central column and piston shafts. Their length and
	// the shoulder and hip mounts stay in place as the outer plates grow in.
	private static float columnWidth(int form) {
		return form == 0 ? 0.25F : 1.24F;
	}

	private static void openFrame(HumanoidModel<?> model, int form) {
		float arm = form == 0 ? 0.34F : 0.96F;
		float leg = form == 0 ? 0.32F : 0.89F;
		float head = form == 0 ? 0.68F : 0.83F;
		width(model, columnWidth(form), arm, arm, form == 0 ? 0.15F : 1.50F);
		model.head.xScale *= head;
		model.head.yScale *= head;
		model.head.zScale *= head;
		model.rightLeg.xScale *= leg;
		model.rightLeg.zScale *= leg;
		model.leftLeg.xScale *= leg;
		model.leftLeg.zScale *= leg;
	}

	// Two equal links in the hip's local plane. The rear knees point backwards.
	private static final float HIP_DEPTH = 2.6F, SPREAD = 0.39F;

	// Longer links let the light frame reach sideways without pulling the feet off the ground.
	private static float linkLength(int form) {
		return form == 0 ? 7.75F : 7.0F;
	}

	private record Step(float thigh, float shin) {}

	private static Step step(int form, float phase, float speed, int side, boolean rear) {
		// Feet on a diagonal lift together. The other pair stays planted and pushes back.
		int direction = rear ? 1 : -1;
		float stride = side * direction * Mth.clamp(speed, 0, 1);
		float lift = Math.max(0, stride * Mth.sin(phase));
		float down = 12.0F - 2.1F * lift * lift;
		if (form == 0) {
			down /= Mth.cos(SPREAD);
		}
		float out = direction * 3.2F + 1.9F * stride * Mth.cos(phase);
		float aim = (float)Math.atan2(out, down);
		float bend = direction * (float)Math.acos(Math.min(1, Math.hypot(out, down) / (2 * linkLength(form))));
		return new Step(aim + bend, aim - bend);
	}

	private static void frontLegs(HumanoidModel<?> model, HumanoidRenderState state, int form) {
		frontLeg(model.rightLeg, -1, state, form);
		frontLeg(model.leftLeg, 1, state, form);
	}

	private static void frontLeg(ModelPart leg, int side, HumanoidRenderState state, int form) {
		leg.x += side * 0.35F;
		leg.y -= 1.0F;
		leg.z -= HIP_DEPTH;
		leg.yScale *= linkLength(form) / 12.0F;
		leg.zRot -= side * (form == 0 ? SPREAD : 0.085F);
		leg.xRot = step(form, state.walkAnimationPos * 0.6662F, state.walkAnimationSpeed, side, false).thigh();
	}

	/** Keep the existing player legs as thighs. Each knee, shin and shoe follows its own hip. */
	private static void leg(PoseStack stack, SubmitNodeCollector collector, int light, Identifier skin, Map<Attach, ModelPart> parts,
		int form, ModelPart hip, int side, boolean rear, float phase, float speed) {
		if (!hip.visible) {
			return;
		}
		float link = linkLength(form);
		Step step = step(form, phase, speed, side, rear);
		float thigh = rear ? step.thigh() : hip.xRot;
		stack.pushPose();
		stack.translate(hip.x / 16, hip.y / 16, (hip.z + (rear ? 2 * HIP_DEPTH : 0)) / 16);
		stack.rotate(new org.joml.Quaternionf().rotationZYX(hip.zRot, hip.yRot, thigh));
		if (rear) {
			stack.pushPose();
			stack.scale(hip.xScale, hip.yScale, hip.zScale);
			collector.order(1).submitModelPart(parts.get(Attach.REAR_LEG), stack, RenderTypes.entityCutout(skin), light, OverlayTexture.NO_OVERLAY, null, -1);
			stack.popPose();
		}
		stack.translate(0, link / 16, 0);
		stack.rotate(new org.joml.Quaternionf().rotationX(step.shin() - thigh));
		stack.pushPose();
		if (rear) {
			stack.rotate(new org.joml.Quaternionf().rotationY((float)Math.PI));
		}
		stack.scale(hip.xScale, link / 7.0F, hip.zScale);
		collector.order(1).submitModelPart(parts.get(Attach.SHIN), stack, RenderTypes.entityCutout(skin), light, OverlayTexture.NO_OVERLAY, null, -1);
		stack.popPose();
		stack.translate(0, link / 16, 0);
		// Counter-rotate the ankle to plant the flat sole against the walking surface.
		stack.rotate(new org.joml.Quaternionf().rotationX(-step.shin()).rotateY(-hip.yRot).rotateZ(-hip.zRot));
		if (rear) {
			stack.rotate(new org.joml.Quaternionf().rotationY((float)Math.PI));
		}
		stack.scale(hip.xScale, 1, hip.zScale);
		collector.order(1).submitModelPart(parts.get(Attach.FOOT), stack, RenderTypes.entityCutout(skin), light, OverlayTexture.NO_OVERLAY, null, -1);
		stack.popPose();
	}

	private static void width(HumanoidModel<?> m, float torso, float right, float left, float shoulder) {
		m.body.xScale *= torso;
		m.body.zScale *= torso;
		m.rightArm.xScale *= right;
		m.rightArm.zScale *= right;
		m.leftArm.xScale *= left;
		m.leftArm.zScale *= left;
		m.rightArm.x -= shoulder;
		m.leftArm.x += shoulder;
	}

	/**
	 * Draws a Bio-built player's form ({@link HeritageLooks#submit}): the form's skin on {@code marks}, its glow on
	 * {@code glowing}, its parts on the bones, and its tail. False when the state carries no form (not a Bio-built player).
	 */
	static <S extends HumanoidRenderState> boolean submit(PoseStack poseStack, SubmitNodeCollector collector, int light, S state, HumanoidModel<S> marks,
		HumanoidModel<S> glowing, boolean headCovered, boolean bodyCovered) {
		Shape shape = state.getData(KEY);
		if (shape == null) {
			return false;
		}
		int form = shape.form(), palette = shape.palette();
		// (0.7.451) Andy: "there is a problem with the way the character is drawn" (the story's figure of you). The parts and
		// tail are placed on the bones now, the body is posed again from the state when it's drawn later; a pose left over
		// from another draw (the world's, or another player's: the model is shared) put the head, horns and bracers askew
		// of the body. So the bones are posed from this state first, the same way the draw will pose them.
		if (palette == BioBuilt.HEARTHWOVEN && form == 2) {
			// Consume the heritage layer without drawing even the default eyes or seams.
			return true;
		}
		ModelPoses.now(marks, state);
		if (!bodyCovered) {
			collector.order(1).submitModel(marks, state, poseStack, RenderTypes.entityCutout(texture(palette, form + "_skin")), light,
				OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
			collector.order(2).submitModel(glowing, state, poseStack, RenderTypes.eyes(texture(palette, form + "_glow")), light,
				OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		}
		parts(poseStack, collector, light, marks, form, palette, headCovered, bodyCovered, state);
		Tail tail = DESIGN_TAILS[palette][form];
		if (tail != null && !shape.absorbing() && !bodyCovered && marks.body.visible) {
			tail(poseStack, collector, light, marks.body, form, palette, tail, state.ageInTicks, state.getData(STRIKE));
		}
		return true;
	}

	/**
	 * (0.7.443, Havens patch 7b) A Bio-built villager: their form's parts (the first, unless one has grown, as the Tinkerer's
	 * farmhand does) and that form's tail if it has one, over their own body (their marks under it).
	 */
	static void villagerForm(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidModel<?> model, int form, int palette, float age) {
		form = Math.clamp(form, 0, TAILS.length - 1);
		parts(poseStack, collector, light, model, form, palette, false, false, null);
		if (model.body.visible && DESIGN_TAILS[palette][form] != null) {
			tail(poseStack, collector, light, model.body, form, palette, DESIGN_TAILS[palette][form], age, null);
		}
	}

	/** The form's parts on {@code model}'s bones (a bud's too). */
	static void parts(PoseStack poseStack, SubmitNodeCollector collector, int light, HumanoidModel<?> model, int form, int palette, boolean headCovered,
		boolean bodyCovered, @Nullable HumanoidRenderState state) {
		if (palette == BioBuilt.HEARTHWOVEN && form == 2) {
			return;
		}
		if (palette == 0 && !bodyCovered && state != null) {
			SeamedPlates.draw(poseStack, collector, light, model, state);
		}
		if (palette == BioBuilt.OPALINE && form == 2 && !bodyCovered && model.body.visible) {
			OpalineWings.draw(poseStack, collector, light, model.body, state);
		}
		Map<Attach, ModelPart> baked = baked(form, palette);
		Identifier skin = texture(palette, form + "_parts"), glow = texture(palette, form + "_parts_glow");
		for (Map.Entry<Attach, ModelPart> entry : baked.entrySet()) {
			Attach attach = entry.getKey();
			if (attach == Attach.SHIN || attach == Attach.FOOT) {
				continue;
			}
			if (attach == Attach.REAR_LEG) {
				if (!bodyCovered) {
					float phase = state == null ? 0 : state.walkAnimationPos * 0.6662F;
					float speed = state == null ? 0 : state.walkAnimationSpeed;
					leg(poseStack, collector, light, skin, baked, form, model.rightLeg, -1, false, phase, speed);
					leg(poseStack, collector, light, skin, baked, form, model.leftLeg, 1, false, phase, speed);
					leg(poseStack, collector, light, skin, baked, form, model.rightLeg, -1, true, phase, speed);
					leg(poseStack, collector, light, skin, baked, form, model.leftLeg, 1, true, phase, speed);
				}
				continue;
			}
			ModelPart bone = bone(model, attach);
			if (!bone.visible || (attach == Attach.HEAD ? headCovered : bodyCovered)) {
				continue;
			}
			poseStack.pushPose();
			bone.translateAndRotate(poseStack);
			if (palette == BioBuilt.DREADPLATE && form < 2 && attach == Attach.BODY) {
				// The ribs and crossmembers span the full distance between the limb pivots.
				float span = 1.0F / columnWidth(form);
				poseStack.scale(span, 1, span);
			}
			collector.order(1).submitModelPart(entry.getValue(), poseStack, RenderTypes.entityCutout(skin), light, OverlayTexture.NO_OVERLAY, null, -1);
			if (palette != BioBuilt.HEARTHWOVEN && (palette != BioBuilt.DREADPLATE || attach == Attach.BODY)) {
				collector.order(2).submitModelPart(entry.getValue(), poseStack, RenderTypes.eyes(glow), light, OverlayTexture.NO_OVERLAY, null, -1);
			}
			poseStack.popPose();
		}
	}

	private static ModelPart bone(HumanoidModel<?> model, Attach attach) {
		return switch (attach) {
			case HEAD -> model.head;
			case BODY -> model.body;
			case RIGHT_ARM -> model.rightArm;
			case LEFT_ARM -> model.leftArm;
			case RIGHT_LEG -> model.rightLeg;
			case LEFT_LEG -> model.leftLeg;
			case REAR_LEG, SHIN, FOOT -> throw new IllegalArgumentException("Articulated legs use their own pivots");
		};
	}

	/** The idle tail: a chain of segments off the small of the back, each bent a little more, swaying side to side. */
	private static void tail(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart body, int form, int palette, Tail tail, float age,
		float @Nullable [] strike) {
		int index = palette * 2 + form;
		bakeTail(index, tail);
		Identifier skin = texture(palette, form + "_parts");
		poseStack.pushPose();
		body.translateAndRotate(poseStack);
		poseStack.translate(TAIL_ROOT[0] / 16.0F, TAIL_ROOT[1] / 16.0F, TAIL_ROOT[2] / 16.0F);
		float thick = tail.thick() / SEGMENT[0];
		for (int i = 0; i < tail.bends().length; i++) {
			// the sway runs down it as a wave, bigger toward the tip
			float sway = tail.sway() * Mth.sin(age * SWAY_SPEED - i * 0.5F) * (0.3F + i / (float)tail.bends().length);
			float[] posed = {tail.bends()[i], sway};
			TailStrikeLook.apply(strike, i, posed);
			poseStack.rotate(new org.joml.Quaternionf().rotationZYX(0.0F, posed[1], posed[0]));
			poseStack.pushPose();
			poseStack.scale(thick, thick, tail.length() / SEGMENT[2]);
			collector.order(1).submitModelPart(segment[index], poseStack, RenderTypes.entityCutout(skin), light, OverlayTexture.NO_OVERLAY, null, -1);
			poseStack.popPose();
			poseStack.translate(0.0F, 0.0F, tail.length() / 16.0F);
			poseStack.scale(tail.taper(), tail.taper(), tail.taper());
		}
		if (palette == BioBuilt.OPALINE && form == 1) {
			OpalineWings.buds(poseStack, collector, light);
		}
		if (palette != 0 && form == 1) {
			float radius = palette == 2 ? 2.7F : 1.9F;
			poseStack.scale(radius, radius, 1.6F);
		}
		collector.order(1).submitModelPart(stinger[index], poseStack, RenderTypes.entityCutout(skin), light, OverlayTexture.NO_OVERLAY, null, -1);
		poseStack.popPose();
	}

	private static void bakeTail(int index, Tail tail) {
		if (segment[index] != null) {
			return;
		}
		MeshDefinition mesh = new MeshDefinition();
		mesh.getRoot().addOrReplaceChild("segment", CubeListBuilder.create().texOffs(tail.u(), tail.v())
			.addBox(-SEGMENT[0] / 2.0F, -SEGMENT[1] / 2.0F, 0.0F, SEGMENT[0], SEGMENT[1], SEGMENT[2]), PartPose.ZERO);
		segment[index] = LayerDefinition.create(mesh, 64, 64).bakeRoot();
		MeshDefinition sting = new MeshDefinition();
		CubeListBuilder boxes = CubeListBuilder.create();
		for (int i = 0; i < STING.length; i++) {
			float[] b = STING[i];
			boxes.texOffs(tail.sting()[i][0], tail.sting()[i][1]).addBox(b[3], b[4], b[5], b[0], b[1], b[2]);
		}
		sting.getRoot().addOrReplaceChild("stinger", boxes, PartPose.ZERO);
		stinger[index] = LayerDefinition.create(sting, 64, 64).bakeRoot();
	}

	/** Form {@code form}'s parts, baked the first time: one root per bone, each part under its parent. */
	private static Map<Attach, ModelPart> baked(int form, int palette) {
		int key = palette * TAILS.length + form;
		while (BAKED.size() <= key) {
			BAKED.add(null);
		}
		Map<Attach, ModelPart> baked = BAKED.get(key);
		if (baked != null) {
			return baked;
		}
		baked = new EnumMap<>(Attach.class);
		Map<Attach, MeshDefinition> meshes = new EnumMap<>(Attach.class);
		Map<String, PartDefinition> named = new HashMap<>();
		for (Part part : DESIGNS[palette]) {
			if (part.form() != form) {
				continue;
			}
			PartDefinition parent = part.parent() != null ? named.get(part.parent())
				: meshes.computeIfAbsent(part.attach(), a -> new MeshDefinition()).getRoot();
			CubeListBuilder boxes = CubeListBuilder.create();
			for (Box b : part.boxes()) {
				boxes.texOffs(b.u(), b.v()).addBox(b.x(), b.y(), b.z(), b.w(), b.h(), b.d());
			}
			named.put(part.name(), parent.addOrReplaceChild(part.name(), boxes,
				PartPose.offsetAndRotation(part.px(), part.py(), part.pz(), part.rx(), part.ry(), part.rz())));
		}
		for (Map.Entry<Attach, MeshDefinition> entry : meshes.entrySet()) {
			baked.put(entry.getKey(), LayerDefinition.create(entry.getValue(), 64, 64).bakeRoot());
		}
		BAKED.set(key, baked);
		return baked;
	}
}
