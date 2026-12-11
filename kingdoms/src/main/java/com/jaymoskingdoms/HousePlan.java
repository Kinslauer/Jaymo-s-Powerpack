package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The commission plan ({@link HouseOrders}): what a town's steward or foreman hands a player who orders a house. Held,
 * it shows where the house would go (where they look): its outline in green sparks if it fits, red if not, with the
 * reason over the hotbar (water, lava, too steep, someone's land, something built there, how much digging) and, when it
 * fits, the digging and filling it takes and the trees the crew will fell. Used on the ground it's set there (the first
 * half of the fee paid) and the crew take it; used while sneaking it's turned a quarter.
 */
public final class HousePlan {
	/** Where its details sit in its custom data. */
	static final String TAG = "jaymoskingdoms_house_order";
	/** How far the holder's look reaches for the spot; how often the outline is drawn (ticks), and checked again regardless. */
	static final double LOOK = 48.0;
	static final int SHOW_TICKS = 10, RECHECK_TICKS = 40;
	/** The deepest hollow the crew fill under a floor ({@link Construction#FILL_MAX}); the most cut out above it. */
	static final int FILL_MOST = Construction.FILL_MAX, CUT_MOST = 6;
	/** All the digging and filling a site may take: this many blocks, and this many a column of the footprint. */
	static final int DIG_BASE = 16, DIG_PER_COLUMN = 2;
	/** Round an owner's handed-over house, this far counts as their own yard (for a wing). */
	static final int YARD = 8;

	private static final DustParticleOptions RED = new DustParticleOptions(0xE03A2E, 1.2F);

	public static Item PLAN;

	/** A spot looked at: whether the house fits there (and why not), where it'd stand and how big, and what readying it takes. */
	record Spot(boolean ok, Component why, BlockPos origin, Rotation rotation, int w, int d, int h, int trees, int dig, int fill, int distance) {
	}

	private record Seen(String order, int x, int z, int rotation, long at, Spot spot) {
	}

	private static final Map<UUID, Seen> SEEN = new HashMap<>();
	private static final Map<String, Blueprint> BLUEPRINTS = new HashMap<>();

	private HousePlan() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("house_plan"));
		PLAN = Registry.register(BuiltInRegistries.ITEM, key, new Plan(new Item.Properties().setId(key).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.insertAfter(MasonTable.PLAN, PLAN));
	}

	static void clear() {
		SEEN.clear();
		BLUEPRINTS.clear();
	}

	/** A plan for order {@code o} with {@code f}. */
	static ItemStack stack(HouseOrders.Order o, Faction f) {
		ItemStack stack = new ItemStack(PLAN);
		CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stack, root -> {
			CompoundTag t = new CompoundTag();
			t.putString("order", o.id);
			t.putString("town", f.name());
			t.putString("design", o.entry);
			t.putInt("rot", 0);
			root.put(TAG, t);
		});
		return stack;
	}

	private static CompoundTag tag(ItemStack stack) {
		CustomData data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
		return data == null ? new CompoundTag() : data.copyTag().getCompoundOrEmpty(TAG);
	}

	private static Rotation rotation(ItemStack stack) {
		return Rotation.values()[Math.floorMod(tag(stack).getIntOr("rot", 0), 4)];
	}

	private static void turn(ItemStack stack) {
		CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stack, root -> {
			CompoundTag t = root.getCompoundOrEmpty(TAG);
			t.putInt("rot", Math.floorMod(t.getIntOr("rot", 0) + 1, 4));
			root.put(TAG, t);
		});
	}

	/** The order {@code stack} is the plan for, if it's still waiting to be set by {@code player}. */
	private static HouseOrders.@Nullable Order order(ServerPlayer player, ItemStack stack) {
		HouseOrders.Order o = HouseOrders.get(player.level().getServer(), tag(stack).getStringOr("order", ""));
		return o != null && o.stage == HouseOrders.PLANNED ? o : null;
	}

	private static @Nullable Blueprint blueprint(ServerLevel level, Faction f, HouseOrders.Order o) {
		Blueprint bp = BLUEPRINTS.get(o.id);
		if (bp == null) {
			bp = HouseOrders.blueprint(level, f, o.entry, o.variant);
			if (bp != null) {
				BLUEPRINTS.put(o.id, bp);
			}
		}
		return bp;
	}

	// ---- the spot ---------------------------------------------------------------------------------------------------

	private static Spot no(String why, Object... args) {
		return new Spot(false, Component.translatable("house_orders.jaymoskingdoms.plan.why." + why, args), BlockPos.ZERO, Rotation.NONE, 0, 0, 0, 0, 0, 0, 0);
	}

	/** Whether {@code o}'s house fits with its middle at {@code (cx, cz)}, turned {@code rotation}, for {@code player}. */
	static Spot check(ServerLevel level, ServerPlayer player, HouseOrders.Order o, Faction f, int cx, int cz, Rotation rotation) {
		MinecraftServer server = level.getServer();
		if (level != Factions.level(server)) {
			return no("world");
		}
		Blueprint bp = blueprint(level, f, o);
		if (bp == null) {
			return no("gone");
		}
		int[] size = Planner.turned(bp, rotation);
		int w = size[0], d = size[1], h = bp.height();
		int x0 = cx - w / 2, z0 = cz - d / 2, x1 = x0 + w - 1, z1 = z0 + d - 1;
		BlockPos depot = Builders.depot(f);
		int distance = (int)Math.sqrt(Math.pow(cx - depot.getX(), 2) + Math.pow(cz - depot.getZ(), 2));
		if (distance > HouseOrders.FAR) {
			return no("too_far", f.name(), HouseOrders.FAR);
		}
		if (!Loaded.made(level, x0 - 1, z0 - 1, x1 + 1, z1 + 1)) {
			return no("unloaded");
		}
		// a wing must touch the house it's for, a house handed over (not one gone to the town unpaid)
		HouseOrders.Order parent = o.kind == HouseOrders.WING ? HouseOrders.get(server, o.parent) : null;
		if (o.kind == HouseOrders.WING) {
			if (parent == null) {
				return no("gone");
			}
			if (parent.stage != HouseOrders.HANDED) {
				return no("lost");
			}
			boolean near = x0 <= parent.max.getX() + 1 && x1 >= parent.min.getX() - 1 && z0 <= parent.max.getZ() + 1 && z1 >= parent.min.getZ() - 1;
			if (!near) {
				return no("touch");
			}
		}
		// clear of every building, plot, project and order
		List<int[]> taken = new ArrayList<>(Planner.taken(level, f));
		taken.addAll(HouseOrders.boxes(server));
		for (int[] t : taken) {
			if (x0 <= t[2] && x1 >= t[0] && z0 <= t[3] && z1 >= t[1]) {
				return no("taken");
			}
		}
		// the ground, column by column: whose it is, wet, what stands on it (a house round the middle of your homestead
		// stands on your land, as far as it reaches)
		boolean home = Homesteads.owns(player, level, new BlockPos(cx, depot.getY(), cz)) || Homesteads.owns(player, level, new BlockPos(cx,
			level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cx, cz), cz));
		int[] grounds = new int[w * d];
		int n = 0, trees = 0;
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				BlockPos column = new BlockPos(x, 0, z);
				Spot land = land(level, player, home, parent, column.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)));
				if (land != null) {
					return land;
				}
				int y = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).getY() - 1;
				boolean trunk = false;
				while (y > level.getMinY()) {
					BlockState s = level.getBlockState(column.atY(y));
					if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)) {
						trunk |= s.is(BlockTags.LOGS);
					} else if (!s.isAir() && !(s.canBeReplaced() && s.getFluidState().isEmpty())) {
						break;
					}
					y--;
				}
				if (trunk) {
					trees++;
				}
				BlockPos ground = column.atY(y);
				BlockState gs = level.getBlockState(ground);
				if (!gs.getFluidState().isEmpty() || !level.getFluidState(ground.above()).isEmpty()) {
					return no(gs.getFluidState().is(FluidTags.LAVA) || level.getFluidState(ground.above()).is(FluidTags.LAVA) ? "lava" : "water");
				}
				if (!Storehouse.ground(gs) || Placed.any(level, ground)) {
					return no("built");
				}
				grounds[n++] = y;
			}
		}
		int[] sorted = grounds.clone();
		java.util.Arrays.sort(sorted);
		int floor = sorted[sorted.length / 2];
		int dig = 0, fill = 0;
		for (int g : grounds) {
			if (floor - g > FILL_MOST || g - floor > CUT_MOST) {
				return no("steep");
			}
			dig += Math.max(0, g - floor);
			fill += Math.max(0, floor - g);
		}
		if (dig + fill > DIG_BASE + DIG_PER_COLUMN * w * d) {
			return no("digging", dig + fill);
		}
		// open above: nothing built, no one's goods, no water (trees and plants are felled and cleared)
		n = 0;
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				int g = grounds[n++];
				for (int y = g + 1; y <= floor + h + 1; y++) {
					BlockPos at = new BlockPos(x, y, z);
					BlockState s = level.getBlockState(at);
					if (!s.getFluidState().isEmpty()) {
						return no(s.getFluidState().is(FluidTags.LAVA) ? "lava" : "water");
					}
					if (s.isAir() || s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES) || s.canBeReplaced()) {
						continue;
					}
					return no(level.getBlockEntity(at) instanceof Container ? "goods" : "built");
				}
			}
		}
		return new Spot(true, Component.empty(), new BlockPos(x0, floor, z0), rotation, w, d, h, trees, dig, fill, distance);
	}

	/**
	 * Why {@code player} may not build at {@code at} (someone's land), or null: wild land, their own homestead (all of a house set
	 * round its middle, {@code home}), or their house's yard (for a wing). Never another's homestead or property.
	 */
	private static @Nullable Spot land(ServerLevel level, ServerPlayer player, boolean home, HouseOrders.@Nullable Order parent, BlockPos at) {
		MinecraftServer server = level.getServer();
		if (Homesteads.owns(player, level, at)) {
			return null;
		}
		if (parent != null && at.getX() >= parent.min.getX() - YARD && at.getX() <= parent.max.getX() + YARD && at.getZ() >= parent.min.getZ() - YARD
			&& at.getZ() <= parent.max.getZ() + YARD) {
			return null;
		}
		UUID homestead = Homesteads.ownerAt(level, at);
		if (homestead != null) {
			return no("homestead");
		}
		if (Landlord.heldByOther(player, at)) {
			return no("property");
		}
		if (home) {
			return null;
		}
		Faction owner = Factions.around(server, level, at, Villages.VILLAGE_RADIUS);
		if (owner != null) {
			return no("land", owner.name());
		}
		return null;
	}

	// ---- the outline ------------------------------------------------------------------------------------------------

	/** The spot {@code player} looks at (the block above the ground they look at), or null. */
	private static @Nullable BlockPos lookedAt(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 to = eye.add(player.getLookAngle().scale(LOOK));
		BlockHitResult hit = player.level().clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
		return hit.getType() == HitResult.Type.MISS ? null : hit.getBlockPos();
	}

	/** {@code player} holds the plan: the outline where it would go, and the word over the hotbar. */
	private static void show(ServerPlayer player, ItemStack stack) {
		ServerLevel level = (ServerLevel)player.level();
		HouseOrders.Order o = order(player, stack);
		if (o == null) {
			player.sendOverlayMessage(Component.translatable("house_orders.jaymoskingdoms.plan.void").withStyle(ChatFormatting.GRAY));
			return;
		}
		Faction f = Factions.get(level.getServer(), o.faction);
		BlockPos at = lookedAt(player);
		if (f == null || at == null) {
			player.sendOverlayMessage(Component.translatable("house_orders.jaymoskingdoms.plan.look").withStyle(ChatFormatting.GRAY));
			return;
		}
		Spot spot = seen(level, player, o, f, at, rotation(stack));
		if (!spot.ok()) {
			player.sendOverlayMessage(spot.why().copy().withStyle(ChatFormatting.RED));
			Blueprint bp = blueprint(level, f, o);
			if (bp != null) {
				int[] size = Planner.turned(bp, rotation(stack));
				BlockPos min = new BlockPos(at.getX() - size[0] / 2, at.getY() + 1, at.getZ() - size[1] / 2);
				outline(level, player, min, min.offset(size[0] - 1, bp.height() - 1, size[1] - 1), RED);
			}
			return;
		}
		outline(level, player, spot.origin(), spot.origin().offset(spot.w() - 1, spot.h(), spot.d() - 1), ParticleTypes.HAPPY_VILLAGER);
		Component walk = spot.distance() > HouseOrders.NEAR && !o.gift
			? Component.translatable("house_orders.jaymoskingdoms.plan.walk", Money.text(f, HouseOrders.travel(spot.distance())))
			: Component.empty();
		player.sendOverlayMessage(Component.translatable("house_orders.jaymoskingdoms.plan.fits", spot.dig(), spot.fill(), spot.trees(), walk)
			.withStyle(ChatFormatting.GREEN));
	}

	private static Spot seen(ServerLevel level, ServerPlayer player, HouseOrders.Order o, Faction f, BlockPos at, Rotation rotation) {
		long now = level.getGameTime();
		Seen last = SEEN.get(player.getUUID());
		if (last != null && last.order().equals(o.id) && last.x() == at.getX() && last.z() == at.getZ() && last.rotation() == rotation.ordinal()
			&& now - last.at() < RECHECK_TICKS) {
			return last.spot();
		}
		Spot spot = check(level, player, o, f, at.getX(), at.getZ(), rotation);
		SEEN.put(player.getUUID(), new Seen(o.id, at.getX(), at.getZ(), rotation.ordinal(), now, spot));
		return spot;
	}

	/** The box's edges in sparks, for {@code player} alone. */
	private static void outline(ServerLevel level, ServerPlayer player, BlockPos min, BlockPos max, ParticleOptions spark) {
		double x0 = min.getX(), y0 = min.getY(), z0 = min.getZ(), x1 = max.getX() + 1, y1 = max.getY() + 1, z1 = max.getZ() + 1;
		for (double x = x0; x <= x1; x++) {
			for (double[] yz : new double[][] {{y0, z0}, {y0, z1}, {y1, z0}, {y1, z1}}) {
				level.sendParticles(player, spark, true, false, x, yz[0], yz[1], 1, 0, 0, 0, 0);
			}
		}
		for (double y = y0; y <= y1; y++) {
			for (double[] xz : new double[][] {{x0, z0}, {x0, z1}, {x1, z0}, {x1, z1}}) {
				level.sendParticles(player, spark, true, false, xz[0], y, xz[1], 1, 0, 0, 0, 0);
			}
		}
		for (double z = z0; z <= z1; z++) {
			for (double[] xy : new double[][] {{x0, y0}, {x1, y0}, {x0, y1}, {x1, y1}}) {
				level.sendParticles(player, spark, true, false, xy[0], xy[1], z, 1, 0, 0, 0, 0);
			}
		}
	}

	// ---- the item ---------------------------------------------------------------------------------------------------

	static final class Plan extends Item {
		Plan(Properties properties) {
			super(properties);
		}

		@Override
		public void inventoryTick(ItemStack stack, ServerLevel level, Entity owner, @Nullable EquipmentSlot slot) {
			if (owner instanceof ServerPlayer player && owner.tickCount % SHOW_TICKS == 0
				&& (player.getMainHandItem() == stack || player.getOffhandItem() == stack)) {
				show(player, stack);
			}
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (!(player instanceof ServerPlayer sp)) {
				return InteractionResult.SUCCESS;
			}
			if (player.isShiftKeyDown()) {
				turned(sp, stack);
				return InteractionResult.SUCCESS;
			}
			HouseOrders.Order o = order(sp, stack);
			Faction f = o == null ? null : Factions.get(sp.level().getServer(), o.faction);
			if (o == null || f == null) {
				sp.sendOverlayMessage(Component.translatable("house_orders.jaymoskingdoms.plan.void").withStyle(ChatFormatting.GRAY));
				return InteractionResult.FAIL;
			}
			sp.sendOverlayMessage(Component.translatable("house_orders.jaymoskingdoms.plan.how").withStyle(ChatFormatting.YELLOW));
			return InteractionResult.SUCCESS;
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			if (!(context.getPlayer() instanceof ServerPlayer player)) {
				return InteractionResult.SUCCESS;
			}
			ItemStack stack = context.getItemInHand();
			if (player.isShiftKeyDown()) {
				turned(player, stack);
				return InteractionResult.SUCCESS;
			}
			ServerLevel level = (ServerLevel)player.level();
			HouseOrders.Order o = order(player, stack);
			Faction f = o == null ? null : Factions.get(level.getServer(), o.faction);
			if (o == null || f == null) {
				player.sendOverlayMessage(Component.translatable("house_orders.jaymoskingdoms.plan.void").withStyle(ChatFormatting.GRAY));
				return InteractionResult.FAIL;
			}
			if (!o.owner.equals(player.getUUID())) {
				player.sendOverlayMessage(Component.translatable("house_orders.jaymoskingdoms.plan.not_yours", o.ownerName).withStyle(ChatFormatting.GRAY));
				return InteractionResult.FAIL;
			}
			BlockPos at = context.getClickedPos();
			Spot spot = check(level, player, o, f, at.getX(), at.getZ(), rotation(stack));
			if (!spot.ok()) {
				player.sendOverlayMessage(spot.why().copy().withStyle(ChatFormatting.RED));
				level.playSound(null, player.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.6F, 1.0F);
				return InteractionResult.FAIL;
			}
			if (HouseOrders.place(level, player, o, spot)) {
				SEEN.remove(player.getUUID());
				BLUEPRINTS.remove(o.id);
				stack.shrink(1);
			}
			return InteractionResult.SUCCESS;
		}

		private static void turned(ServerPlayer player, ItemStack stack) {
			turn(stack);
			SEEN.remove(player.getUUID());
			player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.6F, 1.5F);
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			CompoundTag t = tag(stack);
			if (t.getStringOr("order", "").isEmpty()) {
				builder.accept(Component.translatable("house_orders.jaymoskingdoms.plan.blank").withStyle(ChatFormatting.GRAY));
				return;
			}
			String design = t.getStringOr("design", "");
			Component name = Designs.isDesign(design) ? Component.literal(design.substring(Designs.PREFIX.length())) : BuildNews.name(design);
			builder.accept(Component.translatable("house_orders.jaymoskingdoms.plan.tooltip", name, t.getStringOr("town", "")).withStyle(ChatFormatting.GRAY));
			builder.accept(Component.translatable("house_orders.jaymoskingdoms.plan.how").withStyle(ChatFormatting.DARK_GRAY));
		}
	}
}
