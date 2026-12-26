package com.jaymospowers.fishing;

import com.jaymospowers.core.Carry;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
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
 * <p>
 * Andy (2026-12-09): "the grab input should change from right click to F+M1 tap so it stays consistent ... it was floating
 * instead of sitting in my hand flopping from the tail, there should be an option to execute it there". A live fish is
 * grabbed with F + a tap of attack ({@link Carry#grabFish}, the one aimed at or the nearest in front, {@link #inReach}),
 * hangs by its tail from the right hand, flopping, and a tap of attack (F held or not) knocks it dead there ({@link #whack}).
 * <p>
 * Andy (2026-12-13): "hold left mouse to kill it, so you can stop fish flopping". Hung so, attack is
 * {@link com.jaymospowers.core.TailHold}'s, as for a small animal held by the tail: a click shakes it, a hold kills it
 * ({@link #whack}).
 * <p>
 * Andy (2026-12-19): "you should be able to grab live fish right out of the water, with the interact key or right click".
 * With a bare hand, right-click on a live fish (or at the water with one in front, {@link Grab}) and the interact key's
 * "Grab" take it by the tail too, as F + a tap does. A bucket, a net or a rod in hand keeps right-click for itself.
 */
public final class LiveFish {
	/** A fish is quick to grab, and from a little further off than an animal (blocks between the two). */
	public static final int GRAB_TICKS = 4;
	public static final double GRAB_GAP = 2.5;
	/** Broader or taller than this (blocks), it's no armful. */
	static final float MAX_WIDTH = 1.0F, MAX_HEIGHT = 1.0F;
	/** A thrown fish is watched this long (ticks) for the splash. */
	static final int WATCH_TICKS = 200;
	/** How far along the crosshair a fish is aimed at (eye to its box, blocks), and how much its box is widened for it. */
	static final double AIM_REACH = 3.5, AIM_SLACK = 0.3;
	/** Nothing aimed at: the nearest fish within this many degrees of the look is taken. */
	static final double GRAB_CONE = 40.0;

	/** Client → server: knock the live fish in hand dead ({@link #whack}). Kept for older clients; attack now goes through TailHold. */
	public record Whack() implements CustomPacketPayload {
		public static final Whack INSTANCE = new Whack();
		public static final Type<Whack> TYPE = new Type<>(com.jaymospowers.JaymosPowers.id("fish_whack"));
		public static final StreamCodec<ByteBuf, Whack> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Whack> type() {
			return TYPE;
		}
	}

	/**
	 * Client → server (Andy, 2026-12-19: "you should be able to grab live fish right out of the water, with the interact key
	 * or right click"): a bare hand's right-click at the water, the air or a riverbed with a live fish in front but not under
	 * the crosshair; the fish aimed at, or the nearest in front, is taken by the tail ({@link Carry#grabFish}). A fish under
	 * the crosshair is grabbed by the right-click's own use ({@code Carry}).
	 */
	public record Grab() implements CustomPacketPayload {
		public static final Grab INSTANCE = new Grab();
		public static final Type<Grab> TYPE = new Type<>(com.jaymospowers.JaymosPowers.id("fish_grab"));
		public static final StreamCodec<ByteBuf, Grab> CODEC = StreamCodec.unit(INSTANCE);

		@Override
		public Type<Grab> type() {
			return TYPE;
		}
	}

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
		PayloadTypeRegistry.serverboundPlay().register(Whack.TYPE, Whack.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Whack.TYPE, (payload, context) -> whack(context.player()));
		PayloadTypeRegistry.serverboundPlay().register(Grab.TYPE, Grab.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Grab.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (player.isAlive() && !player.isSpectator() && !Carry.isCarrying(player)) {
				Carry.grabFish(player);
			}
		});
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

	/** A live fish, crab or the like that fits in your arms (either side). Not one on a line, a legend, a jellyfish, a lava fish or a cloud fish. */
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
		return entity instanceof AbstractFish && !(entity instanceof LavaFish) && !(entity instanceof CloudFish)
			|| entity instanceof Critter critter && critter.species() != Species.JELLYFISH;
	}

	/**
	 * The live fish {@code player} would grab: the first one along the crosshair within {@link #AIM_REACH} (its box widened
	 * by {@link #AIM_SLACK}, a fish being small), else the nearest one in front within {@link #GRAB_CONE} degrees and a
	 * grab's reach ({@link #GRAB_GAP}). Both sides (the client asks before it sends {@link Grab}).
	 */
	public static @Nullable Entity inReach(net.minecraft.world.entity.player.Player player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		AABB around = player.getBoundingBox().inflate(AIM_REACH + 1.0);
		Entity aimed = null, near = null;
		double aimedAt = Double.MAX_VALUE, nearAt = Double.MAX_VALUE;
		for (Entity fish : player.level().getEntities(player, around, e -> liftable(e) && !Carry.isCarried(e))) {
			AABB box = fish.getBoundingBox().inflate(AIM_SLACK);
			var hit = box.clip(eye, eye.add(look.scale(AIM_REACH)));
			if (hit.isPresent() || box.contains(eye)) {
				double d = hit.map(h -> h.distanceToSqr(eye)).orElse(0.0);
				if (d < aimedAt && player.hasLineOfSight(fish)) {
					aimedAt = d;
					aimed = fish;
				}
				continue;
			}
			Vec3 to = fish.getBoundingBox().getCenter().subtract(eye);
			double d = to.lengthSqr();
			if (d > 1.0E-4 && d < nearAt && to.normalize().dot(look) >= Math.cos(Math.toRadians(GRAB_CONE)) && player.hasLineOfSight(fish)) {
				nearAt = d;
				near = fish;
			}
		}
		return aimed != null ? aimed : near;
	}

	/**
	 * A tap of attack with a live fish in hand: a sharp knock on the head kills it there (Andy: "there should be an option to
	 * execute it there"). One held up out of the pack goes back in it, dead; a wild one dies as any fish struck dead does.
	 * False if {@code player} holds no live fish.
	 */
	public static boolean whack(ServerPlayer player) {
		Entity held = Carry.inArms(player);
		if (!isFish(held) || !held.isAlive() || !(held instanceof LivingEntity fish)) {
			return false;
		}
		ServerLevel level = player.level();
		ItemStack stack = FROM_PACK.remove(fish.getUUID());
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, fish.getX(), player.getY() + 0.8, fish.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.7F, 1.4F);
		level.playSound(null, fish.getX(), player.getY() + 0.8, fish.getZ(), SoundEvents.COD_DEATH, SoundSource.NEUTRAL, 0.8F, 1.0F);
		Carry.putBack(player);
		DRY.remove(fish);
		FREED.remove(fish);
		if (stack != null) {
			FishCatch.Info info = FishCatch.info(stack);
			if (info != null) {
				stack.set(FishCatch.CATCH, info.withAliveUntil(0L));
			}
			fish.discard();
			if (!player.addItem(stack)) {
				Block.popResource(level, player.blockPosition(), stack);
			}
			return true;
		}
		fish.hurtServer(level, player.damageSources().playerAttack(player), Math.max(100.0F, fish.getMaxHealth() * 4.0F));
		if (fish.isAlive()) {
			fish.kill(level);
		}
		return true;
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
