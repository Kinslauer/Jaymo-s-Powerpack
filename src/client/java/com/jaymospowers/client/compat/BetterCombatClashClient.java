package com.jaymospowers.client.compat;

import com.jaymospowers.compat.BetterCombatClash;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranimcore.animation.RawAnimation;
import com.zigythebird.playeranimcore.animation.layered.IAnimation;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.easing.EasingType;
import net.bettercombat.client.animation.AttackAnimationStack;
import net.bettercombat.client.animation.PlayerAttackAnimatable;
import net.bettercombat.logic.AnimatedHand;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;

/**
 * A Better Combat swing the server threw as a blow of the string ({@link BetterCombatClash}), played on your
 * own player: Better Combat draws it in first and third person like its own swings (its packet to everyone else skips the
 * swinger). Only touches Better Combat when it and Player Animation Library are loaded.
 */
public final class BetterCombatClashClient {
	/** Whether Better Combat and Player Animation Library are loaded (swings can be played). */
	private static boolean ready;

	private BetterCombatClashClient() {
	}

	/**
	 * (the Within's editor) Plays {@code animation} on {@code player} as Better Combat plays a swing, {@code length} ticks
	 * long and peaking at {@code upswing} of it: in the main hand, or {@code mirrored} (its off-hand play, the clip turned
	 * left for right), eased in over {@code fade} ticks from the pose before. Only drawn, on this client. False when it can't
	 * be.
	 */
	public static boolean preview(net.minecraft.world.entity.player.Player player, String animation, boolean mirrored, float length, float upswing, int fade) {
		if (!ready || animation.isEmpty() || !(player instanceof PlayerAttackAnimatable animatable)) {
			return false;
		}
		if (fade > 0 && attack(player) instanceof AttackAnimationStack stack) {
			// eased in from wherever the last swing left the arms (Better Combat's own play starts the clip cold, so a
			// replay or a new move jumped the figure straight back to the clip's first frame). A fade in only: the
			// library drops it once it's done (see FieryAnimations on why never a fade out)
			stack.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(fade, EasingType.EASE_IN_OUT_SINE), (RawAnimation) null);
		}
		animatable.playAttackAnimation(animation, mirrored ? AnimatedHand.OFF_HAND : AnimatedHand.MAIN_HAND, length, upswing);
		return true;
	}

	/**
	 * (the Within's editor) Right after {@code player} is drawn as a figure in a screen: the screen draws its figure a whole
	 * tick on (vanilla passes 1 for the part of a tick), which set the library's clock to tick steps, so the swing moved in
	 * twenty jumps a second. Puts back {@code partial}, this frame's part of a tick (0 for a figure held still), read when
	 * the figure is drawn.
	 */
	public static void figureDrawn(net.minecraft.world.entity.player.Player player, float partial) {
		if (ready) {
			PlayerAnimationAccess.getPlayerAnimManager(player).setTickDelta(partial);
		}
	}

	/**
	 * (the Within's editor) One tick of the swing on a figure that's only drawn in a screen, never in the world (so the
	 * library's own tick, at the end of the entity's, never comes).
	 */
	public static void tickFigure(net.minecraft.world.entity.player.Player figure) {
		if (ready) {
			PlayerAnimationAccess.getPlayerAnimManager(figure).handleAnimations(0.0F, true, false);
		}
	}

	private static @Nullable IAnimation attack(net.minecraft.world.entity.player.Player player) {
		return PlayerAnimationAccess.getPlayerAnimationLayer(player, AttackAnimationStack.ID);
	}

	public static void init() {
		if (!FabricLoader.getInstance().isModLoaded("bettercombat") || !FabricLoader.getInstance().isModLoaded("player_animation_library")) {
			return;
		}
		ready = true;
		ClientPlayNetworking.registerGlobalReceiver(BetterCombatClash.Swing.TYPE, (payload, context) -> {
			if (context.player() instanceof PlayerAttackAnimatable animatable) {
				// (the bayonet musket's string draws its own first-person clip: com.jaymospowers.client.armory.BayonetClient)
				if (!com.jaymospowers.client.armory.BayonetClient.firstPersonClip(context.player())) {
					animatable.playAttackAnimation(payload.animation(), payload.twoHanded() ? AnimatedHand.TWO_HANDED
						: payload.offHand() ? AnimatedHand.OFF_HAND : AnimatedHand.MAIN_HAND, payload.length(), payload.upswing());
					// (2026-12-17) our own set's smear on its fast cuts, which Better Combat sends only to those watching
					// (combat.Longswords): looked up by the swing's two-handed name, as its attack lists it
					String listed = payload.animation().startsWith(com.jaymospowers.combat.Longswords.ONE_HANDED)
						? com.jaymospowers.combat.Longswords.TWO_HANDED + payload.animation().substring(com.jaymospowers.combat.Longswords.ONE_HANDED.length())
						: payload.animation();
					net.bettercombat.network.Packets.SwingParticles trail = BetterCombatClash.trail(payload.offHand()
						? context.player().getOffhandItem() : context.player().getMainHandItem(), listed);
					if (trail != null) {
						animatable.playAttackParticles(payload.offHand(), payload.range(), Math.round(payload.length() * payload.upswing()),
							trail.particles(), trail.appearance());
					}
				}
				com.jaymospowers.client.combat.HeavyHoldClient.onSwingStart(context.player());
			}
		});
		// (2026-12-17) a heavy blow or finisher of our own set landed: a small roll and nudge of the view
		ClientPlayNetworking.registerGlobalReceiver(BetterCombatClash.Roll.TYPE, (payload, context) ->
			com.jaymospowers.client.ScreenShake.swingRoll(payload.side()));
		// (2026-12-17) a smear along a swing that isn't Better Combat's own (the katana's forms)
		ClientPlayNetworking.registerGlobalReceiver(BetterCombatClash.Smear.TYPE, (payload, context) -> {
			net.minecraft.world.entity.Entity entity = context.player().level().getEntity(payload.entity());
			net.bettercombat.network.Packets.SwingParticles trail = BetterCombatClash.smearOf(payload.shape());
			if (entity instanceof PlayerAttackAnimatable animatable && trail != null) {
				animatable.playAttackParticles(false, payload.range(), payload.ticks(), trail.particles(), trail.appearance());
			}
		});
	}

	/** Stops the Better Combat swing being drawn on {@code player} at once (a dodge cuts the blow: {@code FightingClient#cutForDodge}). */
	public static void stop(net.minecraft.world.entity.player.Player player) {
		if (ready && player instanceof PlayerAttackAnimatable animatable) {
			animatable.stopAttackAnimation(0.0F);
		}
	}
}
