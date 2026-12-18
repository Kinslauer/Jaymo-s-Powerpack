package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Fainting;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-20, hogtying with the lasso): "there needs to be a context menu on right click for lifting, pickpocketing,
 * reviving, untying. I had way too many prompts come up just now". A tap of use (standing, let go at once) on a body, someone
 * downed, hogtied or out cold in a faint, opens a small menu by the crosshair ({@code client.BodyMenuScreen}) of only what can
 * be done to them now: revive, untie or cut free, drag, lift, pick their pockets, take their weapons, pull out a blade, shake
 * them awake. A hold of use is still the drag, and sneak + a hold still the revive; only the tap changed (it used to take
 * their weapons, and a plain hold on someone tied untied them, so the binds' bars came up over each other).
 * <p>
 * What's chosen is done from there with no button held ({@link Task}): a timed one (a revive, untying, a pocket) fills its own
 * bar as its hold would, and stops, the bar kept where it got to, when you step away ({@link #STEP_OFF}), they're out of reach,
 * or you open the menu again. Each option is an {@link Option}: when it's offered, and one tick of doing it. Powers adds its
 * own; Jaymo's Kingdoms adds its own through {@link #SHARE} in Fabric Loader's object share (it doesn't depend on this mod):
 * an {@code Object[]} of {id, order, offered, step}, the two last {@code BiPredicate<ServerPlayer, LivingEntity>}. An
 * option's label is the lang key {@code body_menu.<namespace>.<path>} with the body's name.
 * <p>
 * Only a click nobody else took opens it ({@link #PHASE}, after every other mod's use and before Downed's catch-all): medicine,
 * a limb to fit, a gag, a lasso's haul or a carry's drop keep their own clicks.
 * <p>
 * Andy (2026-12-01: "make it consistent and also the interact window with all the options"): the dead get it too. Jaymo's
 * Kitchen says what a dead body is ({@link #THING_KINDS}) and adds its own rows for one ({@link #THINGS}: drag, lift, search,
 * pull out an arrow; and on the body you're dragging, lift, throw, let go), each an {@code Object[]} of {id, order, offered,
 * step}, the two last {@code BiPredicate<ServerPlayer, Entity>}. A click on one is only noted, never taken, so its own hold
 * (the drag) still works; Kitchen leaves the tap to the menu.
 */
public final class BodyMenu {
	// ===== the knobs ================================================================================================
	/** A press let go within this many client ticks is a tap (the client's {@code BodyMenuClient} times it). */
	public static final int TAP_TICKS = 5;
	/** The server's own record of an untaken click on a body is good this long (ticks) for a tap to open the menu. */
	static final int REACHED_TICKS = 20;
	/** Walk this far (blocks) from where you chose and what you're doing stops; and the body must stay this much past reach. */
	static final double STEP_OFF = 1.25, REACH_SLACK = 1.0;
	// ================================================================================================================

	/** Where Kingdoms (and anyone else) adds its options: an {@code Object[]} of {id, order, offered, step}. */
	public static final String SHARE = "jaymos:body_menu";
	/** Where rows for bodies that aren't living (Kitchen's dead) are added: an {@code Object[]} of {id, order, offered, step}. */
	public static final String THINGS = "jaymos:body_menu_things";
	/** Where what counts as such a body is said: a {@code Predicate<Entity>} (both sides). */
	public static final String THING_KINDS = "jaymos:body_menu_thing_kinds";
	/** (Andy's picks, 2026-12-18) Opens the menu on a body ({@code Object[] {ServerPlayer, Entity}}): Kitchen's Shift + right-click on one held. */
	public static final String OPEN = "jaymos:body_menu_open";
	/** Kingdoms' option that goes through what they carry: what the loot gesture does. */
	public static final String SEARCH = "jaymoskingdoms:search";
	/** First of all, on the client: the loot gesture's press is timed whoever takes the click. */
	static final Identifier PRESSED = JaymosPowers.id("body_menu_pressed");
	/**
	 * Andy (2026-12-17): the menu on a downed man he hadn't met said "Mathias" while everyone else called him "Male
	 * Villager". The name a player knows someone by: a stranger's name stays unknown until they're introduced. Kingdoms adds
	 * its own (Introductions.called); the first that answers wins, else the plain display name.
	 */
	public static final List<java.util.function.BiFunction<Player, Entity, @Nullable Component>> KNOWN_NAME = new ArrayList<>();

	/** {@code e}'s name as {@code viewer} knows it ({@link #KNOWN_NAME}). */
	public static Component known(@Nullable Player viewer, Entity e) {
		if (viewer != null) {
			for (java.util.function.BiFunction<Player, Entity, @Nullable Component> f : KNOWN_NAME) {
				Component name = f.apply(viewer, e);
				if (name != null) {
					return name;
				}
			}
		}
		return e.getDisplayName();
	}

	/** After every other mod's use on an entity, before Downed's catch-all (which swallows the rest). */
	static final Identifier PHASE = JaymosPowers.id("body_menu");
	/** Before every other mod's use on an entity: a click with an empty hand is noted here, and goes on. */
	static final Identifier SEEN = JaymosPowers.id("body_menu_seen");

	/**
	 * One thing to do to a body. {@code offered}: whether it's on the menu for this player and body now. {@code step}: one
	 * tick of doing it, true while it goes on (a timed one), false once done or given up (an instant one does it and says false).
	 */
	public record Option(String id, int order, BiPredicate<ServerPlayer, LivingEntity> offered, BiPredicate<ServerPlayer, LivingEntity> step) {
		Component label(@Nullable Player viewer, LivingEntity body) {
			Identifier key = Identifier.parse(id);
			return Component.translatable("body_menu." + key.getNamespace() + "." + key.getPath(), known(viewer, body));
		}
	}

	/** Client → server: use was tapped on {@code entity}. */
	public record Tap(int entity) implements CustomPacketPayload {
		public static final Type<Tap> TYPE = new Type<>(JaymosPowers.id("body_menu_tap"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Tap> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Tap::entity, Tap::new);

		@Override
		public Type<Tap> type() {
			return TYPE;
		}
	}

	/** Client → server: the loot gesture on {@code entity} (use double tapped, or tapped sneaking): {@link #SEARCH} at once, else the menu. */
	public record Loot(int entity) implements CustomPacketPayload {
		public static final Type<Loot> TYPE = new Type<>(JaymosPowers.id("body_menu_loot"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Loot> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Loot::entity, Loot::new);

		@Override
		public Type<Loot> type() {
			return TYPE;
		}
	}

	/** One row of the menu as sent: the option's id and its label. */
	public record Row(String id, Component label) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Row> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Row::id,
			ComponentSerialization.STREAM_CODEC, Row::label, Row::new);
	}

	/** Server → client: the menu for {@code entity}, titled with its name. */
	public record Menu(int entity, Component title, List<Row> rows) implements CustomPacketPayload {
		public static final Type<Menu> TYPE = new Type<>(JaymosPowers.id("body_menu"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Menu> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Menu::entity,
			ComponentSerialization.STREAM_CODEC, Menu::title, Row.CODEC.apply(ByteBufCodecs.list(16)), Menu::rows, Menu::new);

		@Override
		public Type<Menu> type() {
			return TYPE;
		}
	}

	/** Client → server: {@code id} chosen from the menu on {@code entity}. */
	public record Choose(int entity, String id) implements CustomPacketPayload {
		public static final Type<Choose> TYPE = new Type<>(JaymosPowers.id("body_menu_choose"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Choose> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Choose::entity,
			ByteBufCodecs.STRING_UTF8, Choose::id, Choose::new);

		@Override
		public Type<Choose> type() {
			return TYPE;
		}
	}

	/** A row for a body that isn't living (a dead one): as {@link Option}, on any entity. */
	public record ThingOption(String id, int order, BiPredicate<ServerPlayer, Entity> offered, BiPredicate<ServerPlayer, Entity> step) {
	}

	/** Something chosen, being done: to whom, which option (its id and one tick of it), and where the doer stood. */
	private record Task(Entity body, String id, BiPredicate<ServerPlayer, Entity> step, Vec3 at) {
	}

	private static final List<Option> OPTIONS = new ArrayList<>();
	private static final List<ThingOption> THING_OPTIONS = new ArrayList<>();
	/** (Andy, 2026-12-13: "horses also need a menu, so you can Check their saddlebags or haul") A horse's rows ({@link Sling}). */
	private static final List<ThingOption> HORSE_OPTIONS = new ArrayList<>();
	/** (Andy's picks, 2026-12-18) Rows for whoever (or whatever) you hold in your arms or drag behind you, first in its menu. */
	private static final List<ThingOption> HELD_OPTIONS = new ArrayList<>();
	/** What counts as a body that isn't living (said by Kitchen for its dead). */
	private static final List<java.util.function.Predicate<Entity>> KINDS = new java.util.concurrent.CopyOnWriteArrayList<>();
	/** Player → what they're doing from the menu. */
	private static final Map<UUID, Task> TASKS = new HashMap<>();
	/** Player → the body their last click nobody else took landed on, and when (game time). */
	private record Reached(int entity, long at) {
	}

	private static final Map<UUID, Reached> REACHED = new HashMap<>();

	/** The client's side ({@code BodyMenuClient}): told of each untaken click on a body, on the client. */
	public static @Nullable Consumer<Entity> clientPress;
	/** And of every empty-handed click on a body, whoever takes it (the loot gesture's: {@link Loot}). */
	public static @Nullable Consumer<Entity> clientLootPress;

	private BodyMenu() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Tap.TYPE, Tap.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Choose.TYPE, Choose.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Loot.TYPE, Loot.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Menu.TYPE, Menu.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Tap.TYPE, (payload, ctx) -> tapped(ctx.player(), payload.entity()));
		ServerPlayNetworking.registerGlobalReceiver(Choose.TYPE, (payload, ctx) -> chosen(ctx.player(), payload.entity(), payload.id()));
		ServerPlayNetworking.registerGlobalReceiver(Loot.TYPE, (payload, ctx) -> looted(ctx.player(), payload.entity()));
		// (Andy, 2026-12-01: "double tap right click should get you to the loot menu or shift right click. there needs to be
		// consistency") before even Downed's, which takes sneak + use for the revive
		UseEntityCallback.EVENT.addPhaseOrdering(PRESSED, Downed.firstPhase());
		UseEntityCallback.EVENT.register(PRESSED, (player, level, hand, entity, hit) -> {
			if (level.isClientSide() && hand == InteractionHand.MAIN_HAND && clientLootPress != null && entity != player && body(entity)
				&& player.getMainHandItem().isEmpty() && !player.isSpectator() && !Downed.isDowned(player) && !Carry.isCarried(player)
				&& !Carry.isCarrying(player) && !Carry.isCarried(entity)) {
				clientLootPress.accept(entity);
			}
			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, PHASE);
		UseEntityCallback.EVENT.addPhaseOrdering(PHASE, Downed.lastPhase());
		UseEntityCallback.EVENT.register(PHASE, BodyMenu::onUse);
		// (Andy, 2026-11-30: "right clicking downed npcs doesnt present more options like it prompts") with an empty hand
		// there's no medicine, limb, gag or lasso whose click this could be: seen before anyone else takes it
		UseEntityCallback.EVENT.addPhaseOrdering(SEEN, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(SEEN, (player, level, hand, entity, hit) -> {
			if (player.getMainHandItem().isEmpty() && !Carry.isCarrying(player) && !Carry.isCarried(entity) && !Downed.claimed(player, entity)) {
				onUse(player, level, hand, entity, hit);
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(BodyMenu::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			TASKS.clear();
			REACHED.clear();
		});
		FabricLoaderShare.put();
		// (Andy, 2026-12-13: "let them interact with the horse to haul them up, horses also need a menu, so you can Check
		// their saddlebags or haul") a horse's own rows, the interact key's
		addHorse("jaymospowers:haul_up", 10, Sling::offersHaulUp, (player, horse) -> {
			Sling.heave(player, horse);
			return false;
		});
		addHorse("jaymospowers:take_down", 20, Sling::offersTakeDown, (player, horse) -> {
			Sling.liftOff(player, Sling.slungOn(horse));
			return false;
		});
		addHorse("jaymospowers:saddlebags", 30, (player, horse) -> horse instanceof AbstractHorse h && h.isTamed()
			&& (!h.isVehicle() || h.hasPassenger(player)), (player, horse) -> {
				// (its own screen: Kitchen's saddlebags, a donkey's chest, the saddle and armour)
				((AbstractHorse) horse).openCustomInventoryScreen(player);
				return false;
			});
		addHorse("jaymospowers:ride", 40, (player, horse) -> horse instanceof AbstractHorse h && h.isTamed() && !h.isVehicle()
			&& player.getAttached(Carry.CARRYING) == null && !player.isPassenger() && !Carry.isCarried(player), (player, horse) -> {
				player.startRiding(horse);
				return false;
			});
		// Powers' own: bring them round, roll them over, drag them, lift them, shake a faint awake, pull out a blade stuck in them
		add("jaymospowers:revive", 10, (player, body) -> Downed.isDowned(body), Downed::reviveChosen);
		// (Andy, 2026-12-09, his downed-rescue pick: "anyone can feed you") food or drink you carry, for a downed player
		// awake enough to swallow: what's in your hand first, else the first you carry
		add("jaymospowers:feed", 8, (player, body) -> body instanceof ServerPlayer lying && com.jaymospowers.core.wounds.DownedEating.able(lying)
			&& !com.jaymospowers.core.wounds.DownedEating.fare(player, lying).isEmpty(), (player, body) -> {
				ServerPlayer lying = (ServerPlayer) body;
				ItemStack fare = com.jaymospowers.core.wounds.DownedEating.fare(player, lying);
				if (fare.isEmpty() || !com.jaymospowers.core.wounds.DownedEating.feed(lying, player, fare)) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.feed.cant", known(player, lying))
						.withStyle(net.minecraft.ChatFormatting.GRAY));
					return false;
				}
				player.getInventory().setChanged();
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.feed.fed", known(player, lying)).withStyle(net.minecraft.ChatFormatting.GRAY));
				lying.sendOverlayMessage(Component.translatable("message.jaymospowers.feed.fed_you", player.getDisplayName()).withStyle(net.minecraft.ChatFormatting.GRAY));
				return false;
			});
		add("jaymospowers:shake", 12, (player, body) -> body instanceof ServerPlayer lying && Fainting.out(lying),
			(player, body) -> {
				Fainting.shakeAwake(player, (ServerPlayer) body);
				return false;
			});
		// (Andy, 2026-12-01) turned over to see who it is
		add("jaymospowers:roll_over", 25, com.jaymospowers.core.wounds.DownedLie::offersRoll, (player, body) -> {
			com.jaymospowers.core.wounds.DownedLie.roll(player, body);
			return false;
		});
		add("jaymospowers:drag", 30, Carry::offersDrag, (player, body) -> {
			if (!Carry.liftDowned(player, body)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.cant_take_hold", known(player, body))
					.withStyle(net.minecraft.ChatFormatting.GRAY));
			}
			return false;
		});
		add("jaymospowers:lift", 40, Carry::offersLift, (player, body) -> {
			Carry.liftChosen(player, body);
			return false;
		});
		// Andy (2026-12-18: "carried whole bodies should get the shift right click menu"; his picks: "Set down, Throw, Drag
		// instead"; dragged: lift them, throw them, let go). Shift + right-click opens it (Carry.OpenMenu)
		HELD_OPTIONS.add(new ThingOption("jaymospowers:set_down", 2, (player, body) -> Carry.inArmsOf(player, body), (player, body) -> {
			Carry.setDownChosen(player);
			return false;
		}));
		HELD_OPTIONS.add(new ThingOption("jaymospowers:throw", 3, (player, body) -> Carry.inArmsOf(player, body) && Carry.offersThrow(player),
			(player, body) -> {
				Carry.throwChosen(player);
				return false;
			}));
		HELD_OPTIONS.add(new ThingOption("jaymospowers:drag_instead", 4, (player, body) -> Carry.inArmsOf(player, body) && Carry.offersDragInstead(player),
			(player, body) -> {
				Carry.dragInsteadChosen(player);
				return false;
			}));
		HELD_OPTIONS.add(new ThingOption("jaymospowers:lift", 5, (player, body) -> Carry.dragging(player, body), (player, body) -> {
				Carry.liftFromDragChosen(player);
				return false;
			}));
		HELD_OPTIONS.add(new ThingOption("jaymospowers:throw", 6, (player, body) -> Carry.dragging(player, body), (player, body) -> {
			Carry.heaveChosen(player);
			return false;
		}));
		HELD_OPTIONS.add(new ThingOption("jaymospowers:let_go", 7, (player, body) -> Carry.dragging(player, body), (player, body) -> {
			Carry.letGoChosen(player);
			return false;
		}));
		add("jaymospowers:pull_blade", 70, (player, body) -> player.getMainHandItem().isEmpty() && !com.jaymospowers.armory.Lodged.stuck(body).isEmpty(),
			(player, body) -> {
				com.jaymospowers.armory.Lodged.pullOnTap(player.level(), player, body);
				return false;
			});
	}

	/** Adds an option to every body's menu. */
	public static void add(String id, int order, BiPredicate<ServerPlayer, LivingEntity> offered, BiPredicate<ServerPlayer, LivingEntity> step) {
		OPTIONS.add(new Option(id, order, offered, step));
		OPTIONS.sort(Comparator.comparingInt(Option::order));
	}

	/** Adds a row to the menu of every body that isn't living (a dead one). */
	public static void addThing(String id, int order, BiPredicate<ServerPlayer, Entity> offered, BiPredicate<ServerPlayer, Entity> step) {
		THING_OPTIONS.add(new ThingOption(id, order, offered, step));
		THING_OPTIONS.sort(Comparator.comparingInt(ThingOption::order));
	}

	/** Adds a row to a horse's menu (any grown horse, donkey, mule, camel or llama: {@link Sling#slingable}). */
	static void addHorse(String id, int order, BiPredicate<ServerPlayer, Entity> offered, BiPredicate<ServerPlayer, Entity> step) {
		HORSE_OPTIONS.add(new ThingOption(id, order, offered, step));
		HORSE_OPTIONS.sort(Comparator.comparingInt(ThingOption::order));
	}

	/** (Andy, 2026-12-13) A horse the menu is for, both sides: a grown one alive ({@link Sling#slingable}). */
	public static boolean horse(Entity entity) {
		return !entity.isRemoved() && Sling.slingable(entity);
	}

	/** (kept apart so the object share's raw types stay out of the rest) */
	private static final class FabricLoaderShare {
		@SuppressWarnings("unchecked")
		static void put() {
			var share = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare();
			share.put(SHARE, (Consumer<Object[]>) o -> add((String) o[0], (Integer) o[1],
				(BiPredicate<ServerPlayer, LivingEntity>) o[2], (BiPredicate<ServerPlayer, LivingEntity>) o[3]));
			share.put(THINGS, (Consumer<Object[]>) o -> addThing((String) o[0], (Integer) o[1],
				(BiPredicate<ServerPlayer, Entity>) o[2], (BiPredicate<ServerPlayer, Entity>) o[3]));
			share.put(THING_KINDS, (Consumer<java.util.function.Predicate<Entity>>) KINDS::add);
			share.put(OPEN, (Consumer<Object[]>) o -> openOn((ServerPlayer) o[0], (Entity) o[1]));
		}
	}

	/** A body that isn't living but has a menu all the same (one of Kitchen's dead), both sides. */
	public static boolean thing(Entity entity) {
		if (entity instanceof LivingEntity || entity.isRemoved()) {
			return false;
		}
		for (java.util.function.Predicate<Entity> kind : KINDS) {
			if (kind.test(entity)) {
				return true;
			}
		}
		return false;
	}

	/** A body the menu is for, both sides: alive and downed, tied hand and foot, or a player out cold in a faint. */
	public static boolean body(Entity entity) {
		return entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator()
			&& (Downed.isDowned(living) || Carry.bound(living) || living instanceof Player player && Fainting.out(player));
	}

	/** A use on an entity nobody else took. On a body, standing, it's swallowed and noted: a tap of it opens the menu. */
	private static InteractionResult onUse(Player player, net.minecraft.world.level.Level level, InteractionHand hand, Entity entity,
		net.minecraft.world.phys.@Nullable EntityHitResult hit) {
		if (!level.isClientSide() && hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown() && player.getMainHandItem().isEmpty()
			&& entity != player && !body(entity) && player instanceof ServerPlayer server && entity instanceof LivingEntity living
			&& Carry.heldFast(living) && Carry.dragHeldFast(server, living)) {
			// (Andy, 2026-12-13: "dragging netted or hogtied standing enemy mobs and players") someone netted on their feet is
			// taken by the shoulder with a click of an empty hand (the server alone knows every net, so it's done here)
			return InteractionResult.SUCCESS;
		}
		boolean thing = !body(entity) && thing(entity) && player.getMainHandItem().isEmpty() && !Carry.isCarrying(player);
		if (hand != InteractionHand.MAIN_HAND || player.isShiftKeyDown() || player.isSpectator() || entity == player || !body(entity) && !thing
			|| Downed.isDowned(player) || Carry.isCarried(player)) {
			return InteractionResult.PASS;
		}
		if (level.isClientSide()) {
			if (clientPress != null) {
				clientPress.accept(entity);
			}
		} else if (!thing || com.jaymospowers.power.web.KitchenCompat.draggedCorpse(player) == entity) {
			// (Andy's picks, 2026-12-13) a tap on a dead body drags it (Kitchen's own); only one already being dragged opens
			// the menu from a tap
			REACHED.put(player.getUUID(), new Reached(entity.getId(), level.getGameTime()));
		}
		// (a dead body's click goes on to the body itself: held, it's the drag)
		return thing ? InteractionResult.PASS : InteractionResult.SUCCESS;
	}

	/** What {@code player} can do to {@code body} now. */
	static List<Option> offered(ServerPlayer player, LivingEntity body) {
		List<Option> list = new ArrayList<>();
		for (Option option : OPTIONS) {
			try {
				if (option.offered().test(player, body)) {
					list.add(option);
				}
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.warn("Body menu option {} failed to say if it's offered", option.id(), e);
			}
		}
		return list;
	}

	private static @Nullable LivingEntity within(ServerPlayer player, int entityId) {
		return withinAny(player, entityId) instanceof LivingEntity body ? body : null;
	}

	/** The body {@code entityId} if {@code player} can reach it: a living one the menu is for, or a dead one ({@link #thing}). */
	private static @Nullable Entity withinAny(ServerPlayer player, int entityId) {
		Entity body = player.level().getEntity(entityId);
		if (body != null && body == Carry.heldBy(player) && player.isAlive() && !Downed.isDowned(player)) {
			// (Andy's picks, 2026-12-18) whoever you hold in your arms or drag, whatever they are
			return body;
		}
		if (body == null || !(body instanceof LivingEntity living ? body(living) || horse(living) : thing(body)) || !player.isAlive() || Downed.isDowned(player)
			|| !player.isWithinEntityInteractionRange(body, REACH_SLACK)) {
			return null;
		}
		return body;
	}

	/**
	 * A tap, if the click that came with it was one nobody else took. (Andy's picks, 2026-12-13: "a tap of right-click drags a
	 * body") On someone downed, or hogtied on their feet, it takes them by the shoulder and drags them; on a dead body being
	 * dragged it opens the menu.
	 * The menu itself is the interact key's ({@link #openMenu}).
	 */
	private static void tapped(ServerPlayer player, int entityId) {
		Reached reached = REACHED.remove(player.getUUID());
		Entity body = withinAny(player, entityId);
		if (body == null || reached == null || reached.entity() != entityId || player.level().getGameTime() - reached.at() > REACHED_TICKS) {
			return;
		}
		if (!(body instanceof LivingEntity living)) {
			show(player, body);
			return;
		}
		if (Carry.offersDrag(player, living) && !Carry.liftDowned(player, living)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.downed.cant_take_hold", known(player, body))
				.withStyle(net.minecraft.ChatFormatting.GRAY));
		}
	}

	/**
	 * Andy (2026-12-18: "carried whole bodies should get the shift right click menu"; his picks). Shift + right-click with
	 * someone in your arms or dragged behind you ({@link Carry#heldBy}): the menu on them. Jaymo's Kitchen's bodies in your
	 * arms or dragged come through {@link #OPEN} instead.
	 */
	public static void openHeld(ServerPlayer player) {
		Entity body = Carry.heldBy(player);
		if (body == null || player.isSpectator() || Downed.isDowned(player)) {
			return;
		}
		REACHED.remove(player.getUUID());
		show(player, body);
	}

	/** (Andy's picks, 2026-12-18) A dead body {@code player} holds or drags (Jaymo's Kitchen's, through {@link #OPEN}): its menu. */
	static void openOn(ServerPlayer player, Entity body) {
		if (player.isSpectator() || Downed.isDowned(player) || withinAny(player, body.getId()) == null) {
			return;
		}
		REACHED.remove(player.getUUID());
		show(player, body);
	}

	/** (Andy's picks, 2026-12-13) The interact key on a body: the menu on what can be done. True if it was one. */
	public static boolean openMenu(ServerPlayer player, Entity entity) {
		if (!body(entity) && !horse(entity) || player.isSpectator() || Downed.isDowned(player) || Carry.isCarried(player)) {
			return false;
		}
		Entity body = withinAny(player, entity.getId());
		if (body != null) {
			REACHED.remove(player.getUUID());
			show(player, body);
		}
		return true;
	}

	/** The loot gesture: straight to going through what they carry, or, where that isn't on offer, the menu. */
	private static void looted(ServerPlayer player, int entityId) {
		REACHED.remove(player.getUUID());
		LivingEntity body = within(player, entityId);
		if (body == null || player.isSpectator() || !player.getMainHandItem().isEmpty() || Carry.isCarried(player) || Carry.isCarrying(player)
			|| Carry.isCarried(body)) {
			return;
		}
		if (offered(player, body).stream().anyMatch(option -> option.id().equals(SEARCH))) {
			chosen(player, entityId, SEARCH);
		} else {
			show(player, body);
		}
	}

	/** What {@code player} can do to {@code body} (a dead one, {@link #thing}) now. */
	static List<ThingOption> offeredThing(ServerPlayer player, Entity body) {
		List<ThingOption> list = new ArrayList<>();
		for (ThingOption option : THING_OPTIONS) {
			try {
				if (option.offered().test(player, body)) {
					list.add(option);
				}
			} catch (RuntimeException e) {
				JaymosPowers.LOGGER.warn("Body menu option {} failed to say if it's offered", option.id(), e);
			}
		}
		return list;
	}

	/** Every row on offer for {@code body} now, as tasks to begin: their ids and one tick of each. */
	private static List<Task> rows(ServerPlayer player, Entity body) {
		List<Task> list = new ArrayList<>();
		boolean held = body == Carry.heldBy(player);
		if (held) {
			// (Andy's picks, 2026-12-18) held in your arms or dragged: set down, throw, drag instead (lift, throw, let go)
			for (ThingOption option : HELD_OPTIONS) {
				try {
					if (option.offered().test(player, body)) {
						list.add(new Task(body, option.id(), option.step(), player.position()));
					}
				} catch (RuntimeException e) {
					JaymosPowers.LOGGER.warn("Held body menu option {} failed to say if it's offered", option.id(), e);
				}
			}
		}
		if (held && body instanceof LivingEntity living) {
			// and their usual rows (revive, untie, pockets...), which set them down first
			if (body(living)) {
				for (Option option : offered(player, living)) {
					list.add(new Task(body, option.id(), (p, e) -> Carry.putDownFor(p, e) && option.step().test(p, (LivingEntity) e), player.position()));
				}
			}
			return list;
		}
		if (horse(body) && !body(body)) {
			for (ThingOption option : HORSE_OPTIONS) {
				try {
					if (option.offered().test(player, body)) {
						list.add(new Task(body, option.id(), option.step(), player.position()));
					}
				} catch (RuntimeException e) {
					JaymosPowers.LOGGER.warn("Horse menu option {} failed to say if it's offered", option.id(), e);
				}
			}
		} else if (body instanceof LivingEntity living) {
			for (Option option : offered(player, living)) {
				list.add(new Task(body, option.id(), (p, e) -> option.step().test(p, (LivingEntity) e), player.position()));
			}
		} else {
			for (ThingOption option : offeredThing(player, body)) {
				list.add(new Task(body, option.id(), option.step(), player.position()));
			}
		}
		return list;
	}

	/** Opens the menu on {@code body}: what can be done to them now. */
	private static void show(ServerPlayer player, Entity body) {
		// (a new menu stops what the last one began)
		TASKS.remove(player.getUUID());
		List<Task> options = rows(player, body);
		if (options.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.body_menu.nothing", known(player, body))
				.withStyle(net.minecraft.ChatFormatting.GRAY));
			return;
		}
		List<Row> rows = new ArrayList<>();
		for (Task option : options) {
			Identifier key = Identifier.parse(option.id());
			rows.add(new Row(option.id(), Component.translatable("body_menu." + key.getNamespace() + "." + key.getPath(), known(player, body))));
		}
		ServerPlayNetworking.send(player, new Menu(body.getId(), known(player, body), rows));
	}

	/** {@code id} chosen on {@code entityId}: begun, if it's still on offer. */
	private static void chosen(ServerPlayer player, int entityId, String id) {
		Entity body = withinAny(player, entityId);
		if (body == null) {
			return;
		}
		for (Task task : rows(player, body)) {
			if (task.id().equals(id)) {
				TASKS.remove(player.getUUID());
				if (step(player, task)) {
					TASKS.put(player.getUUID(), task);
				}
				return;
			}
		}
	}

	private static boolean step(ServerPlayer player, Task task) {
		try {
			return task.step().test(player, task.body());
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("Body menu option {} failed", task.id(), e);
			return false;
		}
	}

	private static void tick(MinecraftServer server) {
		if (!REACHED.isEmpty() && server.getTickCount() % 100 == 0) {
			REACHED.entrySet().removeIf(e -> server.getPlayerList().getPlayer(e.getKey()) == null);
		}
		if (TASKS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Task>> it = TASKS.entrySet().iterator(); it.hasNext();) {
			var e = it.next();
			Task task = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Entity body = task.body();
			if (player == null || !(player.level() instanceof ServerLevel level) || !player.isAlive() || Downed.isDowned(player) || body.isRemoved()
				|| !body.isAlive() || body.level() != level || player.position().distanceTo(task.at()) > STEP_OFF
				|| !player.isWithinEntityInteractionRange(body, REACH_SLACK) || !step(player, task)) {
				// stepped away, out of reach, or done: whatever hold it fed lets go by itself (and keeps its bar)
				it.remove();
			}
		}
	}

	/** Whether {@code player} is doing something to {@code body} from the menu now. */
	public static boolean busyWith(Player player, Entity body) {
		Task task = TASKS.get(player.getUUID());
		return task != null && task.body() == body;
	}
}
