package com.jaymospowers.client;

import com.jaymospowers.client.power.arsenal.ArsenalArmPose;
import com.jaymospowers.client.power.chrono.ChronoFlowPose;
import com.jaymospowers.client.power.chrono.ChronoReelPose;
import com.jaymospowers.client.power.darktide.DarktidePose;
import com.jaymospowers.client.power.gravity.GravityBoardPose;
import com.jaymospowers.client.power.gravity.GravityKneelPose;
import com.jaymospowers.client.power.gravity.GravityWalkPose;
import com.jaymospowers.client.power.web.WebArms;
import com.jaymospowers.client.power.web.WebBodyPose;
import com.jaymospowers.client.power.web.WebParkourPose;
import com.jaymospowers.client.power.web.WebRagdoll;
import com.jaymospowers.client.power.web.WebSymbioteClient;
import com.jaymospowers.client.power.web.WebWallRunPose;
import com.jaymospowers.client.power.wind.WindHoverSway;
import com.jaymospowers.client.power.wind.WindPose;
import com.jaymospowers.client.power.xenoform.XenoformFlightPose;
import com.jaymospowers.client.power.xenoform.XenoformSlap;
import com.jaymospowers.client.power.zfighter.ZFighterChargePose;
import com.jaymospowers.client.power.zfighter.ZFighterFlightPose;
import com.jaymospowers.client.power.zfighter.ZFighterGuardPose;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

/**
 * Whether one of our own body poses (a power's flight, crawl or roll, carry, attack...) is on a player right now. Mods
 * that animate the whole player model step aside for it (see EmfCompat): their limb offsets would otherwise stay under
 * our rotations and pull the arms and legs off the body.
 */
public final class PoseTakeover {
	/** The living entity being drawn right now (LivingEntityRenderer.submit), for checks that only get the entity. */
	private static @Nullable LivingEntityRenderState drawing;
	/** The ids of the entities that had one of our poses on when last drawn (see {@link #posedEntity}). */
	private static final IntOpenHashSet POSED = new IntOpenHashSet();
	/** Whether the mob being drawn has a model a resource pack rebuilt (see {@link EmfCompat#foreignRig}). */
	private static boolean drawingForeignRig;

	private PoseTakeover() {
	}

	/**
	 * (Motion patch 6) A mob's entity id on its render state (set for every non-player as it's extracted), so a mob in one
	 * of our poses can have base Fresh Animations paused for it the way a player is.
	 */
	public static final net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<Integer> MOB_ID =
		net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey.create(() -> "jaymospowers:mob_id");

	/** From LivingEntityRenderer.extractRenderState: a mob's id onto its state (see {@link #MOB_ID}). */
	public static void markMob(Entity entity, LivingEntityRenderState state) {
		if (!(state instanceof AvatarRenderState)) {
			state.setData(MOB_ID, entity.getId());
		}
	}

	/**
	 * One of our poses other than the fighting stances or weapon guard is on a mob: downed, tripped, carried or thrown,
	 * climbing, staggering, bashing, mid-draw/holster, casting ki, or a Kitchen or Kingdoms pose. Fighting stances yield to it.
	 */
	public static boolean mobPosedOtherwise(LivingEntityRenderState s) {
		// (only what's put on the state says so: asked over again many times for every body in every picture)
		StateChanges known = StateChanges.of(s);
		int at = known.jaymospowers$changes();
		if (at != 0 && known.jaymospowers$posedAt() == at) {
			return known.jaymospowers$posed();
		}
		boolean posed = mobPosedNow(s);
		known.jaymospowers$posed(at, posed);
		return posed;
	}

	private static boolean mobPosedNow(LivingEntityRenderState s) {
		return com.jaymospowers.client.finisher.ScenePose.on(s) || com.jaymospowers.client.wounds.DownedPose.down(s) || s.getData(FreefallPose.KEY) != null || com.jaymospowers.client.wounds.TrippedPose.tripped(s)
			|| s.getData(CarryPose.HELD_KEY) != null || s.getData(CarryPose.THROWN_KEY) != null
			|| s.getData(WebRagdoll.KEY) != null || s.getData(com.jaymospowers.client.power.web.WebHeldGrabPose.KEY) != null
			|| com.jaymospowers.client.pets.PetPoses.posed(s) || s.getData(MountClimbPose.KEY) != null || NpcClimbPose.active(s)
			|| s.getData(com.jaymospowers.client.wounds.VictimPose.KEY) != null
			|| s.getData(com.jaymospowers.client.armory.NpcHolsterClient.KEY) != null
			|| s.getData(com.jaymospowers.client.power.zfighter.ZFighterHandsPose.KEY) != null
			|| kitchenPosed(s) || kingdomsPosed(s);
	}

	/**
	 * (Motion patch 6) One of our poses is on a mob: downed, tripped by a bolas, carried or thrown, a web ragdoll, held in
	 * a symbiote's grab, a pet's own pose, falling (FreefallPose), or a fighting stance/guard. Fresh Animations (its base
	 * pack animates most vanilla mobs) steps aside.
	 */
	public static boolean mobPosed(LivingEntityRenderState s) {
		return mobPosedOtherwise(s) || offBalance(s)
			|| false || false;
	}

	/** A fighting stance over which only the flinch shows: none of ours is a pose of its own on a mob now. */
	static boolean stanced(LivingEntityRenderState s) {
		return false;
	}

	/** How much of a fall's or a balance's own pose has to show before a resting stance leaves it the arms. */
	private static final float SHOWS = 0.5F;

	/**
	 * Whether a fighter only standing ready leaves the arms to another pose: everything that moves them by itself. A blow or
	 * a raised guard shows over those, unless the body isn't its own ({@link #taken}).
	 */
	public static boolean restYields(LivingEntityRenderState s) {
		if (taken(s) || s.getData(com.jaymospowers.client.armory.RockThrowPose.KEY) != null || s.getData(com.jaymospowers.client.power.darktide.DarktidePose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.gravity.GravityKneelPose.KEY) != null || s.getData(ChronoReelPose.KEY) != null
			|| s.getData(com.jaymospowers.client.SlingPose.HEAVE_KEY) != null) {
			return true;
		}
		FreefallPose.Fall fall = s.getData(FreefallPose.KEY);
		if (fall != null && fall.strength() >= SHOWS) {
			return true;
		}
		if (!(s instanceof AvatarRenderState avatar)) {
			return fall == null && mobPosedOtherwise(s);
		}
		CrouchPose.Crouch crouch = s.getData(CrouchPose.KEY);
		com.jaymospowers.client.freerun.BalancePose.Balance balance = s.getData(com.jaymospowers.client.freerun.BalancePose.KEY);
		return crouch != null && crouch.kneel() > 0.0F || balance != null && balance.in() >= SHOWS
			|| s.getData(com.jaymospowers.client.wet.WashPose.KEY) != null || com.jaymospowers.client.costume.MaskPose.on(s)
			|| s.getData(com.jaymospowers.client.power.web.WebCounterPose.KEY) != null || s.getData(com.jaymospowers.client.power.nanite.look.SuitCallPose.KEY) != null
			|| s.getData(com.jaymospowers.client.freerun.WeaponStabPose.KEY) != null || s.getData(com.jaymospowers.client.power.arsenal.ArsenalMovesPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.arsenal.ArsenalStanceShow.KEY) != null
			|| s.getData(com.jaymospowers.client.water.DivePose.KEY) != null || s.getData(com.jaymospowers.client.water.DivePose.AIR) != null
			|| moves(avatar);
	}

	/** Whether somebody or something else has the whole body, or both hands are full with a body of their own: no blow or guard shows over that. */
	public static boolean taken(LivingEntityRenderState s) {
		com.jaymospowers.client.power.gravity.GravityKneelPose.Kneel kneel = s.getData(com.jaymospowers.client.power.gravity.GravityKneelPose.KEY);
		return s.getData(CarryPose.CARRIER_KEY) != null || s.getData(CarryPose.HELD_KEY) != null || s.getData(CarryPose.THROWN_KEY) != null
			|| s.getData(com.jaymospowers.client.finisher.FinisherPose.KEY) != null || com.jaymospowers.client.finisher.ScenePose.on(s)
			|| s.getData(com.jaymospowers.client.wounds.VictimPose.KEY) != null || com.jaymospowers.client.wounds.DownedPose.down(s)
			|| com.jaymospowers.client.wounds.TrippedPose.tripped(s) || s.getData(SlingPose.LYING_KEY) != null
			|| s.getData(WebRagdoll.KEY) != null || s.getData(com.jaymospowers.client.power.web.WebHeldGrabPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.web.WebExecutionPose.KEY) != null || s.getData(MountClimbPose.KEY) != null
			|| kneel != null && kneel.down() >= SHOWS || s.getData(com.jaymospowers.client.power.gravity.GravityGraspPose.KEY) != null
			|| holding(s, true) || cuddled(s);
	}

	public static void beginDraw(LivingEntityRenderState state, net.minecraft.client.model.Model<?> model) {
		// (only now is every pose on the state: they're put there in no order)
		com.jaymospowers.client.fight.SwingPose.giveWay(state);
		drawing = state;
		drawingForeignRig = false;
		Integer mob = state.getData(MOB_ID);
		if (mob != null) {
			// a mob a resource pack rebuilt (Fresh Animations' golem, wolf...) isn't paused: our poses leave its parts alone
			// (EmfCompat#foreignRig), and paused it would be drawn as its bare, unanimated rig
			drawingForeignRig = EmfCompat.foreignRig(model);
			boolean posed = !drawingForeignRig && mobPosed(state);
			EmfCompat.hold(mob, posed);
			if (posed) {
				POSED.add(mob.intValue());
				if (state.getData(FreefallPose.KEY) != null) {
					// no walk in mid-air
					state.walkAnimationSpeed = 0.0F;
				}
			} else {
				POSED.remove(mob.intValue());
			}
		}
		if (state instanceof AvatarRenderState avatar) {
			boolean posed = posed(avatar);
			EmfCompat.hold(avatar.id, posed);
			if (posed) {
				POSED.add(avatar.id);
				if (flying(avatar)) {
					// no walk in mid-air: the legs (and anything hung off them or the hips) stop stepping
					avatar.walkAnimationSpeed = 0.0F;
				}
			} else {
				POSED.remove(avatar.id);
			}
		}
	}

	/**
	 * Whether one of our poses was on this entity when it was last drawn. Entity Model Features animates a model again
	 * as it is finally drawn, after the renderer is done with the entity (so {@link #drawingPosed} is false by then),
	 * and that pass would lay Fresh Animations back over our poses: it asks by entity, so it's answered by entity.
	 */
	public static boolean posedEntity(Object entity) {
		return entity instanceof Entity e && POSED.contains(e.getId());
	}

	/**
	 * (0.11.43) Drawing a bow, loading or aiming a crossbow, or raising a trident: the game's own arm pose. Fresh
	 * Animations only takes these up when the arms sit at exactly the game's angles, and here (the villager body, our
	 * tweaks over the arms) they don't, so it held the arms down by the sides and the bow was drawn and loosed unseen.
	 */
	static boolean aiming(AvatarRenderState s) {
		return aims(s.rightArmPose) || aims(s.leftArmPose);
	}

	private static boolean aims(net.minecraft.client.model.HumanoidModel.ArmPose pose) {
		return pose == net.minecraft.client.model.HumanoidModel.ArmPose.BOW_AND_ARROW
			|| pose == net.minecraft.client.model.HumanoidModel.ArmPose.CROSSBOW_CHARGE
			|| pose == net.minecraft.client.model.HumanoidModel.ArmPose.CROSSBOW_HOLD
			|| pose == net.minecraft.client.model.HumanoidModel.ArmPose.THROW_TRIDENT;
	}

	/** One of the flights or glides: the body is in the air on purpose. */
	static boolean flying(AvatarRenderState s) {
		return s.getData(WindPose.KEY) != null || s.getData(WindHoverSway.KEY) != null || s.getData(FreefallPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.web.WebHangPose.KEY) != null
			|| s.getData(ZFighterFlightPose.KEY) != null || s.getData(XenoformFlightPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.smoke.SmokeFlightPose.KEY) != null
			|| s.getData(com.jaymospowers.client.rig.RigPose.KEY) != null && (s.getData(com.jaymospowers.client.rig.RigPose.KEY).hover() > 0.001F
				|| s.getData(com.jaymospowers.client.rig.RigPose.KEY).flight() > 0.001F)
			|| s.getData(WebArms.KEY) != null && s.getData(WebArms.KEY).wings() > 0.001F;
	}

	public static void endDraw() {
		drawing = null;
		drawingForeignRig = false;
	}

	/** One of our poses is on whatever is being drawn right now. */
	public static boolean drawingPosed() {
		return drawing instanceof AvatarRenderState avatar ? posed(avatar)
			: drawing != null && !drawingForeignRig && drawing.getData(MOB_ID) != null && mobPosed(drawing);
	}

	/** Kitchen's ragdoll pose key (a limp player), fetched once by reflection; null if this Kitchen has none. */
	private static net.fabricmc.fabric.api.client.rendering.v1.@Nullable RenderStateDataKey<?> ragdollKey;
	private static boolean ragdollLooked;

	/** (0.15.8) A player lying limp as Kitchen's ragdoll: its limbs are set last of all, so nothing may animate over them. */
	private static boolean ragdolled(AvatarRenderState s) {
		if (!ragdollLooked) {
			ragdollLooked = true;
			try {
				ragdollKey = (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>)
					Class.forName("com.jaymoskitchen.client.ragdoll.RagdollPose").getField("KEY").get(null);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				ragdollKey = null;
			}
		}
		return ragdollKey != null && s.getData(ragdollKey) != null;
	}

	/**
	 * Kitchen's poses on a body, by class and key name (fetched once; any this Kitchen hasn't are left out): a corpse
	 * carried (Limp), lying or dragged (the ragdoll, its flop), sprawled or pinned to a wall, and a player carrying or
	 * dragging one. Andy's clip: a dead sheep's legs hung off its trunk as he carried and dragged it, and no arm reached
	 * back to the body he dragged. Fresh Animations had animated the sheep and the player over these poses, moving the
	 * limbs' pivots, so it steps aside for them as for ours.
	 */
	private static final String[][] KITCHEN_POSES = {
		{"com.jaymoskitchen.client.corpse.Limp", "KEY"}, {"com.jaymoskitchen.client.corpse.Flop", "KEY"},
		{"com.jaymoskitchen.client.corpse.Ragdoll", "KEY"}, {"com.jaymoskitchen.client.corpse.Pinned", "KEY"},
		{"com.jaymoskitchen.client.ragdoll.RagdollPose", "KEY"}, {"com.jaymoskitchen.client.corpse.DragPose", "KEY"},
		{"com.jaymoskitchen.client.corpse.CarryPose", "KEY"}, {"com.jaymoskitchen.client.corpse.CarryPose", "ONE_HAND"}};
	private static net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?> @Nullable [] kitchenKeys;

	/** Whether one of Kitchen's poses ({@link #KITCHEN_POSES}) is on {@code s}. The carry keys hold false when not carrying. */
	static boolean kitchenPosed(net.minecraft.client.renderer.entity.state.EntityRenderState s) {
		if (kitchenKeys == null) {
			java.util.List<net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>> found = new java.util.ArrayList<>();
			for (String[] key : KITCHEN_POSES) {
				try {
					found.add((net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>) Class.forName(key[0]).getField(key[1]).get(null));
				} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
					// (not in this Kitchen)
				}
			}
			kitchenKeys = found.toArray(new net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>[0]);
		}
		for (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?> key : kitchenKeys) {
			Object value = s.getData(key);
			if (value != null && !Boolean.FALSE.equals(value)) {
				return true;
			}
		}
		return false;
	}

	/** Kitchen's keys of somebody lying limp, and of one getting up from that. */
	private static final String[][] KITCHEN_FALLS = {{"com.jaymoskitchen.client.ragdoll.RagdollPose", "KEY"}, {"com.jaymoskitchen.client.ragdoll.RisePose", "KEY"}};
	private static net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?> @Nullable [] fallKeys;

	/** Whether {@code s} lies limp, or is getting up from that: its feet are where those have them, and not where it stood. */
	public static boolean fallen(LivingEntityRenderState s) {
		if (fallKeys == null) {
			net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>[] keys = new net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>[KITCHEN_FALLS.length];
			for (int i = 0; i < keys.length; i++) {
				try {
					keys[i] = (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>) Class.forName(KITCHEN_FALLS[i][0]).getField(KITCHEN_FALLS[i][1]).get(null);
				} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
					// (not in this Kitchen)
				}
			}
			fallKeys = keys;
		}
		for (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?> key : fallKeys) {
			if (key != null && s.getData(key) != null) {
				return true;
			}
		}
		return false;
	}

	/** Kitchen's keys of somebody dragging or carrying a corpse in both arms, then the one held in a hand. */
	private static final String[][] KITCHEN_HOLDS = {{"com.jaymoskitchen.client.corpse.DragPose", "KEY"}, {"com.jaymoskitchen.client.corpse.CarryPose", "KEY"},
		{"com.jaymoskitchen.client.corpse.CarryPose", "ONE_HAND"}};
	private static net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?> @Nullable [] holdKeys;

	/** Whether {@code s} has one of Kitchen's corpses in both arms. */
	public static boolean carriesBoth(LivingEntityRenderState s) {
		return holding(s, true);
	}

	/** Whether {@code s} has one of Kitchen's corpses in hand ({@code both}: in both arms). */
	private static boolean holding(LivingEntityRenderState s, boolean both) {
		if (holdKeys == null) {
			net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>[] keys = new net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>[KITCHEN_HOLDS.length];
			for (int i = 0; i < keys.length; i++) {
				try {
					keys[i] = (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>) Class.forName(KITCHEN_HOLDS[i][0]).getField(KITCHEN_HOLDS[i][1]).get(null);
				} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
					// (not in this Kitchen)
				}
			}
			holdKeys = keys;
		}
		for (int i = 0; i < (both ? 2 : 3); i++) {
			Object value = holdKeys[i] == null ? null : s.getData(holdKeys[i]);
			if (value != null && !Boolean.FALSE.equals(value)) {
				return true;
			}
		}
		return false;
	}

	/** Whether a body is held, lies or carries in a way only Kitchen, Kingdoms or Carry On poses it. */
	public static boolean held(LivingEntityRenderState s) {
		return kitchenPosed(s) || cuddled(s) || carryingBlock(s) || !(s instanceof AvatarRenderState) && kingdomsPosed(s);
	}

	private static net.fabricmc.fabric.api.client.rendering.v1.@Nullable RenderStateDataKey<?> balanceKey;
	private static boolean balanceLooked;

	/**
	 * Whether Kitchen has this body catching its balance after a shove (its BalanceDraw). Fresh Animations steps aside for it,
	 * but it isn't one of the poses a stance gives way to: a raised guard stays up on a body that staggers, and Kitchen's
	 * balance itself gives way to those poses ({@link #posedOtherwise}, {@link #mobPosedOtherwise}).
	 */
	public static boolean offBalance(net.minecraft.client.renderer.entity.state.EntityRenderState s) {
		if (!balanceLooked) {
			balanceLooked = true;
			try {
				balanceKey = (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>) Class.forName(
					"com.jaymoskitchen.client.ragdoll.BalanceDraw").getField("KEY").get(null);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				// (not in this Kitchen)
				balanceKey = null;
			}
		}
		return balanceKey != null && s.getData(balanceKey) != null;
	}

	private static java.lang.invoke.@Nullable MethodHandle balanceFlinch;
	private static boolean flinchLooked;

	/**
	 * A blow's flinch on a body Kitchen may have catching its balance (its {@code BalanceDraw.flinch}): how much of the rest
	 * of the flinch is left to draw, 1 for all of it. {@code part}: 1 the head, 2 the right arm, 3 the left, 0 none of these, -1 only asks.
	 */
	static float balanceFlinch(LivingEntityRenderState s, int part, float x, float y, float z) {
		if (!offBalance(s)) {
			return 1.0F;
		}
		if (!flinchLooked) {
			flinchLooked = true;
			try {
				balanceFlinch = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskitchen.client.ragdoll.BalanceDraw"),
					"flinch", java.lang.invoke.MethodType.methodType(float.class, net.minecraft.client.renderer.entity.state.EntityRenderState.class,
						int.class, float.class, float.class, float.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				balanceFlinch = null;
			}
		}
		if (balanceFlinch == null) {
			return 1.0F;
		}
		try {
			return (float)balanceFlinch.invokeExact((net.minecraft.client.renderer.entity.state.EntityRenderState)s, part, x, y, z);
		} catch (Throwable e) {
			return 1.0F;
		}
	}

	/** Kingdoms' active mob poses (swings, rolls, spells, sits, captives, grabs), looked up once so our stances step aside for them. */
	private static final String[][] KINGDOMS_POSES = {
		{"com.jaymoskingdoms.client.MobAnimations", "SWINGING"}, {"com.jaymoskingdoms.client.NpcRollPose", "KEY"},
		{"com.jaymoskingdoms.client.CastPose", "KEY"}, {"com.jaymoskingdoms.client.CaptivePose", "KEY"},
		{"com.jaymoskingdoms.client.CampSleepPose", "KEY"}, {"com.jaymoskingdoms.client.FiresidePose", "KEY"},
		{"com.jaymoskingdoms.client.FeignPose", "KEY"}, {"com.jaymoskingdoms.client.PullerPose", "KEY"},
		{"com.jaymoskingdoms.client.HandshakePose", "KEY"}, {"com.jaymoskingdoms.client.HandHoldPose", "KEY"},
		{"com.jaymoskingdoms.client.BioAbsorbPose", "KEY"}, {"com.jaymoskingdoms.client.BloodGrabPose", "KEY"},
		{"com.jaymoskingdoms.client.forms.LassoPose", "KEY"}, {"com.jaymoskingdoms.client.StakeStruggle", "KEY"},
		{"com.jaymoskingdoms.client.PickpocketPose", "KEY"}, {"com.jaymoskingdoms.client.TreePushPose", "KEY"},
		{"com.jaymoskingdoms.client.HordePoses", "KEY"}, {"com.jaymoskingdoms.client.CuddlePose", "KEY"}};
	private static net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?> @Nullable [] kingdomsKeys;

	private static net.fabricmc.fabric.api.client.rendering.v1.@Nullable RenderStateDataKey<?> cuddleKey;
	private static boolean cuddleLooked;

	/** Whether Kingdoms lays this sleeper beside another in a shared bed (its CuddlePose). */
	static boolean cuddled(net.minecraft.client.renderer.entity.state.EntityRenderState s) {
		if (!cuddleLooked) {
			cuddleLooked = true;
			try {
				java.lang.reflect.Field field = Class.forName("com.jaymoskingdoms.client.CuddlePose").getDeclaredField("KEY");
				field.setAccessible(true);
				cuddleKey = (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>) field.get(null);
			} catch (ReflectiveOperationException | LinkageError e) {
				cuddleKey = null;
			}
		}
		return cuddleKey != null && s.getData(cuddleKey) != null;
	}

	/** Whether one of Kingdoms' active mob poses ({@link #KINGDOMS_POSES}) is on {@code s}. */
	static boolean kingdomsPosed(net.minecraft.client.renderer.entity.state.EntityRenderState s) {
		if (kingdomsKeys == null) {
			java.util.List<net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>> found = new java.util.ArrayList<>();
			for (String[] key : KINGDOMS_POSES) {
				try {
					java.lang.reflect.Field field = Class.forName(key[0]).getDeclaredField(key[1]);
					field.setAccessible(true);
					if (field.get(null) instanceof net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?> dataKey) {
						found.add(dataKey);
					}
				} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
					// (no Kingdoms, or key not in this version)
				}
			}
			kingdomsKeys = found.toArray(new net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?>[0]);
		}
		for (net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey<?> key : kingdomsKeys) {
			Object value = s.getData(key);
			if (value != null && !Boolean.FALSE.equals(value)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Andy: "when carrying blocks players should animate both hands forward and supporting it ... it shouldnt just be
	 * floating infront of them." Carry On (optional) raises both arms under the block it carries, at the end of the model's
	 * own animation, but Fresh Animations then animated the arms back down. Carry On's render state says whether this
	 * player carries something ({@code ICarryOnRenderState.getCarryOnData().isCarrying()}, read by reflection, looked up
	 * once; false without Carry On).
	 */
	private static java.lang.reflect.@Nullable Method carryOnData, carryOnCarrying;
	private static @Nullable Class<?> carryOnState;
	private static boolean carryOnLooked;

	static boolean carryingBlock(net.minecraft.client.renderer.entity.state.EntityRenderState s) {
		if (!carryOnLooked) {
			carryOnLooked = true;
			try {
				carryOnState = Class.forName("tschipp.carryon.client.render.ICarryOnRenderState");
				carryOnData = carryOnState.getMethod("getCarryOnData");
				carryOnCarrying = Class.forName("tschipp.carryon.common.carry.CarryOnData").getMethod("isCarrying");
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				// (no Carry On)
				carryOnState = null;
			}
		}
		if (carryOnState == null || !carryOnState.isInstance(s)) {
			return false;
		}
		try {
			Object data = carryOnData.invoke(s);
			return data != null && (boolean) carryOnCarrying.invoke(data);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			return false;
		}
	}

	public static boolean posed(AvatarRenderState s) {
		return posedOtherwise(s) || offBalance(s) || s.getData(com.jaymospowers.client.wounds.WoundNursePose.KEY) != null
			// worn fist gear (the Fang Gauntlets, boxing's wraps, cestus and bracers), whether in the guard or not: the gear
			// is drawn on the arms as our poses leave them, so Fresh Animations may not move the arms out from under it
			|| com.jaymospowers.client.armory.FangGauntletsClient.worn(s)
			|| com.jaymospowers.client.fight.SpecialCutPose.on(s)
			|| false || false
			// a stance, guard or parry clip playing on the body (FieryCombatClient#SHOWN)
			|| false
			|| spearHeldOut(s);
	}

	/**
	 * A spear held out in the game's own spear pose. Fresh Animations' player pack doesn't know that pose and would hang
	 * the spear from a walking arm like any held item, so it steps aside as it does for our armed stance (which leaves a
	 * vanilla spear to this pose: {@code ArmedPose.heldOut}).
	 */
	static boolean spearHeldOut(AvatarRenderState s) {
		return s.rightArmPose == net.minecraft.client.model.HumanoidModel.ArmPose.SPEAR
			|| s.leftArmPose == net.minecraft.client.model.HumanoidModel.ArmPose.SPEAR;
	}

	/**
	 * (0.16.21) One of our poses other than nursing a wound (which lets go under any of them) is on, or one of the fight's
	 * motions is: ours give way to it.
	 */
	public static boolean posedOtherwise(AvatarRenderState s) {
		return posedOtherwise(s, false);
	}

	public static boolean posedOtherwise(AvatarRenderState s, boolean allowRun) {
		return aiming(s) || s.getData(CrouchPose.KEY) != null || s.getData(FreefallPose.KEY) != null || s.getData(com.jaymospowers.client.freerun.BalancePose.KEY) != null
			|| s.getData(GravityWalkPose.KEY) != null
			// the symbiote's suit and Living Armor are models of their own over the body, posed the vanilla way (and Living
			// Armor hunches like a beast, WebFeral): Fresh Animations would move the body out from under them
			|| s.getData(WebSymbioteClient.SUIT) != null
			|| com.jaymospowers.client.power.web.WebSuitGrowth.bigBody(s)
			|| com.jaymospowers.client.power.nanite.NanoLook.posed(s)
			|| ragdolled(s) || kitchenPosed(s)
			|| moves(s);
	}

	/**
	 * Of {@link #posedOtherwise}, the moves and holds that say where the arms go, whatever's in them: not a sneak, a body
	 * turned to another down, a body of another make, or a limp one (Kitchen lays that last, and fades it into the stance).
	 */
	private static boolean moves(AvatarRenderState s) {
		// (Kingdoms' shared beds lay a sleeping player beside another: CuddlePose)
		return holding(s, false) || cuddled(s) || carryingBlock(s) || s.getData(CrawlPose.KEY) != null || s.getData(LedgePose.KEY) != null
			|| s.getData(com.jaymospowers.client.freerun.RunPose.SLIDE) != null || s.getData(com.jaymospowers.client.water.SwimStrokePose.KEY) != null || s.getData(com.jaymospowers.client.freerun.UpRunPose.KEY) != null || s.getData(com.jaymospowers.client.freerun.BarHangPose.KEY) != null || s.getData(MeditatePose.KEY) != null || EmotePose.on(s) || s.getData(com.jaymospowers.client.wounds.TendPose.KEY) != null
			|| com.jaymospowers.client.fight.EvadePose.takesOver(s)
			|| s.getData(com.jaymospowers.client.freerun.moves.RunMovesPose.KEY) != null
			|| s.getData(com.jaymospowers.client.finisher.FinisherPose.KEY) != null || com.jaymospowers.client.finisher.ScenePose.on(s)
			|| s.getData(com.jaymospowers.client.wounds.VictimPose.KEY) != null
			|| s.getData(com.jaymospowers.client.armory.RockThrowPose.KEY) != null
			|| com.jaymospowers.client.wounds.TrippedPose.tripped(s) || com.jaymospowers.client.hats.HatPickupPose.on(s)
			|| s.getData(CarryPose.CARRIER_KEY) != null || s.getData(CarryPose.HELD_KEY) != null || s.getData(CarryPose.THROWN_KEY) != null
			|| WindPose.posed(s)
			|| s.getData(GravityBoardPose.KEY) != null || s.getData(GravityKneelPose.KEY) != null
			|| s.getData(DarktidePose.KEY) != null || s.getData(DarktidePose.CRAWL) != null
			|| s.getData(WebWallRunPose.KEY) != null || s.getData(WebParkourPose.KEY) != null
			|| s.getData(WebBodyPose.KEY) != null || s.getData(WebArms.KEY) != null
			|| s.getData(com.jaymospowers.client.power.web.WebHangPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.web.WebClimbPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.web.WebHeldGrabPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.web.WebExecutionPose.KEY) != null
			|| s.getData(WebRagdoll.KEY) != null || s.getData(WebSymbioteClient.SLAM) != null || s.getData(WebSymbioteClient.CHARGE) != null
			|| s.getData(com.jaymospowers.client.power.web.WebBrutePose.KEY) != null
			|| s.getData(WebSymbioteClient.ROAR) != null || s.getData(WebSymbioteClient.EATING) != null
			|| s.getData(com.jaymospowers.client.power.web.WebSuitGrowth.KEY) != null
			|| s.getData(ChronoFlowPose.KEY) != null || s.getData(ChronoReelPose.KEY) != null
			|| false || false
			|| false
			|| s.getData(XenoformFlightPose.KEY) != null || s.getData(XenoformSlap.KEY) != null
			|| s.getData(ZFighterFlightPose.KEY) != null || s.getData(com.jaymospowers.client.power.smoke.SmokeFlightPose.KEY) != null || s.getData(ZFighterChargePose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.zfighter.ZFighterSpiritPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.smoke.SmokeMovePose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.cryo.CryoPose.KEY) != null
			|| s.getData(com.jaymospowers.client.rig.RigPose.KEY) != null || s.getData(com.jaymospowers.client.wreaths.WreathPose.KEY) != null
			|| Boolean.TRUE.equals(s.getData(ZFighterGuardPose.KEY))
			|| Boolean.TRUE.equals(s.getData(com.jaymospowers.client.power.zfighter.ZFighterFiringPose.KEY))
			|| s.getData(com.jaymospowers.client.power.zfighter.RaceHoldClient.STRETCH) != null
			|| Boolean.TRUE.equals(s.getData(com.jaymospowers.client.power.ember.EmberKindleClient.KEY))
			|| s.getData(com.jaymospowers.client.power.zfighter.ZFighterComboPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.zfighter.ZFighterDiscPose.KEY) != null
			|| s.getData(com.jaymospowers.client.power.zfighter.ZFighterSwayPose.KEY) != null
			|| s.getData(ArsenalArmPose.KEY) != null || s.getData(ArsenalArmPose.AIM_KEY) != null
			|| s.getData(ArsenalArmPose.DRAW_KEY) != null
			|| s.getData(MountClimbPose.KEY) != null || s.getData(MountClimbPose.REACH) != null;
	}
}
