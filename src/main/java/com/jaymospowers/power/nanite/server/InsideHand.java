package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.arsenal.Summoned;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.Inside;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.NanoTools;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.mixin.AbstractArrowAccessor;
import com.jaymospowers.power.nanite.unbound.Unbound;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.allay.Allay;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DecoratedPotBlock;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Something inside your nanites forming in your hand as itself: the bow draws, the trident flies, the shield blocks, each
 * just as strong as the real one. What's in the hand is a copy, marked as the nanites' ({@link NanoItems#FORMED}) and as
 * conjured ({@link Summoned}: no chest, bundle or trade takes it); the real one stays inside, and every change to the copy
 * (wear, a loaded bolt, a coating) is written back to it at once, never past its last use.
 *
 * It's only ever in one place. Let go of it any way at all (another slot, dropped, your nanites busy being something else)
 * and it's back inside. Thrown, it's out there until it has lain a moment, flown too far, or come back on its own: then it
 * breaks into cubes and streams home, and until it has, there isn't another to throw.
 */
public final class InsideHand {
	private InsideHand() {
	}

	/** The conjured mark's own batch: the Pocket Arsenal's counts leave these alone. */
	private static final int BATCH = 0x4E41_4E49;
	/** How long the conjured mark lasts (ticks), put back up once it's half gone: a copy lost somewhere fades by itself. */
	private static final int LASTS = 24_000;
	/** A thrown thing starts home this long after it comes to rest, or this long after it was thrown whatever it's doing (ticks). */
	private static final int LIES = 20;
	private static final int FLIES = 200;
	/** ...or from this far away (blocks). */
	private static final double FAR = 64.0;
	/** Copies no player is holding on purpose are looked for this often (ticks). */
	private static final int SWEEP = 20;
	private static final DustParticleOptions CUBES = new DustParticleOptions(0xD38FFA, 0.7F);

	/** One thing that's out: which forming it was, how it looked last tick, and the thrown thing it is now (if thrown). */
	private static final class Formed {
		final int serial;
		ItemStack seen;
		@Nullable AbstractArrow thrown;
		int flown;
		int lain;

		Formed(final int serial, final ItemStack seen) {
			this.serial = serial;
			this.seen = seen;
		}
	}

	private static final Map<UUID, EnumMap<InsideKind, Formed>> OUT = new HashMap<>();
	/** What each player formed last, for the key to form again. */
	private static final Map<UUID, InsideKind> LAST = new HashMap<>();
	private static int serials;

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(InsideHand::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof AbstractArrow arrow) {
				thrown(arrow);
			}
		});
		// it isn't really theirs to give away or put on show
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) ->
			is(player.getItemInHand(hand)) && (entity instanceof ItemFrame || entity instanceof ArmorStand || entity instanceof Allay)
				? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (!is(player.getItemInHand(hand))) {
				return InteractionResult.PASS;
			}
			final Block block = level.getBlockState(hit.getBlockPos()).getBlock();
			return block instanceof DecoratedPotBlock || block instanceof ShelfBlock ? InteractionResult.FAIL : InteractionResult.PASS;
		});
	}

	/** Is this one of the nanites' copies? */
	public static boolean is(final ItemStack stack) {
		return !stack.isEmpty() && stack.has(NanoItems.FORMED);
	}

	/** Which kinds are out of this player right now, formed in a hand or thrown (a bit each). */
	public static int out(final Player player) {
		final Map<InsideKind, Formed> out = OUT.get(player.getUUID());
		int bits = 0;
		if (out != null) {
			for (InsideKind kind : out.keySet()) {
				bits |= 1 << kind.ordinal();
			}
		}
		return bits;
	}

	/** Which of this player's things this copy is (null: it isn't theirs, or not their latest). */
	private static @Nullable InsideKind live(final Player player, final ItemStack stack) {
		final Integer serial = stack.isEmpty() ? null : stack.get(NanoItems.FORMED);
		final Map<InsideKind, Formed> out = serial == null ? null : OUT.get(player.getUUID());
		if (out != null) {
			for (Map.Entry<InsideKind, Formed> one : out.entrySet()) {
				if (one.getValue().serial == serial) {
					return one.getKey();
				}
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ forming

	/** This one forms in your hand (a shield in the other one, if that's free); if it's there already, back in it goes. */
	public static void form(final ServerPlayer player, final InsideKind kind) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || player.isSpectator() || Unbound.shaken(player)) {
			return;
		}
		if (!kind.forms()) {
			if (kind == InsideKind.SHULKER_BOX) {
				PocketServer.open(player);
			}
			return;
		}
		if (!NanoTools.handsFree(state.form())) {
			player.sendOverlayMessage(Txt.t("inside.no_hands", "No hands to hold it in right now"));
			return;
		}
		final ItemStack real = Inside.of(player).get(kind);
		if (real.isEmpty()) {
			player.sendOverlayMessage(Txt.t("inside.none", "Nothing of that kind inside you"));
			return;
		}
		final Map<InsideKind, Formed> had = OUT.get(player.getUUID());
		final Formed already = had == null ? null : had.get(kind);
		if (already != null) {
			if (already.thrown == null) {
				recall(player, kind);
			} else {
				player.sendOverlayMessage(Txt.t("inside.still_out", "%s is still out there: it's on its way back", real.getHoverName()));
			}
			return;
		}
		if (real.isDamageableItem() && real.nextDamageWillBreak()) {
			player.sendOverlayMessage(Txt.t("inside.worn_out", "%s is worn out: mend it before you use it again", real.getHoverName()));
			return;
		}
		final boolean offHand = kind == InsideKind.SHIELD && player.getOffhandItem().isEmpty();
		if (!offHand) {
			final InsideKind held = live(player, player.getMainHandItem());
			if (held != null) {
				recall(player, held); // (one for the other)
			}
			if (!player.getMainHandItem().isEmpty() && !freeSlot(player)) {
				player.sendOverlayMessage(Txt.t("inside.hands_full", "Your hands are full: leave a hotbar slot empty for it"));
				return;
			}
		}
		final int serial = ++serials;
		final ItemStack copy = real.copyWithCount(1);
		copy.set(NanoItems.FORMED, serial);
		copy.set(Summoned.TYPE, new Summoned(player.getUUID(), player.level().getGameTime() + LASTS, BATCH));
		OUT.computeIfAbsent(player.getUUID(), id -> new EnumMap<>(InsideKind.class)).put(kind, new Formed(serial, copy.copy()));
		LAST.put(player.getUUID(), kind);
		player.setItemInHand(offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, copy);
		Inside.show(player);
		InsideServer.fx(player, ItemStack.EMPTY, real, offHand, true);
	}

	/** To an empty hotbar slot, if there is one. */
	private static boolean freeSlot(final ServerPlayer player) {
		final Inventory inventory = player.getInventory();
		for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
			if (inventory.getItem(slot).isEmpty()) {
				inventory.setSelectedSlot(slot);
				player.connection.send(new ClientboundSetHeldSlotPacket(slot));
				return true;
			}
		}
		return false;
	}

	/** The last thing formed, again (or the first there is, weapons before tools). False with nothing inside to form. */
	static boolean again(final ServerPlayer player) {
		final Inside inside = Inside.of(player);
		final InsideKind last = LAST.get(player.getUUID());
		if (last != null && inside.has(last)) {
			form(player, last);
			return true;
		}
		for (InsideKind kind : FIRST) {
			if (inside.has(kind)) {
				form(player, kind);
				return true;
			}
		}
		return false;
	}

	private static final InsideKind[] FIRST = {InsideKind.SWORD, InsideKind.MACE, InsideKind.SPEAR, InsideKind.TRIDENT, InsideKind.BOW,
		InsideKind.CROSSBOW, InsideKind.SHIELD, InsideKind.AXE, InsideKind.PICKAXE, InsideKind.SHOVEL, InsideKind.HOE, InsideKind.SHEARS};

	/** Anything formed in a hand goes back in (the main hand's first). False if neither holds one. */
	static boolean putAway(final ServerPlayer player) {
		InsideKind kind = live(player, player.getMainHandItem());
		if (kind == null && player.getMainHandItem().isEmpty()) {
			kind = live(player, player.getOffhandItem());
		}
		if (kind == null) {
			return false;
		}
		recall(player, kind);
		return true;
	}

	// ------------------------------------------------------------------ back in

	/** Everything that's out of this player comes back in (dying, leaving, the nanites coming out). */
	public static void recallAll(final ServerPlayer player) {
		final Map<InsideKind, Formed> out = OUT.get(player.getUUID());
		if (out != null) {
			for (InsideKind kind : List.copyOf(out.keySet())) {
				recall(player, kind);
			}
		}
		OUT.remove(player.getUUID());
		LAST.remove(player.getUUID());
		sweep(player, InsideHand::is);
	}

	/** This one comes back in from wherever it is, as worn as it is by now. */
	static void recall(final ServerPlayer player, final InsideKind kind) {
		final Map<InsideKind, Formed> out = OUT.get(player.getUUID());
		final Formed formed = out == null ? null : out.get(kind);
		if (formed == null) {
			return;
		}
		if (formed.thrown != null) {
			home(player, kind, formed);
			return;
		}
		final boolean offHand = serial(player.getOffhandItem(), formed.serial);
		final ItemStack held = offHand ? player.getOffhandItem() : player.getMainHandItem();
		if (serial(held, formed.serial)) {
			write(player, kind, held);
		}
		over(player, kind, out);
		sweep(player, stack -> serial(stack, formed.serial));
		InsideServer.fx(player, Inside.of(player).get(kind), ItemStack.EMPTY, offHand, false);
	}

	private static void over(final ServerPlayer player, final InsideKind kind, final Map<InsideKind, Formed> out) {
		out.remove(kind);
		if (out.isEmpty()) {
			OUT.remove(player.getUUID());
		}
		Inside.show(player);
	}

	private static boolean serial(final ItemStack stack, final int serial) {
		final Integer has = stack.isEmpty() ? null : stack.get(NanoItems.FORMED);
		return has != null && has == serial;
	}

	/** The copy as it is now becomes the real one inside, but for the marks, and never past its last use. */
	private static void write(final ServerPlayer player, final InsideKind kind, final ItemStack copy) {
		final ItemStack real = copy.copyWithCount(1);
		real.remove(NanoItems.FORMED);
		real.remove(Summoned.TYPE);
		if (real.isDamageableItem()) {
			real.setDamageValue(Math.min(real.getMaxDamage() - 1, real.getDamageValue()));
		}
		final Inside inside = Inside.of(player);
		if (inside.has(kind) && !ItemStack.matches(inside.get(kind), real)) {
			Inside.set(player, inside.with(kind, real));
		}
	}

	/** Takes every such stack off a player: their inventory, and the pointer. */
	private static void sweep(final ServerPlayer player, final Predicate<ItemStack> which) {
		final Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (which.test(inventory.getItem(slot))) {
				inventory.setItem(slot, ItemStack.EMPTY);
			}
		}
		if (which.test(player.containerMenu.getCarried())) {
			player.containerMenu.setCarried(ItemStack.EMPTY);
		}
	}

	// ------------------------------------------------------------------ every tick

	private static void tick(final MinecraftServer server) {
		if (!OUT.isEmpty()) {
			for (UUID id : List.copyOf(OUT.keySet())) {
				final ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player == null) {
					OUT.remove(id);
				} else {
					tick(player);
				}
			}
		}
		if (server.getTickCount() % SWEEP == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				sweep(player, stack -> is(stack) && live(player, stack) == null);
			}
		}
	}

	/** One tick of everything that's out of this player (public for the tests, whose players don't tick with the server's). */
	public static void tick(final ServerPlayer player) {
		final Map<InsideKind, Formed> out = OUT.get(player.getUUID());
		if (out == null) {
			return;
		}
		final NanoState state = NanoAttachments.get(player);
		final boolean hands = state.absorbed() && NanoTools.handsFree(state.form()) && !Unbound.shaken(player) && player.isAlive();
		for (Map.Entry<InsideKind, Formed> one : new ArrayList<>(out.entrySet())) {
			final InsideKind kind = one.getKey();
			final Formed formed = one.getValue();
			final ItemStack held = serial(player.getMainHandItem(), formed.serial) ? player.getMainHandItem()
				: serial(player.getOffhandItem(), formed.serial) ? player.getOffhandItem() : ItemStack.EMPTY;
			if (formed.thrown != null) {
				if (held.isEmpty()) {
					fly(player, kind, formed);
					continue;
				}
				formed.thrown = null; // (creative: it never left the hand, and what flew is only a copy)
			}
			if (held.isEmpty()) {
				lost(player, kind, formed, out);
				continue;
			}
			if (!ItemStack.matches(held, formed.seen)) {
				write(player, kind, held);
				formed.seen = held.copy();
			}
			if (!hands) {
				recall(player, kind);
			} else if (held.isDamageableItem() && held.nextDamageWillBreak()) {
				recall(player, kind);
				player.sendOverlayMessage(Txt.t("inside.worn_out", "%s is worn out: mend it before you use it again", held.getHoverName()));
			} else {
				final Summoned mark = Summoned.of(held);
				if (mark != null && mark.expires() - player.level().getGameTime() < LASTS / 2) {
					held.set(Summoned.TYPE, new Summoned(player.getUUID(), player.level().getGameTime() + LASTS, BATCH));
				}
			}
		}
	}

	/** It isn't in either hand any more: put away in another slot, dropped, or broken by one blow too many. */
	private static void lost(final ServerPlayer player, final InsideKind kind, final Formed formed, final Map<InsideKind, Formed> out) {
		final ItemStack real = Inside.of(player).get(kind);
		final boolean here = holds(player, formed.serial);
		if (!here && real.isDamageableItem() && real.getMaxDamage() - real.getDamageValue() <= BREAKS) {
			final ItemStack worn = real.copy();
			worn.setDamageValue(worn.getMaxDamage() - 1);
			Inside.set(player, Inside.of(player).with(kind, worn));
		}
		if (here) {
			recall(player, kind);
		} else {
			over(player, kind, out);
		}
	}

	/** A copy gone from both hands with this little wear left to go was broken by its last blow. */
	private static final int BREAKS = 3;

	private static boolean holds(final ServerPlayer player, final int serial) {
		final Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			if (serial(inventory.getItem(slot), serial)) {
				return true;
			}
		}
		return serial(player.containerMenu.getCarried(), serial);
	}

	// ------------------------------------------------------------------ dropped and thrown

	/** One of the nanites' copies lies on the ground (from ItemEntityMixin): it breaks into cubes, and is back inside. True if it was one. */
	public static boolean dropped(final ServerLevel level, final ItemEntity item) {
		if (!is(item.getItem())) {
			return false;
		}
		puff(level, item.position().add(0.0, 0.2, 0.0));
		return true;
	}

	/** Something was thrown (or shot): if it's a copy the nanites formed, it's theirs to bring back, and nobody else's to pick up. */
	private static void thrown(final AbstractArrow arrow) {
		final ItemStack stack = arrow.getPickupItemStackOrigin();
		if (!is(stack)) {
			return;
		}
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		if (arrow.getOwner() instanceof ServerPlayer player) {
			final InsideKind kind = live(player, stack);
			final Formed formed = kind == null ? null : OUT.get(player.getUUID()).get(kind);
			if (formed != null && formed.thrown == null) {
				formed.thrown = arrow;
				formed.flown = 0;
				formed.lain = 0;
			}
		}
	}

	private static void fly(final ServerPlayer player, final InsideKind kind, final Formed formed) {
		final AbstractArrow arrow = formed.thrown;
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		formed.flown++;
		formed.lain = ((AbstractArrowAccessor) arrow).nanotech$inGround() ? formed.lain + 1 : 0;
		final double away = arrow.level() == player.level() ? arrow.distanceToSqr(player) : Double.MAX_VALUE;
		// (Loyalty brings it back by itself: into the hand's reach)
		final boolean returned = arrow.isNoPhysics() && formed.flown > 5 && away < 6.0;
		if (arrow.isRemoved() || formed.lain >= LIES || formed.flown >= FLIES || away > FAR * FAR || returned) {
			home(player, kind, formed);
		}
	}

	/** A thrown one breaks into cubes and streams home, as worn as the throw left it. */
	private static void home(final ServerPlayer player, final InsideKind kind, final Formed formed) {
		final AbstractArrow arrow = formed.thrown;
		if (serial(arrow.getPickupItemStackOrigin(), formed.serial)) {
			write(player, kind, arrow.getPickupItemStackOrigin());
		}
		if (arrow.level() instanceof ServerLevel level) {
			puff(level, arrow.position());
			if (level == player.level()) {
				final Vec3 from = arrow.position();
				final Vec3 to = player.getBoundingBox().getCenter();
				final int dots = (int) Math.min(48.0, from.distanceTo(to) * 2.0);
				for (int i = 1; i < dots; i++) {
					final Vec3 at = from.lerp(to, i / (double) dots);
					level.sendParticles(CUBES, at.x, at.y, at.z, 1, 0.08, 0.08, 0.08, 0.0);
				}
			}
		}
		if (!arrow.isRemoved()) {
			arrow.discard();
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), NanoSounds.INSIDE_IN, SoundSource.PLAYERS, 0.6F, 1.1F);
		over(player, kind, OUT.get(player.getUUID()));
	}

	private static void puff(final ServerLevel level, final Vec3 at) {
		level.sendParticles(CUBES, at.x, at.y, at.z, 16, 0.18, 0.18, 0.18, 0.02);
	}
}
