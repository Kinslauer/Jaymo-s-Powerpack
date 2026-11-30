package com.jaymospowers.mixin.comboclash;

import com.jaymospowers.compat.ComboClashCompat;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Combo Clash's air game gives way to ours (Andy, 2026-11-28: "i like everything about except the air combos"). As its
 * server starts a blow of a string ({@code CombatManager.startM1}): whether the player is off the ground (its local 7)
 * is always no, so no blow hovers you, strings in the air or slams down; and its uppercut and downslam variants (its
 * local 8) are a plain fourth blow, the uppercut's jump becoming our launcher as it lands ({@link ComboClashCompat#variant}).
 * <p>
 * Andy (2026-11-29): its fourth blow throws the foe far less ({@code m1Hit}'s throw, {@link ComboClashCompat#FINISHER_ALONG});
 * a dash ends a swing under way and clears the wait before the next blow, and its cooldown is ours
 * ({@link ComboClashCompat#beforeDash}, {@link ComboClashCompat#dashCooldown}, {@link ComboClashCompat#afterDash}); and a
 * blow one of our move sets throws plays our move, not its motion ({@link ComboClashCompat#ownSwing}).
 * Combo Clash is "Combo Clash" by HanHoYoung, shipped unmodified; nothing of it is copied. Without it this applies to nothing.
 */
@Pseudo
@Mixin(targets = "com.comboclash.combat.CombatManager", remap = false)
abstract class CombatManagerMixin {
	private static final String START_M1 = "startM1(Lnet/minecraft/server/level/ServerPlayer;Lcom/comboclash/combat/CombatState;JZ)V";
	private static final String M1_HIT = "m1Hit(Lnet/minecraft/server/level/ServerPlayer;Lcom/comboclash/combat/CombatState;)V";
	private static final String DASH = "dash(Lnet/minecraft/server/level/ServerPlayer;I)V";

	@Inject(method = START_M1, at = @At("HEAD"))
	private static void jaymospowers$starting(ServerPlayer player, @Coerce Object state, long now, boolean jump, CallbackInfo ci) {
		ComboClashCompat.starting(player);
	}

	/**
	 * Where its string stands for the blow it's starting (its local 6, 0 to 3, 3 the fourth): a Z Fighter in a mode throws
	 * more blows before the fourth ({@link ComboClashCompat#comboIndex}).
	 */
	@ModifyVariable(method = START_M1, at = @At("STORE"), index = 6)
	private static int jaymospowers$longerString(int index) {
		return ComboClashCompat.comboIndex(index);
	}

	@ModifyVariable(method = START_M1, at = @At("STORE"), index = 7)
	private static boolean jaymospowers$grounded(boolean air) {
		return false;
	}

	@ModifyVariable(method = START_M1, at = @At("STORE"), index = 8)
	private static int jaymospowers$noAirVariants(int variant) {
		return ComboClashCompat.variant(variant);
	}

	/**
	 * The blow's motion: when one of our move sets throws it, its "give way" goes out in its place, so whatever motion of
	 * its own was still playing (a dash, a flinch) ends and ours is drawn.
	 */
	@WrapOperation(method = START_M1, at = @At(value = "INVOKE",
		target = "Lcom/comboclash/combat/CombatManager;anim(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;F)V"))
	private static void jaymospowers$ownSwing(LivingEntity entity, String clip, float rate, Operation<Void> original) {
		boolean ours = entity instanceof ServerPlayer player && ComboClashCompat.ownSwing(player, rate);
		original.call(entity, ours ? ComboClashCompat.GIVE_WAY : clip, rate);
	}

	/** Its fourth blow's throw along (its only 1.45 in {@code m1Hit})... */
	@ModifyConstant(method = M1_HIT, constant = @Constant(doubleValue = 1.45))
	private static double jaymospowers$finisherAlong(double along) {
		return ComboClashCompat.FINISHER_ALONG;
	}

	/** ...up (its only 0.42)... */
	@ModifyConstant(method = M1_HIT, constant = @Constant(doubleValue = 0.42))
	private static double jaymospowers$finisherUp(double up) {
		return ComboClashCompat.FINISHER_UP;
	}

	/** ...and the Knockback enchantment's share (its only 0.45, times the level). */
	@ModifyConstant(method = M1_HIT, constant = @Constant(doubleValue = 0.45))
	private static double jaymospowers$finisherKnockbackLevel(double perLevel) {
		return ComboClashCompat.FINISHER_KNOCKBACK_LEVEL;
	}

	/** A held blow or a lunge of ours goes through blocks as it lands ({@link ComboClashCompat#beforeHit})... */
	@Inject(method = M1_HIT, at = @At("HEAD"))
	private static void jaymospowers$heldLands(ServerPlayer player, @Coerce Object state, CallbackInfo ci) {
		ComboClashCompat.beforeHit(player);
	}

	/** ...and the blocks go back up after. */
	@Inject(method = M1_HIT, at = @At("RETURN"))
	private static void jaymospowers$heldLanded(ServerPlayer player, @Coerce Object state, CallbackInfo ci) {
		ComboClashCompat.afterHit(player);
	}

	/** Its block or its perfect block met a blow: what the held weapon throws off ({@link ComboClashCompat#feel}). */
	@Inject(method = "feel(Lcom/comboclash/net/S2CHit$Kind;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;I)V", at = @At("HEAD"))
	private static void jaymospowers$blockFx(@Coerce Object kind, LivingEntity first, LivingEntity second, int ticks, CallbackInfo ci) {
		ComboClashCompat.feel(kind, first, second);
	}

	@Inject(method = DASH, at = @At("HEAD"))
	private static void jaymospowers$dashCancels(ServerPlayer player, int dir, CallbackInfo ci) {
		ComboClashCompat.beforeDash(player, dir);
	}

	/** Its dash cooldown (50 ticks forward or back, 30 to the side, through its config's scale) is ours. */
	@WrapOperation(method = DASH, at = @At(value = "INVOKE", target = "Lcom/comboclash/combat/CombatConfig;scale(IF)I"))
	private static int jaymospowers$dashCooldown(int ticks, float scale, Operation<Integer> original) {
		return original.call(ComboClashCompat.dashCooldown(), scale);
	}

	/** Its dash's motion: forward and back are our own ({@link ComboClashCompat#dashMotion}). */
	@WrapOperation(method = DASH, at = @At(value = "INVOKE",
		target = "Lcom/comboclash/combat/CombatManager;anim(Lnet/minecraft/world/entity/LivingEntity;Ljava/lang/String;)V"))
	private static void jaymospowers$dashMotion(LivingEntity entity, String clip, Operation<Void> original) {
		original.call(entity, ComboClashCompat.dashMotion(clip));
	}

	@Inject(method = DASH, at = @At("RETURN"))
	private static void jaymospowers$dashClearsWait(ServerPlayer player, int dir, CallbackInfo ci) {
		ComboClashCompat.afterDash(player, dir);
	}
}
