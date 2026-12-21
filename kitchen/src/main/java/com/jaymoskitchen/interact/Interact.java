package com.jaymoskitchen.interact;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.Loaded;
import com.jaymoskitchen.corpse.CorpseEntity;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Prediction;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractCandleBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-13): "we add an interact key, like E or F, rebindable by the user, that shows the prompt for anything we can
 * interact with, like witcher does as you approach for candles, or lootables". The interact key (X by default, his pick; the
 * client's {@code InteractKey}) works the nearest usable thing in front of you within reach, or the one under the crosshair:
 * what it does is named in the prompt ({@link #label}), a lang key {@code interact.jaymoskitchen.<verb>}. This side does it
 * when the key's press arrives ({@link Use}), checked again first.
 * <ul>
 * <li>A body lying loose is searched (arrows out first, a skeleton's bones), a burning one patted out, a hand-sized one picked
 * up ({@link CorpseEntity#keyUse}).</li>
 * <li>An item on the ground goes into the pack.</li>
 * <li>Candles, campfires and anything else lit that is a candle are lit or snuffed: lighting takes a flame on you (flint and
 * steel, which loses a little of its wear, a fire charge or a torch anywhere in the pack), unless you can make fire yourself
 * ({@link #CONJURES_FIRE}).</li>
 * <li>A lantern is taken into the pack, as breaking it would.</li>
 * <li>Everything else (a door, a lever, a bed, a chest, a station's screen, a horse to ride, a villager to trade with) gets
 * the right-click of an empty hand, whatever is in yours: every mod's use hook sees it as such.</li>
 * </ul>
 * A loot chest nobody has opened says "Search" ({@link Peek}). Jaymo's Powers and Kingdoms add their own things and words
 * through Fabric Loader's object share ({@link #PROVIDERS}): an {@code Object[]} of {entity label, entity act, block label,
 * block act, entity hold}, each may be null (and the last left off): {@code BiFunction<Player, Entity, String>},
 * {@code BiPredicate<Player, Entity>}, {@code BiFunction<Player, BlockPos, String>}, {@code BiPredicate<Player, BlockPos>},
 * {@code BiPredicate<Player, Entity>}. A label is a lang key (or text shown as written); an act answers true if it did the
 * thing. The entity hold is the key kept down on someone after its press ({@link Hold}): Andy (2026-12-21, a captive's chain
 * that said "Keep holding" while holding X did nothing) a held key keeps working what its press began.
 */
public final class Interact {
	/** How far past the player's own reach the target may be (as vanilla's use packets allow). */
	public static final double REACH_SLACK = 1.0;
	/** The other mods' shares, read each time (so it matters not who starts first). */
	public static final String[] PROVIDERS = {"jaymospowers:interact", "jaymoskingdoms:interact"};
	/** Jaymo's Powers' {@code Predicate<Player>}: makes fire without a flame (Emberborn, Pyre). */
	public static final String CONJURES_FIRE = "jaymospowers:conjures_fire";
	/** The prompt words. */
	public static final String PREFIX = "interact.jaymoskitchen.";
	/** Blocks with a lit state that count as candles (any mod's); vanilla's candles and campfires count without it. */
	public static final TagKey<Block> CANDLES = TagKey.create(Registries.BLOCK, JaymosKitchen.id("interact_candles"));
	/** Vanilla's lantern items. */
	static final TagKey<Item> LANTERNS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("minecraft", "lanterns"));
	/** What "Use" does, by block id: the same words as the old sneak-click box in Jaymo's Powers. */
	static final Map<String, String> VERBS = Map.ofEntries(
		Map.entry("minecraft:furnace", "bake"), Map.entry("minecraft:smoker", "smoke"), Map.entry("minecraft:blast_furnace", "smelt"),
		Map.entry("minecraft:crafting_table", "craft"), Map.entry("minecraft:enchanting_table", "enchant"), Map.entry("minecraft:anvil", "repair"),
		Map.entry("minecraft:chipped_anvil", "repair"), Map.entry("minecraft:damaged_anvil", "repair"), Map.entry("minecraft:grindstone", "grind"),
		Map.entry("minecraft:stonecutter", "cut"), Map.entry("minecraft:loom", "weave"), Map.entry("minecraft:smithing_table", "smith"),
		Map.entry("minecraft:cartography_table", "map"), Map.entry("minecraft:brewing_stand", "brew"), Map.entry("minecraft:lectern", "read"),
		Map.entry("cookingforblockheads:cutting_board", "chop"), Map.entry("jaymoskitchen:stove", "cook"),
		Map.entry("jaymoskitchen:cutting_board", "chop"), Map.entry("jaymoskitchen:cooking_pot", "stew"),
		Map.entry("jaymoskitchen:frying_pan", "fry"), Map.entry("jaymoskitchen:spit", "roast"), Map.entry("jaymoskitchen:great_spit", "roast"),
		Map.entry("jaymoskitchen:hearth", "warm"), Map.entry("jaymoskitchen:brewing_keg", "brew"), Map.entry("jaymoskitchen:cask", "age"),
		Map.entry("jaymoskitchen:still", "distill"), Map.entry("jaymoskitchen:tea_kettle", "brew_tea"), Map.entry("jaymoskitchen:sushi_mat", "roll"));
	static final TagKey<Block> CFB_OVENS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("cookingforblockheads", "ovens"));

	/**
	 * Client to server: the key was pressed on entity {@code entity} (else -1), or on the block at {@code pos}, face {@code face}.
	 * {@code expect}: the prompt the client showed, or empty; when given, nothing is done unless it's still the prompt (the
	 * key on right-click: the click's own use has gone first, and a door it opened isn't shut again).
	 */
	public record Use(int entity, BlockPos pos, Direction face, Vec3 at, boolean sneaking, String expect) implements CustomPacketPayload {
		public static final Type<Use> TYPE = new Type<>(JaymosKitchen.id("interact"));
		public static final StreamCodec<FriendlyByteBuf, Use> CODEC = StreamCodec.of(Use::write, Use::read);

		private static void write(FriendlyByteBuf buf, Use use) {
			buf.writeVarInt(use.entity);
			buf.writeBlockPos(use.pos);
			buf.writeEnum(use.face);
			buf.writeDouble(use.at.x());
			buf.writeDouble(use.at.y());
			buf.writeDouble(use.at.z());
			buf.writeBoolean(use.sneaking);
			buf.writeUtf(use.expect, 256);
		}

		private static Use read(FriendlyByteBuf buf) {
			return new Use(buf.readVarInt(), buf.readBlockPos(), buf.readEnum(Direction.class),
				new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readBoolean(), buf.readUtf(256));
		}

		@Override
		public Type<Use> type() {
			return TYPE;
		}
	}

	/**
	 * Client to server: the key is still held on entity {@code entity} after its press ({@link InteractKey}'s {@code HOLD_EVERY}
	 * ticks apart). Only what the press began goes on (a provider's entity hold); nothing else is done again.
	 */
	public record Hold(int entity) implements CustomPacketPayload {
		public static final Type<Hold> TYPE = new Type<>(JaymosKitchen.id("interact_hold"));
		public static final StreamCodec<FriendlyByteBuf, Hold> CODEC = StreamCodec.of((buf, h) -> buf.writeVarInt(h.entity), buf -> new Hold(buf.readVarInt()));

		@Override
		public Type<Hold> type() {
			return TYPE;
		}
	}

	/** Client to server: is the container at {@code pos} a loot one nobody has opened yet? */
	public record Peek(BlockPos pos) implements CustomPacketPayload {
		public static final Type<Peek> TYPE = new Type<>(JaymosKitchen.id("interact_peek"));
		public static final StreamCodec<FriendlyByteBuf, Peek> CODEC = StreamCodec.of((buf, p) -> buf.writeBlockPos(p.pos), buf -> new Peek(buf.readBlockPos()));

		@Override
		public Type<Peek> type() {
			return TYPE;
		}
	}

	/** Server to client: the answer to {@link Peek}. */
	public record Sealed(BlockPos pos, boolean sealed) implements CustomPacketPayload {
		public static final Type<Sealed> TYPE = new Type<>(JaymosKitchen.id("interact_sealed"));
		public static final StreamCodec<FriendlyByteBuf, Sealed> CODEC = StreamCodec.of((buf, p) -> {
			buf.writeBlockPos(p.pos);
			buf.writeBoolean(p.sealed);
		}, buf -> new Sealed(buf.readBlockPos(), buf.readBoolean()));

		@Override
		public Type<Sealed> type() {
			return TYPE;
		}
	}

	/** Client: which containers the server said are sealed loot (cleared when the level changes). */
	public static final Map<BlockPos, Boolean> SEALED = new HashMap<>();

	private Interact() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Use.TYPE, Use.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Peek.TYPE, Peek.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Sealed.TYPE, Sealed.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Use.TYPE, (payload, context) -> use(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (payload, context) -> hold(context.player(), payload.entity()));
		ServerPlayNetworking.registerGlobalReceiver(Peek.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			BlockPos pos = payload.pos();
			if (Loaded.made(player.level(), pos) && player.isWithinBlockInteractionRange(pos, REACH_SLACK * 3.0)) {
				ServerPlayNetworking.send(player, new Sealed(pos, sealed(player.level().getBlockEntity(pos))));
			}
		});
	}

	// ---- what the key would do ---------------------------------------------------------------------------------------

	/** The prompt for {@code target} (a lang key or text), or null if the key does nothing to it. Both sides. */
	@SuppressWarnings("unchecked")
	public static @Nullable String label(Player player, Entity target) {
		if (target == player || !target.isAlive() && !(target instanceof CorpseEntity) || target.isRemoved()) {
			return null;
		}
		for (Object[] provider : providers()) {
			if (provider.length > 0 && provider[0] instanceof BiFunction<?, ?, ?> f) {
				try {
					String label = ((BiFunction<Player, Entity, String>) f).apply(player, target);
					if (label != null) {
						return label;
					}
				} catch (RuntimeException e) {
					// (another mod's words failed: go on without them)
				}
			}
		}
		if (target instanceof CorpseEntity corpse) {
			String verb = corpse.keyLabel(player);
			return verb == null ? null : PREFIX + verb;
		}
		if (target instanceof ItemEntity) {
			return PREFIX + "pick_up";
		}
		if (target instanceof com.jaymoskitchen.corpse.Gib gib && gib.hasSpine()) {
			// a head torn off with its spine: the spine pulled off for a bone (Gib#interact)
			return PREFIX + "pull_spine";
		}
		if (target instanceof AbstractVillager villager && !villager.isBaby()) {
			return PREFIX + "trade";
		}
		if (target instanceof AbstractHorse horse && horse.isTamed() && !horse.isBaby() && !horse.isVehicle()
			|| (target instanceof AbstractBoat || target instanceof AbstractMinecart) && target.getPassengers().isEmpty()) {
			return PREFIX + "ride";
		}
		return null;
	}

	/** The prompt for the block at {@code pos}, or null. {@code sealed}: a loot container nobody opened. Both sides. */
	@SuppressWarnings("unchecked")
	public static @Nullable String label(Player player, Level level, BlockPos pos, BlockState state, boolean sealed) {
		if (state.isAir()) {
			return null;
		}
		for (Object[] provider : providers()) {
			if (provider.length > 2 && provider[2] instanceof BiFunction<?, ?, ?> f) {
				try {
					String label = ((BiFunction<Player, BlockPos, String>) f).apply(player, pos);
					if (label != null) {
						return label;
					}
				} catch (RuntimeException e) {
					// (another mod's words failed)
				}
			}
		}
		Block block = state.getBlock();
		if (candle(state)) {
			return PREFIX + (state.getValue(BlockStateProperties.LIT) ? "snuff" : "light");
		}
		if (lantern(state)) {
			return PREFIX + "pick_up";
		}
		if (block instanceof DoorBlock || block instanceof TrapDoorBlock || block instanceof FenceGateBlock) {
			if (state.is(net.minecraft.world.level.block.Blocks.IRON_DOOR) || state.is(net.minecraft.world.level.block.Blocks.IRON_TRAPDOOR)) {
				return null;
			}
			return PREFIX + (state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN) ? "close" : "open");
		}
		if (block instanceof LeverBlock) {
			return PREFIX + "pull";
		}
		if (block instanceof ButtonBlock) {
			return PREFIX + "press";
		}
		if (block instanceof BedBlock) {
			return PREFIX + "sleep";
		}
		if (block instanceof BellBlock) {
			return PREFIX + "ring";
		}
		if (state.is(CFB_OVENS)) {
			return PREFIX + "bake";
		}
		String verb = VERBS.get(BuiltInRegistries.BLOCK.getKey(block).toString());
		if (verb != null) {
			return PREFIX + verb;
		}
		BlockEntity entity = level.getBlockEntity(pos);
		if (entity instanceof Container || entity instanceof MenuProvider) {
			return PREFIX + (sealed ? "search" : "open");
		}
		return state.getMenuProvider(level, pos) != null ? PREFIX + "use" : null;
	}

	/** A candle, a campfire, or a block tagged as one, with a lit state. */
	public static boolean candle(BlockState state) {
		return state.hasProperty(BlockStateProperties.LIT) && (state.getBlock() instanceof AbstractCandleBlock || state.getBlock() instanceof CampfireBlock
			|| state.is(CANDLES) || BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("candle"));
	}

	/** A lantern of any kind (vanilla's, the copper ones, any mod's lantern block or block whose item is a lantern). */
	public static boolean lantern(BlockState state) {
		return state.getBlock() instanceof LanternBlock || state.getBlock().asItem().getDefaultInstance().is(LANTERNS);
	}

	/** A container whose loot hasn't been rolled yet: nobody has opened it. Server. */
	static boolean sealed(@Nullable BlockEntity entity) {
		return entity instanceof RandomizableContainer loot && loot.getLootTable() != null;
	}

	private static Object[][] providers() {
		var share = FabricLoader.getInstance().getObjectShare();
		Object[][] out = new Object[PROVIDERS.length][];
		int n = 0;
		for (String key : PROVIDERS) {
			if (share.get(key) instanceof Object[] provider) {
				out[n++] = provider;
			}
		}
		return n == out.length ? out : java.util.Arrays.copyOf(out, n);
	}

	// ---- doing it ----------------------------------------------------------------------------------------------------

	@SuppressWarnings("unchecked")
	private static void use(ServerPlayer player, Use use) {
		if (!player.isAlive() || player.isSpectator() || player.isSleeping()) {
			return;
		}
		ServerLevel level = player.level();
		if (use.entity() >= 0) {
			Entity target = level.getEntity(use.entity());
			String label = target == null ? null : label(player, target);
			if (label == null || !player.isWithinEntityInteractionRange(target, REACH_SLACK) || !use.expect().isEmpty() && !use.expect().equals(label)) {
				return;
			}
			for (Object[] provider : providers()) {
				if (provider.length > 1 && provider[1] instanceof BiPredicate<?, ?> act) {
					try {
						if (((BiPredicate<Player, Entity>) act).test(player, target)) {
							return;
						}
					} catch (RuntimeException e) {
						JaymosKitchen.LOGGER.warn("Another mod's interact key action failed", e);
					}
				}
			}
			entity(player, level, target);
			return;
		}
		BlockPos pos = use.pos();
		Vec3 off = use.at().subtract(Vec3.atCenterOf(pos));
		if (!Loaded.made(level, pos) || !player.isWithinBlockInteractionRange(pos, REACH_SLACK) || Math.abs(off.x()) > 1.0001
			|| Math.abs(off.y()) > 1.0001 || Math.abs(off.z()) > 1.0001 || level.getServer().isUnderSpawnProtection(level, pos, player)) {
			return;
		}
		BlockState state = level.getBlockState(pos);
		String label = label(player, level, pos, state, sealed(level.getBlockEntity(pos)));
		if (label == null || !use.expect().isEmpty() && !use.expect().equals(label)) {
			return;
		}
		for (Object[] provider : providers()) {
			if (provider.length > 3 && provider[3] instanceof BiPredicate<?, ?> act) {
				try {
					if (((BiPredicate<Player, BlockPos>) act).test(player, pos)) {
						return;
					}
				} catch (RuntimeException e) {
					JaymosKitchen.LOGGER.warn("Another mod's interact key action failed", e);
				}
			}
		}
		BlockHitResult hit = new BlockHitResult(use.at(), use.face(), pos, false);
		if (candle(state)) {
			candle(player, level, pos, state);
		} else if (lantern(state)) {
			takeLantern(player, level, pos, state);
		} else {
			emptyHanded(player, () -> player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit));
			player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		}
	}

	/** The key still held on entity {@code id}: a provider's entity hold goes on with what the press began. */
	@SuppressWarnings("unchecked")
	private static void hold(ServerPlayer player, int id) {
		if (!player.isAlive() || player.isSpectator() || player.isSleeping()) {
			return;
		}
		Entity target = player.level().getEntity(id);
		if (target == null || !target.isAlive() || !player.isWithinEntityInteractionRange(target, REACH_SLACK)) {
			return;
		}
		for (Object[] provider : providers()) {
			if (provider.length > 4 && provider[4] instanceof BiPredicate<?, ?> act) {
				try {
					if (((BiPredicate<Player, Entity>) act).test(player, target)) {
						return;
					}
				} catch (RuntimeException e) {
					JaymosKitchen.LOGGER.warn("Another mod's interact key hold failed", e);
				}
			}
		}
	}

	private static void entity(ServerPlayer player, ServerLevel level, Entity target) {
		if (target instanceof CorpseEntity corpse) {
			corpse.keyUse(player);
			return;
		}
		if (target instanceof ItemEntity item) {
			ItemStack stack = item.getItem().copy();
			int before = stack.getCount();
			player.getInventory().add(stack);
			if (stack.getCount() == before) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.interact.full"));
				return;
			}
			if (stack.isEmpty()) {
				item.discard();
			} else {
				item.setItem(stack);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2F,
				(player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 1.4F + 2.0F);
			player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			return;
		}
		emptyHanded(player, () -> {
			InteractionResult result = UseEntityCallback.EVENT.invoker().interact(player, level, InteractionHand.MAIN_HAND, target, null);
			if (result == InteractionResult.PASS) {
				player.interactOn(target, InteractionHand.MAIN_HAND, target.position().add(0.0, target.getBbHeight() * 0.5, 0.0));
			}
		});
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
	}

	/**
	 * Runs {@code use} as if the hand were empty and the player stood up (as a right-click of an empty hand would go),
	 * whatever they hold; what was in hand comes back after, and anything the use put in the hand goes into the pack.
	 */
	public static void emptyHanded(ServerPlayer player, Runnable use) {
		ItemStack held = player.getMainHandItem();
		boolean sneaking = player.isShiftKeyDown();
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		player.setShiftKeyDown(false);
		try {
			use.run();
		} finally {
			player.setShiftKeyDown(sneaking);
			ItemStack now = player.getMainHandItem();
			player.setItemInHand(InteractionHand.MAIN_HAND, held);
			if (!now.isEmpty()) {
				player.getInventory().placeItemBackInInventory(now, Prediction.SERVER_ONLY);
			}
		}
	}

	/** Lit: snuffed. Unlit: lit, with a flame from the pack (or one you make yourself). */
	private static void candle(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
		if (state.getValue(BlockStateProperties.LIT)) {
			level.setBlock(pos, state.setValue(BlockStateProperties.LIT, false), Block.UPDATE_ALL);
			level.playSound(null, pos, state.getBlock() instanceof CampfireBlock ? SoundEvents.GENERIC_EXTINGUISH_FIRE : SoundEvents.CANDLE_EXTINGUISH,
				SoundSource.BLOCKS, 1.0F, 1.0F);
			level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
			player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			return;
		}
		if (state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.interact.wet"));
			return;
		}
		if (!conjuresFire(player)) {
			ItemStack flame = flame(player);
			if (flame == null) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.interact.no_flame"));
				return;
			}
			if (flame.is(Items.FLINT_AND_STEEL) && !player.hasInfiniteMaterials()) {
				flame.hurtAndBreak(1, level, player, item -> {
				});
			}
		}
		level.setBlock(pos, state.setValue(BlockStateProperties.LIT, true), Block.UPDATE_ALL);
		level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.4F + 0.8F);
		level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
	}

	/** Whether {@code player} makes fire without a flame (Jaymo's Powers says who: {@link #CONJURES_FIRE}). */
	@SuppressWarnings("unchecked")
	public static boolean conjuresFire(Player player) {
		try {
			return FabricLoader.getInstance().getObjectShare().get(CONJURES_FIRE) instanceof Predicate<?> f && ((Predicate<Player>) f).test(player);
		} catch (RuntimeException e) {
			return false;
		}
	}

	/** A flame in the pack: flint and steel first (it wears), then a fire charge, then a torch; null if none. */
	public static @Nullable ItemStack flame(Player player) {
		ItemStack charge = null, torch = null;
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack stack = inventory.getItem(i);
			if (stack.is(Items.FLINT_AND_STEEL)) {
				return stack;
			}
			if (charge == null && stack.is(Items.FIRE_CHARGE)) {
				charge = stack;
			}
			if (torch == null && (stack.is(Items.TORCH) || stack.is(Items.SOUL_TORCH) || stack.is(Items.COPPER_TORCH))) {
				torch = stack;
			}
		}
		return charge != null ? charge : torch;
	}

	/** A lantern taken straight into the pack (dropped at your feet if it's full), as breaking it would allow. */
	public static boolean takeLantern(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state) {
		if (!player.mayBuild() || !level.mayInteract(player, pos) || player.blockActionRestricted(level, pos, player.gameMode())) {
			return false;
		}
		BlockEntity entity = level.getBlockEntity(pos);
		if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, entity)) {
			PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(level, player, pos, state, entity);
			return false;
		}
		ItemStack stack = new ItemStack(state.getBlock().asItem());
		level.setBlock(pos, state.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
		level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(player, state));
		level.playSound(null, pos, state.getSoundType().getBreakSound(), SoundSource.BLOCKS, 0.8F, 1.1F);
		PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(level, player, pos, state, entity);
		if (!player.hasInfiniteMaterials() && !stack.isEmpty()) {
			player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		}
		player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return true;
	}
}
