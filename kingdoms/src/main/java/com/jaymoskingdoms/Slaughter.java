package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.ShutIn;
import com.jaymoskingdoms.world.animals.StrayLeading;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "i want to see butchers preparing meat". A butcher with no meat in the stores goes out to the herd, if
 * there's one to spare ({@link #KEEP} grown ones of a kind are left), slaughters it and carries the meat back to their block,
 * to be cut up and cooked there ({@link WorkScenes}). Where a free meat hook is near, the carcass is left whole for it
 * (Kitchen's own butchery). Never a named, led or ridden beast, nor one in anything a player built.
 */
final class Slaughter {
	static final int HERD = 24, KEEP = 4, GIVE_UP = 600, REST = 1200;
	static final double REACH = 2.4, BACK = 3.0;
	static final float WALK = 0.55F;

	private static final class Trip {
		@Nullable Animal beast;
		ItemStack meat = ItemStack.EMPTY, hide = ItemStack.EMPTY;
		final BlockPos site;
		final long until;
		long touched;
		boolean leading;
		@Nullable BlockPos openedGate;

		Trip(Animal beast, BlockPos site, long until) {
			this.beast = beast;
			this.site = site;
			this.until = until;
		}
	}

	private static final Map<UUID, Trip> TRIPS = new HashMap<>();
	private static final Map<UUID, Long> RESTS = new HashMap<>();

	private Slaughter() {
	}

	static void register() {
		// a trip broken off (a fright, nightfall, the player gone off, the world shut): what was carried isn't lost
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 100 == 0 && !TRIPS.isEmpty()) {
				breakOff(server, false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> breakOff(server, true));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TRIPS.clear();
			RESTS.clear();
		});
	}

	private static void breakOff(net.minecraft.server.MinecraftServer server, boolean all) {
		for (Map.Entry<UUID, Trip> e : List.copyOf(TRIPS.entrySet())) {
			for (ServerLevel level : server.getAllLevels()) {
				if (level.getEntity(e.getKey()) instanceof Villager v && (all || level.getGameTime() - e.getValue().touched > 200L)) {
					end(level, v, e.getValue());
					break;
				}
			}
		}
	}

	static boolean busy(Villager v) {
		Trip t = TRIPS.get(v.getUUID());
		// (one whose trip was broken off, by a fright or nightfall, isn't on it any more)
		return t != null && v.level().getGameTime() - t.touched < 100L;
	}

	/** One think of butcher {@code v}, who has nothing to work on; true while they're out at it. */
	static boolean step(ServerLevel level, Villager v, BlockPos site, long now) {
		Trip t = TRIPS.get(v.getUUID());
		if (t == null) {
			if (now < RESTS.getOrDefault(v.getUUID(), 0L)) {
				return false;
			}
			Animal beast = spare(level, site);
			if (beast == null) {
				RESTS.put(v.getUUID(), now + REST / 4);
				return false;
			}
			t = new Trip(beast, site, now + GIVE_UP);
			TRIPS.put(v.getUUID(), t);
			if (v.getMainHandItem().isEmpty()) {
				v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(WorkScenes.cleaver()));
			}
		}
		t.touched = now;
		if (now > t.until) {
			end(level, v, t);
			RESTS.put(v.getUUID(), now + REST);
			return false;
		}
		if (t.meat.isEmpty()) {
			Animal beast = t.beast;
			if (beast == null || !beast.isAlive() || beast.level() != level) {
				end(level, v, t);
				return false;
			}
			t.openedGate = StrayLeading.openNearbyGate(level, v, t.openedGate);
			if (t.leading) {
				if (beast.getLeashHolder() != v) {
					t.leading = false;
				} else if (v.position().distanceToSqr(Vec3.atCenterOf(t.site)) > BACK * BACK * 2.0) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, t.site, WALK, 1);
					return true;
				} else {
					beast.dropLeash();
					level.playSound(null, beast.blockPosition(), SoundEvents.LEAD_UNTIED, SoundSource.NEUTRAL, 0.6F, 1.0F);
					t.leading = false;
				}
			}
			v.getLookControl().setLookAt(beast, 30.0F, 30.0F);
			if (v.distanceToSqr(beast) > REACH * REACH) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, beast.blockPosition(), WALK, 1);
				return true;
			}
			// If the chosen animal is far from the butcher's block, attach a real lead and walk it back through gates first
			if (beast.position().distanceToSqr(Vec3.atCenterOf(t.site)) > 36.0 && !beast.isLeashed()) {
				beast.setLeashedTo(v, true);
				t.leading = true;
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, beast.blockPosition(), SoundEvents.LEAD_TIED, SoundSource.NEUTRAL, 0.7F, 1.0F);
				return true;
			}
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, beast.blockPosition(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.NEUTRAL, 0.8F, 1.0F);
			if (KitchenCompat.wantsCarcass(level, beast.blockPosition())) {
				beast.hurtServer(level, level.damageSources().generic(), beast.getMaxHealth() * 4.0F);
				end(level, v, t);
				RESTS.put(v.getUUID(), now + REST);
				return false;
			}
			Item meat = beast instanceof AbstractCow ? Items.BEEF : beast instanceof Pig ? Items.PORKCHOP : beast instanceof Sheep ? Items.MUTTON : Items.CHICKEN;
			t.meat = new ItemStack(meat, 2 + v.getRandom().nextInt(3));
			t.hide = beast instanceof AbstractCow ? new ItemStack(Items.LEATHER, v.getRandom().nextInt(3))
				: beast instanceof Chicken ? new ItemStack(Items.FEATHER, v.getRandom().nextInt(3)) : ItemStack.EMPTY;
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, beast.getX(), beast.getY() + 0.5, beast.getZ(), 8, 0.3, 0.3, 0.3, 0.02);
			beast.discard();
			t.beast = null;
			if (v.getOffhandItem().isEmpty()) {
				v.setItemSlot(EquipmentSlot.OFFHAND, WorkScenes.marked(meat));
			}
		}
		if (v.position().distanceToSqr(Vec3.atCenterOf(t.site)) > BACK * BACK) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, t.site, WALK, 1);
			return true;
		}
		end(level, v, t);
		return false;
	}

	/** The trip is over: what they carry goes into the stores (or falls by them), their hands as they were. */
	private static void end(ServerLevel level, Villager v, Trip t) {
		TRIPS.remove(v.getUUID());
		StrayLeading.closeGate(level, t.openedGate);
		if (t.beast != null && t.beast.isAlive() && t.beast.getLeashHolder() == v) {
			t.beast.dropLeash();
		}
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
			if (WorkScenes.isMarked(v.getItemBySlot(slot))) {
				v.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
		for (ItemStack stack : new ItemStack[] {t.meat, t.hide}) {
			ItemStack left = stack.isEmpty() ? ItemStack.EMPTY : TownWork.bring(level, t.site, stack);
			if (!left.isEmpty()) {
				v.spawnAtLocation(level, left);
			}
		}
	}

	/** One of a herd about {@code site} with more than {@link #KEEP} grown ones of its kind, or null. */
	private static @Nullable Animal spare(ServerLevel level, BlockPos site) {
		List<Animal> herd = level.getEntitiesOfClass(Animal.class, new net.minecraft.world.phys.AABB(site).inflate(HERD, 8.0, HERD),
			a -> a.isAlive() && !a.isBaby() && (a instanceof AbstractCow || a instanceof Pig || a instanceof Sheep || a instanceof Chicken) && !a.hasCustomName()
				&& !a.isLeashed() && !a.isPassenger() && !a.isVehicle());
		for (Animal a : herd) {
			if (herd.stream().filter(x -> x.getType() == a.getType()).count() > KEEP && !ShutIn.playerBuilt(level, a.blockPosition())) {
				return a;
			}
		}
		return null;
	}
}
