package com.jaymospowers.fishing;

import com.jaymospowers.core.Carry;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy: "make live fish liftable. right now you can only pickup dead ones, you should be able to grab and display your
 * catch and then throw it back. live, if you so choose". A live fish within reach (swimming, or flopping on the bank) is
 * taken in both arms as a small animal is ({@link Carry}), held up broadside. A landed fish still alive is held up too:
 * sneak and use it ({@link CatchRelease}). Let go looking at water, or thrown into it, it swims off as itself; a landed
 * one let go anywhere else goes back in the pack. Out of the water it lives {@link FishCatch#ALIVE_TICKS}.
 */
public final class LiveFish {
	/** A fish is quick to grab, and from a little further off than an animal (blocks between the two). */
	public static final int GRAB_TICKS = 4;
	public static final double GRAB_GAP = 2.5;
	/** Broader or taller than this (blocks), it's no armful. */
	static final float MAX_WIDTH = 1.0F, MAX_HEIGHT = 1.0F;
	/** A thrown fish is watched this long (ticks) for the splash. */
	static final int WATCH_TICKS = 200;

	/** Fish held up out of the pack: the item each one was. */
	private static final Map<UUID, ItemStack> FROM_PACK = new HashMap<>();
	/** How long each held fish has been out of the water (ticks). */
	private static final Map<Entity, Integer> DRY = new WeakHashMap<>();
	/** Let go into the air or the water, and who by: {@code landed} if it came out of the pack. */
	private static final Map<Entity, Freed> FREED = new HashMap<>();

	private record Freed(UUID by, boolean landed, long until) {
	}

	private LiveFish() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(LiveFish::tick);
		// before the players are saved: what's held up goes back in the pack
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				stow(player);
			}
			FROM_PACK.clear();
			FREED.clear();
		});
		// and when its holder leaves
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> stow(handler.player));
	}

	/** A live fish, crab or the like that fits in your arms (either side). Not one on a line, a legend, a jellyfish or a lava fish. */
	public static boolean liftable(Entity entity) {
		if (!isFish(entity) || !entity.isAlive()) {
			return false;
		}
		if (fromPack(entity)) {
			return true;
		}
		return entity.getBbWidth() <= MAX_WIDTH && entity.getBbHeight() <= MAX_HEIGHT && !(entity instanceof WildFish w && w.legend())
			&& !FishingReal.onLine((LivingEntity) entity);
	}

	/** Any fish or critter that's carried as one. */
	public static boolean isFish(@Nullable Entity entity) {
		return entity instanceof AbstractFish && !(entity instanceof LavaFish)
			|| entity instanceof Critter critter && critter.species() != Species.JELLYFISH;
	}

	private static boolean fromPack(Entity entity) {
		return !entity.level().isClientSide() && FROM_PACK.containsKey(entity.getUUID());
	}

	/** Holds {@code stack}'s fish, still alive, up in {@code player}'s arms. False if it can't be. */
	static boolean holdUp(ServerPlayer player, ItemStack stack, FishCatch.Info info) {
		ServerLevel level = player.level();
		if (!Carry.armsFree(player)) {
			return false;
		}
		Entity fish = CatchRelease.make(level, player.position(), info);
		if (!isFish(fish)) {
			return false;
		}
		FROM_PACK.put(fish.getUUID(), stack.copyWithCount(1));
		if (!level.addFreshEntity(fish)) {
			FROM_PACK.remove(fish.getUUID());
			return false;
		}
		stack.shrink(1);
		Carry.takeUp(player, fish);
		return true;
	}

	/** One tick of {@code fish} in {@code carrier}'s arms: true when it has to be put back in the pack (its time's up). */
	public static boolean held(ServerPlayer carrier, Entity fish) {
		ItemStack stack = FROM_PACK.get(fish.getUUID());
		FishCatch.Info info = stack == null ? null : FishCatch.info(stack);
		if (info != null && !info.alive(carrier.level().getGameTime())) {
			return true;
		}
		int dry = fish.isInWater() ? 0 : DRY.getOrDefault(fish, 0) + 1;
		DRY.put(fish, dry);
		if (info != null || dry < FishCatch.ALIVE_TICKS) {
			fish.setAirSupply(fish.getMaxAirSupply());
		}
		return false;
	}

	/** {@code fish} was let go: into the water looked at, thrown, or (one out of the pack) put back in it. */
	public static void letGo(@Nullable ServerPlayer carrier, Entity fish, boolean thrown, boolean put) {
		ServerLevel level = (ServerLevel) fish.level();
		ItemStack stack = FROM_PACK.remove(fish.getUUID());
		FishCatch.Info info = stack == null ? null : FishCatch.info(stack);
		boolean dead = info != null && !info.alive(level.getGameTime());
		Vec3 water = put && !dead && carrier != null && carrier.level() == level ? waterAhead(carrier) : null;
		if (water != null) {
			fish.setPos(water.x, water.y, water.z);
			fish.setDeltaMovement(Vec3.ZERO);
		}
		if (stack != null && (dead || water == null && !thrown)) {
			fish.discard();
			if (carrier == null || !carrier.isAlive() || !carrier.addItem(stack)) {
				Block.popResource(level, fish.blockPosition(), stack);
			}
			return;
		}
		if (carrier != null) {
			FREED.put(fish, new Freed(carrier.getUUID(), stack != null, level.getGameTime() + WATCH_TICKS));
		}
	}

	/** Puts whatever fish {@code player} holds up out of their pack back in it. */
	private static void stow(ServerPlayer player) {
		Entity fish = Carry.inArms(player);
		if (fish != null && FROM_PACK.containsKey(fish.getUUID())) {
			Carry.putBack(player);
		}
	}

	private static @Nullable Vec3 waterAhead(ServerPlayer player) {
		Vec3 from = player.getEyePosition();
		Vec3 to = from.add(player.getViewVector(1.0F).scale(player.blockInteractionRange()));
		BlockHitResult hit = player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
		if (hit.getType() != HitResult.Type.BLOCK || !player.level().getFluidState(hit.getBlockPos()).is(FluidTags.WATER)) {
			return null;
		}
		return Vec3.atBottomCenterOf(hit.getBlockPos()).add(0.0, 0.3, 0.0);
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<Entity, Freed>> it = FREED.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Entity, Freed> e = it.next();
			Entity fish = e.getKey();
			Freed freed = e.getValue();
			if (fish.isRemoved() || !fish.isAlive() || Carry.isCarried(fish) || fish.level().getGameTime() > freed.until()) {
				it.remove();
			} else if (fish.isInWater() && fish.level() instanceof ServerLevel level) {
				it.remove();
				free(level, fish, freed, server.getPlayerList().getPlayer(freed.by()));
			}
		}
	}

	/** Back in the water: it's one that was let go, and stays. */
	private static void free(ServerLevel level, Entity fish, Freed freed, @Nullable ServerPlayer by) {
		DRY.remove(fish);
		if (fish instanceof WildFish wild) {
			if (!wild.legend()) {
				wild.weight();
				wild.markReleased();
				wild.setBornDay(level.getOverworldClockTime() / 24000L);
			} else if (freed.landed()) {
				FishLegends.released(level, wild);
			}
		} else if (fish instanceof AbstractFish plain) {
			plain.setPersistenceRequired();
			plain.setFromBucket(true);
		} else if (fish instanceof Mob mob) {
			mob.setPersistenceRequired();
		}
		level.playSound(null, fish.getX(), fish.getY(), fish.getZ(), SoundEvents.FISH_SWIM, SoundSource.NEUTRAL, 0.8F, 1.0F);
		if (by == null) {
			return;
		}
		Species sp = fish instanceof LivingEntity living ? Species.of(FishBites.kindOf(living)) : null;
		if (freed.landed() && sp != null) {
			FishLog.released(by, sp);
		}
		by.sendOverlayMessage(Component.translatable("message.jaymospowers.fishing.released", fish.getDisplayName()).withStyle(ChatFormatting.AQUA));
	}
}
