package com.jaymospowers.implant;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Prosthetics;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Dege's picks (2026-12-13, "Can we use ideas from the Cyberpunk 2077 mod for tinkerer and steampunk cities?"): brass
 * implants, the steam towns' chrome. Ideas only, our own code and art (that mod is all rights reserved).
 * <ul>
 * <li>Six slots ({@link ImplantSlot}): eyes, each arm, legs, chest, spine. An arm slot takes an implant on top of the arm,
 * or a prosthetic in place of a lost one; the chest is the Reactor Implant's.</li>
 * <li>Five implants ({@link ImplantKind}), each its own item ({@link ImplantItem}) with a finish ({@link Finish}) and, once
 * in, a serial ({@link #SERIAL}).</li>
 * <li>Fitted at the fitting chair, in a bed, or on someone downed, prone or holding still ({@link Fitting}).</li>
 * <li>Lost as the Reactor is ("lose: same"): kept through death, but cut out of a downed body, or out of a dead one (the
 * body menu), it's gone from its owner everywhere ({@link #GONE}). An arm that's cut off takes its implant with it.</li>
 * <li>Each part adds strain ({@link #strain}); past the limit ({@link #limit}) the body takes it badly (gear fever).</li>
 * <li>Townsfolk, guards and raiders can wear them too (Kingdoms, through {@link #fitNpc}); theirs are cut from their
 * bodies the same way.</li>
 * </ul>
 */
public final class Implants {
	// ===== the knobs ================================================================================================
	/** The strain a body takes before gear fever, and what the Reactor Implant and each Rig limb add. */
	public static final int BASE_LIMIT = 6, REACTOR_STRAIN = 2, RIG_LIMB_STRAIN = 1;
	/** Cutting a part out of a downed or dead body takes this long (ticks), and hurts the living this much. */
	public static final int CUT_TICKS = 60;
	static final float CUT_HURT = 4.0F;
	/** How often (ticks) a player's parts are looked over: a lost arm's implant falls, copper ages, one cut from their body goes. */
	static final int CHECK_EVERY = 20;
	// ================================================================================================================

	/** On anyone: the parts in them, by slot key, each the item it went in as (with its finish and serial). Kept through death. */
	public static final AttachmentType<Map<String, ItemStack>> PARTS = AttachmentRegistry.create(JaymosPowers.id("implants"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, ItemStack.CODEC)).copyOnDeath());
	/** On anyone: what every client draws, 8 bits a slot (kind + 1 in the low 4, finish in the high 4), in slot order. */
	public static final AttachmentType<Long> SHOWN = AttachmentRegistry.create(JaymosPowers.id("implants_shown"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** On a body (Jaymo's Kitchen's corpse): the parts still in it, until someone cuts them out. */
	public static final AttachmentType<Map<String, ItemStack>> IN_BODY = AttachmentRegistry.create(JaymosPowers.id("implants_body"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, ItemStack.CODEC)));
	/** On the overworld: the serials of parts taken out of a body or the living, so no copy stays in anyone. */
	public static final AttachmentType<List<UUID>> GONE = AttachmentRegistry.create(JaymosPowers.id("implants_gone"),
		builder -> builder.persistent(UUIDUtil.CODEC.listOf()));

	/** On a part: which one it is (set when it goes in). */
	public static DataComponentType<UUID> SERIAL;
	/** On a part: its finish ({@link Finish} ordinal), and the game day copper was set (it greens from then). */
	public static DataComponentType<Integer> FINISH;
	public static DataComponentType<Long> SINCE;
	/** The items, by kind. */
	public static final Map<ImplantKind, Item> ITEMS = new EnumMap<>(ImplantKind.class);

	/** Who is cutting a part out of what, and how far they've got (ticks). */
	private record Cutting(UUID body, int ticks) {
	}

	private static final Map<UUID, Cutting> CUTTING = new HashMap<>();

	private Implants() {
	}

	public static void init() {
		SERIAL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("implant_serial"),
			DataComponentType.<UUID>builder().persistent(UUIDUtil.CODEC).build());
		FINISH = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("implant_finish"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		SINCE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("implant_since"),
			DataComponentType.<Long>builder().persistent(Codec.LONG).networkSynchronized(ByteBufCodecs.VAR_LONG).build());
		for (ImplantKind kind : ImplantKind.values()) {
			ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(kind.id));
			ITEMS.put(kind, Registry.register(BuiltInRegistries.ITEM, key,
				new ImplantItem(new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.UNCOMMON), kind)));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			for (ImplantKind kind : ImplantKind.values()) {
				output.accept(make(kind, Finish.BRASS));
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Implants::tick);
		// a townsperson's or raider's parts are shown again when they load (players' are, every tick)
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.hasAttached(PARTS) && !(entity instanceof Player)) {
				refresh(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CUTTING.clear());
		// cut out of a downed body (the living: player or not) with a blade in hand
		com.jaymospowers.core.BodyMenu.add("jaymospowers:cut_part", 86,
			(cutter, body) -> body != cutter && com.jaymospowers.core.wounds.Downed.isDowned(body) && !parts(body).isEmpty(),
			(cutter, body) -> cutStep(cutter, body));
		// and out of a dead one (Jaymo's Kitchen's), where its owner left it
		com.jaymospowers.core.BodyMenu.addThing("jaymospowers:cut_part_body", 86, (cutter, body) -> body.hasAttached(IN_BODY), Implants::cutStep);
		hookCorpses();
		ImplantMoves.init();
		Escapement.init();
		Fitting.init();
		FittingChair.init();
		SpringBlades.init();
		ArmTools.init();
	}

	// ---- items ------------------------------------------------------------------------------------------------------

	/** A new part of this kind, in this finish (copper set today when it's copper: the day is stamped when it goes in). */
	public static ItemStack make(ImplantKind kind, Finish finish) {
		ItemStack stack = new ItemStack(ITEMS.get(kind));
		finish(stack, finish, -1L);
		return stack;
	}

	/** Sets {@code stack}'s finish, set on {@code day} (copper greens from then), and the tint its icon is drawn in. */
	public static void finish(ItemStack stack, Finish finish, long day) {
		stack.set(FINISH, finish.ordinal());
		if (finish == Finish.COPPER && day >= 0) {
			stack.set(SINCE, day);
		} else {
			stack.remove(SINCE);
		}
		tint(stack, finish);
	}

	private static void tint(ItemStack stack, Finish shown) {
		stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of(), List.of(), List.of(), List.of(shown.colour)));
	}

	/** The kind of part {@code stack} is, or null. */
	public static @Nullable ImplantKind kindOf(ItemStack stack) {
		return stack.getItem() instanceof ImplantItem item ? item.kind : null;
	}

	/** The finish {@code stack} shows now (copper greened by the days since it was set). */
	public static Finish finishOf(ItemStack stack, long today) {
		Finish set = Finish.byIndex(stack.getOrDefault(FINISH, 0));
		return set.aged(stack.getOrDefault(SINCE, -1L), today);
	}

	// ---- what's in --------------------------------------------------------------------------------------------------

	/** The parts in {@code entity} by slot (server; empty on the client, which has {@link #shownKind}). */
	public static Map<ImplantSlot, ItemStack> parts(Entity entity) {
		Map<String, ItemStack> saved = entity.getAttached(PARTS);
		Map<ImplantSlot, ItemStack> out = new EnumMap<>(ImplantSlot.class);
		if (saved != null) {
			saved.forEach((key, stack) -> {
				ImplantSlot slot = ImplantSlot.byKey(key);
				if (slot != null && !stack.isEmpty()) {
					out.put(slot, stack);
				}
			});
		}
		return out;
	}

	/** The part in {@code slot}, or empty (server). */
	public static ItemStack in(Entity entity, ImplantSlot slot) {
		Map<String, ItemStack> saved = entity.getAttached(PARTS);
		ItemStack stack = saved == null ? null : saved.get(slot.key());
		return stack == null ? ItemStack.EMPTY : stack;
	}

	/** The slot {@code kind} is fitted in, or null. Both sides (the client reads what's drawn). */
	public static @Nullable ImplantSlot slotOf(Entity entity, ImplantKind kind) {
		for (ImplantSlot slot : ImplantSlot.values()) {
			if (shownKind(entity, slot) == kind) {
				return slot;
			}
		}
		return null;
	}

	/** Whether {@code entity} has a {@code kind} fitted (both sides). */
	public static boolean has(Entity entity, ImplantKind kind) {
		return slotOf(entity, kind) != null;
	}

	/** The kind drawn in {@code slot}, or null (both sides: {@link #SHOWN}). */
	public static @Nullable ImplantKind shownKind(Entity entity, ImplantSlot slot) {
		long shown = shown(entity);
		return ImplantKind.byIndex((int)(shown >> 8 * slot.ordinal() & 0xF) - 1);
	}

	/** The finish drawn in {@code slot} (both sides). */
	public static Finish shownFinish(Entity entity, ImplantSlot slot) {
		return Finish.byIndex((int)(shown(entity) >> 8 * slot.ordinal() + 4 & 0xF));
	}

	/** Everything drawn, packed ({@link #SHOWN}); 0 for nothing. Read by Kingdoms' townsfolk layer too. */
	public static long shown(Entity entity) {
		Long shown = entity.getAttached(SHOWN);
		return shown == null ? 0L : shown;
	}

	/** Packs what {@code parts} looks like today. */
	static long pack(Map<ImplantSlot, ItemStack> parts, long today) {
		long packed = 0L;
		for (Map.Entry<ImplantSlot, ItemStack> e : parts.entrySet()) {
			ImplantKind kind = kindOf(e.getValue());
			if (kind != null) {
				long bits = kind.ordinal() + 1 | finishOf(e.getValue(), today).ordinal() << 4;
				packed |= bits << 8 * e.getKey().ordinal();
			}
		}
		return packed;
	}

	/** Sends again what {@code entity}'s parts look like (only when it changed). */
	static void refresh(Entity entity) {
		long packed = pack(parts(entity), today(entity));
		if (packed == 0L) {
			if (entity.hasAttached(SHOWN)) {
				entity.removeAttached(SHOWN);
			}
		} else if (shown(entity) != packed) {
			entity.setAttached(SHOWN, packed);
		}
	}

	static long today(Entity entity) {
		return entity.level().getOverworldClockTime() / 24000L;
	}

	// ---- strain -----------------------------------------------------------------------------------------------------

	/** How much strain {@code entity}'s parts put on them: each implant's, the Reactor Implant's, and each Rig limb's. */
	public static int strain(LivingEntity entity) {
		int strain = 0;
		for (ItemStack stack : parts(entity).values()) {
			ImplantKind kind = kindOf(stack);
			strain += kind == null ? 0 : kind.strain;
		}
		if (entity instanceof Player player && com.jaymospowers.rig.RigImplant.in(player)) {
			strain += REACTOR_STRAIN;
		}
		strain += Integer.bitCount(Prosthetics.rigMask(entity) & Prosthetics.fitted(entity)) * RIG_LIMB_STRAIN;
		return strain;
	}

	/** What {@code entity} takes before gear fever: {@link #BASE_LIMIT}, more with Kingdoms' Steady Nerves (a Tinkerer perk). */
	public static int limit(LivingEntity entity) {
		int more = entity instanceof ServerPlayer player
			&& com.jaymospowers.compat.KingdomsCompat.call("tinker.ImplantFitting", "nerves", new Class<?>[] {ServerPlayer.class}, 0, player) instanceof Integer n
			? n : 0;
		return BASE_LIMIT + Math.max(0, more);
	}

	// ---- in and out -------------------------------------------------------------------------------------------------

	/** Why {@code stack} (an implant) can't go in {@code entity}'s {@code slot} (a message key), or null if it can. */
	public static @Nullable String refusal(LivingEntity entity, ImplantSlot slot, ItemStack stack) {
		ImplantKind kind = kindOf(stack);
		if (kind == null || !kind.fits(slot)) {
			return "message.jaymospowers.implant.wrong_slot";
		}
		if (!in(entity, slot).isEmpty()) {
			return "message.jaymospowers.implant.slot_full";
		}
		if (has(entity, kind)) {
			return "message.jaymospowers.implant.already";
		}
		// an arm implant goes on the arm itself, not on a stump or a prosthetic in its place
		if (slot.limb != 0 && (Dismember.missing(entity) & slot.limb) != 0) {
			return "message.jaymospowers.implant.no_limb";
		}
		return null;
	}

	/**
	 * Puts a copy of {@code stack} (one implant) in {@code entity}'s {@code slot} with a new serial; copper is set today. The
	 * caller uses the item up. Unchecked: see {@link #refusal}.
	 */
	public static void put(LivingEntity entity, ImplantSlot slot, ItemStack stack) {
		ItemStack part = stack.copyWithCount(1);
		part.set(SERIAL, UUID.randomUUID());
		if (Finish.byIndex(part.getOrDefault(FINISH, 0)) == Finish.COPPER && !part.has(SINCE)) {
			part.set(SINCE, today(entity));
		}
		Map<String, ItemStack> saved = new HashMap<>(entity.getAttachedOrElse(PARTS, Map.of()));
		saved.put(slot.key(), part);
		entity.setAttached(PARTS, saved);
		refresh(entity);
	}

	/** Takes the part out of {@code slot} as an item (its serial is gone everywhere), or empty if there was none. */
	public static ItemStack take(LivingEntity entity, ImplantSlot slot) {
		ItemStack part = in(entity, slot);
		if (part.isEmpty()) {
			return ItemStack.EMPTY;
		}
		Map<String, ItemStack> saved = new HashMap<>(entity.getAttachedOrElse(PARTS, Map.of()));
		saved.remove(slot.key());
		if (saved.isEmpty()) {
			entity.removeAttached(PARTS);
		} else {
			entity.setAttached(PARTS, saved);
		}
		refresh(entity);
		gone(entity.level().getServer(), part.get(SERIAL));
		return asItem(part, today(entity));
	}

	/** The item a part comes out as: its finish (copper as green as it got), no serial. */
	static ItemStack asItem(ItemStack part, long today) {
		ItemStack out = part.copyWithCount(1);
		out.remove(SERIAL);
		Finish now = finishOf(part, today);
		if (now != Finish.byIndex(part.getOrDefault(FINISH, 0))) {
			// greened copper comes out as green as it got, and stays so
			finish(out, now, -1L);
		}
		return out;
	}

	/** Refinishes the part in {@code slot}. False if there is none. */
	public static boolean refinish(LivingEntity entity, ImplantSlot slot, Finish finish) {
		ItemStack part = in(entity, slot);
		if (part.isEmpty()) {
			return false;
		}
		ItemStack done = part.copy();
		finish(done, finish, today(entity));
		Map<String, ItemStack> saved = new HashMap<>(entity.getAttachedOrElse(PARTS, Map.of()));
		saved.put(slot.key(), done);
		entity.setAttached(PARTS, saved);
		refresh(entity);
		return true;
	}

	/**
	 * (Jaymo's Kingdoms, by reflection) Fits a part to a townsperson, guard or raider: {@code kind} and {@code finish} by
	 * their keys ({@link ImplantKind#key}, {@link Finish#key}), in the first free slot it fits. True if it went in.
	 */
	public static boolean fitNpc(LivingEntity entity, String kind, String finish) {
		ImplantKind k = ImplantKind.byKey(kind);
		Finish f = Finish.byKey(finish);
		if (k == null || entity instanceof Player) {
			return false;
		}
		ItemStack stack = make(k, f == null ? Finish.BRASS : f);
		for (ImplantSlot slot : ImplantSlot.values()) {
			if (refusal(entity, slot, stack) == null) {
				put(entity, slot, stack);
				return true;
			}
		}
		return false;
	}

	/** (Jaymo's Kingdoms, by reflection) The kinds of part {@code entity} has in, by key (for gear fever and talk). */
	public static List<String> kinds(LivingEntity entity) {
		List<String> out = new ArrayList<>();
		Map<ImplantSlot, ItemStack> saved = parts(entity);
		for (ImplantSlot slot : ImplantSlot.values()) {
			// the saved parts on the server (what's shown isn't kept through a reload), what's shown on the client
			ImplantKind kind = saved.isEmpty() ? shownKind(entity, slot) : kindOf(saved.getOrDefault(slot, ItemStack.EMPTY));
			if (kind != null) {
				out.add(kind.key());
			}
		}
		return out;
	}

	// ---- cutting out ------------------------------------------------------------------------------------------------

	/** What cuts a part out: the same blades and axes that cut a Reactor Implant out. */
	static boolean cuts(ItemStack held) {
		return com.jaymospowers.rig.RigImplant.cuts(held);
	}

	/**
	 * The blade {@code cutter} cuts with: the one in hand, else the first they carry (a dead body's menu opens only with an
	 * empty hand). Empty if they have none.
	 */
	private static ItemStack blade(ServerPlayer cutter) {
		if (cuts(cutter.getMainHandItem())) {
			return cutter.getMainHandItem();
		}
		for (int i = 0; i < cutter.getInventory().getContainerSize(); i++) {
			if (cuts(cutter.getInventory().getItem(i))) {
				return cutter.getInventory().getItem(i);
			}
		}
		return ItemStack.EMPTY;
	}

	/** The first part left in {@code body} (living or dead), slot order, or null. */
	private static @Nullable ImplantSlot firstIn(Entity body) {
		if (body instanceof LivingEntity living) {
			for (ImplantSlot slot : ImplantSlot.values()) {
				if (!in(living, slot).isEmpty()) {
					return slot;
				}
			}
			return null;
		}
		Map<String, ItemStack> left = body.getAttached(IN_BODY);
		if (left == null) {
			return null;
		}
		for (ImplantSlot slot : ImplantSlot.values()) {
			if (left.containsKey(slot.key())) {
				return slot;
			}
		}
		return null;
	}

	/** One tick of cutting a part out of {@code body} (a body menu step): true while it goes on. */
	private static boolean cutStep(ServerPlayer cutter, Entity body) {
		ImplantSlot slot = firstIn(body);
		if (slot == null || body instanceof LivingEntity living && !com.jaymospowers.core.wounds.Downed.isDowned(living)) {
			CUTTING.remove(cutter.getUUID());
			return false;
		}
		ItemStack blade = blade(cutter);
		if (blade.isEmpty()) {
			cutter.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.need_blade"));
			CUTTING.remove(cutter.getUUID());
			return false;
		}
		Cutting was = CUTTING.get(cutter.getUUID());
		int ticks = was != null && was.body().equals(body.getUUID()) ? was.ticks() + 1 : 1;
		if (ticks % 10 == 0) {
			body.level().playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.5F,
				1.2F + cutter.getRandom().nextFloat() * 0.3F);
		}
		if (ticks < CUT_TICKS) {
			CUTTING.put(cutter.getUUID(), new Cutting(body.getUUID(), ticks));
			com.jaymospowers.core.HudBar.hold(cutter, "cut_part", ticks / (float)CUT_TICKS, com.jaymospowers.core.HudBar.RED,
				Component.translatable("bar.jaymospowers.cut_part", body.getDisplayName()), true);
			return true;
		}
		CUTTING.remove(cutter.getUUID());
		ItemStack out = body instanceof LivingEntity living ? take(living, slot) : outOfBody(body, slot);
		blade.hurtAndBreak(1, cutter.level(), cutter, broken -> {
		});
		if (body instanceof LivingEntity living && !(living instanceof Player p && p.isCreative())) {
			living.hurtServer(cutter.level(), cutter.damageSources().playerAttack(cutter), CUT_HURT);
		}
		cutter.level().playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.9F, 0.8F);
		if (out.isEmpty()) {
			cutter.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.empty_socket"));
			return false;
		}
		if (!cutter.getInventory().add(out)) {
			cutter.drop(out, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		cutter.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.cut_out", out.getHoverName(), body.getDisplayName()));
		if (body instanceof ServerPlayer patient) {
			patient.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.lost", out.getHoverName()).withStyle(ChatFormatting.RED));
		}
		return false;
	}

	/** A part cut out of a dead body: what came out, or empty if its serial was already taken out elsewhere. */
	private static ItemStack outOfBody(Entity body, ImplantSlot slot) {
		Map<String, ItemStack> left = new HashMap<>(body.getAttachedOrElse(IN_BODY, Map.of()));
		ItemStack part = left.remove(slot.key());
		if (left.isEmpty()) {
			body.removeAttached(IN_BODY);
		} else {
			body.setAttached(IN_BODY, left);
		}
		MinecraftServer server = body.level().getServer();
		if (part == null || server == null) {
			return ItemStack.EMPTY;
		}
		UUID serial = part.get(SERIAL);
		if (serial != null && isGone(server, serial)) {
			return ItemStack.EMPTY;
		}
		gone(server, serial);
		return asItem(part, today(body));
	}

	/** Jaymo's Kitchen tells us of each new body: the parts in the dead stay in the body, until cut out. */
	@SuppressWarnings("unchecked")
	private static void hookCorpses() {
		if (!FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			return;
		}
		try {
			((List<java.util.function.BiConsumer<LivingEntity, Entity>>) Class.forName("com.jaymoskitchen.corpse.Corpses").getField("ON_BODY").get(null))
				.add(Implants::toBody);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosPowers.LOGGER.warn("Jaymo's Kitchen has no body hook (older Kitchen?): bodies won't keep their implants", e);
		}
	}

	private static void toBody(LivingEntity dead, Entity body) {
		Map<String, ItemStack> parts = dead.getAttached(PARTS);
		if (parts != null && !parts.isEmpty()) {
			Map<String, ItemStack> copy = new HashMap<>();
			parts.forEach((key, stack) -> copy.put(key, stack.copy()));
			body.setAttached(IN_BODY, copy);
		}
	}

	private static boolean isGone(MinecraftServer server, UUID serial) {
		List<UUID> gone = server.overworld().getAttached(GONE);
		return gone != null && gone.contains(serial);
	}

	private static void gone(@Nullable MinecraftServer server, @Nullable UUID serial) {
		if (server == null || serial == null || isGone(server, serial)) {
			return;
		}
		List<UUID> gone = new ArrayList<>(server.overworld().getAttachedOrElse(GONE, List.of()));
		gone.add(serial);
		server.overworld().setAttached(GONE, gone);
	}

	// ---- every tick -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK_EVERY != 0) {
			return;
		}
		List<UUID> gone = server.overworld().getAttached(GONE);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			GearFever.check(player);
			Map<ImplantSlot, ItemStack> parts = parts(player);
			if (parts.isEmpty()) {
				if (player.hasAttached(SHOWN)) {
					player.removeAttached(SHOWN);
				}
				continue;
			}
			boolean changed = false;
			Map<String, ItemStack> kept = new HashMap<>();
			for (Map.Entry<ImplantSlot, ItemStack> e : parts.entrySet()) {
				ItemStack part = e.getValue();
				UUID serial = part.get(SERIAL);
				if (gone != null && serial != null && gone.contains(serial)) {
					// cut out of the body they left behind: it isn't in them any more
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.implant.taken_from_body", part.getHoverName())
						.withStyle(ChatFormatting.RED));
					changed = true;
					continue;
				}
				if (e.getKey().limb != 0 && (Dismember.missing(player) & e.getKey().limb) != 0) {
					// the arm it was on came off: it falls with it
					ItemStack fell = asItem(part, today(player));
					gone(server, serial);
					player.spawnAtLocation(player.level(), fell);
					changed = true;
					continue;
				}
				kept.put(e.getKey().key(), part);
			}
			if (changed) {
				if (kept.isEmpty()) {
					player.removeAttached(PARTS);
				} else {
					player.setAttached(PARTS, kept);
				}
			}
			// (and copper greens as the days go)
			refresh(player);
		}
	}

	/** Where the part in {@code slot} sits on {@code entity}, roughly (for sounds and sparks). */
	public static Vec3 at(LivingEntity entity, ImplantSlot slot) {
		Vec3 side = Vec3.directionFromRotation(0.0F, entity.yBodyRot + 90.0F).scale(entity.getBbWidth() * 0.45);
		double height = entity.getBbHeight();
		return switch (slot) {
			case EYES -> entity.getEyePosition();
			case RIGHT_ARM -> entity.position().add(0.0, height * 0.55, 0.0).subtract(side);
			case LEFT_ARM -> entity.position().add(0.0, height * 0.55, 0.0).add(side);
			case LEGS -> entity.position().add(0.0, height * 0.25, 0.0);
			case CHEST, SPINE -> entity.position().add(0.0, height * 0.65, 0.0);
		};
	}

	/** Plays the fitting's clink at {@code slot}. */
	static void clink(LivingEntity entity, ImplantSlot slot, boolean in) {
		if (entity.level() instanceof ServerLevel level) {
			Vec3 at = at(entity, slot);
			level.playSound(null, at.x, at.y, at.z, in ? SoundEvents.ARMOR_EQUIP_IRON.value() : SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.9F,
				in ? 1.3F : 1.0F);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.COPPER_PLACE, SoundSource.PLAYERS, 0.6F, 1.6F);
		}
	}
}
