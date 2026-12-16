package com.jaymospowers.mixin.comboclash;

import com.jaymospowers.compat.ComboClashCompat;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Combo Clash's air game gives way to ours (Andy, 2026-11-28: "i like everything about except the air combos"). As its
 * server starts a blow of a string ({@code CombatManager.startM1}): whether the player is off the ground (its local 7)
 * is always no, so no blow hovers you, strings in the air or slams down; and its uppercut and downslam variants (its
 * local 8) are a plain fourth blow ({@link ComboClashCompat#variant}).
 * <p>
 * Andy (2026-11-29): its fourth blow only nudges the foe, as its other blows do ({@code m1Hit}'s throw and its "knockback"
 * reaction, {@link ComboClashCompat#FINISHER_ALONG}), and has no finisher's wait after it ({@link ComboClashCompat#started}),
 * so the string loops; held blows throw the foe instead ({@code ComboClashCompat#landed});
 * a dash ends a swing under way and clears the wait before the next blow, and its cooldown is ours
 * ({@link ComboClashCompat#beforeDash}, {@link ComboClashCompat#dashCooldown}, {@link ComboClashCompat#afterDash}); and a
 * blow one of our move sets throws plays our move, not its motion ({@link ComboClashCompat#ownSwing}). With Reason's own
 * engine running the strings ({@code combat.strings.StringEngine}) it starts and lands no blow of a player's string:
 * the start hooks here then go unused, and its landing stands aside ({@code jaymospowers$heldLands}).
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

	@Inject(method = START_M1, at = @At("RETURN"))
	private static void jaymospowers$started(ServerPlayer player, @Coerce Object state, long now, boolean jump, CallbackInfo ci) {
		ComboClashCompat.started(player);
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
		// (a riposte is quicker: combat.Tempo)
		float played = entity instanceof ServerPlayer player ? ComboClashCompat.swingRate(player, rate) : rate;
		boolean ours = entity instanceof ServerPlayer player && ComboClashCompat.ownSwing(player, played);
		original.call(entity, ours ? ComboClashCompat.GIVE_WAY : clip, played);
	}

	/**
	 * Its swing sound as it starts a blow waits for the swing to go ({@link ComboClashCompat#swingSound}): at once for a
	 * plain click, on the let-go for a held one.
	 */
	@WrapOperation(method = START_M1, at = @At(value = "INVOKE",
		target = "Lcom/comboclash/combat/CombatManager;sound(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/sounds/SoundEvent;FF)V"))
	private static void jaymospowers$swingWhoosh(LivingEntity entity, SoundEvent sound, float volume, float pitch, Operation<Void> original) {
		if (!(entity instanceof ServerPlayer player) || !ComboClashCompat.swingSound(player, sound, volume, pitch)) {
			original.call(entity, sound, volume, pitch);
		}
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

	/** ...and the foe doesn't play its thrown-back reaction (its only "knockback"): it flinches as from any other blow. */
	@ModifyConstant(method = M1_HIT, constant = @Constant(stringValue = "knockback"))
	private static String jaymospowers$finisherFlinch(String reaction) {
		return null;
	}

	/**
	 * Its landing of a string's blow stands aside while Reason's own engine throws the strings
	 * ({@code combat.strings.StringEngine}, which lands its blows itself). Otherwise a held blow or a lunge of ours goes
	 * through blocks as it lands ({@link ComboClashCompat#beforeHit})...
	 */
	@Inject(method = M1_HIT, at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$heldLands(ServerPlayer player, @Coerce Object state, CallbackInfo ci) {
		if (com.jaymospowers.combat.strings.StringEngine.on()) {
			ci.cancel();
			return;
		}
		ComboClashCompat.beforeHit(player);
	}

	/** ...and the blocks go back up after. */
	@Inject(method = M1_HIT, at = @At("RETURN"))
	private static void jaymospowers$heldLanded(ServerPlayer player, @Coerce Object state, CallbackInfo ci) {
		if (!com.jaymospowers.combat.strings.StringEngine.on()) {
			ComboClashCompat.afterHit(player);
		}
	}

	private static final String HIT = "hit(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;Lcom/comboclash/combat/HitSpec;Lnet/minecraft/world/phys/Vec3;)Z";

	/**
	 * A blow landing (anyone's, on anyone): a player's passes over anyone in its box they didn't aim at and aren't fighting
	 * (a villager beside the foe: {@link com.jaymospowers.combat.StrayBlows}); otherwise what it is, for the poise and the
	 * sounds below ({@link ComboClashCompat#hitting})...
	 */
	@Inject(method = HIT, at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$hitting(LivingEntity attacker, LivingEntity target, @Coerce Object spec, Vec3 knock,
		CallbackInfoReturnable<Boolean> cir) {
		if (attacker instanceof ServerPlayer player && com.jaymospowers.combat.StrayBlows.spared(player, target)) {
			cir.setReturnValue(false);
			return;
		}
		ComboClashCompat.hitting(attacker, target, spec);
	}

	@Inject(method = HIT, at = @At("RETURN"))
	private static void jaymospowers$hitDone(LivingEntity attacker, LivingEntity target, @Coerce Object spec, Vec3 knock,
		CallbackInfoReturnable<Boolean> cir) {
		ComboClashCompat.hitDone();
	}

	/**
	 * ...a mob's poise takes the flinch and stun of its first few (Andy, 2026-11-29: "a hidden poise"), and a light blow's
	 * flinch is short enough to answer the next one (Andy, 2026-12-01; {@link ComboClashCompat#stunTicks})...
	 */
	@WrapOperation(method = HIT, at = @At(value = "INVOKE",
		target = "Lcom/comboclash/combat/CombatManager;stun(Lnet/minecraft/world/entity/LivingEntity;ILjava/lang/String;)V"))
	private static void jaymospowers$poise(LivingEntity entity, int ticks, String reaction, Operation<Void> original) {
		int stun = ComboClashCompat.stunTicks(entity, ticks);
		if (stun >= 0) {
			original.call(entity, stun, reaction);
		}
	}

	/** ...every client feels it as heavy only if it is ({@link ComboClashCompat#hitKind}: its fourth blow is a plain one now)... */
	@WrapOperation(method = HIT, at = @At(value = "INVOKE",
		target = "Lcom/comboclash/combat/CombatManager;feel(Lcom/comboclash/net/S2CHit$Kind;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;I)V"))
	private static void jaymospowers$hitKind(@Coerce Object kind, LivingEntity first, LivingEntity second, int stop, Operation<Void> original) {
		Object felt = ComboClashCompat.hitKind(kind);
		original.call(felt, first, second, felt == kind ? stop : Math.min(stop, ComboClashCompat.LIGHT_STOP));
	}

	/** ...the one struck is held only as long as the blow is told to have been ({@link ComboClashCompat#holdTicks})... */
	@WrapOperation(method = HIT, at = @At(value = "INVOKE", ordinal = 1,
		target = "Lcom/comboclash/combat/CombatManager;holdStill(Lnet/minecraft/world/entity/LivingEntity;Lcom/comboclash/combat/CombatState;Lnet/minecraft/world/phys/Vec3;JI)V"))
	private static void jaymospowers$holdTicks(LivingEntity entity, @Coerce Object state, Vec3 knock, long at, int ticks, Operation<Void> original) {
		original.call(entity, state, knock, at, ComboClashCompat.holdTicks(ticks));
	}

	/** ...and its sounds are quieter, and as loud as the blow is heavy ({@link ComboClashCompat#HIT_VOLUME}). */
	@WrapOperation(method = HIT, at = @At(value = "INVOKE",
		target = "Lcom/comboclash/combat/CombatManager;sound(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/sounds/SoundEvent;FF)V"))
	private static void jaymospowers$hitSound(LivingEntity entity, SoundEvent sound, float volume, float pitch, Operation<Void> original) {
		SoundEvent played = ComboClashCompat.hitSound(sound);
		if (played != null) {
			original.call(entity, played, volume * ComboClashCompat.hitVolume(), pitch + ComboClashCompat.hitPitch());
		}
	}

	/** Its block or its perfect block met a blow: what the held weapon throws off ({@link ComboClashCompat#feel}). */
	@Inject(method = "feel(Lcom/comboclash/net/S2CHit$Kind;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;I)V", at = @At("HEAD"))
	private static void jaymospowers$blockFx(@Coerce Object kind, LivingEntity first, LivingEntity second, int ticks, CallbackInfo ci) {
		ComboClashCompat.feel(kind, first, second);
	}

	/** In a Time Flow stun its dash is the evasive, if the meter's full, and nothing otherwise ({@code ChronoFlow#escape}). */
	@Inject(method = DASH, at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$dashCancels(ServerPlayer player, int dir, CallbackInfo ci) {
		if (com.jaymospowers.power.chrono.ChronoFlow.stunned(player)) {
			com.jaymospowers.power.chrono.ChronoFlow.escape(player);
			ci.cancel();
			return;
		}
		if (!ComboClashCompat.beforeDash(player, dir)) {
			// (a miss's recovery or a flinch: no dash, combat.Tempo)
			ci.cancel();
		}
	}

	/** Its block doesn't come up while the guard is held back: mid-swing, flinching, or after a miss ({@code combat.Tempo}). */
	@Inject(method = "block(Lnet/minecraft/server/level/ServerPlayer;Z)V", at = @At("HEAD"), cancellable = true)
	private static void jaymospowers$committed(ServerPlayer player, boolean down, CallbackInfo ci) {
		if (down && com.jaymospowers.combat.Tempo.guardLocked(player)) {
			ci.cancel();
		}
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
		ComboClashCompat.afterDash(player);
	}
}
