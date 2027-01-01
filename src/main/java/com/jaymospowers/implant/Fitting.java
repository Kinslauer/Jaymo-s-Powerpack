package com.jaymospowers.implant;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Prosthetics;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.rig.RigImplant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Dege's picks (2026-12-13, "surgeon: none", "chair: menu", "who: all"): the fitting menu. It shows the patient's six slots
 * ({@link ImplantSlot}), what's in each, what the one fitting can put in from what they carry, and the strain
 * ({@link Implants#strain}); a part can be fitted, taken out, swapped (out, then in) or refinished ({@link Finish}). The
 * client draws it ({@code client.implant.FittingScreen}); the server checks every press again ({@link Act}).
 * <p>
 * Who fits, and what it costs:
 * <ul>
 * <li>A Tinkerer with the Implant perk (Kingdoms' class tree; anyone without Kingdoms, and anyone in creative) fits for free,
 * on themselves or another player. Their refinish uses up the metal ({@link Finish#material}).</li>
 * <li>A smith (Kingdoms' armourer, toolsmith or weaponsmith) or the Mad Tinkerer near the patient fits for coin: Kingdoms'
 * silver in the coin of the place ({@link #FIT_SILVER}...), emeralds without Kingdoms.</li>
 * <li>The Reactor Implant (the chest slot) goes in and comes out only by the Mad Tinkerer, for his own fee to put it in
 * ({@link RigImplant#fee}), or by a skilled hand; smiths leave it alone (Dege, 2026-12-13: "The rig implant should work
 * through this system at the tinkerer").</li>
 * <li>Anyone else sees what's in, and may fit or take off a prosthetic (which anyone could already do by hand).</li>
 * </ul>
 * Where it opens (Dege: "the fitting can also be done from a bed or on downed or upright prone players"):
 * <ul>
 * <li>Sitting down in a fitting chair ({@link FittingChair}), with a fitter near, or yourself if you're skilled.</li>
 * <li>Lying down in a bed with a fitter near.</li>
 * <li>A part used on yourself, or on another player who's downed, asleep, crawling (prone), sneaking (holding still) or sat
 * still; the body menu's "Fit parts" on a downed player.</li>
 * <li>The Mad Tinkerer's talk ("Fit parts"), and Kingdoms' smiths' talk ({@link #openBy}).</li>
 * </ul>
 * In a chair, a bed, or on someone downed, the fitting is gentle; anywhere else it hurts a little ({@link #FIT_HURT}).
 */
public final class Fitting {
	// ===== the knobs ================================================================================================
	/** A paid fitter's fees (Kingdoms' silver, in the coin of the place): to fit a part, to take one out, to refinish one. */
	public static final int FIT_SILVER = 10, OUT_SILVER = 4, FINISH_SILVER = 3;
	/** The same without Kingdoms, in emeralds. */
	public static final int FIT_EMERALDS = 6, OUT_EMERALDS = 2, FINISH_EMERALDS = 2;
	/** What a fitting hurts when it isn't gentle (not in a chair or bed, not downed). */
	static final float FIT_HURT = 3.0F;
	/** How near a fitter must be to the patient (blocks), and how far apart they may drift before the menu closes. */
	public static final double FITTER_REACH = 6.0, KEEP_REACH = 8.0;
	// ================================================================================================================

	/** Who pays, and how: only looking, a skilled hand (free), a paid fitter, or creative (free, nothing used up). */
	public enum Mode {
		LOOK, SKILL, PAID, FREE
	}

	/** What a slot holds, as the menu draws it. */
	public static final int EMPTY = 0, IMPLANT = 1, LIMB = 2, STUMP = 3, PROSTHETIC = 4, REACTOR = 5, CLOSED = 6;
	/** What a press asks for ({@link Act}). */
	public static final int FIT = 0, OUT = 1, REFINISH = 2;

	/** A menu open on {@code viewer}'s screen: whose body, who fits (an entity id; the viewer when it's -1), how, and gently. */
	private record Session(UUID patient, int fitter, Mode mode, boolean gentle) {
	}

	private static final Map<UUID, Session> OPEN = new HashMap<>();
	/** Who sits in a fitting chair and has had the menu for it (it opens once a sitting). */
	private static final Map<UUID, BlockPos> IN_CHAIR = new HashMap<>();

	private Fitting() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Close.TYPE, Close.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, ctx) -> act(ctx.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(Close.TYPE, (payload, ctx) -> OPEN.remove(ctx.player().getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(Fitting::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			OPEN.remove(handler.player.getUUID());
			IN_CHAIR.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			OPEN.clear();
			IN_CHAIR.clear();
		});
		// lying down in a bed, with a fitter near: the menu, gently
		EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
			if (entity instanceof ServerPlayer player) {
				LivingEntity fitter = npcFitter(player);
				if (fitter != null) {
					open(player, player, fitter, Mode.PAID, true);
				}
			}
		});
		// the body menu on a downed player: a skilled hand fits them where they lie
		com.jaymospowers.core.BodyMenu.add("jaymospowers:fit_parts", 87,
			(fitter, body) -> body instanceof ServerPlayer patient && patient != fitter && Downed.isDowned(patient) && skilled(fitter),
			(fitter, body) -> {
				open(fitter, (ServerPlayer) body, fitter, modeOf(fitter), true);
				return false;
			});
	}

	// ---- who fits ---------------------------------------------------------------------------------------------------

	/** Whether {@code player} may fit implants by hand: a Tinkerer with the Implant perk (or anyone without Kingdoms), or creative. */
	public static boolean skilled(ServerPlayer player) {
		return RigImplant.mayImplant(player);
	}

	private static Mode modeOf(ServerPlayer fitter) {
		return fitter.isCreative() ? Mode.FREE : skilled(fitter) ? Mode.SKILL : Mode.LOOK;
	}

	/** A fitter near {@code patient} who works for coin: a Kingdoms smith, or the Mad Tinkerer. Null if none. */
	static @Nullable LivingEntity npcFitter(ServerPlayer patient) {
		Object smith = com.jaymospowers.compat.KingdomsCompat.call("tinker.ImplantFitting", "fitter", new Class<?>[] {ServerPlayer.class}, null, patient);
		if (smith instanceof LivingEntity living && living.isAlive()) {
			return living;
		}
		LivingEntity nearest = null;
		double best = FITTER_REACH * FITTER_REACH;
		for (LivingEntity near : patient.level().getEntitiesOfClass(LivingEntity.class, patient.getBoundingBox().inflate(FITTER_REACH),
			e -> e.isAlive() && e.entityTags().contains(com.jaymospowers.power.zfighter.ZFighterAndroid.TAG))) {
			double d = near.distanceToSqr(patient);
			if (d < best) {
				best = d;
				nearest = near;
			}
		}
		return nearest;
	}

	/** Whether {@code patient} holds still for a fitting by someone else: downed, asleep, crawling, sneaking or sat. */
	public static boolean stillFor(ServerPlayer patient) {
		return Downed.isDowned(patient) || patient.isSleeping() || patient.isShiftKeyDown() || com.jaymospowers.core.Crawl.crawling(patient)
			|| com.jaymospowers.core.Meditate.seated(patient);
	}

	/** Whether a fitting on {@code patient} where they are now is gentle: in a chair or a bed, or downed (it doesn't hurt). */
	static boolean gentle(ServerPlayer patient) {
		return Downed.isDowned(patient) || patient.isSleeping() || FittingChair.sitsIn(patient) != null;
	}

	/**
	 * (Kingdoms' smiths' talk, the Mad Tinkerer's, by reflection) {@code fitter} (not a player) offers to fit {@code patient}
	 * for coin: the menu opens on the patient's screen.
	 */
	public static void openBy(ServerPlayer patient, LivingEntity fitter) {
		open(patient, patient, fitter, patient.isCreative() ? Mode.FREE : Mode.PAID, gentle(patient));
	}

	/** {@code player} wants their own menu: a skilled hand fits themselves; else a paid fitter near; else they only look. */
	public static void openSelf(ServerPlayer player) {
		Mode mode = modeOf(player);
		LivingEntity npc = mode == Mode.LOOK ? npcFitter(player) : null;
		if (npc != null) {
			open(player, player, npc, Mode.PAID, gentle(player));
		} else {
			open(player, player, player, mode, gentle(player));
		}
	}

	/** {@code fitter} (a player) opens the menu on {@code patient}, another player who holds still. False if they don't. */
	public static boolean openOn(ServerPlayer fitter, ServerPlayer patient) {
		if (!stillFor(patient)) {
			fitter.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.hold_still", patient.getDisplayName()));
			return false;
		}
		open(fitter, patient, fitter, modeOf(fitter), gentle(patient));
		return true;
	}

	/** Opens (or refreshes) the menu on {@code viewer}'s screen. */
	static void open(ServerPlayer viewer, ServerPlayer patient, LivingEntity fitter, Mode mode, boolean gentle) {
		Session session = new Session(patient.getUUID(), fitter == viewer ? -1 : fitter.getId(), mode, gentle);
		OPEN.put(viewer.getUUID(), session);
		send(viewer, session);
	}

	// ---- the menu ---------------------------------------------------------------------------------------------------

	private static void send(ServerPlayer viewer, Session session) {
		ServerPlayer patient = viewer.level().getServer().getPlayerList().getPlayer(session.patient());
		if (patient == null) {
			return;
		}
		List<ItemStack> stacks = new ArrayList<>();
		List<Integer> states = new ArrayList<>();
		for (ImplantSlot slot : ImplantSlot.values()) {
			int[] state = {EMPTY};
			stacks.add(shown(patient, slot, state));
			states.add(state[0]);
		}
		List<Integer> refs = new ArrayList<>();
		List<ItemStack> offers = new ArrayList<>();
		Inventory inventory = viewer.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && (Implants.kindOf(stack) != null || Prosthetics.kindOf(stack) != null || RigImplant.is(stack))) {
				refs.add(i);
				offers.add(stack.copyWithCount(1));
			}
		}
		boolean paid = session.mode() == Mode.PAID;
		ServerPlayNetworking.send(viewer, new Open(patient.getId(), session.fitter(), session.mode().ordinal(), Implants.strain(patient),
			Implants.limit(patient), stacks, states, refs, offers, paid ? price(viewer, FIT_SILVER, FIT_EMERALDS) : Component.empty(),
			paid ? price(viewer, OUT_SILVER, OUT_EMERALDS) : Component.empty(), paid ? price(viewer, FINISH_SILVER, FINISH_EMERALDS) : Component.empty(),
			paid ? RigImplant.fee(viewer) : Component.empty()));
	}

	/** What {@code slot} shows on {@code patient}, and its state (into {@code state[0]}). */
	private static ItemStack shown(ServerPlayer patient, ImplantSlot slot, int[] state) {
		ItemStack part = Implants.in(patient, slot);
		if (!part.isEmpty()) {
			state[0] = IMPLANT;
			return Implants.asItem(part, Implants.today(patient));
		}
		if (slot == ImplantSlot.CHEST) {
			ItemStack core = RigImplant.of(patient);
			state[0] = core.isEmpty() ? EMPTY : REACTOR;
			return core.isEmpty() ? ItemStack.EMPTY : core.copy();
		}
		if (slot.limb == 0) {
			return ItemStack.EMPTY;
		}
		int missing = Dismember.missing(patient) & slot.limb;
		for (int part1 : Dismember.PARTS) {
			if ((slot.limb & part1) != 0) {
				ItemStack worn = Prosthetics.worn(patient, part1);
				if (!worn.isEmpty()) {
					state[0] = PROSTHETIC;
					return worn;
				}
			}
		}
		state[0] = missing != 0 ? STUMP : slot == ImplantSlot.LEGS ? LIMB : EMPTY;
		return ItemStack.EMPTY;
	}

	/** A press on the menu, checked again here. */
	private static void act(ServerPlayer viewer, Act act) {
		Session session = OPEN.get(viewer.getUUID());
		ImplantSlot slot = ImplantSlot.byIndex(act.slot());
		if (session == null || slot == null) {
			return;
		}
		ServerPlayer patient = viewer.level().getServer().getPlayerList().getPlayer(session.patient());
		LivingEntity fitter = session.fitter() < 0 ? viewer : viewer.level().getEntity(session.fitter()) instanceof LivingEntity l ? l : null;
		if (patient == null || fitter == null || !patient.isAlive() || !near(viewer, patient) || !near(patient, fitter)) {
			OPEN.remove(viewer.getUUID());
			return;
		}
		switch (act.action()) {
			case FIT -> fit(viewer, patient, fitter, session, slot, act.arg());
			case OUT -> out(viewer, patient, fitter, session, slot);
			case REFINISH -> refinish(viewer, patient, session, slot, Finish.byIndex(act.arg()));
			default -> {
			}
		}
		viewer.getInventory().setChanged();
		if (OPEN.get(viewer.getUUID()) == session) {
			send(viewer, session);
		}
	}

	private static void fit(ServerPlayer viewer, ServerPlayer patient, LivingEntity fitter, Session session, ImplantSlot slot, int ref) {
		Inventory inventory = viewer.getInventory();
		if (ref < 0 || ref >= inventory.getContainerSize()) {
			return;
		}
		ItemStack stack = inventory.getItem(ref);
		// a prosthetic: anyone may fit one (they could by hand), on the limb this slot is
		Prosthetics.Kind limb = Prosthetics.kindOf(stack);
		if (limb != null) {
			int part = freeLimb(patient, slot, Prosthetics.isArm(stack));
			if (part == 0 || !Prosthetics.fitTo(patient, part, limb, stack.getOrDefault(com.jaymospowers.rig.Rig.FRAME, ""))) {
				say(viewer, "message.jaymospowers.implant.no_stump");
				return;
			}
			stack.consume(1, viewer);
			return;
		}
		if (session.mode() == Mode.LOOK) {
			say(viewer, "message.jaymospowers.implant.unskilled");
			return;
		}
		// the Reactor Implant: the chest's own
		if (RigImplant.is(stack)) {
			String refused = slot != ImplantSlot.CHEST ? "message.jaymospowers.implant.wrong_slot" : RigImplant.refusal(patient);
			if (refused != null) {
				say(viewer, refused);
				return;
			}
			if (!reactorHands(viewer, session, fitter)) {
				return;
			}
			if (session.mode() == Mode.PAID && !viewer.isCreative() && !RigImplant.payFee(viewer)) {
				say(viewer, "message.jaymospowers.implant.poor", RigImplant.fee(viewer));
				return;
			}
			RigImplant.implant(fitter, patient, stack);
			return;
		}
		String refused = Implants.refusal(patient, slot, stack);
		if (refused != null) {
			say(viewer, refused);
			return;
		}
		if (!pay(viewer, session, FIT_SILVER, FIT_EMERALDS)) {
			return;
		}
		Implants.put(patient, slot, stack);
		stack.consume(1, viewer);
		Implants.clink(patient, slot, true);
		hurt(patient, session);
		patient.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.fitted", Implants.in(patient, slot).getHoverName(), slot.label())
			.withStyle(ChatFormatting.GOLD));
	}

	private static void out(ServerPlayer viewer, ServerPlayer patient, LivingEntity fitter, Session session, ImplantSlot slot) {
		ItemStack out;
		if (!Implants.in(patient, slot).isEmpty()) {
			if (session.mode() == Mode.LOOK) {
				say(viewer, "message.jaymospowers.implant.unskilled");
				return;
			}
			if (!pay(viewer, session, OUT_SILVER, OUT_EMERALDS)) {
				return;
			}
			out = Implants.take(patient, slot);
			Implants.clink(patient, slot, false);
			hurt(patient, session);
		} else if (slot == ImplantSlot.CHEST && RigImplant.in(patient)) {
			if (session.mode() == Mode.LOOK) {
				say(viewer, "message.jaymospowers.implant.unskilled");
				return;
			}
			if (!reactorHands(viewer, session, fitter)) {
				return;
			}
			if (!pay(viewer, session, OUT_SILVER, OUT_EMERALDS)) {
				return;
			}
			out = RigImplant.takeOut(patient);
			Implants.clink(patient, slot, false);
			hurt(patient, session);
		} else {
			// a prosthetic: anyone may take it off
			out = ItemStack.EMPTY;
			for (int part : Dismember.PARTS) {
				if ((slot.limb & part) != 0 && out.isEmpty()) {
					out = Prosthetics.takeOff(patient, part);
				}
			}
		}
		if (out.isEmpty()) {
			return;
		}
		if (!viewer.getInventory().add(out)) {
			viewer.drop(out, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	private static void refinish(ServerPlayer viewer, ServerPlayer patient, Session session, ImplantSlot slot, Finish finish) {
		if (!finish.pickable || Implants.in(patient, slot).isEmpty()) {
			return;
		}
		if (session.mode() == Mode.LOOK) {
			say(viewer, "message.jaymospowers.implant.unskilled");
			return;
		}
		if (session.mode() == Mode.SKILL) {
			// a Tinkerer works the metal themselves
			if (viewer.getInventory().countItem(finish.material()) < 1) {
				say(viewer, "message.jaymospowers.implant.no_metal", new ItemStack(finish.material()).getHoverName());
				return;
			}
			take(viewer, finish.material());
		} else if (!pay(viewer, session, FINISH_SILVER, FINISH_EMERALDS)) {
			return;
		}
		Implants.refinish(patient, slot, finish);
		viewer.level().playSound(null, patient.getX(), patient.getY(), patient.getZ(), net.minecraft.sounds.SoundEvents.GRINDSTONE_USE,
			net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 1.4F);
	}

	/** The free limb of this slot's sort ({@code arm}) a prosthetic would go on: missing and bare. 0 if none. */
	private static int freeLimb(ServerPlayer patient, ImplantSlot slot, boolean arm) {
		if (slot.limb == 0 || slot.arm() != arm) {
			return 0;
		}
		for (int part : Dismember.PARTS) {
			if ((slot.limb & part) != 0 && (Dismember.missing(patient) & part) != 0 && (Prosthetics.fitted(patient) & part) == 0) {
				return part;
			}
		}
		return 0;
	}

	/** Whether these hands may work a Reactor Implant: a skilled hand, creative, or the Mad Tinkerer; a smith may not (says so). */
	private static boolean reactorHands(ServerPlayer viewer, Session session, LivingEntity fitter) {
		if (session.mode() != Mode.PAID || fitter.entityTags().contains(com.jaymospowers.power.zfighter.ZFighterAndroid.TAG)) {
			return true;
		}
		say(viewer, "message.jaymospowers.implant.reactor_tinkerer");
		return false;
	}

	private static void hurt(ServerPlayer patient, Session session) {
		if (!session.gentle() && !patient.isCreative()) {
			patient.hurtServer(patient.level(), patient.damageSources().generic(), FIT_HURT);
		}
	}

	private static boolean near(Entity a, Entity b) {
		return a == b || a.level() == b.level() && a.distanceToSqr(b) <= KEEP_REACH * KEEP_REACH;
	}

	private static void say(ServerPlayer player, String key, Object... args) {
		player.sendOverlayMessage(Component.translatable(key, args).withStyle(ChatFormatting.GRAY));
	}

	// ---- coin -------------------------------------------------------------------------------------------------------

	/** A paid fitter's fee as {@code player} would pay it: Kingdoms' coin of the place, or emeralds without Kingdoms. */
	public static Component price(ServerPlayer player, int silver, int emeralds) {
		Object price = com.jaymospowers.compat.KingdomsCompat.call("tinker.ImplantFitting", "price", new Class<?>[] {ServerPlayer.class, int.class}, null,
			player, silver);
		return price instanceof Component text ? text : Component.translatable("screen.jaymospowers.fitting.emeralds", emeralds);
	}

	/** Takes the fee when the fitter is paid (true if there's none or it was paid; else says it's short). */
	private static boolean pay(ServerPlayer player, Session session, int silver, int emeralds) {
		if (session.mode() != Mode.PAID) {
			return true;
		}
		boolean ok = charge(player, silver, emeralds);
		if (!ok) {
			say(player, "message.jaymospowers.implant.poor", price(player, silver, emeralds));
		}
		return ok;
	}

	/**
	 * Takes a fee in Kingdoms' coin of the place, or in emeralds without Kingdoms (free in creative); false when short,
	 * with nothing taken. The Mad Tinkerer's other paid work (mending Octo Core arms) uses it too.
	 */
	public static boolean charge(ServerPlayer player, int silver, int emeralds) {
		if (player.isCreative()) {
			return true;
		}
		Object paid = com.jaymospowers.compat.KingdomsCompat.call("tinker.ImplantFitting", "fee", new Class<?>[] {ServerPlayer.class, int.class}, null,
			player, silver);
		boolean ok;
		if (paid instanceof Boolean b) {
			ok = b;
		} else if (player.getInventory().countItem(Items.EMERALD) >= emeralds) {
			for (int i = 0; i < emeralds; i++) {
				take(player, Items.EMERALD);
			}
			ok = true;
		} else {
			ok = false;
		}
		return ok;
	}

	private static void take(ServerPlayer player, net.minecraft.world.item.Item item) {
		Inventory inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i).is(item)) {
				inventory.getItem(i).shrink(1);
				return;
			}
		}
	}

	// ---- every tick -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 != 0) {
			return;
		}
		// sat down in a fitting chair: the menu, once a sitting
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!Loaded.under(player)) {
				continue;
			}
			BlockPos chair = FittingChair.sitsIn(player);
			if (chair == null) {
				IN_CHAIR.remove(player.getUUID());
				continue;
			}
			if (!chair.equals(IN_CHAIR.put(player.getUUID(), chair))) {
				openSelf(player);
			}
		}
		// a menu whose patient or fitter has gone away closes
		OPEN.entrySet().removeIf(e -> {
			ServerPlayer viewer = server.getPlayerList().getPlayer(e.getKey());
			ServerPlayer patient = server.getPlayerList().getPlayer(e.getValue().patient());
			if (viewer == null || patient == null || !patient.isAlive() || !near(viewer, patient)) {
				return true;
			}
			Entity fitter = e.getValue().fitter() < 0 ? viewer : viewer.level().getEntity(e.getValue().fitter());
			return fitter == null || !fitter.isAlive() || !near(patient, fitter);
		});
	}

	// ---- payloads ---------------------------------------------------------------------------------------------------

	/**
	 * Server to client: the menu. The patient and fitter (entity ids; the fitter -1 for the viewer), how it's paid
	 * ({@link Mode}), the strain and its limit, each slot's item and state, what the viewer could fit (inventory index and
	 * item), and the paid fitter's fees (empty when free): to fit a part, take one out, refinish one, and put a Reactor
	 * Implant in.
	 */
	public record Open(int patient, int fitter, int mode, int strain, int limit, List<ItemStack> slots, List<Integer> states, List<Integer> refs,
		List<ItemStack> offers, Component fitPrice, Component outPrice, Component finishPrice, Component reactorPrice) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosPowers.id("implant_fitting"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.of((buf, o) -> {
			buf.writeVarInt(o.patient);
			buf.writeVarInt(o.fitter);
			buf.writeVarInt(o.mode);
			buf.writeVarInt(o.strain);
			buf.writeVarInt(o.limit);
			buf.writeVarInt(o.slots.size());
			for (int i = 0; i < o.slots.size(); i++) {
				ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, o.slots.get(i));
				buf.writeVarInt(o.states.get(i));
			}
			buf.writeVarInt(o.offers.size());
			for (int i = 0; i < o.offers.size(); i++) {
				buf.writeVarInt(o.refs.get(i));
				ItemStack.STREAM_CODEC.encode(buf, o.offers.get(i));
			}
			ComponentSerialization.STREAM_CODEC.encode(buf, o.fitPrice);
			ComponentSerialization.STREAM_CODEC.encode(buf, o.outPrice);
			ComponentSerialization.STREAM_CODEC.encode(buf, o.finishPrice);
			ComponentSerialization.STREAM_CODEC.encode(buf, o.reactorPrice);
		}, buf -> {
			int patient = buf.readVarInt();
			int fitter = buf.readVarInt();
			int mode = buf.readVarInt();
			int strain = buf.readVarInt();
			int limit = buf.readVarInt();
			int n = buf.readVarInt();
			List<ItemStack> slots = new ArrayList<>();
			List<Integer> states = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				slots.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
				states.add(buf.readVarInt());
			}
			int m = buf.readVarInt();
			List<Integer> refs = new ArrayList<>();
			List<ItemStack> offers = new ArrayList<>();
			for (int i = 0; i < m; i++) {
				refs.add(buf.readVarInt());
				offers.add(ItemStack.STREAM_CODEC.decode(buf));
			}
			return new Open(patient, fitter, mode, strain, limit, slots, states, refs, offers, ComponentSerialization.STREAM_CODEC.decode(buf),
				ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf));
		});

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Client to server: a press ({@link #FIT} with an inventory index, {@link #OUT}, {@link #REFINISH} with a finish) on a slot. */
	public record Act(int action, int slot, int arg) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosPowers.id("implant_fitting_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Act::action,
			ByteBufCodecs.VAR_INT, Act::slot, ByteBufCodecs.VAR_INT, Act::arg, Act::new);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Client to server: the menu was closed. */
	public record Close() implements CustomPacketPayload {
		public static final Type<Close> TYPE = new Type<>(JaymosPowers.id("implant_fitting_close"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Close> CODEC = StreamCodec.unit(new Close());

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

}
