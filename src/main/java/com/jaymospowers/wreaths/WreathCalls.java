package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.core.AncestralDream;
import com.jaymospowers.core.DreamCall;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * How a wreath finds somebody, goes from one to another, and leaves.
 * <ul>
 * <li><b>The call.</b> Somebody with enough of its deeds in them ({@link WreathDeeds}) dreams of it, asleep. The next day, awake under the open
 * sky and out of a fight, it comes down to them ({@link CallingWreath}): taken out of the air, it's theirs; walked away from, it goes, and starts
 * counting afresh. One nobody has may still be in a star, but not while it's on its way to somebody.</li>
 * <li><b>Handed over</b> in person: sneak and use it on them. The one wreath moves, never a copy, and the giver's bond with it ends.</li>
 * <li><b>Left lying.</b> Whoever last carried it and stays away {@link #DAYS_AWAY} days (of the server running) loses it: it's back among the
 * stars, and the one they had is gone when next anybody carries it.</li>
 * </ul>
 * One that somebody of the Farwatch, or a villain, still has calls nobody ({@link #free}). Ashen Eclipse calls only those who have died in the
 * deep dark ({@link WreathDeeds#DARK}), and in a hardcore world it may come sooner, to raise somebody from their last death ({@link #raises}).
 */
public final class WreathCalls {
	// ---- tuning ----
	/** The wreaths that call: all of them, and of two that have counted as much, the first here. */
	static final List<SigilWreath> CALLERS = List.of(SigilWreath.DAWN, SigilWreath.RESOLVE, SigilWreath.HOPE, SigilWreath.MERCY, SigilWreath.DEVOTION,
		SigilWreath.WRATH, SigilWreath.DREAD, SigilWreath.AVARICE, SigilWreath.ECLIPSE);
	/** How likely Ashen Eclipse is to raise somebody in a hardcore world, and how far round the dark falls as it does (blocks), for how long (ticks). */
	private static final float RAISES = 0.5F;
	private static final double RAISE_DARK = 6.0;
	private static final int RAISE_TICKS = 60;
	/** The dream: how long the view lifts, and how long it lasts (ticks). */
	static final int PAN = 70, DREAM = 200;
	/** How often a dreamer is looked at by day, and how long one it couldn't reach is left alone (ticks). */
	static final int LOOK_EVERY = 20, AGAIN = 1200;
	/** How often the carriers are looked at (ticks: a minute), and the minutes in a day. */
	static final int MINUTE = 1200, DAY = 1440;
	private static final int DEFAULT_DAYS = 14;

	/** The days of the server running somebody may stay away before the wreath they carry leaves them (0: never). */
	public static GameRule<Integer> DAYS_AWAY;

	/** On a player: the wreath they've dreamt of, that comes to them by day, kept through death. */
	public static final AttachmentType<String> DREAMT = AttachmentRegistry.create(JaymosPowers.id("wreath_dreamt"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath());

	/** Who last carried a wreath, and the minutes they've been away since. */
	record Holder(UUID who, int away) {
		static final Codec<Holder> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("who").forGetter(Holder::who),
			Codec.INT.fieldOf("away").forGetter(Holder::away)).apply(i, Holder::new));
	}

	/** On the overworld: who has each wreath that's out. */
	static final AttachmentType<Map<String, Holder>> HOLDERS = AttachmentRegistry.create(JaymosPowers.id("wreath_holders"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Holder.CODEC)));
	/** On the overworld: the wreaths that left somebody, by id. Each is gone when next it's carried. */
	static final AttachmentType<List<UUID>> LEFT = AttachmentRegistry.create(JaymosPowers.id("wreaths_left"),
		builder -> builder.persistent(UUIDUtil.CODEC.listOf()));

	private static final Identifier HAND_OVER = JaymosPowers.id("hand_wreath_over");

	/** A dream being dreamt: the part it's at ends at {@code until}. */
	private static final class Dreaming {
		final SigilWreath wreath;
		long until;
		boolean inside;

		Dreaming(SigilWreath wreath, long until) {
			this.wreath = wreath;
			this.until = until;
		}
	}

	private static final Map<UUID, Dreaming> DREAMING = new HashMap<>();
	private static final Map<UUID, CallingWreath> COMING = new HashMap<>();
	/** When a wreath next sets out for somebody it couldn't reach. */
	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private WreathCalls() {
	}

	static void init() {
		CallingWreath.register();
		WreathDeeds.init();
		DAYS_AWAY = GameRuleBuilder.forInteger(DEFAULT_DAYS).minValue(0).category(GameRuleCategory.PLAYER).buildAndRegister(JaymosPowers.id("wreath_days_away"));
		// (before the click could be taken for lifting them, or asking to be)
		UseEntityCallback.EVENT.addPhaseOrdering(HAND_OVER, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(HAND_OVER, (player, level, hand, target, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || player.isSpectator() || !(target instanceof Player other)
				|| !(player.getMainHandItem().getItem() instanceof SigilWreathItem) || Downed.isDowned(other) || Downed.isDowned(player)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer giver && other instanceof ServerPlayer taker) {
				handOver(giver, taker);
			}
			return InteractionResult.SUCCESS;
		});
	}

	static void clear() {
		DREAMING.clear();
		COMING.clear();
		NEXT.clear();
		WreathDeeds.clear();
	}

	static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			WreathDeeds.tick(player, tick);
			night(player);
			if (tick % LOOK_EVERY == 0) {
				day(player);
			}
		}
		DREAMING.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
		COMING.values().removeIf(CallingWreath::isRemoved);
		if (tick % MINUTE == 0) {
			minute(server);
		}
	}

	// ---- the dream ----------------------------------------------------------------------------------------------------

	/** The wreath that would come to {@code player} in a dream tonight, or null. */
	public static @Nullable SigilWreath calls(ServerPlayer player) {
		if (player.isCreative() || player.isSpectator() || player.hasAttached(DREAMT)) {
			return null;
		}
		MinecraftServer server = player.level().getServer();
		SigilWreath best = null;
		for (SigilWreath wreath : CALLERS) {
			if (WreathDeeds.count(player, wreath) >= WreathDeeds.ENOUGH && (best == null || WreathDeeds.count(player, wreath) > WreathDeeds.count(player, best))
				&& free(server, wreath) && !onItsWay(server, wreath) && !SigilWreaths.refused(player, wreath)
				&& (wreath != SigilWreath.ECLIPSE || player.hasAttached(WreathDeeds.DARK)) && (wreath == SigilWreath.DAWN || !carriesAny(player))) {
				best = wreath;
			}
		}
		return best;
	}

	/** Whether nobody at all has {@code wreath}: no player, nobody of the Farwatch, no villain, and not the Gatekeeper. */
	static boolean free(MinecraftServer server, SigilWreath wreath) {
		return SigilWreaths.available(server, wreath) && !WreathKeepers.has(server, wreath) && (wreath != SigilWreath.ECLIPSE || !SigilWreaths.gatekeepers(server));
	}

	private static void night(ServerPlayer player) {
		Dreaming dream = DREAMING.get(player.getUUID());
		long now = player.level().getGameTime();
		if (dream == null) {
			if (player.isSleepingLongEnough() && !DreamCall.called(player) && !AncestralDream.dreaming(player) && !AncestralDream.readied(player)) {
				SigilWreath wreath = calls(player);
				if (wreath != null) {
					// (dreamt from the first moment: a short night still counts)
					player.setAttached(DREAMT, wreath.id);
					DreamCall.skipTonight(player);
					DREAMING.put(player.getUUID(), new Dreaming(wreath, now + PAN));
					show(player, wreath, DreamCall.PAN, PAN);
				}
			}
			return;
		}
		if (!player.isSleeping() || dream.inside && now >= dream.until) {
			DREAMING.remove(player.getUUID());
			ServerPlayNetworking.send(player, new DreamCall.Dream(DreamCall.NONE, DreamCall.INSIDE, 0));
		} else if (now >= dream.until) {
			dream.inside = true;
			dream.until = now + DREAM;
			show(player, dream.wreath, DreamCall.INSIDE, DREAM);
			WreathWork.sound(player.level(), player.position(), SoundEvents.AMETHYST_BLOCK_RESONATE, 0.8F, 0.8F);
		}
	}

	private static void show(ServerPlayer player, SigilWreath wreath, int part, int ticks) {
		ServerPlayNetworking.send(player, new DreamCall.Dream(DreamCall.WREATH + wreath.ordinal(), part, ticks));
	}

	// ---- it comes -----------------------------------------------------------------------------------------------------

	/** The wreath {@code player} has dreamt of, or null. */
	static @Nullable SigilWreath dreamt(ServerPlayer player) {
		String id = player.getAttached(DREAMT);
		for (SigilWreath wreath : CALLERS) {
			if (wreath.id.equals(id)) {
				return wreath;
			}
		}
		return null;
	}

	/** Whether {@code wreath} is on its way to somebody here, so that no star holds it and it calls nobody else. */
	static boolean onItsWay(MinecraftServer server, SigilWreath wreath) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (wreath.id.equals(player.getAttached(DREAMT))) {
				return true;
			}
		}
		return false;
	}

	/** Out of a fight. */
	static boolean calm(ServerPlayer player) {
		return !UltimateFilm.inCombat(player, SigilWreaths.CALM);
	}

	/** By day it sets out for {@code player}, once they stand where it can reach them. */
	static @Nullable CallingWreath day(ServerPlayer player) {
		if (!player.hasAttached(DREAMT) || COMING.get(player.getUUID()) instanceof CallingWreath it && !it.isRemoved()) {
			return null;
		}
		ServerLevel level = player.level();
		SigilWreath wreath = dreamt(player);
		if (wreath == null || !SigilWreaths.available(level.getServer(), wreath) || SigilWreaths.refused(player, wreath)) {
			// (somebody else has it by now)
			player.removeAttached(DREAMT);
			return null;
		}
		if (!player.isAlive() || player.isSleeping() || player.isSpectator() || Downed.isDowned(player) || !calm(player) || player.isPassenger()
			|| !level.isBrightOutside() || !level.canSeeSky(player.blockPosition().above()) || level.getGameTime() < NEXT.getOrDefault(player.getUUID(), 0L)) {
			return null;
		}
		NEXT.put(player.getUUID(), level.getGameTime() + AGAIN);
		CallingWreath it = CallingWreath.send(player, wreath);
		COMING.put(player.getUUID(), it);
		return it;
	}

	/** {@code player} closes a hand on {@code wreath}, come for them at {@code at}: only now is it out in the world. False if it's out already. */
	static boolean take(ServerPlayer player, SigilWreath wreath, Vec3 at) {
		ServerLevel level = player.level();
		ItemStack stack = SigilWreaths.bring(level.getServer(), wreath);
		if (stack.isEmpty()) {
			return false;
		}
		player.removeAttached(DREAMT);
		WreathDeeds.forget(player, wreath);
		give(player, stack);
		MagicFx.ring(level, at.add(0.0, 0.35, 0.0), 2.0F, wreath.color);
		MagicFx.orb(level, at.add(0.0, 0.35, 0.0), 0.4F, wreath.color, 14);
		WreathWork.sound(level, at, SoundEvents.BEACON_POWER_SELECT, 0.8F, 1.3F);
		return true;
	}

	/** {@code player} wouldn't have {@code wreath}: it starts counting afresh. */
	static void refused(ServerPlayer player, SigilWreath wreath) {
		player.removeAttached(DREAMT);
		WreathDeeds.forget(player, wreath);
	}

	/** Into {@code player}'s empty hand, or their pack, or at their feet. */
	private static void give(ServerPlayer player, ItemStack stack) {
		if (player.getMainHandItem().isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, stack);
		} else if (!player.getInventory().add(stack)) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	// ---- raised -------------------------------------------------------------------------------------------------------

	/** Whether a death of {@code player}'s is one Ashen Eclipse answers: in a hardcore world, on the toss of a coin. (Set by tests.) */
	static Predicate<ServerPlayer> answers = player -> player.level().getLevelData().isHardcore() && player.getRandom().nextFloat() < RAISES;

	/**
	 * {@code player} is dying for good ({@code core.wounds.Mortality}, who stands them up again): whether Ashen Eclipse raises them. It does only
	 * if nobody has it, nor is it on its way to somebody else, and they carry no wreath and could wear it. It's on them, and theirs, as they get up.
	 */
	public static boolean raises(ServerPlayer player) {
		ServerLevel level = player.level();
		SigilWreath wreath = SigilWreath.ECLIPSE;
		if (!answers.test(player) || !free(level.getServer(), wreath) || SigilWreaths.refused(player, wreath) || carriesAny(player)
			|| !wreath.id.equals(player.getAttached(DREAMT)) && onItsWay(level.getServer(), wreath)) {
			return false;
		}
		ItemStack stack = SigilWreaths.bring(level.getServer(), wreath);
		if (stack.isEmpty()) {
			return false;
		}
		if (dreamt(player) != SigilWreath.DAWN) {
			// (whatever else was coming to them doesn't, now they've one: only the white comes to somebody who has another)
			player.removeAttached(DREAMT);
			if (COMING.remove(player.getUUID()) instanceof CallingWreath it) {
				it.leave();
			}
		}
		WreathDeeds.forget(player, wreath);
		// (alive before a screen closes on them, or it drops what's in it; and an open bauble screen would write the slot back as it was)
		player.setHealth(Math.max(1.0F, player.getHealth()));
		player.closeContainer();
		List<ItemStack> worn = new ArrayList<>(Baubles.worn(player));
		int slot = 0;
		while (slot < Baubles.SIZE && !Baubles.fits(slot, stack)) {
			slot++;
		}
		ItemStack was = slot < Baubles.SIZE ? worn.get(slot) : ItemStack.EMPTY;
		if (slot == Baubles.SIZE || Bonds.clinging(player, was)) {
			// (what's there won't come off for anything)
			give(player, stack);
		} else {
			worn.set(slot, stack);
			Baubles.setWorn(player, worn);
			if (Bonds.bonds(player).size() >= Bonds.MOST) {
				// (its place goes to the wreath; with three others they choose for themselves which to let go)
				Bonds.release(player, was);
			}
			Bonds.bond(player, stack);
			if (!was.isEmpty()) {
				player.getInventory().placeItemBackInInventory(was, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		carried(player);
		SigilWreaths.darkens(level, player.position(), RAISE_DARK, RAISE_TICKS);
		MagicFx.ring(level, WreathWork.chest(player), 2.0F, wreath.color);
		return true;
	}

	// ---- handed over --------------------------------------------------------------------------------------------------

	/** The wreath in {@code giver}'s hand becomes {@code taker}'s; false (and why, to the giver) if it can't. */
	static boolean handOver(ServerPlayer giver, ServerPlayer taker) {
		ItemStack stack = giver.getMainHandItem();
		if (!(stack.getItem() instanceof SigilWreathItem item) || giver == taker) {
			return false;
		}
		Component name = stack.getHoverName();
		if (SigilWreaths.refused(taker, item.wreath) || Bonds.clinging(giver, stack)) {
			giver.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.wont_go", name, taker.getDisplayName()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (!taker.getMainHandItem().isEmpty() && taker.getInventory().getFreeSlot() < 0) {
			giver.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.hands_full", taker.getDisplayName()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		Bonds.release(giver, stack);
		giver.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		give(taker, stack);
		carried(taker);
		taker.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.handed", giver.getDisplayName(), name).withColor(item.wreath.color));
		MagicFx.ring(taker.level(), WreathWork.chest(taker), null, 1.2F, item.wreath.color, 12);
		WreathWork.sound(taker.level(), taker.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.0F);
		return true;
	}

	// ---- left lying ---------------------------------------------------------------------------------------------------

	/** Every wreath {@code player} carries or wears, or has in hand on an open screen (the live stacks). */
	private static List<ItemStack> wreathsOf(ServerPlayer player) {
		List<ItemStack> all = new ArrayList<>();
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			all.add(player.getInventory().getItem(i));
		}
		all.addAll(Baubles.worn(player));
		all.add(player.containerMenu.getCarried());
		all.addAll(player.inventoryMenu.getCraftSlots().getItems());
		all.removeIf(stack -> !(stack.getItem() instanceof SigilWreathItem));
		return all;
	}

	/** Whether {@code player} has a wreath on them that isn't a copy. */
	static boolean carriesAny(ServerPlayer player) {
		return wreathsOf(player).stream().anyMatch(stack -> !Bonds.has(stack, SigilWreaths.SPARE));
	}

	/** Whether {@code stack} is a wreath that has left whoever had it. */
	static boolean left(MinecraftServer server, ItemStack stack) {
		UUID id = SigilWreaths.idOf(stack);
		return id != null && server.overworld().getAttachedOrElse(LEFT, List.of()).contains(id);
	}

	/** Every minute: who has each wreath, how long they've been away, and which leave. */
	static void minute(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			carried(player);
		}
		int days = server.overworld().getGameRules().get(DAYS_AWAY);
		for (Map.Entry<String, Holder> e : server.overworld().getAttachedOrElse(HOLDERS, Map.of()).entrySet()) {
			boolean here = server.getPlayerList().getPlayer(e.getValue().who) != null;
			away(server, e.getKey(), e.getValue(), here ? 0 : e.getValue().away + 1, days);
		}
	}

	/** {@code holder} of the wreath {@code id} has been away {@code minutes} now. */
	static void away(MinecraftServer server, String id, Holder holder, int minutes, int days) {
		SigilWreath wreath = byId(id);
		UUID one = wreath == null ? null : SigilWreaths.one(server, wreath);
		if (one == null) {
			// (destroyed, or back in the stars)
			hold(server, id, null);
			return;
		}
		if (days > 0 && minutes >= days * DAY) {
			List<UUID> gone = new ArrayList<>(server.overworld().getAttachedOrElse(LEFT, List.of()));
			gone.add(one);
			server.overworld().setAttached(LEFT, List.copyOf(gone));
			SigilWreaths.remember(server, wreath, null);
			hold(server, id, null);
		} else if (minutes != holder.away) {
			hold(server, id, new Holder(holder.who, minutes));
		}
	}

	private static @Nullable SigilWreath byId(String id) {
		for (SigilWreath wreath : SigilWreath.values()) {
			if (wreath.id.equals(id)) {
				return wreath;
			}
		}
		return null;
	}

	private static void hold(MinecraftServer server, String id, @Nullable Holder holder) {
		Map<String, Holder> all = new HashMap<>(server.overworld().getAttachedOrElse(HOLDERS, Map.of()));
		if (holder == null) {
			all.remove(id);
		} else {
			all.put(id, holder);
		}
		server.overworld().setAttached(HOLDERS, Map.copyOf(all));
	}

	/** Writes down that {@code player} has the wreaths they carry; those that had left somebody go. */
	static void carried(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		for (ItemStack stack : wreathsOf(player)) {
			SigilWreath wreath = ((SigilWreathItem) stack.getItem()).wreath;
			UUID id = SigilWreaths.idOf(stack);
			if (left(server, stack)) {
				vanish(player, stack, wreath);
			} else if (id != null && id.equals(SigilWreaths.one(server, wreath))) {
				Holder now = new Holder(player.getUUID(), 0);
				if (!now.equals(server.overworld().getAttachedOrElse(HOLDERS, Map.of()).get(wreath.id))) {
					hold(server, wreath.id, now);
				}
			}
		}
	}

	/** One that left {@code player} while they were away goes out of their hands. */
	static void vanish(ServerPlayer player, ItemStack stack, SigilWreath wreath) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.sigil_wreath.went", stack.getHoverName()).withColor(wreath.color));
		Bonds.release(player, stack);
		boolean worn = false;
		List<ItemStack> all = new ArrayList<>(Baubles.worn(player));
		for (int i = 0; i < all.size(); i++) {
			if (all.get(i) == stack) {
				all.set(i, ItemStack.EMPTY);
				worn = true;
			}
		}
		if (worn) {
			Baubles.setWorn(player, all);
		} else {
			stack.setCount(0);
		}
		WreathWork.motes(player.level(), player, wreath.color, 8);
		WreathWork.sound(player.level(), player.position(), SoundEvents.BEACON_DEACTIVATE, 0.5F, 1.6F);
	}
}
