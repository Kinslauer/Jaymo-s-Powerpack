package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.NpcHolster;
import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.client.PoseTakeover;
import com.jaymospowers.client.armory.FangGauntletsClient;
import com.jaymospowers.client.power.wind.CombatAnimCompat;
import com.jaymospowers.combat.Armed;
import com.jaymospowers.combat.CombatStance;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.ItemTags;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The body of someone with a weapon out (Andy's picks from Star Wars: Galaxy in a Cube, ideas only: see {@link Armed}).
 * Until now a held sword hung from a walking arm like a stick. Drawn on every player, from what they hold:
 * <ul>
 * <li><b>The stance.</b> Standing still: the weapon shoulder turned forward, the blade held out ahead, the other hand
 * back, the feet set apart, the weight shifting slowly ({@link #BREATH_TICKS}). Walking, the blade is carried low at the
 * side; running, it trails behind and the body leans into it. A two-handed weapon is held in both hands before the
 * body; a polearm stands upright at the side and comes across the body on the move. A vanilla spear is left in the
 * game's own held-out spear pose ({@link #heldOut}).</li>
 * <li><b>The draw.</b> Taking a weapon into the hand plays a short draw ({@link #DRAW_TICKS}): from the far hip for a
 * one-handed blade, from over the shoulder for the big ones, swept up and round into the stance, with a ring of steel.
 * A swing or a guard cuts it short: it never costs a blow.</li>
 * <li><b>The crouch.</b> Sneaking, the stance sinks into a low guard with the blade levelled ahead.</li>
 * </ul>
 * It gives way to everything else: a swing (vanilla's or Better Combat's, whose combos are untouched), a raised guard
 * ({@link ParryPose}), using an item, and every pose of ours ({@link PoseTakeover#posedOtherwise}). It is a pose of
 * ours itself, so Entity Model Features pauses for it as it does for the Fang Gauntlets' guard.
 */
public final class ArmedPose {
	// ===== the knobs ================================================================================================
	/** How long the draw takes (ticks), and the share of it spent reaching for the weapon before it sweeps out. */
	static final int DRAW_TICKS = 10;
	static final float DRAW_REACH = 0.3F;
	/** The slow shift of weight standing still: its period (ticks), and how far the arm and the hips move with it (radians). */
	static final float BREATH_TICKS = 80.0F, BREATH_ARM = 0.035F, BREATH_ROLL = 0.018F;
	/** Walking speed (the model's, 0-1) at which the standing stance has gone, and from which to which the run comes in. */
	static final float WALK_FULL = 0.5F, RUN_FROM = 0.75F, RUN_FULL = 1.0F;
	/** How much of the walk's own arm swing the weapon arm keeps. */
	static final float ARM_SWAY = 0.2F;
	/** Standing: the weapon shoulder turned forward (radians), the body lowered (pixels), the feet set fore and aft and apart. */
	static final float STANCE_YAW = 0.3F, STANCE_DROP = 0.6F, STANCE_STRIDE = 0.2F, STANCE_SPREAD = 0.08F;
	/** Running: the lean into it (radians). */
	static final float RUN_LEAN = 0.12F;
	/** Crouched: the extra turn of the weapon shoulder. */
	static final float CROUCH_YAW = 0.1F;
	/** How quick the stance comes up and goes (the weight's spring, times its usual). */
	static final float SPEED = 1.2F;

	/** Arm angles (x raised ahead when negative, y turned in toward the chest, z lifted out to the side), weapon arm then other arm, as a right-hander's. */
	static final float[] ONE_STILL = {-0.75F, 0.25F, 0.1F, 0.25F, 0.0F, 0.25F};
	static final float[] ONE_WALK = {-0.45F, 0.1F, 0.12F};
	static final float[] ONE_RUN = {0.4F, 0.0F, 0.28F};
	static final float[] ONE_CROUCH = {-1.25F, 0.35F, 0.0F, 0.3F, 0.0F, 0.35F};
	static final float[] TWO_STILL = {-0.95F, 0.35F, 0.0F, -1.0F, 0.75F, 0.0F};
	static final float[] TWO_RUN = {-0.4F, 0.2F, 0.0F, -0.6F, 0.9F, 0.0F};
	static final float[] TWO_CROUCH = {-1.3F, 0.4F, 0.0F, -1.35F, 0.8F, 0.0F};
	/** A polearm standing: upright at the side in the weapon hand, the other hand across onto the shaft above it (Andy, 2026-12-17: both hands). */
	static final float[] POLE_STILL = {-0.35F, 0.15F, 0.1F, -0.8F, 0.6F, 0.0F};
	static final float[] POLE_MOVE = {-0.6F, 0.2F, 0.0F, -1.1F, 0.7F, 0.0F};
	static final float[] POLE_CROUCH = {-0.9F, 0.3F, 0.0F, -1.25F, 0.75F, 0.0F};
	/** Bare-handed / fist-gear fighting guard for humanoid NPCs (matching FangGauntletsClient's fists-up guard): rear and lead arms, plus slight forward lean. */
	static final float[] FIST_MAIN = {-1.35F, 0.38F, 0.08F};
	static final float[] FIST_OFF = {-1.2F, 0.35F, 0.08F};
	static final float FIST_LEAN = 0.08F, FIST_MOVE_YAW = 0.45F;
	/** The draw's reach, weapon arm only: across to the far hip (a one-handed blade), up over the shoulder (the big ones); then the top of the sweep out. */
	static final float[] DRAW_HIP = {-0.5F, 1.1F, 0.0F}, DRAW_SHOULDER = {-2.9F, 0.0F, -0.2F};
	static final float[] SWEEP_HIP = {-1.6F, -0.2F, 0.4F}, SWEEP_SHOULDER = {-1.9F, 0.1F, 0.0F};
	/**
	 * The special cuts ({@link Armed#CUT}; Kingdoms' blade forms). The Wheel Cut: the blade circles overhead through the
	 * wind-up ({@link #WHEEL_CIRCLE_TICKS} a turn, {@link #WHEEL_RADIUS} wide) with the body wound back, then comes
	 * across in one blow over the last {@link #WHEEL_SWEEP_TICKS}. The Figure Eight: the blade traces an eight before the
	 * body, once every {@link #EIGHT_TICKS}. The hurled blade: the arm goes back, then snaps forward over the last
	 * {@link #HURL_SNAP_TICKS}.
	 */
	static final float WHEEL_CIRCLE_TICKS = 12.5F, WHEEL_RADIUS = 0.35F, WHEEL_WIND = 0.55F;
	static final int WHEEL_SWEEP_TICKS = 8;
	static final float[] WHEEL_HIGH = {-2.75F, 0.0F, 0.1F}, WHEEL_FROM = {-1.9F, -0.9F, 0.5F}, WHEEL_TO = {-1.0F, 1.0F, 0.0F};
	static final float EIGHT_TICKS = 14.0F, EIGHT_RISE = 0.8F, EIGHT_ACROSS = 0.9F, EIGHT_TURN = 0.25F;
	static final float[] EIGHT_MID = {-1.25F, 0.1F, 0.15F};
	static final int HURL_SNAP_TICKS = 6;
	static final float[] HURL_BACK = {0.7F, -0.3F, 0.5F}, HURL_OUT = {-1.7F, 0.25F, 0.0F};
	static final float HURL_TURN = 0.5F;
	/**
	 * A blade in each hand: the other arm carries its blade as the weapon arm does, a little lower and wider
	 * ({@link #DUAL_LOWER}, {@link #DUAL_WIDER}), the feet wider apart ({@link #DUAL_SPREAD}) and the shoulders squarer
	 * ({@link #DUAL_YAW} of the stance's turn). Both blades together: the arms open wide, then cut across each other.
	 * The Mill Charge: both hands on the shaft before the body, turning it over and over ({@link #MILL_TICKS} a turn).
	 */
	static final float DUAL_LOWER = 0.15F, DUAL_WIDER = 0.1F, DUAL_SPREAD = 0.07F, DUAL_YAW = 0.35F;
	static final float[] BOTH_OPEN = {-1.3F, -0.7F, 0.5F}, BOTH_CROSS = {-1.1F, 0.9F, 0.0F};
	static final float MILL_TICKS = 6.0F, MILL_SWING = 0.9F;
	static final float[] MILL_MID = {-1.3F, 0.45F, 0.0F};
	// ================================================================================================================

	/**
	 * What's on a render state: whose it is, how the weapon is carried (null when fighting with fists), which arm has it,
	 * how far through the draw (0-1; -1: drawn), the special cut being made ({@code cut}: -1 none), how long it has run
	 * and lasts (ticks), dual-wielding, bare-handed/fist guard, whether the off hand is free for the guard, and whether
	 * this is an NPC stance.
	 */
	public record Held(int id, Armed.@Nullable Kind kind, boolean right, float draw, int cut, float cutAt, int cutTicks,
		boolean dual, boolean fists, boolean offFree, boolean mob) {
	}

	public static final RenderStateDataKey<Held> KEY = RenderStateDataKey.create(() -> "jaymospowers:armed");
	private record Run(boolean coupled, boolean right) {}
	private static final RenderStateDataKey<Run> RUN = RenderStateDataKey.create(() -> "jaymospowers:run_arms");
	private static final PoseBlend.Channel BLEND = PoseBlend.channel("armed");
	/** The draw's ring of steel (its own event, so a recording of ours can replace the stand-in in sounds.json). */
	private static final SoundEvent DRAW_SOUND = SoundEvent.createVariableRangeEvent(JaymosPowers.id("armed.draw"));

	/** What each player drawn was last seen holding, and when they last drew (game time). */
	private record Seen(Item item, long drawn) {
	}

	private static final Int2ObjectOpenHashMap<Seen> SEEN = new Int2ObjectOpenHashMap<>();
	/**
	 * Above 0 while a figure on a screen is being drawn ({@code GuiFigureMixin}). Andy: "a loud repetitive chainmail like
	 * noise playing during the sets you on the road": the life story lends its figure (your own body) a start's sword for
	 * each frame and the world takes it back for the next, so every frame read as a weapon drawn and rang the steel.
	 */
	public static int figureDepth;

	private ArmedPose() {
	}

	/** NPC navigation can reach running pace without setting the sprint flag. */
	static boolean running(LivingEntity entity) {
		return entity.onGround() && !entity.isCrouching() && !entity.isPassenger() && !entity.isSwimming()
			&& (entity.isSprinting() || entity instanceof Mob && entity.walkAnimation.speed() >= 0.95F)
			&& entity.walkAnimation.speed() > 0.2F;
	}

	static boolean running(LivingEntityRenderState state) {
		return state.getData(RUN) != null;
	}

	private static void extractRun(LivingEntity entity, LivingEntityRenderState state) {
		boolean run = running(entity) && entity.isAlive() && !entity.isUsingItem() && !entity.isSwinging()
			&& !FieryCombatClient.guarding(entity) && CombatAnimCompat.attack(entity) == null;
		state.setData(RUN, run ? new Run(com.jaymospowers.combat.Grip.twoHanded(entity),
			entity.getMainArm() == HumanoidArm.RIGHT) : null);
	}

	/** From the avatar renderer's extractRenderState. */
	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		extractRun(entity, state);
		if (entity instanceof net.minecraft.world.entity.player.Player player && FieryCombatClient.overrides(player)) {
			state.setData(RUN, null);
			state.setData(KEY, null);
			return;
		}
		if (entity instanceof net.minecraft.world.entity.player.Player player
			&& (com.jaymospowers.client.freerun.CoreMotionClient.active(player) || com.jaymospowers.combat.Seize.grappling(player))) {
			state.setData(RUN, null);
			state.setData(KEY, null);
			return;
		}
		ItemStack main = entity.getMainHandItem();
		// a vanilla spear keeps the game's own pose, held out ahead (and Better Combat's two-handed polearm hold over it):
		// our polearm stance stood it upright at the side like any held stick
		// (a player's grip: a sword in both hands is held as a great weapon, a great weapon in one as a sword, Grip)
		// (a weapon worn over the fist, fighting knuckles or a claw, takes the fist guard: FangGauntletsClient)
		Armed.Kind kind = heldOut(main) || com.jaymospowers.boxing.OffhandPunch.overFist(main) ? null
			: entity instanceof net.minecraft.world.entity.player.Player ? com.jaymospowers.combat.Grip.kind(entity) : Armed.kind(main);
		if (kind == null && entity instanceof net.minecraft.world.entity.player.Player zf && com.jaymospowers.power.zfighter.ZFighterKiWeapon.wielded(zf)
			&& !com.jaymospowers.power.zfighter.ZFighterGuard.guarding(zf)) {
			// a Z Fighter's ki weapon is a weapon in the hand: the blade one-handed, the scythe and the lance as polearms
			kind = com.jaymospowers.power.zfighter.ZFighterKiWeapon.out(zf) == com.jaymospowers.power.zfighter.ZFighterKiWeapon.BLADE
				? Armed.Kind.ONE_HAND : Armed.Kind.POLE;
		}
		long now = entity.level().getGameTime();
		Seen seen = SEEN.get(entity.getId());
		long drawn = seen == null ? Long.MIN_VALUE : seen.drawn();
		// a figure on a screen is a picture: what it holds there was never drawn, and the body in the world keeps its own track
		boolean figure = figureDepth > 0;
		if (figure) {
			drawn = Long.MIN_VALUE;
		} else if (seen == null || seen.item() != main.getItem()) {
			if (seen != null && kind != null && entity.isAlive()) {
				// a weapon just came into the hand
				drawn = now;
				entity.level().playLocalSound(entity.getX(), entity.getY(), entity.getZ(), DRAW_SOUND, SoundSource.PLAYERS, 0.35F,
					(kind == Armed.Kind.ONE_HAND ? 1.25F : 1.0F) + (entity.getRandom().nextFloat() - 0.5F) * 0.1F, false);
			}
			if (SEEN.size() > 512) {
				SEEN.clear();
			}
			SEEN.put(entity.getId(), new Seen(main.getItem(), drawn));
		}
		Armed.Cut special = kind == null || !entity.isAlive() ? null : entity.getAttached(Armed.CUT);
		if (special != null && (now - special.start() >= special.ticks() || now < special.start())) {
			special = null;
		}
		if (special != null) {
			// a special cut is the whole arm's business: it is drawn over a swing of the hand, and no draw plays under it
			if (!figure) {
				SEEN.put(entity.getId(), new Seen(main.getItem(), Long.MIN_VALUE));
			}
			state.setData(KEY, new Held(entity.getId(), kind, entity.getMainArm() == HumanoidArm.RIGHT, -1.0F, special.kind(),
				now - special.start() + partialTicks, special.ticks(), Armed.dual(entity), false, false, false));
			return;
		}
		boolean swinging = state.currentSwing != null && state.swingAnimation > 0.0F;
		if (kind == null || swinging || entity.isUsingItem() || entity.isSleeping() || !entity.isAlive() || CombatAnimCompat.attack(entity) != null) {
			if ((swinging || entity.isUsingItem()) && !figure) {
				// a blow or a guard cuts the draw short
				SEEN.put(entity.getId(), new Seen(main.getItem(), Long.MIN_VALUE));
			}
			state.setData(KEY, null);
			return;
		}
		float draw = drawn == Long.MIN_VALUE ? -1.0F : (now - drawn + partialTicks) / DRAW_TICKS;
		state.setData(KEY, new Held(entity.getId(), kind, entity.getMainArm() == HumanoidArm.RIGHT, draw < 0.0F || draw >= 1.0F ? -1.0F : draw,
			-1, 0.0F, 0, Armed.dual(entity), false, false, false));
	}

	/**
	 * From the living renderer's extractRenderState: fighting humanoid NPCs enter the same weapon and fist stances players
	 * do, so a hostile NPC never approaches hands down. Zombies keep their own shambling pose, polearms stay with
	 * {@link AttentionPose}, and holstered/swinging/blocking mobs yield to those motions.
	 */
	public static void extractMob(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (entity instanceof Avatar) {
			return;
		}
		extractRun(entity, state);
		if (!(entity instanceof Mob mob) || mob instanceof Zombie || !mob.isAlive() || mob.isSleeping() || mob.isPassenger()
			|| mob.isUsingItem() || com.jaymospowers.core.wounds.Downed.isDowned(mob)) {
			state.setData(KEY, null);
			return;
		}
		ItemStack main = mob.getMainHandItem();
		boolean right = mob.getMainArm() == HumanoidArm.RIGHT;
		// (fighting knuckles and claws are worn over the fist: the fists' stance, below)
		Armed.Kind kind = heldOut(main) || com.jaymospowers.boxing.OffhandPunch.overFist(main) ? null : Armed.kind(main);
		long now = mob.level().getGameTime();
		Armed.Cut special = kind == null ? null : mob.getAttached(Armed.CUT);
		if (special != null && (now - special.start() >= special.ticks() || now < special.start())) {
			special = null;
		}
		if (special != null) {
			state.setData(KEY, new Held(mob.getId(), kind, right, -1.0F, special.kind(), now - special.start() + partialTicks,
				special.ticks(), Armed.dual(mob), false, false, true));
			return;
		}
		if (!CombatStance.fighting(mob) || NpcHolster.sheathed(mob) || mob.isSwinging()) {
			state.setData(KEY, null);
			return;
		}
		if (heldOut(main) || kind == Armed.Kind.POLE) {
			// vanilla spears keep ArmPose.SPEAR; polearms are levelled by AttentionPose
			state.setData(KEY, null);
			return;
		}
		if (kind == null && (main.is(ItemTags.PICKAXES) || main.is(ItemTags.SHOVELS) || main.is(ItemTags.HOES))) {
			// a hostile villager or worker swinging a digging tool still holds it ready in a fight
			kind = Armed.Kind.ONE_HAND;
		}
		if (kind != null) {
			state.setData(KEY, new Held(mob.getId(), kind, right, -1.0F, -1, 0.0F, 0, Armed.dual(mob), false, false, true));
			return;
		}
		if (main.isEmpty() || FangGauntletsClient.isGauntlets(main)) {
			ItemStack off = mob.getOffhandItem();
			boolean offFree = off.isEmpty() || FangGauntletsClient.isGauntlets(off);
			state.setData(KEY, new Held(mob.getId(), null, right, -1.0F, -1, 0.0F, 0, false, true, offFree, true));
			return;
		}
		state.setData(KEY, null);
	}

	/** A weapon the game itself holds out ahead as a spear ({@code HumanoidMobRenderer.usesSpearPose}): the stance leaves it be. */
	public static boolean heldOut(ItemStack stack) {
		return stack.is(ItemTags.SPEARS);
	}

	/** Whether the stance is on this state (for {@link PoseTakeover}: Entity Model Features pauses so it holds). */
	public static boolean on(LivingEntityRenderState state) {
		Held held = state.getData(KEY);
		return running(state) || held != null && !blocked(state, held);
	}

	private static boolean blocked(LivingEntityRenderState state, Held held) {
		if (!held.mob() && state instanceof AvatarRenderState avatar) {
			return avatar.deathTime > 0.0F || avatar.isFallFlying || avatar.swimAmount > 0.0F || avatar.isVisuallySwimming || avatar.isPassenger
				|| CombatAnimCompat.firstPersonPass(avatar) || PoseTakeover.posedOtherwise(avatar)
				|| avatar.getData(com.jaymospowers.client.wounds.WoundNursePose.KEY) != null || avatar.getData(ParryPose.KEY) != null;
		}
		if (state.deathTime > 0.0F || CombatAnimCompat.firstPersonPass(state) || PoseTakeover.mobPosedOtherwise(state)
			|| state.getData(ParryPose.KEY) != null
			|| Boolean.TRUE.equals(state.getData(com.jaymospowers.client.power.zfighter.ZFighterGuardPose.KEY))) {
			return true;
		}
		if (state instanceof HumanoidRenderState h) {
			return h.isFallFlying || h.swimAmount > 0.0F || h.isVisuallySwimming || h.isPassenger || h.isUsingItem
				|| held.cut() < 0 && h.currentSwing != null && h.swingAnimation > 0.0F
				|| busyArm(h.rightArmPose) || busyArm(h.leftArmPose);
		}
		return false;
	}

	private static boolean busyArm(HumanoidModel.ArmPose pose) {
		return pose == HumanoidModel.ArmPose.BOW_AND_ARROW || pose == HumanoidModel.ArmPose.CROSSBOW_CHARGE
			|| pose == HumanoidModel.ArmPose.CROSSBOW_HOLD || pose == HumanoidModel.ArmPose.THROW_TRIDENT
			|| pose == HumanoidModel.ArmPose.SPEAR || pose == HumanoidModel.ArmPose.BLOCK
			|| pose == HumanoidModel.ArmPose.SPYGLASS || pose == HumanoidModel.ArmPose.TOOT_HORN
			|| pose == HumanoidModel.ArmPose.BRUSH;
	}

	/** Right after a humanoid model is animated (for the layers, and as each model is drawn). */
	public static void applyModel(Model<?> m, Object s) {
		if (!(m instanceof HumanoidModel<?> h) || !(s instanceof HumanoidRenderState state)) {
			return;
		}
		if (state instanceof AvatarRenderState player) {
			FirstPersonCombatStance.strike(h, player);
		}
		Held held = state.getData(KEY);
		Integer mob = state.getData(PoseTakeover.MOB_ID);
		int id = held != null ? held.id() : state instanceof AvatarRenderState avatar ? avatar.id : mob != null ? mob : -1;
		if (id < 0) {
			return;
		}
		Run runPose = state.getData(RUN);
		boolean sprint = runPose != null && (held == null || held.cut() < 0) && !state.isUsingItem && !state.isCrouching
			&& state.getData(ParryPose.KEY) == null && !CombatAnimCompat.firstPersonPass(state)
			&& (state instanceof AvatarRenderState avatar ? !PoseTakeover.posedOtherwise(avatar, true) : !PoseTakeover.mobPosedOtherwise(state));
		boolean on = !sprint && held != null && !blocked(state, held);
		PoseBlend.Track track = BLEND.track(id, on, 0.0F, SPEED);
		if (sprint) {
			runArms(h, state, runPose);
			return;
		}
		// Never add a fading guard's offsets to a swing or to a kneeling body.
		if (track == null || !on && (SwingElbows.attacking(state) || state.swingAnimation > 0.0F
			|| state.getData(com.jaymospowers.client.CrouchPose.KEY) != null
			|| state instanceof AvatarRenderState avatar && com.jaymospowers.client.combat.FightingClient.moving(avatar)
			|| !(state instanceof AvatarRenderState) && PoseTakeover.mobPosedOtherwise(state))) {
			return;
		}
		if (!on) {
			track.apply(h, null);
			return;
		}
		PoseBlend.Frame f = new PoseBlend.Frame(h);
		boolean right = held.right();
		float walk = Mth.clamp(state.walkAnimationSpeed / WALK_FULL, 0.0F, 1.0F);
		float run = Mth.clamp((state.walkAnimationSpeed - RUN_FROM) / (RUN_FULL - RUN_FROM), 0.0F, 1.0F);
		float still = 1.0F - walk;
		float crouch = state.isCrouching ? 1.0F : 0.0F;
		float breath = Mth.sin(state.ageInTicks * Mth.TWO_PI / BREATH_TICKS) * still;
		// what's left of the walk's own swing on the weapon arm (it goes with the opposite leg)
		float sway = Mth.cos(state.walkAnimationPos * 0.6662F + (right ? Mth.PI : 0.0F)) * state.walkAnimationSpeed / Math.max(state.speedValue, 0.001F) * ARM_SWAY;
		float[] main = new float[3], other = new float[3];
		boolean bothHands;
		if (held.fists()) {
			// fists-up fighting guard: both hands raised before the chest/chin, swaying slightly on the move
			bothHands = held.offFree();
			main[0] = FIST_MAIN[0] + sway;
			main[1] = FIST_MAIN[1];
			main[2] = FIST_MAIN[2];
			other[0] = FIST_OFF[0] - sway;
			other[1] = FIST_OFF[1];
			other[2] = FIST_OFF[2];
		} else {
			switch (held.kind()) {
				case TWO_HAND -> {
					bothHands = true;
					mix(main, other, TWO_STILL, TWO_RUN, run);
					mix(main, other, null, TWO_CROUCH, crouch);
				}
				case POLE -> {
					// upright at the side standing, both hands on it; across the body on the move or crouched
					float across = Math.max(walk, crouch);
					bothHands = true;
					for (int i = 0; i < 3; i++) {
						main[i] = Mth.lerp(across, POLE_STILL[i], POLE_MOVE[i]);
						other[i] = Mth.lerp(across, POLE_STILL[3 + i], POLE_MOVE[3 + i]);
					}
					mix(main, other, null, POLE_CROUCH, crouch);
				}
				default -> {
					// the other arm keeps its own walk on the move: only standing or crouched is it held back
					bothHands = false;
					main[0] = Mth.lerp(run, Mth.lerp(walk, ONE_STILL[0], ONE_WALK[0]), ONE_RUN[0]) + sway;
					main[1] = Mth.lerp(run, Mth.lerp(walk, ONE_STILL[1], ONE_WALK[1]), ONE_RUN[1]);
					main[2] = Mth.lerp(run, Mth.lerp(walk, ONE_STILL[2], ONE_WALK[2]), ONE_RUN[2]);
					main[0] = Mth.lerp(crouch, main[0], ONE_CROUCH[0]);
					main[1] = Mth.lerp(crouch, main[1], ONE_CROUCH[1]);
					main[2] = Mth.lerp(crouch, main[2], ONE_CROUCH[2]);
					float back = Math.max(still, crouch);
					other[0] = Mth.lerp(crouch, ONE_STILL[3], ONE_CROUCH[3]) * back;
					other[1] = 0.0F;
					other[2] = Mth.lerp(crouch, ONE_STILL[5], ONE_CROUCH[5]) * back;
				}
			}
		}
		main[0] += breath * BREATH_ARM;
		if (held.fists() && bothHands) {
			other[0] -= breath * BREATH_ARM;
		}
		float yaw = held.fists()
			? STANCE_YAW * (FIST_MOVE_YAW + (1.0F - FIST_MOVE_YAW) * Math.max(still, crouch)) + CROUCH_YAW * crouch
			: STANCE_YAW * Math.max(still, crouch) + CROUCH_YAW * crouch;
		if (held.draw() >= 0.0F && held.kind() != null) {
			// the draw: reach for it, sweep it out and round, settle into the stance
			boolean hip = held.kind() == Armed.Kind.ONE_HAND;
			float[] reach = hip ? DRAW_HIP : DRAW_SHOULDER, sweep = hip ? SWEEP_HIP : SWEEP_SHOULDER;
			float t = held.draw();
			float[] from, to;
			float k;
			if (t < DRAW_REACH) {
				from = reach;
				to = reach;
				k = 0.0F;
			} else if (t < 0.65F) {
				from = reach;
				to = sweep;
				k = smooth((t - DRAW_REACH) / (0.65F - DRAW_REACH));
			} else {
				from = sweep;
				to = main.clone();
				k = smooth((t - 0.65F) / 0.35F);
			}
			for (int i = 0; i < 3; i++) {
				main[i] = Mth.lerp(k, from[i], to[i]);
			}
			// the shoulders open as the blade comes out
			yaw *= smooth(t);
			bothHands = bothHands && t > 0.65F;
		}
		boolean dual = held.dual() && held.kind() == Armed.Kind.ONE_HAND;
		if (dual) {
			// a blade in each hand: the other arm carries its own as the weapon arm does, and the shoulders square up
			bothHands = true;
			other[0] = main[0] + DUAL_LOWER;
			other[1] = main[1];
			other[2] = main[2] + DUAL_WIDER;
			yaw *= DUAL_YAW;
		}
		if (held.cut() >= 0) {
			// a special cut: the weapon arm alone, the body turning with it
			float t = held.cutAt();
			bothHands = false;
			other[0] = 0.2F;
			other[2] = 0.3F;
			switch (held.cut()) {
				case Armed.CUT_WHEEL -> {
					float windUp = held.cutTicks() - WHEEL_SWEEP_TICKS;
					if (t < windUp) {
						float a = t * Mth.TWO_PI / WHEEL_CIRCLE_TICKS;
						float rise = smooth(t / 5.0F);
						main[0] = Mth.lerp(rise, main[0], WHEEL_HIGH[0] + Mth.cos(a) * WHEEL_RADIUS);
						main[1] = Mth.lerp(rise, main[1], WHEEL_HIGH[1] + Mth.sin(a) * WHEEL_RADIUS);
						main[2] = Mth.lerp(rise, main[2], WHEEL_HIGH[2]);
						yaw = -WHEEL_WIND * smooth(t / windUp);
					} else {
						float k = smooth((t - windUp) / (WHEEL_SWEEP_TICKS * 0.6F));
						for (int i = 0; i < 3; i++) {
							main[i] = Mth.lerp(k, WHEEL_FROM[i], WHEEL_TO[i]);
						}
						yaw = Mth.lerp(k, -WHEEL_WIND, WHEEL_WIND);
					}
				}
				case Armed.CUT_EIGHT -> {
					float a = t * Mth.TWO_PI / EIGHT_TICKS;
					main[0] = EIGHT_MID[0] + Mth.sin(2.0F * a) * EIGHT_RISE;
					main[1] = EIGHT_MID[1] + Mth.sin(a) * EIGHT_ACROSS;
					main[2] = EIGHT_MID[2];
					yaw = Mth.sin(a) * EIGHT_TURN;
				}
				case Armed.CUT_BOTH -> {
					// both blades: open wide, then across each other
					float k = smooth(t / (held.cutTicks() * 0.6F));
					for (int i = 0; i < 3; i++) {
						main[i] = Mth.lerp(k, BOTH_OPEN[i], BOTH_CROSS[i]);
					}
					bothHands = true;
					other[0] = main[0];
					other[1] = main[1];
					other[2] = main[2];
					yaw = 0.0F;
				}
				case Armed.CUT_MILL -> {
					// both hands on the shaft, one over the other, turning it
					float a = t * Mth.TWO_PI / MILL_TICKS;
					main[0] = MILL_MID[0] + Mth.sin(a) * MILL_SWING;
					main[1] = MILL_MID[1];
					main[2] = MILL_MID[2];
					bothHands = true;
					other[0] = MILL_MID[0] - Mth.sin(a) * MILL_SWING;
					other[1] = MILL_MID[1];
					other[2] = MILL_MID[2];
					yaw = 0.0F;
				}
				default -> {
					float back = held.cutTicks() - HURL_SNAP_TICKS;
					float k = t < back ? 0.0F : smooth((t - back) / (HURL_SNAP_TICKS * 0.5F));
					float reach = smooth(t / Math.max(1.0F, back));
					for (int i = 0; i < 3; i++) {
						main[i] = Mth.lerp(k, Mth.lerp(reach, main[i], HURL_BACK[i]), HURL_OUT[i]);
					}
					yaw = Mth.lerp(k, -HURL_TURN * reach, HURL_TURN);
				}
			}
		}
		float side = right ? 1.0F : -1.0F;
		int mainArm = right ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM, otherArm = right ? PoseBlend.LEFT_ARM : PoseBlend.RIGHT_ARM;
		f.set(mainArm, main[0], -side * main[1], side * main[2]);
		if (bothHands) {
			f.set(otherArm, other[0], side * other[1], -side * other[2]);
		} else if (held.kind() == Armed.Kind.ONE_HAND) {
			f.add(otherArm, other[0]);
			f.add(otherArm + 2, -side * other[2]);
		}
		// the weapon shoulder forward, the head still looking where it looks
		float lean = ((held.fists() ? FIST_LEAN : 0.0F) + RUN_LEAN * run) * (1.0F - crouch);
		f.set(PoseBlend.HIP_YAW, -side * yaw);
		f.add(PoseBlend.HEAD + 1, side * yaw);
		f.set(PoseBlend.HIP_ROLL, breath * BREATH_ROLL);
		f.set(PoseBlend.HIP_PITCH, lean);
		f.add(PoseBlend.HEAD, -lean);
		float set = held.cut() >= 0 ? 1.0F - crouch : still * (1.0F - crouch);
		f.set(PoseBlend.DROP, STANCE_DROP * set);
		f.add(right ? PoseBlend.RIGHT_LEG : PoseBlend.LEFT_LEG, -STANCE_STRIDE * set);
		f.add(right ? PoseBlend.LEFT_LEG : PoseBlend.RIGHT_LEG, STANCE_STRIDE * set);
		float spread = STANCE_SPREAD + (dual ? DUAL_SPREAD : 0.0F);
		f.add(PoseBlend.RIGHT_LEG + 2, spread * set);
		f.add(PoseBlend.LEFT_LEG + 2, -spread * set);
		track.apply(h, f);
	}

	/** Drive the shoulders from the same stride as the legs. A long weapon moves in both hands as a unit. */
	private static void runArms(HumanoidModel<?> h, HumanoidRenderState state, Run run) {
		float phase = state.walkAnimationPos * 0.6662F;
		float drive = Mth.cos(phase);
		float strength = smooth(Mth.clamp((state.walkAnimationSpeed - 0.2F) / 0.7F, 0.0F, 1.0F));
		float lift = Mth.sin(phase * 2.0F);
		boolean coupled = run.coupled();
		if (coupled) {
			float pitch = 0.14F * lift;
			float side = run.right() ? 1.0F : -1.0F;
			runArm(run.right() ? h.rightArm : h.leftArm, TWO_RUN[0] + pitch, -side * TWO_RUN[1], 0.0F, strength);
			runArm(run.right() ? h.leftArm : h.rightArm, TWO_RUN[3] + pitch, side * TWO_RUN[4], 0.0F, strength);
		} else {
			float arc = 0.88F + 0.08F * lift;
			runArm(h.rightArm, -0.18F - drive * arc, -0.12F, 0.16F + 0.06F * drive, strength);
			runArm(h.leftArm, -0.18F + drive * arc, 0.12F, -0.16F + 0.06F * drive, strength);
		}
		float twist = drive * strength * (coupled ? 0.09F : 0.18F);
		float lean = 0.13F * strength;
		PoseBlend.bend(h, lean, -twist, 0.0F, 0.0F, 0.0F);
		h.head.xRot -= lean;
		h.head.yRot += twist;
	}

	private static void runArm(net.minecraft.client.model.geom.ModelPart arm, float pitch, float yaw, float roll, float k) {
		arm.xRot = Mth.lerp(k, arm.xRot, pitch);
		arm.yRot = Mth.lerp(k, arm.yRot, yaw);
		arm.zRot = Mth.lerp(k, arm.zRot, roll);
	}

	/** {@code main} and {@code other} moved from {@code a} (null: as they stand) toward {@code b} by {@code t}: six angles, weapon arm then other arm. */
	private static void mix(float[] main, float[] other, float @Nullable [] a, float[] b, float t) {
		for (int i = 0; i < 3; i++) {
			main[i] = Mth.lerp(t, a == null ? main[i] : a[i], b[i]);
			other[i] = Mth.lerp(t, a == null ? other[i] : a[i + 3], b[i + 3]);
		}
	}

	private static float smooth(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}
}
