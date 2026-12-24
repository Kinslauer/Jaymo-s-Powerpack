package com.jaymoskitchen.climate;

import com.jaymoskitchen.JaymosKitchen;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Warmth and cold that come from things rather than the land (Andy's Cold Sweat picks, 2026-12-24; Cold Sweat's ideas,
 * by Mikul, written afresh on our body heat):
 * <ul>
 * <li>Hot and cold creatures near you ({@link #creatures}): a blaze, a magma cube or a strider gives off heat, a stray, a
 * snow golem or a frost giant cold, strongest beside them and gone {@link #REACH} blocks off, each solid block between
 * you halving it again. The data tags {@code jaymoskitchen:warm_creatures} and {@code cold_creatures} say which.</li>
 * <li>What you carry ({@link #carried}): a lava bucket or magma block in your pack takes the edge off the cold, ice and
 * snow off the heat ({@code jaymoskitchen:warms_in_pack}, {@code cools_in_pack}), more with more of it, up to
 * {@link #PACK_MOST}. What's in your hands already counts as held ({@link BodyHeat#WARMS_IN_HAND}).</li>
 * </ul>
 */
public final class CreatureHeat {
	/** What a hot or cold creature gives off beside you, in body heat; how far it reaches; most counted; the sum's most. */
	static final float CREATURE = 14.0F;
	static final int REACH = 7, MOST_LOOKED = 10;
	static final float CREATURES_MOST = 20.0F;
	/** Each carried item of the tags (a whole stack counts once per item), up to {@code PACK_MOST} each way. */
	static final float PACK_EACH = 2.0F, PACK_MOST = 8.0F;

	static final TagKey<EntityType<?>> WARM_CREATURES = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("warm_creatures")),
		COLD_CREATURES = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("cold_creatures"));
	static final TagKey<Item> WARMS_IN_PACK = TagKey.create(Registries.ITEM, JaymosKitchen.id("warms_in_pack")),
		COOLS_IN_PACK = TagKey.create(Registries.ITEM, JaymosKitchen.id("cools_in_pack"));

	private CreatureHeat() {
	}

	/** The push of the hot and cold creatures in reach of {@code player}, in body heat (warm positive). */
	static float creatures(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		List<Entity> near = level.getEntities(player, new AABB(eye, eye).inflate(REACH),
			e -> e.isAlive() && (e.is(WARM_CREATURES) || e.is(COLD_CREATURES)));
		float sum = 0.0F;
		int looked = 0;
		for (Entity e : near) {
			if (++looked > MOST_LOOKED) {
				break;
			}
			Vec3 at = e.getBoundingBox().getCenter();
			double dist = at.distanceTo(eye);
			if (dist >= REACH) {
				continue;
			}
			float push = CREATURE * (1.0F - (float) dist / REACH);
			push /= 1 << Math.min(4, wallsBetween(level, eye, at));
			sum += e.is(WARM_CREATURES) ? push : -push;
		}
		return Math.max(-CREATURES_MOST, Math.min(CREATURES_MOST, sum));
	}

	/** Solid blocks along the line from {@code from} to {@code to}, looked at once a block. */
	private static int wallsBetween(ServerLevel level, Vec3 from, Vec3 to) {
		Vec3 step = to.subtract(from);
		int steps = (int) Math.ceil(step.length());
		if (steps <= 1) {
			return 0;
		}
		step = step.scale(1.0 / steps);
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		int walls = 0;
		long last = Long.MIN_VALUE;
		for (int i = 1; i < steps; i++) {
			Vec3 p = from.add(step.scale(i));
			at.set(p.x, p.y, p.z);
			if (at.asLong() == last) {
				continue;
			}
			last = at.asLong();
			if (level.getBlockState(at).isSolidRender()) {
				walls++;
			}
		}
		return walls;
	}

	/** How many warm ({@code warm}) or cool things {@code player} carries outside their hands, as a push in body heat (0 or more). */
	static float carried(ServerPlayer player, boolean warm) {
		Inventory inventory = player.getInventory();
		TagKey<Item> tag = warm ? WARMS_IN_PACK : COOLS_IN_PACK;
		int selected = inventory.getSelectedSlot();
		float push = 0.0F;
		// the main inventory and hotbar only (36 slots): armour and the off hand aren't carried, and the held slot is in a hand
		for (int i = 0; i < Inventory.INVENTORY_SIZE && push < PACK_MOST; i++) {
			if (i == selected) {
				continue;
			}
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && stack.is(tag)) {
				push += PACK_EACH * stack.getCount();
			}
		}
		return Math.min(PACK_MOST, push);
	}
}
