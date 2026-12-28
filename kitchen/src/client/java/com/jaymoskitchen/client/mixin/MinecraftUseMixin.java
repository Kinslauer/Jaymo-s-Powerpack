package com.jaymoskitchen.client.mixin;

import com.jaymoskitchen.butchery.Butchery;
import com.jaymoskitchen.cooking.spit.GreatSpitBlock;
import com.jaymoskitchen.corpse.Butchers;
import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.corpse.Corpses;
import com.jaymoskitchen.corpse.Hanging;
import com.jaymoskitchen.net.Payloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carrying a corpse, right-clicking anywhere (at the air too, which normally sends nothing with an empty hand) lets go
 * of it: on a block it's set down on that spot, at the air it drops from the arms, or with sneak + right-click held and let
 * go it's thrown a little way ahead, harder the longer it was held. Dragging one, sneak + click takes it up into your arms and a
 * click heaves it a little way ahead (Andy, 2026-12-04). Only a plain right-click on a
 * butcher block goes through as usual, to lay it on top (the great spit and a campfire too), and one on a butcher villager, to offer it to them. Carried or
 * dragged, a click in a meat hook's block space hangs it on the hook.
 */
@Mixin(Minecraft.class)
abstract class MinecraftUseMixin {
	@Shadow
	public @Nullable LocalPlayer player;

	@Shadow
	public @Nullable HitResult hitResult;

	/** (0.5.31) Use repeats every 4 ticks while held (and a little slack): a call within this is the same hold. */
	private static final int SAME_HOLD = 5;
	/** The view is walked this far at a time looking for a meat hook's block space (blocks). */
	private static final double HOOK_STEP = 0.05;

	/** (0.5.31) When use last came (the player's tick count). */
	private static int jaymoskitchen$lastUse = Integer.MIN_VALUE / 2;
	/** This hold heaved or lifted a body from a drag: the rest of it does nothing. */
	private static boolean jaymoskitchen$swallow;

	// A release separates two presses even inside the normal repeat interval.
	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymoskitchen$releasedUse(CallbackInfo ci) {
		if (!((Minecraft) (Object) this).options.keyUse.isDown()) {
			jaymoskitchen$lastUse = Integer.MIN_VALUE / 2;
		}
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void jaymoskitchen$dropCarried(CallbackInfo ci) {
		// (0.5.1) lying limp, nothing can be used
		if (com.jaymoskitchen.client.ragdoll.LimpController.active() || com.jaymoskitchen.client.ragdoll.RisePose.holdsLocal()) {
			// (and not while getting back up)
			ci.cancel();
			return;
		}
		if (player == null) {
			return;
		}
		// (0.5.31) a corpse is lifted with a held right-click now: that same hold mustn't drop it again at once
		int now = player.tickCount;
		// (Vanilla+) a quick second tap on the body the first tap just took hold of: its loot screen (LootGesture)
		if (com.jaymoskitchen.client.corpse.LootGesture.secondTap()) {
			jaymoskitchen$lastUse = now;
			jaymoskitchen$swallow = true;
			ci.cancel();
			return;
		}
		// (Vanilla+) a sneak + right-click on a body you hold being timed as a tap or a hold, or already done: SneakPressClient
		if (com.jaymoskitchen.client.corpse.SneakPressClient.swallowing()) {
			jaymoskitchen$lastUse = now;
			ci.cancel();
			return;
		}
		boolean sameHold = now - jaymoskitchen$lastUse <= SAME_HOLD;
		jaymoskitchen$lastUse = now;
		if (sameHold && jaymoskitchen$swallow) {
			// (the rest of the hold that heaved a body from a drag: nothing more, not a tap on where it landed)
			ci.cancel();
			return;
		}
		jaymoskitchen$swallow = false;
		boolean dragging = CorpseEntity.draggedBy(player) != null;
		if (CorpseEntity.carriedBy(player) == null && !dragging) {
			com.jaymoskitchen.client.corpse.LootGesture.use((Minecraft) (Object) this, hitResult);
			return;
		}
		if (sameHold) {
			if (com.jaymoskitchen.client.corpse.TossHoldClient.holding() && player.isShiftKeyDown() != com.jaymoskitchen.client.corpse.TossHoldClient.plain()) {
				// still winding up the throw: the server keeps count
				ClientPlayNetworking.send(new Payloads.TossHold(true));
			} else if (com.jaymoskitchen.client.corpse.HeaveHoldClient.holding() && !player.isShiftKeyDown()) {
				// still charging a heave out of a drag
				ClientPlayNetworking.send(new Payloads.HeaveDragged(true));
			}
			ci.cancel();
			return;
		}
		// Andy: "right clicking the hook while you are dragging or lifting a body should place it on the hook". A click
		// anywhere in a meat hook's block space hangs it there (the server says why if it won't): the hook is thin, so
		// the crosshair's own target is usually the beam above, the wall behind or nothing at all
		BlockPos hook = jaymoskitchen$aimedHook(player);
		if (hook != null) {
			ClientPlayNetworking.send(new Payloads.HangOn(hook));
			player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
			ci.cancel();
			return;
		}
		boolean toss = player.isShiftKeyDown();
		if (dragging) {
			// (0.5.31) a carcass dragged behind: a click on a butcher block (onto the table) or the great spit goes through
			if (!toss && hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
				&& jaymoskitchen$takesBody(player.level().getBlockState(block.getBlockPos()), false)) {
				return;
			}
			// Andy (2026-12-18: "carried whole bodies should get the shift right click menu"; his picks, dragging matches) with
			// Jaymo's Powers, Shift + right-click lifts it into the arms, a tap lets go, a hold heaves
			if (toss && CorpseEntity.menuPresent) {
				ClientPlayNetworking.send(new Payloads.HeldMenu());
				jaymoskitchen$swallow = true;
				ci.cancel();
				return;
			}
			// Andy (2026-12-04): "right click heaves them a bit infront of you, scaling with weight" (a left click lets go:
			// DragLetGoClient): the hold charges the heave and it goes when let go (HeaveHoldClient); with Powers a tap lets go
			// Vanilla+ (Andy, 2026-12-12): "shift right click should set it down where you are looking, telling you if it is to
			// heavy to do so" (the server says so); at the air it's laid down where it lies. A hold of right-click on it
			// once it's lying lifts it into the arms (CorpseEntity#takeHoldTick)
			// (Andy, 2026-12-12, "Tap opens, hold places") a sneak tap searches it instead, so the press is timed first
			if (toss) {
				com.jaymoskitchen.client.corpse.SneakPressClient.start(CorpseEntity.draggedBy(player), false);
			} else {
				ClientPlayNetworking.send(new Payloads.HeaveDragged(true));
				com.jaymoskitchen.client.corpse.HeaveHoldClient.start();
			}
			ci.cancel();
			return;
		}
		CorpseEntity carried = CorpseEntity.carriedBy(player);
		if (carried != null && carried.bareRibcage()) {
			// Andy (2026-12-18; his picks) a bare ribcage is held like a head or a limb: right-click winds up a throw that goes
			// when it's let go, a tap a short toss; Shift + right-click sets it down on the block looked at, and at the air
			// nothing (a butcher block, a campfire, a horse... aren't for it)
			if (toss) {
				Vec3 spot = jaymoskitchen$spot(hitResult);
				if (spot != null) {
					ClientPlayNetworking.send(Payloads.DropCarried.at(spot));
					player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
				}
				jaymoskitchen$swallow = true;
			} else {
				ClientPlayNetworking.send(new Payloads.TossHold(true));
				com.jaymoskitchen.client.corpse.TossHoldClient.startPlain();
			}
			ci.cancel();
			return;
		}
		if (!toss && hitResult instanceof BlockHitResult block && block.getType() == HitResult.Type.BLOCK
			&& jaymoskitchen$takesBody(player.level().getBlockState(block.getBlockPos()), true)) {
			return;
		}
		// (0.4.32) a plain right-click on a butcher villager offers them the body
		if (!toss && hitResult instanceof EntityHitResult entity && Butchers.isButcher(entity.getEntity())) {
			return;
		}
		// (0.4.48) and one on a horse slings it over the horse's back
		if (!toss && hitResult instanceof EntityHitResult entity && entity.getEntity() instanceof net.minecraft.world.entity.animal.equine.AbstractHorse) {
			return;
		}
		// (Vanilla+, Andy 2026-12-12) a sneak tap lets go of it and searches it, a sneak hold throws: timed first
		if (toss && !CorpseEntity.menuPresent) {
			com.jaymoskitchen.client.corpse.SneakPressClient.start(CorpseEntity.carriedBy(player), true);
			ci.cancel();
			return;
		}
		if (toss) {
			// Andy (2026-12-18: "carried whole bodies should get the shift right click menu"; his picks) with Jaymo's Powers:
			// set it down, throw it, drag it instead, search it
			ClientPlayNetworking.send(new Payloads.HeldMenu());
			jaymoskitchen$swallow = true;
			ci.cancel();
			return;
		}
		// Andy (2026-12-18: "right click tap set down, right click hold throw"; his picks, Vanilla+ too) the server tells them
		// apart when it's let go: a tap sets it down on the block looked at (else in front), a hold throws it, harder the longer
		ClientPlayNetworking.send(new Payloads.TossHold(true));
		com.jaymoskitchen.client.corpse.TossHoldClient.startPlain();
		ci.cancel();
	}

	/**
	 * Where a body let go of onto the block {@code hit} is set down: on its top where the crosshair is, or just off whichever
	 * side was clicked (it drops to the ground there). Null for a click at the air or an entity.
	 */
	private static @Nullable Vec3 jaymoskitchen$spot(@Nullable HitResult hit) {
		if (!(hit instanceof BlockHitResult block) || block.getType() != HitResult.Type.BLOCK) {
			return null;
		}
		net.minecraft.core.Direction face = block.getDirection();
		return block.getLocation().add(face.getStepX() * 0.35, face == net.minecraft.core.Direction.UP ? 0.05 : face.getStepY() * 0.35, face.getStepZ() * 0.35);
	}

	/**
	 * Whether a click on this block goes through to the server, which puts the body there: a butcher block (laid on top),
	 * the great spit (skewered whole), or, carried ({@code carried}), a campfire (a small one laid on it to roast).
	 */
	private static boolean jaymoskitchen$takesBody(BlockState state, boolean carried) {
		return Corpses.isButcherBlock(state) || GreatSpitBlock.is(state) || carried && state.is(BlockTags.CAMPFIRES);
	}

	/**
	 * The meat hook whose block space the view passes through within reach, nearest first (stopping at the block the
	 * crosshair hits, so never through a wall), or, for a click on the beam or ceiling right by one, that one
	 * ({@link Hanging#hookAt}). Null for none.
	 */
	private @Nullable BlockPos jaymoskitchen$aimedHook(LocalPlayer self) {
		Level level = self.level();
		Vec3 eye = self.getEyePosition();
		Vec3 look = self.getViewVector(1.0F);
		double reach = self.blockInteractionRange();
		BlockHitResult block = hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit : null;
		if (block != null) {
			reach = Math.min(reach, eye.distanceTo(block.getLocation()) + HOOK_STEP);
		}
		BlockPos last = null;
		for (double along = 0.0; along <= reach; along += HOOK_STEP) {
			BlockPos pos = BlockPos.containing(eye.add(look.scale(along)));
			if (!pos.equals(last)) {
				last = pos;
				if (Butchery.isHook(level.getBlockState(pos))) {
					return pos;
				}
			}
		}
		return block == null ? null : Hanging.hookAt(level, block.getBlockPos(), block.getLocation());
	}
}
