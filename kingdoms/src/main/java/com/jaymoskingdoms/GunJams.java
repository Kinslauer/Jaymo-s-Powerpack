package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Sidearms;
import com.jaymoskingdoms.sailing.Ship;
import com.jaymoskingdoms.sailing.ShipCannonBlock;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Jammed guns and engines: Jaymo's Powers' tuning key (its steam town implants) turned on a gun, a cannon or an airship.
 * <ul>
 * <li>A body carrying a gun (an early gun, a musket, a musketoon, a pirate's pistol, any TaCZ gun: Andy's gun jam picks,
 * 2026-12-18, the future's guns too, TaczPerks and Powers' FutureGuns): for a while every shot it tries
 * misfires with a click and a puff ({@link #misfire}). A player's gun is also held still by the item's cooldown.</li>
 * <li>A cannon (a {@link ShipCannonBlock}, on land or aboard): it misfires the same way.</li>
 * <li>An airship in the air: her engine stalls ({@link Ship#jam}): nobody can steer her, she drifts and lets down, and her
 * guns misfire.</li>
 * </ul>
 */
public final class GunJams {
	/** Bodies whose guns are jammed, and cannons, till this game time. */
	private static final Map<UUID, Long> BODIES = new HashMap<>();
	private static final Map<BlockPos, Long> CANNONS = new HashMap<>();

	private GunJams() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BODIES.clear();
			CANNONS.clear();
		});
	}

	/** Whether {@code shooter}'s gun is jammed just now. */
	public static boolean jammed(Entity shooter) {
		Long until = BODIES.get(shooter.getUUID());
		if (until == null) {
			return false;
		}
		if (shooter.level().getGameTime() >= until) {
			BODIES.remove(shooter.getUUID());
			return false;
		}
		return true;
	}

	/** Whether a cannon firing from {@code centre} (aboard {@code ship}, or none) is jammed just now. */
	public static boolean cannonJammed(ServerLevel level, Vec3 centre, @Nullable Ship ship) {
		if (ship != null && ship.jammed()) {
			return true;
		}
		BlockPos pos = BlockPos.containing(centre);
		Long until = CANNONS.get(pos);
		if (until == null) {
			return false;
		}
		if (level.getGameTime() >= until) {
			CANNONS.remove(pos);
			return false;
		}
		return true;
	}

	/** A jammed gun's try: a click and a puff of smoke at {@code at}, nothing fired. */
	public static void misfire(ServerLevel level, Vec3 at, @Nullable Entity shooter) {
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 5, 0.06, 0.06, 0.06, 0.01);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.7F, 0.8F);
		if (shooter instanceof ServerPlayer player) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.gun_jammed"));
		}
	}

	/** {@link #misfire} at {@code shooter}'s hands. */
	static void misfire(ServerLevel level, LivingEntity shooter) {
		misfire(level, shooter.getEyePosition().add(shooter.getLookAngle().scale(0.6)).add(0.0, -0.2, 0.0), shooter);
	}

	/**
	 * Powers' tuning key, turned on {@code target} by {@code by}: jams a flying airship's engine for {@code engineTicks}, or
	 * the gun a body carries for {@code gunTicks}. Answers what was jammed ({@code "engine"} or {@code "gun"}), or null.
	 */
	public static @Nullable String jam(ServerPlayer by, Entity target, int gunTicks, int engineTicks) {
		if (!(by.level() instanceof ServerLevel level)) {
			return null;
		}
		if (target instanceof Ship ship) {
			if (!ship.flying()) {
				return null;
			}
			ship.jam(engineTicks);
			Vec3 at = ship.position();
			level.playSound(null, at.x, at.y, at.z, SoundEvents.CHAIN_BREAK, SoundSource.NEUTRAL, 1.5F, 0.5F);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y + 1.0, at.z, 20, 1.5, 0.6, 1.5, 0.02);
			return "engine";
		}
		if (target instanceof LivingEntity body && armed(body)) {
			BODIES.put(body.getUUID(), level.getGameTime() + gunTicks);
			if (body instanceof Player player) {
				for (ItemStack held : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
					if (Sidearms.gun(held)) {
						player.getCooldowns().addCooldown(held, gunTicks);
					}
				}
			}
			misfire(level, body.getEyePosition().add(0.0, -0.3, 0.0), null);
			return "gun";
		}
		return null;
	}

	/** Powers' tuning key, turned on the block at {@code pos}: jams a cannon for {@code ticks}. Answers whether it did. */
	public static boolean jamBlock(ServerPlayer by, BlockPos pos, int ticks) {
		if (!(by.level() instanceof ServerLevel level) || !(level.getBlockState(pos).getBlock() instanceof ShipCannonBlock)) {
			return false;
		}
		CANNONS.put(pos.immutable(), level.getGameTime() + ticks);
		misfire(level, Vec3.atCenterOf(pos), null);
		return true;
	}

	/** Whether {@code body} carries a gun: in a hand, slung, or a pirate's pistols. */
	static boolean armed(LivingEntity body) {
		return Sidearms.gun(body.getMainHandItem()) || Sidearms.gun(body.getOffhandItem()) || TaczGuns.any(body.getMainHandItem())
			|| TaczGuns.any(body.getOffhandItem()) || EarlyGuns.gunner(body)
			|| Pirates.isPirate(body);
	}
}
