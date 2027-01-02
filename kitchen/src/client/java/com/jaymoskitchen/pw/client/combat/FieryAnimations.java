package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.combat.HeavyHold;
import com.zigythebird.playeranim.animation.PlayerAnimResources;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import com.zigythebird.playeranim.api.PlayerAnimationFactory;
import com.zigythebird.playeranimcore.animation.Animation;
import com.zigythebird.playeranimcore.animation.AnimationData;
import com.zigythebird.playeranimcore.animation.layered.IAnimation;
import com.zigythebird.playeranimcore.animation.layered.modifier.AbstractFadeModifier;
import com.zigythebird.playeranimcore.animation.layered.modifier.MirrorModifier;
import com.zigythebird.playeranimcore.animation.layered.modifier.SpeedModifier;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import com.zigythebird.playeranimcore.enums.PlayState;
import com.zigythebird.playeranimcore.easing.EasingType;
import java.util.Objects;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** Plays fieryabyss's converted clips on players' third-person models through Player Animation Library. */
final class FieryAnimations {
	private static final Identifier LAYER = JaymosPowers.id("fiery_combat");
	private static final int PRIORITY = 1150;
	/**
	 * (2026-12-12) The windup before a string's first blow ({@link StanceMotion}): drawn above the swing's own layer for
	 * its few ticks, then the swing under it shows through.
	 */
	private static final Identifier WINDUP = JaymosPowers.id("fiery_windup");
	private static final int WINDUP_PRIORITY = 3000;

	/** The turn of what's held, over both. */
	private static final Identifier ITEMS = JaymosPowers.id("fiery_items");

	private static final class Layer extends PlayerAnimationController {
		final SpeedModifier speed = new SpeedModifier(1.0F);
		final MirrorModifier mirror = new MirrorModifier();
		FieryCombatClient.@Nullable Clip shown;

		Layer(Avatar avatar) {
			super(avatar, (controller, state, setter) -> PlayState.STOP);
			addModifierLast(speed);
			addModifierLast(mirror);
		}
	}

	/**
	 * What the hands hold goes from one clip's turn of it into the next's, as the arms do ({@link PoseEase}): above both layers, it
	 * sees what they make of it.
	 */
	private static final class Items implements IAnimation {
		private static final class Held {
			final Vector3f turn = new Vector3f(), at = new Vector3f(), turned = new Vector3f(), moved = new Vector3f();
			int clip;
			float seen, since = -PoseEase.TICKS;
		}

		private final Avatar avatar;
		private final Held right = new Held(), left = new Held();
		private float now;

		Items(Avatar avatar) {
			this.avatar = avatar;
		}

		@Override
		public boolean isActive() {
			return playing(this.avatar) != 0 || this.avatar.tickCount - Math.max(this.right.since, this.left.since) < PoseEase.TICKS;
		}

		@Override
		public void setupAnim(AnimationData data) {
			this.now = this.avatar.tickCount + data.getPartialTick();
		}

		@Override
		public void get3DTransform(PlayerAnimBone bone) {
			Held held = bone.getName().equals("right_item") ? this.right : bone.getName().equals("left_item") ? this.left : null;
			if (held == null) {
				return;
			}
			int clip = playing(this.avatar);
			if (clip != held.clip) {
				// (without a clip it's held as the game holds it; not seen for a while, it starts where it is)
				boolean seen = held.clip == 0 || this.now - held.seen < PoseEase.LOST;
				held.turned.set(seen ? held.turn : bone.rotation).sub(bone.rotation);
				held.moved.set(seen ? held.at : bone.position).sub(bone.position);
				held.since = held.clip == 0 ? Math.max(held.seen, this.now - 1.0F) : held.seen;
				held.clip = clip;
			}
			float left = ownEyes(this.avatar) ? 0.0F : 1.0F - TrunkLean.smooth((this.now - held.since) / PoseEase.TICKS);
			bone.rotation.fma(left, held.turned);
			bone.position.fma(left, held.moved);
			held.turn.set(bone.rotation);
			held.at.set(bone.position);
			held.seen = this.now;
		}
	}

	private FieryAnimations() {
	}

	/** Your own body in first person: nothing of ours eases it, so the library's own fades do. */
	private static boolean ownEyes(Avatar avatar) {
		Minecraft minecraft = Minecraft.getInstance();
		return avatar == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
	}

	/** {@link FieryCombatClient#playing}. */
	static int playing(int id) {
		return Minecraft.getInstance().level != null && Minecraft.getInstance().level.getEntity(id) instanceof Avatar avatar ? playing(avatar) : 0;
	}

	private static int playing(Avatar avatar) {
		return playing(avatar, LAYER) * 31 + playing(avatar, WINDUP);
	}

	private static int playing(Avatar avatar, Identifier id) {
		// (what a layer was last told to play it only plays from the next frame on)
		return PlayerAnimationAccess.getPlayerAnimationLayer(avatar, id) instanceof Layer layer && layer.isActive()
			? System.identityHashCode(layer.getCurrentAnimation()) : 0;
	}

	static void init() {
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(LAYER, PRIORITY, Layer::new);
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(WINDUP, WINDUP_PRIORITY, Layer::new);
		PlayerAnimationFactory.ANIMATION_DATA_FACTORY.registerFactory(ITEMS, WINDUP_PRIORITY + 1, Items::new);
		ClientTickEvents.END_CLIENT_TICK.register(FieryAnimations::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			for (AbstractClientPlayer player : client.level == null ? java.util.List.<AbstractClientPlayer>of() : client.level.players()) {
				for (Identifier id : new Identifier[] {LAYER, WINDUP}) {
					if (PlayerAnimationAccess.getPlayerAnimationLayer(player, id) instanceof Layer layer) {
						layer.stopTriggeredAnimation();
						layer.stop();
						layer.shown = null;
					}
				}
			}
		});
	}

	private static boolean readyPose(FieryCombatClient.@Nullable Clip clip) {
		return clip != null && (clip.group().equals("stance") || clip.group().equals("guard") || clip.group().equals("recover"));
	}

	/** Whether two clips ({@code fiery_<stance>_...}) are of the same stance. */
	private static boolean sameHold(FieryCombatClient.Clip one, FieryCombatClient.Clip two) {
		return hold(one.id()).equals(hold(two.id()));
	}

	private static String hold(String id) {
		for (String end : new String[] {"_base", "_move", "_idle", "_enter", "_recover", "_draw"}) {
			int at = id.indexOf(end);
			if (at >= 0) {
				return id.substring(0, at);
			}
		}
		return id;
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			return;
		}
		for (AbstractClientPlayer player : minecraft.level.players()) {
			if (!(PlayerAnimationAccess.getPlayerAnimationLayer(player, LAYER) instanceof Layer layer)) {
				continue;
			}
			// (your own in first person only on First-person Model's body, and no roll)
			FieryCombatClient.Clip clip = FieryCombatClient.shownClip(player);
			if (Objects.equals(layer.shown, clip)) {
				if (clip != null && clip.group().equals(FieryCombatClient.SWING)) {
					// a held heavy creeps through its wind-up, then snaps on into the blow (HeavyHold)
					layer.speed.speed = clip.speed() * HeavyHold.rate(player);
				}
				continue;
			}
			FieryCombatClient.Clip previous = layer.shown;
			Identifier id = clip == null ? null : Identifier.tryParse(clip.id());
			Animation animation = id == null || !PlayerAnimResources.hasAnimation(id) ? null : PlayerAnimResources.getAnimation(id);
			if (clip != null && animation == null) {
				continue;
			}
			layer.speed.speed = clip == null ? 1.0F : clip.speed();
			layer.mirror.enabled = clip != null && clip.mirror();
			layer.forceAnimationReset();
			int fade = previous == null ? 0 : previous.fade();
			if (fade == 0 && readyPose(previous) && readyPose(clip)) {
				// Raise a guard promptly. Give walking, idle and recovery a longer blend, and another weapon in the hand (its
				// stance can be right across the body) the longest.
				fade = clip.group().equals("guard") ? 3 : previous.group().equals("stance") && !sameHold(previous, clip) ? 5 : 3;
			}
			if (!ownEyes(player)) {
				// (it's eased with every other pose: PoseEase. The library's own fade starts from the plain standing body, and a
				// raised guard first dropped the arms)
				fade = 0;
			}
			if (fade > 0 && animation != null) {
				// Fiery's 0.2 s blend out belongs to the finishing parry, not to the stance replacing it.
				// (a fade in from where the last clip left the body, which the library drops once it's done. A fade out was
				// never dropped: it stayed on the layer and, once it ran past the new clip's length, hid that clip and every
				// one after it. So after a swing or two the stance and the swings stopped showing; Andy, Vanilla+ clip
				// 2026-12-11 21-39-30)
				layer.replaceAnimationWithFade(AbstractFadeModifier.standardFadeIn(fade, EasingType.EASE_IN_OUT_SINE), animation);
			} else {
				layer.stopTriggeredAnimation();
				layer.stop();
				if (animation != null) {
					layer.triggerAnimation(animation);
				}
			}
			layer.shown = clip;
		}
		for (AbstractClientPlayer player : minecraft.level.players()) {
			if (PlayerAnimationAccess.getPlayerAnimationLayer(player, WINDUP) instanceof Layer layer) {
				windup(minecraft, player, layer);
			}
		}
	}

	/** The windup's own layer: started when a string's first blow begins (after {@link #tick} has seen it), stopped after. */
	private static void windup(Minecraft minecraft, AbstractClientPlayer player, Layer layer) {
		FieryCombatClient.Clip clip = player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()
			? null : FieryCombatClient.windup(player);
		if (Objects.equals(layer.shown, clip)) {
			return;
		}
		Identifier id = clip == null ? null : Identifier.tryParse(clip.id());
		Animation animation = id == null || !PlayerAnimResources.hasAnimation(id) ? null : PlayerAnimResources.getAnimation(id);
		layer.stopTriggeredAnimation();
		layer.stop();
		if (animation != null) {
			layer.speed.speed = 1.0F;
			layer.mirror.enabled = clip.mirror();
			layer.forceAnimationReset();
			layer.triggerAnimation(animation);
		}
		layer.shown = animation == null ? null : clip;
	}
}
