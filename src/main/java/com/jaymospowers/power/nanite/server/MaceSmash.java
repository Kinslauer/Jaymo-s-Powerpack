package com.jaymospowers.power.nanite.server;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.Friendly;
import com.jaymospowers.power.nanite.form.Inside;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.SuitEnchants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A mace inside your nanites makes the superhero landing a real smash: the mace's own damage for the fall at the
 * middle (less toward the edge, Density adding to it the mace's way), over an area that grows with the fall; it spares
 * pets, villagers, golems and allays (see Friendly; players too, where players can't hurt each other); it wears the mace
 * like a smash would; and the ground gives: a crater of the soft stuff (dirt, grass, sand, gravel, snow, leaves,
 * plants), some of it thrown out to land in a ring, the rest breaking into drops. Stone and anything harder stays, so
 * does anything that holds something (a chest, a pot), crops, and the ground under anything that stays (no floating
 * chests or walls). Only where you could break blocks yourself.
 */
public final class MaceSmash {
	private MaceSmash() {
	}

	/** The area's reach (blocks): 3, and a quarter of a block more for each block fallen, up to this. */
	public static final double MAX_RADIUS = 12.0;
	/** The crater: as wide as a sixth of the fall (and a bit), up to this; deeper for long falls. */
	public static final int MAX_CRATER = 6;
	/** At most this many lumps thrown out at once (the rest break into drops). */
	public static final int MAX_THROWN = 40;

	/**
	 * The mace inside, if there's one that isn't about to break (EMPTY if not). Only the game's mace: the pack's own maces,
	 * hammers and staves go in as this kind, and none of them hits harder for a fall.
	 */
	public static ItemStack mace(final Player player) {
		final ItemStack mace = Inside.of(player).get(InsideKind.MACE);
		return !(mace.getItem() instanceof MaceItem) || mace.isDamageableItem() && mace.nextDamageWillBreak() ? ItemStack.EMPTY : mace;
	}

	public static double radius(final double fall) {
		return Math.min(MAX_RADIUS, 3.0 + fall * 0.25);
	}

	/**
	 * The mace's own smash for this fall, at the middle: its hit (a fist's 1 and what the mace adds), then 4 for each of
	 * the first 3 blocks fallen, 2 for each of the next 5, 1 for each after, and Density's half a point a level a block.
	 */
	public static float damage(final ItemStack mace, final double fall, final int density, final double near) {
		final double[] hit = {1.0};
		mace.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
			if (attribute.is(Attributes.ATTACK_DAMAGE) && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
				hit[0] += modifier.amount();
			}
		});
		final double bonus = fall <= 3.0 ? 4.0 * fall : fall <= 8.0 ? 12.0 + 2.0 * (fall - 3.0) : 22.0 + (fall - 8.0);
		return (float) ((hit[0] + bonus + 0.5 * density * fall) * (0.3 + 0.7 * near));
	}

	/** What the hits count as made with: the mace, with the landing's enchantments switched on on top (Breach, Wind Burst...). */
	public static ItemStack weapon(final Player player, final ItemStack mace) {
		final ItemStack weapon = mace.copyWithCount(1);
		weapon.set(DataComponents.ENCHANTMENTS, SuitEnchants.onTop(SuitEnchants.of(mace), SuitEnchants.active(player, SuitEnchants.Part.LANDING)));
		return weapon;
	}

	/**
	 * Does the smash hit this? Not you, an armor stand, anybody's pets, villagers and traders, golems, allays,
	 * happy ghasts; players only where players can hurt each other.
	 */
	public static boolean hits(final ServerPlayer player, final LivingEntity target) {
		return target != player && target.isAlive() && !target.isSpectator() && !(target instanceof ArmorStand)
			&& !Friendly.spared(target, player);
	}

	/** The smash hit something: the mace wears a point (spared now and then by the nanites' Unbreaking). */
	public static void wear(final ServerPlayer player, final ItemStack mace) {
		if (!player.hasInfiniteMaterials() && !SuitEnchants.spares(player, player.getRandom(), mace)) {
			mace.hurtAndBreak(1, player, EquipmentSlot.MAINHAND);
			InsideServer.touched(player);
		}
	}

	/** The ground gives: a bowl of the soft stuff around where you came down. */
	public static void crater(final ServerPlayer player, final double fall) {
		if (!player.mayBuild()) {
			return;
		}
		final ServerLevel level = player.level();
		final int radius = (int) Math.min(MAX_CRATER, 1.5 + fall / 6.0);
		final int depth = fall > 30.0 ? 3 : fall > 15.0 ? 2 : 1;
		final BlockPos center = BlockPos.containing(player.getX(), player.getY() - 0.5, player.getZ());
		final List<BlockPos> soft = new ArrayList<>();
		for (int dx = -radius; dx <= radius; dx++) {
			for (int dz = -radius; dz <= radius; dz++) {
				final double out = Math.sqrt(dx * dx + dz * dz) / (radius + 0.5);
				if (out > 1.0) {
					continue;
				}
				// plants on top, then the bowl, deepest in the middle; a column stops at the first thing that stays, so
				// nothing that stays (a chest, a wall, a crop, stone) is ever left floating over a hole
				final int deep = (int) Math.ceil(depth * (1.0 - out * out));
				for (int dy = 1; dy >= -deep + 1; dy--) {
					final BlockPos pos = center.offset(dx, dy, dz);
					final BlockState state = level.getBlockState(pos);
					if (dy == 1 && state.isAir()) {
						continue;
					}
					if (!(dy == 1 ? plant(level, pos, state) : soft(level, pos, state)) || !BreakCheck.mayBreak(player, level, pos, state)) {
						break;
					}
					soft.add(pos.immutable());
				}
			}
		}
		soft.sort(Comparator.comparingDouble(pos -> pos.distSqr(center)));
		int thrown = 0;
		int broken = 0;
		for (BlockPos pos : soft) {
			final BlockState state = level.getBlockState(pos);
			final boolean ground = !plant(level, pos, state) && !state.is(BlockTags.LEAVES);
			if (ground && thrown < MAX_THROWN && player.getRandom().nextFloat() < 0.45F && level.getBlockState(pos.above()).isAir()) {
				// thrown out, to land in a ring
				final FallingBlockEntity lump = FallingBlockEntity.fall(level, pos, state);
				final double dx = pos.getX() + 0.5 - player.getX();
				final double dz = pos.getZ() + 0.5 - player.getZ();
				final double length = Math.max(0.3, Math.sqrt(dx * dx + dz * dz));
				final double speed = 0.35 + player.getRandom().nextDouble() * 0.35;
				lump.setDeltaMovement(new Vec3(dx / length * speed, 0.45 + player.getRandom().nextDouble() * 0.35, dz / length * speed));
				lump.needsSync = true;
				thrown++;
			} else {
				level.destroyBlock(pos, true, player);
				broken++;
			}
		}
		if (thrown + broken > 0) {
			NaniteBody.event("[nanotech] {}'s mace smash left a crater: {} lumps thrown, {} broken", player.getName().getString(), thrown, broken);
		}
	}

	/** Soft ground: dirt, grass, sand, gravel, clay, mud, snow and the like, and leaves (nothing that holds anything, nothing harder). */
	private static boolean soft(final ServerLevel level, final BlockPos pos, final BlockState state) {
		if (state.isAir() || state.hasBlockEntity() || !state.getFluidState().isEmpty()) {
			return false;
		}
		final float hardness = state.getDestroySpeed(level, pos);
		return hardness >= 0.0F && hardness <= 1.0F && (state.is(BlockTags.MINEABLE_WITH_SHOVEL) || state.is(BlockTags.LEAVES) || plant(level, pos, state));
	}

	/** Plants: grass, ferns, flowers, saplings, snow layers and the like (not crops: farms stay). */
	private static boolean plant(final ServerLevel level, final BlockPos pos, final BlockState state) {
		return !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity() && !state.is(BlockTags.FIRE)
			&& !state.is(BlockTags.CROPS) && state.getDestroySpeed(level, pos) >= 0.0F
			&& (state.is(BlockTags.REPLACEABLE) || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS));
	}

	/** The thud of the mace coming down (heavier for a long fall). */
	public static void sound(final ServerPlayer player, final double fall) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
			fall > 5.0 ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 1.0F, 1.0F);
	}
}
