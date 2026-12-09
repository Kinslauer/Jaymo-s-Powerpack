package com.jaymospowers.compat;

import com.jaymospowers.power.chrono.future.FutureSurvivors;
import com.jaymospowers.power.chrono.future.FutureTroopers;
import java.lang.reflect.Method;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import org.jspecify.annotations.Nullable;

/**
 * Butterfingers' machines on the survivors' side (docs/Butterfingers-Faction-Plan.md, patches 3 to 5). Its own public
 * static methods (found by reading the jar's signatures, never its code) are called by reflection, so the pack runs as
 * before without it: every method here does nothing, or says no, when {@link ButterfingersFuture#LOADED} is false.
 * <ul>
 * <li><b>Who its machines shoot</b> ({@link #foe}, through {@code mixin/butterfingers/ButterfingersFoeMixin} on its one
 * {@code SentryTurretBlockEntity.isFoe}): the Frostborn troopers too, of either body (MCA's people would otherwise be
 * spared as villagers), and never the Omens. The dead, the androids and their mechs are monsters, which it shoots already;
 * the survivors and the pilots are villagers, which it never does. No machine ever shoots a player (its own rule).</li>
 * <li><b>Who hunts them back</b> ({@link #combatMachine}): the androids, their mechs and the troopers go for its Spider
 * Quads, Nightjars and crewed Cradles (the dead already do, by its own goal).</li>
 * <li><b>Setting them up</b>: a block machine is placed as its own item places it ({@link #place}), a walking one is
 * stood in the world ({@link #spawn}), a survivor climbs into a Cradle ({@link #board}, its {@code CradleDocks}) and some
 * wear the Combat Jacket ({@link #dress}, its {@code ExoApi}).</li>
 * </ul>
 * Butterfingers is by VECTOR (curseforge.com/minecraft/mc-mods/butterfingers), shipped unmodified; nothing of it is copied.
 */
public final class ButterfingersCompat {
	/** Its walking guns and ridden mechs, which our enemies fight (a Cradle only with someone in it). */
	static final Set<String> WALKERS = Set.of("spider_quad", "spider_quad_mortar", "nightjar", "nightjar_mk2");
	static final Set<String> CRADLES = Set.of("cradle", "cradle_vanguard", "cradle_fa", "cradle_h");

	private static @Nullable Method board, post, crew, dress;
	private static boolean looked;

	private ButterfingersCompat() {
	}

	private static void look() {
		if (looked || !ButterfingersFuture.LOADED) {
			return;
		}
		looked = true;
		try {
			Class<?> docks = Class.forName("technologies.next.bots.CradleDocks");
			board = docks.getMethod("board", LivingEntity.class, Entity.class);
			post = docks.getMethod("post", Entity.class, BlockPos.class, int.class);
			crew = docks.getMethod("crew", Entity.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			board = post = crew = null;
		}
		try {
			dress = Class.forName("technologies.next.bots.exo.ExoApi").getMethod("dress", LivingEntity.class, boolean.class, boolean.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			dress = null;
		}
	}

	// ---------------------------------------------------------------- whose side

	/**
	 * What Butterfingers' machines make of {@code e}, ahead of their own rule: true to shoot it, false to spare it, null to
	 * leave it to them.
	 */
	public static @Nullable Boolean foe(LivingEntity e) {
		if (!e.isAlive()) {
			return null;
		}
		if (FutureTroopers.is(e) || com.jaymospowers.power.chrono.future.FutureAndroids.is(e)) {
			// (the androids as MCA's people would otherwise be spared as villagers)
			return true;
		}
		if (FutureSurvivors.is(e) || e instanceof com.jaymospowers.power.chrono.future.FutureOmen || e instanceof com.jaymospowers.power.chrono.future.MawWalker) {
			return false;
		}
		return null;
	}

	/** {@code e} is one of Butterfingers' fighting machines out in the world: a walking gun, or a Cradle with someone in it. */
	public static boolean combatMachine(@Nullable Entity e) {
		if (!ButterfingersFuture.LOADED || !(e instanceof Mob) || !e.isAlive()) {
			return false;
		}
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		if (!ButterfingersFuture.NAMESPACE.equals(id.getNamespace())) {
			return false;
		}
		return WALKERS.contains(id.getPath()) || CRADLES.contains(id.getPath()) && !e.getPassengers().isEmpty();
	}

	// ---------------------------------------------------------------- setting them up

	/** Butterfingers' item {@code path}, or null without it. */
	public static @Nullable Item item(String path) {
		if (!ButterfingersFuture.LOADED) {
			return null;
		}
		return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(ButterfingersFuture.NAMESPACE, path)).orElse(null);
	}

	/** Butterfingers' block {@code path}, or null without it. */
	public static net.minecraft.world.level.block.@Nullable Block block(String path) {
		if (!ButterfingersFuture.LOADED) {
			return null;
		}
		return BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath(ButterfingersFuture.NAMESPACE, path)).orElse(null);
	}

	/** Whether {@code e} is Butterfingers' entity {@code path}. */
	public static boolean isType(@Nullable Entity e, String path) {
		if (!ButterfingersFuture.LOADED || e == null) {
			return false;
		}
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return ButterfingersFuture.NAMESPACE.equals(id.getNamespace()) && id.getPath().equals(path);
	}

	/** One of Butterfingers' items as a stack ({@code count}), empty without it. */
	public static ItemStack stack(String path, int count) {
		Item item = item(path);
		return item == null ? ItemStack.EMPTY : new ItemStack(item, count);
	}

	/**
	 * Places the block machine {@code path} at {@code pos} facing {@code facing}, the way its item places it (so a machine
	 * that checks its footing, as the Missile Battery does, checks it). False if it couldn't be placed.
	 */
	public static boolean place(ServerLevel level, String path, BlockPos pos, Direction facing) {
		if (!(item(path) instanceof BlockItem block)) {
			return false;
		}
		ItemStack stack = new ItemStack(block);
		try {
			InteractionResult result = block.place(new DirectionalPlaceContext(level, pos, facing, stack, Direction.UP));
			return result.consumesAction();
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** Stands Butterfingers' entity {@code path} at {@code pos} facing {@code yaw}, in the world. Null if it couldn't be. */
	public static @Nullable Entity spawn(ServerLevel level, String path, BlockPos pos, float yaw) {
		if (!ButterfingersFuture.LOADED) {
			return null;
		}
		EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.fromNamespaceAndPath(ButterfingersFuture.NAMESPACE, path)).orElse(null);
		if (type == null) {
			return null;
		}
		Entity entity = type.create(level, EntitySpawnReason.EVENT);
		if (entity == null) {
			return null;
		}
		entity.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0.0F);
		if (entity instanceof Mob mob) {
			mob.setPersistenceRequired();
		}
		return level.addFreshEntity(entity) ? entity : null;
	}

	/**
	 * {@code pilot} climbs into {@code cradle} and keeps it within {@code radius} of {@code post} (Butterfingers drives a
	 * crewed Cradle itself: it looks for foes, fires, and patrols back to its post). False if it couldn't.
	 */
	public static boolean board(LivingEntity pilot, Entity cradle, BlockPos at, int radius) {
		look();
		if (board == null) {
			return false;
		}
		try {
			if (!Boolean.TRUE.equals(board.invoke(null, pilot, cradle))) {
				return false;
			}
			if (post != null) {
				post.invoke(null, cradle, at, radius);
			}
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Who is in {@code cradle}, or null. */
	public static @Nullable LivingEntity crew(Entity cradle) {
		look();
		if (crew == null) {
			return null;
		}
		try {
			return crew.invoke(null, cradle) instanceof LivingEntity pilot ? pilot : null;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/**
	 * Dresses {@code wearer} through Butterfingers' own {@code ExoApi.dress}, which puts its UDF Combat Jacket on them. What
	 * its two flags choose isn't known from the signature alone; both are passed true. False if it couldn't.
	 */
	public static boolean dress(LivingEntity wearer) {
		look();
		if (dress == null) {
			return false;
		}
		try {
			dress.invoke(null, wearer, true, true);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}
}
