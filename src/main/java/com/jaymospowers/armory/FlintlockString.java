package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The four-pistol string (Andy, 2026-12-08: "up to 4 usable in a string, animated like pictured", a clip of a hooded
 * duellist drawing, firing and dropping four pistols on four guards). Fire our flintlock pistol ({@link TaczFlintlocks})
 * and the spent one goes back to its home on the body while the next loaded one you carry comes out, with no Q:
 * <pre>
 *   tick 0        the shot (TaCZ: the kick, the lock's spark and flash)
 *   0 - HOLSTER   the hand takes the spent pistol back to its home (third person; first person plays its put-away after)
 *   HOLSTER       the swap: the next loaded pistol is in the hand, and the view eases onto the next foe
 *   - DONE        the hand crosses to that pistol's home and brings it up (TaCZ's quarter-second draw in first person)
 * </pre>
 * about 0.7 s a pistol. Andy's answers (2026-12-08):
 * <ul>
 * <li>the pistols come from the hotbar and the tool belt's base slots, the ones worn on the body, drawn in the order of
 * their homes: chest left, chest right, sash left, sash right ({@link BodyWeapons#pistolSources}); four at most;</li>
 * <li>each click fires; holding the button fires the next as soon as it's up ({@code client/armory/FlintlockStringClient});</li>
 * <li>a soft snap onto the nearest foe in front within {@link #AIM_RANGE} blocks, a different one each shot when there
 * is one, else where you look ({@link Drawn});</li>
 * <li>a pistol in each hand: the off hand's comes over to fire too (TaCZ fires only the main hand), then two are drawn;</li>
 * <li>spent pistols are holstered empty and loaded one by one as ever; players only, NPCs later.</li>
 * </ul>
 * Only in combat mode with a lock-on (Andy, 2026-12-08): without a lock the pistol fires as it always did, nothing more
 * drawn. In the string the lock itself moves on to the next foe ({@code client/LockOnClient#lockOnto}), so its camera
 * turns you; if the shot killed the one locked, the lock is taken up again on the next.
 * Everyone sees the arm through the synced {@link #STRING} ({@code client/power/arsenal/ArsenalArmPose}).
 */
public final class FlintlockString {
	/** Ticks from the shot to the swap (the hand back at the spent pistol's home), and to the end of the draw. */
	public static final int HOLSTER_TICKS = 5;
	public static final int DONE_TICKS = 13;
	/** How far (blocks) and how far off the look (the cosine of the widest angle, 70 degrees) a foe is snapped onto. */
	static final double AIM_RANGE = 16.0;
	static final double AIM_CONE = Math.cos(Math.toRadians(70.0));

	/** A string under way from game time {@code start} (the shot): from the spent pistol's home to the next's ({@link BodyWeapons.Home} ordinals, -1 none). */
	public record Draw(long start, int from, int to) {
		public static final StreamCodec<ByteBuf, Draw> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Draw::start,
			ByteBufCodecs.VAR_INT, Draw::from,
			ByteBufCodecs.VAR_INT, Draw::to,
			Draw::new);
	}

	public static final AttachmentType<Draw> STRING = AttachmentRegistry.create(JaymosPowers.id("flintlock_string"),
		builder -> builder.syncWith(Draw.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** Server to the shooter: the next pistol is out; ease the view onto {@code target} (an entity id, -1 for none). */
	public record Drawn(int target) implements CustomPacketPayload {
		public static final Type<Drawn> TYPE = new Type<>(JaymosPowers.id("flintlock_string_drawn"));
		public static final StreamCodec<ByteBuf, Drawn> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Drawn::target, Drawn::new);

		@Override
		public Type<Drawn> type() {
			return TYPE;
		}
	}

	/** Per player: the swap's game time and the hotbar slot the shot was fired from. */
	private record Pending(long due, int slot) {
	}

	private static final Map<UUID, Pending> PENDING = new HashMap<>();
	/** Per player: the foe the last pistol was turned on, so the next turns on another. */
	private static final Map<UUID, UUID> LAST_TARGET = new HashMap<>();

	private FlintlockString() {
	}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Drawn.TYPE, Drawn.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(FlintlockString::tick);
	}

	/** Our flintlock pistol (the TaCZ one), loaded or not. */
	public static boolean isPistol(ItemStack stack) {
		return TaczFlintlocks.PISTOL.equals(TaczGuns.flintlockName(stack));
	}

	private static boolean loadedPistol(ItemStack stack) {
		return isPistol(stack) && TaczGuns.ammo(stack) > 0;
	}

	/** {@code player} just fired our pistol from the main hand (TaCZ's GunFireEvent, on the server). */
	static void fired(ServerPlayer player) {
		if (player.isSpectator() || !player.isAlive() || !isPistol(player.getMainHandItem())) {
			return;
		}
		// Andy (2026-12-08): "this is only for if you use the flintlocks in combat mode with a lockon, otherwise they
		// fire like they used to." LockOn.target is only someone in combat mode with a lock held.
		LivingEntity locked = com.jaymospowers.core.LockOn.target(player);
		if (locked == null) {
			return;
		}
		// the one just shot at; the next pistol turns on someone else if there's anyone
		LAST_TARGET.put(player.getUUID(), locked.getUUID());
		int slot = player.getInventory().getSelectedSlot();
		boolean twin = loadedPistol(player.getOffhandItem());
		int next = twin ? -1 : next(player, slot, -100);
		if (!twin && next == Integer.MIN_VALUE) {
			return;
		}
		long now = player.level().getGameTime();
		PENDING.put(player.getUUID(), new Pending(now + HOLSTER_TICKS, slot));
		BodyWeapons.Home from = BodyWeapons.homeOf(player, slot);
		BodyWeapons.Home to = twin ? null : BodyWeapons.homeOf(player, next);
		// (the off hand's pistol coming over is a swap of hands, not a trip to the body)
		player.setAttached(STRING, new Draw(now, twin || from == null ? -1 : from.ordinal(), to == null ? -1 : to.ordinal()));
	}

	/**
	 * The first source (a hotbar slot, or {@link BodyWeapons#beltSource}) holding a loaded pistol, in home order, that
	 * isn't {@code held} (the hotbar slot in hand) or {@code skip}; {@link Integer#MIN_VALUE} for none.
	 */
	private static int next(ServerPlayer player, int held, int skip) {
		Inventory inventory = player.getInventory();
		List<ItemStack> belt = Toolbelt.base(player);
		for (int source : BodyWeapons.pistolSources(player)) {
			if (source == held || source == skip) {
				continue;
			}
			int b = BodyWeapons.beltSlot(source);
			ItemStack stack = b >= 0 ? (b < belt.size() ? belt.get(b) : ItemStack.EMPTY) : inventory.getItem(source);
			if (loadedPistol(stack)) {
				return source;
			}
		}
		return Integer.MIN_VALUE;
	}

	private static void tick(MinecraftServer server) {
		PENDING.entrySet().removeIf(entry -> {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				return true;
			}
			if (player.level().getGameTime() < entry.getValue().due()) {
				return false;
			}
			swap(player, entry.getValue().slot());
			return true;
		});
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Draw draw = player.getAttached(STRING);
			if (draw != null && (player.level().getGameTime() - draw.start() > DONE_TICKS || player.level().getGameTime() < draw.start())) {
				player.removeAttached(STRING);
			}
		}
	}

	/** The swap, {@link #HOLSTER_TICKS} after the shot from hotbar slot {@code slot}. */
	private static void swap(ServerPlayer player, int slot) {
		Inventory inventory = player.getInventory();
		ItemStack held = player.getMainHandItem();
		// the hand was changed meanwhile (another slot picked, the gun dropped or put away), or the player is out of it
		if (!player.isAlive() || player.isSpectator() || player.isUsingItem() || inventory.getSelectedSlot() != slot || !isPistol(held)) {
			player.removeAttached(STRING);
			return;
		}
		ItemStack off = player.getOffhandItem();
		if (loadedPistol(off)) {
			// twin pistols: the off hand's comes over to the main hand to fire, the spent one goes to the off hand
			player.setItemInHand(InteractionHand.MAIN_HAND, off);
			player.setItemInHand(InteractionHand.OFF_HAND, held);
			drawn(player);
			return;
		}
		int next = next(player, slot, -100);
		if (next == Integer.MIN_VALUE) {
			player.removeAttached(STRING);
			return;
		}
		Draw draw = player.getAttached(STRING);
		BodyWeapons.Home to = BodyWeapons.homeOf(player, next);
		if (draw != null) {
			player.setAttached(STRING, new Draw(draw.start(), draw.from(), to == null ? -1 : to.ordinal()));
		}
		bring(player, next, InteractionHand.MAIN_HAND);
		// both hands were firing: the spent one in the off hand is put away for another loaded one too
		if (isPistol(off)) {
			int second = next(player, inventory.getSelectedSlot(), next);
			if (second != Integer.MIN_VALUE) {
				bring(player, second, InteractionHand.OFF_HAND);
			}
		}
		drawn(player);
	}

	/** The pistol at {@code source} into {@code hand}: for the main hand a hotbar slot is selected, else stacks trade places. */
	private static void bring(ServerPlayer player, int source, InteractionHand hand) {
		Inventory inventory = player.getInventory();
		int belt = BodyWeapons.beltSlot(source);
		ItemStack inHand = player.getItemInHand(hand);
		if (belt >= 0) {
			player.setItemInHand(hand, Toolbelt.exchangeBase(player, belt, inHand));
		} else if (hand == InteractionHand.MAIN_HAND) {
			inventory.setSelectedSlot(source);
			player.connection.send(new ClientboundSetHeldSlotPacket(source));
		} else {
			player.setItemInHand(hand, inventory.getItem(source));
			inventory.setItem(source, inHand);
		}
	}

	/** The next pistol is in hand: the sound of it, and the view turned on the next foe. */
	private static void drawn(ServerPlayer player) {
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(),
			SoundSource.PLAYERS, 0.6F, 1.5F);
		LivingEntity target = target(player);
		if (target != null) {
			LAST_TARGET.put(player.getUUID(), target.getUUID());
		}
		ServerPlayNetworking.send(player, new Drawn(target == null ? -1 : target.getId()));
	}

	/**
	 * The foe to turn on: alive, hostile to {@code player} (a monster, a mob after them, whoever they're fighting), in
	 * sight within {@link #AIM_RANGE} blocks and {@link #AIM_CONE} of the look; nearest the look first, nearer first,
	 * and not the last one shot at while there's another.
	 */
	private static @Nullable LivingEntity target(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		UUID last = LAST_TARGET.get(player.getUUID());
		LivingEntity best = null, fresh = null;
		double bestScore = Double.MAX_VALUE, freshScore = Double.MAX_VALUE;
		for (LivingEntity living : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(AIM_RANGE),
			living -> living != player && living.isAlive() && !living.isSpectator() && hostile(player, living))) {
			Vec3 to = living.getBoundingBox().getCenter().subtract(eye);
			double distance = to.length();
			if (distance > AIM_RANGE || distance < 1.0E-3) {
				continue;
			}
			double cos = to.scale(1.0 / distance).dot(look);
			if (cos < AIM_CONE || !player.hasLineOfSight(living)) {
				continue;
			}
			double score = (1.0 - cos) * 4.0 + distance / AIM_RANGE;
			if (score < bestScore) {
				bestScore = score;
				best = living;
			}
			if (!living.getUUID().equals(last) && score < freshScore) {
				freshScore = score;
				fresh = living;
			}
		}
		return fresh != null ? fresh : best;
	}

	private static boolean hostile(ServerPlayer player, LivingEntity living) {
		return living instanceof Enemy || living instanceof Mob mob && mob.getTarget() == player
			|| living == player.getLastHurtByMob() || living == player.getLastHurtMob();
	}
}
