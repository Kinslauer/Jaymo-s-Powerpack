package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * <li>a soft snap onto the nearest foe in front within {@link #AIM_RANGE} blocks, else where you look ({@link Drawn}). Andy
 * (2026-12-31): "fire the four shots all at different targets with the twosome time like ability, or let them all into one
 * target". From the hip each shot turns on a foe this string hasn't shot at yet, and goes round again once all have had one;
 * holding aim (sneaking, with one in each hand) keeps every shot on the one you're locked to while it stands;</li>
 * <li>a pistol in each hand (Andy, 2026-12-31: "make left click fire the left weapon, and right click fire the right"): each
 * button fires its own, and each hand draws itself the next loaded one; the other needn't wait for it;</li>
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

	/**
	 * A string under way from game time {@code start} (the shot): from the spent pistol's home to the next's ({@link BodyWeapons.Home}
	 * ordinals, -1 none), and whether it's the off hand's.
	 */
	public record Draw(long start, int from, int to, boolean off) {
		public static final StreamCodec<ByteBuf, Draw> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Draw::start,
			ByteBufCodecs.VAR_INT, Draw::from,
			ByteBufCodecs.VAR_INT, Draw::to,
			ByteBufCodecs.BOOL, Draw::off,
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

	/** Each hand's by itself: a pistol in each hand is two strings, each hand drawing its own next one. */
	private static final Map<UUID, Pending> PENDING = new HashMap<>(), PENDING_OFF = new HashMap<>();
	/** A string's foes shot at so far, the last of them, whether aim was held for that shot, and when it was. */
	private static final class Volley {
		final Set<UUID> shotAt = new HashSet<>();
		@Nullable UUID last;
		boolean one;
		long at;
	}

	/** A string is over this many ticks after its last shot: the next starts with nobody shot at. */
	static final int VOLLEY_TICKS = 60;
	private static final Map<UUID, Volley> VOLLEYS = new HashMap<>();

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

	/**
	 * {@code player} just fired our pistol from {@code hand} (TaCZ's GunFireEvent, on the server). For the off hand's shot the two
	 * have traded places till it's made ({@link TwinGuns#fireOff}), so either way the one fired is in the main hand here.
	 */
	static void fired(ServerPlayer player, InteractionHand hand) {
		if (player.isSpectator() || !player.isAlive() || !isPistol(player.getMainHandItem())) {
			return;
		}
		// Andy (2026-12-08): "this is only for if you use the flintlocks in combat mode with a lockon, otherwise they
		// fire like they used to." LockOn.target is only someone in combat mode with a lock held.
		LivingEntity locked = com.jaymospowers.core.LockOn.target(player);
		if (locked == null) {
			return;
		}
		// the one just shot at; the next pistol turns on someone else if there's anyone, unless aim is held
		Volley volley = VOLLEYS.computeIfAbsent(player.getUUID(), id -> new Volley());
		long shotAt = player.level().getGameTime();
		if (shotAt - volley.at > VOLLEY_TICKS || shotAt < volley.at) {
			volley.shotAt.clear();
		}
		volley.at = shotAt;
		volley.last = locked.getUUID();
		volley.one = TwinGuns.aiming(player);
		volley.shotAt.add(locked.getUUID());
		int slot = player.getInventory().getSelectedSlot();
		if (loadedPistol(player.getOffhandItem())) {
			// the other hand's can fire at once, so the view needn't wait for this one's draw
			turn(player);
		}
		int next = next(player, slot, -100);
		if (next == Integer.MIN_VALUE) {
			return;
		}
		long now = player.level().getGameTime();
		boolean off = hand == InteractionHand.OFF_HAND;
		(off ? PENDING_OFF : PENDING).put(player.getUUID(), new Pending(now + HOLSTER_TICKS, slot));
		BodyWeapons.Home from = off ? null : BodyWeapons.homeOf(player, slot);
		BodyWeapons.Home to = BodyWeapons.homeOf(player, next);
		player.setAttached(STRING, new Draw(now, from == null ? -1 : from.ordinal(), to == null ? -1 : to.ordinal(), off));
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
		due(server, PENDING, InteractionHand.MAIN_HAND);
		due(server, PENDING_OFF, InteractionHand.OFF_HAND);
		if (!VOLLEYS.isEmpty() && server.getTickCount() % 200 == 0) {
			VOLLEYS.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Draw draw = player.getAttached(STRING);
			if (draw != null && (player.level().getGameTime() - draw.start() > DONE_TICKS || player.level().getGameTime() < draw.start())) {
				player.removeAttached(STRING);
			}
		}
	}

	private static void due(MinecraftServer server, Map<UUID, Pending> pending, InteractionHand hand) {
		pending.entrySet().removeIf(entry -> {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				VOLLEYS.remove(entry.getKey());
				return true;
			}
			if (player.level().getGameTime() < entry.getValue().due()) {
				return false;
			}
			if (hand == InteractionHand.OFF_HAND) {
				swapOff(player);
			} else {
				swap(player, entry.getValue().slot());
			}
			return true;
		});
	}

	/** The off hand's swap: its spent pistol for the next loaded one. */
	private static void swapOff(ServerPlayer player) {
		int next = !player.isAlive() || player.isSpectator() || player.isUsingItem() || !isPistol(player.getOffhandItem())
			? Integer.MIN_VALUE : next(player, player.getInventory().getSelectedSlot(), -100);
		if (next == Integer.MIN_VALUE) {
			player.removeAttached(STRING);
			return;
		}
		bring(player, next, InteractionHand.OFF_HAND);
		TwinGuns.freshOff(player);
		drawn(player);
	}

	/** The main hand's swap, {@link #HOLSTER_TICKS} after the shot from hotbar slot {@code slot}. */
	private static void swap(ServerPlayer player, int slot) {
		Inventory inventory = player.getInventory();
		ItemStack held = player.getMainHandItem();
		// the hand was changed meanwhile (another slot picked, the gun dropped or put away), or the player is out of it
		if (!player.isAlive() || player.isSpectator() || player.isUsingItem() || inventory.getSelectedSlot() != slot || !isPistol(held)) {
			player.removeAttached(STRING);
			return;
		}
		ItemStack off = player.getOffhandItem();
		int next = next(player, slot, -100);
		if (next == Integer.MIN_VALUE) {
			player.removeAttached(STRING);
			return;
		}
		Draw draw = player.getAttached(STRING);
		BodyWeapons.Home to = BodyWeapons.homeOf(player, next);
		if (draw != null) {
			player.setAttached(STRING, new Draw(draw.start(), draw.from(), to == null ? -1 : to.ordinal(), false));
		}
		bring(player, next, InteractionHand.MAIN_HAND);
		// a spent one left in the off hand, with no draw of its own coming, is put away for another loaded one too
		if (isPistol(off) && !loadedPistol(off) && !PENDING_OFF.containsKey(player.getUUID())) {
			int second = next(player, inventory.getSelectedSlot(), next);
			if (second != Integer.MIN_VALUE) {
				bring(player, second, InteractionHand.OFF_HAND);
				TwinGuns.freshOff(player);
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
		turn(player);
	}

	/** Turns {@code player}'s view on the next foe. */
	private static void turn(ServerPlayer player) {
		LivingEntity target = target(player);
		ServerPlayNetworking.send(player, new Drawn(target == null ? -1 : target.getId()));
	}

	/**
	 * The foe to turn on: alive, hostile to {@code player} (a monster, a mob after them, whoever they're fighting), in
	 * sight within {@link #AIM_RANGE} blocks and {@link #AIM_CONE} of the look; nearest the look first, nearer first, and
	 * one this string hasn't shot at while there is any, else not the last one while there's another. With aim held, the
	 * last one again while it stands.
	 */
	private static @Nullable LivingEntity target(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Volley volley = VOLLEYS.computeIfAbsent(player.getUUID(), id -> new Volley());
		LivingEntity best = null, other = null, fresh = null;
		double bestScore = Double.MAX_VALUE, otherScore = Double.MAX_VALUE, freshScore = Double.MAX_VALUE;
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
			boolean last = living.getUUID().equals(volley.last);
			if (last && volley.one) {
				return living;
			}
			double score = (1.0 - cos) * 4.0 + distance / AIM_RANGE;
			if (score < bestScore) {
				bestScore = score;
				best = living;
			}
			if (!last && score < otherScore) {
				otherScore = score;
				other = living;
			}
			if (!volley.shotAt.contains(living.getUUID()) && score < freshScore) {
				freshScore = score;
				fresh = living;
			}
		}
		if (fresh != null) {
			return fresh;
		}
		// everyone here has had one: round again
		volley.shotAt.clear();
		if (volley.last != null) {
			volley.shotAt.add(volley.last);
		}
		return other != null ? other : best;
	}

	private static boolean hostile(ServerPlayer player, LivingEntity living) {
		return living instanceof Enemy || living instanceof Mob mob && mob.getTarget() == player
			|| living == player.getLastHurtByMob() || living == player.getLastHurtMob();
	}
}
