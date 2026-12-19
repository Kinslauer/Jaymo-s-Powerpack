package com.jaymospowers.client.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.Armory;
import com.jaymospowers.baubles.HandPlace;
import com.jaymospowers.boxing.BoxingGear;
import com.jaymospowers.boxing.OffhandPunch;
import com.jaymospowers.boxing.Wrists;
import com.jaymospowers.client.PoseTakeover;
import com.jaymospowers.client.power.wind.CombatAnimCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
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
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * (0.18.75) The Fang Gauntlets worn on the hands, not held: the base gauntlet (below) with three fang spikes running past
 * the knuckles, always out. Held in the main hand they're drawn on both arms (the off hand's only while it's empty) and
 * the held item is hidden, in third person ({@link Layer}, {@code FangGauntletsItemInHandLayerMixin}) and first person
 * ({@code FangGauntletsFirstPersonMixin}, {@link #firstPersonGuard}). A gauntlet in the off hand is worn on that arm,
 * its own piece whatever the main hand holds, and punches with a right click ({@code boxing/OffhandPunch}).
 * <p>
 * Idle, both arms are held up ahead in a fighting guard ({@link #applyModel}), laid over whatever animated the model (it's
 * in {@code ModelPoses}, and as each model is finally drawn), and a pose of ours, so Entity Model Features pauses for it
 * ({@code PoseTakeover}). While an attack swings, vanilla's or Better Combat's (their combo animations are untouched),
 * the guard lets go and they drive the arms; there is no custom swing. Only a gauntlet in the main hand brings the guard.
 * <p>
 * <b>The base gauntlet</b> (Andy, 2026-11-22: "reskin a copy, and use that base for all our gauntlet or fist weapons.
 * except the hidden blade"): every piece here is one shape, the sleeve round the fist of Gallant Gauntlets' gauntlet
 * (by Joshieman, CC BY-NC 4.0, https://modrinth.com/mod/gauntlets; credits and our changes in
 * {@code art/gallant_gauntlets/CREDITS.md}, the licence in {@code docs/licenses/}), its textures reskinned in our
 * colours by {@code tools/gauntlet_assets.py}. Each piece adds its own to it: the Fang Gauntlets' spikes, a cestus's
 * knuckle band, a bracer's guard over the wrist; boxing's Hand Wraps ({@link BoxingGear}) are it in bandage.
 * <p>
 * <b>Boxing's pieces</b> (Andy, 2026-12-18: "the bracers should look like a glove overhand like the hidden blade and you
 * should need two of them, one per hand"): one to a wrist ({@code boxing/Wrists}), each drawn only on the arm that wears
 * it, snug: a glove over the hand ({@code GLOVE_*}), a cestus's knuckle band on it, a bracer's cuff round the forearm the
 * hidden blade's size ({@code CUFF_*}). A player's boxing gear held is an item in the hand, not worn.
 * <p>
 * <b>Weapons worn over the fist</b> (Andy, 2026-12-18: "fighting knuckles and the rimeclaw are held like items, when they
 * should be animated overfist"; {@code boxing/OffhandPunch#overFist}): Kingdoms' fighting knuckles, the Rimeclaw and the
 * Glass Gauntlet stay weapons in the hand, but are drawn on the fist as the Fang Gauntlets are, the held item hidden,
 * with the same guard. Knuckles are a pair (on both fists while the off hand is empty, as the Fang Gauntlets); the
 * Rimeclaw and the Glass Gauntlet are one piece, on the hand that holds it. Knuckles are a bar over the bare fingers with
 * a ridge of studs ({@code KNUCKLE_BAR_*}); the Rimeclaw a frosted gauntlet with a strap, three ice claws and an ice thumb
 * claw ({@code RIME_*}); the Glass Gauntlet the base gauntlet in volcanic glass, with the Fang Gauntlets' claws out or
 * none with its hand open. Everyone's, NPCs' too (any humanoid body, the MCA look included).
 */
public final class FangGauntletsClient {
	// ===== the knobs ================================================================================================
	/**
	 * The base gauntlet's sleeve (Gallant's 4x6x4, round the fist): from this far down the arm (pixels below the shoulder
	 * pivot) to the hand's end at 10, and this far proud of the arm: clear of a skin's sleeve layer (a quarter pixel proud
	 * itself), which it would sink into, so it showed in patches.
	 */
	static final float SLEEVE_TOP = 4.0F, SLEEVE_GROW = 0.55F;
	/**
	 * The Fang Gauntlets' spikes: from this far down to their tips (the hand ends at 10), the outer two a little shorter;
	 * this wide, this thick, this far apart, and their inner face this far out from the arm's middle (on the sleeve).
	 */
	static final float CLAW_TOP = 8.8F, CLAW_TIP = 15.5F, CLAW_SIDE_SHORTER = 1.0F, CLAW_WIDTH = 0.8F, CLAW_THICK = 0.5F, CLAW_GAP = 1.25F,
		CLAW_OUT = 2.45F;
	/** The middle of a wide arm, and of a slim one, off the shoulder pivot (pixels, toward the body's outside). */
	static final float WIDE_ARM_MIDDLE = 1.0F, SLIM_ARM_MIDDLE = 0.5F;
	/** The guard: the arm raised ahead this far (radians, 0 hanging, -pi/2 straight out), plus this share of where you look; turned in this far; this much of the walk's arm swing kept; the extra when crouched. */
	static final float GUARD_PITCH = -1.3F, GUARD_LOOK = 0.5F, GUARD_IN = 0.35F, GUARD_SWAY = 0.2F, GUARD_CROUCH = 0.4F;
	/** First person: the arm moved in toward the middle of the view, up and forward (blocks), then turned about the shoulder: raised, turned in, tipped (degrees). */
	static final float FIRST_IN = 0.16F, FIRST_UP = 0.1F, FIRST_FORWARD = 0.05F, FIRST_RAISE = 12.0F, FIRST_TURN = 10.0F, FIRST_TIP = 4.0F;
	/** First person: the shoulder the arm turns about (right arm; x right, y up, z toward you), and how far below the view the empty off hand starts. */
	static final float FIRST_SHOULDER_X = 0.75F, FIRST_SHOULDER_Y = -0.85F, FIRST_ENTRY_DROP = 0.6F;
	/** The gear is shaped for a 4 pixel arm: on a slim one (3 pixels) it is this much narrower across, to sit as close. */
	static final float SLIM_GEAR = 0.8F;
	/** A cestus's band over the knuckles: from this far down, and this far proud. */
	static final float KNUCKLE_TOP = 9.0F, KNUCKLE_GROW = 0.6F;
	/**
	 * Boxing's pieces, worn one to a hand and snug (Andy, 2026-12-18: "like a glove overhand like the hidden blade"):
	 * a glove over the hand from this far down to the hand's end (10), this far proud (clear of a skin's sleeve layer);
	 * a bracer's cuff round the forearm the hidden blade's size (Kingdoms' {@code HiddenBladeClient}: from this far down,
	 * this tall, this far out round the arm and this far proud of that).
	 */
	static final float GLOVE_TOP = 7.0F, GLOVE_GROW = 0.35F;
	static final float CUFF_TOP = 5.5F, CUFF_HEIGHT = 3.0F, CUFF_HALF = 2.5F, CUFF_GROW = 0.4F;
	/**
	 * Fighting knuckles over a bare fist: a band round the fingers from this far down to the hand's end (10), this far
	 * proud; the bar across the knuckles on the fist's end, its bottom this far down, this far proud; the ridge's four
	 * studs on the bar, this far in from its ends along the fist and this far apart.
	 */
	static final float KNUCKLE_BAND_TOP = 8.0F, KNUCKLE_BAND_GROW = 0.45F, KNUCKLE_BAR_TOP = 9.6F, KNUCKLE_BAR_GROW = 0.15F,
		KNUCKLE_STUD_START = -2.3F, KNUCKLE_STUD_GAP = 1.2F;
	/**
	 * The Rimeclaw: the frosted gauntlet from this far down to the hand's end, this far proud; the strap this far down,
	 * this far proud; its ice claws from this far down to their tips (the outer two a little shorter), this wide, thick
	 * and apart, their inner face this far out from the arm's middle; and the thumb claw, this long, out of the front.
	 */
	static final float RIME_TOP = 5.0F, RIME_GROW = 0.6F, RIME_STRAP_TOP = 5.6F, RIME_STRAP_GROW = 0.8F, RIME_CLAW_TOP = 8.5F,
		RIME_CLAW_TIP = 15.0F, RIME_CLAW_WIDTH = 0.9F, RIME_CLAW_THICK = 0.7F, RIME_CLAW_GAP = 1.3F, RIME_CLAW_OUT = 2.5F,
		RIME_THUMB_TOP = 8.0F, RIME_THUMB_LENGTH = 3.5F;
	// ================================================================================================================

	/** Bits on a render state: the right arm wears a gauntlet, the left does, and (4) they're in the guard (no attack swinging). */
	private static final int RIGHT = 1, LEFT = 2, GUARD = 4;
	/** More bits: a gauntlet is held, or the arms are up with a worn one; and the arms whose hand holds nothing else (the guard is theirs). */
	private static final int IN_HAND = 8, FREE_RIGHT = 16, FREE_LEFT = 32;
	/** And: not a player, so boxing's gear held is worn (a player straps it on a wrist; held it is an item like any other). */
	private static final int HOLDS_WORN = 64;
	public static final RenderStateDataKey<Integer> KEY = RenderStateDataKey.create(() -> "jaymospowers:fang_gauntlets");
	/** What is worn under fighting knuckles held (a wrist's boxing piece), each arm's kind at {@link #RIGHT_SHIFT} and {@link #LEFT_SHIFT}. */
	private static final RenderStateDataKey<Integer> UNDER = RenderStateDataKey.create(() -> "jaymospowers:fist_under");

	/** The Fang Gauntlets' shapes: the spikes are on the back of the hand, so one for each arm. */
	private static ModelPart rightFangs, leftFangs;
	/** The other shapes (the same on either arm): the base gauntlet's sleeve alone; boxing's glove alone, with a cestus's knuckle band, with a bracer's cuff. */
	private static ModelPart sleeve, glove, cestus, bracer;
	/** Fighting knuckles' kind (one per material, {@code OffhandPunch.knuckles}), the Rimeclaw's, the Glass Gauntlet's claws out and open. */
	private static final int KNUCKLES = BoxingGear.WORN.length + 2, RIMECLAW = KNUCKLES + 5, GLASS_CLAWS = RIMECLAW + 1, GLASS_OPEN = GLASS_CLAWS + 1;
	/** The shapes of the weapons worn over the fist: knuckles, and the Rimeclaw on either arm (the thumb is on the inside). */
	private static ModelPart knuckles, rightRime, leftRime;
	/**
	 * Each kind's texture, by {@link #wornKind} less one: the Fang Gauntlets, then boxing's gear by {@link BoxingGear#wornIndex},
	 * then the weapons worn over the fist.
	 */
	private static final Identifier[] TEXTURES = new Identifier[GLASS_OPEN];
	/** On a render state, above the arm bits: the kind ({@link #wornKind}) on the right arm, and on the left. */
	private static final int RIGHT_SHIFT = 8, LEFT_SHIFT = 16, KIND_MASK = 0xFF;

	private FangGauntletsClient() {
	}

	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			// (players' bodies, and every humanoid NPC's: MCA's villagers are a humanoid model too)
			if (renderer instanceof AvatarRenderer<?> || renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(layer(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> layer(net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	/** Whether {@code stack} is worn on the hands when held: the Fang Gauntlets, boxing's fist gear, or a weapon worn over the fist. */
	public static boolean isGauntlets(ItemStack stack) {
		return wornKind(stack) != 0;
	}

	/**
	 * Which piece {@code stack} is worn as: 0 not worn, 1 the Fang Gauntlets, boxing's gear (its {@link BoxingGear#wornIndex}
	 * plus two), then the weapons worn over the fist ({@link #KNUCKLES} on).
	 */
	private static int wornKind(ItemStack stack) {
		if (Armory.FANG_GAUNTLETS != null && stack.is(Armory.FANG_GAUNTLETS)) {
			return 1;
		}
		int boxing = BoxingGear.wornIndex(stack);
		if (boxing >= 0) {
			return boxing + 2;
		}
		int knuckle = OffhandPunch.knuckles(stack);
		if (knuckle >= 0) {
			return KNUCKLES + knuckle;
		}
		if (com.jaymospowers.power.arsenal.GlassGauntlet.is(stack)) {
			return com.jaymospowers.power.arsenal.GlassGauntlet.fight(stack) ? GLASS_CLAWS : GLASS_OPEN;
		}
		return com.jaymospowers.power.arsenal.GlassGauntlet.clawed(stack) ? RIMECLAW : 0;
	}

	/** The kind a piece held in the main hand puts on an empty off hand too: a pair's (not the Rimeclaw's or the Glass Gauntlet's, one piece each). */
	private static int pairKind(ItemStack main, int kind) {
		return OffhandPunch.oneHand(main) ? 0 : kind;
	}

	/** The kinds worn on the main hand's arm and the off hand's: the off hand's own piece, else a pair in the main hand while it's empty. */
	private static int[] kinds(ItemStack main, ItemStack off) {
		int mainKind = wornKind(main), offKind = wornKind(off);
		return new int[] {mainKind, offKind == 0 && off.isEmpty() ? pairKind(main, mainKind) : offKind};
	}

	/**
	 * A player's held gauntlets on the main hand's arm and the off hand's (a pair in the main hand on both while the off is
	 * empty): the Fang Gauntlets and the weapons worn over the fist, as boxing's gear held is an item like any other.
	 */
	private static int[] heldKinds(Player player) {
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		int mainHeld = OffhandPunch.wornHeld(player, main) ? wornKind(main) : 0;
		return new int[] {mainHeld, OffhandPunch.wornHeld(player, off) ? wornKind(off) : off.isEmpty() ? pairKind(main, mainHeld) : 0};
	}

	/**
	 * The kinds drawn on the main hand's arm and the off hand's: a gauntlet held, else (seen) what that wrist wears
	 * (boxing's piece, only on its own arm: {@code boxing/Wrists}), else a fist weapon worn on both hands. Then, on each,
	 * what is worn under fighting knuckles held there (0 if none).
	 */
	private static int[] kinds(Player player) {
		int[] held = heldKinds(player);
		int mainWorn = 0, offWorn = 0;
		if (!HandPlace.hidden(player) && !HandPlace.covered(player)) {
			if (Wrists.any(player)) {
				mainWorn = wornKind(Wrists.get(player, Wrists.MAIN));
				offWorn = wornKind(Wrists.get(player, Wrists.OFF));
			} else {
				mainWorn = offWorn = wornKind(HandPlace.fists(player));
			}
		}
		// (fighting knuckles held leave the hand bare under them: what that wrist wears is drawn under them, UNDER)
		return new int[] {held[0] != 0 ? held[0] : mainWorn, held[1] != 0 ? held[1] : offWorn,
			knuckle(held[0]) ? mainWorn : 0, knuckle(held[1]) ? offWorn : 0};
	}

	/** Whether {@code kind} is fighting knuckles' (a bar over the bare fingers, drawn over whatever that hand wears). */
	private static boolean knuckle(int kind) {
		return kind >= KNUCKLES && kind < RIMECLAW;
	}

	/** Whether the arms are up in the guard: a gauntlet in the main hand, or one worn over an empty hand by a boxer or with the guard raised. */
	private static boolean up(Player player) {
		if (!com.jaymospowers.combat.CombatStance.on(player) && !player.isUsingItem()) {
			// (out of combat mode the arms hang: no stance)
			return false;
		}
		if (OffhandPunch.wornHeld(player, player.getMainHandItem()) || player.getMainHandItem().isEmpty() && !HandPlace.hidden(player)
			&& !HandPlace.covered(player) && isGauntlets(HandPlace.guardFists(player))
			&& (com.jaymospowers.boxing.Boxing.style(player) != null || player.isUsingItem())) {
			return true;
		}
		// (Andy, 2026-12-10: "punches were not animated") a bare-fisted boxer, with no gear since styles stopped needing it:
		// without this their first-person arms were the plain fists guard, which never throws the style's punches. With no
		// style too (2026-12-18): their plain punches are the boxer's, jab and cross off both hands (Boxing.plainThrow)
		return player.getMainHandItem().isEmpty() && com.jaymospowers.boxing.Boxing.fists(player);
	}

	/** From the avatar renderer's extractRenderState: which arms wear a gauntlet, which one, and whether they're in the guard. */
	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		// (a boxer's style, punch, evade and tiredness ride along: boxing/BoxingPoses)
		com.jaymospowers.client.boxing.BoxingPoses.extract(entity, state, partialTicks);
		com.jaymospowers.client.baubles.HandFit.extract(entity, state);
		int[] kinds = entity instanceof Player player ? kinds(player) : kinds(entity.getMainHandItem(), entity.getOffhandItem());
		boolean up = entity instanceof Player player ? up(player) : kinds[0] != 0;
		extract(entity, state, kinds, up);
	}

	/**
	 * From every living renderer's extractRenderState, for an NPC's humanoid body (a player's is the avatar renderer's,
	 * {@link #extract}): the pieces on its hands. Its stance is its own ({@code combat/ArmedPose}'s fists for a fight).
	 */
	public static void extractNpc(LivingEntity entity, LivingEntityRenderState state) {
		if (entity instanceof Avatar || !(state instanceof HumanoidRenderState)) {
			return;
		}
		int[] kinds = kinds(entity.getMainHandItem(), entity.getOffhandItem());
		extract(entity, state, kinds, false);
	}

	private static void extract(LivingEntity entity, LivingEntityRenderState state, int[] kinds, boolean up) {
		if (kinds[0] == 0 && kinds[1] == 0) {
			state.setData(KEY, null);
			state.setData(UNDER, null);
			return;
		}
		boolean mainRight = entity.getMainArm() == HumanoidArm.RIGHT;
		int right = mainRight ? kinds[0] : kinds[1], left = mainRight ? kinds[1] : kinds[0];
		int bits = (right != 0 ? RIGHT : 0) | (left != 0 ? LEFT : 0);
		ItemStack main = entity.getMainHandItem(), off = entity.getOffhandItem();
		boolean mainFree = main.isEmpty() || OffhandPunch.wornHeld(entity, main), offFree = off.isEmpty() || OffhandPunch.wornHeld(entity, off);
		bits |= ((mainRight ? mainFree : offFree) ? FREE_RIGHT : 0) | ((mainRight ? offFree : mainFree) ? FREE_LEFT : 0);
		boolean swinging = state instanceof ArmedEntityRenderState armed && armed.currentSwing != null && armed.swingAnimation > 0.0F;
		if (up || OffhandPunch.wornHeld(entity, main) || OffhandPunch.wornHeld(entity, off)) {
			bits |= IN_HAND;
		}
		if (!(entity instanceof Player)) {
			bits |= HOLDS_WORN;
		}
		if (up && !swinging && CombatAnimCompat.attack(entity) == null && (!entity.isUsingItem() || entity.getMainHandItem().isEmpty() && entity.getUsedItemHand() == InteractionHand.MAIN_HAND)) {
			bits |= GUARD;
		}
		state.setData(KEY, bits | right << RIGHT_SHIFT | left << LEFT_SHIFT);
		int underRight = kinds.length < 4 ? 0 : mainRight ? kinds[2] : kinds[3], underLeft = kinds.length < 4 ? 0 : mainRight ? kinds[3] : kinds[2];
		state.setData(UNDER, underRight == 0 && underLeft == 0 ? null : underRight << RIGHT_SHIFT | underLeft << LEFT_SHIFT);
	}

	/** Whether the guard is on this state (for PoseTakeover: Entity Model Features pauses so it holds). */
	public static boolean guarding(AvatarRenderState state) {
		Integer bits = state.getData(KEY);
		return bits != null && (bits & GUARD) != 0;
	}

	/** Whether this state holds gauntlets, or has worn ones up (a pair only worn leaves the arms alone; PoseTakeover pauses Entity Model Features for it). */
	public static boolean worn(AvatarRenderState state) {
		Integer bits = state.getData(KEY);
		return bits != null && (bits & IN_HAND) != 0;
	}

	/** Whether the arm {@code arm} wears a gauntlet on this state. */
	public static boolean wornOn(EntityRenderState state, HumanoidArm arm) {
		Integer bits = state.getData(KEY);
		return bits != null && (bits & (arm == HumanoidArm.RIGHT ? RIGHT : LEFT)) != 0;
	}

	/**
	 * Whether {@code stack}, held on the arm {@code arm} of this state, is worn there rather than held, so isn't drawn in
	 * the hand: the Fang Gauntlets and the weapons worn over the fist, and boxing's gear held by someone who isn't a player.
	 */
	public static boolean heldIsWorn(EntityRenderState state, HumanoidArm arm, ItemStack stack) {
		Integer bits = state.getData(KEY);
		return wornOn(state, arm) && (Armory.FANG_GAUNTLETS != null && stack.is(Armory.FANG_GAUNTLETS) || OffhandPunch.overFist(stack)
			|| bits != null && (bits & HOLDS_WORN) != 0 && isGauntlets(stack));
	}

	/**
	 * Right after a player's model is animated (for the layers, and as each model is drawn): each gauntlet arm comes up
	 * into the guard ahead of you, still but for the walk. Not mid-attack: then the swing's own animation has the arms.
	 */
	public static void applyModel(Model<?> m, Object s) {
		if (m instanceof HumanoidModel<?> boxer && s instanceof AvatarRenderState boxing && com.jaymospowers.client.boxing.BoxingPoses.apply(boxer, boxing)) {
			// fist gear with a style: the style's own stance, block, punch and evade in place of the plain guard
			return;
		}
		if (!(m instanceof HumanoidModel<?> model) || !(s instanceof AvatarRenderState state) || !guarding(state)) {
			return;
		}
		if (state.isFallFlying || state.swimAmount > 0.0F || state.isVisuallySwimming || state.isPassenger || CombatAnimCompat.firstPersonPass(state)
			|| PoseTakeover.posedOtherwise(state) || state.getData(com.jaymospowers.client.wounds.WoundNursePose.KEY) != null) {
			return;
		}
		int bits = state.getData(KEY);
		float look = Mth.clamp(state.xRot * Mth.DEG_TO_RAD, -0.8F, 0.6F);
		float turn = Mth.clamp(state.yRot * Mth.DEG_TO_RAD, -0.5F, 0.5F) * 0.5F;
		for (int side = 0; side < 2; side++) {
			boolean right = side == 0;
			if ((bits & (right ? FREE_RIGHT : FREE_LEFT)) == 0) {
				// (a hand holding something else keeps it as it is; an empty one comes up as a fist beside a one-handed
				// piece, the Rimeclaw or the Glass Gauntlet, as beside a pair)
				continue;
			}
			ModelPart arm = right ? model.rightArm : model.leftArm;
			// still but for the walk: vanilla's own arm swing, scaled down, and none of the idle bob
			float walk = Mth.cos(state.walkAnimationPos * 0.6662F + (right ? (float) Math.PI : 0.0F)) * state.walkAnimationSpeed / Math.max(state.speedValue, 0.001F);
			arm.xRot = GUARD_PITCH + look * GUARD_LOOK + walk * GUARD_SWAY + (state.isCrouching ? GUARD_CROUCH : 0.0F);
			arm.yRot = (right ? -GUARD_IN : GUARD_IN) + turn;
			arm.zRot = 0.0F;
		}
	}

	/**
	 * First person, before the game draws your bare arm for {@code hand}: with a gauntlet in the main hand, moves the arm
	 * into the guard and returns true. Not while a swing runs ({@code attack} above 0, or a Better Combat animation): then
	 * the arm is left to the swing, drawn bare where the game puts it. A boxer's arms stay in the guard through a punch,
	 * and the one that throws it goes out from there ({@code BoxingPoses.firstPerson}). A gauntlet only in the off hand
	 * brings no guard: that arm is drawn where the game puts an empty hand.
	 */
	public static boolean firstPersonGuard(PoseStack poseStack, AvatarRenderState avatar, InteractionHand hand, float attack, float inverseArmHeight) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || avatar.id != player.getId() || !up(player)) {
			return false;
		}
		boolean main = hand == InteractionHand.MAIN_HAND;
		boolean right = (main ? avatar.mainArm : avatar.mainArm.getOpposite()) == HumanoidArm.RIGHT;
		float side = right ? 1.0F : -1.0F;
		// a boxer's punch is their own: the arm that throws it goes out from the guard (a jab from the lead hand, a
		// cross from the rear), and the game's swing is left out
		float[] punch = com.jaymospowers.client.boxing.BoxingPoses.firstPerson(avatar, right);
		if (punch == null && (attack > 0.0F || CombatAnimCompat.attack(player) != null)) {
			return false;
		}
		if (punch != null) {
			poseStack.translate(-side * punch[1], punch[2], -punch[0]);
		}
		// the empty off hand isn't drawn by the game: it rises in with the swap of the main hand's height
		float drop = main ? 0.0F : Mth.clamp(inverseArmHeight, 0.0F, 1.0F) * FIRST_ENTRY_DROP;
		poseStack.translate(-side * FIRST_IN, FIRST_UP - drop, -FIRST_FORWARD);
		poseStack.translate(side * FIRST_SHOULDER_X, FIRST_SHOULDER_Y, 0.0F);
		poseStack.rotateDegrees(Axis.XP, FIRST_RAISE);
		poseStack.rotateDegrees(Axis.YP, side * FIRST_TURN);
		poseStack.rotateDegrees(Axis.ZP, side * FIRST_TIP);
		poseStack.translate(-side * FIRST_SHOULDER_X, -FIRST_SHOULDER_Y, 0.0F);
		// (raised with the guard key: the line's boxing guard, the Arrow Slit's high, the Long Guard's middle, the Bastion's low)
		com.jaymospowers.client.combat.FirstPersonCombatStance.lineGuard(player, right, side, poseStack);
		return true;
	}

	/** Whether your own hand {@code hand}, showing {@code shown}, wears a gauntlet in first person. */
	public static boolean wornInHand(InteractionHand hand, ItemStack shown) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return false;
		}
		int[] kinds = heldKinds(player);
		if (shown.isEmpty() && kinds[0] == 0 && player.getMainHandItem().isEmpty()) {
			// (worn over empty hands: both arms are drawn while they are up)
			return up(player);
		}
		if (hand == InteractionHand.OFF_HAND && shown.isEmpty()) {
			// (out of the stance an empty off hand isn't drawn: it stood at the screen's edge; in it, it comes up as a fist,
			// bare beside a one-handed piece, the Rimeclaw or the Glass Gauntlet)
			return up(player);
		}
		return hand == InteractionHand.MAIN_HAND ? kinds[0] != 0 && OffhandPunch.wornHeld(player, shown)
			: kinds[1] != 0 && (shown.isEmpty() || OffhandPunch.wornHeld(player, shown));
	}

	/** The shapes and textures, made once. */
	private static void build() {
		if (sleeve != null) {
			return;
		}
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		float sleeveHeight = 10.0F - SLEEVE_TOP;
		CubeDeformation grow = new CubeDeformation(SLEEVE_GROW);
		// about the arm's middle; the right arm's back of hand faces -x (out from the body)
		CubeListBuilder right = CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, SLEEVE_TOP, -2.0F, 4.0F, sleeveHeight, 4.0F, grow);
		CubeListBuilder left = CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, SLEEVE_TOP, -2.0F, 4.0F, sleeveHeight, 4.0F, grow);
		float[] tips = {CLAW_TIP - CLAW_SIDE_SHORTER, CLAW_TIP, CLAW_TIP - CLAW_SIDE_SHORTER};
		for (int claw = 0; claw < 3; claw++) {
			float z = (claw - 1) * CLAW_GAP - CLAW_WIDTH / 2.0F;
			right.texOffs(32 + claw * 8, 0).addBox(-CLAW_OUT - CLAW_THICK, CLAW_TOP, z, CLAW_THICK, tips[claw] - CLAW_TOP, CLAW_WIDTH);
			left.texOffs(32 + claw * 8, 0).mirror().addBox(CLAW_OUT, CLAW_TOP, z, CLAW_THICK, tips[claw] - CLAW_TOP, CLAW_WIDTH).mirror(false);
		}
		root.addOrReplaceChild("right_fangs", right, PartPose.ZERO);
		root.addOrReplaceChild("left_fangs", left, PartPose.ZERO);
		root.addOrReplaceChild("sleeve", CubeListBuilder.create()
			.texOffs(0, 0).addBox(-2.0F, SLEEVE_TOP, -2.0F, 4.0F, sleeveHeight, 4.0F, grow), PartPose.ZERO);
		// boxing's pieces: the snug glove, alone (Hand Wraps), with the cestus's knuckle band, with the bracer's cuff
		float gloveHeight = 10.0F - GLOVE_TOP;
		CubeDeformation snug = new CubeDeformation(GLOVE_GROW);
		root.addOrReplaceChild("glove", CubeListBuilder.create()
			.texOffs(32, 12).addBox(-2.0F, GLOVE_TOP, -2.0F, 4.0F, gloveHeight, 4.0F, snug), PartPose.ZERO);
		root.addOrReplaceChild("cestus", CubeListBuilder.create()
			.texOffs(32, 12).addBox(-2.0F, GLOVE_TOP, -2.0F, 4.0F, gloveHeight, 4.0F, snug)
			.texOffs(0, 12).addBox(-2.0F, KNUCKLE_TOP, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(KNUCKLE_GROW)), PartPose.ZERO);
		root.addOrReplaceChild("bracer", CubeListBuilder.create()
			.texOffs(32, 12).addBox(-2.0F, GLOVE_TOP, -2.0F, 4.0F, gloveHeight, 4.0F, snug)
			.texOffs(0, 18).addBox(-CUFF_HALF, CUFF_TOP, -CUFF_HALF, CUFF_HALF * 2.0F, CUFF_HEIGHT, CUFF_HALF * 2.0F, new CubeDeformation(CUFF_GROW)),
			PartPose.ZERO);
		// the weapons worn over the fist: knuckles (a band round the fingers, the bar over the knuckles, its ridge of studs)
		CubeListBuilder knuckle = CubeListBuilder.create()
			.texOffs(0, 0).addBox(-2.0F, KNUCKLE_BAND_TOP, -2.0F, 4.0F, 2.0F, 4.0F, new CubeDeformation(KNUCKLE_BAND_GROW))
			.texOffs(0, 8).addBox(-1.0F, KNUCKLE_BAR_TOP, -2.5F, 2.0F, 1.0F, 5.0F, new CubeDeformation(KNUCKLE_BAR_GROW));
		for (int stud = 0; stud < 4; stud++) {
			knuckle.texOffs(0, 16).addBox(-0.5F, KNUCKLE_BAR_TOP + 1.0F, KNUCKLE_STUD_START + stud * KNUCKLE_STUD_GAP, 1.0F, 1.0F, 1.0F,
				new CubeDeformation(-0.1F));
		}
		root.addOrReplaceChild("knuckles", knuckle, PartPose.ZERO);
		// the Rimeclaw: the frosted gauntlet, its strap, three ice claws past the knuckles on the back of the hand (-x on the
		// right arm), and the thumb's claw out of the front, on the inside
		for (int side = 0; side < 2; side++) {
			boolean onRight = side == 0;
			CubeListBuilder rime = CubeListBuilder.create()
				.texOffs(0, 0).addBox(-2.0F, RIME_TOP, -2.0F, 4.0F, 10.0F - RIME_TOP, 4.0F, new CubeDeformation(RIME_GROW))
				.texOffs(0, 10).addBox(-2.0F, RIME_STRAP_TOP, -2.0F, 4.0F, 1.0F, 4.0F, new CubeDeformation(RIME_STRAP_GROW));
			float[] rimeTips = {RIME_CLAW_TIP - CLAW_SIDE_SHORTER, RIME_CLAW_TIP, RIME_CLAW_TIP - CLAW_SIDE_SHORTER};
			for (int claw = 0; claw < 3; claw++) {
				float z = (claw - 1) * RIME_CLAW_GAP - RIME_CLAW_WIDTH / 2.0F;
				float x = onRight ? -RIME_CLAW_OUT - RIME_CLAW_THICK : RIME_CLAW_OUT;
				rime.texOffs(32 + claw * 8, 0).mirror(!onRight).addBox(x, RIME_CLAW_TOP, z, RIME_CLAW_THICK, rimeTips[claw] - RIME_CLAW_TOP, RIME_CLAW_WIDTH)
					.mirror(false);
			}
			float thumbX = onRight ? 0.6F : -0.6F - RIME_CLAW_WIDTH;
			rime.texOffs(32, 12).addBox(thumbX, RIME_THUMB_TOP, -2.0F - RIME_GROW - RIME_CLAW_THICK, RIME_CLAW_WIDTH, RIME_THUMB_LENGTH, RIME_CLAW_THICK);
			root.addOrReplaceChild(onRight ? "right_rime" : "left_rime", rime, PartPose.ZERO);
		}
		ModelPart baked = LayerDefinition.create(mesh, 64, 32).bakeRoot();
		rightFangs = baked.getChild("right_fangs");
		leftFangs = baked.getChild("left_fangs");
		sleeve = baked.getChild("sleeve");
		glove = baked.getChild("glove");
		cestus = baked.getChild("cestus");
		bracer = baked.getChild("bracer");
		knuckles = baked.getChild("knuckles");
		rightRime = baked.getChild("right_rime");
		leftRime = baked.getChild("left_rime");
		TEXTURES[0] = JaymosPowers.id("textures/entity/fang_gauntlets.png");
		for (int i = 0; i < BoxingGear.WORN.length; i++) {
			TEXTURES[i + 1] = JaymosPowers.id("textures/entity/boxing/" + BoxingGear.WORN[i] + ".png");
		}
		String[] metals = {"wooden", "stone", "iron", "steel", "netherite"};
		for (int i = 0; i < metals.length; i++) {
			TEXTURES[KNUCKLES + i - 1] = JaymosPowers.id("textures/entity/fist_weapons/" + metals[i] + "_knuckles.png");
		}
		TEXTURES[RIMECLAW - 1] = JaymosPowers.id("textures/entity/fist_weapons/rimeclaw.png");
		TEXTURES[GLASS_CLAWS - 1] = TEXTURES[GLASS_OPEN - 1] = JaymosPowers.id("textures/entity/glass_gauntlet.png");
	}

	/** One piece of {@code kind} ({@link #wornKind}), on the arm the pose stack is at (its pivot). */
	private static void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, boolean right, boolean slim, int kind, float fold,
		boolean across, @Nullable AvatarRenderState fit) {
		if (kind <= 0 || kind > TEXTURES.length) {
			return;
		}
		build();
		poseStack.pushPose();
		float middle = slim ? SLIM_ARM_MIDDLE : WIDE_ARM_MIDDLE;
		poseStack.translate((right ? -middle : middle) / 16.0F, 0.0F, 0.0F);
		if (fold != 0.0F) {
			// a boxer's elbow is bent (boxing/BoxingPoses): the gear turns with the forearm, about the elbow
			float elbow = com.jaymospowers.client.boxing.BoxingPoses.ELBOW / 16.0F;
			poseStack.translate(0.0F, elbow, 0.0F);
			poseStack.rotateDegrees(across ? Axis.ZP : Axis.XP, fold * Mth.RAD_TO_DEG);
			poseStack.translate(0.0F, -elbow, 0.0F);
		}
		if (fit != null) {
			com.jaymospowers.client.baubles.HandFit.apply(poseStack, fit);
		}
		if (slim) {
			poseStack.scale(SLIM_GEAR, 1.0F, 1.0F);
		}
		ModelPart part;
		if (kind == 1 || kind == GLASS_CLAWS) {
			// (the Glass Gauntlet's claws are the Fang Gauntlets' shape in glass; open-handed it is the base sleeve alone)
			part = right ? rightFangs : leftFangs;
		} else if (kind == GLASS_OPEN) {
			part = sleeve;
		} else if (kind == RIMECLAW) {
			part = right ? rightRime : leftRime;
		} else if (kind >= KNUCKLES) {
			part = knuckles;
		} else {
			String shape = BoxingGear.WORN[kind - 2];
			part = shape.endsWith("bracers") ? bracer : shape.endsWith("cestus") ? cestus : glove;
		}
		collector.submitModelPart(part, poseStack, RenderTypes.entityCutout(TEXTURES[kind - 1]), light, OverlayTexture.NO_OVERLAY, null);
		poseStack.popPose();
	}

	/** First person: after the game draws your own arm, your gauntlet on it. */
	public static void firstPersonHand(PoseStack poseStack, SubmitNodeCollector collector, int light, ModelPart arm, PlayerModel source) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return;
		}
		int[] kinds = kinds(player);
		boolean right = arm == source.rightArm;
		boolean mainArm = right == (player.getMainArm() == HumanoidArm.RIGHT);
		int kind = kinds[mainArm ? 0 : 1];
		if (kind == 0) {
			return;
		}
		poseStack.pushPose();
		arm.translateAndRotate(poseStack);
		// (the arm as it's drawn: MCA's villager arm, when it draws your hand, is wide whatever your skin)
		boolean slim = com.jaymospowers.client.BodyFit.slimHand(player, arm, right);
		submit(poseStack, collector, light, right, slim, kinds[mainArm ? 2 : 3], 0.0F, false, null);
		submit(poseStack, collector, light, right, slim, kind, 0.0F, false, null);
		poseStack.popPose();
	}

	/** Draws the gauntlets on the hands as the arms are posed now. */
	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			@Nullable Integer bits = state.getData(KEY);
			if (bits == null || state.isInvisible) {
				return;
			}
			HumanoidModel<S> body = this.getParentModel();
			AvatarRenderState avatar = state instanceof AvatarRenderState player ? player : null;
			// (a player's arm as it's drawn: MCA's look is wide whatever the skin)
			boolean slim = avatar != null && com.jaymospowers.client.BodyFit.slim(body, avatar);
			for (int side = 0; side < 2; side++) {
				boolean right = side == 0;
				ModelPart arm = right ? body.rightArm : body.leftArm;
				if ((bits & (right ? RIGHT : LEFT)) == 0 || !arm.visible) {
					continue;
				}
				poseStack.pushPose();
				body.root().translateAndRotate(poseStack);
				arm.translateAndRotate(poseStack);
				com.jaymospowers.client.boxing.BoxingPoses.Bends bends = state.getData(com.jaymospowers.client.boxing.BoxingPoses.BENDS);
				float fold = bends == null ? 0.0F : right ? bends.right() : bends.left();
				boolean across = bends != null && (right ? bends.rightAcross() : bends.leftAcross());
				int kind = bits >> (right ? RIGHT_SHIFT : LEFT_SHIFT) & KIND_MASK;
				Integer under = state.getData(UNDER);
				if (under != null) {
					FangGauntletsClient.submit(poseStack, collector, lightCoords, right, slim, under >> (right ? RIGHT_SHIFT : LEFT_SHIFT) & KIND_MASK, fold,
						across, avatar);
				}
				FangGauntletsClient.submit(poseStack, collector, lightCoords, right, slim, kind, fold, across, avatar);
				poseStack.popPose();
			}
		}
	}
}
