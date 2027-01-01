package com.jaymospowers.client.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.WebMorph;
import com.jaymospowers.power.web.WebSymbiote;
import com.jaymospowers.power.web.WebTendrilCombos;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Living Armor's tendrils: thick black cords growing out of the wearer's back and shoulders, arching up and out and
 * swaying on their own. The longer the armour is up, the thicker and longer they get (to {@link #GROWN_TICKS}); every
 * swing of the wearer's arm, they whip forward over the shoulders. Everyone sees them.
 *
 * <p>A strike is a slam (reared high over the head, then crashing straight down onto the target) or a swipe (drawn out
 * wide to one side, then swept across through the target), as the server picked it (see {@link WebSymbiote.Strike});
 * swinging held debris it's slower and reaches much further. In first person (your own body drawn by First-person
 * Model, or {@link #submitFirstPerson} next to the hands without it) they reach forward over the shoulders into view.
 * On the move they stay supple, streaming back and rippling; only the walkers planted on a wall are rigid limbs.
 *
 * <p>The weapon on left click ({@link WebMorph}) forms here while Living Armor is up: the striking side's shoulder
 * tendril (braided with the one inside it, for the mace and the hammer-fist) rears back and coils while the symbiote
 * gathers, its tip swelling into the weapon head ({@link #heads}, the same heads as the arm's), then the strike lashes
 * through it: a wind-up of its own for each weapon, the lash rolling out root first with the tip trailing, a ripple
 * back up it at the impact, and back to rest ({@code TendrilModel.morph}).
 *
 * <p>Out of the goo (Andy: "too often the tendrils just look like a backpack"): each tendril grows out of one of the
 * living globs crawling over the body ({@link WebGooGlobs}), on the torso, the shoulders, the arms and the legs, out
 * along the surface's outward way and riding that limb's pose. A tendril on a job that needs its old root ({@link #ROOTS}:
 * a strike, the weapon, walking you up a wall, a tether, a barrage stab, a grab; everything in first person) has its
 * glob flow over to it first. Struck while they're out ({@link WebSymbioteClient#FLAIL}), every free one thrashes wildly
 * out from its glob, stretched long, for as long as the server's flail lasts ({@link WebSymbiote#FLAIL_TICKS}).
 */
final class WebTendrilLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/web_symbiote_tendril.png");
	/** Ticks of Living Armor until the tendrils are fully grown. */
	static final float GROWN_TICKS = 80.0F;
	/** Segments per tendril, and each one's length (model pixels). */
	static final int SEGMENTS = 7;
	static final float SEGMENT_LENGTH = 4.5F;
	/** The last segments' thickness (model pixels; the rest are 3): each tendril tapers to a point. */
	static final float[] TIP = {2.5F, 1.9F, 1.2F};
	/** Where each tendril roots (model space: +Y down, +Z back), its outward lean and its upward tilt (radians). */
	private static final float[][] ROOTS = {
		{-3.0F, 1.5F, 2.0F, -0.6F, -1.0F},
		{3.0F, 1.5F, 2.0F, 0.6F, -1.0F},
		{-1.5F, 0.5F, 2.0F, -0.22F, -1.35F},
		{1.5F, 0.5F, 2.0F, 0.22F, -1.35F},
		{-3.5F, 4.5F, 2.0F, -1.0F, -0.55F},
		{3.5F, 4.5F, 2.0F, 1.0F, -0.55F},
		{-2.0F, 8.0F, 2.0F, -1.25F, -0.15F},
		{2.0F, 8.0F, 2.0F, 1.25F, -0.15F},
		// the spares: grown only while four of the others walk you along, to stand in for them
		{-2.5F, 3.0F, 2.5F, -0.8F, -0.8F},
		{2.5F, 3.0F, 2.5F, 0.8F, -0.8F},
		{-1.0F, 5.5F, 2.5F, -0.45F, -1.1F},
		{1.0F, 5.5F, 2.5F, 0.45F, -1.1F},
		// the red one's four more: an outer pair below the shoulders, and a pair low on the back (it walks on those too)
		{-3.8F, 2.8F, 2.2F, -1.15F, -0.8F},
		{3.8F, 2.8F, 2.2F, 1.15F, -0.8F},
		{-3.0F, 6.5F, 2.2F, -1.1F, -0.35F},
		{3.0F, 6.5F, 2.2F, 1.1F, -0.35F},
		// and its two more spares, for the two more it walks on
		{-1.6F, 7.0F, 2.6F, -0.9F, -0.5F},
		{1.6F, 7.0F, 2.6F, 0.9F, -0.5F},
	};
	/**
	 * The base tendrils every strain grows from (see {@link #ROOTS}); from here the first spares, hidden unless the
	 * tendrils are walking you; then the red one's extra tendrils; then its extra spares.
	 */
	static final int FIRST_SPARE = 8, FIRST_RED = 12, FIRST_RED_SPARE = 16;
	/**
	 * How many each strain has out (Andy: "keeping the large tendril amount for venom, less for anti and most for
	 * carnage"): the black one its eight; the white one six (not the inner shoulder pair, {@code WHITE_LACKS}); the red
	 * one twelve. Each grows a spare for every one walking you along, so the free ones stay free.
	 */
	private static final int[] WHITE_LACKS = {2, 3};

	/** Whether a {@code strain}'s symbiote has tendril {@code t} (see {@link #ROOTS}) at all. */
	static boolean owns(com.jaymospowers.power.web.WebSymbioteStrain strain, int t) {
		if (t >= FIRST_RED) {
			return strain == com.jaymospowers.power.web.WebSymbioteStrain.RED;
		}
		return strain != com.jaymospowers.power.web.WebSymbioteStrain.WHITE || t != WHITE_LACKS[0] && t != WHITE_LACKS[1];
	}

	/** Whether tendril {@code t} is a spare, out only while others walk you along. */
	static boolean spare(int t) {
		return t >= FIRST_SPARE && t < FIRST_RED || t >= FIRST_RED_SPARE;
	}
	/**
	 * Assigns a stab turn (0..count-1) to every tendril available to attack in a barrage (owned, visible, not holding the
	 * target, not walking on a wall), interleaved left and right so stabs alternate sides, starting opposite the holding
	 * tendril. Writes -1 for unavailable tendrils and returns how many are attacking.
	 */
	private static int barrageSlots(com.jaymospowers.power.web.WebSymbioteStrain strain, int held, float[] legs, int[] slots) {
		java.util.Arrays.fill(slots, -1);
		int[] left = new int[ROOTS.length], right = new int[ROOTS.length];
		int ln = 0, rn = 0;
		for (int t = 0; t < ROOTS.length; t++) {
			if (!owns(strain, t) || spare(t) && legs == null) {
				continue;
			}
			if (t == 0 && (held & 1) != 0 || t == 1 && (held & 2) != 0) {
				continue;
			}
			if (legs != null && (legs[t * 6] != 0.0F || legs[t * 6 + 1] != 0.0F || legs[t * 6 + 2] != 0.0F)) {
				continue;
			}
			if (ROOTS[t][0] > 0.0F) {
				left[ln++] = t;
			} else {
				right[rn++] = t;
			}
		}
		boolean leftFirst = (held & 1) != 0;
		int count = 0;
		int max = Math.max(ln, rn);
		for (int i = 0; i < max; i++) {
			if (leftFirst) {
				if (i < ln) {
					slots[left[i]] = count++;
				}
				if (i < rn) {
					slots[right[i]] = count++;
				}
			} else {
				if (i < rn) {
					slots[right[i]] = count++;
				}
				if (i < ln) {
					slots[left[i]] = count++;
				}
			}
		}
		return count;
	}
	/** Roots higher than this (model y) are the upper ones: the strikers, and the ones seen in first person. */
	private static final float UPPER_ROOT_Y = 6.0F;
	/** A whole tendril's length at its rest size (model pixels): the segments overlap a little. */
	private static final float CHAIN = (SEGMENTS - 1) * (SEGMENT_LENGTH - 0.4F) + SEGMENT_LENGTH;

	// ---- tethers (hung off a wall) ----
	/** The first tendril on a tether (the two above it, the shoulders', stay free for R and G); each reaches its spot in this long. */
	static final int FIRST_TETHER = 2;
	private static final float TETHER_REACH_TICKS = 3.0F;
	/** A tether's thickness (of a free one's), and how it thrums under the strain. */
	private static final float TETHER_THICK = 0.8F, TETHER_THRUM = 0.012F;

	// ---- the roar ----
	/** Flailing: how wild (radians of yaw and pitch) and how fast; flung out at the roar: how wide, and how much longer. */
	private static final float FLAIL_YAW = 0.9F, FLAIL_PITCH = 0.85F, FLAIL_SPEED = 0.9F, FLING_WIDE = 2.0F, FLING_STRETCH = 0.55F;
	/** They're flung out over this share of the roar, just before it lands. */
	private static final float FLING_LEAD = 0.1F;

	// ---- out of the goo (WebGooGlobs) ----
	/** A tendril out of a glob starts this far below its glob's outward way (radians; it curls back up as the old ones do). */
	private static final float GLOB_TILT = -0.4F;
	/** On the move, a glob's tendril swings this far (0-1) from its outward way round to straight back, streaming behind you. */
	private static final float GLOB_DRAG = 0.6F;
	/**
	 * Struck (the hit flail, {@link WebSymbioteClient#FLAIL}): every free tendril thrashes this wildly (radians of yaw
	 * and pitch round its outward way) at this speed, stretched this much longer, its segments whipping this hard;
	 * easing back over the flail's last {@code HIT_FLAIL_EASE} ticks.
	 */
	private static final float HIT_FLAIL_YAW = 1.1F, HIT_FLAIL_PITCH = 1.0F, HIT_FLAIL_SPEED = 1.6F, HIT_FLAIL_STRETCH = 0.5F;
	private static final float HIT_FLAIL_WHIP = 0.6F, HIT_FLAIL_EASE = 8.0F;

	// ---- strikes ----
	/** A slam: reared to this elevation (radians; past straight up, so it's over the head), and it comes down this far below the target. */
	private static final float SLAM_HIGH = 1.95F, SLAM_DIP = 0.25F;
	/** A swipe: drawn out this far to its side (radians of yaw past the target), a little above it. */
	private static final float SWIPE_WIDE = 1.4F, SWIPE_LIFT = 0.15F;
	/** After the hit it follows through this much further (share of the swing), then eases back to rest. */
	private static final float FOLLOW_THROUGH = 0.35F;
	/** Each segment's curl: reared (back over), striking (whipping down), and a swipe's trailing bend. */
	private static final float CURL_REARED = 0.15F, CURL_STRIKE = -0.12F, CURL_SWIPE = 0.1F;
	/** How much longer a striking tendril gets: a plain lash, swinging debris, and extra from your own eyes. */
	private static final float STRETCH = 0.35F, STRETCH_HEAVY = 0.9F, STRETCH_FIRST_PERSON = 0.4F;
	/** Feral (a young bond): extra sway speed, how hard a sudden jerk throws a tendril, and how much the bulge swells. */
	private static final float FERAL_SWAY = 0.08F, FERAL_JERK = 0.9F, FERAL_PULSE = 0.06F;
	/**
	 * Supple while you move: they stream back behind you (lower by {@code DRAG_LOWER} of their tilt, drawn in toward the
	 * middle by {@code DRAG_NARROW} of their lean, uncurling to {@code DRAG_CURL}), the ripple rolls out along them faster
	 * and harder ({@code DRAG_WAVE_SPEED}, {@code DRAG_WAVE}) and they slither side to side with your stride
	 * ({@code DRAG_SLITHER}). All of it at this walk speed. Only a tendril planted on a wall (climbing) goes rigid.
	 */
	private static final float DRAG_SPEED = 0.4F, DRAG_LOWER = 0.55F, DRAG_NARROW = 0.35F, DRAG_CURL = 0.1F;
	private static final float DRAG_WAVE_SPEED = 0.3F, DRAG_WAVE = 0.6F, DRAG_SLITHER = 0.16F;
	/**
	 * Barrage: every available tendril forms a spear and stabs the pinned creature in turn, one right after the other,
	 * synced to {@link WebTendrilCombos#barrageEvery}. Relative to its hit tick (0): it cocks back over
	 * {@code STAB_WINDUP} ticks, lunges straight in over {@code STAB_THRUST}, holds impaled for {@code STAB_IMPALE}, then
	 * pulls back over {@code STAB_RETRACT}.
	 */
	private static final float STAB_WINDUP = 7.0F, STAB_THRUST = 3.0F, STAB_IMPALE = 1.5F, STAB_RETRACT = 7.5F;
	private static final float STAB_SHORT = 0.55F, STAB_LONG = 1.3F, STAB_UP = 0.45F, STAB_OUT = 0.55F;
	/** Barrage: how far a tendril waiting its turn in third person is drawn back (0-1 of a full cock) and curled. */
	private static final float STAB_POISED = 0.65F, STAB_WAIT_CURL = 0.14F;
	/**
	 * Barrage blade tips (model pixels): the spear's socket and point lengths and half-width; the hooked blade's length and
	 * how far it curves over.
	 */
	private static final float BLADE_SOCKET = 2.5F, BLADE_POINT = 8.0F, BLADE_WIDTH = 2.0F, BLADE_HOOK = 9.0F, BLADE_CURVE = 3.5F;
	/** The bulge (thickness pulse) every tendril has, wild or not. */
	private static final float PULSE = 0.04F;
	/** Combos: a clap's tendrils hauled out this wide each side (yaw) and this much up; a shatter's reared this far apart. */
	private static final float CLAP_WIDE = 1.5F, CLAP_LIFT = 0.25F, SHATTER_SPREAD = 0.6F;

	// ---- first person ----
	/** Your own upper tendrils: out to the side this far (yaw), rising this steeply, curling forward and inward into view. */
	private static final float FP_YAW = 1.1F, FP_PITCH = 0.95F, FP_CURL_DOWN = -0.22F, FP_CURL_IN = 0.12F;
	/** They reach this much further than in third person, and sway this much at the edges of the screen. */
	private static final float FP_LENGTH = 1.35F, FP_SWAY = 0.12F;
	/** Without First-person Model: where they root (camera space: right, up, back, in blocks) and how big they're drawn. */
	private static final float FP_ROOT_UP = -0.28F, FP_ROOT_BACK = 0.05F, FP_SCALE = 0.6F;

	// ---- the weapon tendril (WebMorph with Living Armor up) ----
	/**
	 * Gathering, it rears into a coil: out this far to its side (yaw), raised this high (radians), each segment curled
	 * over this much, drawn in to this share of its length, shuddering this much until the head has formed.
	 */
	private static final float MORPH_READY_YAW = 1.0F, MORPH_READY_PITCH = 1.2F, MORPH_READY_CURL = 0.32F, MORPH_READY_LENGTH = 0.75F;
	private static final float MORPH_SHUDDER = 0.07F;
	/** It's this much thicker than the others while it carries the weapon; the head is drawn this big; the tip swells this much under it. */
	private static final float MORPH_THICK = 1.2F, MORPH_HEAD_SCALE = 1.1F, MORPH_TIP_SWELL = 0.6F;
	/** The lash rolls out root first: the tip trails behind by this much curl (a whip-blade's far more). */
	private static final float MORPH_LAG = 0.35F, MORPH_WHIP_LAG = 0.9F;
	/** At the impact a ripple runs back up it (curl), dying away over this many ticks. */
	private static final float MORPH_RIPPLE = 0.3F, MORPH_RIPPLE_TICKS = 5.0F;
	/** It eases back to rest over the strike's last ticks; the hook claw reels in over these after it bites. */
	private static final float MORPH_RETURN_TICKS = 5.0F, MORPH_REEL_TICKS = 4.0F;
	/** The spear's wind-up: coiled like a spring (alternate segments bent this far each way), drawn in short. */
	private static final float MORPH_SPRING = 0.45F;
	/** Wind-ups: the hammer-fist dropped this low (radians below level); the whip-blade thrown this far back over the shoulder. */
	private static final float MORPH_HAMMER_LOW = 1.0F, MORPH_WHIP_BACK = 2.6F;
	/** Braided (mace, hammer-fist): the two twist round each other this much (radians a segment). */
	private static final float MORPH_BRAID = 0.16F;
	/** It never stretches further than this (blocks, model space). */
	private static final float MORPH_MAX_REACH = 10.5F;

	private final TendrilModel model;
	/** The slender body's thin strands (WebSlender.RED_STRANDS), and the big body's (WebHulk.STRANDS). */
	private final WebSlender.Strands strands, bigStrands;
	private static TendrilModel firstPersonModel;
	/** On a ridden mob's tendrils' state: they keep their old roots (it isn't in the slender body). */
	private static final net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<Boolean> OWN_ROOTS =
		net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey.create(() -> "jaymospowers:web_tendrils_own_roots");
	/** The bodies' strands on a ridden humanoid (the slender's, the big one's). */
	private static WebSlender.Strands mobStrands, mobBigStrands;
	/** The same tendrils on the mobs the symbiote rides ({@link #submitOnMob}). */
	private static TendrilModel mobModel;

	WebTendrilLayer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
		this.model = new TendrilModel(createLayer().bakeRoot());
		this.strands = new WebSlender.Strands(WebSlender.RED_STRANDS, WebSlender.TAPER);
		this.bigStrands = new WebSlender.Strands(WebHulk.STRANDS, 1.0F);
	}

	private static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		for (int t = 0; t < ROOTS.length; t++) {
			float[] r = ROOTS[t];
			PartDefinition parent = root.addOrReplaceChild("tendril" + t, CubeListBuilder.create().texOffs(0, 0)
				.addBox(-1.5F, -1.5F, 0.0F, 3.0F, 3.0F, SEGMENT_LENGTH), PartPose.offset(r[0], r[1], r[2]));
			for (int k = 1; k < SEGMENTS; k++) {
				// the last few narrow to a point, like the Spike Burst's spikes
				float thick = k < SEGMENTS - TIP.length ? 3.0F : TIP[k - (SEGMENTS - TIP.length)];
				parent = parent.addOrReplaceChild("s" + k, CubeListBuilder.create().texOffs(0, (k % 2) * 8)
					.addBox(-thick / 2.0F, -thick / 2.0F, 0.0F, thick, thick, SEGMENT_LENGTH), PartPose.offset(0.0F, 0.0F, SEGMENT_LENGTH - 0.4F));
			}
		}
		return LayerDefinition.create(mesh, 32, 32);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		WebSymbioteClient.Tendrils tendrils = state.getData(WebSymbioteClient.TENDRILS);
		if (tendrils == null || state.isInvisible) {
			return;
		}
		poseStack.pushPose();
		// rooted to the torso, so they lean with a crouch (or the hunch)
		WebFeral.applyModel(this.getParentModel(), state);
		WebClimbPose.applyModel(this.getParentModel(), state);
		WebHeldGrabPose.applyModel(this.getParentModel(), state);
		WebExecutionPose.applyModel(this.getParentModel(), state);
		// the goo they grow out of (it puts their roots on the state for the model)
		WebGooGlobs.submit(poseStack, collector, lightCoords, state, this.getParentModel(), tendrils, ROOTS, onJob(state, tendrils));
		// (0.16.7) something held in the left hand being mauled: the stab's spike, the weapon's blade, the skewering tendril
		heldGrab(this.getParentModel(), state, poseStack, collector, lightCoords);
		// an execution's tendrils, from the shoulders into the body on the ground
		execution(this.getParentModel(), state, poseStack, collector, lightCoords);
		this.getParentModel().body.translateAndRotate(poseStack);
		// (in a mutation's form, its colour: formTint)
		int tint = formTint(state);
		net.minecraft.resources.Identifier skin = skin(state, tint);
		collector.submitModel(this.model, state, poseStack, RenderTypes.entityCutout(skin), lightCoords,
			OverlayTexture.NO_OVERLAY, tint != 0 ? tint : -1, null, state.outlineColor);
		if (tendrils.armor()) {
			// the body's thin strands among them (WebSlender.RED_STRANDS, WebHulk.STRANDS)
			collector.submitModel(WebSuitGrowth.slender(state) ? this.strands : this.bigStrands, state, poseStack, RenderTypes.entityCutout(skin), lightCoords,
				OverlayTexture.NO_OVERLAY, tint != 0 ? tint : -1, null, state.outlineColor);
		}
		// (the red strain's tendrils always end in hooked blades)
		boolean red = WebStrainLook.of(state) == com.jaymospowers.power.web.WebSymbioteStrain.RED;
		if (tendrils.combo() == WebTendrilCombos.BARRAGE || red) {
			blades(this.model, state, poseStack, collector, state.lightCoords, red);
		}
		heads(this.model, state, poseStack, collector, state.lightCoords);
		poseStack.popPose();
	}

	/**
	 * Which tendrils are on a job that needs their old root ({@link #ROOTS}) right now, so their globs flow over to it:
	 * the upper ones striking (a strike, a combo, the weapon), the barrage's stabbers, the walkers and the spares walking
	 * you up a wall, the tethered ones, the top two while they hold something (WebLineRenderer draws those from the old
	 * roots), and all of them reaching for a wall or in your own first person.
	 */
	private static boolean[] onJob(AvatarRenderState state, WebSymbioteClient.Tendrils tendrils) {
		boolean[] out = new boolean[ROOTS.length];
		boolean all = tendrils.firstPerson() || tendrils.wall() != 0;
		float[] legs = tendrils.legs();
		WebMorphLayer.Strike strike = state.getData(WebMorphLayer.KEY);
		WebMorphLayer.Gather gather = state.getData(WebMorphLayer.GATHER);
		boolean morph = strike != null && strike.tendril() || gather != null && gather.tendril();
		boolean striking = tendrils.strike() >= 0.0F || tendrils.combo() >= 0 || morph;
		boolean stab = tendrils.combo() == WebTendrilCombos.BARRAGE;
		for (int t = 0; t < ROOTS.length; t++) {
			boolean walking = legs != null && (spare(t) || legs[t * 6] != 0.0F || legs[t * 6 + 1] != 0.0F || legs[t * 6 + 2] != 0.0F);
			boolean holding = t == 0 && (tendrils.held() & 1) != 0 || t == 1 && (tendrils.held() & 2) != 0;
			out[t] = all || walking || stab || holding || tendrils.tethers() != null && t >= FIRST_TETHER
				|| striking && ROOTS[t][1] < UPPER_ROOT_Y;
		}
		return out;
	}

	/**
	 * The weapon on a tendril ({@link WebMorph}): the head at the weapon tendril's tip (the pose stack in body space),
	 * growing as it gathers, melting back at the end. The same heads as the weapon arm's ({@link WebMorphLayer#weapon}).
	 */
	private static void heads(TendrilModel model, AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector, int light) {
		WebMorphLayer.Strike strike = state.getData(WebMorphLayer.KEY);
		WebMorphLayer.Gather gather = state.getData(WebMorphLayer.GATHER);
		if (!(strike != null && strike.tendril() || strike == null && gather != null && gather.tendril())) {
			return;
		}
		model.setupAnim(state);
		int t = model.weaponTendril;
		if (t < 0 || model.weaponGrow < 0.05F || !model.parts[t][0].visible) {
			return;
		}
		PoseStack chain = new PoseStack();
		model.root().translateAndRotate(chain);
		for (int k = 0; k < SEGMENTS; k++) {
			model.parts[t][k].translateAndRotate(chain);
		}
		org.joml.Matrix4f m = chain.last().pose();
		org.joml.Vector3f end = m.transformPosition(new org.joml.Vector3f(0.0F, 0.0F, (SEGMENT_LENGTH - 0.6F) / 16.0F));
		org.joml.Vector3f dir = m.transformDirection(new org.joml.Vector3f(0.0F, 0.0F, 1.0F)).normalize();
		net.minecraft.world.phys.Vec3 at = new net.minecraft.world.phys.Vec3(end.x, end.y, end.z).scale(16.0);
		net.minecraft.world.phys.Vec3 way = new net.minecraft.world.phys.Vec3(dir.x, dir.y, dir.z);
		WebMorphLayer.Strike s = model.weaponStrike;
		float grow = model.weaponGrow * MORPH_HEAD_SCALE;
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(WebStrainLook.texture(WebTubes.TEXTURE, state)),
			(pose, buffer) -> WebMorphLayer.weapon(buffer, pose, s, at, way, grow, light));
	}

	/**
	 * Barrage: each stabbing tendril's tip hardens into a blade (the pose stack in body space). Turn about, a long spear
	 * point with barbs swept back, or a hooked blade curving over like a claw, its inner edge pale.
	 */
	private static void blades(TendrilModel model, AvatarRenderState state, PoseStack poseStack, SubmitNodeCollector collector, int light,
		boolean always) {
		model.setupAnim(state);
		java.util.List<net.minecraft.world.phys.Vec3[]> tips = new java.util.ArrayList<>();
		java.util.List<Integer> kinds = new java.util.ArrayList<>();
		for (int t = 0; t < ROOTS.length; t++) {
			if (!model.stabbing[t] && !always || !model.parts[t][0].visible) {
				continue;
			}
			// walk the chain to its tip (in body space, blocks): where it ends, the way it points, and its "up"
			PoseStack chain = new PoseStack();
			model.root().translateAndRotate(chain);
			for (int k = 0; k < SEGMENTS; k++) {
				model.parts[t][k].translateAndRotate(chain);
			}
			org.joml.Matrix4f m = chain.last().pose();
			org.joml.Vector3f end = m.transformPosition(new org.joml.Vector3f(0.0F, 0.0F, (SEGMENT_LENGTH - 0.6F) / 16.0F));
			org.joml.Vector3f dir = m.transformDirection(new org.joml.Vector3f(0.0F, 0.0F, 1.0F)).normalize();
			org.joml.Vector3f up = m.transformDirection(new org.joml.Vector3f(0.0F, -1.0F, 0.0F)).normalize();
			tips.add(new net.minecraft.world.phys.Vec3[] {new net.minecraft.world.phys.Vec3(end.x, end.y, end.z) .scale(16.0),
				new net.minecraft.world.phys.Vec3(dir.x, dir.y, dir.z), new net.minecraft.world.phys.Vec3(up.x, up.y, up.z)});
			// (the red strain's, out all the time, are hooked; during a barrage every stabbing tendril forms a spear)
			kinds.add(model.stabbing[t] ? 0 : 1);
		}
		if (tips.isEmpty()) {
			return;
		}
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(WebStrainLook.texture(WebTubes.TEXTURE, state)), (pose, buffer) -> {
			for (int i = 0; i < tips.size(); i++) {
				net.minecraft.world.phys.Vec3[] tip = tips.get(i);
				blade(buffer, pose, tip[0], tip[1], tip[2], kinds.get(i), light);
			}
		});
	}

	/** One blade tip at {@code at} (pixels), pointing along {@code dir}, {@code up} across it: 0 a spear point, 1 a hooked blade. */
	private static void blade(com.mojang.blaze3d.vertex.VertexConsumer buffer, PoseStack.Pose pose, net.minecraft.world.phys.Vec3 at,
		net.minecraft.world.phys.Vec3 dir, net.minecraft.world.phys.Vec3 up, int kind, int light) {
		net.minecraft.world.phys.Vec3 across = dir.cross(up);
		across = across.lengthSqr() < 1.0E-6 ? new net.minecraft.world.phys.Vec3(1.0, 0.0, 0.0) : across.normalize();
		up = across.cross(dir).normalize();
		if (kind == 0) {
			// the spear: a socket swelling into a long leaf of a point, two barbs swept back from its base
			net.minecraft.world.phys.Vec3 belly = at.add(dir.scale(BLADE_SOCKET));
			net.minecraft.world.phys.Vec3 tip = belly.add(dir.scale(BLADE_POINT));
			WebTubes.prism(buffer, pose, px(at), px(belly), up, 0.8 / 16.0, 0.7 / 16.0, BLADE_WIDTH / 16.0, 0.75 / 16.0, WebTubes.SHEEN, light);
			WebTubes.prism(buffer, pose, px(belly), px(tip), up, BLADE_WIDTH / 16.0, 0.75 / 16.0, 0.03 / 16.0, 0.03 / 16.0, WebTubes.BLACK, light);
			for (int side = -1; side <= 1; side += 2) {
				net.minecraft.world.phys.Vec3 e = up.scale(side * BLADE_WIDTH * 0.85);
				WebTubes.prism(buffer, pose, px(belly.add(e)), px(tip), up, 0.3 / 16.0, 0.3 / 16.0, 0.03 / 16.0, 0.03 / 16.0, WebTubes.BONE, light);
				net.minecraft.world.phys.Vec3 barb = at.add(dir.scale(BLADE_SOCKET * 0.4)).add(up.scale(side * 0.6));
				WebTubes.cord(buffer, pose, px(barb), px(barb.add(up.scale(side * 2.2)).add(dir.scale(-2.4))), 0.5 / 16.0, 0.03 / 16.0, WebTubes.BONE,
					light);
			}
		} else {
			// the hook: a flat blade curving up and over like a claw, broad at the root, its inner (underside) edge pale
			int pieces = 6;
			net.minecraft.world.phys.Vec3 prev = at;
			for (int i = 1; i <= pieces; i++) {
				double f = i / (double)pieces;
				net.minecraft.world.phys.Vec3 p = at.add(dir.scale(BLADE_HOOK * f)).add(up.scale(BLADE_CURVE * f * f));
				double w0 = BLADE_WIDTH * (1.0 - 0.9 * (f - 1.0 / pieces)), w1 = BLADE_WIDTH * (1.0 - 0.9 * f) + 0.03;
				WebTubes.prism(buffer, pose, px(prev), px(p), up, w0 / 16.0, 0.4 / 16.0, w1 / 16.0, 0.3 / 16.0, WebTubes.SHEEN, light);
				// the edge, along the inside of the curve
				net.minecraft.world.phys.Vec3 e0 = prev.add(up.scale(-w0 * 0.85)), e1 = p.add(up.scale(-w1 * 0.85));
				WebTubes.prism(buffer, pose, px(e0), px(e1), up, 0.35 / 16.0, 0.25 / 16.0, 0.2 / 16.0, 0.15 / 16.0, WebTubes.BONE, light);
				prev = p;
			}
		}
	}

	private static net.minecraft.world.phys.Vec3 px(net.minecraft.world.phys.Vec3 v) {
		return v.scale(1.0 / 16.0);
	}

	/** The hand's spike and the arm's blade ({@link WebHeldGrabPose}): where they root on the right arm (pixels, the arm's space) and how far down it they reach. */
	private static final float HELD_SPIKE_X = -1.0F, HELD_SPIKE_Y = 10.0F, HELD_BLADE_Y = 4.0F;
	/** The skewer's cord: its thickness at the shoulder and at the point (pixels), and how far before the mob's middle its blade starts. */
	private static final float SKEWER_ROOT = 2.4F, SKEWER_TIP = 1.3F, SKEWER_BLADE = BLADE_SOCKET + BLADE_POINT;

	/**
	 * (0.16.7) Mauling what the left hand holds ({@link WebHeldGrabPose}), drawn in the model's root space: the stab's
	 * spear point grown out of the right hand, the weapon arm's hooked blade grown along the forearm, and the skewer's
	 * cord from the right shoulder's root straight into the held mob, a spear point on its end. Each grows with the attack
	 * and melts away after it.
	 */
	private static void heldGrab(net.minecraft.client.model.HumanoidModel<?> parent, AvatarRenderState state, PoseStack poseStack,
		SubmitNodeCollector collector, int light) {
		WebHeldGrabPose.Grab grab = state.getData(WebHeldGrabPose.KEY);
		if (grab == null || grab.attack() < 0 || grab.in() <= 0.01F) {
			return;
		}
		float grown = WebHeldGrabPose.grown(grab) * grab.in();
		if (grown <= 0.01F) {
			return;
		}
		int attack = grab.attack();
		boolean red = WebStrainLook.of(state) == com.jaymospowers.power.web.WebSymbioteStrain.RED;
		if (attack == com.jaymospowers.power.web.WebHeldGrab.STAB || attack == com.jaymospowers.power.web.WebHeldGrab.WEAPON) {
			boolean weapon = attack == com.jaymospowers.power.web.WebHeldGrab.WEAPON;
			poseStack.pushPose();
			parent.rightArm.translateAndRotate(poseStack);
			// grown out of the hand (the stab) or along the forearm (the weapon), scaled up from nothing about its root
			float rootY = weapon ? HELD_BLADE_Y : HELD_SPIKE_Y;
			poseStack.translate(HELD_SPIKE_X / 16.0F, rootY / 16.0F, 0.0F);
			poseStack.scale(grown, grown * (weapon ? 1.6F : 1.3F), grown);
			poseStack.translate(-HELD_SPIKE_X / 16.0F, -rootY / 16.0F, 0.0F);
			net.minecraft.world.phys.Vec3 at = new net.minecraft.world.phys.Vec3(HELD_SPIKE_X, rootY, 0.0);
			net.minecraft.world.phys.Vec3 dir = new net.minecraft.world.phys.Vec3(0.0, 1.0, 0.0);
			net.minecraft.world.phys.Vec3 up = new net.minecraft.world.phys.Vec3(0.0, 0.0, -1.0);
			int kind = weapon ? 1 : 0;
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(WebStrainLook.texture(WebTubes.TEXTURE, state)),
				(pose, buffer) -> blade(buffer, pose, at, dir, up, kind, light));
			poseStack.popPose();
		} else if (attack == com.jaymospowers.power.web.WebHeldGrab.SKEWER && grab.target() != null) {
			// the right shoulder's root, through the body's bend, in root space
			PoseStack bodySpace = new PoseStack();
			parent.body.translateAndRotate(bodySpace);
			org.joml.Vector3f r = bodySpace.last().pose().transformPosition(new org.joml.Vector3f(ROOTS[0][0] / 16.0F, ROOTS[0][1] / 16.0F, ROOTS[0][2] / 16.0F));
			net.minecraft.world.phys.Vec3 root = new net.minecraft.world.phys.Vec3(r.x, r.y, r.z).scale(16.0);
			net.minecraft.world.phys.Vec3 target = grab.target();
			net.minecraft.world.phys.Vec3 dir = target.subtract(root);
			if (dir.lengthSqr() < 1.0E-4) {
				return;
			}
			dir = dir.normalize();
			// out to the mob's middle as the attack lands, back again after
			net.minecraft.world.phys.Vec3 end = root.lerp(target, grown);
			net.minecraft.world.phys.Vec3 bladeAt = end.subtract(dir.scale(SKEWER_BLADE * grown));
			net.minecraft.world.phys.Vec3 up = Math.abs(dir.y) > 0.9 ? new net.minecraft.world.phys.Vec3(0.0, 0.0, -1.0) : new net.minecraft.world.phys.Vec3(0.0, -1.0, 0.0);
			net.minecraft.world.phys.Vec3 d = dir;
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(WebStrainLook.texture(WebTubes.TEXTURE, state)), (pose, buffer) -> {
				WebTubes.cord(buffer, pose, px(root), px(bladeAt), SKEWER_ROOT / 16.0, SKEWER_TIP / 16.0, WebTubes.BLACK, light);
				blade(buffer, pose, bladeAt, d, up, red ? 1 : 0, light);
			});
		}
	}

	/**
	 * (0.16.8) An execution's tendrils ({@link WebExecutionPose}), drawn in the model's root space: a cord from each of
	 * the move's shoulder roots ({@link WebExecutionPose#tendrilRoots}) to its hold on the body
	 * ({@link WebExecutionPose#tendrilEnds}: the chest, the neck, the limbs...), reaching out as the key's tendril weight
	 * rises and drawing back as it falls, a spear point or a hooked blade on the ones that pierce.
	 */
	private static void execution(net.minecraft.client.model.HumanoidModel<?> parent, AvatarRenderState state, PoseStack poseStack,
		SubmitNodeCollector collector, int light) {
		WebExecutionPose.Run run = state.getData(WebExecutionPose.KEY);
		if (run == null || run.in() <= 0.01F) {
			return;
		}
		float reach = run.key().tendril() * run.in();
		int[] roots = WebExecutionPose.tendrilRoots(run.move());
		net.minecraft.world.phys.Vec3[] ends = WebExecutionPose.tendrilEnds(run);
		if (reach <= 0.01F || roots.length == 0 || ends == null) {
			return;
		}
		int kind = WebExecutionPose.tendrilBlade(run.move());
		// the roots, through the body's bend, in root space
		PoseStack bodySpace = new PoseStack();
		parent.body.translateAndRotate(bodySpace);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(WebStrainLook.texture(WebTubes.TEXTURE, state)), (pose, buffer) -> {
			for (int i = 0; i < roots.length && i < ends.length; i++) {
				float[] at = ROOTS[roots[i]];
				org.joml.Vector3f r = bodySpace.last().pose().transformPosition(new org.joml.Vector3f(at[0] / 16.0F, at[1] / 16.0F, at[2] / 16.0F));
				net.minecraft.world.phys.Vec3 root = new net.minecraft.world.phys.Vec3(r.x, r.y, r.z).scale(16.0);
				net.minecraft.world.phys.Vec3 d = ends[i].subtract(root);
				if (d.lengthSqr() < 1.0E-4) {
					continue;
				}
				net.minecraft.world.phys.Vec3 dir = d.normalize();
				net.minecraft.world.phys.Vec3 end = root.lerp(ends[i], reach);
				if (kind < 0) {
					// one that winds round: a cord tapering to its tip
					WebTubes.cord(buffer, pose, px(root), px(end), SKEWER_ROOT / 16.0, 0.6 / 16.0, WebTubes.BLACK, light);
					continue;
				}
				net.minecraft.world.phys.Vec3 up = Math.abs(dir.y) > 0.9 ? new net.minecraft.world.phys.Vec3(0.0, 0.0, -1.0) : new net.minecraft.world.phys.Vec3(0.0, -1.0, 0.0);
				net.minecraft.world.phys.Vec3 bladeAt = end.subtract(dir.scale(SKEWER_BLADE * reach));
				WebTubes.cord(buffer, pose, px(root), px(bladeAt), SKEWER_ROOT / 16.0, SKEWER_TIP / 16.0, WebTubes.BLACK, light);
				blade(buffer, pose, bladeAt, dir, up, kind, light);
			}
		});
	}

	/**
	 * Without First-person Model: your own tendrils drawn from your eyes, after the hands (camera space), rising from
	 * behind your shoulders and curling in at the edges of the screen; strikes and grabs reach out in front.
	 */
	static void submitFirstPerson(PoseStack poseStack, SubmitNodeCollector collector, AvatarRenderState avatar) {
		WebSymbioteClient.Tendrils tendrils = avatar.getData(WebSymbioteClient.TENDRILS);
		if (tendrils == null || avatar.isInvisible || FirstPersonCompat.bodyShown()) {
			return;
		}
		if (avatar.getData(WebHeldGrabPose.KEY) != null) {
			// (0.16.7) something held up in your hand: the tendrils keep off the screen (the hand and the mob are the move)
			return;
		}
		if (firstPersonModel == null) {
			firstPersonModel = new TendrilModel(createLayer().bakeRoot());
		}
		// the strike's aim is worked out against the body; here everything is against the view
		float yaw = tendrils.aimYaw() - avatar.yRot * Mth.DEG_TO_RAD;
		float pitch = tendrils.aimPitch() + avatar.xRot * Mth.DEG_TO_RAD;
		float wallYaw = tendrils.wallYaw() - avatar.yRot * Mth.DEG_TO_RAD;
		float wallPitch = tendrils.wallPitch() + avatar.xRot * Mth.DEG_TO_RAD;
		AvatarRenderState own = new AvatarRenderState();
		own.setData(WebSymbioteClient.TENDRILS, new WebSymbioteClient.Tendrils(tendrils.growth(), tendrils.time(), tendrils.strike(), yaw, pitch,
			yaw >= 0.0F ? -1.0F : 1.0F, 0.0F, tendrils.held(), tendrils.armor(), tendrils.wall(), wallYaw, wallPitch, tendrils.heavy(),
			tendrils.variant(), true, tendrils.combo(), tendrils.rear(), tendrils.hit(), tendrils.feral(), tendrils.roar(), tendrils.tethers(), null));
		own.ageInTicks = avatar.ageInTicks;
		// the weapon on a tendril, against the view too
		WebMorphLayer.Strike strike = avatar.getData(WebMorphLayer.KEY);
		own.setData(WebMorphLayer.KEY, strike == null ? null : new WebMorphLayer.Strike(strike.weapon(), strike.side(), strike.age(),
			strike.aimYaw() - avatar.yRot * Mth.DEG_TO_RAD, strike.aimPitch() - avatar.xRot * Mth.DEG_TO_RAD, strike.reach(), strike.tendril()));
		own.setData(WebMorphLayer.GATHER, avatar.getData(WebMorphLayer.GATHER));
		own.setData(WebStrainLook.STRAIN, avatar.getData(WebStrainLook.STRAIN));
		// struck: they flail in front of your eyes too
		own.setData(WebSymbioteClient.FLAIL, avatar.getData(WebSymbioteClient.FLAIL));
		poseStack.pushPose();
		poseStack.translate(0.0F, FP_ROOT_UP, FP_ROOT_BACK);
		// camera space to model space: model -Z is ahead, -Y up, +X the wearer's left
		poseStack.scale(-FP_SCALE, -FP_SCALE, FP_SCALE);
		int tint = formTint(avatar);
		collector.submitModel(firstPersonModel, own, poseStack, RenderTypes.entityCutout(skin(avatar, tint)), avatar.lightCoords,
			OverlayTexture.NO_OVERLAY, tint != 0 ? tint : -1, null, 0);
		if (tendrils.combo() == WebTendrilCombos.BARRAGE) {
			blades(firstPersonModel, own, poseStack, collector, avatar.lightCoords, false);
		}
		heads(firstPersonModel, own, poseStack, collector, avatar.lightCoords);
		poseStack.popPose();
	}

	/**
	 * A wearer's tendrils in Living Armor's ported form (SymbioteSuitRenderer) take that form's colour when it's one of the
	 * mutations, not the strain's own ({@code SymbioteFormTint}); 0 otherwise.
	 */
	static int formTint(AvatarRenderState state) {
		if (state.getData(WebSymbioteClient.INTERMEDIARY) == null || WebSuitGrowth.bigBody(state)) {
			return 0;
		}
		return com.jaymospowers.client.power.web.model.SymbioteFormTint.of(
			com.jaymospowers.client.power.web.model.SymbioteSuitRenderer.resolve(state), WebStrainLook.of(state));
	}

	/** The tendrils' texture: the strain's own, or (tinted) the pale strain's, which takes a tint's colour truest. */
	private static net.minecraft.resources.Identifier skin(net.minecraft.client.renderer.entity.state.EntityRenderState state, int tint) {
		return tint != 0 ? WebStrainLook.texture(TEXTURE, com.jaymospowers.power.web.WebSymbioteStrain.WHITE) : WebStrainLook.texture(TEXTURE, state);
	}

	/**
	 * A mob the symbiote rides (a behemoth, or a mob it inhabits; see WebBehemothClient): the same Living Armor tendrils
	 * out of its back, from the mob's own model space (the pose stack as its render layers get it), rooted
	 * {@code rootY}, {@code rootZ} (model pixels: down from the model's top, back from its middle) and drawn
	 * {@code size} times a player's. Its lashes and slams swing them as a wearer's strikes do.
	 */
	static void submitOnMob(PoseStack poseStack, SubmitNodeCollector collector, int light,
		net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, WebSymbioteClient.Tendrils tendrils, float rootY, float rootZ,
		float size, boolean body) {
		if (mobModel == null) {
			mobModel = new TendrilModel(createLayer().bakeRoot());
			mobStrands = new WebSlender.Strands(WebSlender.RED_STRANDS, WebSlender.TAPER);
			mobBigStrands = new WebSlender.Strands(WebHulk.STRANDS, 1.0F);
		}
		AvatarRenderState own = new AvatarRenderState();
		own.setData(WebSymbioteClient.TENDRILS, tendrils);
		own.ageInTicks = state.ageInTicks;
		own.walkAnimationPos = state.walkAnimationPos;
		own.walkAnimationSpeed = state.walkAnimationSpeed;
		own.setData(WebStrainLook.STRAIN, state.getData(WebStrainLook.STRAIN));
		// (only a humanoid it rides in the strain's body wears that body's tendrils and strands: WebHostBody)
		own.setData(OWN_ROOTS, body ? null : Boolean.TRUE);
		own.setData(WebSlender.AIR, state.getData(WebSlender.AIR));
		own.setData(com.jaymospowers.client.limbs.LimbPose.KEY, state.getData(com.jaymospowers.client.limbs.LimbPose.KEY));
		poseStack.pushPose();
		poseStack.translate(0.0F, rootY / 16.0F, rootZ / 16.0F);
		poseStack.scale(size, size, size);
		// (a humanoid in a mutation's form: that form's colour)
		AvatarRenderState hostBody = state.getData(WebHostBody.BODY);
		int tint = hostBody == null ? 0 : com.jaymospowers.client.power.web.model.SymbioteFormTint.of(hostBody.getData(WebHostBody.INTERMEDIARY), WebStrainLook.of(state));
		net.minecraft.resources.Identifier skin = skin(state, tint);
		collector.submitModel(mobModel, own, poseStack, RenderTypes.entityCutout(skin), light, OverlayTexture.NO_OVERLAY,
			tint != 0 ? tint : -1, null, state.outlineColor);
		if (body) {
			collector.submitModel(WebSuitGrowth.slender(own) ? mobStrands : mobBigStrands, own, poseStack, RenderTypes.entityCutout(skin), light, OverlayTexture.NO_OVERLAY,
				tint != 0 ? tint : -1, null, state.outlineColor);
		}
		poseStack.popPose();
	}

	/**
	 * Hung off a wall by Tendril Grab, drawn the way Wall Crawl's walkers are: each tethered tendril a jointed limb from
	 * its root to its bite (the chord, model space, blocks; reaching out one after another over
	 * {@link #TETHER_REACH_TICKS}), its knee jutting out from the wall. As {@link WebTendrilWalk#legs} lays them out, for
	 * {@link #bend}; the hold itself (the elastic pull back to the bites) is the server's, as before.
	 */
	static float[] tetherLegs(net.minecraft.world.entity.player.Player player, WebSymbiote.Wall wall, float partial) {
		float[] out = new float[ROOTS.length * 6];
		float scale = player.getScale();
		float bodyYaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
		net.minecraft.world.phys.Vec3 feet = player.getPosition(partial);
		double yaw = bodyYaw * Mth.DEG_TO_RAD;
		net.minecraft.world.phys.Vec3 ahead = new net.minecraft.world.phys.Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
		net.minecraft.world.phys.Vec3 left = new net.minecraft.world.phys.Vec3(ahead.z, 0.0, -ahead.x);
		float age = player.level().getGameTime() - wall.landed() + partial;
		net.minecraft.world.phys.Vec3 normal = net.minecraft.core.Direction.from3DDataValue(wall.face()).getUnitVec3();
		net.minecraft.world.phys.Vec3 drift = feet.subtract(wall.rest());
		drift = drift.subtract(normal.scale(drift.dot(normal))).scale(WebSymbiote.TETHER_FOLLOW);
		com.jaymospowers.power.web.WebSymbioteStrain strain = com.jaymospowers.power.web.WebSymbioteStrains.of(player);
		int t = FIRST_TETHER - 1;
		for (int i = 0; i < wall.points().size(); i++) {
			// the next tendril the strain has (the white one has fewer to tether with)
			do {
				t++;
			} while (t < FIRST_SPARE && !owns(strain, t));
			if (t >= FIRST_SPARE) {
				break;
			}
			// (from where they root on the strain's own body, as they're drawn: walkRoots)
			float[] r = walkRoots(player)[t];
			net.minecraft.world.phys.Vec3 root = feet.add(left.scale(r[0] / 16.0F * scale)).add(0.0, (24.0F - r[1]) / 16.0F * scale, 0.0)
				.subtract(ahead.scale(r[2] / 16.0F * scale));
			float reach = Mth.clamp((age - i) / TETHER_REACH_TICKS, 0.0F, 1.0F);
			// reaching out: from just off the back toward the bite
			net.minecraft.world.phys.Vec3 chord = wall.points().get(i).add(drift).subtract(root).scale(Math.max(0.05F, reach));
			out[t * 6] = (float)chord.dot(left);
			out[t * 6 + 1] = (float)-chord.y;
			out[t * 6 + 2] = (float)-chord.dot(ahead);
			out[t * 6 + 3] = (float)normal.dot(left);
			out[t * 6 + 4] = (float)-normal.y;
			out[t * 6 + 5] = (float)-normal.dot(ahead);
		}
		return out;
	}

	/**
	 * (Andy, 2026-12-16) Planted for the get-up, wrapped round the body limp, reaching down in a fall, or the perch
	 * ({@link WebTendrilLimbs#legs}): their chords and bows from where they root on the strain's own body, or null.
	 */
	static float @org.jspecify.annotations.Nullable [] limbLegs(net.minecraft.world.entity.player.Player player,
		com.jaymospowers.client.limbs.LimbPose.Frame frame, float partial) {
		return WebTendrilLimbs.legs(player, frame, walkRoots(player), com.jaymospowers.power.web.WebSymbioteStrains.of(player), partial);
	}

	/** Climbing: the walking tendrils' chords and bows (see {@link WebTendrilWalk#legs}), or null when not climbing. */
	static float @org.jspecify.annotations.Nullable [] walk(net.minecraft.world.entity.player.Player player, float partial) {
		return WebTendrilWalk.legs(player, partial, walkRoots(player));
	}

	/** Where the tendrils root, as WebTendrilWalk and tetherLegs measure from: on the strain's own body, its roots (WebSlender, WebHulk). */
	private static float[][] walkRoots(net.minecraft.world.entity.player.Player player) {
		if (!com.jaymospowers.power.web.WebSymbiote.armored(player)) {
			return ROOTS;
		}
		return com.jaymospowers.power.web.WebSymbioteStrains.of(player) == com.jaymospowers.power.web.WebSymbioteStrain.RED ? SLENDER_ROOTS : BIG_ROOTS;
	}

	/**
	 * The roots the tendrils walk from on the slender body: its own for the eight, the spares' as ever, all measured from
	 * its neck, which sits {@code WebSlender.BODY_LIFT} above a player's (WebTendrilWalk reads them from a player's).
	 */
	private static final float[][] SLENDER_ROOTS = bodyRoots(WebSlender.TENDRIL_REST, WebSlender.BODY_LIFT);
	/** The same on the big body (its neck {@code WebHulkMesh.BODY_LIFT} up). */
	private static final float[][] BIG_ROOTS = bodyRoots(WebHulk.TENDRIL_REST, WebHulkMesh.BODY_LIFT);

	private static float[][] bodyRoots(float[][] rest, float lift) {
		float[][] out = new float[ROOTS.length][];
		for (int t = 0; t < ROOTS.length; t++) {
			// (the red one's four more on the slender body: WebSlender.RED_REST)
			float[] r = t < rest.length ? rest[t] : rest == WebSlender.TENDRIL_REST && t >= FIRST_RED && t < FIRST_RED_SPARE
				? WebSlender.RED_REST[t - FIRST_RED] : ROOTS[t];
			out[t] = new float[] {r[0], r[1] - lift, r[2]};
		}
		return out;
	}

	/**
	 * A walking tendril as a rigid limb from its root to its planted tip ({@code chord} away, in blocks, model space):
	 * straight to a knee, then straight on to the tip. The knee juts out toward {@code bow} (the surface's outward way)
	 * as far as the limb's fixed length ({@link WebTendrilWalk#LIMB}) needs; only a tip planted further than that
	 * stretches it. Each segment is turned (against the one before it) to lie along its section.
	 */
	private static void bend(ModelPart[] chain, float cx, float cy, float cz, float bx, float by, float bz, float growth) {
		org.joml.Vector3f chord = new org.joml.Vector3f(cx, cy, cz).mul(16.0F);
		float len = chord.length();
		if (len < 1.0E-3F) {
			return;
		}
		org.joml.Vector3f bow = new org.joml.Vector3f(bx, by, bz);
		bow.sub(new org.joml.Vector3f(chord).mul(bow.dot(chord) / (len * len)));
		if (bow.lengthSquared() < 1.0E-6F) {
			bow.set(0.0F, -1.0F, 0.0F);
		}
		bow.normalize();
		float limb = Math.max(WebTendrilWalk.LIMB, len / WebTendrilWalk.STRAIGHTEST);
		// the knee sits where segment KNEE starts
		float upper = limb * WebTendrilWalk.KNEE * (SEGMENT_LENGTH - 0.4F) / CHAIN;
		float lower = limb - upper;
		float along = (upper * upper - lower * lower + len * len) / (2.0F * len);
		float out = Mth.sqrt(Math.max(0.0F, upper * upper - along * along));
		org.joml.Vector3f knee = new org.joml.Vector3f(chord).mul(along / len).add(new org.joml.Vector3f(bow).mul(out));
		// grown out along the limb as the tendrils bud
		float size = limb / CHAIN * Math.max(0.05F, growth);
		org.joml.Quaternionf frame = new org.joml.Quaternionf();
		org.joml.Quaternionf inverse = new org.joml.Quaternionf();
		for (int k = 0; k < SEGMENTS; k++) {
			org.joml.Vector3f dir = k < WebTendrilWalk.KNEE ? new org.joml.Vector3f(knee) : new org.joml.Vector3f(chord).sub(knee);
			if (dir.lengthSquared() < 1.0E-8F) {
				dir.set(0.0F, 0.0F, 1.0F);
			}
			dir.normalize();
			frame.invert(inverse);
			inverse.transform(dir);
			ModelPart part = chain[k];
			part.yRot = (float)Math.atan2(dir.x, dir.z);
			part.xRot = (float)-Math.asin(Mth.clamp(dir.y, -1.0F, 1.0F));
			part.zRot = 0.0F;
			part.xScale = k == 0 ? size : 1.0F;
			part.yScale = k == 0 ? size : 1.0F;
			part.zScale = k == 0 ? size : 1.0F;
			part.visible = true;
			frame.mul(new org.joml.Quaternionf().rotationZYX(0.0F, part.yRot, part.xRot));
		}
	}

	/** Eases 0-1. */
	private static float smooth(float x) {
		x = Mth.clamp(x, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	/**
	 * The base yaw that points a tendril {@code yaw} radians off straight ahead (+ to the wearer's right, as the strike's
	 * aim is measured), taken the short way round from {@code rest} (a right-hand tendril, rest below 0, doesn't swing
	 * round the left of the body). With it, the base's xRot is simply the elevation (+ up): the cords are built
	 * pointing back (+Z), and model space has +Y down and +X on the wearer's left.
	 */
	static float aimYaw(float yaw, float rest) {
		float aim = Mth.PI + yaw;
		if (rest < 0.0F && aim > 0.0F) {
			aim -= Mth.TWO_PI;
		}
		return aim;
	}

	/** The tendrils' pose, worked out per wearer at draw time. */
	private static final class TendrilModel extends Model<AvatarRenderState> {
		private final ModelPart[][] parts = new ModelPart[ROOTS.length][SEGMENTS];
		/** Which ones are stabbing in a barrage (they wear blade tips), as last posed. */
		private final boolean[] stabbing = new boolean[ROOTS.length];
		/** The weapon on a tendril, as last posed: the one wearing the head (-1 none), its strike, and how grown the head is. */
		private int weaponTendril = -1;
		private WebMorphLayer.Strike weaponStrike;
		private float weaponGrow;

		TendrilModel(ModelPart root) {
			super(root, RenderTypes::entityCutout);
			for (int t = 0; t < ROOTS.length; t++) {
				ModelPart part = root.getChild("tendril" + t);
				this.parts[t][0] = part;
				for (int k = 1; k < SEGMENTS; k++) {
					part = part.getChild("s" + k);
					this.parts[t][k] = part;
				}
			}
		}

		@Override
		public void setupAnim(AvatarRenderState state) {
			super.setupAnim(state);
			java.util.Arrays.fill(this.stabbing, false);
			WebSymbioteClient.Tendrils tendrils = state.getData(WebSymbioteClient.TENDRILS);
			if (tendrils == null) {
				return;
			}
			float growth = tendrils.growth();
			float time = tendrils.time();
			boolean fp = tendrils.firstPerson();
			// they bud from tiny pods on the back and grow out to their full thickness and length
			float eased = growth * growth * (3.0F - 2.0F * growth);
			float thick = Mth.lerp(Mth.sqrt(growth), 0.3F, 1.3F);
			float length = Mth.lerp(eased, 0.04F, 1.3F);

			// the strike's swing (the same for every striker)
			float strike = tendrils.strike();
			boolean heavy = tendrils.heavy();
			int variant = tendrils.variant();
			int combo = tendrils.combo();
			// where it stops rearing and where it lands (a strike's own, a frenzy's quick one, a combo's, a thrash's cycle)
			float rearShare = tendrils.rear();
			float hitShare = tendrils.hit();
			float feral = tendrils.feral();
			float weight = 0.0F, swing = 0.0F;
			if (strike >= 0.0F) {
				if (strike < rearShare) {
					// rearing (or drawing out to the side)
					weight = smooth(strike / rearShare);
				} else if (strike < hitShare) {
					// coming in, faster and faster: lands at the hit
					weight = 1.0F;
					float k = (strike - rearShare) / (hitShare - rearShare);
					swing = k * k;
				} else {
					// following through, then easing back to rest
					float f = (strike - hitShare) / (1.0F - hitShare);
					weight = 1.0F - smooth(f * 1.4F - 0.4F);
					swing = 1.0F + FOLLOW_THROUGH * Math.min(1.0F, f * 3.0F);
				}
			}
			float strikeYaw, strikePitch, curlX, curlY;
			float sweepSide = variant == WebSymbiote.STRIKE_SWIPE_LEFT ? 1.0F : -1.0F;
			if (variant == WebSymbiote.STRIKE_SLAM) {
				strikeYaw = tendrils.aimYaw();
				strikePitch = Mth.lerp(swing, SLAM_HIGH, tendrils.aimPitch() - SLAM_DIP);
				curlX = Mth.lerp(Math.min(1.0F, swing), CURL_REARED, CURL_STRIKE);
				curlY = 0.0F;
			} else {
				strikeYaw = tendrils.aimYaw() - sweepSide * SWIPE_WIDE * (1.0F - swing);
				strikePitch = tendrils.aimPitch() + SWIPE_LIFT;
				curlX = CURL_STRIKE * 0.5F;
				// the cord trails behind the sweep
				curlY = -sweepSide * CURL_SWIPE * (swing > 1.0F ? -1.0F : 1.0F);
			}
			// a slam strikes with the tendrils on the target's side; a swipe with those on the side it sweeps from
			float strikers = variant == WebSymbiote.STRIKE_SLAM ? tendrils.side() : sweepSide;
			float stretch = 1.0F + (heavy ? STRETCH_HEAVY : STRETCH) * weight * Math.min(1.0F, swing) + (fp ? STRETCH_FIRST_PERSON * weight : 0.0F);
			// moving, they stream back behind you, rippling (climbing, the walkers are planted limbs; see bend)
			float drag = fp ? 0.0F : smooth(Mth.clamp(state.walkAnimationSpeed / DRAG_SPEED, 0.0F, 1.0F));
			// where each grows from: its glob (WebGooGlobs), or its old root
			float[] globs = state.getData(WebGooGlobs.ROOTS);
			if (globs != null && globs.length < ROOTS.length * WebGooGlobs.STRIDE) {
				globs = null;
			}
			// struck: thrashing, easing out at the end
			Float flailAt = state.getData(WebSymbioteClient.FLAIL);
			float hitFlail = flailAt == null ? 0.0F : 1.0F - smooth((flailAt - (WebSymbiote.FLAIL_TICKS - HIT_FLAIL_EASE)) / HIT_FLAIL_EASE);

			// (on the strain's own body, the slender or the big, they root on its back and shoulders: WebSlender, WebHulk)
			boolean onBody = tendrils.armor() && state.getData(OWN_ROOTS) == null;
			boolean slender = onBody && WebSuitGrowth.slender(state);
			float[][] rest = slender ? WebSlender.TENDRIL_REST : onBody ? WebHulk.TENDRIL_REST : null;
			Float airborne = state.getData(WebSlender.AIR);
			float pounce = airborne == null ? 0.0F : airborne;
			com.jaymospowers.power.web.WebSymbioteStrain strain = WebStrainLook.of(state);
			int[] barrageSlot = null;
			int barrageCount = 0;
			if (combo == WebTendrilCombos.BARRAGE && tendrils.tethers() == null) {
				barrageSlot = new int[ROOTS.length];
				barrageCount = barrageSlots(strain, tendrils.held(), tendrils.legs(), barrageSlot);
			}
			for (int t = 0; t < ROOTS.length; t++) {
				float[] r = ROOTS[t];
				// (on the strain's own body each has its own rest, size and length: WebSlender.TENDRIL_REST, WebHulk.TENDRIL_REST;
				// the red one's four more on its slender body, WebSlender.RED_REST)
				float[] sl = rest == null ? null : t < rest.length ? rest[t]
					: slender && t >= FIRST_RED && t < FIRST_RED_SPARE ? WebSlender.RED_REST[t - FIRST_RED] : null;
				float tThick = sl != null ? thick * sl[6] * (slender ? WebSlender.LEAN : 1.0F) : thick, tLength = sl != null ? length * sl[7] : length;
				boolean upper = r[1] < UPPER_ROOT_Y;
				float side = Math.signum(r[0]);
				ModelPart base = this.parts[t][0];
				// its root, and which way it leans out and tilts (at rest, and streaming back on the move): out of its glob,
				// along the surface's outward way; on its old root, as it always was
				float on = 0.0F;
				float leanYaw = r[3], leanPitch = r[4];
				float dragYaw = r[3] * (1.0F - DRAG_NARROW * drag), dragPitch = r[4] * (1.0F - DRAG_LOWER * drag);
				if (globs != null) {
					int o = t * WebGooGlobs.STRIDE;
					base.x = globs[o];
					base.y = globs[o + 1];
					base.z = globs[o + 2];
					on = globs[o + 6];
					if (on > 0.0F) {
						float nx = globs[o + 3], ny = globs[o + 4], nz = globs[o + 5];
						float gYaw = (float)Math.atan2(nx, nz);
						float gPitch = (float)-Math.asin(Mth.clamp(ny, -1.0F, 1.0F)) + GLOB_TILT;
						// on the move: swung round toward straight back (a little out to its side, a little down)
						float k = drag * GLOB_DRAG;
						float bx = Mth.lerp(k, nx, side * 0.3F), by = Mth.lerp(k, ny, 0.15F), bz = Mth.lerp(k, nz, 1.0F);
						float bl = Math.max(1.0E-4F, Mth.sqrt(bx * bx + by * by + bz * bz));
						float bYaw = (float)Math.atan2(bx, bz);
						float bPitch = (float)-Math.asin(Mth.clamp(by / bl, -1.0F, 1.0F)) + GLOB_TILT * (1.0F - drag);
						leanYaw = Mth.lerp(on, leanYaw, gYaw);
						leanPitch = Mth.lerp(on, leanPitch, gPitch);
						dragYaw = Mth.lerp(on, dragYaw, bYaw);
						dragPitch = Mth.lerp(on, dragPitch, bPitch);
					}
				} else {
					base.x = r[0];
					base.y = r[1];
					base.z = r[2];
				}
				if (sl != null) {
					// the slender body: off its back and shoulders, rising and curling over (never out in front)
					base.x = sl[0];
					base.y = sl[1];
					base.z = sl[2];
					leanYaw = sl[3];
					leanPitch = sl[4];
					dragYaw = sl[3] * (1.0F - DRAG_NARROW * drag);
					dragPitch = sl[4] * (1.0F - DRAG_LOWER * drag);
				}
				// the top two (right, left) are the ones that reach out and hold: while holding, they're drawn reaching
				base.visible = !(t == 0 && (tendrils.held() & 1) != 0 || t == 1 && (tendrils.held() & 2) != 0);
				float[] legs = tendrils.legs();
				if (!owns(strain, t) || spare(t) && legs == null) {
					// a spare: only out while the others walk
					base.visible = false;
					continue;
				}
				if (legs != null && (legs[t * 6] != 0.0F || legs[t * 6 + 1] != 0.0F || legs[t * 6 + 2] != 0.0F)) {
					// walking you along: bowed out from the back, its tip planted (or stepping) on whatever it holds
					bend(this.parts[t], legs[t * 6], legs[t * 6 + 1], legs[t * 6 + 2], legs[t * 6 + 3], legs[t * 6 + 4], legs[t * 6 + 5], eased);
					continue;
				}
				if (slender && (t >= WebSlender.SKITTER_FIRST && t < FIRST_SPARE || t >= FIRST_RED + 2) && legs == null && weight <= 0.0F && combo < 0 && drag > WebSlender.SKITTER_FROM
					&& !fp && tendrils.tethers() == null && !state.isFallFlying && !state.isPassenger && state.swimAmount <= 0.0F) {
					// the slender body on the move: its low tendrils plant on the ground and stride with its legs, out to
					// each side and behind, lifting and reaching on in step (a skitter, its favourite way about)
					float phase = state.walkAnimationPos * 0.6662F + (side > 0.0F ? Mth.PI : 0.0F) + WebSlender.SKITTER_LAG;
					float tx = sl[0] + side * WebSlender.SKITTER_WIDE;
					float ty = WebSlender.GROUND_BELOW - Math.max(0.0F, Mth.sin(phase)) * WebSlender.SKITTER_LIFT;
					float tz = WebSlender.SKITTER_BACK + Mth.cos(phase) * WebSlender.SKITTER_STRIDE;
					bend(this.parts[t], (tx - base.x) / 16.0F, (ty - base.y) / 16.0F, (tz - base.z) / 16.0F, side, -0.6F, 0.4F, eased);
					continue;
				}
				if (barrageSlot != null && barrageCount > 0 && barrageSlot[t] >= 0 && base.visible) {
					// stabbing, one right after the other: every available tendril forms a spear and takes its turn,
					// synced to the server's stab cadence (carnage has the most tendrils and attacks the fastest)
					float every = WebTendrilCombos.barrageEvery(strain);
					float comboTicks = Math.max(0.0F, tendrils.strike()) * WebTendrilCombos.BARRAGE_MAX_TICKS;
					float period = barrageCount * every;
					float firstHit = (barrageSlot[t] + 1) * every;
					float cycle = Math.max(0.0F, (float)Math.floor((comboTicks - firstHit) / period + 0.5F));
					float dt = comboTicks - (firstHit + cycle * period);
					// each tendril cocks from its own angle around the body (high, wide, low) before lunging straight in
					float yawOff = -side * (STAB_OUT + Math.abs(r[0]) * 0.06F);
					float pitchOff = STAB_UP * 0.5F + (4.0F - r[1]) * 0.09F;
					float cock, reach, curl, active;
					if (dt < -(STAB_WINDUP + STAB_THRUST) || dt > STAB_IMPALE + STAB_RETRACT) {
						active = 0.0F;
						cock = STAB_POISED;
						reach = Mth.lerp(STAB_POISED, 1.0F, STAB_SHORT);
						curl = STAB_WAIT_CURL;
					} else if (dt < -STAB_THRUST) {
						float p = smooth((dt + STAB_WINDUP + STAB_THRUST) / STAB_WINDUP);
						active = p;
						cock = Mth.lerp(p, STAB_POISED, 1.0F);
						reach = fp ? Mth.lerp(p, 0.1F, STAB_SHORT) : Mth.lerp(cock, 1.0F, STAB_SHORT);
						curl = STAB_WAIT_CURL * (1.0F - p);
					} else if (dt < 0.0F) {
						float k = (dt + STAB_THRUST) / STAB_THRUST;
						float lunge = k * k;
						active = 1.0F;
						cock = 1.0F - lunge;
						reach = Mth.lerp(lunge, STAB_SHORT, STAB_LONG);
						curl = 0.0F;
					} else if (dt < STAB_IMPALE) {
						active = 1.0F;
						cock = 0.0F;
						reach = STAB_LONG;
						curl = 0.0F;
					} else {
						float p = smooth((dt - STAB_IMPALE) / STAB_RETRACT);
						active = 1.0F - p;
						cock = Mth.lerp(p, 0.0F, STAB_POISED);
						reach = fp ? Mth.lerp(p, STAB_LONG, 0.1F) : Mth.lerp(p, STAB_LONG, Mth.lerp(STAB_POISED, 1.0F, STAB_SHORT));
						curl = STAB_WAIT_CURL * p;
					}
					if (fp && active <= 0.01F) {
						base.visible = false;
						continue;
					}
					base.yRot = aimYaw(tendrils.aimYaw() + yawOff * cock, r[3]);
					base.xRot = tendrils.aimPitch() + pitchOff * cock;
					base.xScale = tThick;
					base.yScale = tThick;
					base.zScale = tLength * reach * (fp ? 1.0F + STRETCH_FIRST_PERSON : 1.0F);
					this.stabbing[t] = true;
					// rigid as a spear while lunging, gently coiled while waiting its turn
					for (int k = 1; k < SEGMENTS; k++) {
						ModelPart segment = this.parts[t][k];
						segment.xRot = curl;
						segment.yRot = 0.0F;
						segment.xScale = 1.0F;
						segment.yScale = 1.0F;
					}
					continue;
				}
				// a wild one never settles: quicker sway, and now and then a tendril jerks out on its own
				float sway = Mth.sin(time * (0.07F + FERAL_SWAY * feral) + t * 1.3F) * 0.2F;
				float jerk = (float)Math.pow(Math.max(0.0F, Mth.sin(time * 0.31F + t * 2.7F) * Mth.sin(time * 0.13F + t * 1.1F)), 8.0)
					* FERAL_JERK * feral;
				sway = sway + jerk;
				float restYaw = dragYaw + sway * 0.5F;
				float restPitch = dragPitch + sway;
				// rearing while they work: the rest lifted high and curled over like claws (a striker eases from this into its
				// strike) (WebSlender.REAR_*)
				boolean rearing = slender && (tendrils.strike() >= 0.0F || combo >= 0 || tendrils.held() != 0);
				if (rearing) {
					restPitch += WebSlender.REAR_LIFT;
				}
				if (slender && pounce > 0.0F && !rearing && tendrils.legs() == null) {
					// pouncing: flared out wide behind it (WebSlender.FLARE_*)
					restYaw *= 1.0F + WebSlender.FLARE_WIDE * pounce;
					restPitch += WebSlender.FLARE_LIFT * pounce;
				}
				float restCurlX = Mth.lerp(drag, sl != null ? sl[5] : 0.28F, DRAG_CURL) + (rearing ? WebSlender.REAR_CURL : 0.0F);
				float restCurlY = 0.0F;
				float restLength = tLength;
				com.jaymospowers.client.limbs.LimbPose.Frame limbs = state.getData(com.jaymospowers.client.limbs.LimbPose.KEY);
				if (limbs != null && legs == null && !fp && combo < 0 && tendrils.wall() == 0) {
					// (Andy, 2026-12-17) the spread pose, breathing, the mood and the fidgets (WebTendrilLimbs.rest)
					float[] moved = WebTendrilLimbs.rest(limbs, t, side, upper, restYaw, restPitch, restCurlX, restLength, state.bodyRot);
					restYaw = moved[0];
					restPitch = moved[1];
					restCurlX = moved[2];
					restLength = moved[3];
				}
				if (fp && upper && !onBody) {
					// your own, from your eyes: forward over the shoulders, curling in at the edges of the view
					// (not on the strain's own body: its crown is the big body's size and would fill the view in slabs; it
					// keeps to the back and shoulders there too, Andy: "never out the front")
					float fpSway = Mth.sin(time * 0.09F + t * 1.7F) * FP_SWAY;
					restYaw = aimYaw(-side * (FP_YAW + fpSway), side);
					restPitch = FP_PITCH + fpSway * 0.5F;
					restCurlX = FP_CURL_DOWN;
					restCurlY = side * FP_CURL_IN;
					restLength = tLength * FP_LENGTH;
				}
				// a combo: every upper tendril joins in, from both sides
				boolean striking = weight > 0.0F && upper && (side == strikers || combo >= 0);
				float w = striking ? weight : 0.0F;
				float tYaw = strikeYaw, tPitch = strikePitch, tCurlX = curlX, tCurlY = curlY;
				if (combo == WebTendrilCombos.CLAP) {
					// each side hauled out wide, then clapped in to meet in the middle (crossing a little after)
					tYaw = tendrils.aimYaw() - side * CLAP_WIDE * (1.0F - swing);
					tPitch = tendrils.aimPitch() + CLAP_LIFT * (1.0F - Math.min(1.0F, swing));
					tCurlX = CURL_STRIKE * 0.5F;
					tCurlY = -side * CURL_SWIPE * (swing > 1.0F ? -1.0F : 1.0F);
				} else if (combo == WebTendrilCombos.SHATTER) {
					// both reared high and wide, then brought down together
					tYaw = tendrils.aimYaw() - side * SHATTER_SPREAD * (1.0F - Math.min(1.0F, swing));
				}
				base.yRot = Mth.lerp(w, restYaw, aimYaw(tYaw, restYaw));
				base.xRot = Mth.lerp(w, restPitch, tPitch);
				base.xScale = tThick;
				base.yScale = tThick;
				base.zScale = restLength * (striking ? stretch : 1.0F);
				float segCurlX = Mth.lerp(w, restCurlX, tCurlX);
				float segCurlY = Mth.lerp(w, restCurlY, tCurlY);
				float calm = 1.0F - w;
				if (tendrils.wall() == 1) {
					// every one of them reaching for the wall, spread a little
					calm = 0.0F;
					segCurlX = CURL_STRIKE * 0.3F;
					segCurlY = 0.0F;
					base.yRot = aimYaw(tendrils.wallYaw() - r[3] * 0.25F, r[3]);
					base.xRot = tendrils.wallPitch() - (r[1] - 4.0F) * 0.04F;
					base.zScale = tLength * 1.6F * (fp ? 1.0F + STRETCH_FIRST_PERSON : 1.0F);
				} else if (tendrils.wall() == 2 && tendrils.tethers() == null) {
					// back to the wall: fanned out straight behind, driven into it
					calm = 0.0F;
					segCurlX = 0.0F;
					segCurlY = 0.0F;
					base.yRot = r[3] * 0.85F;
					base.xRot = (r[1] - 4.0F) * 0.13F;
					base.zScale = tLength * 1.15F;
				}
				float[] tethers = tendrils.tethers();
				if (tethers != null && t >= FIRST_TETHER && tethers[t * 3 + 2] > 0.0F) {
					// on its tether: drawn straight and taut to its spot, thrumming with the strain
					base.visible = !fp;
					float thrum = Mth.sin(state.ageInTicks * 2.3F + t * 1.9F) * TETHER_THRUM;
					base.yRot = aimYaw(tethers[t * 3], r[3]);
					base.xRot = tethers[t * 3 + 1] + thrum;
					base.xScale = tThick * TETHER_THICK;
					base.yScale = tThick * TETHER_THICK;
					base.zScale = tethers[t * 3 + 2] * 16.0F / CHAIN;
					for (int k = 1; k < SEGMENTS; k++) {
						ModelPart segment = this.parts[t][k];
						segment.xRot = thrum * 0.5F;
						segment.yRot = 0.0F;
						segment.xScale = 1.0F;
						segment.yScale = 1.0F;
					}
					continue;
				}
				if (tethers != null && t >= FIRST_TETHER) {
					// not bitten in yet: reaching back for the wall
					base.yRot = r[3] * 0.85F;
					base.xRot = (r[1] - 4.0F) * 0.13F;
				}
				float roar = tendrils.roar();
				if (roar >= 0.0F) {
					// roaring: every one of them thrashing wildly, then flung out wide and long as it roars, then settling
					float blast = WebSymbiote.ROAR_BLAST_AT / (float)WebSymbiote.ROAR_TICKS;
					float fling = roar < blast - FLING_LEAD ? 0.0F : roar < blast ? smooth((roar - blast + FLING_LEAD) / FLING_LEAD)
						: 1.0F - smooth((roar - blast) / (1.0F - blast));
					float thrash = 1.0F - fling;
					float a = state.ageInTicks * FLAIL_SPEED;
					// (out of a glob: round its outward way, and flung straight out along it)
					float flailYaw = Mth.lerp(on, r[3] * 1.3F, leanYaw) + Mth.sin(a + t * 2.3F) * FLAIL_YAW + Mth.sin(a * 1.9F + t) * 0.3F;
					float flailPitch = leanPitch * 0.7F + Mth.sin(a * 1.2F + t * 1.7F) * FLAIL_PITCH;
					base.yRot = Mth.lerp(fling, flailYaw, Mth.lerp(on, r[3] * FLING_WIDE, leanYaw));
					base.xRot = Mth.lerp(fling, flailPitch, leanPitch * 0.6F);
					base.zScale = tLength * (1.0F + FLING_STRETCH * fling + 0.15F * thrash);
					for (int k = 1; k < SEGMENTS; k++) {
						ModelPart segment = this.parts[t][k];
						// whipping: big waves rolling down each one (straightened as they're flung)
						segment.xRot = Mth.sin(a * 1.3F + t + k * 0.9F) * 0.45F * thrash;
						segment.yRot = Mth.cos(a * 1.1F + t * 2.0F + k * 0.8F) * 0.4F * thrash;
						segment.xScale = 0.9F;
						segment.yScale = 0.9F;
					}
					continue;
				}
				// on the move the ripple rolls out toward the tips, quicker and bigger, and the stride sets them slithering
				float slither = Mth.sin(state.walkAnimationPos * 0.6662F + t * 1.3F) * DRAG_SLITHER * drag;
				for (int k = 1; k < SEGMENTS; k++) {
					ModelPart segment = this.parts[t][k];
					float wave = Mth.lerp(drag, Mth.sin(time * 0.12F + t * 0.9F + k * 0.7F),
						Mth.sin(time * (0.12F + DRAG_WAVE_SPEED) + t * 0.9F - k * 0.9F) * (1.0F + DRAG_WAVE)) * (0.18F + 0.07F * k);
					// each segment curls further over, rippling; striking straightens them into a whip
					float flexX = segCurlX + wave * 0.5F * calm + wave * 0.1F * (1.0F - calm);
					float flexY = segCurlY + wave * 0.55F * calm + slither * calm * (k / (float)SEGMENTS);
					segment.xRot = flexX;
					segment.yRot = flexY;
					// a slow swallow-like bulge travels out along each one, faster and harder the wilder it is
					float pulse = 0.9F + (PULSE + FERAL_PULSE * feral) * Mth.sin(time * (0.2F + 0.15F * feral) - k * 0.8F + t * 1.9F);
					segment.xScale = pulse;
					segment.yScale = pulse;
				}
				// struck: every free one thrashes wildly out from where it grows, stretched long, whipping (one striking or
				// reaching for a wall keeps at it)
				float thrash = hitFlail * calm * (tendrils.wall() == 0 ? 1.0F : 0.0F);
				if (thrash > 0.0F && base.visible) {
					float a = state.ageInTicks * HIT_FLAIL_SPEED;
					float flailYaw = leanYaw + Mth.sin(a + t * 2.3F) * HIT_FLAIL_YAW + Mth.sin(a * 2.3F + t * 1.1F) * 0.35F;
					// (never swung round across the front or the back to the other side)
					flailYaw = side < 0.0F ? Mth.clamp(flailYaw, 0.2F - Mth.PI, -0.1F) : Mth.clamp(flailYaw, 0.1F, Mth.PI - 0.2F);
					float flailPitch = leanPitch * 0.5F + Mth.sin(a * 1.4F + t * 1.7F) * HIT_FLAIL_PITCH;
					base.yRot = Mth.lerp(thrash, base.yRot, flailYaw);
					base.xRot = Mth.lerp(thrash, base.xRot, flailPitch);
					base.zScale = Mth.lerp(thrash, base.zScale, restLength * (1.0F + HIT_FLAIL_STRETCH * (0.7F + 0.3F * Mth.sin(a * 1.7F + t))));
					for (int k = 1; k < SEGMENTS; k++) {
						ModelPart segment = this.parts[t][k];
						segment.xRot = Mth.lerp(thrash, segment.xRot, Mth.sin(a * 1.6F + t + k * 1.1F) * HIT_FLAIL_WHIP);
						segment.yRot = Mth.lerp(thrash, segment.yRot, Mth.cos(a * 1.3F + t * 2.0F + k * 0.9F) * HIT_FLAIL_WHIP);
					}
				}
			}
			this.morph(state, tendrils, thick, length, fp);
		}

		/**
		 * The weapon on a tendril ({@link WebMorph} with Living Armor up), over whatever pose it had: gathering, the
		 * striking side's shoulder tendril rears into a coil, out to its side and up, its tip swelling; striking, it winds up
		 * its own way for the weapon (the mace reared over the head, the hammer-fist dropped low for an uppercut, the scythe
		 * drawn out wide, the spear coiled short like a spring, the whip-blade thrown far back over the shoulder, the hook
		 * claw raised), lashes out at the target root first with the tip trailing, takes a ripple back up it at the impact
		 * (the hook claw reeling in), and eases back to rest. The mace and the hammer-fist are two tendrils braided.
		 */
		private void morph(AvatarRenderState state, WebSymbioteClient.Tendrils tendrils, float thick, float length, boolean fp) {
			this.weaponTendril = -1;
			WebMorphLayer.Strike s = state.getData(WebMorphLayer.KEY);
			WebMorphLayer.Gather g = state.getData(WebMorphLayer.GATHER);
			if (s != null && !s.tendril()) {
				s = null;
			}
			if (s != null) {
				g = null;
			} else if (g != null && !g.tendril()) {
				g = null;
			}
			if (s == null && g == null) {
				return;
			}
			int side = s != null ? s.side() : g.side();
			int weapon = s != null ? s.weapon() : g.weapon();
			// model +X is the wearer's left: tendril 0 roots on the right shoulder, 1 the left; 2 and 3 just inside them
			int primary = side > 0 ? 0 : 1;
			int partner = side > 0 ? 2 : 3;
			if (!this.parts[primary][0].visible) {
				// it's holding something
				return;
			}
			boolean braid = (weapon == WebMorph.MACE || weapon == WebMorph.HAMMER) && tendrils.tethers() == null && this.parts[partner][0].visible;
			float stretchFp = fp ? 1.0F + STRETCH_FIRST_PERSON : 1.0F;
			// the coil it gathers into
			float coil = g != null ? smooth(g.age() / WebMorph.FORMED_TICKS) : 1.0F;
			float shudder = g != null && g.age() < WebMorph.FORMED_TICKS ? Mth.sin(g.age() * 2.7F) * MORPH_SHUDDER : 0.0F;
			float yaw = side * MORPH_READY_YAW * coil, pitch = MORPH_READY_PITCH * coil + shudder;
			float curl = MORPH_READY_CURL * coil, curlY = 0.0F;
			float len = length * Mth.lerp(coil, 1.0F, MORPH_READY_LENGTH);
			float on, lag = 0.0F, dPitch = 0.0F, dYaw = 0.0F, ripple = 0.0F, rippleAt = 0.0F, spring = 0.0F, swell;
			if (s == null) {
				on = smooth(g.age() / 4.0F);
				this.weaponGrow = WebMorphLayer.grown(g);
				this.weaponStrike = new WebMorphLayer.Strike(weapon, side, 0.0F, 0.0F, 0.0F, 0.0F, true);
				swell = Math.min(1.0F, this.weaponGrow);
			} else {
				float age = s.age();
				float ay = s.aimYaw(), ap = -s.aimPitch();
				float reach = Mth.clamp(s.reach(), 0.5F, MORPH_MAX_REACH) * 16.0F / CHAIN;
				// wound up (wy, wp, wc, wcy, wl), and at the impact (iy, ip, ic, icy, il)
				float wy = ay, wp = ap, wc = 0.0F, wcy = 0.0F, wl = length;
				float iy = ay, ip = ap, ic = 0.0F, icy = 0.0F, il = reach;
				switch (weapon) {
					case WebMorph.MACE, WebMorph.AXE -> {
						wp = SLAM_HIGH;
						wc = CURL_REARED;
						ip = ap - SLAM_DIP;
						ic = CURL_STRIKE;
					}
					case WebMorph.HAMMER -> {
						wy = ay + side * 0.3F;
						wp = -MORPH_HAMMER_LOW;
						wc = -0.25F;
						wl = length * 0.9F;
						ip = ap + 0.1F;
						ic = 0.06F;
					}
					case WebMorph.SCYTHE -> {
						wy = ay + side * SWIPE_WIDE;
						wp = ap + SWIPE_LIFT;
						wc = CURL_STRIKE * 0.5F;
						wcy = side * CURL_SWIPE;
						iy = ay - side * 0.3F;
						ip = ap + SWIPE_LIFT * 0.5F;
						ic = CURL_STRIKE * 0.5F;
						icy = side * CURL_SWIPE * 0.5F;
					}
					case WebMorph.SPEAR -> {
						wy = ay + side * 0.3F;
						wp = ap + 0.35F;
						wc = 0.0F;
						wl = length * 0.55F;
						il = reach * 1.05F;
					}
					case WebMorph.WHIP -> {
						wy = ay + side * 0.35F;
						wp = MORPH_WHIP_BACK;
						wc = 0.3F;
						wl = length * 1.1F;
						ip = ap - 0.05F;
						ic = -0.04F;
					}
					default -> {
						// the hook claw
						wy = ay + side * 0.25F;
						wp = ap + 0.6F;
						wc = 0.25F;
						wl = length * 0.8F;
					}
				}
				if (age < WebMorph.FORM) {
					// from the coil into the wind-up
					float p = smooth(age / WebMorph.FORM);
					yaw = Mth.lerp(p, yaw, wy);
					pitch = Mth.lerp(p, pitch, wp);
					curl = Mth.lerp(p, curl, wc);
					curlY = Mth.lerp(p, curlY, wcy);
					len = Mth.lerp(p, len, wl);
					spring = weapon == WebMorph.SPEAR ? p : 0.0F;
				} else if (age < WebMorph.HIT) {
					// the lash, faster and faster, landing at the hit
					float k = (age - WebMorph.FORM) / (WebMorph.HIT - WebMorph.FORM);
					float sw = k * k;
					yaw = Mth.lerp(sw, wy, iy);
					pitch = Mth.lerp(sw, wp, ip);
					curl = Mth.lerp(sw, wc, ic);
					curlY = Mth.lerp(sw, wcy, icy);
					len = Mth.lerp(sw, wl, il);
					lag = 1.0F - sw;
					dPitch = Math.signum(ip - wp);
					dYaw = Math.signum(iy - wy);
					spring = weapon == WebMorph.SPEAR ? 1.0F - k : 0.0F;
				} else {
					// the impact, and on through it a little
					float after = age - WebMorph.HIT;
					float follow = Math.min(1.0F, after / 3.0F);
					yaw = iy;
					pitch = ip;
					curl = ic;
					curlY = icy;
					len = il;
					switch (weapon) {
						case WebMorph.MACE, WebMorph.AXE -> pitch -= 0.2F * follow;
						case WebMorph.WHIP -> pitch -= 0.25F * follow;
						case WebMorph.HAMMER -> pitch += 0.35F * follow;
						case WebMorph.SCYTHE -> yaw -= side * 0.5F * follow;
						case WebMorph.HOOK -> {
							// it bites and reels in
							float reel = smooth(after / MORPH_REEL_TICKS);
							len = Mth.lerp(reel, il, length * MORPH_READY_LENGTH);
							curl = Mth.lerp(reel, ic, 0.2F);
						}
						default -> {
						}
					}
					ripple = 1.0F - smooth(after / MORPH_RIPPLE_TICKS);
					rippleAt = after;
				}
				on = 1.0F - smooth((age - (WebMorph.TICKS - MORPH_RETURN_TICKS)) / MORPH_RETURN_TICKS);
				this.weaponGrow = WebMorphLayer.formed(age);
				this.weaponStrike = s;
				swell = this.weaponGrow;
			}
			float trail = lag * (weapon == WebMorph.WHIP ? MORPH_WHIP_LAG : MORPH_LAG);
			for (int n = 0; n < (braid ? 2 : 1); n++) {
				int t = n == 0 ? primary : partner;
				float[] r = ROOTS[t];
				ModelPart base = this.parts[t][0];
				base.visible = true;
				base.yRot = Mth.lerp(on, base.yRot, aimYaw(yaw, r[3]));
				base.xRot = Mth.lerp(on, base.xRot, pitch);
				float th = thick * MORPH_THICK * (braid ? 0.8F : 1.0F);
				base.xScale = Mth.lerp(on, base.xScale, th);
				base.yScale = Mth.lerp(on, base.yScale, th);
				base.zScale = Mth.lerp(on, base.zScale, len * stretchFp);
				float twist = n == 0 ? 0.0F : Mth.PI;
				for (int k = 1; k < SEGMENTS; k++) {
					ModelPart segment = this.parts[t][k];
					float u = k / (float)(SEGMENTS - 1);
					// the tip trails behind the way it's going, a ripple runs back up it at the impact, a spear coiled like a spring
					float cx = curl - dPitch * trail * u + ripple * MORPH_RIPPLE * Mth.sin(k * 1.1F - rippleAt * 2.2F)
						+ spring * MORPH_SPRING * (k % 2 == 0 ? 1.0F : -1.0F);
					float cy = curlY - dYaw * trail * u * 0.8F;
					if (braid) {
						// the two wound round each other
						cx += MORPH_BRAID * 0.5F * Mth.cos(k * 1.7F + twist);
						cy += MORPH_BRAID * Mth.sin(k * 1.7F + twist);
					}
					segment.xRot = Mth.lerp(on, segment.xRot, cx);
					segment.yRot = Mth.lerp(on, segment.yRot, cy);
					// the tip swells into the head
					float size = k == SEGMENTS - 1 ? 1.0F + MORPH_TIP_SWELL * swell : 1.0F;
					segment.xScale = Mth.lerp(on, segment.xScale, size);
					segment.yScale = Mth.lerp(on, segment.yScale, size);
				}
			}
			this.weaponTendril = primary;
		}
	}
}

