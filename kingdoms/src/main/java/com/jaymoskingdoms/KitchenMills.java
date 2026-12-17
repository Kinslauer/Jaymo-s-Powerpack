package com.jaymoskingdoms;

import java.lang.reflect.Method;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jspecify.annotations.Nullable;

/**
 * Kitchen's mill machines as the town's people work them (Andy's village mill picks m3, h1 to h4), reached by reflection so
 * Kingdoms needs no Kitchen jar to build or run: the town horse tied to a horse grindstone's bar and let go again without a
 * lead, people pushing the bar round, and a hand quern's handle turned.
 */
final class KitchenMills {
	private static final String MACHINE = "com.jaymoskitchen.mill.MachineEntity";
	private static final @Nullable Method WORKER_UUID, TIE, UNTIE, HAND_TURN, TURN_FROM_SHAFT;

	static {
		Method workerUuid = null, tie = null, untie = null, handTurn = null, turn = null;
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(KitchenCompat.MOD)) {
			try {
				Class<?> machine = Class.forName(MACHINE);
				workerUuid = machine.getMethod("workerUuid");
				tie = machine.getMethod("tie", AbstractHorse.class);
				untie = machine.getMethod("untie");
				handTurn = machine.getMethod("handTurn");
				turn = machine.getMethod("turnFromShaft", float.class, int.class);
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for townsfolk to work its mills: {}", e.toString());
				workerUuid = null;
			}
		}
		WORKER_UUID = workerUuid;
		TIE = tie;
		UNTIE = untie;
		HAND_TURN = handTurn;
		TURN_FROM_SHAFT = turn;
	}

	private KitchenMills() {
	}

	/** Kitchen's mill machine at {@code pos} (loaded), or null. */
	static @Nullable BlockEntity at(ServerLevel level, BlockPos pos) {
		if (WORKER_UUID == null || !Loaded.made(level, pos)) {
			return null;
		}
		BlockEntity be = level.getBlockEntity(pos);
		return be != null && be.getClass().getName().equals(MACHINE) ? be : null;
	}

	/** The horse tied to {@code machine}, or null. */
	static @Nullable UUID worker(BlockEntity machine) {
		return invoke(WORKER_UUID, machine) instanceof UUID id ? id : null;
	}

	/** {@code horse} tied to the bar (no lead item): false if a horse is on it already. */
	static boolean tie(BlockEntity machine, AbstractHorse horse) {
		return Boolean.TRUE.equals(invoke(TIE, machine, horse));
	}

	/** The tied horse let go, no lead dropped. */
	static void untie(BlockEntity machine) {
		invoke(UNTIE, machine);
	}

	/** People on the bar turn it for {@code ticks} at {@code rate} of a windmill's shaft. */
	static void push(BlockEntity machine, float rate, int ticks) {
		invoke(TURN_FROM_SHAFT, machine, rate, ticks);
	}

	/** One turn of a hand quern's handle: false if there's nothing in it to grind. */
	static boolean handTurn(BlockEntity machine) {
		return Boolean.TRUE.equals(invoke(HAND_TURN, machine));
	}

	private static @Nullable Object invoke(@Nullable Method method, Object target, Object... args) {
		if (method == null) {
			return null;
		}
		try {
			return method.invoke(target, args);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}
}
