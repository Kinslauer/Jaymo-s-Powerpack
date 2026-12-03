package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Octo Core's work (Andy's picks from Adventurer's Harness, a clean-room remake: "the octorig should get mechanics
 * from these"). The arms dig for you with a tool you give them, set torches as you go, and burn fuel for charge.
 * <ul>
 * <li><b>The hold</b> ({@link #HOLD}, Rig menu "Core Hold"): the Core keeps its own small store: a tool slot, a weapon
 * slot, twelve block slots for building, and four fuel slots ({@link RigOctoHoldMenu}). It stays on the Core item, so it
 * goes wherever the Core goes.</li>
 * <li><b>Work Arms</b> ({@link RigOcto#WORK}, a switch): while it's on and the arms are out, left click a block and the
 * nearest free arm drills it out with the hold's tool, at that tool's speed and tier (an arm holding a stone pick won't
 * touch what a stone pick can't take), enchantments and all; hold left click and drag to mark a box, and when you let go
 * all four dig it out together, the top first (client RigOctoWorkClient). Without a tool they won't dig. What they dig
 * goes straight into your pack, at your feet when it's full. Each block costs a little charge and wears the tool. On the
 * Arm Walk the lower pair holds you and only the upper pair digs; with R or G holding something, only the lower pair.</li>
 * <li><b>Torch-setter</b>: while they're at work, wherever it's gone dark round you an upper arm sets a torch from your
 * pack on the nearest wall (or the floor).</li>
 * <li><b>Arm Build</b> ({@link RigOctoShapes}; Rig menu, one entry a shape: plane, hollow plane, circle, ring, stairs):
 * with a shape picked and the arms out, right click marks its first point (the space by the face you click), a spark
 * outline of it follows where you aim, and a second right click sets it; the free arms lay it, bottom first, from the
 * hold's blocks (stairs climb the way you dragged, stair blocks facing up the flight). Sneak + right click lets the
 * first point go. Picking the same shape again puts the arms back to plain right clicks (client RigOctoWorkClient).</li>
 * <li><b>Fuel</b>: right click the Core with coal, charcoal, a blaze rod, a lava bucket or any other furnace fuel on the
 * cursor and it goes into the hold's fuel slots; while the Core is worn, the furnace in its spine burns them into charge
 * as room opens up for it (a coal is about 80 blocks dug). A lava bucket gives its bucket back.</li>
 * <li><b>Pressure tank</b> ({@link RigOctoTank}): the hold's last slot (or right click the Core with one on the cursor).
 * Its air is spent before the charge, and a bellows pumps it full.</li>
 * </ul>
 */
public final class RigOctoWork {
	// ---- tuning ----
	/** The hold's slots: the tool, the weapon, the blocks, the fuel, the pressure tank ({@link RigOctoTank}). */
	public static final int TOOL = 0, WEAPON = 1, BLOCKS = 2, BLOCK_SLOTS = 12, FUEL = BLOCKS + BLOCK_SLOTS, FUEL_SLOTS = 4, TANK = FUEL + FUEL_SLOTS,
		SIZE = TANK + 1;
	/** How far from your eyes the arms dig (blocks, to the block's middle). */
	public static final double DIG_REACH = 7.0;
	/**
	 * Forge grades (Andy's pick E1; the grade is the Core's Rig Forge tier, {@link RigOcto#grade}): each grade past the
	 * first adds {@code GRADE_REACH} to how far the arms dig and build, {@code GRADE_SIDE} to the biggest box's side and
	 * {@code GRADE_BOX} to its blocks, and digs {@code GRADE_SPEED} faster. (It also adds charge held, Rig#maxCharge, and
	 * at the top grade a fifth and sixth arm, {@link RigOcto#arms}.)
	 */
	public static final double GRADE_REACH = 1.0;
	public static final int GRADE_SIDE = 1, GRADE_BOX = 32;
	static final float GRADE_SPEED = 0.15F;
	/** The biggest box they'll take on at once: blocks a side, blocks in all; and how many can wait in line. */
	public static final int MAX_SIDE = 5, MAX_BOX = 64, MAX_QUEUE = 256;
	/** Charge each block costs to dig, and to lay. */
	static final int DIG_COST = 2, BUILD_COST = 1;
	/** How far from your eyes the arms lay blocks (blocks, to the block's middle), and how long each takes (ticks). */
	public static final double BUILD_REACH = 9.0;
	static final int PLACE_TICKS = 5;
	/** The fewest ticks a block takes, however fast the tool (the arms are machinery, not magic). */
	static final int MIN_DIG_TICKS = 3;
	/** How often a digging claw knocks (ticks), and how long after the last block the arms count as at work (ticks). */
	static final int KNOCK_EVERY = 4, WORK_LINGER = 100;
	/** Torch-setter: dark enough (light level at or under), how often it looks (ticks), how far round your head it sets one (blocks). */
	static final int TORCH_DARK = 7, TORCH_EVERY = 20, TORCH_REACH = 2;
	/** How often the spine's furnace takes a fuel (ticks). */
	static final int BURN_EVERY = 20;
	/** Charge from fuel: a coal or charcoal, a block of coal, a blaze rod, a lava bucket, a stick; anything else that burns. */
	static final int COAL_CHARGE = 160, COAL_BLOCK_CHARGE = 1440, BLAZE_CHARGE = 240, LAVA_CHARGE = 1000, KELP_CHARGE = 200, STICK_CHARGE = 10,
		OTHER_CHARGE = 30;

	/** On an Octo Core: its hold ({@link #SIZE} slots). */
	public static DataComponentType<ItemContainerContents> HOLD_CONTENTS;
	public static MenuType<RigOctoHoldMenu> MENU;

	/** Which block each arm is digging, synced to everyone so the claws are drawn on it (client RigOctoClient). */
	public static final AttachmentType<Digs> DIGS = AttachmentRegistry.create(JaymosPowers.id("rig_octo_digs"),
		builder -> builder.syncWith(Digs.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** The shape Arm Build is set to ({@link RigOctoShapes}), synced so the wearer's client marks points for it; none when unset. */
	public static final AttachmentType<Integer> SHAPE = AttachmentRegistry.create(JaymosPowers.id("rig_octo_shape"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Each arm's block (packed {@link BlockPos#asLong}), or {@link #NONE}. */
	public record Digs(List<Long> at) {
		public static final long NONE = Long.MAX_VALUE;
		static final StreamCodec<io.netty.buffer.ByteBuf, Digs> STREAM_CODEC = ByteBufCodecs.LONG.apply(ByteBufCodecs.list(RigOcto.MAX_ARMS))
			.map(Digs::new, Digs::at);

		/** Arm {@code i}'s block, or null. */
		public @Nullable BlockPos arm(int i) {
			long at = i < this.at.size() ? this.at.get(i) : NONE;
			return at == NONE ? null : BlockPos.of(at);
		}
	}

	/** Client to server: dig the box between these two blocks (one block when they're the same). */
	public record Dig(BlockPos from, BlockPos to) implements CustomPacketPayload {
		public static final Type<Dig> TYPE = new Type<>(JaymosPowers.id("rig_octo_dig"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Dig> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Dig::from, BlockPos.STREAM_CODEC,
			Dig::to, Dig::new);

		@Override
		public Type<Dig> type() {
			return TYPE;
		}
	}

	/** Client to server: build {@code shape} through these two points. */
	public record Build(int shape, BlockPos a, BlockPos b) implements CustomPacketPayload {
		public static final Type<Build> TYPE = new Type<>(JaymosPowers.id("rig_octo_build"));
		public static final StreamCodec<io.netty.buffer.ByteBuf, Build> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Build::shape,
			BlockPos.STREAM_CODEC, Build::a, BlockPos.STREAM_CODEC, Build::b, Build::new);

		@Override
		public Type<Build> type() {
			return TYPE;
		}
	}

	/** A block waiting to be laid, and which way a stair block there faces (null: as it comes). */
	private record Placing(BlockPos pos, @Nullable Direction facing) {
	}

	/** One wearer's work: the blocks waiting to be dug and to be laid, and each arm's block and how long it has left. */
	private static final class Job {
		final ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		final ArrayDeque<Placing> places = new ArrayDeque<>();
		final BlockPos[] at = new BlockPos[RigOcto.MAX_ARMS];
		final boolean[] placing = new boolean[RigOcto.MAX_ARMS];
		final Direction[] facing = new Direction[RigOcto.MAX_ARMS];
		final int[] left = new int[RigOcto.MAX_ARMS], total = new int[RigOcto.MAX_ARMS], stage = new int[RigOcto.MAX_ARMS];
		long lastWork;
		long lastTorch;
	}

	private static final Map<UUID, Job> JOBS = new HashMap<>();

	private RigOctoWork() {
	}

	static void init() {
		HOLD_CONTENTS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("rig_octo_hold"),
			DataComponentType.<ItemContainerContents>builder().persistent(ItemContainerContents.CODEC).networkSynchronized(ItemContainerContents.STREAM_CODEC)
				.cacheEncoding().build());
		MENU = Registry.register(BuiltInRegistries.MENU, JaymosPowers.id("rig_octo_hold"), new MenuType<>(RigOctoHoldMenu::new, FeatureFlags.VANILLA_SET));
		PayloadTypeRegistry.serverboundPlay().register(Dig.TYPE, Dig.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Dig.TYPE, (payload, context) -> order(context.player(), payload.from(), payload.to()));
		PayloadTypeRegistry.serverboundPlay().register(Build.TYPE, Build.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Build.TYPE, (payload, context) -> build(context.player(), payload.shape(), payload.a(), payload.b()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> JOBS.clear());
	}

	// ---- the hold ---------------------------------------------------------------------------------------------------------

	/** A copy of {@code core}'s hold, {@link #SIZE} slots. */
	public static NonNullList<ItemStack> hold(ItemStack core) {
		NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
		if (HOLD_CONTENTS != null && !core.isEmpty()) {
			core.getOrDefault(HOLD_CONTENTS, ItemContainerContents.EMPTY).copyInto(items);
		}
		return items;
	}

	/** Puts {@code items} back as {@code core}'s hold. */
	public static void setHold(ItemStack core, List<ItemStack> items) {
		if (!core.isEmpty()) {
			core.set(HOLD_CONTENTS, ItemContainerContents.fromItems(items));
		}
	}

	/**
	 * What {@code player}'s arms work from: the worn Octo Core, else a steam work harness on the back ({@link SteamHarness},
	 * two arms that only dig and build, paid in steam), else empty.
	 */
	public static ItemStack rig(Player player) {
		ItemStack core = Rig.core(player);
		return RigOcto.is(core) ? core : SteamHarness.worn(player);
	}

	/** Whether the arms at work are a steam harness's, not an Octo Core's. */
	static boolean harness(Player player) {
		return SteamHarness.in(player);
	}

	/** Whether {@code player}'s arms are out to work and build: the Octo Core's arms out, or the harness's switched on (both sides). */
	public static boolean active(Player player) {
		return RigOcto.out(player) || SteamHarness.working(player);
	}

	/** How far from {@code player}'s eyes their arms dig, at their Core's grade (blocks). */
	public static double digReach(Player player) {
		return harness(player) ? SteamHarness.DIG_REACH : DIG_REACH + GRADE_REACH * (RigOcto.grade(player) - 1);
	}

	/** How far from {@code player}'s eyes their arms build, at their Core's grade (blocks). */
	public static double buildReach(Player player) {
		return harness(player) ? SteamHarness.BUILD_REACH : BUILD_REACH + GRADE_REACH * (RigOcto.grade(player) - 1);
	}

	/** The biggest box {@code player}'s arms take on at once: blocks a side, at their Core's grade. */
	public static int maxSide(Player player) {
		return harness(player) ? SteamHarness.MAX_SIDE : MAX_SIDE + GRADE_SIDE * (RigOcto.grade(player) - 1);
	}

	/** The biggest box {@code player}'s arms take on at once: blocks in all, at their Core's grade. */
	public static int maxBox(Player player) {
		return harness(player) ? SteamHarness.MAX_BOX : MAX_BOX + GRADE_BOX * (RigOcto.grade(player) - 1);
	}

	/** Pays for a block dug or laid: the Core's charge, or the harness's steam. False (and the arms stop) when it can't. */
	private static boolean pay(ServerPlayer player, boolean dig) {
		if (harness(player)) {
			return SteamHarness.spend(player, dig ? SteamHarness.DIG_STEAM : SteamHarness.BUILD_STEAM);
		}
		return RigOcto.pay(player, dig ? DIG_COST : BUILD_COST);
	}

	/** What the tool slot takes: anything that mines (it carries a tool's rules). */
	public static boolean isTool(ItemStack stack) {
		return stack.has(DataComponents.TOOL);
	}

	/** What the weapon slot takes: anything made to hit with, or a shield. */
	public static boolean isWeapon(ItemStack stack) {
		return stack.has(DataComponents.WEAPON) || stack.is(Items.SHIELD) || stack.has(DataComponents.BLOCKS_ATTACKS);
	}

	/** What the block slots take: blocks. */
	public static boolean isBlock(ItemStack stack) {
		return stack.getItem() instanceof BlockItem;
	}

	/** What the tank slot takes: a pressure tank ({@link RigOctoTank}). */
	public static boolean isTank(ItemStack stack) {
		return RigOctoTank.isTank(stack);
	}

	/**
	 * Right click on the Core with a pressure tank on the cursor: it's fitted into the hold's tank slot if that's empty.
	 * True when it went in.
	 */
	public static boolean fitTank(ItemStack core, ItemStack tank) {
		if (!RigOcto.is(core) || !isTank(tank)) {
			return false;
		}
		NonNullList<ItemStack> items = hold(core);
		if (!items.get(TANK).isEmpty()) {
			return false;
		}
		items.set(TANK, tank.split(1));
		setHold(core, items);
		return true;
	}

	/** What the fuel slots take: anything a furnace burns. */
	public static boolean isFuel(ItemStack stack) {
		return stack.has(DataComponents.COOKING_FUEL);
	}

	/** How much charge one of {@code fuel} burns into. */
	static int fuelCharge(ItemStack fuel) {
		if (fuel.is(Items.COAL) || fuel.is(Items.CHARCOAL)) {
			return COAL_CHARGE;
		}
		if (fuel.is(Items.COAL_BLOCK)) {
			return COAL_BLOCK_CHARGE;
		}
		if (fuel.is(Items.BLAZE_ROD)) {
			return BLAZE_CHARGE;
		}
		if (fuel.is(Items.LAVA_BUCKET)) {
			return LAVA_CHARGE;
		}
		if (fuel.is(Items.DRIED_KELP_BLOCK)) {
			return KELP_CHARGE;
		}
		if (fuel.is(Items.STICK)) {
			return STICK_CHARGE;
		}
		return OTHER_CHARGE;
	}

	/**
	 * Right click on the Core with fuel on the cursor: as much of it as fits goes into the hold's fuel slots. True when any
	 * went in (or the cursor held fuel at all, so the click isn't taken as a swap).
	 */
	public static boolean loadFuel(ItemStack core, ItemStack fuel) {
		if (!RigOcto.is(core) && !SteamHarness.is(core) || fuel.isEmpty() || !isFuel(fuel)) {
			return false;
		}
		NonNullList<ItemStack> items = hold(core);
		boolean moved = false;
		for (int i = FUEL; i < FUEL + FUEL_SLOTS && !fuel.isEmpty(); i++) {
			ItemStack there = items.get(i);
			if (there.isEmpty()) {
				items.set(i, fuel.split(fuel.getMaxStackSize()));
				moved = true;
			} else if (ItemStack.isSameItemSameComponents(there, fuel) && there.getCount() < there.getMaxStackSize()) {
				int room = there.getMaxStackSize() - there.getCount();
				there.grow(fuel.split(room).getCount());
				moved = true;
			}
		}
		if (moved) {
			setHold(core, items);
		}
		return true;
	}

	/** Opens the worn Core's hold (Rig menu, "Core Hold"). */
	static void openHold(ServerPlayer player) {
		player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new RigOctoHoldMenu(id, inventory, player),
			Component.translatable("gui.jaymospowers.rig_octo_hold")));
	}

	// ---- work arms --------------------------------------------------------------------------------------------------------

	/** Whether the Work Arms switch is on with the arms out, or a steam harness's arms are out (both sides). */
	public static boolean working(Player player) {
		return RigOcto.out(player) && RigOcto.has(player, RigOcto.WORKING) || SteamHarness.working(player);
	}

	/** The switch, from the Rig menu. */
	static void toggle(ServerPlayer player) {
		boolean on = !working(player);
		RigOcto.flag(player, RigOcto.WORKING, on);
		if (!on) {
			stop(player);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_EXTEND, SoundSource.PLAYERS, 0.5F, on ? 1.5F : 0.8F);
		player.sendOverlayMessage(Component.translatable(on ? "message.jaymospowers.rig_octo.work_on" : "message.jaymospowers.rig_octo.work_off")
			.withStyle(ChatFormatting.AQUA));
		if (on && !isTool(hold(rig(player)).get(TOOL))) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.no_tool").withStyle(ChatFormatting.GRAY));
		}
	}

	/** A dig order from the client: the box between {@code from} and {@code to}, top first, nearest first on each layer. */
	static void order(ServerPlayer player, BlockPos from, BlockPos to) {
		if (!working(player)) {
			return;
		}
		ItemStack tool = hold(rig(player)).get(TOOL);
		if (!isTool(tool)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.no_tool").withStyle(ChatFormatting.GRAY));
			return;
		}
		// never bigger than the arms take on at once, however far the drag went
		int minX = Math.min(from.getX(), to.getX()), minY = Math.min(from.getY(), to.getY()), minZ = Math.min(from.getZ(), to.getZ());
		int side = maxSide(player);
		int maxX = Math.min(Math.max(from.getX(), to.getX()), minX + side - 1), maxY = Math.min(Math.max(from.getY(), to.getY()), minY + side - 1),
			maxZ = Math.min(Math.max(from.getZ(), to.getZ()), minZ + side - 1);
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		double digReach = digReach(player);
		List<BlockPos> box = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(minX, minY, minZ, maxX, maxY, maxZ)) {
			if (eye.distanceToSqr(Vec3.atCenterOf(pos)) <= digReach * digReach && diggable(player, level, pos, level.getBlockState(pos), tool)) {
				box.add(pos.immutable());
			}
		}
		box.sort(Comparator.<BlockPos>comparingInt(p -> -p.getY()).thenComparingDouble(p -> eye.distanceToSqr(Vec3.atCenterOf(p))));
		if (box.size() > maxBox(player)) {
			box = box.subList(0, maxBox(player));
		}
		if (box.isEmpty()) {
			return;
		}
		Job job = JOBS.computeIfAbsent(player.getUUID(), id -> new Job());
		for (BlockPos pos : box) {
			if (job.queue.size() >= MAX_QUEUE) {
				break;
			}
			if (!job.queue.contains(pos) && !digging(job, pos)) {
				job.queue.add(pos);
			}
		}
		job.lastWork = level.getGameTime();
	}

	private static boolean digging(Job job, BlockPos pos) {
		for (BlockPos at : job.at) {
			if (pos.equals(at)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the arms will dig this block with {@code tool}: something there that breaks, that the tool can take (its tier
	 * and kind: nothing it would break for no drop), and that you may break here.
	 */
	static boolean diggable(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state, ItemStack tool) {
		if (state.isAir() || state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
			return false;
		}
		float hardness = state.getDestroySpeed(level, pos);
		if (hardness < 0.0F) {
			return false;
		}
		if (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state)) {
			return false;
		}
		return player.mayBuild() && level.mayInteract(player, pos) && !player.blockActionRestricted(level, pos, player.gameMode());
	}

	/** How many ticks {@code tool} takes over this block in the arms: the tool's own speed, Efficiency included. */
	static int digTicks(ServerLevel level, BlockPos pos, BlockState state, ItemStack tool) {
		float hardness = state.getDestroySpeed(level, pos);
		if (hardness <= 0.0F) {
			return MIN_DIG_TICKS;
		}
		float speed = tool.getDestroySpeed(state);
		if (speed > 1.0F) {
			int efficiency = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(Enchantments.EFFICIENCY)
				.map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, tool)).orElse(0);
			if (efficiency > 0) {
				speed += efficiency * efficiency + 1;
			}
		}
		float perTick = speed / hardness / 30.0F;
		return Math.max(MIN_DIG_TICKS, Mth.ceil(1.0F / perTick));
	}

	/** Which arms may dig now: the lower pair holds you on the Arm Walk, the upper pair is busy holding what R, G or the grab took. */
	private static boolean armFree(ServerPlayer player, int arm) {
		if (harness(player)) {
			// a steam harness has the upper pair alone
			return arm < SteamHarness.ARMS;
		}
		if (arm >= 4) {
			// the top grade's middle pair: there only to work, and only on that grade
			return arm < RigOcto.arms(player);
		}
		boolean upper = arm < 2;
		if (RigOcto.walking(player)) {
			return upper && !RigOcto.busyUpper(player);
		}
		return !upper || !RigOcto.busyUpper(player);
	}

	static void tick(ServerPlayer player) {
		UUID id = player.getUUID();
		Job job = JOBS.get(id);
		if (!active(player) || !player.isAlive()) {
			if (job != null || player.getAttached(DIGS) != null) {
				stop(player);
			}
			if (player.getAttached(SHAPE) != null && !RigOcto.wears(player) && !SteamHarness.working(player)) {
				player.removeAttached(SHAPE);
			}
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (player.containerMenu instanceof RigOctoHoldMenu) {
			// the hold is open: the arms wait while you rearrange it
			return;
		}
		if (working(player) && now % BURN_EVERY == 0) {
			burnFuel(player);
		}
		if (job == null) {
			return;
		}
		boolean digOn = working(player);
		if (!digOn && !job.queue.isEmpty()) {
			// the Work Arms switch went off: the digging line is dropped (what's being laid goes on)
			job.queue.clear();
		}
		ItemStack core = rig(player);
		NonNullList<ItemStack> items = hold(core);
		ItemStack tool = items.get(TOOL);
		boolean changed = false;
		boolean any = false;
		Vec3 eye = player.getEyePosition();
		for (int arm = 0; arm < RigOcto.MAX_ARMS; arm++) {
			BlockPos at = job.at[arm];
			if (at != null) {
				boolean place = job.placing[arm];
				double reach = (place ? buildReach(player) : digReach(player)) + 1.0;
				if (!armFree(player, arm) || eye.distanceToSqr(Vec3.atCenterOf(at)) > reach * reach || !place && (!digOn || !isTool(tool))) {
					// pulled away, out of reach, switched off or out of a tool: it goes back in its line
					release(player, job, arm);
					if (place) {
						job.places.addFirst(new Placing(at, job.facing[arm]));
					} else if (digOn) {
						job.queue.addFirst(at);
					}
					changed = true;
					at = null;
				}
			}
			if (at == null) {
				if (!armFree(player, arm)) {
					continue;
				}
				BlockPos next = digOn && isTool(tool) ? next(player, level, job, tool, eye) : null;
				if (next != null) {
					if (!pay(player, true)) {
						stop(player);
						return;
					}
					job.at[arm] = next;
					job.placing[arm] = false;
					float speed = harness(player) ? SteamHarness.DIG_SPEED : 1.0F + GRADE_SPEED * (RigOcto.grade(player) - 1);
					job.total[arm] = job.left[arm] = Math.max(MIN_DIG_TICKS, Math.round(digTicks(level, next, level.getBlockState(next), tool) / speed));
					job.stage[arm] = -1;
				} else {
					Placing lay = nextPlace(player, level, job, items, eye);
					if (lay == null) {
						continue;
					}
					if (!pay(player, false)) {
						stop(player);
						return;
					}
					job.at[arm] = lay.pos();
					job.placing[arm] = true;
					job.facing[arm] = lay.facing();
					job.total[arm] = job.left[arm] = PLACE_TICKS;
				}
				changed = true;
				at = job.at[arm];
			}
			any = true;
			job.lastWork = now;
			if (job.placing[arm]) {
				if (--job.left[arm] > 0) {
					continue;
				}
				// laid
				job.at[arm] = null;
				changed = true;
				lay(player, level, at, job.facing[arm], items, core);
				continue;
			}
			BlockState state = level.getBlockState(at);
			if (--job.left[arm] > 0) {
				int stage = Mth.clamp((job.total[arm] - job.left[arm]) * 10 / job.total[arm], 0, 9);
				if (stage != job.stage[arm]) {
					job.stage[arm] = stage;
					level.destroyBlockProgress(breaker(player, arm), at, stage);
				}
				if ((now + arm) % KNOCK_EVERY == 0) {
					level.playSound(null, at, state.getSoundType().getHitSound(), SoundSource.PLAYERS, 0.5F, 0.8F);
				}
				continue;
			}
			// done: it comes out
			level.destroyBlockProgress(breaker(player, arm), at, -1);
			job.at[arm] = null;
			changed = true;
			if (diggable(player, level, at, state, tool)) {
				tool = breakOut(player, level, at, state, tool);
				items.set(TOOL, tool);
				setHold(core, items);
			}
		}
		if (changed) {
			sync(player, job);
		}
		if (!any && job.queue.isEmpty() && job.places.isEmpty() && now - job.lastWork > WORK_LINGER) {
			JOBS.remove(id);
			if (player.getAttached(DIGS) != null) {
				player.removeAttached(DIGS);
			}
			return;
		}
		if (digOn && !harness(player) && now - job.lastTorch >= TORCH_EVERY) {
			job.lastTorch = now;
			setTorch(player, level);
		}
	}

	// ---- arm build --------------------------------------------------------------------------------------------------------

	/** The shape Arm Build is set to, or 0 (both sides). */
	public static int shape(Player player) {
		Integer shape = player.getAttached(SHAPE);
		return shape == null || !active(player) ? 0 : shape;
	}

	/** A shape's Rig menu entry: picks it, or, picked again, puts Arm Build away. */
	static void pickShape(ServerPlayer player, int shape) {
		boolean off = shape(player) == shape;
		if (off) {
			player.removeAttached(SHAPE);
		} else {
			player.setAttached(SHAPE, shape);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PISTON_CONTRACT, SoundSource.PLAYERS, 0.5F, off ? 0.8F : 1.4F);
		player.sendOverlayMessage((off ? Component.translatable("message.jaymospowers.rig_octo.build_off")
			: Component.translatable("message.jaymospowers.rig_octo.build_on", Component.translatable("rig.jaymospowers.octo_shape." + shape)))
			.withStyle(ChatFormatting.AQUA));
		if (!off && firstBlock(hold(rig(player))) < 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.no_blocks").withStyle(ChatFormatting.GRAY));
		}
	}

	/** A build order from the client: the shape's blocks that are free to fill, in reach, and yours to build on, in line. */
	static void build(ServerPlayer player, int shape, BlockPos a, BlockPos b) {
		if (!RigOctoShapes.is(shape) || shape(player) != shape) {
			return;
		}
		if (firstBlock(hold(rig(player))) < 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.no_blocks").withStyle(ChatFormatting.GRAY));
			return;
		}
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Direction facing = shape == RigOctoShapes.STAIRS ? RigOctoShapes.climb(a, b) : null;
		Job job = JOBS.computeIfAbsent(player.getUUID(), id -> new Job());
		for (BlockPos pos : RigOctoShapes.blocks(shape, a, b)) {
			if (job.places.size() >= MAX_QUEUE) {
				break;
			}
			if (layable(player, level, pos, eye)) {
				job.places.add(new Placing(pos, facing));
			}
		}
		job.lastWork = level.getGameTime();
	}

	/** Whether a block may be laid at {@code pos}: free (air, grass, water and the like), in reach, and yours to build on. */
	private static boolean layable(ServerPlayer player, ServerLevel level, BlockPos pos, Vec3 eye) {
		double reach = buildReach(player);
		return eye.distanceToSqr(Vec3.atCenterOf(pos)) <= reach * reach && level.getBlockState(pos).canBeReplaced() && player.mayBuild()
			&& level.mayInteract(player, pos) && !player.blockActionRestricted(level, pos, player.gameMode()) && level.isInWorldBounds(pos);
	}

	/** The first block slot in the hold with a block in it, or -1. */
	static int firstBlock(List<ItemStack> items) {
		for (int i = BLOCKS; i < BLOCKS + BLOCK_SLOTS; i++) {
			if (isBlock(items.get(i))) {
				return i;
			}
		}
		return -1;
	}

	/** The next block in the building line still free to lay; the line is dropped once the hold runs out of blocks. */
	private static @Nullable Placing nextPlace(ServerPlayer player, ServerLevel level, Job job, List<ItemStack> items, Vec3 eye) {
		if (job.places.isEmpty()) {
			return null;
		}
		if (firstBlock(items) < 0) {
			job.places.clear();
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.no_blocks").withStyle(ChatFormatting.GRAY));
			return null;
		}
		while (!job.places.isEmpty()) {
			Placing next = job.places.pollFirst();
			if (layable(player, level, next.pos(), eye) && !laying(job, next.pos())) {
				return next;
			}
		}
		return null;
	}

	private static boolean laying(Job job, BlockPos pos) {
		for (int arm = 0; arm < RigOcto.MAX_ARMS; arm++) {
			if (job.placing[arm] && pos.equals(job.at[arm])) {
				return true;
			}
		}
		return false;
	}

	/** An arm lays a block from the hold at {@code pos}: a stair block faces up the flight; nothing is laid where it can't stand or someone stands. */
	private static void lay(ServerPlayer player, ServerLevel level, BlockPos pos, @Nullable Direction facing, NonNullList<ItemStack> items, ItemStack core) {
		int slot = firstBlock(items);
		if (slot < 0 || !level.getBlockState(pos).canBeReplaced()) {
			return;
		}
		ItemStack stack = items.get(slot);
		Block block = ((BlockItem)stack.getItem()).getBlock();
		BlockState state = block.defaultBlockState();
		if (facing != null && state.hasProperty(net.minecraft.world.level.block.StairBlock.FACING)) {
			state = state.setValue(net.minecraft.world.level.block.StairBlock.FACING, facing);
		}
		if (state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)) {
			state = state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, level.getFluidState(pos).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER));
		}
		if (!state.canSurvive(level, pos) || !level.isUnobstructed(state, pos, net.minecraft.world.phys.shapes.CollisionContext.empty())) {
			return;
		}
		if (!level.setBlock(pos, state, Block.UPDATE_ALL)) {
			return;
		}
		block.setPlacedBy(level, pos, state, player, stack);
		level.gameEvent(player, net.minecraft.world.level.gameevent.GameEvent.BLOCK_PLACE, pos);
		level.playSound(null, pos, state.getSoundType().getPlaceSound(), SoundSource.PLAYERS, 0.9F, 0.9F);
		player.awardStat(Stats.ITEM_USED.get(stack.getItem()));
		if (!player.isCreative()) {
			stack.shrink(1);
			setHold(core, items);
		}
	}

	/** The next block in line that's still there to dig and still in reach. */
	private static @Nullable BlockPos next(ServerPlayer player, ServerLevel level, Job job, ItemStack tool, Vec3 eye) {
		while (!job.queue.isEmpty()) {
			BlockPos pos = job.queue.pollFirst();
			double reach = digReach(player);
			if (eye.distanceToSqr(Vec3.atCenterOf(pos)) <= reach * reach && diggable(player, level, pos, level.getBlockState(pos), tool)) {
				return pos;
			}
		}
		return null;
	}

	/**
	 * Breaks {@code pos} as you would with {@code tool} in hand (its drops, Fortune and Silk Touch included, its wear, the
	 * block's experience, protection and break events), but what it drops goes into your pack. Returns the tool as it is
	 * after (empty if it broke).
	 */
	private static ItemStack breakOut(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state, ItemStack tool) {
		BlockEntity be = level.getBlockEntity(pos);
		if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, player, pos, state, be)) {
			PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(level, player, pos, state, be);
			return tool;
		}
		List<ItemStack> drops = player.preventsBlockDrops() ? List.of() : Block.getDrops(state, level, pos, be, player, tool);
		state.getBlock().playerWillDestroy(level, pos, state, player);
		if (!level.destroyBlock(pos, false, player, 512)) {
			return tool;
		}
		if (!player.preventsBlockDrops()) {
			state.spawnAfterBreak(level, pos, tool, true);
		}
		ItemStack worn = tool.copy();
		worn.mineBlock(level, state, pos, player);
		player.awardStat(Stats.BLOCK_MINED.get(state.getBlock()));
		PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(level, player, pos, state, be);
		for (ItemStack drop : drops) {
			if (!drop.isEmpty() && !player.getInventory().add(drop) && !drop.isEmpty()) {
				Block.popResource(level, player.blockPosition(), drop);
			}
		}
		return worn;
	}

	/** Every arm stops and the line is cleared. */
	static void stop(ServerPlayer player) {
		Job job = JOBS.remove(player.getUUID());
		if (job != null) {
			for (int arm = 0; arm < RigOcto.MAX_ARMS; arm++) {
				release(player, job, arm);
			}
		}
		if (player.getAttached(DIGS) != null) {
			player.removeAttached(DIGS);
		}
	}

	private static void release(ServerPlayer player, Job job, int arm) {
		if (job.at[arm] != null) {
			player.level().destroyBlockProgress(breaker(player, arm), job.at[arm], -1);
			job.at[arm] = null;
		}
	}

	/** Each arm's own id for the cracks it leaves (clear of every entity's). */
	private static int breaker(Player player, int arm) {
		return -(player.getId() * RigOcto.MAX_ARMS + arm + 1) - 1_000_000;
	}

	private static void sync(ServerPlayer player, Job job) {
		List<Long> at = new ArrayList<>(RigOcto.MAX_ARMS);
		boolean any = false;
		for (int arm = 0; arm < RigOcto.MAX_ARMS; arm++) {
			at.add(job.at[arm] == null ? Digs.NONE : job.at[arm].asLong());
			any |= job.at[arm] != null;
		}
		if (any) {
			player.setAttached(DIGS, new Digs(List.copyOf(at)));
		} else if (player.getAttached(DIGS) != null) {
			player.removeAttached(DIGS);
		}
	}

	// ---- torches ----------------------------------------------------------------------------------------------------------

	/** At work in the dark: an upper arm sets a torch from your pack on the nearest wall round your head, or on the floor. */
	private static void setTorch(ServerPlayer player, ServerLevel level) {
		BlockPos head = BlockPos.containing(player.getEyePosition());
		if (level.getMaxLocalRawBrightness(head) > TORCH_DARK) {
			return;
		}
		int slot = player.getInventory().findSlotMatchingItem(new ItemStack(Items.TORCH));
		if (slot < 0 && !player.isCreative()) {
			return;
		}
		BlockPos best = null;
		BlockState place = null;
		double bestDist = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(head.offset(-TORCH_REACH, -2, -TORCH_REACH), head.offset(TORCH_REACH, 1, TORCH_REACH))) {
			if (!level.getBlockState(pos).canBeReplaced() || !level.getFluidState(pos).isEmpty() || !level.mayInteract(player, pos)) {
				continue;
			}
			BlockState torch = null;
			for (Direction facing : Direction.Plane.HORIZONTAL) {
				BlockState wall = Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, facing);
				if (wall.canSurvive(level, pos)) {
					torch = wall;
					break;
				}
			}
			if (torch == null && Blocks.TORCH.defaultBlockState().canSurvive(level, pos)) {
				torch = Blocks.TORCH.defaultBlockState();
			}
			if (torch == null) {
				continue;
			}
			// a wall at head height first, then the nearest
			double dist = pos.distSqr(head) + (torch.is(Blocks.TORCH) ? 2.0 : 0.0);
			if (dist < bestDist && !pos.equals(player.blockPosition()) && !pos.equals(player.blockPosition().above())) {
				bestDist = dist;
				best = pos.immutable();
				place = torch;
			}
		}
		if (best == null) {
			return;
		}
		level.setBlockAndUpdate(best, place);
		level.playSound(null, best, SoundEvents.WOOD_PLACE, SoundSource.PLAYERS, 0.8F, 1.1F);
		if (!player.isCreative()) {
			player.getInventory().getItem(slot).shrink(1);
		}
	}

	// ---- fuel -------------------------------------------------------------------------------------------------------------

	/** The spine's furnace: one fuel from the hold burned into charge, once there's room for all of it. */
	static void burnFuel(ServerPlayer player) {
		ItemStack core = Rig.core(player);
		if (!RigOcto.is(core)) {
			// a steam harness's firebox makes steam instead
			if (harness(player)) {
				SteamHarness.burn(player);
			}
			return;
		}
		NonNullList<ItemStack> items = hold(core);
		for (int i = FUEL; i < FUEL + FUEL_SLOTS; i++) {
			ItemStack fuel = items.get(i);
			if (fuel.isEmpty() || !isFuel(fuel)) {
				continue;
			}
			int charge = Math.min(fuelCharge(fuel), Rig.maxCharge(player));
			if (Rig.charge(player) + charge > Rig.maxCharge(player)) {
				return;
			}
			ItemStack left = fuel.getItem().getCraftingRemainder() == null ? ItemStack.EMPTY : fuel.getItem().getCraftingRemainder().create();
			fuel.shrink(1);
			setHold(core, items);
			Rig.addCharge(player, charge);
			if (!left.isEmpty() && !player.getInventory().add(left)) {
				Block.popResource(player.level(), player.blockPosition(), left);
			}
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.PLAYERS, 0.6F, 1.2F);
			return;
		}
	}

	/** Every second while an Octo Core (or a steam harness) is worn, whether or not the arms work: its furnace. */
	static void tickWorn(ServerPlayer player) {
		if (!working(player) && !(player.containerMenu instanceof RigOctoHoldMenu) && player.level().getGameTime() % BURN_EVERY == 0) {
			burnFuel(player);
		}
	}
}
