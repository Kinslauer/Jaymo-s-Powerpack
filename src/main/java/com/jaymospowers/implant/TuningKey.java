package com.jaymospowers.implant;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.xenoform.forms.RivetPulse;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The tuning key (Dege's picks, steam town implants; the Cyberpunk 2077 mod's quickhacks, kept to machines): turned at
 * what you look at, out to {@link #REACH}, it jams a machine. Its click is the arm's ({@link ArmTools}), once every
 * {@link ArmTools#KEY_WAIT} ticks.
 * <ul>
 * <li>A clockwork golem (or any machine Rivet's pulse shuts down, {@link RivetPulse#isMachine}): stalls for
 * {@link #GOLEM_TICKS}, and forgets you.</li>
 * <li>A body carrying a gun, a cannon, or an airship in the air (Jaymo's Kingdoms' {@code GunJams}): the gun misfires for
 * {@link #GUN_TICKS}; the airship's engine stalls for {@link #ENGINE_TICKS}, so she drifts and lets down and her guns
 * misfire.</li>
 * </ul>
 * Nothing there to jam: the key turns on nothing.
 */
final class TuningKey {
	static final double REACH = 24.0;
	static final int GOLEM_TICKS = 160, GUN_TICKS = 200, ENGINE_TICKS = 200;
	static final int COLOR = 0xC9A24A;

	private TuningKey() {
	}

	/** Turns {@code player}'s key, from their {@code slot} arm. Answers whether it jammed something. */
	static boolean turn(ServerPlayer player, ImplantSlot slot, ServerLevel level) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(REACH));
		BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double blockDist = block.getType() == HitResult.Type.MISS ? REACH : block.getLocation().distanceTo(eye);
		Vec3 stop = eye.add(look.scale(blockDist));
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, player, eye, stop,
			player.getBoundingBox().expandTowards(look.scale(blockDist)).inflate(1.0), e -> e != player && !e.isSpectator() && e.isAlive() && !e.getBoundingBox().contains(eye), 0.3F);
		Vec3 from = Implants.at(player, slot);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.PLAYERS, 0.7F, 1.6F);
		if (hit != null && jamEntity(player, level, hit.getEntity())) {
			MagicFx.beam(level, from, hit.getEntity().getBoundingBox().getCenter(), 0.04F, COLOR, 5);
			return true;
		}
		if (hit == null && block.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = block.getBlockPos();
			Object jammed = com.jaymospowers.compat.KingdomsCompat.call("GunJams", "jamBlock", new Class<?>[] {ServerPlayer.class, BlockPos.class, int.class},
				false, player, pos, GUN_TICKS);
			if (Boolean.TRUE.equals(jammed)) {
				MagicFx.beam(level, from, Vec3.atCenterOf(pos), 0.04F, COLOR, 5);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.key_jammed",
					Component.translatable("message.jaymospowers.implant.key_cannon")));
				return true;
			}
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.key_nothing"));
		return false;
	}

	private static boolean jamEntity(ServerPlayer player, ServerLevel level, Entity target) {
		if (target instanceof LivingEntity body && RivetPulse.isMachine(body)) {
			DarktideStatus.stun(body, GOLEM_TICKS);
			if (body instanceof Mob mob && mob.getTarget() == player) {
				mob.setTarget(null);
			}
			level.sendParticles(MagicFx.CRACKLE, body.getX(), body.getY() + body.getBbHeight() * 0.5, body.getZ(), 10, body.getBbWidth() * 0.4,
				body.getBbHeight() * 0.4, body.getBbWidth() * 0.4, 0.1);
			level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 1.0F, 0.6F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.key_jammed", body.getDisplayName()));
			return true;
		}
		Object what = com.jaymospowers.compat.KingdomsCompat.call("GunJams", "jam", new Class<?>[] {ServerPlayer.class, Entity.class, int.class, int.class},
			null, player, target, GUN_TICKS, ENGINE_TICKS);
		if (what instanceof String kind) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.key_jammed",
				"engine".equals(kind) ? Component.translatable("message.jaymospowers.implant.key_engine")
					: Component.translatable("message.jaymospowers.implant.key_gun", target.getDisplayName())));
			return true;
		}
		return false;
	}
}
