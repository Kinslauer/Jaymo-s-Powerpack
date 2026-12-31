package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.smoke.SmokeField;
import com.jaymospowers.power.smoke.SmokeParticles;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The flintlock guns going off: WeaponMod's musket (bayonet ones too), blunderbuss and flintlock pistol, the Void
 * Armory's flintlock, and Kingdoms' musketoon, fire cannon, handgonne and arquebus (which call {@link #weaponModFired} themselves). Each shot pours fire and smoke out of the muzzle for everyone nearby, and leaves smoke hanging
 * there after it (Tiv: "they need alotta smoke and fire to accompany the blast"). The shot is also marked on the shooter
 * ({@link #SHOT}, synced to every client), so the gun in their hand plays its fire animation
 * ({@code client/armory/guns/AnimatedGunModel}). Nothing about the shot itself changes: damage, range and reload are
 * WeaponMod's (or Arsenal's).
 * <pre>
 *   tick 0: flash, a cone of flame, curls of smoke and sparks out of the muzzle, and a cloud ahead of it
 *   then:   smoke keeps rolling out of the muzzle and drifting up, for the gun's LINGER ticks
 * </pre>
 * The smoke is the pack's own ({@link SmokeField}; Andy, 2026-12-31: "can we use our volumetric smoke instead of vanilla
 * particles?"): it rises, spreads, drifts on the wind, pools under a ceiling and parts as you move through it, and enough of it
 * hides you like any other smoke.
 */
public final class GunBlast {
	/** The guns and how big their blast is: flame, the cloud of smoke (blocks filled thick), curls of it, sparks, and how long it pours after. */
	public enum Gun {
		FLINTLOCK(14, 0.7F, 3, 3, 20, 0.9, 0.35),
		MUSKET(22, 1.4F, 5, 5, 30, 1.6, 0.6),
		BLUNDERBUSS(34, 2.4F, 7, 8, 40, 1.25, 0.8),
		/** Kingdoms' musketoon, the caravan guards' hand gun: a cannonball's worth of powder. */
		MUSKETOON(40, 3.0F, 8, 10, 50, 1.1, 0.7),
		/** Kingdoms' fire cannon, the Flame Avatars' gun: blaze fire, so far more flame than smoke. */
		FIRE_CANNON(60, 0.8F, 3, 16, 20, 1.1, 0.5),
		/** Kingdoms' early guns: the handgonne, a pot of loose powder on a pole (more smoke than fire), and the matchlock arquebus. */
		HANDGONNE(12, 2.0F, 6, 6, 44, 1.3, 0.75),
		ARQUEBUS(18, 1.3F, 5, 4, 30, 1.45, 0.6);

		final int flame, curls, sparks, linger;
		final float cloud;
		/** How far ahead of the eye the muzzle is (blocks), and how wide the flame's cone (its spread per block out). */
		final double reach, cone;

		Gun(int flame, float cloud, int curls, int sparks, int linger, double reach, double cone) {
			this.flame = flame;
			this.cloud = cloud;
			this.curls = curls;
			this.sparks = sparks;
			this.linger = linger;
			this.reach = reach;
			this.cone = cone;
		}

		/** WeaponMod's gun (or ours, our TaCZ flintlocks among them) by its id, or null if it isn't one of the flintlock guns. */
		public static @Nullable Gun of(ItemStack stack) {
			if (stack.isEmpty()) {
				return null;
			}
			Gun tacz = TaczFlintlocks.gun(stack);
			if (tacz != null) {
				return tacz;
			}
			String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
			if (path.equals("musketoon")) {
				return MUSKETOON;
			}
			if (path.equals("fire_cannon")) {
				return FIRE_CANNON;
			}
			if (path.equals("handgonne")) {
				return HANDGONNE;
			}
			if (path.equals("arquebus")) {
				return ARQUEBUS;
			}
			if (path.startsWith("musket")) {
				return MUSKET;
			}
			if (path.equals("blunderbuss")) {
				return BLUNDERBUSS;
			}
			return path.contains("flintlock") ? FLINTLOCK : null;
		}
	}

	/** How fast the flame leaves the muzzle, and the smoke (blocks per tick). */
	static final double FLAME_SPEED = 0.35;
	static final double SMOKE_SPEED = 0.12;
	/** The cloud opens this far ahead of the muzzle (blocks); this share of it pours out after the shot, a puff every so many ticks. */
	static final double CLOUD_AHEAD = 0.8;
	static final float LINGER_SHARE = 0.4F;
	static final int LINGER_EVERY = 5;
	/** How far the muzzle sits out to the side of the hand holding the gun, and below the eye (blocks). */
	static final double SIDE = 0.3;
	static final double DROP = 0.18;
	/** The flash's colour (ARGB). */
	static final int FLASH_COLOUR = 0xFFFFE0A0;

	/**
	 * When each hand's gun last fired (game time, -1 never). Synced, so that gun's model plays its fire and that arm jumps; one
	 * for each hand, as both can fire in the same tick.
	 */
	public record Shot(long main, long off) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Shot> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.LONG, Shot::main,
			ByteBufCodecs.LONG, Shot::off,
			Shot::new);

		public long time(boolean mainHand) {
			return mainHand ? this.main : this.off;
		}
	}

	public static final AttachmentType<Shot> SHOT = AttachmentRegistry.create(JaymosPowers.id("gun_shot"),
		builder -> builder.syncWith(Shot.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Smoke still rolling out of a muzzle after its shot. */
	private record Lingering(ServerLevel level, Vec3 muzzle, Vec3 dir, Gun gun, long start, LivingEntity shooter) {
	}

	private static final List<Lingering> LINGERING = new ArrayList<>();

	private GunBlast() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tickLingering());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LINGERING.clear());
	}

	/** A WeaponMod gun just fired (its shot's own effects are done): the blast, if it's one of the flintlock guns. */
	public static void weaponModFired(LivingEntity shooter, ItemStack stack) {
		Gun gun = Gun.of(stack);
		if (gun != null && shooter.level() instanceof ServerLevel) {
			InteractionHand hand = shooter.isUsingItem() ? shooter.getUsedItemHand()
				: shooter.getOffhandItem() == stack ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
			fired(shooter, hand, gun);
		}
	}

	/** {@code shooter} fired the {@code gun} in {@code hand}: fire and smoke out of its muzzle, and its fire animation. */
	public static void fired(LivingEntity shooter, InteractionHand hand, Gun gun) {
		if (!(shooter.level() instanceof ServerLevel level)) {
			return;
		}
		Shot last = shooter.getAttached(SHOT);
		shooter.setAttached(SHOT, hand == InteractionHand.MAIN_HAND ? new Shot(level.getGameTime(), last == null ? -1L : last.off())
			: new Shot(last == null ? -1L : last.main(), level.getGameTime()));
		Vec3 dir = shooter.getLookAngle();
		Vec3 muzzle = muzzle(shooter, hand, dir, gun);
		RandomSource random = level.getRandom();
		level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, FLASH_COLOUR), muzzle.x, muzzle.y, muzzle.z, 1, 0.0, 0.0, 0.0, 0.0);
		cone(level, ParticleTypes.FLAME, muzzle, dir, gun.flame, FLAME_SPEED, gun.cone, random);
		cone(level, ParticleTypes.SMALL_FLAME, muzzle, dir, gun.flame / 2, FLAME_SPEED * 1.3, gun.cone * 0.6, random);
		// the smoke: curls thrown out of the muzzle, and the cloud itself, a real one ({@link SmokeField}), ahead of it
		cone(level, SmokeParticles.WISP, muzzle, dir, gun.curls, SMOKE_SPEED * 1.5, gun.cone * 1.2, random);
		SmokeField.powder(level, muzzle.add(dir.scale(CLOUD_AHEAD)), gun.cloud * (1.0F - LINGER_SHARE), shooter);
		cone(level, ParticleTypes.LAVA, muzzle, dir, gun.sparks, 0.0, 0.0, random);
		// the pan's flash at the lock, by the shooter's hand
		Vec3 pan = muzzle.subtract(dir.scale(gun.reach * 0.6));
		level.sendParticles(SmokeParticles.WISP, pan.x, pan.y + 0.05, pan.z, 1, 0.03, 0.03, 0.03, 0.01);
		LINGERING.add(new Lingering(level, muzzle, dir, gun, level.getGameTime(), shooter));
	}

	/** Where the muzzle of a gun held in {@code hand} is: ahead of the eye, out to that hand's side, a little low. */
	static Vec3 muzzle(LivingEntity shooter, InteractionHand hand, Vec3 dir, Gun gun) {
		HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? shooter.getMainArm() : shooter.getMainArm().getOpposite();
		Vec3 right = dir.cross(new Vec3(0.0, 1.0, 0.0));
		right = right.lengthSqr() < 1.0E-6 ? new Vec3(1.0, 0.0, 0.0) : right.normalize();
		double side = arm == HumanoidArm.RIGHT ? SIDE : -SIDE;
		return shooter.getEyePosition().add(dir.scale(gun.reach)).add(right.scale(side)).add(0.0, -DROP, 0.0);
	}

	/** {@code count} particles thrown out of the muzzle along {@code dir}, spread over a cone. */
	private static void cone(ServerLevel level, ParticleOptions particle, Vec3 muzzle, Vec3 dir, int count, double speed, double spread,
		RandomSource random) {
		for (int i = 0; i < count; i++) {
			Vec3 v = dir.add(random.triangle(0.0, spread), random.triangle(0.0, spread), random.triangle(0.0, spread)).normalize();
			double s = speed * (0.4 + random.nextDouble() * 0.8);
			double along = random.nextDouble() * 0.3;
			level.sendParticles(particle, muzzle.x + v.x * along, muzzle.y + v.y * along, muzzle.z + v.z * along, 0, v.x, v.y, v.z, s);
		}
	}

	/** Every tick after a shot: smoke rolling out of the muzzle and drifting up, thinning as it goes. */
	private static void tickLingering() {
		for (Iterator<Lingering> it = LINGERING.iterator(); it.hasNext(); ) {
			Lingering smoke = it.next();
			long age = smoke.level().getGameTime() - smoke.start();
			if (age > smoke.gun().linger || age < 0) {
				it.remove();
				continue;
			}
			if (age == 0 || age % LINGER_EVERY != 0) {
				continue;
			}
			int pours = Math.max(1, smoke.gun().linger / LINGER_EVERY);
			Vec3 at = smoke.muzzle().add(smoke.dir().scale(0.2 + age * 0.03)).add(0.0, age * 0.02, 0.0);
			SmokeField.powder(smoke.level(), at, smoke.gun().cloud * LINGER_SHARE / pours, smoke.shooter());
			smoke.level().sendParticles(SmokeParticles.WISP, at.x, at.y, at.z, 0, 0.0, 1.0, 0.0, 0.03 * (1.0 - (double) age / smoke.gun().linger));
		}
	}
}
