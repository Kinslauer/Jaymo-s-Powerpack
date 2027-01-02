package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's pick (Immersive Aircraft, 2026-12-23): "A hard crash hurts the people inside under our downed and ragdoll rules,
 * and a wreck can be salvaged for parts." When one of its aircraft is wrecked (brought down by a crash, a shot, fire or
 * lava, not taken apart by hand), {@code mixin/aircraft/AircraftCrashMixin}:
 * <ul>
 * <li>Everyone aboard is thrown clear with the craft's speed and hurt as by a fall ({@link #crash}), the harder the wreck
 * the more: no longer only the pilot, and no longer never below half a heart. The rest is our own rules: a blow that would
 * kill puts the one hurt down if they can be downed (Jaymo's Powers), and a hard enough one sends them limp
 * (Jaymo's Kitchen).</li>
 * <li>It no longer drops whole. Its wreck scatters what it was built from, each piece surviving one time in
 * {@link #SALVAGE} ({@link #salvage}); its hold and upgrades come out as before.</li>
 * </ul>
 * Taking a craft apart by hand still gives it back whole.
 */
public final class AircraftWrecks {
	/** The hurt: at the least, and this much more for each of its healths the wreck took (a full health's crash about 16), to at most this. */
	static final float HURT_LEAST = 4.0F, HURT_PER = 12.0F, HURT_MOST = 30.0F;
	/** Thrown clear: this share of the craft's speed, and this much lift (blocks a tick). */
	static final double THROW_CARRY = 0.9, THROW_LIFT = 0.25;
	/** The chance each piece it was built from survives the wreck. */
	static final float SALVAGE = 0.5F;
	/** What each craft is built from (its recipes, the bamboo hopper's as the pack has it). */
	static final Map<String, List<Part>> BUILT = Map.of(
		"gyrodyne", List.of(new Part("sail", 2), new Part("hull", 2), new Part("propeller", 1)),
		"airship", List.of(new Part("sail", 6), new Part("hull", 2), new Part("engine", 1)),
		"cargo_airship", List.of(new Part("sail", 6), new Part("hull", 3), new Part("engine", 1), new Part("minecraft:chest", 4)),
		"warship", List.of(new Part("sail", 8), new Part("hull", 7), new Part("engine", 3), new Part("industrial_gears", 1), new Part("minecraft:chest", 4)),
		"quadrocopter", List.of(new Part("propeller", 4), new Part("engine", 1), new Part("minecraft:bamboo", 4)),
		"bamboo_hopper", List.of(new Part("propeller", 2), new Part("hull", 1), new Part("engine", 1), new Part("minecraft:bamboo_block", 5)),
		"biplane", List.of(new Part("hull", 3), new Part("engine", 1), new Part("propeller", 1)));

	/** A piece of a craft and how many it takes (its own items by path, others by full id). */
	record Part(String id, int count) {
		Item item() {
			Identifier key = id.contains(":") ? Identifier.parse(id) : Identifier.fromNamespaceAndPath(AircraftCompat.MOD, id);
			return BuiltInRegistries.ITEM.getValue(key);
		}
	}

	private AircraftWrecks() {
	}

	/** {@code aircraft} is wrecked, having taken {@code amount} of its health in the last blow: everyone aboard is thrown clear and hurt. */
	public static void crash(Entity aircraft, ServerLevel level, float amount) {
		List<Entity> aboard = new ArrayList<>(aircraft.getPassengers());
		if (aboard.isEmpty()) {
			return;
		}
		Vec3 speed = aircraft.getDeltaMovement();
		float hurt = Mth.clamp(HURT_LEAST + HURT_PER * amount, HURT_LEAST, HURT_MOST);
		for (Entity rider : aboard) {
			rider.stopRiding();
			rider.setDeltaMovement(speed.scale(THROW_CARRY).add(0.0, THROW_LIFT, 0.0));
			rider.needsSync = true;
			rider.syncVelocity = true;
			if (rider instanceof LivingEntity living) {
				living.hurtServer(level, level.damageSources().fall(), hurt);
			}
		}
	}

	/** What survives of {@code aircraft}'s build, scattered where it was wrecked. */
	public static void salvage(Entity aircraft, ServerLevel level) {
		String path = BuiltInRegistries.ENTITY_TYPE.getKey(aircraft.getType()).getPath();
		List<Part> parts = BUILT.get(path);
		if (parts == null) {
			return;
		}
		for (Part part : parts) {
			Item item = part.item();
			if (item == Items.AIR) {
				continue;
			}
			int kept = 0;
			for (int i = 0; i < part.count(); i++) {
				if (level.getRandom().nextFloat() < SALVAGE) {
					kept++;
				}
			}
			if (kept > 0) {
				ItemEntity drop = new ItemEntity(level, aircraft.getX(), aircraft.getY() + 0.5, aircraft.getZ(), new ItemStack(item, kept));
				drop.setDefaultPickUpDelay();
				level.addFreshEntity(drop);
			}
		}
	}
}
