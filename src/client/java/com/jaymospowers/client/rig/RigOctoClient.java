package com.jaymospowers.client.rig;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.client.power.web.WebPowerClient;
import com.jaymospowers.core.HiddenArmor;
import com.jaymospowers.power.web.WebCracks;
import com.jaymospowers.power.web.WebTendrilCombos;
import com.jaymospowers.power.web.WebTendrils;
import com.jaymospowers.client.power.web.FirstPersonCompat;
import com.jaymospowers.rig.Rig;
import com.jaymospowers.rig.RigFinish;
import com.jaymospowers.rig.RigMoves;
import com.jaymospowers.rig.RigImplant;
import com.jaymospowers.rig.RigOcto;
import com.jaymospowers.rig.RigOctoTank;
import com.jaymospowers.rig.RigOctoPlate;
import com.jaymospowers.rig.RigOctoWield;
import com.jaymospowers.rig.SteamHarness;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Octo Core's four arms as everyone sees them ({@link RigOcto}): jointed gunmetal arms on the Core's spine, each a
 * shoulder strut, a forearm and a three-pronged claw, with a lit joint at the elbow. Both struts telescope (Andy: "they
 * can be that size at rest and should telescope further out"): a polished rod slides out of each, so an arm reaches from
 * its rest length to several blocks. Folded, they lie short down the back; out, the upper pair arcs up over the shoulders
 * and the lower pair reaches down and out like legs.
 * <p>Where an arm has somewhere to be in the world, it is posed there ({@link #reach}: two joints and the rods, worked out
 * from the point): walking or climbing, each claw on the block it planted on ({@link RigOctoWalk}); holding, the upper
 * claws on either side of what they hold, wherever it is (so a grab telescopes out to it and draws it in); the anchor's
 * claw on the wall or creature it bit; the jab and the cross punch out to the first thing down the look; the blast brings
 * all four claws together ahead of the chest. Other moves pose them by hand: the lower pair stabs and lifts for the
 * skewer, all four spin flat for the pinwheel, the lower pair plants behind for the vault and all four point down for the
 * dive; the flurry and the watch thrust one arm. Every angle eases toward its target, so the arms move like machinery.
 * <p>The arms never pass through the wearer (Andy: "does it clip through the body in game?"): each elbow goes out a way
 * that keeps the arm clear ({@link #clear}), the upper pair back and out over the shoulders and the lower pair out past
 * the hips, and every move's claw points sit where the forearms reach them around the body, not through it.
 * <p>Folded, they draw all the way into their mounts, nothing left sticking out (Andy: "they should also collapse
 * completely"). With the Core hidden (the inventory's eye button), the suit's plates come off but the reactor stays. It once
 * had the arms on the reactor ({@link #MOUNT_FRONT}); now (Andy, 2026-12-07: "the arms should NOT come from the front", and
 * "one look" with the Reactor Implant) four thin panels run from the reactor round the chest to the back, the upper pair over
 * the shoulders and the lower pair round the ribs, and the arms unfold from the back where they meet.
 * <p>Also here, on the wearer's own client (movement is the client's): R and G as the upper arms ({@link #routeKey}: the
 * symbiote's tendril keys, sent as the tendrils' grabs), and on the arm walk, the arms' Wall Crawl ({@link #move}: walls,
 * ceilings, ledges, the coiled leap) and the stride (carried on the four arms, held up off the ground between them).
 * Drawn on the body bone, after the suit ({@link RigSuit}).
 */
public final class RigOctoClient {
	// ---- tuning ----
	/** How quickly each angle eases toward its target (share a frame), with a claw placed in the world, and how quickly the arms unfold. */
	static final float EASE = 0.22F, EASE_PLACED = 0.55F, UNFOLD_EASE = 0.12F;
	/**
	 * The arms' Wall Crawl: how fast they crawl you along a wall or a ceiling (blocks a tick), how quickly you take that
	 * speed (share a tick), and how hard you're held against the wall or up into the ceiling (blocks a tick).
	 */
	static final double CRAWL_SPEED = 0.2, CRAWL_GRIP = 0.45, WALL_PRESS = 0.04, CEILING_PRESS = 0.1;
	/**
	 * Sneak at a wall (or under a ceiling, within {@code CEILING_LATCH_REACH}, {@code CEILING_LATCH_GROUND} from the
	 * ground): all four slam into it. You're thrown at it ({@code LATCH_SLAM}, {@code CEILING_SLAM_EXTRA} more up into a
	 * ceiling), lifted off the ground ({@code LATCH_LIFT}) and pinned for {@code LATCH_HOLD_TICKS}. By a wall, the ceiling
	 * wins only looking up more than {@code CEILING_LATCH_LOOK} degrees.
	 */
	static final double LATCH_SLAM = 0.35, LATCH_LIFT = 0.3, CEILING_LATCH_REACH = 1.8, CEILING_LATCH_GROUND = 0.9, CEILING_SLAM_EXTRA = 0.15;
	static final int LATCH_HOLD_TICKS = 8;
	static final float CEILING_LATCH_LOOK = 30.0F;
	/** How deep a slam cracks the blocks the claws hit (0-9). */
	static final int SLAM_CRACK = 5;
	/** Over the top of a wall: the hop onto the ledge (up, forward). */
	static final double LEDGE_HOP = 0.35, LEDGE_FORWARD = 0.18;
	/**
	 * The free climb (Adventurer's Harness's way, Andy's pick): how near a wall or a ceiling keeps you climbing (blocks
	 * out from your box), how far the arms reach for holds (blocks), how many holds they need, and how much the climb
	 * lifts you when you push forward into a wall.
	 */
	static final double CLIMB_NEAR = 1.0, CLIMB_REACH = RigOctoWalk.STRIDE_REACH, CLIMB_UP_PUSH = 0.8;
	static final int CLIMB_HOLDS = 2;
	/** Out of charge on the walk ({@link RigOcto#SLIP_EVERY}): each arm gone slows you by a share and slides you down this fast (blocks a tick). */
	static final double SLIP_SLOW = 0.22, SLIP_SLIDE = 0.035;
	/**
	 * The coiled leap: holding Jump on the walk where there's no climbing to be had (fewer than {@code STRIDE_RISE_ANCHORS}
	 * grips round you) or sprinting, the arms sink you to {@code STRIDE_COIL} of your height on them; let go after at least
	 * {@code COIL_MIN} ticks and they fling you down the look, harder the longer they coiled (full at {@code COIL_FULL}),
	 * from {@code LEAP_MIN} to {@code LEAP_MAX} along it and {@code LEAP_UP_MIN} to {@code LEAP_UP_MAX} up; they let you
	 * fly for {@code LEAP_GRACE_TICKS} before they take hold again.
	 */
	static final double STRIDE_COIL = 0.55, LEAP_MIN = 0.6, LEAP_MAX = 1.5, LEAP_UP_MIN = 0.45, LEAP_UP_MAX = 0.95;
	static final int COIL_MIN = 4, COIL_FULL = 20, LEAP_GRACE_TICKS = 8;
	/**
	 * The arm walk: held {@code STRIDE_HEIGHT} blocks off the ground (eased there at {@code STRIDE_LIFT} of the gap a tick),
	 * walked along at {@code STRIDE_SPEED} ({@code STRIDE_SPRINT} sprinting), the grip taking {@code STRIDE_GRIP} of the
	 * change a tick; Jump climbs and Sneak lowers at {@code STRIDE_CLIMB}, and climbing needs {@code STRIDE_RISE_ANCHORS}
	 * ways to grab.
	 */
	static final double STRIDE_HEIGHT = 1.3, STRIDE_LIFT = 0.3, STRIDE_SPEED = 0.2, STRIDE_SPRINT = 0.3, STRIDE_GRIP = 0.35, STRIDE_CLIMB = 0.22;
	static final int STRIDE_RISE_ANCHORS = 4;
	/** The nanites' six legs walk you higher and quicker than a Core's arms (Andy's legs pick r2: two blocks up, faster). */
	static final double NANO_STRIDE_HEIGHT = 2.0, NANO_QUICKER = 1.35;
	/** The pinwheel's spin (radians a tick). */
	static final float SPIN_RATE = 0.9F;
	/** How far the rods may run out (times the struts' own length): walking, and reaching for something far off (a grab, the anchor, a punch). */
	static final float EXT_WALK = 3.5F, EXT_FAR = 16.0F;
	/** How far the rods may run out on a cable (times the struts' own length): as far as a cable reaches ({@code RigOctoCable.CABLE_RANGE}). */
	static final float EXT_CABLE = 28.0F;
	/**
	 * The charge shown on the Core (Andy's pick B3, instead of a gauge): below {@code DIM_BELOW} of a full Core's power the
	 * reactor's and the arms' lights dim, down to {@code DIM_MIN} at empty, and the arms ease to their poses slower, down to
	 * {@code SLOW_MIN} of their speed. Below {@code SPUTTER_BELOW} the lights sputter, and the arms hiss steam and smoke now
	 * and then (one in {@code HISS_ONE_IN} ticks a hiss, one in {@code SMOKE_ONE_IN} a puff). Power is the Core's charge
	 * and its pressure tank's air together.
	 */
	static final float DIM_BELOW = 0.5F, DIM_MIN = 0.3F, SLOW_MIN = 0.45F, SPUTTER_BELOW = 0.1F;
	static final int HISS_ONE_IN = 40, SMOKE_ONE_IN = 8;
	/**
	 * The hold's weapon slot (RigOctoWield): a weapon rides in the upper left claw ({@code WEAPON_ARM}), a shield in the
	 * lower left ({@code SHIELD_ARM}), which holds it up over the back at {@code SHIELD_GUARD} (body model pixels: out to
	 * the side, down, back), both drawn at {@code HELD_SCALE} of their size in a hand.
	 */
	static final int WEAPON_ARM = 1, SHIELD_ARM = 3;
	static final float[] SHIELD_GUARD = {5.0F, 6.0F, 11.0F};
	static final float HELD_SCALE = 0.75F;
	/** Over a chestplate (B5, D2): how far the arms' mounts stand out from the back to sit on it (pixels; armour is 1 out). */
	static final float OVER_ARMOUR = 1.0F;
	/** With a pressure tank fitted, how far each arm's mount moves out from the spine to make room for it (pixels). */
	static final float TANK_SPREAD = 0.6F;
	/** Your own first person, at rest: where the upper claws hover (body model pixels: out to the side, up, ahead). */
	static final float[] FP_HOVER = {8.0F, -8.0F, -15.0F};
	/** The jab and cross: how far down the look they punch with nothing in reach (blocks). */
	static final double PUNCH_EMPTY = 3.0;

	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/rig/octo.png");
	static final Identifier GLOW = JaymosPowers.id("textures/entity/rig/octo_glow.png");
	/** The arms' paintable sheets ({@code tools/gen_rig_paint.py}): their plates in light greys, and their lights in white. */
	static final Identifier PAINT = JaymosPowers.id("textures/entity/rig/octo_paint.png");
	static final Identifier LIGHTS = JaymosPowers.id("textures/entity/rig/octo_lights.png");
	/**
	 * On the render state: per arm {pitch, yaw, roll, elbow, upper reach, fore reach, claw open}, then whether they're on
	 * the reactor, how bright their lights are (B3) and whether a pressure tank is slung between them; null when the arms
	 * aren't worn.
	 */
	static final RenderStateDataKey<float[]> ARMS = RenderStateDataKey.create(() -> "jaymospowers:rig_octo");
	/** On the render state: a steam work harness's arms ({@link SteamHarnessLayer}), as {@link #ARMS}; null when none is worn. */
	static final RenderStateDataKey<float[]> HARNESS = RenderStateDataKey.create(() -> "jaymospowers:steam_harness");
	/** On the render state: what the arms hold from the hold's weapon slot, and in which claw; null when nothing. */
	static final RenderStateDataKey<Held> HELD = RenderStateDataKey.create(() -> "jaymospowers:rig_octo_held");

	/** An item from the hold drawn in arm {@code arm}'s claw. */
	record Held(ItemStackRenderState item, int arm) {
	}

	/**
	 * Arm order: upper right, upper left, lower right, lower left, then a top-grade Core's middle right and middle left
	 * (Andy's E1, RigOcto#arms). Where each meets the back (body bone pixels).
	 */
	private static final float[][] MOUNT = {{-2.5F, 2.5F, 3.0F}, {2.5F, 2.5F, 3.0F}, {-2.5F, 8.5F, 3.0F}, {2.5F, 8.5F, 3.0F},
		{-3.0F, 5.5F, 3.0F}, {3.0F, 5.5F, 3.0F}};
	/** With the suit hidden, where each meets the reactor on the chest instead (the suit's {@code core} plate, at 0, 3, -3). */
	private static final float[][] MOUNT_FRONT = {{-1.3F, 2.0F, -3.9F}, {1.3F, 2.0F, -3.9F}, {-1.3F, 4.0F, -3.9F}, {1.3F, 4.0F, -3.9F},
		{-2.2F, 3.0F, -3.9F}, {2.2F, 3.0F, -3.9F}};
	/** How many arms are posed and drawn: a top-grade Core's six; the middle pair stays folded on any other. */
	private static final int ARM_COUNT = RigOcto.MAX_ARMS;
	/** Whether the pose being worked out (or drawn) is on the reactor ({@link #MOUNT_FRONT}): set by {@link #pose} for its own run. */
	private static boolean front;
	/** Whether the pose being worked out has a pressure tank between the arms ({@link #TANK_SPREAD}): set by {@link #pose} for its own run. */
	private static boolean tanked;
	/** Whether the pose being worked out is over a chestplate ({@link #OVER_ARMOUR}): set by {@link #pose} for its own run. */
	private static boolean over;
	/** Whether the pose being worked out is a steam work harness's (two brass arms round its boiler): set by {@link #pose} for its own run. */
	private static boolean steam;
	/** While posing: these are the nanites' six arms (NanoArms), not a Core's. */
	private static boolean nano;
	/**
	 * The extra values after the arms' in the pose: on the reactor, the lights' brightness, the tank (a harness's boiler),
	 * over a chestplate, a steam harness's.
	 */
	private static final int EXTRA_REACTOR = 0, EXTRA_LIGHT = 1, EXTRA_TANK = 2, EXTRA_OVER = 3, EXTRA_STEAM = 4, EXTRA_NANO = 5, EXTRA_MOUNTS = 6,
		EXTRA_PLANTED = EXTRA_MOUNTS + RigOcto.MAX_ARMS * 3, EXTRAS = EXTRA_PLANTED + RigOcto.MAX_ARMS;
	/**
	 * The nanites' six legs (Andy 2026-12-10, legs picks r2, r3): they grow from a ring round your waist ({@code NANO_WAIST}, body
	 * pixels down from the neck), each rooted on the side its foot is, so you can turn and look all round while they hold on
	 * (they slide round the ring to keep up, {@code NANO_MOUNT_EASE} of the way a frame). On a wall three of them (0, 1 and 4)
	 * root high on your back instead ({@code NANO_SHOULDER}), across from the wall, and reach up over your shoulders onto it;
	 * under a ceiling all six do. The ring is the body's outline, {@code NANO_RING_X} by {@code NANO_RING_Z} pixels out.
	 */
	private static final float NANO_WAIST = 11.0F, NANO_SHOULDER = 1.0F, NANO_RING_X = 3.6F, NANO_RING_Z = 1.9F, NANO_MOUNT_EASE = 0.3F,
		NANO_HIGH_SPREAD = 2.6F;
	/** Each leg's way out (model x, z) when it has nothing planted: front pair, back pair, then out to the sides. */
	private static final float[][] NANO_WAYS = {{-0.7F, -0.7F}, {0.7F, -0.7F}, {-0.7F, 0.7F}, {0.7F, 0.7F}, {-1.0F, 0.0F}, {1.0F, 0.0F}};
	/** Each player's legs' roots as last drawn (x, y, z per leg), eased round the ring. */
	private static final Map<UUID, float[]> NANO_MOUNTS = new HashMap<>();
	/** While posing the nanites' legs: their roots this frame, and the way each one's knee goes out. */
	private static float @Nullable [] nanoMounts;
	private static final float[][] NANO_KNEES = new float[RigOcto.MAX_ARMS][];
	/** While posing the nanites' legs: which have their tip on something (1), for the splash of cubes there. */
	private static final float[] NANO_PLANTED = new float[RigOcto.MAX_ARMS];
	/**
	 * The nanites' six legs drawing back in after you've left them (Andy 2026-12-11: every change flows both ways): each
	 * player's, while they fold in, and how far out they still are, eased by the clock rather than the frame
	 * ({@link com.jaymospowers.client.power.nanite.look.NaniteTail#CHANGE} for the whole way out or in).
	 */
	private static final Map<UUID, Float> NANO_FOLDING = new HashMap<>();
	private static final Map<UUID, Float> NANO_CLOCK = new HashMap<>();
	private static boolean folding;
	/** A steam work harness's brass, its paint over the arms' sheet. */
	static final int HARNESS_BRASS = 0xC0904A;
	/** The arm's lengths (pixels): the shoulder strut (to the elbow, at rest), the forearm (to the claw), the claw to its prongs' tips. */
	private static final float UPPER = 10.0F, FORE = 9.0F, CLAW_TIP = 4.2F;
	/** How much each strut grows (pixels) for every unit of reach past 1: the rods sliding out. */
	private static final float UPPER_ROD = 9.0F, FORE_ROD = 8.0F;
	private static final int VALUES = 7;
	/** As the avatar renderer draws a player: the model shrunk this much, lifted this high (blocks), and dropped this far crouching. */
	private static final double MODEL_SCALE = 0.9375, MODEL_LIFT = 1.501, CROUCH_DROP = -2.0 / 16.0;
	/** The longest the shoulder strut runs out to its elbow (pixels), however far the claw is going. */
	private static final float ELBOW_MAX = 26.0F;

	private static final Map<UUID, float[]> POSE = new HashMap<>();
	private static final Map<UUID, Float> UNFOLD = new HashMap<>();
	/** Whether each wearer's arms were on the reactor last frame (a change snaps them over rather than swinging round). */
	private static final Map<UUID, Boolean> FRONT = new HashMap<>();
	/** Where each wearer's anchor bit (worked out once, when the move starts): the move's start, and the point. */
	private static final Map<UUID, Anchor> ANCHORS = new HashMap<>();

	private record Anchor(long start, Vec3 at) {
	}

	/**
	 * (Andy's nanite suit pick f5) Out of a Reactor Implant's back unit, how far through the unfold each plate has slid all
	 * the way out: the strut by {@code SLIDE_STRUT}, the forearm from {@code SLIDE_FORE_FROM} over {@code SLIDE_FORE}, the claw
	 * from {@code SLIDE_CLAW_FROM} to the end.
	 */
	private static final float SLIDE_STRUT = 0.45F, SLIDE_FORE_FROM = 0.3F, SLIDE_FORE = 0.4F, SLIDE_CLAW_FROM = 0.65F;
	private static ModelPart root, tank, panels;
	/** The lower panels' side run: how far it drops (pixels) from the ribs to the lower mount, over the body's depth, and its length and slope. */
	private static final float PANEL_DROP = 4.5F, PANEL_DEPTH = 5.0F, PANEL_SIDE = (float)Math.sqrt(PANEL_DROP * PANEL_DROP + PANEL_DEPTH * PANEL_DEPTH),
		PANEL_SLOPE = (float)Math.atan2(PANEL_DROP, PANEL_DEPTH);
	private static final ModelPart[] ARM = new ModelPart[ARM_COUNT], UPPER_RODS = new ModelPart[ARM_COUNT], FORE_PART = new ModelPart[ARM_COUNT], FORE_RODS = new ModelPart[ARM_COUNT],
		CLAW = new ModelPart[ARM_COUNT], PRONG_A = new ModelPart[ARM_COUNT], PRONG_B = new ModelPart[ARM_COUNT], PRONG_C = new ModelPart[ARM_COUNT];

	private RigOctoClient() {
	}

	public static void init() {
		RigOctoWorkClient.init();
		RigOctoArmsClient.init();
		RigOctoCableClient.init();
		ClientTickEvents.END_CLIENT_TICK.register(RigOctoClient::move);
		ClientTickEvents.END_CLIENT_TICK.register(RigOctoClient::sputter);
		ClientTickEvents.START_CLIENT_TICK.register(RigOctoClient::throwKey);
		LevelRenderEvents.COLLECT_SUBMITS.register(RigOctoClient::firstPerson);
	}

	private static LayerDefinition mesh() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition back = mesh.getRoot();
		CubeDeformation none = new CubeDeformation(0.0F);
		for (int i = 0; i < ARM_COUNT; i++) {
			PartDefinition arm = back.addOrReplaceChild("arm_" + i, CubeListBuilder.create()
				// the mount on the spine, then the shoulder strut's sleeve
				.texOffs(0, 24).addBox(-1.5F, -1.5F, -0.5F, 3.0F, 3.0F, 2.0F, none)
				.texOffs(0, 0).addBox(-1.0F, -1.0F, 1.0F, 2.0F, 2.0F, 9.0F, none),
				PartPose.offset(MOUNT[i][0], MOUNT[i][1], MOUNT[i][2]));
			// the rod that slides out of it
			arm.addOrReplaceChild("rod", CubeListBuilder.create().texOffs(24, 0).addBox(-0.6F, -0.6F, 0.0F, 1.2F, 1.2F, 9.0F, none),
				PartPose.offset(0.0F, 0.0F, 1.0F));
			PartDefinition fore = arm.addOrReplaceChild("fore", CubeListBuilder.create()
				// the elbow joint (lit), then the forearm's sleeve
				.texOffs(12, 24).addBox(-1.25F, -1.25F, -1.25F, 2.5F, 2.5F, 2.5F, none)
				.texOffs(0, 12).addBox(-0.75F, -0.75F, 1.0F, 1.5F, 1.5F, 8.0F, none),
				PartPose.offset(0.0F, 0.0F, UPPER));
			fore.addOrReplaceChild("rod", CubeListBuilder.create().texOffs(24, 12).addBox(-0.5F, -0.5F, 0.0F, 1.0F, 1.0F, 8.0F, none),
				PartPose.offset(0.0F, 0.0F, 1.0F));
			PartDefinition claw = fore.addOrReplaceChild("claw", CubeListBuilder.create()
				.texOffs(22, 24).addBox(-1.0F, -1.0F, 0.0F, 2.0F, 2.0F, 1.5F, none), PartPose.offset(0.0F, 0.0F, FORE));
			claw.addOrReplaceChild("prong_a", CubeListBuilder.create().texOffs(22, 28).addBox(-0.4F, -0.4F, 0.0F, 0.8F, 0.8F, 3.0F, none),
				PartPose.offset(0.0F, -0.7F, 1.2F));
			claw.addOrReplaceChild("prong_b", CubeListBuilder.create().texOffs(22, 28).addBox(-0.4F, -0.4F, 0.0F, 0.8F, 0.8F, 3.0F, none),
				PartPose.offset(-0.6F, 0.5F, 1.2F));
			claw.addOrReplaceChild("prong_c", CubeListBuilder.create().texOffs(22, 28).addBox(-0.4F, -0.4F, 0.0F, 0.8F, 0.8F, 3.0F, none),
				PartPose.offset(0.6F, 0.5F, 1.2F));
		}
		// the pressure tank slung between the arms, upright on the spine, and its valve on top
		PartDefinition slung = back.addOrReplaceChild("tank", CubeListBuilder.create().texOffs(44, 0).addBox(-1.5F, 0.0F, 0.0F, 3.0F, 6.0F, 3.0F, none),
			PartPose.offset(0.0F, 2.5F, 2.5F));
		slung.addOrReplaceChild("valve", CubeListBuilder.create().texOffs(44, 10).addBox(-0.5F, -1.0F, 1.0F, 1.0F, 1.0F, 1.0F, none), PartPose.ZERO);
		// a Reactor Implant's (or a hidden Octo Core's) four thin panels from the reactor round to the back mounts (Andy): the
		// upper pair up the chest, over the shoulders and down the back; the lower pair out along the ribs and round the sides.
		// They meet in a small gunmetal back unit down the spine with a seam in the Core's light colour (Andy's nanite suit
		// picks a3 and f5: the nanites' own back unit, BackUnitLook), the arms sliding out of it
		PartDefinition panels = back.addOrReplaceChild("panels", CubeListBuilder.create()
			.texOffs(32, 22).addBox(-2.5F, 1.0F, 2.0F, 5.0F, 9.0F, 1.0F, none), PartPose.ZERO);
		for (int side = -1; side <= 1; side += 2) {
			String name = side < 0 ? "right" : "left";
			panels.addOrReplaceChild("upper_" + name, CubeListBuilder.create()
				.texOffs(44, 14).addBox(side * 2.0F - 0.5F, -0.3F, -2.5F, 1.0F, 2.3F, 0.5F, none)
				.texOffs(44, 14).addBox(side * 2.0F - 0.5F, -0.5F, -2.5F, 1.0F, 0.5F, 5.0F, none)
				.texOffs(44, 22).addBox(side * 2.5F - 0.5F, -0.3F, 2.0F, 1.0F, 2.8F, 0.5F, none), PartPose.ZERO);
			panels.addOrReplaceChild("lower_" + name, CubeListBuilder.create()
				.texOffs(44, 14).addBox(Math.min(side * 1.5F, side * 4.0F), 3.5F, -2.5F, 2.5F, 1.0F, 0.5F, none)
				.texOffs(44, 22).addBox(Math.min(side * 2.5F, side * 4.5F), 8.0F, 2.0F, 2.0F, 1.0F, 0.5F, none), PartPose.ZERO);
			// the side run, sloping from the ribs at the front down to the lower mount at the back
			panels.addOrReplaceChild("side_" + name, CubeListBuilder.create()
				.texOffs(44, 22).addBox(-0.25F, -0.5F, 0.0F, 0.5F, 1.0F, PANEL_SIDE, none),
				PartPose.offsetAndRotation(side * 4.25F, 4.0F, -2.5F, -PANEL_SLOPE, 0.0F, 0.0F));
		}
		return LayerDefinition.create(mesh, 64, 32);
	}

	private static void bake() {
		if (root != null) {
			return;
		}
		root = mesh().bakeRoot();
		tank = root.getChild("tank");
		panels = root.getChild("panels");
		for (int i = 0; i < ARM_COUNT; i++) {
			ARM[i] = root.getChild("arm_" + i);
			UPPER_RODS[i] = ARM[i].getChild("rod");
			FORE_PART[i] = ARM[i].getChild("fore");
			FORE_RODS[i] = FORE_PART[i].getChild("rod");
			CLAW[i] = FORE_PART[i].getChild("claw");
			PRONG_A[i] = CLAW[i].getChild("prong_a");
			PRONG_B[i] = CLAW[i].getChild("prong_b");
			PRONG_C[i] = CLAW[i].getChild("prong_c");
		}
	}

	// ---- poses ------------------------------------------------------------------------------------------------------------

	/** Writes arm {@code i}'s target into {@code t}: pitch (up is positive), yaw (out from the spine), elbow, reach, claw open. */
	private static void set(float[] t, int i, float pitch, float yaw, float elbow, float reach, float open) {
		int o = i * VALUES;
		// the left arms mirror the right
		t[o] = pitch;
		t[o + 1] = i % 2 == 0 ? -yaw : yaw;
		t[o + 2] = 0.0F;
		t[o + 3] = elbow;
		t[o + 4] = reach;
		t[o + 5] = reach;
		t[o + 6] = open;
	}

	/** -1 for the right arms, 1 for the left. */
	private static float side(int i) {
		return i % 2 == 0 ? -1.0F : 1.0F;
	}

	/**
	 * Where arm {@code i}'s elbow goes to keep it clear of the body: a way out from the mount, then the share of the
	 * distance to the claw's point the shoulder strut runs out. The upper pair goes back and out over the shoulders (up
	 * through the helm otherwise), the lower pair out past the hips.
	 */
	private static float[] clear(int i) {
		return i < 2 ? new float[] {side(i) * 1.2F, -0.6F, 0.8F, 0.35F} : new float[] {side(i), 0.15F, 0.3F, 0.35F};
	}

	/** Walking and climbing: the knees up and out like a spider's. */
	private static float[] knee(int i) {
		return i < 2 ? new float[] {side(i) * 1.2F, -0.7F, 0.6F, 0.45F} : new float[] {side(i), -0.5F, 0.1F, 0.45F};
	}

	/** The upper pair's elbows riding higher, so the forearms come forward over the shoulders, not through them. */
	private static float[] high(int i) {
		return new float[] {side(i) * 1.2F, -1.2F, 0.7F, 0.4F};
	}

	/** {@link #reach} with the elbow out the way that keeps the arm clear of the body. */
	static void reach(float[] t, int i, Vec3 tip, float open, float maxReach) {
		reach(t, i, tip, open, maxReach, clear(i));
	}

	/**
	 * Arm {@code i} posed to put its claw's tips on {@code tip} (body model space, pixels: +X the wearer's left, +Y down, +Z
	 * back). The elbow goes out {@code way} from the mount ({@link #clear}: a direction, then the share of the distance), the
	 * shoulder strut's rod running out to it; then the forearm's rod runs out to the point (up to {@code maxReach} each). The
	 * arm turns in its socket (yaw, pitch and roll) to point at the elbow with the forearm's bend toward the point.
	 */
	static void reach(float[] t, int i, Vec3 tip, float open, float maxReach, float[] way) {
		float[] m = mount(i);
		Vec3 mount = new Vec3(m[0], m[1], m[2]);
		double far = tip.distanceTo(mount);
		if (far < 1.0E-3) {
			return;
		}
		double strut = Mth.clamp(way[3] * far, UPPER, Math.min(ELBOW_MAX, UPPER + UPPER_ROD * (maxReach - 1.0)));
		// on the reactor, the elbows go out ahead of the chest rather than back past the spine
		Vec3 elbow = mount.add(new Vec3(way[0], way[1], front ? -way[2] : way[2]).normalize().scale(strut));
		// the forearm can't fold shorter than itself: back the elbow off along the line from the point
		double shortest = FORE + CLAW_TIP;
		if (tip.distanceTo(elbow) < shortest) {
			elbow = tip.add(elbow.subtract(tip).normalize().scale(shortest));
		}
		double upperReach = Math.max(1.0, (elbow.distanceTo(mount) - UPPER) / UPPER_ROD + 1.0);
		double foreReach = Mth.clamp((tip.distanceTo(elbow) - shortest) / FORE_ROD + 1.0, 1.0, maxReach);
		Vec3 z = elbow.subtract(mount).normalize(), w = tip.subtract(elbow).normalize();
		// the arm's own frame: z down the strut, y away from the way the forearm bends (the elbow bends about x)
		Vec3 bend = w.subtract(z.scale(w.dot(z)));
		Vec3 y;
		if (bend.lengthSqr() < 1.0E-8) {
			Vec3 q = new Vec3(0.0, -1.0, 0.0).subtract(z.scale(-z.y));
			if (q.lengthSqr() < 1.0E-8) {
				q = new Vec3(1.0, 0.0, 0.0).subtract(z.scale(z.x));
			}
			y = q.normalize();
		} else {
			y = bend.normalize().scale(-1.0);
		}
		Vec3 x = y.cross(z);
		int o = i * VALUES;
		// as a ModelPart turns (z, then y, then x)
		t[o] = (float)Math.atan2(y.z, z.z);
		t[o + 1] = (float)Math.asin(Mth.clamp(-x.z, -1.0, 1.0));
		t[o + 2] = (float)Math.atan2(x.y, x.x);
		t[o + 3] = (float)Math.acos(Mth.clamp(z.dot(w), -1.0, 1.0));
		t[o + 4] = (float)upperReach;
		t[o + 5] = (float)foreReach;
		t[o + 6] = open;
	}

	/** Out and at rest: the upper pair arched over the shoulders, the lower pair down and out, a middle pair out to the sides. */
	private static void rest(float[] t, float time) {
		float sway = Mth.sin(time * 0.08F) * 0.05F;
		set(t, 0, 0.9F + sway, 0.5F, 1.1F, 1.0F, 0.3F);
		set(t, 1, 0.9F - sway, 0.5F, 1.1F, 1.0F, 0.3F);
		set(t, 2, -0.55F, 0.95F, -0.7F + sway, 1.0F, 0.3F);
		set(t, 3, -0.55F, 0.95F, -0.7F - sway, 1.0F, 0.3F);
		// a top grade's middle pair, straight out to the sides
		set(t, 4, 0.15F - sway, 1.2F, 0.6F, 1.0F, 0.3F);
		set(t, 5, 0.15F + sway, 1.2F, 0.6F, 1.0F, 0.3F);
	}

	/** Folded all the way into the mounts: drawn down to nothing (see {@link #draw}), so none of it sticks out. */
	private static void folded(float[] t) {
		for (int i = 0; i < ARM_COUNT; i++) {
			set(t, i, -1.45F, 0.12F, 2.7F, 0.0F, 0.0F);
		}
	}

	/** Where arm {@code i} meets the body in the pose being worked out: the spine, or the reactor with the suit hidden. */
	private static float[] mount(int i) {
		if (nano && nanoMounts != null) {
			return new float[] {nanoMounts[i * 3], nanoMounts[i * 3 + 1], nanoMounts[i * 3 + 2]};
		}
		float[] m = (front ? MOUNT_FRONT : MOUNT)[i];
		return front ? m : onSpine(m, tanked, over);
	}

	/** A mount on the spine moved out to the side to make room for the pressure tank, and out from the back over a chestplate. */
	private static float[] onSpine(float[] m, boolean tank, boolean armour) {
		return !tank && !armour ? m
			: new float[] {m[0] + (tank ? Math.signum(m[0]) * TANK_SPREAD : 0.0F), m[1], m[2] + (armour ? OVER_ARMOUR : 0.0F)};
	}

	/**
	 * A pose set by hand ({@link #set}, pointing back off the spine) turned to point ahead off the reactor: each arm takes
	 * its partner's angles turned half round, which puts its claw where its own would be, mirrored front to back.
	 */
	private static void faceFront(float[] t) {
		float[] c = t.clone();
		for (int i = 0; i < ARM_COUNT; i++) {
			int o = i * VALUES, p = (i ^ 1) * VALUES;
			System.arraycopy(c, p, t, o, VALUES);
			t[o + 1] += Mth.PI;
		}
	}

	/**
	 * The Octo Core is hidden (the inventory's eye button): the plates come off, the reactor stays on the chest, and (Andy,
	 * 2026-12-07: "one look") it is drawn as a Reactor Implant is, the four panels round to the back and the arms from there.
	 */
	static boolean onReactor(Player player) {
		return RigOcto.wears(player) && !RigImplant.in(player) && !RigOcto.strapped(player) && HiddenArmor.hidden(player, EquipmentSlot.CHEST);
	}

	/** Whether the four panels are drawn: a Reactor Implant in, or an Octo Core hidden ({@link #onReactor}). */
	static boolean panelled(Player player) {
		return RigImplant.in(player) || onReactor(player);
	}

	/**
	 * The Octo Core is worn under a chestplate (Andy's B5 and D2): strapped on in the back slot, or with a chestplate built
	 * into it (RigOctoPlate). It goes through your chest: the reactor shows on the front, the arms come out of the back.
	 */
	static boolean throughChest(Player player) {
		if (!RigOcto.wears(player) || onReactor(player)) {
			return false;
		}
		// (a Reactor Implant is through the chest itself)
		return RigImplant.in(player) || RigOcto.strapped(player) || RigOctoPlate.plated(Rig.core(player));
	}

	/** {@link #throughChest}, with a chestplate drawn over the body: the reactor and the arms' mounts stand out over it. */
	static boolean overArmour(Player player) {
		if (!throughChest(player) || HiddenArmor.hidden(player, EquipmentSlot.CHEST)) {
			return false;
		}
		return !RigOcto.strapped(player) && !RigImplant.in(player) || !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
	}

	/**
	 * Where arm {@code i}'s claw tips are in pose {@code t} (body model space, pixels), so a move can carry the claw from
	 * there to a point in a straight line rather than swinging the joints across.
	 */
	private static Vec3 tip(float[] t, int i) {
		int o = i * VALUES;
		float upperReach = t[o + 4], foreReach = t[o + 5];
		double shrink = Mth.clamp(upperReach, 0.0F, 1.0F);
		double a = (UPPER + UPPER_ROD * (Math.max(1.0F, upperReach) - 1.0)) * shrink;
		double b = (FORE + FORE_ROD * (Math.max(1.0F, foreReach) - 1.0) + CLAW_TIP) * shrink;
		double ca = Math.cos(t[o]), sa = Math.sin(t[o]), cb = Math.cos(t[o + 1]), sb = Math.sin(t[o + 1]);
		double cc = Math.cos(t[o + 2]), sc = Math.sin(t[o + 2]), bend = t[o + 3];
		Vec3 y = new Vec3(cc * sb * sa - sc * ca, sc * sb * sa + cc * ca, cb * sa);
		Vec3 z = new Vec3(cc * sb * ca + sc * sa, sc * sb * ca - cc * sa, cb * ca);
		Vec3 w = z.scale(Math.cos(bend)).subtract(y.scale(Math.sin(bend)));
		float[] m = mount(i);
		return new Vec3(m[0], m[1], m[2]).add(z.scale(a)).add(w.scale(b));
	}

	/**
	 * Roots the nanites' six legs for this frame (see {@link #NANO_WAIST}): each on the ring at your waist on the side its
	 * planted foot is; on a wall three (0, 1, 4) high on your back across from the wall, reaching up over your shoulders, and
	 * under a ceiling all six up there. Eased round from where they were, so turning to look about slides them round you.
	 */
	private static void nanoMounts(Player player, float partial, Vec3 @Nullable [] claws) {
		boolean wall = RigOcto.clinging(player), ceiling = RigOcto.onCeiling(player);
		float[] want = new float[ARM_COUNT * 3];
		for (int i = 0; i < ARM_COUNT; i++) {
			double dx = NANO_WAYS[i][0], dz = NANO_WAYS[i][1];
			boolean planted = claws != null && claws[i] != null;
			Vec3 foot = planted ? model(player, partial, claws[i]) : null;
			if (foot != null && foot.x * foot.x + foot.z * foot.z > 1.0) {
				dx = foot.x;
				dz = foot.z;
			}
			double flat = Math.sqrt(dx * dx + dz * dz);
			dx /= flat;
			dz /= flat;
			boolean high = ceiling || wall && (i == 0 || i == 1 || i == 4) || planted && !wall && foot.y < NANO_SHOULDER;
			int o = i * 3;
			if (high && !ceiling) {
				// across from the foot, on your back (facing the wall) or chest (back to it), spread along the shoulders
				double edge = ring(-dx, -dz);
				double side = i == 4 ? 0.0 : side(i) * NANO_HIGH_SPREAD;
				want[o] = (float)Mth.clamp(-dx * edge - dz * side, -NANO_RING_X, NANO_RING_X);
				want[o + 1] = NANO_SHOULDER;
				want[o + 2] = (float)Mth.clamp(-dz * edge + dx * side, -NANO_RING_Z, NANO_RING_Z);
				// the knee rides up over the shoulder and on toward the wall
				NANO_KNEES[i] = new float[] {(float)dx * 0.6F, -1.4F, (float)dz * 0.6F, 0.45F};
			} else {
				double edge = ring(dx, dz);
				want[o] = (float)(dx * edge);
				want[o + 1] = high ? NANO_SHOULDER : NANO_WAIST;
				want[o + 2] = (float)(dz * edge);
				// spider knees: out toward the foot and up
				NANO_KNEES[i] = new float[] {(float)dx, high ? -1.0F : -0.6F, (float)dz, 0.45F};
			}
		}
		float[] now = NANO_MOUNTS.get(player.getUUID());
		if (now == null) {
			now = want;
			NANO_MOUNTS.put(player.getUUID(), now);
		} else {
			for (int k = 0; k < now.length; k++) {
				now[k] += (want[k] - now[k]) * NANO_MOUNT_EASE;
			}
		}
		if (NANO_MOUNTS.size() > 64) {
			NANO_MOUNTS.keySet().removeIf(id -> player.level().getPlayerByUUID(id) == null);
		}
		nanoMounts = now.clone();
	}

	/** How far out from the middle the body's outline is (pixels) along the flat way ({@code dx}, {@code dz}, unit length). */
	private static double ring(double dx, double dz) {
		double a = dx / NANO_RING_X, b = dz / NANO_RING_Z;
		return 1.0 / Math.sqrt(Math.max(a * a + b * b, 1.0E-6));
	}

	/** {@code player} is you, seen from your own eyes. */
	private static boolean ownView(Player player) {
		Minecraft minecraft = Minecraft.getInstance();
		return player == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
	}

	/** A point in the world, in the body's model space (pixels: +X the wearer's left, +Y down from the neck, +Z back). */
	private static Vec3 model(Player player, float partial, Vec3 world) {
		double yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
		Vec3 ahead = new Vec3(-Math.sin(yaw), 0.0, Math.cos(yaw));
		Vec3 left = new Vec3(ahead.z, 0.0, -ahead.x);
		Vec3 c = world.subtract(neck(player, partial));
		double px = 16.0 / (player.getScale() * MODEL_SCALE);
		return new Vec3(c.dot(left) * px, -c.y * px, -c.dot(ahead) * px);
	}

	/** Where the body model's origin (the neck) is in the world, as the avatar renderer places it. */
	private static Vec3 neck(Player player, float partial) {
		double scale = player.getScale();
		double crouch = player.isCrouching() ? CROUCH_DROP * scale : 0.0;
		return player.getPosition(partial).add(0.0, MODEL_LIFT * MODEL_SCALE * scale + crouch, 0.0);
	}

	/** Where a punch lands: the first living thing down the look within the combo's reach, else a little way out. */
	private static Vec3 punchAt(Player player, float partial) {
		Vec3 eye = player.getEyePosition(partial), look = player.getViewVector(partial);
		Vec3 end = eye.add(look.scale(RigOcto.COMBO_REACH));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator() && e != player, RigOcto.COMBO_REACH * RigOcto.COMBO_REACH);
		return hit != null ? hit.getLocation() : eye.add(look.scale(PUNCH_EMPTY));
	}

	/** Where an anchor bites: the block or creature down the look, else as far as it reaches. */
	private static Vec3 anchorAt(Player player, float partial) {
		Vec3 eye = player.getEyePosition(partial), look = player.getViewVector(partial);
		Vec3 end = eye.add(look.scale(RigOcto.ANCHOR_RANGE));
		BlockHitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, player.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
			e -> e instanceof LivingEntity && e.isAlive() && e != player, eye.distanceToSqr(end));
		return hit != null ? hit.getEntity().getBoundingBox().getCenter() : end;
	}

	/** {@link #target}'s answer: a claw is placed somewhere (the arms ease faster), and the pose is taken as it is (no ease). */
	private static final int PLACED = 1, SNAP = 2;

	/** Arm {@code i}'s claw on a point (body model space), telescoping as far as it takes. */
	private static int at(float[] t, int i, Vec3 point, float open) {
		reach(t, i, point, open, EXT_FAR);
		return PLACED;
	}

	private static Vec3 v(double x, double y, double z) {
		return new Vec3(x, y, z);
	}

	/** What the arms want to look like on {@code player} now; returns {@link #PLACED} and {@link #SNAP}. */
	private static int target(Player player, float partial, float[] t, float now) {
		rest(t, now);
		if (front) {
			faceFront(t);
		}
		RigMoves.Move move = RigMoves.get(player);
		int held = RigOcto.heldId(player);
		int kind = 0;
		float k = 0.0F;
		if (move != null) {
			float len = Math.max(1, RigMoves.length(move.kind()));
			float age = now - move.start();
			if (age >= 0.0F && age < len) {
				kind = move.kind();
				k = Mth.clamp(age / len, 0.0F, 1.0F);
			}
		}
		int flags = 0;
		// R and G's grips and tears (the tendrils' own, worked by the upper arms)
		boolean machine = WebTendrils.machine(player);
		WebTendrils.Grips grips = machine ? player.getAttached(WebTendrils.GRIPS) : null;
		WebTendrils.Latch tug = machine ? player.getAttached(WebTendrils.TUG) : null;
		boolean gripping = grips != null && (grips.right() >= 0 || grips.left() >= 0) || tug != null;
		// walking or climbing: the claws on whatever they planted on (the upper pair stays free while a move needs it)
		Vec3[] claws = RigOctoWalk.claws(player, partial, held >= 0 || gripping || kind != 0 && kind != RigOcto.MOVE_WATCH);
		com.jaymospowers.client.limbs.LimbPose.Frame limbFrame = steam ? null : limbFrame(player, partial);
		if (nano && claws != null && limbFrame != null) {
			// (Andy, 2026-12-17) the six legs' footing: never on a creature, and their idle taps and shifts
			claws = nanoFeet(player, limbFrame, claws);
		}
		if (nano) {
			nanoMounts(player, partial, claws);
			for (int i = 0; i < NANO_PLANTED.length; i++) {
				NANO_PLANTED[i] = claws != null && i < claws.length && claws[i] != null ? 1.0F : 0.0F;
			}
		}
		float scene = nano || steam ? -1.0F : com.jaymospowers.client.finisher.ScenePose.time(player, partial);
		if (scene >= 0.0F && com.jaymospowers.core.finisher.Finishers.of(player).type().armsOut()) {
			return finisher(player, partial, t, scene, com.jaymospowers.core.finisher.Finishers.of(player).type());
		}
		if (claws != null) {
			for (int i = 0; i < claws.length; i++) {
				if (claws[i] != null) {
					reach(t, i, model(player, partial, claws[i]), 0.15F, EXT_WALK, nano ? NANO_KNEES[i] : knee(i));
					flags |= PLACED;
				}
			}
		}
		if (nano) {
			// a nanite leg with nothing to stand on hangs down and out from where it grows, like a spider's
			for (int i = 0; i < ARM_COUNT; i++) {
				if (claws == null || claws[i] == null) {
					float[] m = mount(i);
					reach(t, i, v(m[0] + NANO_WAYS[i][0] * 9.0F, NANO_WAIST + 14.0F, m[2] + NANO_WAYS[i][1] * 9.0F), 0.2F, EXT_WALK, NANO_KNEES[i]);
				}
			}
		}
		// the cables: each upper claw run out on its struts to where it bit (RigOctoCable)
		com.jaymospowers.rig.RigOctoCable.Cables cables = player.getAttached(com.jaymospowers.rig.RigOctoCable.CABLES);
		if (cables != null) {
			for (int i = 0; i < 2; i++) {
				if (cables.has(i)) {
					reach(t, i, model(player, partial, cables.get(i)), 0.0F, EXT_CABLE);
					flags |= PLACED;
				}
			}
		}
		// the shield arm (RigOctoWield): the lower left claw holds the hold's shield up over your back
		if (!front && (claws == null || claws[SHIELD_ARM] == null) && RigOctoWield.isShield(RigOctoWield.held(player))) {
			reach(t, SHIELD_ARM, v(side(SHIELD_ARM) * SHIELD_GUARD[0], SHIELD_GUARD[1], SHIELD_GUARD[2]), 0.0F, EXT_WALK);
		}
		float[] base = t.clone();
		Entity hold = held >= 0 ? player.level().getEntity(held) : null;
		if (hold != null) {
			// the upper claws on either side of it, telescoping out to it wherever it is
			boolean reaching = kind == RigOcto.MOVE_GRAB && k < 0.5F;
			Vec3 point = model(player, partial, hold.getBoundingBox().getCenter());
			double side = (hold.getBbWidth() * 0.5 + 0.1) * 16.0 / player.getScale();
			flags |= at(t, 0, point.add(-side, 0.0, 0.0), reaching ? 0.9F : 0.0F);
			flags |= at(t, 1, point.add(side, 0.0, 0.0), reaching ? 0.9F : 0.0F);
		} else if (kind == 0 && held < 0 && !gripping && !nano && ownView(player)) {
			// your own first person, at rest: the upper claws hover at the top corners of your view, so you see they're out
			float bob = Mth.sin(now * 0.08F) * 0.6F;
			for (int i = 0; i < 2; i++) {
				if (claws == null || claws[i] == null) {
					reach(t, i, v(side(i) * FP_HOVER[0], FP_HOVER[1] + (i == 0 ? bob : -bob), FP_HOVER[2]), 0.3F, EXT_FAR);
				}
			}
		} else if (held >= 0 || kind == RigOcto.MOVE_GRAB || kind == RigOcto.MOVE_HOLD) {
			// reaching out ahead, then drawn in close
			boolean reaching = kind == RigOcto.MOVE_GRAB && k < 0.5F;
			for (int i = 0; i < 2; i++) {
				flags |= at(t, i, v(side(i) * 3.0F, -2.0, reaching ? -30.0 : -20.0), reaching ? 0.9F : 0.0F);
			}
		}
		if (gripping) {
			// each upper claw closed on what its key holds (R the right, G the left), or dug into the wall it's tearing at
			for (int hand = 0; hand < 2; hand++) {
				Entity e = grips == null || grips.get(hand) < 0 ? null : player.level().getEntity(grips.get(hand));
				if (e != null) {
					// on its near side, so the claw closes on it rather than inside it
					Vec3 centre = e.getBoundingBox().getCenter();
					Vec3 toward = player.getEyePosition(partial).subtract(centre);
					toward = toward.lengthSqr() < 1.0E-4 ? Vec3.ZERO : toward.normalize().scale(e.getBbWidth() * 0.5);
					flags |= at(t, hand, model(player, partial, centre.add(toward)), 0.1F);
				} else if (tug != null && tug.has(hand)) {
					flags |= at(t, hand, model(player, partial, tug.get(hand)), 0.8F);
				}
			}
			WebTendrils.Combo combo = player.getAttached(WebTendrils.COMBO);
			Entity pinned = combo != null && combo.kind() == WebTendrilCombos.BARRAGE ? player.level().getEntity(combo.first()) : null;
			if (pinned != null) {
				// the barrage: the lower pair stabs the pinned creature over and over, one then the other
				float every = Math.max(1, WebTendrilCombos.barrageEvery(player));
				Vec3 point = model(player, partial, pinned.getBoundingBox().getCenter());
				for (int i = 2; i < 4; i++) {
					float s = ((now - combo.start()) / every + (i == 3 ? 0.5F : 0.0F)) % 1.0F;
					flags |= at(t, i, tip(base, i).lerp(point, bump(s)), 0.0F);
				}
			}
		}
		if (kind != RigOcto.MOVE_ANCHOR) {
			ANCHORS.remove(player.getUUID());
		}
		switch (kind) {
			case RigOcto.MOVE_WIND -> {
				// drawn back up over the shoulders with what they hold, quickly
				float drawn = Mth.clamp((now - move.start()) / (float) RigOcto.WIND_TICKS, 0.0F, 1.0F);
				for (int i = 0; i < 2; i++) {
					flags |= at(t, i, tip(base, i).lerp(v(side(i) * 7.0F, -20.0, 12.0), drawn), 0.4F);
				}
			}
			case RigOcto.MOVE_HURL -> {
				// snapped forward and up, claws open, the rods run out with the throw
				for (int i = 0; i < 2; i++) {
					flags |= at(t, i, v(side(i) * 4.0F, -6.0, -34.0), 1.0F);
				}
			}
			case RigOcto.MOVE_SKEWER -> {
				// the lower pair stabs ahead, then lifts what it ran through overhead and brings it down ahead
				for (int i = 2; i < 4; i++) {
					float s = side(i);
					Vec3 stab = v(s * 5.0F, 10.0, -30.0), lift = v(s * 5.0F, -24.0, -14.0), down = v(s * 5.0F, 26.0, -26.0);
					Vec3 point = k < 0.25F ? tip(base, i).lerp(stab, k / 0.25F) : k < 0.65F ? stab.lerp(lift, (k - 0.25F) / 0.4F)
						: lift.lerp(down, (k - 0.65F) / 0.35F);
					flags |= at(t, i, point, 0.0F);
				}
			}
			case RigOcto.MOVE_HAMMER -> {
				// the upper pair swings what it holds up overhead and brings it down ahead
				for (int i = 0; i < 2; i++) {
					float s = side(i);
					Vec3 lift = v(s * 4.0F, -40.0, -20.0), down = v(s * 4.0F, 24.0, -34.0);
					flags |= at(t, i, k < 0.45F ? tip(base, i).lerp(lift, k / 0.45F) : lift.lerp(down, Math.min(1.0F, (k - 0.45F) / 0.2F)), 0.0F);
				}
			}
			case RigOcto.MOVE_PINWHEEL -> {
				// all of them flat out in a wheel behind the back, spinning (posed as it turns, not eased)
				float spin = (now - move.start()) * SPIN_RATE;
				float[] start = {-0.75F * Mth.PI, -0.25F * Mth.PI, 0.75F * Mth.PI, 0.25F * Mth.PI, Mth.PI, 0.0F};
				for (int i = 0; i < ARM_COUNT; i++) {
					float c = Mth.cos(start[i] + spin), s = Mth.sin(start[i] + spin);
					// (behind the back off the spine, ahead of the chest off the reactor)
					reach(t, i, v(c * 18.0F, 6.0F + s * 18.0F, front ? -10.0 : 10.0), 0.8F, EXT_FAR, new float[] {c, s, 1.2F, 0.5F});
				}
				flags |= PLACED | SNAP;
			}
			case RigOcto.MOVE_VAULT -> {
				// the lower pair planted behind and below, pushing
				for (int i = 2; i < 4; i++) {
					flags |= at(t, i, v(side(i) * 8.0F, 30.0, 20.0), 0.6F);
				}
			}
			case RigOcto.MOVE_DIVE -> {
				// all of them point down at what's below
				for (int i = 0; i < ARM_COUNT; i++) {
					flags |= at(t, i, i < 2 ? v(side(i) * 12.0F, 38.0, -6.0) : i < 4 ? v(side(i) * 11.0F, 40.0, 6.0) : v(side(i) * 14.0F, 39.0, 0.0), 0.0F);
				}
			}
			case RigOcto.MOVE_ANCHOR -> {
				// the upper right arm telescopes out to where it bit and stays on it while it hauls
				Anchor anchor = ANCHORS.get(player.getUUID());
				if (anchor == null || anchor.start() != move.start()) {
					anchor = new Anchor(move.start(), anchorAt(player, partial));
					ANCHORS.put(player.getUUID(), anchor);
				}
				// shot straight out from where the claw was
				flags |= at(t, 0, tip(base, 0).lerp(model(player, partial, anchor.at()), Math.min(1.0F, k / 0.25F)), 0.0F);
			}
			case RigOcto.MOVE_LANCE -> flags |= at(t, 0, v(-3.0, -4.0, -14.0 - bump(k) * 20.0F), 0.0F);
			case RigOcto.MOVE_CRESCENT -> {
				// the upper left arm sweeps across ahead of the face, far enough out that the forearm passes clear of it
				float f = Mth.lerp(k, 1.1F, -1.1F);
				flags |= at(t, 1, v(Mth.sin(f) * 13.0F, -4.0, -28.0F - Mth.cos(f) * 3.0F), 0.6F);
			}
			case RigOcto.MOVE_CLAMP -> {
				for (int i = 0; i < 2; i++) {
					flags |= at(t, i, v(side(i) * 3.0F, -2.0, -22.0), 1.0F - k);
				}
			}
			case RigOcto.MOVE_LAUNCH -> {
				for (int i = 2; i < 4; i++) {
					flags |= at(t, i, v(side(i) * 5.0F, 22.0, -16.0).lerp(v(side(i) * 5.0F, -10.0, -22.0), bump(k)), 0.2F);
				}
			}
			case RigOcto.MOVE_JAB, RigOcto.MOVE_CROSS -> {
				// a telescoping punch out to the first thing down the look, and back: the right arm jabs, the left crosses
				// (straight out from where the claw was, as a jab goes, not swung round)
				int arm = kind == RigOcto.MOVE_JAB ? 0 : 1;
				flags |= at(t, arm, tip(base, arm).lerp(model(player, partial, punchAt(player, partial)), punch(k)), 0.0F);
				// the other arm guards, drawn in close over the shoulder
				flags |= at(t, 1 - arm, v(side(1 - arm) * 6.0F, -6.0, -8.0), 0.0F);
			}
			case RigOcto.MOVE_BLAST -> {
				// all the claws close on one point ahead of the chest, open, and tremble as it builds
				Vec3 eye = player.getEyePosition(partial), look = player.getViewVector(partial);
				Vec3 focus = model(player, partial, eye.add(look.scale(1.6)).subtract(0.0, 0.3, 0.0));
				float shake = k < 0.5F ? Mth.sin(now * 3.1F) * 0.35F : 0.0F;
				for (int i = 0; i < ARM_COUNT; i++) {
					double sx = side(i) * 1.2 + shake, sy = i < 2 ? -1.0 : i < 4 ? 1.0 : 0.0;
					Vec3 point = tip(base, i).lerp(focus.add(sx, sy, 0.0), Math.min(1.0F, k / 0.2F));
					reach(t, i, point, k < 0.5F ? 1.0F : 0.5F, EXT_FAR, i < 2 ? high(i) : clear(i));
				}
				flags |= PLACED;
			}
			case RigOcto.MOVE_WATCH -> {
				// one arm darts out, a different one each time
				int i = (int)(move.start() % RigOcto.arms(player));
				Vec3 point = i < 2 ? v(side(i) * 3.0F, -4.0, -14.0 - bump(k) * 20.0F) : i < 4 ? v(side(i) * 5.0F, 14.0, -12.0 - bump(k) * 18.0F)
					: v(side(i) * 7.0F, 5.0, -13.0 - bump(k) * 19.0F);
				flags |= at(t, i, point, 0.0F);
			}
			default -> {
			}
		}
		com.jaymospowers.rig.RigOctoWork.Digs digs = player.getAttached(com.jaymospowers.rig.RigOctoWork.DIGS);
		if (digs != null) {
			// the work arms: each digging claw on the near face of its block, its prongs working open and shut
			Vec3 eye = player.getEyePosition(partial);
			for (int i = 0; i < ARM_COUNT; i++) {
				net.minecraft.core.BlockPos block = digs.arm(i);
				if (block != null) {
					Vec3 centre = Vec3.atCenterOf(block);
					Vec3 toward = eye.subtract(centre);
					toward = toward.lengthSqr() < 1.0E-4 ? Vec3.ZERO : toward.normalize().scale(0.55);
					float chew = 0.35F + 0.3F * Mth.sin(now * 1.7F + i);
					flags |= at(t, i, model(player, partial, centre.add(toward)), chew);
				}
			}
		}
		if (limbFrame != null) {
			flags |= limbs(player, partial, limbFrame, t, kind == 0 && held < 0 && !gripping && digs == null, claws != null);
		}
		limp(player, t, now);
		return flags;
	}

	/**
	 * The arms in one of their own finishers ({@code rig/ArmFinishers}, {@code scene/SuitScenes}), {@code s} its ticks. Hammered:
	 * the upper claws shut on either side of them from the grab till they're let lie, the lower pair braced on the floor
	 * behind. Once round: every claw flung out level, and the body's turn carries them.
	 */
	private static int finisher(Player player, float partial, float[] t, float s, com.jaymospowers.core.finisher.Finishers.Kind kind) {
		float[] base = t.clone();
		int arms = RigOcto.arms(player);
		if (kind == com.jaymospowers.core.finisher.Finishers.Kind.O_SPIN) {
			float out = smooth(s, 11.0F, 15.0F) * (1.0F - smooth(s, 27.0F, 35.0F)), coil = smooth(s, 2.0F, 9.0F) * (1.0F - smooth(s, 11.0F, 13.0F));
			for (int i = 0; i < arms; i++) {
				float side = side(i);
				// (ahead and to the side for the upper pair, behind for the lower, out flat for the middle)
				Vec3 flung = i < 2 ? v(side * 34.0F, 3.0, -34.0) : i < 4 ? v(side * 34.0F, 9.0, 34.0) : v(side * 48.0F, 6.0, 0.0);
				Vec3 wound = v(side * 10.0F, 4.0 + i * 1.5, i < 2 ? -12.0 : 12.0);
				at(t, i, tip(base, i).lerp(wound, coil).lerp(flung, out), 0.2F + 0.6F * out);
			}
			return PLACED | (out > 0.0F ? SNAP : 0);
		}
		int id = com.jaymospowers.core.finisher.Finishers.of(player).target();
		if (!(player.level().getEntity(id) instanceof LivingEntity foe)) {
			return 0;
		}
		// (lifted for a friend to strike: let go of as the blow lands)
		float off = kind.together() ? com.jaymospowers.core.finisher.scene.TogetherScenes.STRUCK - 1.0F : 51.0F;
		float hold = smooth(s, 1.0F, 5.0F) * (1.0F - smooth(s, off, off + 7.0F));
		for (int i = 0; i < 2; i++) {
			// (each on its own side of them, as they face you: your right claw at their left)
			Vec3 grip = com.jaymospowers.client.finisher.ScenePose.torso(foe, -side(i) * 5.5F, 5.0F, -1.0F, partial);
			Vec3 local = grip == null ? null : com.jaymospowers.client.finisher.ScenePose.local(player, grip, partial);
			if (local != null) {
				at(t, i, tip(base, i).lerp(local, hold), s < 4.0F || s > off ? 0.9F : 0.0F);
			}
		}
		float brace = smooth(s, 4.0F, 9.0F) * (1.0F - smooth(s, 52.0F, 60.0F));
		var stage = com.jaymospowers.core.finisher.scene.Stage.of(player);
		for (int i = 2; i < arms && stage != null; i++) {
			Vec3 local = com.jaymospowers.client.finisher.ScenePose.local(player, stage.at(i < 4 ? -1.0 : -0.2, 0.0, -side(i) * (i < 4 ? 1.1 : 1.5)), partial);
			if (local != null) {
				at(t, i, tip(base, i).lerp(local, brace), 0.15F);
			}
		}
		return PLACED | (hold >= 1.0F ? SNAP : 0);
	}

	/** 0 before {@code from}, 1 past {@code to}, eased between. */
	private static float smooth(float s, float from, float to) {
		float k = Mth.clamp((s - from) / (to - from), 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	// ---- (Andy, 2026-12-16/17) getting up on the arms, the shield wrap, the fall caught, the perch, the idle -------------------

	/** {@code player}'s limbs this frame ({@link com.jaymospowers.client.limbs.LimbPose}) if they're these arms or six legs. */
	private static com.jaymospowers.client.limbs.LimbPose.@Nullable Frame limbFrame(Player player, float partial) {
		com.jaymospowers.client.limbs.LimbPose.Frame frame = com.jaymospowers.client.limbs.LimbPose.of(player, partial);
		if (frame == null) {
			return null;
		}
		int kind = frame.kind();
		boolean octo = kind == com.jaymospowers.core.limbs.LimbLift.OCTO && RigOcto.wears(player);
		boolean six = (kind == com.jaymospowers.core.limbs.LimbLift.NANITE || kind == com.jaymospowers.core.limbs.LimbLift.ROUGH_NANITE) && !RigOcto.wears(player);
		return octo || six ? frame : null;
	}

	/** Knocked down, tumbling limp or falling far: the arms come out by themselves for it (with a Reactor Implant, put away). */
	private static boolean burst(com.jaymospowers.client.limbs.LimbPose.@Nullable Frame frame) {
		return frame != null && (frame.rising() || frame.wrap() > 0.0F || frame.fall() > 0.0F);
	}

	/**
	 * A nanite host with no back legs out (put away with Tock in them, or not opened yet: the rough legs poured out just for
	 * it): the six legs of cubes pour out to get them up, catch them, or wrap them, and go back in after.
	 */
	private static boolean burstNano(Player player, float partial) {
		if (RigOcto.wears(player) || com.jaymospowers.power.nanite.form.BackLegs.out(player)) {
			return false;
		}
		return burst(limbFrame(player, partial));
	}

	/** Where each claw goes for the get-up, the wrap, the fall, the perch, and the idle's fidgets and mood. */
	private static int limbs(Player player, float partial, com.jaymospowers.client.limbs.LimbPose.Frame f, float[] t, boolean free, boolean walking) {
		int arms = nano ? ARM_COUNT : RigOcto.arms(player);
		Vec3 feet = player.getPosition(partial);
		int flags = 0;
		if (f.rising() || f.wrap() > 0.0F || f.fall() > 0.0F || f.perch() > 0.0F && !walking && !f.ownView()) {
			int mode = f.rising() ? (f.option() == 2 ? 1 : 0) : f.wrap() > 0.0F ? 2 : f.fall() > 0.0F ? 3 : 4;
			for (int i = 0; i < arms; i++) {
				if (!nano && com.jaymospowers.rig.RigOctoArms.broken(player, i)) {
					continue;
				}
				float side = side(i);
				if (mode == 1 && i < 2 || mode == 2) {
					// the guard: the upper pair crossed in front; limp: every arm wrapped round the front like a shield
					float y = mode == 1 ? 2.0F : 3.0F + (i / 2) * 4.0F;
					reach(t, i, v(-side * 3.5F, y, mode == 1 ? -10.0F : -5.0F), 0.0F, EXT_FAR);
					flags |= PLACED;
					continue;
				}
				// planted round the body (upper pair toward the head, lower toward the feet), on the ground
				double along = i < 2 ? -0.7 : i < 4 ? 0.6 : 0.0;
				double out = mode == 4 ? 1.3 : mode == 3 ? 0.85 : f.option() >= 3 ? 0.75 : 1.0;
				Vec3 off = f.world(-side * out, 0.0, along * (mode == 3 ? 0.7 : 1.0));
				if (mode == 3) {
					off = off.add(0.0, -f.below(), 0.0);
				}
				Vec3 at = com.jaymospowers.client.limbs.LimbPose.planted(player, feet.add(off)).subtract(feet);
				if (nano && com.jaymospowers.client.limbs.LimbPose.creatureAt(player, feet.add(at))) {
					// never on a creature: the free spot beside it
					at = at.add(f.world(-side * 0.7, 0.0, 0.0));
				}
				org.joml.Vector3f tip = f.model(at.x, at.y, at.z);
				org.joml.Vector3f up = f.model(at.x, at.y + 1.0, at.z).sub(tip).normalize();
				// the knees arched up off the ground, out to its side (high in the perch)
				float high = mode == 4 ? 1.4F : 0.9F;
				float[] way = {side * 0.8F + up.x * high, up.y * high, up.z * high, 0.45F};
				float weight = mode == 0 || mode == 1 ? f.hoist() : mode == 3 ? f.fall() : f.perch();
				Vec3 rest = tip(t, i);
				Vec3 goal = new Vec3(tip.x, tip.y, tip.z);
				reach(t, i, rest.lerp(goal, weight), mode == 3 ? 0.6F : 0.1F, EXT_FAR, way);
				flags |= PLACED;
			}
			return flags;
		}
		if (!free || f.ownView() || walking && !nano) {
			return flags;
		}
		// the mood: reared up, claws open (a Core's upper pair aimed at the foe; the nanites' turn to nothing)
		float mood = f.mood();
		if (mood > 0.0F) {
			Vec3 foe = f.foe();
			for (int i = 0; i < Math.min(2, arms); i++) {
				int o = i * VALUES;
				t[o] += 0.45F * mood;
				t[o + 6] = Mth.lerp(mood, t[o + 6], 0.7F);
				if (!nano && foe != null && mood > 0.5F) {
					Vec3 chest = player.getPosition(partial).add(0.0, 1.3 * player.getScale(), 0.0);
					Vec3 toward = feetTo(player, partial, foe).subtract(chest);
					Vec3 point = chest.add(toward.normalize().scale(Math.min(1.6, toward.length())));
					reach(t, i, model(player, partial, point).add(-side(i) * 2.0, 0.0, 0.0), 0.7F, EXT_FAR);
					flags |= PLACED;
				}
			}
		}
		// a fidget every few seconds: a Core's claws opening and shutting or telescoping out and back (Andy's pick); the
		// nanites' legs lifting and flexing
		if (f.idle() > 0.9F && f.fidget() >= 0 && mood < 0.5F) {
			int i = (f.fidget() / 2) % Math.max(1, arms);
			int o = i * VALUES;
			float bell = Mth.sin(Mth.PI * f.fidgetAt());
			if (nano) {
				if (!walking) {
					t[o] += 0.5F * bell;
					t[o + 3] += 0.6F * bell;
				}
			} else if (f.fidget() % 2 == 0) {
				t[o + 6] = Mth.lerp(bell, t[o + 6], 0.3F + 0.6F * Math.abs(Mth.sin(Mth.TWO_PI * f.fidgetAt())));
			} else {
				t[o + 5] = Math.max(t[o + 5], 1.0F + 1.6F * bell);
			}
		}
		return flags;
	}

	/** {@code foe} (from the feet) in the world. */
	private static Vec3 feetTo(Player player, float partial, Vec3 foe) {
		return player.getPosition(partial).add(foe);
	}

	/**
	 * The six legs' planted feet moved by the idle (Andy's picks): a foot never on a creature (to the free spot beside it,
	 * lifted out of the way of one that walks under it); idle, a tip tapping, or the footing shifting.
	 */
	private static Vec3[] nanoFeet(Player player, com.jaymospowers.client.limbs.LimbPose.Frame f, Vec3[] claws) {
		Vec3[] out = claws.clone();
		Vec3 centre = player.position();
		for (int i = 0; i < out.length; i++) {
			Vec3 foot = out[i];
			if (foot == null) {
				continue;
			}
			if (com.jaymospowers.client.limbs.LimbPose.creatureAt(player, foot)) {
				Vec3 away = new Vec3(foot.x - centre.x, 0.0, foot.z - centre.z);
				away = away.lengthSqr() < 1.0E-4 ? new Vec3(side(i), 0.0, 0.0) : away.normalize();
				Vec3 beside = foot.add(new Vec3(-away.z, 0.0, away.x).scale(side(i) * 0.7));
				out[i] = com.jaymospowers.client.limbs.LimbPose.creatureAt(player, beside) ? foot.add(0.0, 0.7, 0.0) : beside;
				continue;
			}
			if (f.idle() > 0.9F && f.fidget() >= 0 && (f.fidget() / 2) % out.length == i && f.mood() < 0.5F) {
				float bell = Mth.sin(Mth.PI * f.fidgetAt());
				if (f.fidget() % 2 == 0) {
					// the tip tapping
					out[i] = foot.add(0.0, 0.12 * Math.abs(Mth.sin(3.0F * Mth.PI * f.fidgetAt())), 0.0);
				} else {
					// shifting its footing a little, out and back
					Vec3 away = new Vec3(foot.x - centre.x, 0.0, foot.z - centre.z);
					out[i] = away.lengthSqr() < 1.0E-4 ? foot : foot.add(away.normalize().scale(0.2 * bell)).add(0.0, 0.15 * bell, 0.0);
				}
			}
		}
		return out;
	}

	/**
	 * (Andy's nanite suit pick f4) A broken arm hangs limp from its mount, down and a little out, swaying as you move, its
	 * claw half open, whatever the rest are doing.
	 */
	private static void limp(Player player, float[] t, float now) {
		if (!com.jaymospowers.rig.RigOcto.wears(player)) {
			return;
		}
		for (int i = 0; i < ARM_COUNT; i++) {
			if (com.jaymospowers.rig.RigOctoArms.broken(player, i)) {
				float[] m = mount(i);
				float sway = Mth.sin(now * 0.11F + i * 1.7F) * 1.5F + (float) player.getDeltaMovement().horizontalDistance() * 6.0F;
				reach(t, i, v(m[0] + side(i) * 3.0F, m[1] + 20.0F, m[2] + 4.0F + sway), 0.5F, 1.0F);
			}
		}
	}

	/** Out and back over a move (0..1..0). */
	private static float bump(float k) {
		return k < 0.35F ? k / 0.35F : 1.0F - (k - 0.35F) / 0.65F;
	}

	/** A punch: out fast, held a moment, back (0..1..0). */
	private static float punch(float k) {
		return k < 0.25F ? k / 0.25F : k < 0.5F ? 1.0F : 1.0F - (k - 0.5F) / 0.5F;
	}

	// ---- render -----------------------------------------------------------------------------------------------------------

	/** (From {@link RigSuit#extract}) what the arms are doing on {@code player} this frame. */
	static void extract(Player player, AvatarRenderState state, float partialTicks) {
		// (a steam harness's arms are SteamHarnessLayer's)
		float[] arms = RigOcto.wears(player) || (com.jaymospowers.power.nanite.form.NanoArms.out(player) || burstNano(player, partialTicks)
			|| NANO_FOLDING.containsKey(player.getUUID())) && !state.isInvisible ? pose(player, partialTicks) : null;
		state.setData(ARMS, arms);
		state.setData(HELD, arms == null ? null : held(player));
	}

	/**
	 * (From the living renderers' state, SteamHarnessLayer) a steam work harness's arms on {@code entity}: a player's as they
	 * work (and not when an Octo Core is worn, whose arms are drawn instead), anyone else's at rest, striking at the job
	 * with each swing of the hand.
	 */
	static void extractHarness(LivingEntity entity, net.minecraft.client.renderer.entity.state.LivingEntityRenderState state, float partialTicks) {
		float[] arms = null;
		if (entity instanceof Player player) {
			arms = SteamHarness.in(player) ? pose(player, partialTicks) : null;
		} else if (entity.getAttached(com.jaymospowers.power.nanite.server.NanoNpcs.RISEN) != null) {
			// (Andy's nanite pick u4) a Swarm body risen on six nanite legs to come over a wall after its foe
			arms = poseNanoFolk(entity, partialTicks);
		} else if (SteamHarness.wears(entity)) {
			arms = poseWorker(entity, partialTicks, false);
		} else if (RigOcto.is(entity.getItemBySlot(EquipmentSlot.CHEST))) {
			// (an Octo Core on someone not a player: the Mad Tinkerer digging on the road) its four arms, worked as a harness's
			arms = poseWorker(entity, partialTicks, true);
		} else {
			WORKERS.remove(entity);
		}
		state.setData(HARNESS, arms);
	}

	/** (From SteamHarnessLayer) a steam harness's arms, drawn on the body bone of any humanoid. */
	static void submitHarness(PoseStack poseStack, SubmitNodeCollector collector, int light, net.minecraft.client.renderer.entity.state.LivingEntityRenderState state,
		net.minecraft.client.model.HumanoidModel<?> parent) {
		float[] p = state.getData(HARNESS);
		if (p == null) {
			return;
		}
		poseStack.pushPose();
		parent.body.translateAndRotate(poseStack);
		int extras = ARM_COUNT * VALUES;
		boolean steamArms = p.length > extras + EXTRA_STEAM && p[extras + EXTRA_STEAM] > 0.5F;
		// (a harness's brass; an Octo Core's own gunmetal sheet, unpainted)
		draw(poseStack, collector, light, p, steamArms ? HARNESS_BRASS : -1, -1, null);
		poseStack.popPose();
	}

	/** A worker's harness pose, eased on from the last (kept as long as the worker is). */
	private static final Map<LivingEntity, float[]> WORKERS = new java.util.WeakHashMap<>();
	/** A worker's claws strike this far out along the look (pixels), from the eyes this high over the neck (pixels). */
	static final float WORKER_STRIKE = 22.0F, WORKER_EYES = -4.0F;

	/**
	 * A steam-town worker's harness (Jaymo's Kingdoms puts it on them): the arms arched over the shoulders at rest, and with
	 * each swing of the worker's hand both claws strike out along the look at what they're working, a pick blow or a block
	 * set, the two a beat apart.
	 */
	private static float[] poseWorker(LivingEntity entity, float partial, boolean octo) {
		float now = entity.level().getGameTime() + partial;
		float[] want = new float[ARM_COUNT * VALUES];
		float[] fold = new float[ARM_COUNT * VALUES];
		// (a harness has two arms; an Octo Core four, the Core itself in the chest slot and no boiler)
		int armsOut = octo ? 4 : SteamHarness.ARMS;
		front = false;
		steam = !octo;
		tanked = !octo;
		over = !octo && !entity.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
		try {
			rest(want, now + entity.getId() * 7.0F);
			folded(fold);
			System.arraycopy(fold, armsOut * VALUES, want, armsOut * VALUES, (ARM_COUNT - armsOut) * VALUES);
			float swing = entity.getSwingAnimation(partial);
			if (swing > 0.0F) {
				float pitch = entity.getViewXRot(partial) * Mth.DEG_TO_RAD;
				Vec3 eyes = v(0.0, WORKER_EYES, 0.0);
				Vec3 look = new Vec3(0.0, Math.sin(pitch), -Math.cos(pitch));
				for (int i = 0; i < armsOut; i++) {
					float k = Mth.clamp(swing * 1.4F - i * 0.3F, 0.0F, 1.0F);
					Vec3 point = eyes.add(look.scale(WORKER_STRIKE * (0.6F + 0.4F * bump(k)))).add(side(i) * 3.0, 0.0, 0.0);
					at(want, i, tip(want, i).lerp(point, bump(k)), 0.6F - 0.5F * bump(k));
				}
			}
			float[] pose = WORKERS.get(entity);
			if (pose == null || pose.length != want.length) {
				pose = want.clone();
				WORKERS.put(entity, pose);
			} else {
				for (int i = 0; i < pose.length; i++) {
					pose[i] += (i % VALUES < 3 ? turn(pose[i], want[i]) : want[i] - pose[i]) * EASE_PLACED;
				}
			}
			float[] out = java.util.Arrays.copyOf(pose, pose.length + EXTRAS);
			out[pose.length + EXTRA_LIGHT] = octo ? 1.0F : 0.0F;
			out[pose.length + EXTRA_TANK] = octo ? 0.0F : 1.0F;
			out[pose.length + EXTRA_OVER] = over ? 1.0F : 0.0F;
			out[pose.length + EXTRA_STEAM] = octo ? 0.0F : 1.0F;
			return out;
		} finally {
			steam = false;
			tanked = false;
			over = false;
		}
	}

	/**
	 * A Swarm body's six nanite legs as it comes over a wall (NanoNpcs#RISEN): rooted round its waist, the three on the wall side
	 * (0, 1 and 4) high on its back reaching up over its shoulders onto the wall while it climbs, the rest down to the ground,
	 * stepping in turn. Drawn in the nanites' own gunmetal and amethyst, as a player's are.
	 */
	private static float[] poseNanoFolk(LivingEntity entity, float partial) {
		float now = entity.level().getGameTime() + partial + entity.getId() * 5.0F;
		boolean climbing = entity.getDeltaMovement().y > 0.05;
		float[] want = new float[ARM_COUNT * VALUES];
		float[] mounts = new float[ARM_COUNT * 3];
		nano = true;
		try {
			for (int i = 0; i < ARM_COUNT; i++) {
				boolean high = climbing && (i == 0 || i == 1 || i == 4);
				double dx = NANO_WAYS[i][0], dz = NANO_WAYS[i][1];
				double flat = Math.sqrt(dx * dx + dz * dz);
				dx /= flat;
				dz /= flat;
				float step = Mth.sin(now * 0.45F + i * 2.1F);
				Vec3 tip;
				float[] way;
				if (high) {
					// across the back, reaching up over the shoulders onto the wall ahead
					double across = i == 4 ? 0.0 : side(i) * NANO_HIGH_SPREAD;
					mounts[i * 3] = (float)Mth.clamp(across, -NANO_RING_X, NANO_RING_X);
					mounts[i * 3 + 1] = NANO_SHOULDER;
					mounts[i * 3 + 2] = NANO_RING_Z;
					tip = v(across * 1.6, -9.0 + 3.0 * step, -11.0);
					way = new float[] {(float)across * 0.2F, -1.4F, -0.6F, 0.45F};
				} else {
					double edge = ring(dx, dz);
					mounts[i * 3] = (float)(dx * edge);
					mounts[i * 3 + 1] = NANO_WAIST;
					mounts[i * 3 + 2] = (float)(dz * edge);
					tip = v(dx * 10.0, NANO_WAIST + 13.0 - Math.max(0.0F, step) * 3.0, dz * 10.0 + (climbing ? -4.0 : 0.0));
					way = new float[] {(float)dx, -0.6F, (float)dz, 0.45F};
				}
				nanoMounts = mounts;
				reach(want, i, tip, 0.15F, EXT_WALK, way);
				NANO_PLANTED[i] = !high && step <= 0.0F || high ? 1.0F : 0.0F;
			}
			float[] pose = WORKERS.get(entity);
			if (pose == null || pose.length != want.length) {
				pose = want.clone();
				WORKERS.put(entity, pose);
			} else {
				for (int i = 0; i < pose.length; i++) {
					pose[i] += (i % VALUES < 3 ? turn(pose[i], want[i]) : want[i] - pose[i]) * EASE_PLACED;
				}
			}
			float[] out = java.util.Arrays.copyOf(pose, pose.length + EXTRAS);
			out[pose.length + EXTRA_LIGHT] = 1.0F;
			out[pose.length + EXTRA_NANO] = 1.0F;
			System.arraycopy(mounts, 0, out, pose.length + EXTRA_MOUNTS, mounts.length);
			System.arraycopy(NANO_PLANTED, 0, out, pose.length + EXTRA_PLANTED, NANO_PLANTED.length);
			return out;
		} finally {
			nanoMounts = null;
			nano = false;
		}
	}

	/** The hold's weapon or shield, in the claw that carries it, while the arms are out (null otherwise). */
	private static @Nullable Held held(Player player) {
		if (!RigOcto.out(player)) {
			return null;
		}
		ItemStack stack = RigOctoWield.held(player);
		boolean shield = RigOctoWield.isShield(stack);
		if (!shield && !RigOctoWield.wields(stack)) {
			return null;
		}
		ItemStackRenderState item = new ItemStackRenderState();
		Minecraft.getInstance().getItemModelResolver().updateForLiving(item, stack, ItemDisplayContext.THIRD_PERSON_LEFT_HAND, player);
		return item.isEmpty() ? null : new Held(item, shield ? SHIELD_ARM : WEAPON_ARM);
	}

	/** The arms' pose on {@code player} this frame, eased on from the last; null when they aren't worn. */
	private static float @Nullable [] pose(Player player, float partialTicks) {
		UUID id = player.getUUID();
		boolean nanoArms = !RigOcto.wears(player) && (com.jaymospowers.power.nanite.form.NanoArms.out(player) || burstNano(player, partialTicks));
		// off the six legs: they draw back in round your waist rather than vanishing (and their roots stay where they were)
		boolean foldingIn = !nanoArms && !RigOcto.wears(player) && !SteamHarness.in(player) && NANO_FOLDING.containsKey(id)
			&& UNFOLD.getOrDefault(id, 0.0F) > 0.02F;
		if (nanoArms) {
			NANO_FOLDING.put(id, 1.0F);
		}
		if (!RigOcto.wears(player) && !SteamHarness.in(player) && !nanoArms && !foldingIn) {
			NANO_FOLDING.remove(id);
			NANO_CLOCK.remove(id);
			POSE.remove(id);
			UNFOLD.remove(id);
			ANCHORS.remove(id);
			FRONT.remove(id);
			NANO_MOUNTS.remove(id);
			return null;
		}
		// (the arms always come from the back now: MOUNT_FRONT is retired, Andy's "one look")
		boolean reactor = !nanoArms && panelled(player);
		Boolean wasReactor = FRONT.put(id, false);
		front = false;
		// a steam harness: its two arms round the boiler on its spine, out over a chestplate
		nano = nanoArms || foldingIn;
		folding = foldingIn;
		if (foldingIn) {
			float[] kept = NANO_MOUNTS.get(id);
			nanoMounts = kept != null ? kept.clone() : null;
			java.util.Arrays.fill(NANO_PLANTED, 0.0F);
		}
		steam = !RigOcto.wears(player) && !nano;
		tanked = steam || RigOctoTank.fitted(player);
		over = steam ? !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && !HiddenArmor.hidden(player, EquipmentSlot.CHEST) : overArmour(player);
		try {
			float[] pose = pose(player, partialTicks, id, wasReactor != null && wasReactor);
			// after the arms: which mount they're drawn from, how bright their lights are, and whether the tank's there
			float[] out = java.util.Arrays.copyOf(pose, pose.length + EXTRAS);
			out[pose.length + EXTRA_REACTOR] = reactor ? 1.0F : 0.0F;
			out[pose.length + EXTRA_LIGHT] = steam ? 0.0F : nano ? Math.max(0.35F, com.jaymospowers.client.power.nanite.NanoLook.energy(player))
				: lightLevel(player, player.level().getGameTime() + partialTicks);
			out[pose.length + EXTRA_TANK] = tanked ? 1.0F : 0.0F;
			out[pose.length + EXTRA_OVER] = over ? 1.0F : 0.0F;
			out[pose.length + EXTRA_STEAM] = steam ? 1.0F : 0.0F;
			out[pose.length + EXTRA_NANO] = nano ? 1.0F : 0.0F;
			if (nano && nanoMounts != null) {
				System.arraycopy(nanoMounts, 0, out, pose.length + EXTRA_MOUNTS, nanoMounts.length);
				System.arraycopy(NANO_PLANTED, 0, out, pose.length + EXTRA_PLANTED, NANO_PLANTED.length);
			}
			return out;
		} finally {
			nanoMounts = null;
			nano = false;
			folding = false;
			front = false;
			tanked = false;
			over = false;
			steam = false;
		}
	}

	private static float[] pose(Player player, float partialTicks, UUID id, boolean moved) {
		float now = player.level().getGameTime() + partialTicks;
		boolean out = nano ? !folding : steam ? SteamHarness.working(player) : RigOcto.out(player) || burst(limbFrame(player, partialTicks));
		float unfold = UNFOLD.getOrDefault(id, 0.0F);
		if (nano) {
			// the nanites' legs come out (or draw in) over the same half second as every other nanite change, by the clock
			Float last = NANO_CLOCK.put(id, now);
			float dt = last == null ? 0.0F : Mth.clamp(now - last, 0.0F, 4.0F) / 20.0F;
			float step = dt / com.jaymospowers.client.power.nanite.look.NaniteTail.CHANGE;
			unfold = out ? Math.min(1.0F, unfold + step) : Math.max(0.0F, unfold - step);
		} else {
			unfold += ((out ? 1.0F : 0.0F) - unfold) * UNFOLD_EASE;
		}
		UNFOLD.put(id, unfold);
		if (nano) {
			unfold = unfold * unfold * (3.0F - 2.0F * unfold);
		}
		float[] want = new float[ARM_COUNT * VALUES];
		float[] fold = new float[ARM_COUNT * VALUES];
		int flags = 0;
		if (out) {
			flags = target(player, partialTicks, want, now);
		} else {
			rest(want, now);
			if (front) {
				faceFront(want);
			}
		}
		folded(fold);
		if (front) {
			faceFront(fold);
		}
		// short of the top grade, the middle pair stays folded away (a steam harness has the upper pair alone); but the arm walk is
		// always on six (Andy's nanite pick Q6), so walking or climbing the middle pair comes out on any Core, and the nanites
		// always grow all six
		int arms = steam ? SteamHarness.ARMS : nano || RigOctoWalk.active(player) ? RigOcto.MAX_ARMS : RigOcto.arms(player);
		System.arraycopy(fold, arms * VALUES, want, arms * VALUES, (ARM_COUNT - arms) * VALUES);
		for (int i = 0; i < want.length; i++) {
			// the three turns of the socket go the short way round
			want[i] = i % VALUES < 3 ? fold[i] + turn(fold[i], want[i]) * unfold : Mth.lerp(unfold, fold[i], want[i]);
		}
		float[] pose = POSE.get(id);
		if (pose == null || (flags & SNAP) != 0 || moved) {
			pose = want.clone();
			POSE.put(id, pose);
		} else {
			// low on power, the arms are slow to follow (B3)
			float ease = ((flags & PLACED) != 0 ? EASE_PLACED : EASE) * Mth.lerp(powerLevel(player), SLOW_MIN, 1.0F);
			for (int i = 0; i < pose.length; i++) {
				pose[i] += (i % VALUES < 3 ? turn(pose[i], want[i]) : want[i] - pose[i]) * ease;
			}
		}
		return pose.clone();
	}

	// ---- the charge shown on the Core (B3) ------------------------------------------------------------------------------

	/** {@code player}'s Core's power (its charge and its tank's air) as a share of a full Core's charge, at most 1. */
	static float powerShare(Player player) {
		return Math.min(1.0F, Rig.power(player) / (float)Rig.maxCharge(player));
	}

	/** How far up the arms and the reactor run (0..1): full down to {@link #DIM_BELOW} of their power, then falling to none. */
	static float powerLevel(Player player) {
		if (player.isCreative()) {
			return 1.0F;
		}
		if (!RigOcto.wears(player)) {
			// a steam harness slows as its steam runs low
			return SteamHarness.in(player) ? Mth.clamp(SteamHarness.steamShare(player) / DIM_BELOW, 0.0F, 1.0F) : 1.0F;
		}
		return Mth.clamp(powerShare(player) / DIM_BELOW, 0.0F, 1.0F);
	}

	/** How bright the lights burn at time {@code time} (0..1): dimmed with the power, and sputtering when it's nearly gone. */
	static float lightLevel(Player player, float time) {
		float level = powerLevel(player);
		if (level >= 1.0F) {
			return 1.0F;
		}
		float v = Mth.lerp(level, DIM_MIN, 1.0F);
		if (powerShare(player) < SPUTTER_BELOW && Mth.sin(time * 1.7F + player.getId()) * Mth.sin(time * 0.53F) > 0.3F) {
			// a sputter: the light catches and drops
			v *= 0.35F;
		}
		return v;
	}

	/** (From {@link RigSuit#extract}) the Core's own glow ({@code glow}, a grey) dimmed as the Octo Core's power falls. */
	static int powerLight(Player player, float time, int glow) {
		if (!RigOcto.wears(player)) {
			return glow;
		}
		float v = lightLevel(player, time);
		return v >= 1.0F ? glow : RigSuit.lit(glow, RigSuit.grey(v));
	}

	/** Every tick: an Octo Core's arms out with their power nearly gone hiss and puff smoke from their mounts. */
	private static void sputter(Minecraft minecraft) {
		if (minecraft.level == null || minecraft.isPaused()) {
			return;
		}
		net.minecraft.util.RandomSource random = minecraft.level.getRandom();
		for (Player player : minecraft.level.players()) {
			if (!RigOcto.out(player) || player.isCreative() || player.isSpectator() || player.isInvisible() || powerShare(player) >= SPUTTER_BELOW) {
				continue;
			}
			// between the shoulders, a little behind the back
			float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
			double x = player.getX() + Mth.sin(yaw) * 0.3, y = player.getY() + player.getBbHeight() * 0.72, z = player.getZ() - Mth.cos(yaw) * 0.3;
			if (random.nextInt(SMOKE_ONE_IN) == 0) {
				minecraft.level.addParticle(ParticleTypes.SMOKE, x + (random.nextDouble() - 0.5) * 0.4, y, z + (random.nextDouble() - 0.5) * 0.4,
					0.0, 0.02, 0.0);
			}
			if (random.nextInt(HISS_ONE_IN) == 0) {
				minecraft.level.playLocalSound(x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.15F, 1.6F + random.nextFloat() * 0.3F, false);
				for (int i = 0; i < 4; i++) {
					minecraft.level.addParticle(ParticleTypes.CLOUD, x, y, z, (random.nextDouble() - 0.5) * 0.08, 0.03, (random.nextDouble() - 0.5) * 0.08);
				}
			}
		}
	}

	/** The short way round from angle {@code from} to {@code to} (radians). */
	private static float turn(float from, float to) {
		return Mth.wrapDegrees((to - from) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
	}

	/** (From {@link RigSuit}'s layer) draws the arms on the body bone. */
	static void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, PlayerModel parent) {
		float[] p = state.getData(ARMS);
		if (p == null) {
			return;
		}
		poseStack.pushPose();
		parent.body.translateAndRotate(poseStack);
		// painted at the Forge: the arms take the trim's paint (else the Core's plates'), and the lights' colour
		Integer trim = state.getData(RigSuit.TRIM);
		int[] plates = state.getData(RigSuit.COLORS);
		int paint = trim != null ? trim : plates != null ? plates[Rig.Piece.CORE.ordinal()] : -1;
		Integer lights = state.getData(RigSuit.LIGHTS);
		drawingFor = state.id;
		draw(poseStack, collector, light, p, paint, lights == null ? -1 : lights, state.getData(HELD));
		drawingFor = -1;
		poseStack.popPose();
	}

	/** Whose arms {@link #draw} is drawing (an entity id), or -1 if no one's in particular: the nanites' legs take their colours. */
	private static int drawingFor = -1;

	/** The arms in pose {@code p}, from the body's model space, in {@code paint} with lights in {@code lights} (-1 for their own). */
	private static void draw(PoseStack poseStack, SubmitNodeCollector collector, int light, float[] p, int paint, int lights, @Nullable Held held) {
		bake();
		int extras = ARM_COUNT * VALUES;
		// (the extra once said the arms were on the reactor; they're always on the back now, and it says the panels are drawn)
		boolean panelled = p.length > extras + EXTRA_REACTOR && p[extras + EXTRA_REACTOR] > 0.5F;
		float bright = p.length > extras + EXTRA_LIGHT ? p[extras + EXTRA_LIGHT] : 1.0F;
		boolean slung = p.length > extras + EXTRA_TANK && p[extras + EXTRA_TANK] > 0.5F;
		boolean armour = p.length > extras + EXTRA_OVER && p[extras + EXTRA_OVER] > 0.5F;
		boolean harness = p.length > extras + EXTRA_STEAM && p[extras + EXTRA_STEAM] > 0.5F;
		if (harness) {
			// boiler brass, and no lights
			paint = HARNESS_BRASS;
		}
		if (p.length > extras + EXTRA_NANO && p[extras + EXTRA_NANO] > 0.5F) {
			// the nanites' own arms: their gunmetal, lit in amethyst
			paint = com.jaymospowers.power.nanite.form.SuitColors.OWN_PLATES;
			lights = com.jaymospowers.power.nanite.form.SuitColors.OWN_LIGHTS;
		}
		float[][] mounts = MOUNT;
		// the tank rides on the spine, between the mounts
		tank.visible = slung;
		tank.z = 2.5F + (armour ? OVER_ARMOUR : 0.0F);
		// the panels, out over a chestplate as the mounts are
		panels.visible = panelled;
		panels.xScale = armour ? (4.0F + OVER_ARMOUR) / 4.0F : 1.0F;
		panels.zScale = armour ? (2.0F + OVER_ARMOUR) / 2.0F : 1.0F;
		panels.y = armour ? -OVER_ARMOUR * 0.5F : 0.0F;
		boolean nanoLegs = p.length >= extras + EXTRAS && p[extras + EXTRA_NANO] > 0.5F;
		for (int i = 0; i < ARM_COUNT; i++) {
			int o = i * VALUES;
			ModelPart arm = ARM[i];
			// (the nanites' legs grow where they were rooted this frame: see nanoMounts)
			float[] m = nanoLegs ? new float[] {p[extras + EXTRA_MOUNTS + i * 3], p[extras + EXTRA_MOUNTS + i * 3 + 1], p[extras + EXTRA_MOUNTS + i * 3 + 2]}
				: onSpine(mounts[i], slung, armour);
			arm.x = m[0];
			arm.y = m[1];
			arm.z = m[2];
			// a part points back out of the spine (+z), turned in its socket
			arm.xRot = p[o];
			arm.yRot = p[o + 1];
			arm.zRot = p[o + 2];
			float upperReach = p[o + 4], foreReach = p[o + 5];
			// short of full length the whole arm draws into its mount (folded, down to nothing); past it the rods slide out of each strut
			float size = Mth.clamp(upperReach, 0.0F, 1.0F);
			arm.visible = size > 0.02F;
			if (panelled && !nanoLegs) {
				// (Andy's nanite suit pick f5) out of a Reactor Implant's back unit the arm unfolds as the nanite legs pour out, but
				// as plates sliding out: the strut first, then the forearm out of it, the claw last
				float strut = Math.max(1.0E-3F, Mth.clamp(size / SLIDE_STRUT, 0.0F, 1.0F));
				float forearm = Math.max(1.0E-3F, Mth.clamp((size - SLIDE_FORE_FROM) / SLIDE_FORE, 0.0F, 1.0F));
				float claw = Mth.clamp((size - SLIDE_CLAW_FROM) / (1.0F - SLIDE_CLAW_FROM), 0.0F, 1.0F);
				arm.xScale = 1.0F;
				arm.yScale = 1.0F;
				arm.zScale = strut;
				FORE_PART[i].visible = forearm > 0.02F;
				FORE_PART[i].zScale = forearm / strut;
				CLAW[i].visible = claw > 0.02F;
				CLAW[i].zScale = Math.max(1.0E-3F, claw) / forearm;
			} else {
				arm.xScale = size;
				arm.yScale = size;
				arm.zScale = size;
				FORE_PART[i].visible = true;
				FORE_PART[i].zScale = 1.0F;
				CLAW[i].visible = true;
				CLAW[i].zScale = 1.0F;
			}
			float upper = Math.max(1.0F, upperReach), fore = Math.max(1.0F, foreReach);
			UPPER_RODS[i].zScale = upper;
			FORE_PART[i].z = UPPER + UPPER_ROD * (upper - 1.0F);
			FORE_PART[i].xRot = p[o + 3];
			FORE_RODS[i].zScale = fore;
			CLAW[i].z = FORE + FORE_ROD * (fore - 1.0F);
			float open = Mth.clamp(p[o + 6], 0.0F, 1.0F) * 0.6F;
			PRONG_A[i].xRot = -open;
			PRONG_B[i].xRot = open * 0.5F;
			PRONG_B[i].yRot = -open;
			PRONG_C[i].xRot = open * 0.5F;
			PRONG_C[i].yRot = open;
		}
		if (nanoLegs) {
			// (Andy 2026-12-11, round 2) the nanites' six legs are no rods at all: each a shapeless, swirling stream of the swarm's
			// loose cubes from the waist to where it stands, in your legs' own colours, the amethyst glinting between; a tip on
			// something piles up into a splash of cubes that grips it
			Minecraft minecraft = Minecraft.getInstance();
			float seconds = minecraft.level == null ? 0.0F
				: (float)(((minecraft.level.getGameTime() % 2000000L) + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false)) / 20.0);
			int who = drawingFor;
			for (int i = 0; i < ARM_COUNT; i++) {
				if (!ARM[i].visible) {
					continue;
				}
				poseStack.pushPose();
				root.translateAndRotate(poseStack);
				ARM[i].translateAndRotate(poseStack);
				org.joml.Vector3f hip = poseStack.last().pose().transformPosition(0.0F, 0.0F, 0.0F, new org.joml.Vector3f());
				FORE_PART[i].translateAndRotate(poseStack);
				org.joml.Vector3f knee = poseStack.last().pose().transformPosition(0.0F, 0.0F, 0.0F, new org.joml.Vector3f());
				CLAW[i].translateAndRotate(poseStack);
				poseStack.translate(0.0F, 0.0F, CLAW_TIP / 16.0F);
				org.joml.Vector3f tip = poseStack.last().pose().transformPosition(0.0F, 0.0F, 0.0F, new org.joml.Vector3f());
				float px = poseStack.last().pose().transformDirection(1.0F / 16.0F, 0.0F, 0.0F, new org.joml.Vector3f()).length();
				boolean planted = p[extras + EXTRA_PLANTED + i] > 0.5F;
				if (planted) {
					com.jaymospowers.client.power.nanite.look.NanoCubes.submitSplash(poseStack, collector, light,
						com.jaymospowers.client.power.nanite.look.LegPalette.at(who, 1.0F, i * 31, paint) & 0xFFFFFF, bright, seconds, 13 + i * 17);
				}
				poseStack.popPose();
				com.jaymospowers.client.power.nanite.look.NanoLegs.submit(collector, hip, knee, tip, px, light, paint, who, bright, seconds, i);
			}
			return;
		}
		collector.submitModelPart(root, poseStack, RenderTypes.entityCutout(paint < 0 ? TEXTURE : PAINT), light, OverlayTexture.NO_OVERLAY, null,
			RigSuit.tint(paint));
		// the lights, dimmed with the power left (B3)
		if (!harness) {
			collector.submitModelPart(root, poseStack, RenderTypes.eyes(lights < 0 ? GLOW : LIGHTS), light, OverlayTexture.NO_OVERLAY, null,
				RigSuit.lit(lights < 0 ? 0xFFFFFFFF : RigSuit.tint(lights), RigSuit.grey(bright)));
		}
		if (held != null && ARM[held.arm()].visible) {
			// the weapon or shield, gripped in its claw's prongs and pointing on down the arm
			int i = held.arm();
			poseStack.pushPose();
			root.translateAndRotate(poseStack);
			ARM[i].translateAndRotate(poseStack);
			FORE_PART[i].translateAndRotate(poseStack);
			CLAW[i].translateAndRotate(poseStack);
			poseStack.translate(0.0F, 0.0F, 2.5F / 16.0F);
			// the game's turn from a hand to the item in it (ItemInHandLayer), from a claw that points along z, not down y
			poseStack.rotateDegrees(Axis.XP, 90.0F);
			poseStack.rotateDegrees(Axis.YP, 180.0F);
			poseStack.scale(HELD_SCALE, HELD_SCALE, HELD_SCALE);
			held.item().submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0);
			poseStack.popPose();
		}
	}

	/**
	 * Your own arms in first person (Andy's pick: "First-person arms", high priority): the game doesn't draw your body from
	 * your eyes, so the arms are drawn here, in the world where your body would be, posed just as everyone else sees them.
	 * So they come over your shoulders into view, a jab's claw lands on what it hits, and a climb's claws sit on the wall.
	 * With First-person Model drawing your body, its layer already draws them.
	 */
	private static void firstPerson(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !minecraft.options.getCameraType().isFirstPerson() || player.isInvisible() || player.isSpectator()
			|| FirstPersonCompat.bodyShown()) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float[] p = pose(player, partial);
		if (p == null) {
			return;
		}
		int paint = -1, lights = -1;
		for (Rig.Piece piece : Rig.Piece.values()) {
			if (piece.item() == null) {
				continue;
			}
			ItemStack stack = player.getItemBySlot(piece.slot);
			if (!stack.is(piece.item())) {
				continue;
			}
			// as the suit takes them (RigSuit.extract): the Core's first, else any piece's
			Integer trim = stack.get(Rig.TRIM);
			if (trim != null && (paint < 0 || piece == Rig.Piece.CORE)) {
				paint = trim & 0xFFFFFF;
			}
			Integer lit = stack.get(Rig.LIGHTS);
			if (lit != null && (lights < 0 || piece == Rig.Piece.CORE)) {
				lights = lit & 0xFFFFFF;
			}
		}
		if (lights < 0) {
			lights = RigFinish.lights(player);
		}
		if (paint < 0) {
			DyedItemColor dye = player.getItemBySlot(Rig.Piece.CORE.slot).get(DataComponents.DYED_COLOR);
			paint = dye == null ? -1 : dye.rgb() & 0xFFFFFF;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		Vec3 at = neck(player, partial).subtract(camera);
		float scale = (float)(player.getScale() * MODEL_SCALE);
		BlockPos pos = BlockPos.containing(player.getEyePosition(partial));
		int light = LightCoordsUtil.pack(player.level().getBrightness(LightLayer.BLOCK, pos), player.level().getBrightness(LightLayer.SKY, pos));
		PoseStack poseStack = context.poseStack();
		poseStack.pushPose();
		// as the avatar renderer turns and flips a player's model, from the neck
		poseStack.translate(at.x, at.y, at.z);
		poseStack.rotate(Axis.YP.rotationDegrees(180.0F - Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot)));
		poseStack.scale(-scale, -scale, scale);
		// (no panels in first person: they'd sit round the camera)
		float[] noPanels = p.clone();
		if (noPanels.length > ARM_COUNT * VALUES + EXTRA_REACTOR) {
			noPanels[ARM_COUNT * VALUES + EXTRA_REACTOR] = 0.0F;
		}
		drawingFor = player.getId();
		draw(poseStack, context.submitNodeCollector(), light, noPanels, paint, lights, held(player));
		drawingFor = -1;
		poseStack.popPose();
	}

	// ---- R and G ------------------------------------------------------------------------------------------------------------

	/** R and G on the upper arms: whether each key is the arms' now, whether it was down last tick, and which arm holds a grab. */
	private static final boolean[] KEY_HELD = new boolean[2], KEY_WAS = new boolean[2];
	/** Right click with something in the arms: whether it's down (sent), and whether it has been up since the hold began. */
	private static boolean windDown, windArmed;

	/** Whether R and G are the arms' for {@code player}: the arms out, and no symbiote tendrils out to take them. */
	static boolean armKeys(Player player) {
		return WebTendrils.machine(player);
	}

	/** Whether {@code key} is held by the arms right now (so the Rig's own use of it, with no power, stays quiet). */
	public static boolean armKey(Player player, PowerKey key) {
		int i = key == PowerKey.ABILITY_1 ? 0 : key == PowerKey.ABILITY_2 ? 1 : -1;
		return i >= 0 && (KEY_HELD[i] || armKeys(player));
	}

	/**
	 * From the power keys' tick, before they're reported (as the symbiote host's tendril keys): with the arms out, R is the
	 * upper right arm and G the upper left, as the tendrils' keys (Andy: the arms' controls "should be the same as the
	 * tendrils"), but the hold is a toggle (Andy: "holding enemies should be a toggle, and the throw should again be a right
	 * click"): pressed on something grabbable, the arm grabs it, and pressed again it sets it down; Sneak at a block rips a
	 * chunk out. Right click throws ({@link #throwKey}).
	 * {@code physical} is whether the key is down, {@code powerHeld} whether the wearer's own power already holds it.
	 * Returns whether the arms hold it now (then the power is told it's up).
	 */
	public static boolean routeKey(LocalPlayer player, PowerKey key, boolean physical, boolean powerHeld) {
		if (key != PowerKey.ABILITY_1 && key != PowerKey.ABILITY_2) {
			return false;
		}
		int i = key == PowerKey.ABILITY_1 ? 0 : 1;
		boolean pressed = physical && !KEY_WAS[i];
		KEY_WAS[i] = physical;
		if (KEY_HELD[i]) {
			if (!physical) {
				KEY_HELD[i] = false;
			}
			return KEY_HELD[i];
		}
		if (pressed && !powerHeld && !player.isSpectator() && armKeys(player)) {
			KEY_HELD[i] = true;
			grabKey(player, i);
		}
		return KEY_HELD[i];
	}

	/** One upper arm's key pressed: the tendrils' grab, sent for that arm (WebNet's MAIN is R, OFF is G), or its hold set down. */
	private static void grabKey(LocalPlayer player, int hand) {
		if (!ClientPlayNetworking.canSend(WebTendrils.Grab.TYPE)) {
			return;
		}
		WebTendrils.Grips grips = player.getAttached(WebTendrils.GRIPS);
		WebTendrils.Latch tug = player.getAttached(WebTendrils.TUG);
		if (grips != null && grips.get(hand) >= 0 || tug != null && tug.has(hand)) {
			// pressed again: the claw sets down what it holds (or stops tearing)
			ClientPlayNetworking.send(new WebTendrils.Grab(hand, WebTendrils.GRAB_DROP));
			return;
		}
		if (RigOcto.heldId(player) >= 0) {
			// the arms already carry someone (the Rig menu's grab): that's their hold
			return;
		}
		Entity target = WebPowerClient.tendrilTarget(player);
		if (target != null) {
			ClientPlayNetworking.send(new WebTendrils.Grab(hand, target.getId()));
		} else if (player.isShiftKeyDown() && WebPowerClient.tendrilBlock(player)) {
			// sneaking at a wall or the ground: the claw rips a chunk of it loose
			ClientPlayNetworking.send(new WebTendrils.Grab(hand, WebTendrils.GRAB_BLOCK));
		}
	}

	/**
	 * Right click with anything in the arms (R and G's claws or the Rig menu's grab): pressed, they draw it back; let go,
	 * it's hurled (RigOcto.wind). A corpse in a claw keeps right click for taking it into your arms. A right click already
	 * down when the hold began has to be let go first.
	 */
	private static void throwKey(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		boolean holds = false;
		if (player != null && minecraft.gui.screen() == null && RigOcto.out(player)) {
			WebTendrils.Grips grips = player.getAttached(WebTendrils.GRIPS);
			boolean claws = armKeys(player) && grips != null && (grips.right() >= 0 || grips.left() >= 0);
			holds = (claws || RigOcto.heldId(player) >= 0) && !WebPowerClient.holdsCorpse(player, com.jaymospowers.power.web.WebNet.MAIN)
				&& !WebPowerClient.holdsCorpse(player, com.jaymospowers.power.web.WebNet.OFF);
		}
		if (!holds) {
			if (windDown && player != null) {
				ClientPlayNetworking.send(new RigOcto.Wind(false));
			}
			windDown = windArmed = false;
			return;
		}
		if (com.jaymospowers.client.finisher.TakedownsClient.ownsUse()) {
			// (Shift and a held right click: hammered out cold, not thrown; and letting go of it throws nobody)
			windArmed = false;
			return;
		}
		while (minecraft.options.keyUse.consumeClick()) {
			// the click is the throw's
		}
		boolean use = minecraft.options.keyUse.isDown();
		windArmed |= !use;
		if (windArmed && use != windDown) {
			ClientPlayNetworking.send(new RigOcto.Wind(use));
			windDown = use;
		}
	}

	// ---- the crawl and the walk ---------------------------------------------------------------------------------------------

	/** The climb, on the wearer's own client: on a wall, on a ceiling, ticks left of a slam's pin and of a leap's flight, the coil's ticks. */
	private static boolean wallClinging, ceilingClinging, sneakWas;
	private static int latchHold, leapGrace, coil;

	/**
	 * On the wearer's own client, with the arm walk on. On a wall or a ceiling, the free climb (Andy's pick from
	 * Adventurer's Harness, over the Wall Crawl's crawl along one face): the arms keep holds on whatever is in reach round
	 * you, and you go wherever you look and steer (Jump up, Sneak down, forward into a wall up it), so corners, pillars,
	 * overhangs and edges need nothing of their own; you stay on while a wall or a ceiling is near and they have holds,
	 * and never go further than they can hold you from. Jump under a ceiling (or a Sneak press under it) takes you up onto
	 * it, and another Sneak press there, with no wall to hand, drops you. A Sneak press at a wall slams all four into it.
	 * Over the top of a wall, a hop onto the ledge. Anywhere else the stride, and the coiled leap. Water doesn't stop them.
	 */
	private static void move(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.isPaused()) {
			return;
		}
		if (leapGrace > 0) {
			// just flung off the arms: they let you fly
			leapGrace--;
			letGo();
			return;
		}
		if (!player.isAlive() || player.isSpectator() || player.getAbilities().flying || player.isPassenger() || player.isFallFlying()
			|| player.isInLava() || !RigOcto.armWalk(player) || RigOctoCableClient.active()) {
			// (on a cable, the cable has you: RigOctoCableClient)
			letGo();
			sneakWas = false;
			return;
		}
		AABB box = player.getBoundingBox();
		boolean wall = !player.level().noCollision(player, box.inflate(0.12, -0.1, 0.12));
		boolean ceiling = !player.onGround() && !player.level().noCollision(player, box.move(0.0, 0.15, 0.0).deflate(0.05, 0.0, 0.05));
		Input input = player.input.keyPresses;
		Vec3 move = wish(player, input);
		boolean sneakPressed = input.shift() && !sneakWas;
		sneakWas = input.shift();
		if (ceilingClinging && sneakPressed && latchHold <= 0) {
			// Sneak again on the ceiling: they let go and you drop
			letGo();
			return;
		}
		if (sneakPressed && !ceilingClinging && !wallClinging) {
			// Sneak by a ceiling (looking up, or with no wall to hand): slammed up into it, just as into a wall
			double reach = (player.onGround() ? CEILING_LATCH_GROUND : CEILING_LATCH_REACH) * player.getScale();
			Vec3 overhead = ceilingOver(player, reach);
			if (overhead != null && (!wall || player.getXRot() < -CEILING_LATCH_LOOK)) {
				slamCeiling(player, overhead);
				return;
			}
		}
		if (latchHold > 0) {
			latchHold--;
		}
		if (ceilingClinging && !ceiling && latchHold > 0) {
			// slammed in, still flying up to it
			Vec3 v = player.getDeltaMovement();
			player.setDeltaMovement(v.x * 0.5, Math.max(v.y, LATCH_SLAM), v.z * 0.5);
			player.resetFallDistance();
			return;
		}
		if (wall && sneakPressed && !wallClinging && !ceilingClinging) {
			slamWall(player);
			return;
		}
		// the free climb: onto a wall or a ceiling, and about it in any way you look while the arms can reach holds
		boolean climbing = wallClinging || ceilingClinging;
		boolean onto = ceiling && input.jump() && !input.shift() || wall && (!player.onGround() || input.forward() && player.horizontalCollision);
		if ((onto || latchHold > 0 || climbing && !player.onGround() && near(player))
			&& (latchHold > 0 || RigOctoWalk.anchors(player, player.getBoundingBox().getCenter(), CLIMB_REACH * player.getScale()) >= CLIMB_HOLDS)) {
			if (ceiling && !wall && RigOcto.slipped(player) >= 2) {
				// only the lower pair holds: not enough to hang from a ceiling
				letGo();
				return;
			}
			ceilingClinging = ceiling && !wall;
			wallClinging = !ceilingClinging;
			coil = 0;
			climb(player, input, wall, ceiling);
			return;
		}
		ceilingClinging = false;
		boolean wasClinging = wallClinging;
		if (wallClinging && !player.onGround() && player.getDeltaMovement().y > 0.0) {
			// over the top: a hop onto the ledge
			Vec3 forward = player.getLookAngle().horizontal();
			forward = forward.lengthSqr() < 1.0E-4 ? Vec3.ZERO : forward.normalize();
			player.setDeltaMovement(forward.x * LEDGE_FORWARD, LEDGE_HOP, forward.z * LEDGE_FORWARD);
		}
		wallClinging = false;
		if (!wasClinging) {
			stride(player, input, move);
		}
	}

	private static void letGo() {
		wallClinging = false;
		ceilingClinging = false;
		latchHold = 0;
		coil = 0;
	}

	/** Whether there's a wall within {@link #CLIMB_NEAR} of your sides, or a ceiling that near over your head. */
	private static boolean near(LocalPlayer player) {
		AABB box = player.getBoundingBox();
		double near = CLIMB_NEAR * player.getScale();
		return !player.level().noCollision(player, box.inflate(near, -0.1, near)) || !player.level().noCollision(player, box.expandTowards(0.0, near, 0.0).deflate(0.05, 0.0, 0.05));
	}

	/**
	 * One tick of the free climb: you go where the keys and your look point (forward along the look, up and down with
	 * Jump and Sneak, a push forward into a wall goes up it), never further than the arms can keep holds, and held still
	 * against the wall or up into the ceiling when you let go of the keys (pinned still just after a slam). Out of
	 * charge, each arm gone slows you and slides you down.
	 */
	private static void climb(LocalPlayer player, Input input, boolean wall, boolean ceiling) {
		double scale = player.getScale();
		int slip = RigOcto.slipped(player);
		Vec3 wish = latchHold > 0 ? Vec3.ZERO : climbWish(player, input);
		double length = wish.length();
		Vec3 want = length < 1.0E-4 ? Vec3.ZERO : wish.scale((length > 1.0 ? 1.0 / length : 1.0) * CRAWL_SPEED * quicker(player) * scale * (1.0 - SLIP_SLOW * slip));
		Vec3 next = player.getDeltaMovement().lerp(want, CRAWL_GRIP);
		if (ceiling && !wall && want.y >= 0.0) {
			next = new Vec3(next.x, CEILING_PRESS, next.z);
		} else if (wall && length < 1.0E-4) {
			next = next.subtract(wallNormal(player).scale(WALL_PRESS));
		}
		// the arms won't let you go further than they can hold you from
		Vec3 middle = player.getBoundingBox().getCenter();
		if (next.lengthSqr() > 1.0E-6 && RigOctoWalk.anchors(player, middle.add(next.scale(3.0)), CLIMB_REACH * scale) < CLIMB_HOLDS) {
			next = Vec3.ZERO;
		}
		if (slip > 0) {
			next = next.add(0.0, -SLIP_SLIDE * slip, 0.0);
		}
		player.setDeltaMovement(next);
		player.resetFallDistance();
	}

	/** The way the keys point on the climb: forward along your look (flat while Jump or Sneak is held), strafing sideways, Jump up and Sneak down. */
	private static Vec3 climbWish(LocalPlayer player, Input input) {
		double forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		double strafe = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
		double vertical = (input.jump() ? 1 : 0) - (input.shift() ? 1 : 0);
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		Vec3 left = new Vec3(Mth.cos(yaw), 0.0, Mth.sin(yaw));
		Vec3 ahead = vertical != 0.0 ? new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw)) : player.getLookAngle();
		Vec3 wish = ahead.scale(forward).add(left.scale(strafe)).add(0.0, vertical, 0.0);
		if (player.horizontalCollision && forward > 0.0 && Math.abs(ahead.y) < 0.6) {
			// pushing into a wall: up it
			wish = wish.add(0.0, CLIMB_UP_PUSH, 0.0);
		}
		return wish;
	}

	/** Sneak at a wall: all four slam into it at once, throwing you against it, and you hang there. */
	private static void slamWall(LocalPlayer player) {
		Vec3 out = wallNormal(player);
		Vec3 center = player.getBoundingBox().getCenter();
		BlockHitResult hit = player.level().clip(new ClipContext(center, center.subtract(out.scale(1.5)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		Vec3 at = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : center.subtract(out.scale(0.4));
		wallClinging = true;
		ceilingClinging = false;
		latchHold = LATCH_HOLD_TICKS;
		coil = 0;
		player.setDeltaMovement(out.scale(-LATCH_SLAM).add(0.0, player.onGround() ? LATCH_LIFT : 0.0, 0.0));
		player.resetFallDistance();
		Vec3 side = out.cross(new Vec3(0.0, 1.0, 0.0));
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(0.45, 0.0, 0.0) : side.normalize().scale(0.45);
		slamFx(player, at, side, new Vec3(0.0, 0.45, 0.0), at.subtract(out.scale(0.05)));
	}

	/** Sneak under a ceiling: all four slam up into it at once, yanking you up against it, and you hang there. */
	private static void slamCeiling(LocalPlayer player, Vec3 at) {
		ceilingClinging = true;
		wallClinging = false;
		latchHold = LATCH_HOLD_TICKS;
		coil = 0;
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * 0.3, LATCH_SLAM + CEILING_SLAM_EXTRA, v.z * 0.3);
		player.resetFallDistance();
		Vec3 ahead = player.getLookAngle().horizontal();
		ahead = ahead.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : ahead.normalize();
		Vec3 side = ahead.cross(new Vec3(0.0, 1.0, 0.0)).normalize().scale(0.45);
		slamFx(player, at, side, ahead.scale(0.45), at.add(0.0, 0.05, 0.0));
	}

	/** A slam's four claws biting in round {@code at} (a pair each way along {@code side} and {@code up}): cracks and a clank. */
	private static void slamFx(LocalPlayer player, Vec3 at, Vec3 side, Vec3 up, Vec3 block) {
		for (int i = 0; i < 4; i++) {
			Vec3 claw = at.add(side.scale((i & 1) == 0 ? 1.0 : -1.0)).add(up.scale(i < 2 ? 1.0 : -1.0));
			WebCracks.crackAt(player.level(), claw, SLAM_CRACK);
		}
		player.level().playLocalSound(at.x, at.y, at.z, SoundEvents.ANVIL_PLACE, SoundSource.PLAYERS, 0.35F, 1.3F, false);
		player.level().playLocalSound(at.x, at.y, at.z, player.level().getBlockState(BlockPos.containing(block)).getSoundType().getHitSound(),
			SoundSource.PLAYERS, 1.0F, 0.6F, false);
	}

	/** The ceiling point straight over your head within {@code reach} (blocks above the top of your head), or null. */
	private static @Nullable Vec3 ceilingOver(LocalPlayer player, double reach) {
		AABB box = player.getBoundingBox();
		Vec3 top = new Vec3(box.getCenter().x, box.maxY - 0.05, box.getCenter().z);
		BlockHitResult hit = player.level().clip(new ClipContext(top, top.add(0.0, reach + 0.05, 0.0), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.DOWN ? hit.getLocation() : null;
	}

	/** Which way the wall you're on faces (out of it, toward you): the side your box is pressed against, the one you face winning. */
	private static Vec3 wallNormal(LocalPlayer player) {
		AABB box = player.getBoundingBox().deflate(0.0, 0.1, 0.0);
		Vec3 look = player.getLookAngle().horizontal();
		Vec3 best = Vec3.ZERO;
		double bestDot = -2.0;
		for (Direction dir : Direction.Plane.HORIZONTAL) {
			Vec3 d = dir.getUnitVec3();
			if (!player.level().noCollision(player, box.move(d.scale(0.15)))) {
				double dot = d.dot(look);
				if (dot > bestDot) {
					bestDot = dot;
					best = d.reverse();
				}
			}
		}
		if (best.lengthSqr() < 1.0E-4) {
			best = look.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, -1.0) : look.normalize().reverse();
		}
		return best;
	}

	/**
	 * Carried on the arm walk, held up off the ground between the arms (not on a wall or a ceiling), on any client: the
	 * body hangs limp between them (WebHangPose).
	 */
	public static boolean carried(Player player) {
		return !RigOcto.clinging(player) && !RigOcto.onCeiling(player) && RigOctoWalk.striding(player);
	}

	/**
	 * On the arm walk, off any wall: held up between the arms and walked along (the symbiote's stride; see
	 * {@link #STRIDE_HEIGHT}). Holding Jump with nothing to climb (or sprinting) coils them low; let go and they fling you
	 * down the look ({@link #STRIDE_COIL}).
	 */
	private static void stride(LocalPlayer player, Input input, Vec3 move) {
		if (input.shift() && player.onGround()) {
			// on your own feet
			coil = 0;
			return;
		}
		double scale = player.getScale();
		int anchors = RigOctoWalk.anchors(player, RigOctoWalk.STRIDE_REACH * scale);
		if (anchors < 2) {
			// nothing to grab: you fall
			coil = 0;
			return;
		}
		double ground = RigOctoWalk.groundBelow(player, RigOctoWalk.STRIDE_GROUND * scale);
		boolean coiling = input.jump() && ground >= 0.0 && (coil > 0 || anchors < STRIDE_RISE_ANCHORS || player.isSprinting());
		double vy;
		if (coiling) {
			// coiling: they sink you low on bent arms, ready to fling you (let go of Jump to leap)
			coil++;
			if (coil == 1) {
				player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS,
					0.5F, 0.8F, false);
			}
			vy = Mth.clamp((strideHeight(player) * STRIDE_COIL * scale - ground) * STRIDE_LIFT, -STRIDE_CLIMB, STRIDE_CLIMB);
		} else {
			if (coil >= COIL_MIN) {
				leap(player, coil);
				coil = 0;
				return;
			}
			coil = 0;
			if (input.jump()) {
				vy = anchors >= STRIDE_RISE_ANCHORS ? STRIDE_CLIMB : 0.0;
			} else if (input.shift()) {
				vy = -STRIDE_CLIMB;
			} else if (ground >= 0.0) {
				// held up on them, rising and dipping a touch with each stride
				double bob = move.lengthSqr() > 0.0 ? Mth.sin(player.tickCount * 0.45F) * 0.06 : 0.0;
				vy = Mth.clamp((strideHeight(player) * scale + bob - ground) * STRIDE_LIFT, -STRIDE_CLIMB, STRIDE_CLIMB);
			} else {
				// hanging between whatever they hold
				vy = 0.0;
			}
		}
		int slip = RigOcto.slipped(player);
		if (slip > 0) {
			// short of arms: they sag, and you sink
			vy -= SLIP_SLIDE * slip;
		}
		Vec3 want = move.scale((coiling ? STRIDE_SPEED * 0.5 : player.isSprinting() ? STRIDE_SPRINT : STRIDE_SPEED) * quicker(player) * (1.0 - SLIP_SLOW * slip));
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(Mth.lerp(STRIDE_GRIP, v.x, want.x), vy, Mth.lerp(STRIDE_GRIP, v.z, want.z));
		player.resetFallDistance();
	}

	/** Up on the nanites' six legs rather than a Core's arms (they walk higher and quicker). */
	private static boolean nanoLegs(Player player) {
		return !RigOcto.wears(player) && com.jaymospowers.power.nanite.form.NanoArms.out(player);
	}

	private static double strideHeight(Player player) {
		return nanoLegs(player) ? NANO_STRIDE_HEIGHT : STRIDE_HEIGHT;
	}

	private static double quicker(Player player) {
		return nanoLegs(player) ? NANO_QUICKER : 1.0;
	}

	/** The coil let go after {@code ticks}: the arms fling you down the look, harder the longer they coiled. */
	private static void leap(LocalPlayer player, int ticks) {
		float k = Mth.clamp((ticks - COIL_MIN) / (float)(COIL_FULL - COIL_MIN), 0.0F, 1.0F);
		Vec3 look = player.getLookAngle();
		Vec3 flat = look.horizontal();
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
		// looking up, more of the fling goes up and less along
		double lift = Math.max(0.0, look.y);
		double along = Mth.lerp(k, LEAP_MIN, LEAP_MAX) * (1.0 - 0.5 * lift);
		double up = Mth.lerp(k, LEAP_UP_MIN, LEAP_UP_MAX) * (1.0 + 0.5 * lift);
		player.setDeltaMovement(flat.x * along, up, flat.z * along);
		player.resetFallDistance();
		leapGrace = LEAP_GRACE_TICKS;
		letGo();
		player.level().playLocalSound(player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS,
			0.8F, 0.7F + 0.4F * k, false);
	}

	/** The way the movement keys point, flat. */
	private static Vec3 wish(LocalPlayer player, Input input) {
		double forward = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		double strafe = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
		if (forward == 0 && strafe == 0) {
			return Vec3.ZERO;
		}
		float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		double sin = Mth.sin(yaw);
		double cos = Mth.cos(yaw);
		return new Vec3(strafe * cos - forward * sin, 0.0, forward * cos + strafe * sin).normalize();
	}
}
