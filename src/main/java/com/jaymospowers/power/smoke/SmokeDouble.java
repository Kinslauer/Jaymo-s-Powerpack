package com.jaymospowers.power.smoke;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.PickKit;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Sneak + G, Smoke Double (Andy's pick, 2026-12-02): you leave a copy of yourself made of smoke where you stand, in your
 * pose and your skin (a vanilla mannequin, drawn grey and smoky by the client because it carries {@link #DOUBLE}), and go
 * on as normal. Every mob within {@link #LURE_RANGE} blocks that was after you, and every hostile one round it, goes
 * after the copy for {@link #TICKS}. Struck, it bursts into a cloud of your smoke; at the end of its time it comes apart
 * the same way. Cooldown {@link #COOLDOWN} ({@link SmokeState#DOUBLE} on the HUD state).
 */
public final class SmokeDouble {
	static final int TICKS = 120;
	static final int COOLDOWN = 400;
	static final double LURE_RANGE = 24.0;
	static final int LURE_EVERY = 5;
	/** Smoke trailing off the copy each tick, and the cloud it bursts into. */
	static final float WISP = 0.05F, BURST = 12.0F;
	static final float EXHAUSTION = 1.0F;
	/** The mannequin's tag, so one left over from a restart can be swept away. */
	public static final String TAG = "jaymospowers_smoke_double";

	/** On the copy, synced to everyone: drawn grey and smoky. */
	public static final AttachmentType<Boolean> DOUBLE = AttachmentRegistry.create(JaymosPowers.id("smoke_double"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/**
	 * Power parity 7 (Andy's picks, 2026-12-09): cast at Flourish tier {@link #FOLLOW_TIER} or higher, the copy fights
	 * beside you instead of standing as a lure: it keeps {@link #BESIDE} blocks off your right shoulder, and each of your
	 * blows is echoed by it {@link #ECHO_DELAY} ticks later at {@link #ECHO_SHARE} of the damage, on the same foe, if the
	 * foe is within {@link #ECHO_REACH} blocks of it. Struck, it still bursts.
	 */
	static final int FOLLOW_TIER = 4, ECHO_DELAY = 10;
	static final double BESIDE = 1.4, ECHO_REACH = 4.0, KEEP_UP = 0.45;
	static final float ECHO_SHARE = 0.5F;

	private record Copy(ServerLevel level, UUID copy, long until, boolean follows) {
	}

	/** A blow the copy will echo: whose copy, on whom, how hard, when. */
	private record Echo(UUID owner, LivingEntity foe, float damage, long at) {
	}

	private static final java.util.List<Echo> ECHOES = new java.util.ArrayList<>();
	/** Set while an echo lands, so it isn't echoed again. */
	private static boolean echoing;

	private static final Map<UUID, Copy> ACTIVE = new HashMap<>();

	private SmokeDouble() {
	}

	/** The mannequin's skin, which only a mannequin's own code may set: read through a subclass that's never made. */
	private abstract static class Profile extends Mannequin {
		private Profile(Level level) {
			super(level);
		}

		static EntityDataAccessor<ResolvableProfile> key() {
			return DATA_PROFILE;
		}
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SmokeDouble::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Copy copy : ACTIVE.values()) {
				Entity entity = copy.level.getEntity(copy.copy);
				if (entity != null) {
					entity.discard();
				}
			}
			ACTIVE.clear();
			ECHOES.clear();
		});
		// the owner's blows, for a following copy to echo
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (echoing || blocked || base <= 0.0F || !(source.getEntity() instanceof ServerPlayer player) || source.getDirectEntity() != player
				|| entity == player || entity instanceof Mannequin) {
				return;
			}
			Copy copy = ACTIVE.get(player.getUUID());
			if (copy != null && copy.follows && entity.isAlive()) {
				ECHOES.add(new Echo(player.getUUID(), entity, base * ECHO_SHARE, copy.level.getGameTime() + ECHO_DELAY));
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mannequin && entity.entityTags().contains(TAG) && !isCopy(entity.getUUID())) {
				entity.discard();
			}
		});
		// a blow to the copy bursts it and does nothing else
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof Mannequin && entity.entityTags().contains(TAG) && entity.level() instanceof ServerLevel level) {
				burst(level, entity, owner(level, entity.getUUID()));
				return false;
			}
			return true;
		});
	}

	private static boolean isCopy(UUID id) {
		for (Copy copy : ACTIVE.values()) {
			if (copy.copy.equals(id)) {
				return true;
			}
		}
		return false;
	}

	private static ServerPlayer owner(ServerLevel level, UUID copy) {
		for (Map.Entry<UUID, Copy> entry : ACTIVE.entrySet()) {
			if (entry.getValue().copy.equals(copy)) {
				return level.getServer().getPlayerList().getPlayer(entry.getKey());
			}
		}
		return null;
	}

	static void cast(ServerPlayer player) {
		ServerLevel level = player.level();
		if (!SmokePower.ready(player, SmokeState.DOUBLE)) {
			long left = SmokePower.state(player).left(SmokeState.DOUBLE, level.getGameTime());
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymospowers.smoke_double_wait", (left + 19) / 20)
				.withStyle(net.minecraft.ChatFormatting.GRAY));
			return;
		}
		forget(player);
		Mannequin copy = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (copy == null) {
			return;
		}
		copy.getEntityData().set(Profile.key(), ResolvableProfile.createResolved(player.getGameProfile()));
		copy.addTag(TAG);
		copy.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
		copy.setYHeadRot(player.getYHeadRot());
		copy.setYBodyRot(player.yBodyRot);
		copy.setPose(player.getPose());
		copy.setShiftKeyDown(false);
		copy.setAttached(DOUBLE, true);
		if (!level.addFreshEntity(copy)) {
			return;
		}
		boolean follows = com.jaymospowers.combat.Flourish.tier(player) >= FOLLOW_TIER;
		ACTIVE.put(player.getUUID(), new Copy(level, copy.getUUID(), level.getGameTime() + TICKS, follows));
		SmokePower.cooldown(player, SmokeState.DOUBLE, COOLDOWN);
		player.causeFoodExhaustion(EXHAUSTION);
		Vec3 mid = copy.position().add(0.0, 1.0, 0.0);
		SmokeField.puff(level, mid, 1.0F, player);
		level.sendParticles(SmokeParticles.puff(player, ParticleTypes.LARGE_SMOKE), mid.x, mid.y, mid.z, 18, 0.3, 0.6, 0.3, 0.02);
		level.playSound(null, mid.x, mid.y, mid.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.7F, 0.6F);
		if (!follows) {
			lure(player, copy);
		}
		com.jaymospowers.core.trials.PowerTrials.count(player, "smoke.double", 1);
	}

	/** The copy comes apart now (its maker left, went down, or made a new one). */
	static void forget(ServerPlayer player) {
		Copy old = ACTIVE.remove(player.getUUID());
		if (old != null) {
			Entity entity = old.level.getEntity(old.copy);
			if (entity != null) {
				burst(old.level, entity, player);
			}
		}
	}

	/** Mobs after the maker, and hostile ones round the copy, go for the copy instead. */
	private static void lure(ServerPlayer owner, LivingEntity copy) {
		for (Mob mob : ((ServerLevel)copy.level()).getEntitiesOfClass(Mob.class, copy.getBoundingBox().inflate(LURE_RANGE),
			m -> m.isAlive() && (m.getTarget() == owner || m instanceof Enemy) && PickKit.foe(owner, m))) {
			mob.setTarget(copy);
		}
	}

	private static void tick(MinecraftServer server) {
		if (!ECHOES.isEmpty()) {
			echoes(server);
		}
		if (ACTIVE.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Copy>> it = ACTIVE.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Copy> entry = it.next();
			Copy copy = entry.getValue();
			ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
			Entity entity = copy.level.getEntity(copy.copy);
			if (!(entity instanceof Mannequin image) || !image.isAlive()) {
				it.remove();
				continue;
			}
			long now = copy.level.getGameTime();
			if (owner == null || !owner.isAlive() || now >= copy.until) {
				it.remove();
				burst(copy.level, image, owner);
				continue;
			}
			// it smokes as it stands, and keeps the mobs on it
			Vec3 at = image.position().add(0.0, 0.4 + copy.level.getRandom().nextDouble() * 1.4, 0.0);
			SmokeField.puff(copy.level, at, WISP, owner);
			if (copy.follows) {
				follow(owner, image);
			} else if (now % LURE_EVERY == 0) {
				lure(owner, image);
			}
		}
	}

	/** A following copy closes on its place off {@code owner}'s right shoulder, facing the way they face. */
	private static void follow(ServerPlayer owner, Mannequin image) {
		if (image.level() != owner.level() || image.distanceToSqr(owner) > 32.0 * 32.0) {
			image.snapTo(owner.getX(), owner.getY(), owner.getZ(), owner.getYRot(), owner.getXRot());
			return;
		}
		Vec3 right = Vec3.directionFromRotation(0.0F, owner.getYRot() + 90.0F);
		Vec3 spot = owner.position().add(right.scale(BESIDE));
		Vec3 at = image.position().lerp(spot, KEEP_UP);
		image.snapTo(at.x, at.y, at.z, owner.getYRot(), owner.getXRot());
		image.setYHeadRot(owner.getYHeadRot());
		image.setYBodyRot(owner.yBodyRot);
		image.setPose(owner.getPose());
	}

	/** The echoes that are due land, from the copy. */
	private static void echoes(MinecraftServer server) {
		for (Iterator<Echo> it = ECHOES.iterator(); it.hasNext();) {
			Echo echo = it.next();
			Copy copy = ACTIVE.get(echo.owner);
			ServerPlayer owner = server.getPlayerList().getPlayer(echo.owner);
			if (copy == null || owner == null || !echo.foe.isAlive() || echo.foe.level() != copy.level) {
				it.remove();
				continue;
			}
			if (copy.level.getGameTime() < echo.at) {
				continue;
			}
			it.remove();
			if (!(copy.level.getEntity(copy.copy) instanceof Mannequin image) || image.distanceTo(echo.foe) > ECHO_REACH) {
				continue;
			}
			image.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			echo.foe.setInvulnerableTime(0);
			echoing = true;
			try {
				echo.foe.hurtServer(copy.level, owner.damageSources().playerAttack(owner), echo.damage);
			} finally {
				echoing = false;
			}
			Vec3 at = echo.foe.position().add(0.0, echo.foe.getBbHeight() * 0.5, 0.0);
			copy.level.sendParticles(SmokeParticles.puff(owner, ParticleTypes.LARGE_SMOKE), at.x, at.y, at.z, 6, 0.2, 0.3, 0.2, 0.02);
			copy.level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.6F, 0.7F);
		}
	}

	/** The copy comes apart into a cloud of its maker's smoke. */
	private static void burst(ServerLevel level, Entity entity, ServerPlayer owner) {
		if (entity.isRemoved()) {
			return;
		}
		Vec3 at = entity.position().add(0.0, 1.0, 0.0);
		SmokeField.puff(level, at, owner != null ? BURST : BURST * SmokeField.MOVE_SMOKE, owner);
		level.sendParticles(owner != null ? SmokeParticles.puff(owner, ParticleTypes.LARGE_SMOKE) : ParticleTypes.LARGE_SMOKE,
			at.x, at.y, at.z, 30, 0.35, 0.7, 0.35, 0.06);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 0.5F);
		entity.discard();
	}
}
