package com.jaymoskingdoms;

import com.jaymoskingdoms.player.gear.Crude;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Workers physically walking to the town storehouse to fetch fresh tools or supplies when theirs wear out.
 * <p>
 * Tracks tool wear per worker ({@link Folk#FARMER}, {@link Folk#MINER}, {@link Folk#WOODCUTTER},
 * {@link Folk#BUILDER}, {@link Folk#FOREMAN}, and {@link Folk#ARCHER} quivers). When a tool or quiver runs out,
 * the worker walks to the settlement's storehouse depot ({@link Builders#depot}) to withdraw a real replacement from
 * {@link Storage}. If the storehouse is out, they visibly pause there with a bubble indicating what is missing before
 * resuming or making do.
 */
public final class SupplyFetch {
	/** Work ticks before a worker's tool or quiver wears out and needs a trip to storage. */
	static final int SHIFT_USES = 3600;
	/** How close to the storehouse depot counts as arrived (blocks); walk speed. */
	static final double DEPOT_REACH = 3.0, WALK_SPEED = 0.65;
	/** Longest trip to storage before giving up (ticks); pause when storage is empty (ticks). */
	static final int TRIP_TICKS = 600, EMPTY_PAUSE = 160;
	/** Arrows an archer withdraws when restocking their quiver. */
	static final int QUIVER_TAKE = 8;

	private static final class State {
		int wear;
		boolean fetching;
		long tripStarted;
		long pauseUntil;
		@Nullable Item needed;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	private SupplyFetch() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STATES.clear());
	}

	/** Records active work wear for {@code w} (called while working); triggers a fetch once worn out. */
	public static void noteWork(Worker w, int amount) {
		if (!tracks(w.role())) {
			return;
		}
		State s = STATES.computeIfAbsent(w.getUUID(), id -> new State());
		if (!s.fetching) {
			s.wear += amount;
		}
	}

	/** True while {@code w} is walking to the storehouse for tools/supplies or pausing empty-handed. */
	public static boolean busy(Worker w) {
		State s = STATES.get(w.getUUID());
		return s != null && s.fetching;
	}

	/**
	 * Steps a worker's supply fetch ({@link Workers#step}). Returns true while the worker is walking to storage or
	 * pausing at an empty storehouse (holding their normal work until done).
	 */
	static boolean step(ServerLevel level, Worker w) {
		int role = w.role();
		if (!tracks(role) || w.isCarrying()) {
			return false;
		}
		PathfinderMob mob = w.mob();
		if (mob.isSleeping() || Downed.isDowned(mob) || Frights.afraid(mob.getUUID())) {
			return false;
		}
		Faction f = Factions.get(level.getServer(), w.factionId());
		if (f == null || f.fallen() || !Storage.loaded(level, f)) {
			return false;
		}
		State s = STATES.computeIfAbsent(w.getUUID(), id -> new State());
		long now = level.getGameTime();
		if (!s.fetching) {
			// Passive wear during active daytime work
			if (mob.tickCount % 20 == 0 && !Workers.IDLE.contains(w.task())) {
				s.wear += 20;
			}
			if (s.wear < SHIFT_USES) {
				return false;
			}
			s.fetching = true;
			s.tripStarted = now;
			s.pauseUntil = 0L;
			s.needed = preferredItem(level, f, role);
			w.setTask("fetching supplies");
		}
		if (s.pauseUntil > 0L) {
			mob.getNavigation().stop();
			if (now >= s.pauseUntil) {
				s.fetching = false;
				s.wear = SHIFT_USES / 2;
				s.pauseUntil = 0L;
				w.setTask("idle");
				return false;
			}
			return true;
		}
		if (now - s.tripStarted > TRIP_TICKS) {
			s.fetching = false;
			s.wear = SHIFT_USES / 2;
			w.setTask("idle");
			return false;
		}
		BlockPos depot = Builders.depot(f);
		Vec3 target = Vec3.atCenterOf(depot);
		if (mob.position().distanceToSqr(target) > DEPOT_REACH * DEPOT_REACH) {
			if (mob.getNavigation().isDone() || mob.tickCount % 20 == 0) {
				mob.getNavigation().moveTo(target.x, target.y, target.z, WALK_SPEED);
			}
			return true;
		}
		mob.getNavigation().stop();
		mob.getLookControl().setLookAt(target.x, target.y, target.z);
		ItemStack taken = withdraw(level, f, role);
		if (!taken.isEmpty()) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, depot, SoundEvents.BARREL_OPEN, SoundSource.NEUTRAL, 0.5F, 1.0F);
			if (role != Folk.ARCHER) {
				mob.setItemSlot(EquipmentSlot.MAINHAND, taken);
			}
			s.fetching = false;
			s.wear = 0;
			w.setTask("idle");
			return false;
		}
		// Storehouse is out of the needed tool/supply: visibly pause with a bubble
		Item missing = s.needed != null ? s.needed : fallbackItem(role);
		// (a stone or wooden tool named as the Tinkers one it is, Crude)
		ItemStack named = Crude.stack(missing);
		Speech.say(level, mob, Component.translatable("speech.jaymoskingdoms.supply.out", named.getItem().getName(named)),
			Speech.YELLOW, 16.0);
		level.playSound(null, mob.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.5F, 1.0F);
		s.pauseUntil = now + EMPTY_PAUSE;
		w.setTask("waiting for materials");
		return true;
	}

	private static boolean tracks(int role) {
		return role == Folk.FARMER || role == Folk.MINER || role == Folk.WOODCUTTER
			|| Folk.isBuilder(role) || role == Folk.ARCHER;
	}

	private static Item preferredItem(ServerLevel level, Faction f, int role) {
		ToolGrades.Kit kit = ToolGrades.of(level, f);
		return switch (role) {
			case Folk.FARMER -> ToolGrades.hoe(kit.hoe());
			case Folk.MINER -> ToolGrades.pickaxe(kit.pickaxe());
			case Folk.WOODCUTTER -> ToolGrades.axe(kit.axe());
			case Folk.WORKER, Folk.FOREMAN -> ToolGrades.shovel(kit.shovel());
			case Folk.ARCHER -> Items.ARROW;
			default -> Items.IRON_SHOVEL;
		};
	}

	private static Item fallbackItem(int role) {
		return switch (role) {
			case Folk.FARMER -> Items.IRON_HOE;
			case Folk.MINER -> Items.IRON_PICKAXE;
			case Folk.WOODCUTTER -> Items.IRON_AXE;
			case Folk.ARCHER -> Items.ARROW;
			default -> Items.IRON_SHOVEL;
		};
	}

	private static ItemStack withdraw(ServerLevel level, Faction f, int role) {
		if (role == Folk.ARCHER) {
			return Storage.take(level, f, Items.ARROW, QUIVER_TAKE);
		}
		Item[] order = switch (role) {
			case Folk.FARMER -> new Item[] {Items.IRON_HOE, Items.STONE_HOE, Items.WOODEN_HOE};
			case Folk.MINER -> new Item[] {Items.IRON_PICKAXE, Items.STONE_PICKAXE, Items.WOODEN_PICKAXE};
			case Folk.WOODCUTTER -> new Item[] {Items.IRON_AXE, Items.STONE_AXE, Items.WOODEN_AXE};
			default -> new Item[] {Items.IRON_SHOVEL, Items.STONE_SHOVEL, Items.WOODEN_SHOVEL};
		};
		for (Item item : order) {
			ItemStack taken = Storage.take(level, f, item, 1);
			if (!taken.isEmpty()) {
				return taken;
			}
		}
		return ItemStack.EMPTY;
	}
}
