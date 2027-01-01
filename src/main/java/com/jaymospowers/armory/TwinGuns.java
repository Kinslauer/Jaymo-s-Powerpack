package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A pistol in each hand, both fired (Andy, 2026-12-18: "yes and for modern guns too, i should be able to dual wield
 * pistols"): any TaCZ pistol, ours (the flintlock pistol, the Void Flintlock) or the future's, in each hand is a brace.
 * TaCZ itself only ever fires the main hand, so the off hand's shot is asked for here ({@link Shot}, from
 * {@code client/armory/TwinGunsClient}: left click is the left one's trigger, right click the right one's) and made through TaCZ's own shot, so
 * its round, ammo, cooldown, sound and everything hooked on TaCZ's shot (the flintlocks' blast, wet misfires, Marksman)
 * are the off-hand gun's own:
 * <ul>
 * <li>for that one call the two pistols trade places in the inventory (TaCZ shoots only what's in the main hand), and
 * TaCZ's shot timing on the player is the off-hand gun's ({@link OffTiming}), then both go back; nothing is synced in
 * between, so nobody sees them move;</li>
 * <li>{@link #shotHand} says which hand a shot came from, for the blast at the muzzle ({@link GunBlast}) and the
 * four-pistol string, which leaves the off hand's shots alone.</li>
 * </ul>
 * R reloads both, one after the other: the client asks for the two to trade hands ({@link Swap}) once the main one's
 * full, and reloads the other the usual way, then trades them back. TaCZ only loads the main hand; while they're traded
 * ({@link #traded}) everybody sees it mirrored, each pistol still in its own hand and the right hand loading the left one's
 * (Andy, 2026-12-31: "so the right hand reloads the left weapon, and the left reloads the right as now"). The cyclebow (a pistol to TaCZ) isn't one: its bolts go with its own shot.
 * <p>
 * Aiming a brace (Andy, 2026-12-31: "both weapons should move toward the center when you aim [...] so you get a more precise
 * than hipfire, but never as accurate as a single weapon. thats the tradeoff", then "when you sneak the aim tightens, but thats
 * all you get"): sneaking is its aim, right click being the right one's trigger. Its shots spread {@link #AIMED_SPREAD} of the way from one aimed gun's to the hip's ({@link #loosened}, {@link #scatter}).
 * This is the one rule for any two guns fired from both hands: {@link #brace} says what counts as a pair.
 */
public final class TwinGuns {
	/** An aimed brace's spread: this share of the way from a single gun's aimed spread to its spread from the hip. */
	static final float AIMED_SPREAD = 0.5F;
	/** Vanilla's throw of a projectile per point of inaccuracy, as TaCZ's spread uses. */
	private static final double THROW = 0.0172275;

	/** The client asks: fire the off hand's pistol now. */
	public record Shot() implements CustomPacketPayload {
		public static final Type<Shot> TYPE = new Type<>(JaymosPowers.id("twin_shot"));
		public static final StreamCodec<ByteBuf, Shot> CODEC = StreamCodec.unit(new Shot());

		@Override
		public Type<Shot> type() {
			return TYPE;
		}
	}

	/** The client asks: put the off hand's pistol in the main hand and the main one in the off hand (to reload it). */
	public record Swap() implements CustomPacketPayload {
		public static final Type<Swap> TYPE = new Type<>(JaymosPowers.id("twin_swap"));
		public static final StreamCodec<ByteBuf, Swap> CODEC = StreamCodec.unit(new Swap());

		@Override
		public Type<Swap> type() {
			return TYPE;
		}
	}

	/** The two have traded hands so the left one's can be loaded: the hotbar slot it was done in. Synced to everybody, never saved. */
	private static final AttachmentType<Integer> TRADED = AttachmentRegistry.create(JaymosPowers.id("twin_traded"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Whether {@code who}'s main pistol is really the other hand's, traded in to be loaded: drawn in that hand. */
	public static boolean traded(@Nullable Object who) {
		return who instanceof Player player && player.hasAttached(TRADED);
	}

	/** Once a tick for each player: a trade is over when either pistol or the slot has changed. */
	static void tick(ServerPlayer player) {
		Integer slot = player.getAttached(TRADED);
		if (slot != null && (slot != player.getInventory().getSelectedSlot() || !player.isAlive() || !brace(player))) {
			player.removeAttached(TRADED);
		}
	}

	/** TaCZ's shot timing for the off hand's gun, kept apart from the main hand's. */
	private static final class OffTiming {
		long shootTimestamp = -1L, lastShootTimestamp = -1L;
		int shootCount;
	}

	private static final Map<ServerPlayer, OffTiming> OFF = new WeakHashMap<>();
	/** Gun ids that are pistols, by TaCZ's index. */
	private static final Map<String, Boolean> PISTOL = new ConcurrentHashMap<>();
	/** While the off hand's pistol is being fired. */
	private static boolean firingOff;

	private static boolean looked;
	private static @Nullable Method commonIndex, operatorOf, dataHolder, shoot, aimingProgress, isAiming, inaccuracyOf;
	private static Object @Nullable [] stances;
	private static @Nullable Field shootTimestamp, lastShootTimestamp, shootCount, baseTimestamp;

	private TwinGuns() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Shot.TYPE, Shot.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Swap.TYPE, Swap.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Shot.TYPE, (payload, context) -> fireOff(context.player()));
		ServerPlayNetworking.registerGlobalReceiver(Swap.TYPE, (payload, context) -> swap(context.player()));
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		try {
			Class<?> api = Class.forName("com.tacz.guns.api.TimelessAPI");
			commonIndex = api.getMethod("getCommonGunIndex", Identifier.class);
			Class<?> operator = Class.forName("com.tacz.guns.api.entity.IGunOperator");
			operatorOf = operator.getMethod("fromLivingEntity", LivingEntity.class);
			dataHolder = operator.getMethod("getDataHolder");
			shoot = operator.getMethod("shoot", Supplier.class, Supplier.class, long.class);
			Class<?> holder = Class.forName("com.tacz.guns.entity.shooter.ShooterDataHolder");
			shootTimestamp = holder.getField("shootTimestamp");
			lastShootTimestamp = holder.getField("lastShootTimestamp");
			shootCount = holder.getField("shootCount");
			baseTimestamp = holder.getField("baseTimestamp");
			aimingProgress = operator.getMethod("getSynAimingProgress");
			isAiming = operator.getMethod("getSynIsAiming");
			Class<?> stance = Class.forName("com.tacz.guns.resource.pojo.data.gun.InaccuracyType");
			inaccuracyOf = Class.forName("com.tacz.guns.resource.pojo.data.gun.GunData").getMethod("getInaccuracy", stance);
			stances = new Object[] {stance.getField("STAND").get(null), stance.getField("MOVE").get(null), stance.getField("SNEAK").get(null),
				stance.getField("LIE").get(null), stance.getField("AIM").get(null)};
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't reach TaCZ for pistols in both hands: {}", e.toString());
		}
	}

	/** On the client, TaCZ's client index for a gun id (set by {@code client/armory/TwinGunsClient}): it has the same getters. */
	public static java.util.function.@Nullable Function<Identifier, Optional<?>> clientIndex;

	/** TaCZ's index for the gun in {@code stack} (the common one, else the client's), if any. */
	private static Optional<?> index(ItemStack stack) {
		String id = TaczGuns.gunId(stack);
		look();
		if (id.isEmpty()) {
			return Optional.empty();
		}
		Identifier gun = Identifier.tryParse(id);
		if (gun == null) {
			return Optional.empty();
		}
		try {
			Optional<?> found = commonIndex == null ? Optional.empty() : (Optional<?>) commonIndex.invoke(null, gun);
			if (found.isEmpty() && clientIndex != null) {
				found = clientIndex.apply(gun);
			}
			return found;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return Optional.empty();
		}
	}

	/** {@code index.getter()} on either kind of TaCZ index, or null. */
	private static @Nullable Object call(Object index, String getter) {
		try {
			return index.getClass().getMethod(getter).invoke(index);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}

	/** A pistol of TaCZ's (its index says "pistol"), ours or the future's; not the cyclebow. */
	public static boolean pistol(ItemStack stack) {
		if (!TaczGuns.LOADED || stack.isEmpty() || TaczRepeaters.repeater(stack)) {
			return false;
		}
		String id = TaczGuns.gunId(stack);
		if (id.isEmpty()) {
			return false;
		}
		Boolean known = PISTOL.get(id);
		if (known != null) {
			return known;
		}
		boolean is = DualFlintlocks.taczPistol(stack);
		if (!is) {
			Optional<?> index = index(stack);
			is = index.isPresent() && "pistol".equals(call(index.get(), "getType"));
			if (index.isEmpty()) {
				// (the index isn't there yet: ask again next time)
				return false;
			}
		}
		PISTOL.put(id, is);
		return is;
	}

	/** A brace: a TaCZ pistol in each hand. */
	public static boolean brace(ItemStack main, ItemStack off) {
		return pistol(main) && pistol(off);
	}

	/** {@code who} holds a brace. */
	public static boolean brace(LivingEntity who) {
		return brace(who.getMainHandItem(), who.getOffhandItem());
	}

	/** Whether TaCZ's gun {@code stack} has all the rounds its magazine takes (no attachments counted); true if unknown. */
	public static boolean full(ItemStack stack) {
		Optional<?> index = index(stack);
		Object data = index.isPresent() ? call(index.get(), "getGunData") : null;
		Object most = data == null ? null : call(data, "getAmmoAmount");
		return !(most instanceof Integer amount) || TaczGuns.ammo(stack) >= amount;
	}

	/** Whether {@code who} is fully aimed, as TaCZ counts a shot aimed. */
	private static boolean aimed(LivingEntity who) {
		look();
		try {
			return operatorOf != null && aimingProgress != null && (float) aimingProgress.invoke(operatorOf.invoke(null, who)) >= 1.0F;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** Whether {@code who} is holding aim with a TaCZ gun, however far up it's come. */
	static boolean aiming(LivingEntity who) {
		look();
		try {
			return operatorOf != null && isAiming != null && (boolean) isAiming.invoke(operatorOf.invoke(null, who));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** {@code gun}'s own inaccuracy from the hip as {@code who} stands now, or aimed; negative if TaCZ can't say. */
	private static float inaccuracy(LivingEntity who, ItemStack gun, boolean aimed) {
		Optional<?> index = index(gun);
		Object data = index.isPresent() ? call(index.get(), "getGunData") : null;
		if (data == null || inaccuracyOf == null || stances == null) {
			return -1.0F;
		}
		int stance = aimed ? 4 : who.isVisuallySwimming() ? 3 : who.isCrouching() ? 2 : who.getKnownMovement().horizontalDistanceSqr() > 0.0025 ? 1 : 0;
		try {
			return (float) inaccuracyOf.invoke(data, stances[stance]);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return -1.0F;
		}
	}

	/** The inaccuracy of a TaCZ shot of {@code who}'s that would have been {@code single}: an aimed brace is looser than one gun. */
	public static float loosened(LivingEntity who, ItemStack gun, float single) {
		if (!brace(who) || !aimed(who)) {
			return single;
		}
		float hip = inaccuracy(who, gun, false);
		return hip <= single ? single : single + (hip - single) * AIMED_SPREAD;
	}

	/**
	 * Where a shot of ours along {@code dir} goes when its ball isn't TaCZ's (the Void Flintlock's): thrown off as far as the
	 * gun's own inaccuracy says, loosened as above. One gun by itself still shoots dead straight.
	 */
	public static Vec3 scatter(LivingEntity who, ItemStack gun, Vec3 dir) {
		if (!brace(who)) {
			return dir;
		}
		float off = inaccuracy(who, gun, aimed(who));
		if (off <= 0.0F) {
			return dir;
		}
		double most = THROW * loosened(who, gun, off);
		var random = who.getRandom();
		return dir.add(random.triangle(0.0, most), random.triangle(0.0, most), random.triangle(0.0, most)).normalize();
	}

	/** The hand the TaCZ shot being made now came from: the off hand while {@link #fireOff} fires it. */
	public static InteractionHand shotHand() {
		return firingOff ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
	}

	/** The off hand's pistol, fired through TaCZ's own shot (see the class note). */
	static void fireOff(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || !brace(player) || firingOff) {
			return;
		}
		look();
		if (operatorOf == null || dataHolder == null || shoot == null || shootTimestamp == null || lastShootTimestamp == null
			|| shootCount == null || baseTimestamp == null) {
			return;
		}
		Inventory inventory = player.getInventory();
		int slot = inventory.getSelectedSlot();
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		Object data;
		long mainShot, mainLast;
		int mainCount;
		try {
			Object operator = operatorOf.invoke(null, player);
			data = dataHolder.invoke(operator);
			mainShot = shootTimestamp.getLong(data);
			mainLast = lastShootTimestamp.getLong(data);
			mainCount = shootCount.getInt(data);
			OffTiming timing = OFF.computeIfAbsent(player, p -> new OffTiming());
			shootTimestamp.setLong(data, timing.shootTimestamp);
			lastShootTimestamp.setLong(data, timing.lastShootTimestamp);
			shootCount.setInt(data, timing.shootCount);
			inventory.setItem(slot, off);
			inventory.setItem(Inventory.SLOT_OFFHAND, main);
			firingOff = true;
			try {
				float pitch = player.getXRot(), yaw = player.getYRot();
				long now = System.currentTimeMillis() - baseTimestamp.getLong(data);
				shoot.invoke(operator, (Supplier<Float>) () -> pitch, (Supplier<Float>) () -> yaw, now);
			} finally {
				firingOff = false;
				inventory.setItem(slot, main);
				inventory.setItem(Inventory.SLOT_OFFHAND, off);
				timing.shootTimestamp = shootTimestamp.getLong(data);
				timing.lastShootTimestamp = lastShootTimestamp.getLong(data);
				timing.shootCount = shootCount.getInt(data);
				shootTimestamp.setLong(data, mainShot);
				lastShootTimestamp.setLong(data, mainLast);
				shootCount.setInt(data, mainCount);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.debug("Off-hand pistol shot failed: {}", e.toString());
		}
	}

	/** A pistol just drawn into the off hand: the last one's time between shots isn't its own. */
	static void freshOff(ServerPlayer player) {
		OFF.remove(player);
	}

	/** The two pistols of a brace trade hands (the client reloads the one now in the main hand). */
	static void swap(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || !brace(player)) {
			return;
		}
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		player.setItemInHand(InteractionHand.MAIN_HAND, off);
		player.setItemInHand(InteractionHand.OFF_HAND, main);
		if (player.hasAttached(TRADED)) {
			player.removeAttached(TRADED);
		} else {
			player.setAttached(TRADED, player.getInventory().getSelectedSlot());
		}
		// (their shot timings trade too)
		OffTiming timing = OFF.remove(player);
		look();
		if (timing != null && operatorOf != null && dataHolder != null && shootTimestamp != null && lastShootTimestamp != null && shootCount != null) {
			try {
				Object data = dataHolder.invoke(operatorOf.invoke(null, player));
				OffTiming was = new OffTiming();
				was.shootTimestamp = shootTimestamp.getLong(data);
				was.lastShootTimestamp = lastShootTimestamp.getLong(data);
				was.shootCount = shootCount.getInt(data);
				shootTimestamp.setLong(data, timing.shootTimestamp);
				lastShootTimestamp.setLong(data, timing.lastShootTimestamp);
				shootCount.setInt(data, timing.shootCount);
				OFF.put(player, was);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// the timings just start over
			}
		}
	}
}
