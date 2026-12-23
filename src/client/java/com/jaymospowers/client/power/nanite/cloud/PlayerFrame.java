package com.jaymospowers.client.power.nanite.cloud;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.jaymospowers.client.power.nanite.look.ClimbLook;
import com.jaymospowers.client.power.nanite.look.BodyGlow;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Everything about one player for the current drawing pass: where they stand, their layers,
 * what form the world says they're in, hits and deaths, and their cube cloud while any of that is showing.
 */
public final class PlayerFrame {
	/** A hit, as seen on your screen: how long the hurt flash has left, and which way it came from (if known). */
	public record Hit(int hurtTime, float dirX, float dirZ, boolean hasDir) {
	}

	/** A wall crash while gliding: impact speed (blocks per second) and the way they were flying. */
	public record Splat(float speed, float dirX, float dirZ, long receivedNanos) {
	}

	/**
	 * The decoy, as drawn: {@code thin}, a player whose decoy is out (see-through); {@code decoy}, this is a decoy, out
	 * for {@code seconds} (it fills in from half its cubes as it sets off).
	 */
	public record DecoyLook(boolean thin, boolean decoy, float seconds) {
		public static final DecoyLook NONE = new DecoyLook(false, false, 0.0F);
		public static final DecoyLook THIN = new DecoyLook(true, false, 0.0F);
	}

	/** A decoy's cubes flying back to its player from where it was ({@code x}, {@code y}, {@code z}: the world). */
	public record Back(float x, float y, float z, boolean torn, long receivedNanos) {
	}

	/** A superhero landing: how hard (0 to 1) and how far the shockwave reached (blocks). Soft: the cushion's small splash instead. */
	public record Slam(float power, float radius, long receivedNanos, boolean soft) {
	}

	/** An arrow slipping through: where it went in (the world) and which way it was going. */
	public record Part(double x, double y, double z, float dirX, float dirY, float dirZ, long receivedNanos) {
	}

	/** How long the normal body stays drawn while absorbed nanites flow in over it (seconds). */
	public static final float ABSORB_COVER = 1.3F;

	public final int entityId;
	public final List<Layer> layers = new ArrayList<>();
	public PoseStack.Pose rootPose = new PoseStack.Pose();
	public NanoState nano = NanoState.DEFAULT;
	public float bodyYaw;
	public float pitch;
	/** Clinging to a wall: which way it is and where its face is (or {@link ClimbLook.Pose#NONE}). */
	public ClimbLook.Pose climb = ClimbLook.Pose.NONE;
	public float moving;
	public float ageTicks;
	/** How far vanilla lowers a crouching player's model (forms undo this so they stay on the ground). */
	public float crouchDrop;
	public double worldX;
	public double worldY;
	public double worldZ;
	/** Height of the ground under the player, relative to their feet ({@link CubeCloud#NO_FLOOR} if far below). */
	public float floorY = CubeCloud.NO_FLOOR;
	/** How fast the body is turning (degrees per second, smoothed); right turns are positive. */
	public float turnRate;
	/** A hit that just happened and hasn't been shown yet. */
	public @Nullable Hit newHit;
	/** A wall-crash splat that arrived and hasn't been shown yet (set from the network). */
	public volatile @Nullable Splat pendingSplat;
	/** The splat to show this pass. */
	public @Nullable Splat newSplat;
	/** A superhero landing that arrived and hasn't been shown yet (set from the network). */
	public volatile @Nullable Slam pendingSlam;
	/** The landing to show this pass. */
	public @Nullable Slam newSlam;
	/** An arrow that slipped through and hasn't been shown yet (set from the network, or by your own game as it sees it). */
	public volatile @Nullable Part pendingPart;
	/** The arrow to part round this pass. */
	public @Nullable Part newPart;
	/** This player is drawn as nanite cubes at all. */
	public boolean cubes;
	/** Nanites were just absorbed: the cubes flow in from the hand (this pass starts that). */
	public boolean absorbStarting;
	/** Wild nanites in them: the strain's colour (their cubes and light take it instead of amethyst), or -1. */
	public int wild = -1;
	/** Where they went in (WildNanites' parts), while {@link #wild}. */
	private int wildEntry;
	/** While nanites flow in, the normal body is drawn too, until the cubes have covered it. */
	public boolean vanillaToo;
	public boolean dying;
	public float deathTime;
	/** True between the start and end of this player's turn in the drawing queue. */
	public boolean open;
	/** This pass draws the cube cloud instead of the normal cube body. Decided at the start of the pass. */
	public boolean cloudMode;
	/** Held items, capes, wings and heads would float in mid-air: hidden while in a form or falling apart. */
	public boolean hideExtras;
	/**
	 * In a form that isn't a body (or bursting apart): what the player wears goes into the cloud as cubes instead of
	 * vanishing (see {@link CloudCapture}); what they hold still vanishes. Never while blended in, where it would show.
	 */
	public boolean morphExtras;
	/** Invisible (a potion): no light at all, it would give them away. */
	public boolean invisible;
	/** The chameleon: blended in (crouched and still), the cubes showing what's behind them. */
	public boolean blending;
	/** Drawn in a screen (the inventory figure), not out in the world. */
	public boolean gui;
	/** How the resting body glows this pass (none in a form, while dying, or when invisible). */
	public BodyGlow glow = BodyGlow.NONE;
	/** Giant: how much of their size the cubes keep (they spread out instead of growing; 1 = normal). */
	public float spread = 1.0F;
	/** The player's size (giant 2.5, tiny 0.4): a form's shape is drawn this much bigger or smaller (see CubeCloud). */
	public float scale = 1.0F;
	/** See-through: this player's decoy is out (half their cubes are away). */
	public boolean thinned;
	/** This is a decoy: how long it's been out (seconds), or -1 for a player. */
	public float decoySeconds = -1.0F;
	/** A decoy's cubes coming back from where it was (from the world), and this pass's, once taken up. */
	@Nullable Back pendingBack;
	public @Nullable Back newBack;
	/** Suited up, the suit's colors (SuitColors, packed) and its look (Looks, packed): what the forms are made of then. */
	public boolean suited;
	public int suitColors;
	public int looks;
	/** The kinetic charge this pass (the cube cloud's light turns brighter and violet with it). */
	public com.jaymospowers.client.power.nanite.look.KineticLook.Charge kinetic = com.jaymospowers.client.power.nanite.look.KineticLook.Charge.NONE;
	/** A step up or off an edge that just happened and hasn't been poured yet (the body flows over it). */
	public com.jaymospowers.client.power.nanite.world.FlowEvents.@Nullable Step newStep;
	private int lastStepId;
	/** The gaps of the bars, fence or door this player is streaming through right now, or null. */
	public com.jaymospowers.client.power.nanite.world.@Nullable GapMap gaps;
	/**
	 * Drawn as their real skin, clothes and armor this pass: standing as themselves with nothing at work, any change over
	 * and the skin closed over it (see NanoLook.atRest). Otherwise drawn as cubes.
	 */
	public boolean realSkin;
	/**
	 * How open the gaps between the body's cubes are, as a share of how open they'd normally be: 1 while changing (and when
	 * nearly out of energy), closing to 0 as the skin fuses after a change, and 0 (a seamless body) while a nano tool,
	 * grapple, grab or charge is at work on an otherwise settled body.
	 */
	public float openScale = 1.0F;
	/** How full their energy is (0 to 1), and how bright that makes their light (see BodyGlow.energyLight). */
	public float energy = 1.0F;
	public float energyLight = 1.0F;
	/** When (their age, ticks) their last cube cloud finished, or NaN: the skin closes over the cubes from then. */
	private float cloudEndTicks = Float.NaN;
	public float lastUpdateTicks = Float.NaN;
	public long lastSeenNanos;
	public @Nullable CubeCloud cloud;
	/** What the layers looked like when the cloud was made (so a change of armor mid-form can be noticed). */
	private int[] cloudLayers = new int[0];
	private int lastHurtTime;
	private @Nullable Boolean lastCubes;
	private float absorbStartTicks = Float.NaN;
	private double lastWorldX = Double.NaN;
	private double lastWorldY;
	private double lastWorldZ;
	private float lastBodyYaw = Float.NaN;

	public PlayerFrame(final int entityId) {
		this.entityId = entityId;
	}

	void begin(final AvatarRenderState state, final PoseStack.Pose root, final NanoState nanoState) {
		this.layers.clear();
		this.rootPose = root;
		this.nano = nanoState;
		this.bodyYaw = state.bodyRot;
		this.pitch = state.xRot;
		this.climb = ClimbLook.of(state);
		this.moving = Math.min(1.0F, state.walkAnimationSpeed);
		this.ageTicks = state.ageInTicks;
		this.crouchDrop = state.isCrouching ? 2.0F / 16.0F * state.scale : 0.0F;
		this.spread = com.jaymospowers.client.power.nanite.NanoLook.spread(state.scale);
		this.scale = state.scale;
		this.worldX = state.x;
		this.worldY = state.y;
		this.worldZ = state.z;
		this.open = true;
		this.invisible = state.isInvisible;
		this.lastSeenNanos = System.nanoTime();

		// Nanites absorbed just now (seen happening, not a player who already had them when they came into view)?
		final Boolean cubesData = ((FabricRenderState) state).getData(CloudRegistry.CUBES);
		this.cubes = cubesData != null && cubesData;
		this.absorbStarting = false;
		final Integer strain = ((FabricRenderState) state).getData(CloudRegistry.WILD);
		this.wild = strain != null ? strain : -1;
		final Integer entry = ((FabricRenderState) state).getData(CloudRegistry.WILD_ENTRY);
		this.wildEntry = entry != null ? entry : com.jaymospowers.power.nanite.wild.WildNanites.BODY;
		// (a decoy only becomes cubes once its world has said what it is: that's no absorbing)
		final DecoyLook decoyNow = ((FabricRenderState) state).getData(CloudRegistry.DECOY);
		final boolean isDecoy = decoyNow != null && decoyNow.decoy();
		if (this.cubes && Boolean.FALSE.equals(this.lastCubes) && !isDecoy && FormClock.secondsSinceLookChange(this.entityId) < 1.0F) {
			this.absorbStarting = true;
			this.absorbStartTicks = state.ageInTicks;
			this.cloud = null;
		}
		this.lastCubes = this.cubes;
		this.vanillaToo = this.cubes && !Float.isNaN(this.absorbStartTicks)
			&& (state.ageInTicks - this.absorbStartTicks) / 20.0F < ABSORB_COVER;
		if (!this.cubes) {
			this.glow = BodyGlow.NONE;
			this.kinetic = com.jaymospowers.client.power.nanite.look.KineticLook.Charge.NONE;
			this.cloud = null;
			this.cloudMode = false;
			this.hideExtras = false;
			this.morphExtras = false;
			this.newHit = null;
			return;
		}

		// A wall-crash splat from the world (ignored if it's old news, e.g. it arrived while you looked away).
		final Splat splat = this.pendingSplat;
		if (splat != null) {
			this.pendingSplat = null;
			if (System.nanoTime() - splat.receivedNanos() < 500_000_000L) {
				this.newSplat = splat;
			}
		}
		// The same for a superhero landing.
		final Slam slam = this.pendingSlam;
		if (slam != null) {
			this.pendingSlam = null;
			if (System.nanoTime() - slam.receivedNanos() < 500_000_000L) {
				this.newSlam = slam;
			}
		}

		// And for an arrow slipping through.
		final Part part = this.pendingPart;
		if (part != null) {
			this.pendingPart = null;
			if (System.nanoTime() - part.receivedNanos() < 500_000_000L) {
				this.newPart = part;
			}
		}

		// The decoy: see-through while it's out; a decoy itself fills in as it sets off; its cubes coming back.
		final DecoyLook decoy = ((FabricRenderState) state).getData(CloudRegistry.DECOY);
		this.thinned = decoy != null && decoy.thin() && nanoState.form() == com.jaymospowers.power.nanite.form.NanoForm.HUMAN;
		this.decoySeconds = decoy != null && decoy.decoy() ? decoy.seconds() : -1.0F;
		final Back back = this.pendingBack;
		if (back != null) {
			this.pendingBack = null;
			if (System.nanoTime() - back.receivedNanos() < 500_000_000L) {
				this.newBack = back;
			}
		}

		// A new hit shows up as the hurt flash starting over.
		final Hit hit = ((FabricRenderState) state).getData(CloudRegistry.HIT);
		final int hurtTime = hit != null ? hit.hurtTime() : 0;
		if (hurtTime > this.lastHurtTime && hit != null) {
			this.newHit = hit;
		}
		this.lastHurtTime = hurtTime;
		this.deathTime = state.deathTime;
		this.dying = state.deathTime > 0.0F;

		this.blending = nanoState.blending() && com.jaymospowers.power.nanite.form.ChameleonRules.blendsIn(nanoState.form())
			&& nanoState.feature(com.jaymospowers.power.nanite.form.NanoFeatures.CHAMELEON);
		this.gui = root.pose().getScale(new org.joml.Vector3f()).y > 2.0F;
		// meeting the world (not in a menu's picture of you): a step to pour over, gaps to stream through
		final com.jaymospowers.client.power.nanite.world.FlowEvents.Step step = ((FabricRenderState) state).getData(CloudRegistry.STEP);
		if (step != null && step.id() != this.lastStepId && !this.gui) {
			this.lastStepId = step.id();
			this.newStep = nanoState.form() == com.jaymospowers.power.nanite.form.NanoForm.HUMAN && !this.dying ? step : null;
		}
		this.gaps = !this.gui && (nanoState.form() == com.jaymospowers.power.nanite.form.NanoForm.HUMAN || nanoState.form() == com.jaymospowers.power.nanite.form.NanoForm.SWARM)
			&& !this.dying ? ((FabricRenderState) state).getData(CloudRegistry.GAPS) : null;
		final Integer colorsNow = ((FabricRenderState) state).getData(CloudRegistry.SUIT_COLORS);
		final Integer looksNow = ((FabricRenderState) state).getData(CloudRegistry.LOOKS);
		this.suited = nanoState.suited();
		this.suitColors = colorsNow != null ? colorsNow : 0;
		this.looks = looksNow != null ? looksNow : 0;
		this.cloudMode = this.cloud != null || !nanoState.form().bodyShaped() || this.newHit != null || this.dying
			|| this.newSplat != null || this.newSlam != null || this.newPart != null || this.absorbStarting || this.blending || this.decoyLook()
			|| this.newStep != null || this.gaps != null;
		final boolean canGlow = !state.isInvisible && nanoState.form().bodyShaped() && !this.dying && !this.blending
			&& state.distanceToCameraSq < 96.0 * 96.0;
		this.kinetic = canGlow ? kineticOf(state) : com.jaymospowers.client.power.nanite.look.KineticLook.Charge.NONE;
		this.glow = canGlow
			? BodyGlow.resting(this.entityId, state.ageInTicks / 20.0F, FormClock.gameSecondsSinceLookChange(this.entityId, state.ageInTicks),
				state.boundingBoxHeight, root.pose().m31(), this.kinetic)
			: BodyGlow.NONE;
		if (nanoState.suited()) {
			// suited up, the light between the cubes is the suit's lights' color
			this.glow = this.glow.withTint(com.jaymospowers.power.nanite.form.SuitColors.lightPaint(this.suitColors, com.jaymospowers.power.nanite.form.Looks.style(this.looks)));
		}
		if (this.wild >= 0) {
			this.glow = this.glow.withTint(this.wild);
		}
		// no energy bar: the light is the gauge (dimmer as the pool runs down, stuttering when it's nearly out)
		final Float energyNow = ((FabricRenderState) state).getData(CloudRegistry.ENERGY);
		this.energy = energyNow != null ? energyNow : 1.0F;
		this.energyLight = BodyGlow.energyLight(this.energy, state.ageInTicks / 20.0F, this.entityId);
		this.glow = this.glow.withEnergy(this.energyLight);
		if (canGlow) {
			this.glow = this.glow.molten(com.jaymospowers.client.power.nanite.look.LavaShellLook.heat(this.entityId));
		}
		if (com.jaymospowers.client.power.nanite.look.NaniteTail.takeFuse(this.entityId)) {
			// two legs back out of the tail or the six legs: the body settles as cubes into seamless skin, as after any change
			this.cloudEndTicks = state.ageInTicks;
		}
		this.settleSkin(state, nanoState);
		// (blended in: what you hold, a cape or wings would give you away)
		this.hideExtras = !nanoState.form().bodyShaped() || this.dying || this.blending && !this.gui;
		this.morphExtras = this.cloudMode && !this.vanillaToo && (!nanoState.form().bodyShaped() || this.dying) && !(this.blending && !this.gui);
		if (this.cloudMode) {
			this.floorY = floorBelow(this.worldX, this.worldY, this.worldZ);
		}
	}

	/**
	 * Real skin or cubes, and how open the cubes are (see {@link #realSkin}, {@link #openScale}). After a change (a cloud
	 * finishing, or the boot-up sweep after absorbing) the skin takes {@link com.jaymospowers.client.power.nanite.NanoLook#FUSE}
	 * to close over the cubes, a band of light running up the body as it does.
	 */
	private void settleSkin(final AvatarRenderState state, final NanoState nanoState) {
		this.realSkin = false;
		this.openScale = 1.0F;
		if (!this.cubes || this.cloudMode) {
			return;
		}
		final boolean slipping = BodyGlow.slipping(this.energy, state.ageInTicks, this.entityId);
		final boolean changingSkin = ((FabricRenderState) state).getData(CloudRegistry.MIMIC) != null;
		if (slipping || changingSkin || nanoState.suited() || com.jaymospowers.client.power.nanite.look.LavaShellLook.up(this.entityId)) {
			return; // the cubes show as they always have
		}
		final float sinceCloud = Float.isNaN(this.cloudEndTicks) || state.ageInTicks < this.cloudEndTicks ? Float.MAX_VALUE
			: (state.ageInTicks - this.cloudEndTicks) / 20.0F;
		// (just absorbed: the boot-up sweep runs first, see BodyGlow)
		final float sinceBoot = FormClock.gameSecondsSinceLookChange(this.entityId, state.ageInTicks) - BOOT_DONE;
		final float settled = Math.min(sinceCloud, sinceBoot);
		if (settled < 0.0F) {
			return;
		}
		final boolean atRest = Boolean.TRUE.equals(((FabricRenderState) state).getData(CloudRegistry.AT_REST)) && !this.dying && !this.thinned;
		final float fuse = com.jaymospowers.client.power.nanite.NanoLook.FUSE;
		if (settled < fuse) {
			final float done = settled / fuse;
			this.openScale = 1.0F - done * done * (3.0F - 2.0F * done);
			this.glow = this.glow.fusing(done, state.boundingBoxHeight);
			return;
		}
		this.openScale = 0.0F;
		this.realSkin = atRest;
	}

	/** When the boot-up sweep after absorbing is over (seconds after absorbing; see BodyGlow). */
	private static final float BOOT_DONE = 2.75F;

	/** How finely to cut this player's body into cubes and how open the gaps are, with the skin's closing taken in. */
	public com.jaymospowers.client.power.nanite.voxel.VoxelLevels.Detail detail(final net.minecraft.resources.@Nullable Identifier texture, final double distanceSq) {
		final com.jaymospowers.client.power.nanite.voxel.VoxelLevels.Detail detail = com.jaymospowers.client.power.nanite.voxel.VoxelLevels.detail(texture, distanceSq);
		return this.openScale >= 0.999F ? detail
			: new com.jaymospowers.client.power.nanite.voxel.VoxelLevels.Detail(detail.texture(), detail.level(), detail.open() * this.openScale);
	}

	private static com.jaymospowers.client.power.nanite.look.KineticLook.Charge kineticOf(final AvatarRenderState state) {
		final com.jaymospowers.client.power.nanite.look.KineticLook.Charge charge = ((FabricRenderState) state).getData(CloudRegistry.KINETIC);
		return charge != null ? charge : com.jaymospowers.client.power.nanite.look.KineticLook.Charge.NONE;
	}

	public void addLayer(final Layer layer) {
		this.layers.add(layer);
	}

	private int[] layerSignature() {
		final int[] signature = new int[this.layers.size()];
		for (int i = 0; i < signature.length; i++) {
			final Layer layer = this.layers.get(i);
			signature[i] = layer.isTrim() ? 0 : System.identityHashCode(layer.drawType);
		}
		return signature;
	}

	/**
	 * Moves the cloud on by however long it's been since last time, starting one if a form, hit or
	 * death just began. Returns the cloud to draw this pass. A cloud that just finished is still drawn
	 * this one last time, so the switch back to the normal body never leaves a frame with no body at all.
	 */
	/** Drawn this pass without a cloud: remember when, so time spent out of view can be told apart from time on screen. */
	public void seen() {
		this.lastUpdateTicks = this.ageTicks;
	}

	public @Nullable CubeCloud update() {
		// Time runs on the player's own game clock (ticks + the fraction of a tick), so changes
		// freeze when the game is paused and look the same at any frame rate.
		final float gap = Float.isNaN(this.lastUpdateTicks) ? 0.0F : Math.max(0.0F, (this.ageTicks - this.lastUpdateTicks) / 20.0F);
		final float dt = Math.min(gap, 0.1F);
		this.lastUpdateTicks = this.ageTicks;

		// How far the player moved since last time (ignored if it's a teleport).
		float moveX = 0.0F;
		float moveY = 0.0F;
		float moveZ = 0.0F;
		if (!Double.isNaN(this.lastWorldX)) {
			moveX = (float) (this.worldX - this.lastWorldX);
			moveY = (float) (this.worldY - this.lastWorldY);
			moveZ = (float) (this.worldZ - this.lastWorldZ);
			if (moveX * moveX + moveY * moveY + moveZ * moveZ > 16.0F) {
				moveX = 0.0F;
				moveY = 0.0F;
				moveZ = 0.0F;
			}
		}
		this.lastWorldX = this.worldX;
		this.lastWorldY = this.worldY;
		this.lastWorldZ = this.worldZ;

		if (dt > 0.0F && !Float.isNaN(this.lastBodyYaw)) {
			final float rate = Mth.wrapDegrees(this.bodyYaw - this.lastBodyYaw) / dt;
			this.turnRate += (rate - this.turnRate) * Math.min(1.0F, dt * 6.0F);
		}
		this.lastBodyYaw = this.bodyYaw;

		final int[] layersNow = this.layerSignature();
		if (this.cloud != null && !Arrays.equals(layersNow, this.cloudLayers)) {
			// Armor went on or came off mid-form: rebuild the cubes from how the player looks now.
			this.cloud = null;
		}
		if (this.cloud == null) {
			if (this.nano.form().bodyShaped() && this.newHit == null && !this.dying && this.newSplat == null && this.newSlam == null && this.newPart == null && !this.absorbStarting
				&& !this.blending && !this.decoyLook() && this.newStep == null && this.gaps == null) {
				return null;
			}
			this.cloud = CubeCloud.capture(this);
			if (this.cloud == null) {
				this.newHit = null;
				this.newSplat = null;
				this.newSlam = null;
				this.newPart = null;
				return null;
			}
			this.cloudLayers = layersNow;
			// a new cloud has nothing to carry along yet (the last move on record may be from a cloud long gone)
			moveX = 0.0F;
			moveY = 0.0F;
			moveZ = 0.0F;
		} else {
			// back from the swarm with a limb it mended: the same cubes come back together and build the limb out
			final CubeCloud whole = CubeCloud.backTogether(this, this.cloud);
			if (whole != null) {
				this.cloud = whole;
			}
		}
		final CubeCloud current = this.cloud;
		current.energyLight = this.energyLight;
		current.update(this, dt, moveX, moveY, moveZ);
		this.newStep = null;
		this.newHit = null;
		this.newSplat = null;
		this.newSlam = null;
		this.newPart = null;
		this.newBack = null;
		this.absorbStarting = false;
		// Not drawn for a while (out of view, or your own body while in first person): catch up, so a
		// change that happened meanwhile doesn't start playing only now (up to 3 seconds' worth).
		float behind = Math.min(gap, 3.0F) - dt;
		while (behind > 0.0F && !current.finished()) {
			final float step = Math.min(0.1F, behind);
			current.update(this, step, 0.0F, 0.0F, 0.0F);
			behind -= step;
		}
		if (current.finished()) {
			this.cloud = null;
			this.cloudEndTicks = this.ageTicks;
		}
		return current;
	}

	/** Anything of the decoy to show: see-through, a decoy filling in as it sets off, or cubes coming back. */
	public boolean decoyLook() {
		return this.thinned || this.newBack != null || this.decoySeconds >= 0.0F && this.decoySeconds < CubeCloud.DECOY_FILL;
	}

	/** Roughly where the right hand is (local space), for nanites flowing in from it. */
	public float[] rightHand() {
		final float yaw = this.bodyYaw * Mth.DEG_TO_RAD;
		final float rightX = -Mth.cos(yaw);
		final float rightZ = -Mth.sin(yaw);
		final float forwardX = -Mth.sin(yaw);
		final float forwardZ = Mth.cos(yaw);
		// a little in front of the hand, where the nanites are held when used
		return new float[] {rightX * 0.37F + forwardX * 0.45F, 0.95F - this.crouchDrop, rightZ * 0.37F + forwardZ * 0.45F};
	}

	/** Where absorbed nanites stream in from: the hand that held them, or where a wild swarm went in. */
	public float[] absorbFrom() {
		if (this.wild < 0) {
			return this.rightHand();
		}
		final float side; // (to their right)
		final float up;
		switch (this.wildEntry) {
			case com.jaymospowers.power.nanite.wild.WildNanites.HEAD -> {
				side = 0.0F;
				up = 1.7F;
			}
			case com.jaymospowers.power.nanite.wild.WildNanites.RIGHT_ARM -> {
				side = 0.4F;
				up = 1.1F;
			}
			case com.jaymospowers.power.nanite.wild.WildNanites.LEFT_ARM -> {
				side = -0.4F;
				up = 1.1F;
			}
			case com.jaymospowers.power.nanite.wild.WildNanites.RIGHT_LEG -> {
				side = 0.15F;
				up = 0.4F;
			}
			case com.jaymospowers.power.nanite.wild.WildNanites.LEFT_LEG -> {
				side = -0.15F;
				up = 0.4F;
			}
			default -> {
				side = 0.0F;
				up = 1.15F;
			}
		}
		final float yaw = this.bodyYaw * Mth.DEG_TO_RAD;
		final float forward = 0.35F;
		return new float[] {-Mth.cos(yaw) * side - Mth.sin(yaw) * forward, up - this.crouchDrop, -Mth.sin(yaw) * side + Mth.cos(yaw) * forward};
	}

	/** The top of the first solid thing under the player's feet (within a few blocks), relative to the feet. */
	private static float floorBelow(final double x, final double y, final double z) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			return CubeCloud.NO_FLOOR;
		}
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		final int startY = Mth.floor(y + 0.01);
		for (int by = startY; by >= startY - 6; by--) {
			pos.set(Mth.floor(x), by, Mth.floor(z));
			final VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
			if (!shape.isEmpty()) {
				final double top = by + shape.max(Direction.Axis.Y);
				if (top <= y + 0.01) {
					return (float) (top - y);
				}
			}
		}
		return CubeCloud.NO_FLOOR;
	}
}
