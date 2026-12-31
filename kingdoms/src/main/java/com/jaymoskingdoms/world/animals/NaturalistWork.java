package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.Couriers;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Locks;
import com.jaymoskingdoms.Storage;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Naturalist owns the harvest, the carried items and the nest. No container is simulated here. */
public final class NaturalistWork {
	private static final Class<?> RAT = type("world.entity.animal.rat.Rat");
	private static final Class<?> HILL = type("world.level.block.entity.AntHillBlockEntity");
	private static final Method ASSIGN = method(RAT, "tryAssignWorkstation", BlockPos.class);
	private static final Method STATION = method(RAT, "getWorkstationPos");
	private static final Method CLEAR = method(RAT, "setWorkstation", BlockPos.class);
	private static final Method FOLLOW = method(RAT, "setFollowingOwner", boolean.class);
	private static final Method FOOD = method(HILL, "getStorage");
	private static final Method OWNER = method(HILL, "getOwner");

	private NaturalistWork() {}

	public static boolean courser(ServerLevel level, net.minecraft.world.entity.npc.villager.Villager courier) {
		return mount(level, courier, "ostrich", Couriers.HORSE_TAG) != null;
	}

	public static @org.jspecify.annotations.Nullable TamableAnimal mount(ServerLevel level, net.minecraft.world.entity.Mob courier, String kind, String tag) {
		var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(
			net.minecraft.resources.Identifier.fromNamespaceAndPath("naturalist", kind)).orElse(null);
		if (type == null || !(type.create(level, net.minecraft.world.entity.EntitySpawnReason.MOB_SUMMONED) instanceof TamableAnimal mount)) {
			return null;
		}
		try {
			mount.getClass().getMethod("setSaddled", boolean.class).invoke(mount, true);
			if (kind.equals("elephant")) mount.getClass().getMethod("setChested", boolean.class).invoke(mount, true);
		} catch (ReflectiveOperationException ignored) {
			return null;
		}
		mount.snapTo(courier.getX(), courier.getY(), courier.getZ(), courier.getYRot(), 0);
		mount.setTame(true, true);
		mount.setOwner(courier);
		mount.addTag(tag);
		if (!level.noCollision(mount) || !level.addFreshEntity(mount)) {
			return null;
		}
		if (!courier.startRiding(mount)) {
			mount.discard();
			return null;
		}
		return mount;
	}

	static boolean saddle(ServerLevel level, TamableAnimal mount) {
		if (AnimalTowns.animal(mount).equals("giraffe")) return true;
		try {
			if (Boolean.TRUE.equals(mount.getClass().getMethod("isSaddled").invoke(mount))) return true;
			var equip = mount.getClass().getMethod("setSaddled", boolean.class);
			Faction f = Factions.get(level.getServer(), mount.getAttachedOrElse(Pets.VILLAGE_PET, -1));
			if (f == null || Storage.take(level, f, net.minecraft.world.item.Items.SADDLE, 1).isEmpty()) return false;
			try {
				equip.invoke(mount, true);
				return true;
			} catch (ReflectiveOperationException failure) {
				Storage.put(level, f, net.minecraft.world.item.Items.SADDLE, 1);
			}
		} catch (ReflectiveOperationException ignored) {
			return false;
		}
		return false;
	}

	private static Class<?> type(String name) {
		if (FabricLoader.getInstance().isModLoaded("naturalist")) {
			try {
				return Class.forName("com.crispytwig.naturalist." + name, false, NaturalistWork.class.getClassLoader());
			} catch (ClassNotFoundException | LinkageError ignored) {
			}
		}
		return null;
	}

	private static Method method(Class<?> type, String name, Class<?>... args) {
		try {
			return type == null ? null : type.getMethod(name, args);
		} catch (NoSuchMethodException ignored) {
			return null;
		}
	}

	static boolean rat(TamableAnimal a) {
		return RAT != null && RAT.isInstance(a);
	}

	static boolean assign(TamableAnimal a, BlockPos pos) {
		if (rat(a) && ASSIGN != null && STATION != null) {
			try {
				if (!pos.equals(STATION.invoke(a))) {
					ASSIGN.invoke(a, pos);
				}
				return pos.equals(STATION.invoke(a));
			} catch (ReflectiveOperationException ignored) {
			}
		}
		return false;
	}

	static void follow(TamableAnimal a) {
		if (rat(a) && CLEAR != null && FOLLOW != null) {
			try {
				CLEAR.invoke(a, (Object)null);
				FOLLOW.invoke(a, true);
			} catch (ReflectiveOperationException ignored) {
			}
		}
	}

	static void farm(ServerLevel level, Faction f, TamableAnimal a) {
		BlockPos yard = AnimalYards.site(level, f, "rat");
		if (yard != null && yard.distSqr(a.blockPosition()) <= 16 * 16 && level.isPositionEntityTicking(yard.north())
			&& !Locks.barredTo(level, yard.north(), f) && assign(a, yard.north())) return;
		for (BlockPos pos : f.holdings().storage()) {
			if (pos.distSqr(a.blockPosition()) <= 16 * 16 && level.isPositionEntityTicking(pos)
				&& !Locks.barredTo(level, pos, f) && assign(a, pos)) {
				return;
			}
		}
	}

	static void gather(ServerLevel level, Faction f, BlockEntity hill) {
		if (HILL == null || !HILL.isInstance(hill) || FOOD == null || OWNER == null) {
			return;
		}
		try {
			if (OWNER.invoke(hill) != null || !(FOOD.invoke(hill) instanceof Container nest)) {
				return;
			}
			for (int i = 0; i < nest.getContainerSize(); i++) {
				if (nest.getItem(i).getCount() >= 4) {
					var spare = nest.removeItem(i, 1);
					var left = Storage.put(level, f, spare);
					if (!left.isEmpty()) {
						nest.getItem(i).grow(left.getCount());
					}
					hill.setChanged();
					break;
				}
			}
		} catch (ReflectiveOperationException ignored) {
		}
	}
}
