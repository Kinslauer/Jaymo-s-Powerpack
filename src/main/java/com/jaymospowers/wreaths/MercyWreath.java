package com.jaymospowers.wreaths;

import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Indigo Mercy, the air wreath: it gets to people. It fills quickly by any lit beacon ({@link #passive}).
 * <ul>
 * <li><b>Blink</b>: you're where you look, if there's room for you there.</li>
 * <li><b>Exchange</b>: you and whoever you aim at change places. Not one of the great ones.</li>
 * <li><b>Rescue</b>: the worst hurt of your side within 32 blocks is brought to you, and mended.</li>
 * <li><b>Solace</b>: mends one friend you aim at, or you.</li>
 * </ul>
 */
final class MercyWreath implements WreathKit {
	static final String BLINK = "wreath_mercy_blink", EXCHANGE = "wreath_mercy_exchange", RESCUE = "wreath_mercy_rescue", SOLACE = "wreath_mercy_solace";
	static final int COLOR = SigilWreath.MERCY.color, PALE = 0xA5B0FF;

	// ---- tuning ----
	static final double BLINK_REACH = 24.0, BLINK_LEAST = 1.5, EXCHANGE_REACH = 32.0, RESCUE_REACH = 32.0, SOLACE_REACH = 24.0;
	static final float RESCUE_HEAL = 8.0F, SOLACE_HEAL = 10.0F;
	/** How near a beacon fills it (blocks), and by how much each time it's looked at: empty to full in under half a minute. */
	static final double BEACON = 8.0;
	static final int BEACON_GAIN = 40;

	@Override
	public List<String> moves() {
		return List.of(BLINK, EXCHANGE, RESCUE, SOLACE);
	}

	@Override
	public int cost(String move) {
		return switch (move) {
			case BLINK -> 16;
			case EXCHANGE -> 24;
			case RESCUE -> 34;
			default -> 24;
		};
	}

	@Override
	public String idle(String move) {
		return switch (move) {
			case BLINK -> "message.jaymospowers.sigil_wreath.no_room";
			case RESCUE, SOLACE -> "message.jaymospowers.sigil_wreath.no_need";
			default -> WreathKit.super.idle(move);
		};
	}

	@Override
	public void passive(ServerPlayer player, ItemStack wreath, int tick) {
		if (SigilWreaths.charge(wreath) < SigilWreaths.CAPACITY && beaconNear(player.level(), player.position())) {
			SigilWreaths.addCharge(wreath, BEACON_GAIN);
			WreathWork.motes(player.level(), player, PALE, 3);
		}
	}

	/** Whether a lit beacon stands within {@link #BEACON} of {@code at} (the few block entities of the chunks round it are looked through, not the blocks). */
	private static boolean beaconNear(ServerLevel level, Vec3 at) {
		int reach = (int) BEACON, x = (int) Math.floor(at.x), z = (int) Math.floor(at.z);
		for (int cx = x - reach >> 4; cx <= x + reach >> 4; cx++) {
			for (int cz = z - reach >> 4; cz <= z + reach >> 4; cz++) {
				if (!Loaded.made(level, new BlockPos(cx << 4, 0, cz << 4))) {
					continue;
				}
				for (BlockEntity block : level.getChunk(cx, cz).getBlockEntities().values()) {
					if (block instanceof BeaconBlockEntity beacon && !beacon.getBeamSections().isEmpty() && Vec3.atCenterOf(block.getBlockPos()).distanceTo(at) <= BEACON) {
						return true;
					}
				}
			}
		}
		return false;
	}

	@Override
	public boolean cast(Cast cast, String move) {
		return switch (move) {
			case BLINK -> blink(cast);
			case EXCHANGE -> exchange(cast);
			case RESCUE -> rescue(cast);
			case SOLACE -> solace(cast);
			default -> false;
		};
	}

	/** Whether {@code body} would fit standing at {@code at}: in the world, out of the walls and out of lava. */
	static boolean fits(ServerLevel level, Entity body, Vec3 at) {
		BlockPos pos = BlockPos.containing(at);
		AABB there = body.getBoundingBox().move(at.subtract(body.position()));
		return !level.isOutsideBuildHeight(pos) && level.getWorldBorder().isWithinBounds(pos) && Loaded.made(level, pos)
			&& !level.getFluidState(pos).is(FluidTags.LAVA) && level.noCollision(body, there);
	}

	/** The furthest place along {@code player}'s look where they'd fit, or null with none far enough to be worth it. */
	private static @Nullable Vec3 landing(ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition(), way = player.getLookAngle();
		for (double d = WreathWork.look(player, range).distanceTo(eye); d >= BLINK_LEAST; d -= 0.4) {
			Vec3 at = eye.add(way.scale(d));
			// (a look at the floor or a ledge's edge stands them on it)
			for (double down : new double[] {player.getEyeHeight(), 1.0, 0.5, 0.05}) {
				Vec3 feet = at.subtract(0.0, down, 0.0);
				if (feet.distanceTo(player.position()) >= BLINK_LEAST && fits(player.level(), player, feet)) {
					return feet;
				}
			}
		}
		return null;
	}

	private static void puff(ServerLevel level, Entity body, Vec3 at) {
		Vec3 middle = at.add(0.0, body.getBbHeight() * 0.5, 0.0);
		for (int i = 0; i < 3; i++) {
			double a = Math.PI * 2.0 * i / 3.0, b = a + 1.7;
			MagicFx.slash(level, middle.add(0.0, 0.3 * (i - 1), 0.0), middle.add(Math.cos(a), 0.3 * (i - 1), Math.sin(a)), middle.add(Math.cos(b), 0.3 * (i - 1), Math.sin(b)), 0.16F, PALE, 9);
		}
		MagicFx.ring(level, at.add(0.0, 0.1, 0.0), 1.5F, COLOR);
		WreathWork.sound(level, at, SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), 0.6F, 1.4F);
	}

	private static void move(Entity body, Vec3 to) {
		body.stopRiding();
		body.teleportTo(to.x, to.y, to.z);
		body.setDeltaMovement(Vec3.ZERO);
		body.resetFallDistance();
	}

	private static boolean blink(Cast cast) {
		return blinkFor(cast.player(), cast.strength());
	}

	/** Blink shared with {@link WayfarerStaffItem}. */
	static boolean blinkFor(ServerPlayer player, float strength) {
		ServerLevel level = player.level();
		Vec3 to = landing(player, BLINK_REACH * Math.min(1.0F, strength));
		if (to == null) {
			return false;
		}
		Vec3 from = player.position();
		puff(level, player, from);
		move(player, to);
		puff(level, player, to);
		MagicFx.beam(level, from.add(0.0, 1.0, 0.0), to.add(0.0, 1.0, 0.0), 0.08F, PALE, 6);
		WreathWork.sound(level, to, SoundEvents.BREEZE_JUMP, 0.8F, 1.2F);
		return true;
	}

	private static boolean exchange(Cast cast) {
		ServerPlayer player = cast.player();
		LivingEntity mark = WreathWork.aimed(player, EXCHANGE_REACH * Math.min(1.0F, cast.strength()), e -> !WreathWork.boss(e) && (WreathWork.friend(player, e) || WreathWork.fair(player, e)));
		return mark != null && exchangeWith(player, mark);
	}

	/** Exchange shared with {@link WayfarerStaffItem}. */
	static boolean exchangeWith(ServerPlayer player, LivingEntity mark) {
		if (WreathWork.boss(mark) || !(WreathWork.friend(player, mark) || WreathWork.fair(player, mark))) {
			return false;
		}
		ServerLevel level = player.level();
		Vec3 here = player.position(), there = mark.position();
		if (!fits(level, player, there) || !fits(level, mark, here)) {
			return false;
		}
		move(player, there);
		move(mark, here);
		puff(level, mark, here);
		puff(level, player, there);
		MagicFx.beam(level, here.add(0.0, 1.0, 0.0), there.add(0.0, 1.0, 0.0), 0.1F, COLOR, 8);
		return true;
	}

	private static boolean rescue(Cast cast) {
		ServerPlayer player = cast.player();
		ServerLevel level = cast.level();
		LivingEntity worst = null;
		for (LivingEntity body : WreathWork.friends(level, player, player.position(), RESCUE_REACH)) {
			if (body != player && !(body instanceof net.minecraft.world.entity.Mob mob && WreathAllies.follows(mob, player))
				&& (body.getHealth() < body.getMaxHealth() || Downed.isDowned(body)) && (worst == null || hurt(body) < hurt(worst))) {
				worst = body;
			}
		}
		if (worst == null) {
			return false;
		}
		Vec3 front = player.position().add(Vec3.directionFromRotation(0.0F, player.getYRot()).scale(1.2));
		Vec3 to = fits(level, worst, front) ? front : player.position(), from = worst.position();
		if (from.distanceTo(player.position()) > 2.0 && (to != front || fits(level, worst, to))) {
			puff(level, worst, from);
			move(worst, to);
			puff(level, worst, to);
			MagicFx.beam(level, from.add(0.0, 1.0, 0.0), to.add(0.0, 1.0, 0.0), 0.1F, PALE, 10);
		}
		worst.heal(RESCUE_HEAL * cast.strength());
		WreathWork.motes(level, worst, PALE, 12);
		WreathWork.sound(level, to, SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.3F);
		return true;
	}

	/** How much of its health {@code body} has; one who's down is worse off than anybody. */
	private static float hurt(LivingEntity body) {
		return Downed.isDowned(body) ? -1.0F : body.getHealth() / body.getMaxHealth();
	}

	private static boolean solace(Cast cast) {
		return solaceFor(cast.player(), cast.strength());
	}

	/** Solace shared with {@link WayfarerStaffItem}. */
	static boolean solaceFor(ServerPlayer player, float strength) {
		ServerLevel level = player.level();
		LivingEntity mark = WreathWork.aimed(player, SOLACE_REACH, e -> WreathWork.friend(player, e) && e.getHealth() < e.getMaxHealth());
		LivingEntity body = mark == null ? player : mark;
		if (!WreathWork.heal(body, SOLACE_HEAL * strength)) {
			return false;
		}
		if (body != player) {
			MagicFx.beam(level, WreathWork.chest(player), body.getBoundingBox().getCenter(), 0.07F, PALE, 12);
		}
		WreathWork.motes(level, body, PALE, 14);
		MagicFx.ring(level, body.position().add(0.0, 0.1, 0.0), 1.4F, COLOR);
		WreathWork.sound(level, body.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.2F, 1.0F);
		return true;
	}
}
