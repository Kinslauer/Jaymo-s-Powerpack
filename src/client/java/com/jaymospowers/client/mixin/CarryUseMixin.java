package com.jaymospowers.client.mixin;

import com.jaymospowers.core.Carry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carrying someone, right-click (anywhere, at the air too) lets go: they drop from your arms, or (Andy, 2026-11-20:
 * "throwing needs to be more deliberate") with sneak and right-click held they're thrown a short way ahead when it's let
 * go, harder the longer it was held (full at {@code Carry.THROW_TICKS}; Andy, 2026-12-01: one throw input everywhere). The same controls as Jaymo's Kitchen's corpses. (0.17.7) Only a fresh press: the
 * held right-click that lifted them doesn't put them straight back down. (Andy, 2026-11-27: "you shouldnt be able to drop
 * them") A person is set down with right-click held too ({@code Carry.SET_DOWN_TICKS}): every repeat of the hold goes to
 * the server, which lays them down once it's been held long enough. Dragging someone by the shoulder, a right-click
 * heaves them a little way ahead and sneak + right-click lifts them into the arms, one click each (Andy, 2026-12-04).
 * A head or a limb in the hand (Andy's picks, 2026-12-18) is thrown with plain right-click instead, a tap a short toss and
 * a hold harder, and set down with Shift + right-click; someone in the arms is set down with a tap and thrown with a hold,
 * and Shift + right-click opens the body menu on them, while Shift + right-click lifts someone dragged.
 */
@Mixin(Minecraft.class)
abstract class CarryUseMixin {
	/** Ticks before the held use key lets go again (vanilla's own right-click repeat). */
	private static final int RELEASE_DELAY = 4;

	@Shadow
	public @Nullable LocalPlayer player;

	@Shadow
	private int rightClickDelay;

	@Shadow
	public net.minecraft.world.phys.@Nullable HitResult hitResult;

	/** (0.17.7) Use repeats this often while held (and a little slack): a call within it is the same hold. */
	private static final int SAME_HOLD = RELEASE_DELAY + 1;

	/** (0.17.7) When use last came (the player's tick count): a pick-up is a held lift now, and that hold mustn't let go at once. */
	private static int jaymospowers$lastUse = Integer.MIN_VALUE / 2;

	/**
	 * Andy (2026-11-20): "throwing needs to be more deliberate". This hold began, sneaking, while already carrying: a throw's
	 * (or a heave's) wind-up, so each repeat of it goes to the server, which throws once it's been held long enough.
	 */
	private static boolean jaymospowers$windingUp;

	/** Whether the hold being sent on is a throw's (sneak held at its start) or a setting down's. */
	private static boolean jaymospowers$tossHold;

	/** (Andy's picks, 2026-12-18) This hold is a head's or a limb's throw, wound up with plain right-click held. */
	private static boolean jaymospowers$partThrow;

	/**
	 * This hold was a drag's one click (a heave ahead, or a lift into the arms): the rest of it does nothing, so it can't run
	 * on into a throw's wind-up or a right-click on the body it just let go of.
	 */
	private static boolean jaymospowers$swallow;

	/**
	 * A right-click that grabs a fish rather than going on: a bare hand, free arms, no sneak (Shift + right-click at the air
	 * takes off a wrist piece or lets a percher down), nothing under the crosshair but the air,
	 * the water or what lies under water (a riverbed, a bank's side), and a live fish in front within a grab
	 * ({@link com.jaymospowers.fishing.LiveFish#inReach}). Any other block and any entity keep their own right-click.
	 */
	private static boolean jaymospowers$grabsFish(LocalPlayer player, net.minecraft.world.phys.@Nullable HitResult hit) {
		if (!player.getMainHandItem().isEmpty() || player.isShiftKeyDown() || player.isSpectator() || Carry.isCarried(player) || player.isPassenger()
			|| hit instanceof net.minecraft.world.phys.EntityHitResult) {
			return false;
		}
		if (hit instanceof net.minecraft.world.phys.BlockHitResult block && block.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
			net.minecraft.world.level.block.state.BlockState state = player.level().getBlockState(block.getBlockPos());
			net.minecraft.world.level.block.Block kind = state.getBlock();
			if (!player.level().getFluidState(block.getBlockPos().relative(block.getDirection())).is(net.minecraft.tags.FluidTags.WATER)
				&& !state.getFluidState().is(net.minecraft.tags.FluidTags.WATER) || state.hasBlockEntity()
				|| kind instanceof net.minecraft.world.level.block.DoorBlock || kind instanceof net.minecraft.world.level.block.TrapDoorBlock
				|| kind instanceof net.minecraft.world.level.block.FenceGateBlock || kind instanceof net.minecraft.world.level.block.ButtonBlock
				|| kind instanceof net.minecraft.world.level.block.LeverBlock) {
				// (dry ground, or a door, a chest or a lever at the water's edge: the click is theirs)
				return false;
			}
		}
		return com.jaymospowers.fishing.LiveFish.inReach(player) != null;
	}

	// A release separates two presses even inside the normal repeat interval.
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymospowers$releasedUse(CallbackInfo ci) {
		if (!((Minecraft) (Object) this).options.keyUse.isDown()) {
			jaymospowers$lastUse = Integer.MIN_VALUE / 2;
		}
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymospowers$letGo(CallbackInfo ci) {
		if (this.player == null) {
			return;
		}
		int now = this.player.tickCount;
		boolean sameHold = now - jaymospowers$lastUse <= SAME_HOLD;
		jaymospowers$lastUse = now;
		if (sameHold && jaymospowers$swallow) {
			this.rightClickDelay = RELEASE_DELAY;
			ci.cancel();
			return;
		}
		jaymospowers$swallow = false;
		if (!Carry.isCarrying(this.player)) {
			// an animal perched on you: sneak + use with an empty hand, at the air or a block, lets it down
			if (com.jaymospowers.core.Perch.riderOf(this.player) != null && this.player.isShiftKeyDown()
				&& this.player.getMainHandItem().isEmpty() && !(this.hitResult instanceof net.minecraft.world.phys.EntityHitResult)) {
				if (!sameHold) {
					ClientPlayNetworking.send(new com.jaymospowers.core.Perch.Off());
					this.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
					this.rightClickDelay = RELEASE_DELAY;
				}
				ci.cancel();
				return;
			}
			if (!sameHold && jaymospowers$grabsFish(this.player, this.hitResult)) {
				// (Andy, 2026-12-19: "you should be able to grab live fish right out of the water, with the interact key or
				// right click") a bare hand at the water with a live fish in front: it's taken by the tail (LiveFish.Grab; the
				// rest of the hold keeps it, see below). A fish under the crosshair goes by the right-click's own use (Carry)
				ClientPlayNetworking.send(com.jaymospowers.fishing.LiveFish.Grab.INSTANCE);
				this.rightClickDelay = RELEASE_DELAY;
				ci.cancel();
			}
			return;
		}
		if (sameHold) {
			if (jaymospowers$partThrow) {
				// still winding up a head's or a limb's throw (sneaking calls it off: CarryClient)
				if (!this.player.isShiftKeyDown()) {
					ClientPlayNetworking.send(new Carry.Release(true));
				}
				this.rightClickDelay = RELEASE_DELAY;
			} else if (jaymospowers$windingUp && this.player.isShiftKeyDown() == jaymospowers$tossHold) {
				// (Andy, 2026-11-20) still winding up the throw, or (2026-11-27) still setting someone down: the server keeps count
				ClientPlayNetworking.send(new Carry.Release(jaymospowers$tossHold));
				this.rightClickDelay = RELEASE_DELAY;
			}
			// (0.17.7) or still the hold that lifted them: let go of right-click first
			ci.cancel();
			return;
		}
		jaymospowers$windingUp = false;
		jaymospowers$partThrow = false;
		Carry.Carrying carrying = this.player.getAttached(Carry.CARRYING);
		if (carrying != null && this.hitResult instanceof net.minecraft.world.phys.EntityHitResult aimed
			&& com.jaymospowers.core.Sling.slingable(aimed.getEntity())
			&& com.jaymospowers.core.Sling.heavable(this.player.level().getEntity(carrying.target()), carrying.hold())) {
			// a downed one carried, at a horse: the use goes through to the horse and heaves them over its back (Sling), no letting go
			return;
		}
		boolean toss = this.player.isShiftKeyDown();
		if (toss && carrying != null && (carrying.hold() == Carry.DRAG || Carry.holdsInArms(this.player))) {
			if (carrying.hold() == Carry.DRAG) {
				ClientPlayNetworking.send(new Carry.Release(true));
			} else {
				ClientPlayNetworking.send(new Carry.OpenMenu());
			}
			jaymospowers$swallow = true;
			this.rightClickDelay = RELEASE_DELAY;
			ci.cancel();
			return;
		}
		if (carrying != null && (Carry.holdsInArms(this.player) || carrying.hold() == Carry.PART
			&& this.player.level().getEntity(carrying.target()) instanceof com.jaymospowers.core.SeveredPart)) {
			// Andy (2026-12-18: "thrown with rmb or hold and placed with shift right click"; his picks) a head or a limb in
			// hand: Shift + right-click sets it down on the block looked at, once a press; right-click winds up a throw that
			// goes when it's let go (CarryClient), a tap a short toss. (Andy, 2026-12-18: "right click tap set down, right
			// click hold throw") someone in your arms: the same hold, and the server tells a tap (set down) from a throw
			if (toss) {
				ClientPlayNetworking.send(new Carry.Release(false));
				jaymospowers$swallow = true;
			} else {
				ClientPlayNetworking.send(new Carry.Release(true));
				jaymospowers$partThrow = true;
				com.jaymospowers.client.CarryClient.partThrowHeld = true;
			}
			this.rightClickDelay = RELEASE_DELAY;
			ci.cancel();
			return;
		}
		if (carrying != null && carrying.hold() == Carry.DRAG) {
			// Andy (2026-12-04): "when dragging right click heaves them a bit infront of you, scaling with weight". The hold
			// charges the heave (each repeat goes to the server) and it goes when let go (CarryClient); (Andy's picks,
			// 2026-12-18) a tap lets go of them instead, and Shift + right-click lifts them (above). A left click lets go too
			ClientPlayNetworking.send(new Carry.Release(false));
			com.jaymospowers.client.CarryClient.tossHeld = false;
			jaymospowers$windingUp = true;
			jaymospowers$tossHold = false;
			com.jaymospowers.client.CarryClient.heaveHeld = true;
			this.rightClickDelay = RELEASE_DELAY;
			ci.cancel();
			return;
		}
		ClientPlayNetworking.send(new Carry.Release(toss));
		jaymospowers$tossHold = toss;
		// (Andy, 2026-12-01) a throw goes when this hold is let go (CarryClient sends it)
		com.jaymospowers.client.CarryClient.tossHeld = toss;
		// (Andy, 2026-11-20) a throw is held for now: the first beat of its wind-up; (2026-11-27) and so is setting a person
		// down (anything else is let go on this first beat, and the server pays the repeats no mind)
		jaymospowers$windingUp = true;
		if (!toss) {
			this.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
		}
		this.rightClickDelay = RELEASE_DELAY;
		ci.cancel();
	}
}
