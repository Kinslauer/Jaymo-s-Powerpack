package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.client.power.ember.EmberKindleClient;
import com.jaymospowers.client.power.heritage.HeritageMovesClient;
import com.jaymospowers.core.Powers;
import com.jaymospowers.power.ember.EmberKindle;
import com.jaymospowers.power.heritage.HeritageMoves;
import com.jaymospowers.power.zfighter.RaceMoves;
import com.jaymospowers.power.zfighter.ZFighterCombo;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import com.jaymospowers.power.zfighter.ZFighterPower;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * (0.11.101) The races' left-mouse holds ({@link RaceMoves}): bare-handed, not at a block. A Verdant's stretch punch goes
 * off after {@link #STRETCH_HOLD} ticks, asked for again every {@link RaceMoves#STRETCH_EVERY} while held (the server
 * lets one through per {@link RaceMoves#STRETCH_COOLDOWN}); a Frost-born's ice
 * prison once a hold (till 2026-12-13, below). A Frost-born (or Emberborn, Stormborn, Dawnborn) Z Fighter keeps his
 * hold combo for any foe it would go after (0.18.47: in its reach and cone, not only under the crosshair), and for a
 * string already going: the race move only takes the hold when there's none. A Verdant Z Fighter's whole hold is his hold combo, which
 * stretches (0.13.30, {@code ZFighterStretchCombo}). Also the stretching arm itself, on everyone.
 * <p>
 * (0.13.30) Andy: "Swap the lineage click hold ability to secondary when you have a power or any other click hold, for
 * example, stretch should be the shift click instead". With no power, the race's move is the plain left hold. With a
 * power (other than the Z Fighter's, whose hold combo the race is part of), or another left-click hold wanting the
 * click ({@link #powerWants}), the plain left hold is the power's and the race's move is sneak + left hold
 * ({@link #secondary}, {@link #yielded}).
 * <p>
 * An Emberborn's <b>Backdraft</b> is held here too, always sneak + left hold ({@link EmberKindleClient} keeps its own timing
 * and packets). Kindle itself and a Frost-born's beam are blows of the string.
 * <p>
 * (0.15.72) A Stormborn's Thunderclap and a Dawnborn's Sunflare ({@link HeritageMovesClient}) are held here the same way;
 * once the charge runs it keeps the click at a block too (so looking down to call the bolt at your feet doesn't drop it).
 * <p>
 * (Andy 2026-12-13) "Frostbind laser should no longer be on left click hold, only bindable and otherwise. Same with
 * thunderclap and sunflare": the ice prison, Thunderclap and Sunflare are the heritage key's and the heritage wheel's now
 * (Kingdoms), so a Frost-born, Stormborn or Dawnborn has no left hold here. A Sylvan's wood path is still held.
 */
public final class RaceHoldClient {
	static final int STRETCH_HOLD = 4;
	public static final RenderStateDataKey<Float> STRETCH = RenderStateDataKey.create(() -> "jaymospowers:verdant_stretch");
	/** A Frost-born's beam is out: the right arm points along the look, where the beam leaves the hand. */
	public static final RenderStateDataKey<Boolean> FROST_ARM = RenderStateDataKey.create(() -> "jaymospowers:frost_beam_arm");
	/** The arm's 12 pixels, in blocks; and how far the shoulder sits from the eyes, roughly (blocks). */
	static final float ARM = 0.75F, SHOULDER = 0.35F;
	/** How far the beam's arm turns in toward the line of sight (radians). */
	static final float FROST_ARM_IN = 0.1F;

	private static int held;
	/** Other powers' left-click holds that a sneaking Verdant or Frost-born can take the click for instead. */
	private static final java.util.List<java.util.function.Predicate<Player>> POWER_WANTS = new java.util.ArrayList<>();

	private RaceHoldClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(RaceHoldClient::tick);
	}

	/** A blood whose move is still a left hold ({@link HeritageMoves}): only a Sylvan's wood path now. */
	private static boolean bloodHold(Player player) {
		return HeritageMoves.blood(player) == HeritageMoves.SYLVAN;
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		int lineage = player == null ? ZFighterLineage.NONE : ZFighterLineage.of(player);
		boolean ember = player != null && EmberKindle.ember(player);
		boolean blood = player != null && bloodHold(player);
		boolean rubber = player != null && rubber(player);
		boolean down = player != null && minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && !player.isSpectator()
			&& player.getMainHandItem().isEmpty() && (lineage == ZFighterLineage.VERDANT || ember || blood || rubber)
			&& !punchTakes(player, lineage, ember, blood, rubber)
			&& (claims(minecraft, player) || ember && EmberKindleClient.kindling() || blood && HeritageMovesClient.charging()) && !yielded(player);
		// (0.14.0) Kindle times itself; (0.15.72) so do Thunderclap and Sunflare
		EmberKindleClient.held(ember && down);
		HeritageMovesClient.held(blood && down);
		if (!down || ember || blood) {
			held = 0;
			return;
		}
		held++;
		if (held >= STRETCH_HOLD && (held - STRETCH_HOLD) % RaceMoves.STRETCH_EVERY == 0) {
			ClientPlayNetworking.send(new RaceMoves.Hold());
		}
	}

	/**
	 * Whether the race's own hold move has the left mouse: not at a block (digging); for a Frost-born Z Fighter nothing
	 * within plain reach; never for a Verdant Z Fighter (his hold combo stretches instead).
	 */
	public static boolean claims(Minecraft minecraft, Player player) {
		HitResult hit = minecraft.hitResult;
		HitResult.Type type = hit == null ? HitResult.Type.MISS : hit.getType();
		if (type == HitResult.Type.BLOCK || com.jaymospowers.client.finisher.FinisherClient.aimingAtHelpless(minecraft)) {
			// ((0.17.7) left-click held on someone downed is the execution's)
			return false;
		}
		if (!Powers.has(player, ZFighterPower.INSTANCE)) {
			return true;
		}
		// (0.18.47) Jung, a Z Fighter, held left click and nothing got hit: the combo finds its foe in a cone, not under the
		// crosshair, so the race's move took the click whenever the crosshair slipped off the foe (or was never on it). Now
		// it waits till no foe is in the combo's reach, and never cuts into a string already going.
		// (Andy 2026-12-10) a Verdant Z Fighter's hold is his combo, but with no foe about his arm still reaches a ledge
		return type == HitResult.Type.MISS && !ZFighterPowerClient.comboHeld()
			&& ZFighterCombo.inFront(player, ZFighterLineage.of(player) == ZFighterLineage.VERDANT ? com.jaymospowers.power.zfighter.ZFighterStretchCombo.STRETCH_RANGE
				: ZFighterCombo.far(player)) == null;
	}

	/** Another power's left-click hold, which a sneaking Verdant or Frost-born hands the click to (registered at init). */
	public static void powerWants(java.util.function.Predicate<Player> wants) {
		POWER_WANTS.add(wants);
	}

	/**
	 * The race's move is secondary for {@code player} (sneak + left hold): he has a power other than the Z Fighter's, or
	 * another power's left-click hold wants the click.
	 */
	public static boolean secondary(Player player) {
		if (com.jaymospowers.client.fight.FightModeClient.active() && com.jaymospowers.fight.FightModules.CHARGE) {
			return true; // (a plain hold is the held blow's: a Verdant's stretches of itself)
		}
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			return false;
		}
		if (Powers.of(player) != null) {
			return true;
		}
		for (java.util.function.Predicate<Player> wants : POWER_WANTS) {
			if (wants.test(player)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The race stands aside for this click: he isn't sneaking, and its move is secondary ({@link #secondary}), or the click
	 * is his string's. An Emberborn's only hold is Backdraft (sneak + left hold), and in combat mode a Frost-born's ice
	 * prison is sneak + left hold too: their flame and beam are blows of the string ({@code compat.BloodClash}).
	 */
	public static boolean yielded(Player player) {
		return !player.isShiftKeyDown() && (secondary(player) || EmberKindle.ember(player));
	}

	/**
	 * Whether the race has the left click right now (other powers' left-click holds stand aside): a Verdant or
	 * Frost-born, bare-handed, not at a block, and either with no other power or sneaking ({@link #yielded}). A Verdant Z
	 * Fighter's hold combo counts as his race's (it stretches).
	 */
	public static boolean first(Minecraft minecraft, Player player) {
		if (minecraft.gui.screen() != null || player.isSpectator() || !player.getMainHandItem().isEmpty() || ZFighterLineage.ape(player)) {
			return false;
		}
		int lineage = ZFighterLineage.of(player);
		boolean ember = EmberKindle.ember(player);
		boolean blood = bloodHold(player);
		boolean rubber = rubber(player);
		if (lineage != ZFighterLineage.VERDANT && !ember && !blood && !rubber
			|| punchTakes(player, lineage, ember, blood, rubber)) {
			return false;
		}
		HitResult hit = minecraft.hitResult;
		if (hit != null && hit.getType() == HitResult.Type.BLOCK && !(ember && EmberKindleClient.kindling()) && !HeritageMovesClient.charging()) {
			return false;
		}
		return !yielded(player);
	}

	/** Whether the local player's race hold is under way (the hold combo stands aside). */
	public static boolean holding() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !minecraft.options.keyAttack.isDown() || !player.getMainHandItem().isEmpty()) {
			return false;
		}
		if (EmberKindleClient.kindling() || HeritageMovesClient.charging()) {
			return true;
		}
		int lineage = ZFighterLineage.of(player);
		boolean ember = EmberKindle.ember(player);
		boolean blood = bloodHold(player);
		boolean rubber = rubber(player);
		return (lineage == ZFighterLineage.VERDANT || ember || blood || rubber) && claims(minecraft, player)
			&& !yielded(player) && !punchTakes(player, lineage, ember, blood, rubber);
	}

	/**
	 * (Andy's nanite pick p7) Whether the nanite long punch takes this race hold over: only the stretch (a Verdant's, or a
	 * Rubber-folk's reach for a ledge), and only while the long punch can be thrown. A Frost-born's ice prison, an Emberborn's
	 * Kindle and Backdraft, a Stormborn's Thunderclap and a Dawnborn's Sunflare keep their hold, and the long punch stands
	 * aside for them ({@link #keeps}).
	 */
	static boolean punchTakes(Player player, int lineage, boolean ember, boolean blood, boolean rubber) {
		return !ember && !blood && (lineage == ZFighterLineage.VERDANT || rubber)
			&& com.jaymospowers.power.nanite.form.PunchRules.canPunch(player);
	}

	/**
	 * Whether an Emberborn's or a Sylvan's own hold has the left mouse now (it's held): the same test
	 * as this class's tick, for these races alone. The nanite long punch stands aside while it does ({@code PunchClient}); the
	 * stretch is not one of these, as the long punch takes it over ({@link #punchTakes}).
	 */
	public static boolean keeps(Minecraft minecraft, Player player) {
		boolean ember = EmberKindle.ember(player);
		boolean blood = bloodHold(player);
		if (!ember && !blood || player.isSpectator() || !player.getMainHandItem().isEmpty()) {
			return false;
		}
		return (claims(minecraft, player) || ember && EmberKindleClient.kindling() || blood && HeritageMovesClient.charging()) && !yielded(player);
	}

	/**
	 * (Andy 2026-12-10, "verdant and rubber should also get the ledge grab") A Rubber-folk's left hold at nothing in plain reach
	 * stretches the arm to a ledge and pulls them up (the world finds the ledge: RaceMoves). Their nanite long punch, if they have
	 * one, takes over instead.
	 */
	static boolean rubber(Player player) {
		return com.jaymospowers.power.nanite.form.RubberRules.rubber(player);
	}

	static void extract(Avatar entity, AvatarRenderState state, float partial) {
		@Nullable Float out = null;
		if (entity instanceof Player player) {
			RaceMoves.Stretch stretch = player.getAttached(RaceMoves.STRETCH);
			if (stretch != null && com.jaymospowers.core.LedgePull.pulling(player)
				&& !com.jaymospowers.power.nanite.form.NanoAttachments.get(player).absorbed()) {
				// holding a ledge: the arm stays out to its edge till they're up (a nanite host's strand is drawn as theirs)
				net.minecraft.world.phys.Vec3 hand = com.jaymospowers.core.LedgePull.hand(player);
				float reach = hand == null ? stretch.reach() : (float)hand.distanceTo(player.getEyePosition(partial));
				out = 1.0F + Math.max(0.0F, reach - SHOULDER - ARM) / ARM;
			} else if (stretch != null) {
				float t = RaceMoves.stretchOut(stretch, player.level().getGameTime(), partial);
				if (t > 0.0F) {
					out = 1.0F + Math.max(0.0F, stretch.reach() - SHOULDER - ARM) / ARM * t;
				}
			}
		}
		state.setData(STRETCH, out);
		state.setData(FROST_ARM, entity instanceof Player beamer && beamer.hasAttached(com.jaymospowers.power.zfighter.FrostBeam.BEAMING) ? Boolean.TRUE : null);
	}

	/** The right arm thrown straight out along the look and drawn out long. */
	static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> h) || avatar.deathTime > 0.0F) {
			return;
		}
		Float scale = avatar.getData(STRETCH);
		if (scale == null) {
			if (Boolean.TRUE.equals(avatar.getData(FROST_ARM))) {
				// the beam's arm straight out along the look, a touch in toward the line of sight
				h.rightArm.xRot = -Mth.HALF_PI + avatar.xRot * Mth.DEG_TO_RAD;
				h.rightArm.yRot = h.head.yRot - FROST_ARM_IN;
				h.rightArm.zRot = 0.0F;
			}
			return;
		}
		h.rightArm.xRot = -Mth.HALF_PI + avatar.xRot * Mth.DEG_TO_RAD;
		h.rightArm.yRot = h.head.yRot;
		h.rightArm.zRot = 0.0F;
		h.rightArm.yScale = scale;
	}
}
