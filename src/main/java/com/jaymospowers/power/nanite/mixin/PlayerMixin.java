package com.jaymospowers.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.jaymospowers.power.nanite.form.NanoTools;
import net.minecraft.world.item.ItemStack;
import com.jaymospowers.power.nanite.form.ClimbRules;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SwarmRules;
import com.jaymospowers.power.nanite.form.ThrustRules;
import com.jaymospowers.power.nanite.form.GrappleRules;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import com.jaymospowers.power.nanite.form.FormRules;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymospowers.power.nanite.server.NanoServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerMixin {
	/** Was this player flying as a swarm last tick? */
	@Unique
	private boolean nanotech$wasSwarm;

	/** A disguised player that mobs haven't noticed can't be picked as a target. */
	@ModifyReturnValue(method = "canBeSeenAsEnemy", at = @At("RETURN"))
	private boolean nanotech$hiddenDisguise(final boolean original) {
		return original && !FormRules.hiddenFromMobs((Player) (Object) this);
	}

	/**
	 * The scout swarm flies its own way: where you look, up with jump, down with crouch, hovering when you
	 * let go (see SwarmRules). It never falls, so it never takes fall damage either.
	 */
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void nanotech$swarmFlight(final Vec3 input, final CallbackInfo ci) {
		final Player player = (Player) (Object) this;
		if (!SwarmRules.flying(player)) {
			this.nanotech$wasSwarm = false;
			return;
		}
		Vec3 now = player.getDeltaMovement();
		if (!this.nanotech$wasSwarm) {
			// just came apart: the jump that started it shouldn't carry the cloud up into the sky
			this.nanotech$wasSwarm = true;
			now = new Vec3(now.x * 0.5, 0.0, now.z * 0.5);
		}
		final com.jaymospowers.power.nanite.unbound.Unbound.Live unbound = com.jaymospowers.power.nanite.unbound.Unbound.live(player);
		if (player.isLocalPlayer() && unbound == null && SwarmRules.clientLatticeRide.test(player)) {
			// riding the Lattice: your own game moved you along it
			player.resetFallDistance();
			ci.cancel();
			return;
		}
		if (player.isLocalPlayer() && unbound == null) {
			// (this skips the game's own moving, and the check for bars and fences with it: a swarm streams through them too)
			com.jaymospowers.power.nanite.form.SlipRules.clientTick(player, input);
		}
		Vec3 motion = unbound == null ? SwarmRules.motion(player, ClimbRules.input(player), now)
			: com.jaymospowers.power.nanite.unbound.Unbound.motion(player, unbound, ClimbRules.input(player), now);
		if (unbound != null) {
			motion = this.nanotech$seep(player, unbound, motion);
		}
		player.setDeltaMovement(motion);
		player.move(MoverType.SELF, motion);
		player.resetFallDistance();
		ci.cancel();
	}

	/**
	 * The Unbound seeps through blocks (pick u7): in one already, or pushed against one a moment, it goes on through, slowly.
	 * Never through what nothing can break, and never in a dive (a wall stops that).
	 */
	@Unique
	private Vec3 nanotech$seep(final Player player, final com.jaymospowers.power.nanite.unbound.Unbound.Live unbound, final Vec3 motion) {
		final boolean inside = com.jaymospowers.power.nanite.unbound.Unbound.blocked(player, Vec3.ZERO);
		// (pushed straight at it: skimming along a floor or a wall doesn't count)
		final double x = Math.abs(motion.x), y = Math.abs(motion.y), z = Math.abs(motion.z);
		final Vec3 mostly = x >= y && x >= z ? new Vec3(motion.x, 0.0, 0.0) : y >= z ? new Vec3(0.0, motion.y, 0.0) : new Vec3(0.0, 0.0, motion.z);
		final boolean pushed = unbound.mode() != com.jaymospowers.power.nanite.unbound.Unbound.DIVING
			&& com.jaymospowers.power.nanite.unbound.Unbound.blocked(player, mostly);
		this.nanotech$pushing = pushed || inside ? this.nanotech$pushing + 1 : 0;
		final boolean through = (inside || this.nanotech$pushing > com.jaymospowers.power.nanite.unbound.Unbound.PRESS);
		Vec3 way = motion;
		if (through && way.length() > com.jaymospowers.power.nanite.unbound.Unbound.SEEP) {
			way = way.normalize().scale(com.jaymospowers.power.nanite.unbound.Unbound.SEEP);
		}
		player.noPhysics = through && com.jaymospowers.power.nanite.unbound.Unbound.seeps(player, way);
		return way;
	}

	/** Pushing at a wall as The Unbound for this long (ticks). */
	@Unique
	private int nanotech$pushing;

	/** The world lets The Unbound be inside a block (the game sets this back every tick, and would put them back outside). */
	@Inject(method = "tick", at = @At("TAIL"))
	private void nanotech$unboundInBlocks(final CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player && com.jaymospowers.power.nanite.unbound.Unbound.on(player)) {
			player.noPhysics = true;
		}
	}

	/**
	 * Thrusters fly their own way too: where you look, up with jump, down with crouch, faster with sprint, and
	 * hovering when you let go (see ThrustRules). They never fall, so there's no fall damage either.
	 */
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void nanotech$thrustFlight(final Vec3 input, final CallbackInfo ci) {
		final Player player = (Player) (Object) this;
		if (!ThrustRules.flying(player)) {
			return;
		}
		if (player.isLocalPlayer()) {
			com.jaymospowers.power.nanite.form.SlipRules.clientTick(player, input);
		}
		final Vec3 motion = ThrustRules.motion(player, ClimbRules.input(player), player.getDeltaMovement());
		player.setDeltaMovement(motion);
		player.move(MoverType.SELF, motion);
		player.resetFallDistance();
		ci.cancel();
	}

	/**
	 * The grapple arm moves you its own way (see GrappleRules): reeling you in straight toward the spot it grabbed, quick
	 * and then easing off at the end, or holding you on its strand as you swing, and letting you fly on with your speed when
	 * you let go. It catches you while it holds, so there's no fall damage from it (a fall counts from where you let go).
	 */
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void nanotech$grappleReel(final Vec3 input, final CallbackInfo ci) {
		final Player player = (Player) (Object) this;
		if (GrappleRules.grappling(player)) {
			player.resetFallDistance();
		}
		final Vec3 motion = GrappleRules.travel(player, input);
		if (motion == null) {
			return;
		}
		player.setDeltaMovement(motion);
		player.move(MoverType.SELF, motion);
		if (GrappleRules.grappling(player)) {
			player.resetFallDistance(); // (let go of, and flying on with the swing's speed, it counts)
		}
		ci.cancel();
	}

	/** The strand catches you while it holds, even on a tick you moved the normal way (standing, or just grabbed). */
	@Inject(method = "travel", at = @At("TAIL"))
	private void nanotech$grappleCatches(final Vec3 input, final CallbackInfo ci) {
		final Player player = (Player) (Object) this;
		if (GrappleRules.grappling(player)) {
			player.resetFallDistance();
		}
	}

	/**
	 * Crouch sinks you on thrusters, and lets out strand as you hang from the grapple arm: it shouldn't also crouch you down
	 * (that's the game's sneaking pose and smaller box).
	 */
	@WrapOperation(method = "getDesiredPose", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;isShiftKeyDown()Z"))
	private boolean nanotech$thrustNoCrouch(final Player self, final Operation<Boolean> original) {
		return original.call(self) && !ThrustRules.flying(self) && !(GrappleRules.grappling(self) && !self.onGround());
	}

	/** Behind a shield wall you stand still (you can still look around); so does a body spelling something out. */
	@ModifyVariable(method = "travel", at = @At("HEAD"), argsOnly = true)
	private Vec3 nanotech$wallStandsStill(final Vec3 input) {
		final NanoState state = NanoAttachments.get((Player) (Object) this);
		return state.form() == NanoForm.WALL && state.feature(NanoFeatures.WALL) || state.form() == NanoForm.SAY ? Vec3.ZERO : input;
	}

	/**
	 * Crouch sinks the swarm; it shouldn't also stop it at edges the way sneaking does. On the building platform, its
	 * edges hold you as sneaking would, crouched or not.
	 */
	@ModifyReturnValue(method = "isStayingOnGroundSurface", at = @At("RETURN"))
	private boolean nanotech$swarmDoesntSneak(final boolean original) {
		if (NanoAttachments.get((Player) (Object) this).form() == NanoForm.PLATFORM) {
			return true;
		}
		return original && !SwarmRules.flying((Player) (Object) this) && !ThrustRules.flying((Player) (Object) this);
	}

	/** Nanite legs walk quietly: a soft crystal tick instead of the ground's footsteps (Andy's pick l4). */
	@Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
	private void nanotech$legsQuietSteps(final BlockPos pos, final BlockState state, final CallbackInfo ci) {
		if (com.jaymospowers.power.nanite.form.NanoArms.legs((Player) (Object) this)) {
			ci.cancel();
			com.jaymospowers.power.nanite.form.NanoArms.softStep((Player) (Object) this);
		}
	}

	/** Nano tools: an empty hand digs like the right tool (see NanoTools). */
	@WrapOperation(
		method = "getDestroySpeed",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;getDestroySpeed(Lnet/minecraft/world/level/block/state/BlockState;)F")
	)
	private float nanotech$nanoToolSpeed(final ItemStack held, final BlockState state, final Operation<Float> original) {
		final float speed = original.call(held, state);
		final Player player = (Player) (Object) this;
		return held.isEmpty() && NanoTools.active(player) ? Math.max(speed, NanoTools.digSpeed(player, state)) : speed;
	}

	/**
	 * ...at full speed even off the ground: the game digs five times slower in the air, but a nano tool works as
	 * well on thrusters, on the wall climber or on the grapple arm as standing on the floor.
	 */
	@WrapOperation(method = "getDestroySpeed", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;onGround()Z"))
	private boolean nanotech$nanoToolInTheAir(final Player player, final Operation<Boolean> original) {
		return original.call(player) || NanoTools.active(player);
	}

	/** ...and gets the drops that tool would (ores, stone, and so on). */
	@WrapOperation(
		method = "hasCorrectToolForDrops",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;isCorrectToolForDrops(Lnet/minecraft/world/level/block/state/BlockState;)Z")
	)
	private boolean nanotech$nanoToolDrops(final ItemStack held, final BlockState state, final Operation<Boolean> original) {
		final Player player = (Player) (Object) this;
		return original.call(held, state) || held.isEmpty() && NanoTools.active(player) && NanoTools.getsDrops(player, state);
	}

	/** The nano hand as the game sees it for this tick's hits (see SuitEnchants.hand), and the real sword it copied (if any). */
	@Unique
	private ItemStack nanotech$bladeCopy = ItemStack.EMPTY;
	@Unique
	private ItemStack nanotech$bladeSword = ItemStack.EMPTY;
	@Unique
	private int nanotech$bladeTick = -1;
	/** What the hand is hitting right now (during Player.attack): an axe inside takes over a hit on one that's blocking. */
	@Unique
	private net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity nanotech$hitting;

	@Inject(method = "attack", at = @At("HEAD"))
	private void nanotech$startHit(final net.minecraft.world.entity.Entity target, final CallbackInfo ci) {
		this.nanotech$hitting = target;
		this.nanotech$bladeTick = -1;
	}

	@Inject(method = "attack", at = @At("RETURN"))
	private void nanotech$endHit(final net.minecraft.world.entity.Entity target, final CallbackInfo ci) {
		this.nanotech$hitting = null;
		this.nanotech$bladeTick = -1;
	}

	/**
	 * A hit with the blade counts as a hit with the nano hand: where tools have to be earned, the best sword you carry
	 * or have inside your nanites (its enchantments work: Sharpness, Fire Aspect, Looting and so on), with the suit's hand enchantments switched on, on
	 * top (they work wherever: free or not). It's a copy, so the hit can't use up or empty anything in your hands; the
	 * real sword takes the wear (see below). While a superhero landing hurts what's around you, the hits count as made
	 * with the landing's enchantments instead (Breach, see SuitEnchants.strike).
	 */
	@ModifyReturnValue(method = "getWeaponItem", at = @At("RETURN"))
	private ItemStack nanotech$bladeWeapon(final ItemStack original) {
		final Player player = (Player) (Object) this;
		final ItemStack strike = com.jaymospowers.power.nanite.form.SuitEnchants.strike(player);
		if (strike != null) {
			return strike;
		}
		if (!original.isEmpty()) {
			return original;
		}
		if (this.nanotech$bladeTick != player.tickCount) {
			this.nanotech$bladeTick = player.tickCount;
			final boolean nano = player.getMainHandItem().isEmpty() && NanoTools.active(player);
			final boolean fair = com.jaymospowers.power.nanite.form.EnergyRules.fair(player);
			// an axe inside takes over a hit on something blocking with a shield: the axe knocks the shield down
			final ItemStack axe = nano && this.nanotech$hitting instanceof net.minecraft.world.entity.LivingEntity target && target.isBlocking()
				? NanoTools.insideAxe(player) : ItemStack.EMPTY;
			final ItemStack sword = !axe.isEmpty() ? axe : nano && fair ? NanoTools.carriedSword(player) : ItemStack.EMPTY;
			final ItemStack hand = nano ? com.jaymospowers.power.nanite.form.SuitEnchants.hand(player, sword) : null;
			this.nanotech$bladeSword = fair ? sword : ItemStack.EMPTY;
			this.nanotech$bladeCopy = hand != null ? hand : ItemStack.EMPTY;
		}
		return this.nanotech$bladeCopy.isEmpty() ? original : this.nanotech$bladeCopy;
	}

	/**
	 * ...and the wear a hit puts on the copy goes to the real sword (which you carry, so it can't empty your hands),
	 * unless the suit's Unbreaking spares it.
	 */
	@WrapOperation(
		method = "itemAttackInteraction",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;postHurtEnemy(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/entity/LivingEntity;)V")
	)
	private void nanotech$bladeWear(final ItemStack weapon, final net.minecraft.world.entity.LivingEntity target, final net.minecraft.world.entity.LivingEntity attacker,
		final Operation<Void> original) {
		if (weapon == this.nanotech$bladeCopy && !weapon.isEmpty()) {
			final Player player = (Player) (Object) this;
			if (!this.nanotech$bladeSword.isEmpty() && !com.jaymospowers.power.nanite.form.SuitEnchants.spares(player, player.getRandom(), this.nanotech$bladeSword)) {
				final boolean inside = com.jaymospowers.power.nanite.form.Inside.of(player).holds(this.nanotech$bladeSword);
				original.call(this.nanotech$bladeSword, target, attacker);
				if (inside) {
					com.jaymospowers.power.nanite.server.InsideServer.touched(player); // (worn inside your nanites: saved and sent)
					this.nanotech$bladeTick = -1; // (and the blade looks again: the sword inside is a fresh copy now)
				}
			}
			return;
		}
		original.call(weapon, target, attacker);
	}

	/** The blade sweeps like a sword when it has Sweeping Edge (the suit's, or the copied sword's). */
	@WrapOperation(
		method = "isSweepAttack",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/tags/TagKey;)Z")
	)
	private boolean nanotech$bladeSweeps(final ItemStack held, final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> tag,
		final Operation<Boolean> original) {
		return original.call(held, tag) || held.isEmpty() && tag == net.minecraft.tags.ItemTags.SWORDS
			&& com.jaymospowers.power.nanite.form.SuitEnchants.handSweep((Player) (Object) this) > 0.0;
	}

	/** ...as hard as its Sweeping Edge makes it (the game only counts what's really in your hand). */
	@WrapOperation(
		method = "doSweepAttack",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;getAttributeValue(Lnet/minecraft/core/Holder;)D")
	)
	private double nanotech$bladeSweepDamage(final Player player, final net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
		final Operation<Double> original) {
		final double value = original.call(player, attribute);
		return attribute.is(net.minecraft.world.entity.ai.attributes.Attributes.SWEEPING_DAMAGE_RATIO) && player.getMainHandItem().isEmpty()
			? value + com.jaymospowers.power.nanite.form.SuitEnchants.handSweep(player) : value;
	}

	/** A mob copy sounds like the mob it copies when it gets hurt... */
	@ModifyReturnValue(method = "getHurtSound", at = @At("RETURN"))
	private net.minecraft.sounds.SoundEvent nanotech$copyHurtSound(final net.minecraft.sounds.SoundEvent original, final DamageSource source) {
		final net.minecraft.world.entity.Mob standIn = com.jaymospowers.power.nanite.form.MobCopyRules.standIn((Player) (Object) this);
		if (standIn == null) {
			return original;
		}
		final net.minecraft.sounds.SoundEvent copied = ((LivingEntitySoundsInvoker) standIn).nanotech$hurtSound(source);
		return copied != null ? copied : original;
	}

	/** ...and when it dies. */
	@ModifyReturnValue(method = "getDeathSound", at = @At("RETURN"))
	private net.minecraft.sounds.SoundEvent nanotech$copyDeathSound(final net.minecraft.sounds.SoundEvent original) {
		final net.minecraft.world.entity.Mob standIn = com.jaymospowers.power.nanite.form.MobCopyRules.standIn((Player) (Object) this);
		if (standIn == null) {
			return original;
		}
		final net.minecraft.sounds.SoundEvent copied = ((LivingEntitySoundsInvoker) standIn).nanotech$deathSound();
		return copied != null ? copied : original;
	}

	/** Landing from a big fall: let the world side play the cube splash (a superhero landing takes no fall damage). */
	@Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
	private void nanotech$landing(final double fallDistance, final float multiplier, final DamageSource source, final CallbackInfoReturnable<Boolean> cir) {
		if ((Object) this instanceof ServerPlayer serverPlayer && NanoServer.onLanding(serverPlayer, fallDistance)) {
			cir.setReturnValue(false);
		}
	}
	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "actuallyHurt", at = @At("HEAD"), argsOnly = true)
	private float nanotech$stiffen(float damage, net.minecraft.server.level.ServerLevel level, net.minecraft.world.damagesource.DamageSource source, float original) {
		return (Object) this instanceof ServerPlayer player
			? com.jaymospowers.power.nanite.server.SuitSkin.hit(player, source, damage) : damage;
	}

	/** Dying with nanites in you where no body is left to keep your things: into a Nanite Cocoon instead of spilling (see CocoonServer). */
	@WrapOperation(method = "dropEquipment", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;dropAll()V"))
	private void nanotech$cocoon(final net.minecraft.world.entity.player.Inventory inventory, final Operation<Void> original) {
		if (!((Object) this instanceof ServerPlayer player) || !com.jaymospowers.power.nanite.server.CocoonServer.gather(player)) {
			original.call(inventory);
		}
	}
}
