package com.jaymospowers.client.power.nanite.cloud;

import com.jaymospowers.client.power.nanite.look.ClimbLook;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import com.jaymospowers.power.nanite.form.NanoState;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.jspecify.annotations.Nullable;

/** Keeps one {@link PlayerFrame} per player being drawn. */
public final class CloudRegistry {
	private CloudRegistry() {
	}

	/** What's inside this player, to show on their body (InsideOnBody); null for nothing. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.InsideOnBody.Drawn> INSIDE =
		RenderStateDataKey.create(() -> "jaymosnanites inside");
	/** The player's form, copied onto the render state when the game gathers what to draw. */
	public static final RenderStateDataKey<NanoState> NANO = RenderStateDataKey.create(() -> "jaymosnanites form");
	/** The hurt flash and which way the last hit came from. */
	public static final RenderStateDataKey<PlayerFrame.Hit> HIT = RenderStateDataKey.create(() -> "jaymosnanites hit");
	/** Whether this player is made of nanites (absorbed them, or the world doesn't have the mod at all). */
	public static final RenderStateDataKey<Boolean> CUBES = RenderStateDataKey.create(() -> "jaymosnanites cubes");
	/** A nanite mob (its entity id; see NaniteMobLayer). */
	public static final RenderStateDataKey<Integer> NANITE_MOB = RenderStateDataKey.create(() -> "jaymosnanites nanite mob");
	/** Wild nanites in it: their strain's colour (see wild.WildStrain), which its glints pulse up to from black. */
	public static final RenderStateDataKey<Integer> WILD = RenderStateDataKey.create(() -> "jaymosnanites wild");
	/** Where wild nanites went into this player (WildNanites' parts): their cubes stream out from there. */
	public static final RenderStateDataKey<Integer> WILD_ENTRY = RenderStateDataKey.create(() -> "jaymosnanites wild entry");
	/** A nanite sheep's wool, the color of the ground under it (see SheepWool); none for the game's own. */
	public static final RenderStateDataKey<Integer> WOOL = RenderStateDataKey.create(() -> "jaymosnanites nanite wool");
	/** What a nanite slime has swallowed, ready to draw (see SwallowedLook). */
	public static final RenderStateDataKey<java.util.List<net.minecraft.client.renderer.item.ItemStackRenderState>> SWALLOWED =
		RenderStateDataKey.create(() -> "jaymosnanites swallowed");
	/** Clinging to a wall: which wall, and how far along the climb (for the pose and the strands). */
	/** A barrage under way: its clock (ticks), so both arms pound away (BarrageLook). */
	public static final RenderStateDataKey<Float> BARRAGE = RenderStateDataKey.create(() -> "jaymosnanites barrage");
	public static final RenderStateDataKey<ClimbLook.Pose> CLIMB = RenderStateDataKey.create(() -> "jaymosnanites climb");
	/** The legs form: 0 your own legs, 1 nanite legs, 2 up on the six legs (see NaniteLegs). */
	public static final RenderStateDataKey<Integer> LEGS = RenderStateDataKey.create(() -> "jaymosnanites legs");
	/** The nano-tool hand: what shape the empty main hand is in (see ToolLook). */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.ToolLook.Pose> TOOL = RenderStateDataKey.create(() -> "jaymosnanites tool");
	/** Suited up (and how far along the change is). */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.SuitLook.Pose> SUIT = RenderStateDataKey.create(() -> "jaymosnanites suit");
	/** Suited up: which armor slots get a nanite piece (bits from SuitRules.bit). */
	public static final RenderStateDataKey<Integer> NANITE_ARMOR = RenderStateDataKey.create(() -> "jaymosnanites nanite armor");
	/** Suited up: which nanite pieces carry suit enchantments (bits from SuitRules.bit), so they shimmer. */
	public static final RenderStateDataKey<Integer> SUIT_GLINT = RenderStateDataKey.create(() -> "jaymosnanites suit glint");
	/** How the suit looks beside its colors (Looks, packed). */
	public static final RenderStateDataKey<Integer> LOOKS = RenderStateDataKey.create(() -> "jaymosnanites suit looks");
	/** The suit's cape and its floating companion, if they're out (see NaniteCape, NaniteCompanion). */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.NaniteCape.Drawn> CAPE = RenderStateDataKey.create(() -> "jaymosnanites cape");
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.NaniteCompanion.Drawn> COMPANION =
		RenderStateDataKey.create(() -> "jaymosnanites companion");
	/** The suit's colors (SuitColors, packed: plates and lights). */
	public static final RenderStateDataKey<Integer> SUIT_COLORS = RenderStateDataKey.create(() -> "jaymosnanites suit colors");
	/** Just soaked an enchanted book in: how bright the suit's violet flash is (0 to 1). */
	public static final RenderStateDataKey<Float> SUIT_FLASH = RenderStateDataKey.create(() -> "jaymosnanites suit flash");
	/** Atmospheric reentry heat on the suit's plates (0 to 1). */
	public static final RenderStateDataKey<Float> SUIT_HEAT = RenderStateDataKey.create(() -> "jaymosnanites suit heat");
	/** A change of skin running down (or up) the body, after copying someone's skin or going back to your own. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.MimicLook.Sweep> MIMIC = RenderStateDataKey.create(() -> "jaymosnanites mimic");
	/** Flying on thrusters: how hard the jets burn and how far the body leans into the flight. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.ThrustLook.Pose> THRUST = RenderStateDataKey.create(() -> "jaymosnanites thrust");
	/** The grapple arm: how far out it is and what it's reaching for. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.GrappleLook.Pose> GRAPPLE = RenderStateDataKey.create(() -> "jaymosnanites grapple");
	/** Hanging from the grapple arm's strand: how the whole body leans along it (see GrappleLook.lean). */
	public static final RenderStateDataKey<org.joml.Vector3f> LEAN = RenderStateDataKey.create(() -> "jaymosnanites lean");
	/** The nano tool's other hand: the arm darting out for what a dug block dropped, and the drop it's carrying back. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.GrabLook.Pose> GRAB = RenderStateDataKey.create(() -> "jaymosnanites grab");
	/** A mob copy: the copied mob, gathered to be drawn in the player's place once the change has finished. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.MobLook.Drawn> MOB = RenderStateDataKey.create(() -> "jaymosnanites mob");
	/** A superhero landing: how far into the pose (down on one knee) the body is. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.LandingLook.Pose> LANDING = RenderStateDataKey.create(() -> "jaymosnanites landing");
	/** The bars, fences and doors right around a player who can stream through them (world boxes), or null. */
	public static final RenderStateDataKey<double[]> SLIP = RenderStateDataKey.create(() -> "jaymosnanites slip");
	/** A step up or off an edge, fresh from the last couple of ticks (the body pours over it), or null. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.world.FlowEvents.Step> STEP = RenderStateDataKey.create(() -> "jaymosnanites step");
	/** The gaps of the bars, fence or door this player is streaming through right now, or null. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.world.GapMap> GAPS = RenderStateDataKey.create(() -> "jaymosnanites gaps");
	/** Your own body pouring up a step: how far below the player it's drawn (blocks, 0 or less). */
	public static final RenderStateDataKey<Float> FLOW = RenderStateDataKey.create(() -> "jaymosnanites flow");
	/** Kinetic charge: how full it is and how bright the flash of a blast still is. */
	public static final RenderStateDataKey<com.jaymospowers.client.power.nanite.look.KineticLook.Charge> KINETIC = RenderStateDataKey.create(() -> "jaymosnanites kinetic");

	/** The decoy: on a player, see-through while their decoy is out; on a decoy, how long it's been out. */
	public static final RenderStateDataKey<PlayerFrame.DecoyLook> DECOY = RenderStateDataKey.create(() -> "jaymosnanites decoy");

	/** How full their nanite energy is (0 to 1): the gauge is how bright their light is (see BodyGlow.energyLight). */
	public static final RenderStateDataKey<Float> ENERGY = RenderStateDataKey.create(() -> "jaymosnanites energy");

	/**
	 * Standing as themselves with nothing of the nanites at work (no tool, grapple, grab, charge, suit, thrusters, decoy or
	 * skin change): once any change is over and the skin has closed, they're drawn as their real skin and clothes, not cubes.
	 */
	public static final RenderStateDataKey<Boolean> AT_REST = RenderStateDataKey.create(() -> "jaymosnanites at rest");

	private static final Map<Integer, PlayerFrame> FRAMES = new HashMap<>();
	private static long lastCleanup;

	/** Called as the game starts queueing a player (before its body or armor). */
	public static PlayerFrame begin(final AvatarRenderState state, final PoseStack.Pose rootPose) {
		final long now = System.nanoTime();
		if (now - lastCleanup > 5_000_000_000L) {
			lastCleanup = now;
			final Iterator<PlayerFrame> it = FRAMES.values().iterator();
			while (it.hasNext()) {
				if (now - it.next().lastSeenNanos > 10_000_000_000L) {
					it.remove();
				}
			}
		}
		final NanoState nano = nanoStateOf(state);
		FormClock.observe(state.id, nano.form());
		final PlayerFrame frame = FRAMES.computeIfAbsent(state.id, PlayerFrame::new);
		frame.begin(state, rootPose, nano);
		return frame;
	}

	/** The frame for this player, only while the game is in the middle of queueing them. */
	public static @Nullable PlayerFrame open(final int entityId) {
		final PlayerFrame frame = FRAMES.get(entityId);
		return frame != null && frame.open ? frame : null;
	}

	/** A wall-crash splat arrived from the world; it plays the next time that player is drawn. */
	public static void splat(final int entityId, final float speed, final float dirX, final float dirZ) {
		FRAMES.computeIfAbsent(entityId, PlayerFrame::new).pendingSplat = new PlayerFrame.Splat(speed, dirX, dirZ, System.nanoTime());
	}

	/** The arrows lately shown slipping through someone (player and arrow), so each shows once, whichever side says so first. */
	private static final java.util.Set<Long> PARTED = java.util.Collections.newSetFromMap(new java.util.LinkedHashMap<>(64, 0.75F, false) {
		@Override
		protected boolean removeEldestEntry(final java.util.Map.Entry<Long, Boolean> eldest) {
			return this.size() > 64;
		}
	});

	/** An arrow slipped through this player's body: the cubes part round it the next time they're drawn. */
	public static void part(final int entityId, final int arrowId, final double x, final double y, final double z, final float dirX, final float dirY,
		final float dirZ) {
		if (!PARTED.add(((long) entityId << 32) | (arrowId & 0xFFFFFFFFL))) {
			return; // (already showing)
		}
		FRAMES.computeIfAbsent(entityId, PlayerFrame::new).pendingPart = new PlayerFrame.Part(x, y, z, dirX, dirY, dirZ, System.nanoTime());
	}

	/** A superhero landing arrived from the world: it plays the next time that player is drawn (and the pose starts now). */
	public static void slam(final int entityId, final float power, final float radius) {
		if (!player(entityId)) {
			// one of the nanite folk who aren't players (NanoNpcs): only the pose, on their own body
			com.jaymospowers.client.power.nanite.look.LandingLook.start(entityId, power);
			return;
		}
		FRAMES.computeIfAbsent(entityId, PlayerFrame::new).pendingSlam = new PlayerFrame.Slam(power, radius, System.nanoTime(), false);
		com.jaymospowers.client.power.nanite.look.LandingLook.start(entityId, power);
		groundDust(entityId, 0.6F + 0.4F * power, radius);
	}

	/** A soft landing (the cushion): the knees give, and a few cubes splash out at the feet the next time that player is drawn. */
	public static void softLanding(final int entityId, final float power) {
		if (!player(entityId)) {
			com.jaymospowers.client.power.nanite.look.LandingLook.startSoft(entityId, power);
			return;
		}
		final PlayerFrame frame = FRAMES.computeIfAbsent(entityId, PlayerFrame::new);
		final PlayerFrame.Slam now = frame.pendingSlam;
		if (now == null || now.soft()) {
			frame.pendingSlam = new PlayerFrame.Slam(power, 0.9F + 0.5F * power, System.nanoTime(), true);
		}
		com.jaymospowers.client.power.nanite.look.LandingLook.startSoft(entityId, power);
		groundDust(entityId, 0.25F * power, 0.0F);
	}

	/** A few grains of the real ground thrown up round a landing (the cube look only). */
	/** Whether this id is a player's in the world as it is drawn. */
	private static boolean player(final int entityId) {
		final net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		return level == null || level.getEntity(entityId) instanceof net.minecraft.world.entity.player.Player;
	}

	private static void groundDust(final int entityId, final float power, final float reach) {
		final net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		final net.minecraft.world.entity.Entity body = level != null ? level.getEntity(entityId) : null;
		if (body instanceof net.minecraft.world.entity.player.Player player && com.jaymospowers.client.power.nanite.NanoSettings.enabled
			&& com.jaymospowers.client.power.nanite.NanoLook.drawsCubes(player)) {
			com.jaymospowers.client.power.nanite.look.Dust.landing(body, power, reach);
		}
	}

	/** A decoy went back to this player: its cubes fly back from where it was (world position) the next time they're drawn. */
	public static void decoyBack(final int ownerId, final float x, final float y, final float z, final boolean torn) {
		FRAMES.computeIfAbsent(ownerId, PlayerFrame::new).pendingBack = new PlayerFrame.Back(x, y, z, torn, System.nanoTime());
	}

	/** For the tests: what this player's frame and cloud are doing right now. */
	public static String describe(final int entityId) {
		final PlayerFrame frame = FRAMES.get(entityId);
		if (frame == null) {
			return "no frame";
		}
		final CubeCloud cloud = frame.cloud;
		return String.format("cubes=%s cloudMode=%s floorY=%.2f crouchDrop=%.3f rootY=%.3f cloud=%s", frame.cubes, frame.cloudMode, frame.floorY, frame.crouchDrop,
			frame.rootPose.pose().m31(), cloud == null ? "none" : cloud.describe());
	}

	public static NanoState nanoStateOf(final AvatarRenderState state) {
		final NanoState nano = ((FabricRenderState) state).getData(NANO);
		return nano != null ? nano : NanoState.DEFAULT;
	}

	public static void clear() {
		FRAMES.clear();
	}
}
