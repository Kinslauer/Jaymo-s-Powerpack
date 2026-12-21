package com.jaymoskingdoms.mixin.mca;

import com.jaymoskingdoms.DialogueCue;
import com.jaymoskingdoms.TalkBusy;
import net.conczin.mca.entity.interaction.EntityCommandHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Opening an MCA villager's talk menu starts the talk ({@link com.jaymoskingdoms.Conversations}): they stand still,
 * turned to you, from now until it's over, not only while the menu is open. Someone busy doesn't stop: they say so
 * and the menu stays shut ({@link com.jaymoskingdoms.TalkBusy}).
 */
@Mixin(EntityCommandHandler.class)
abstract class McaTalkHoldMixin {
	@Shadow
	@Final
	protected Entity entity;

	/** Someone busy (a fight, someone else's talk, the downed, the dead) says so instead, and the menu stays shut ({@link TalkBusy}). */
	@Inject(method = "interactAt", at = @At("HEAD"), cancellable = true)
	private void jaymoskingdoms$busyFirst(Player player, Vec3 pos, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		if (com.jaymoskingdoms.Conversations.reopening()) {
			// (the talk going back to the wheel after a reply: no click, nothing to check)
			return;
		}
		// Andy (2026-11-26): no "accidental talk activation while trying to fight". A weapon in hand doesn't open the talk
		// menu (both sides, so the weapon's own use goes ahead); everything else a click does with it held still works
		if (TalkBusy.armed(player)) {
			cir.setReturnValue(InteractionResult.PASS);
			return;
		}
		if (player instanceof ServerPlayer sp && (TalkBusy.refuse(sp, this.entity) || com.jaymoskingdoms.Conversations.wornOut(sp, this.entity))) {
			// (Andy 2026-11-27) one who got bored of you a moment ago won't start again yet: "not now", and the menu stays shut
			cir.setReturnValue(InteractionResult.SUCCESS);
			return;
		}
		if (player instanceof ServerPlayer sp && com.jaymoskingdoms.SickShunning.refusesTalk(sp, this.entity)) {
			// one showing a catching sickness is turned away with a line, and the menu stays shut
			cir.setReturnValue(InteractionResult.SUCCESS);
		}
	}

	@Inject(method = "interactAt", at = @At("RETURN"))
	private void jaymoskingdoms$talkBegins(Player player, Vec3 pos, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		if (player instanceof ServerPlayer sp) {
			DialogueCue.begin(sp, this.entity);
		}
	}
}
