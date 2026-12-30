package com.jaymospowers.ground;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

/**
 * (0.16.3) Andy: RLCraft's start ("remove craftable planks, and add a flint hatchet you can craft by this route"):
 * <ol>
 * <li>flint (gravel, or loose on the ground: {@link GroundRocks}) knapped on the top of a hard block gives flint shards;</li>
 * <li>a shard on a stick makes the primitive knife;</li>
 * <li>grass cut with a knife gives plant fibre, 3 twist into plant string;</li>
 * <li>shard, string and stick make the flint hatchet (Armory's hand axe), the first thing that cuts wood;</li>
 * <li>logs don't craft into planks ({@code tinkering/Uncraftable}): set one down and right click its top with an axe
 * (sneak to cut it into a {@link Chopping} block, which splits more planks a log).</li>
 * </ol>
 * (0.16.24) Andy: "a way to strike and start flame like flint and steel but with a rock in one hand and the flint in the
 * other, it chips the flint and breaks the rock": right click a block with flint and a rock in your two hands. A strike
 * catches {@link #STRIKE_CHANCE} of the time; when it does the rock breaks, and the flint chips down to a shard
 * {@link #FLINT_CHIP_CHANCE} of the time. Eight plant fibres in a ring make string (a data recipe).
 * (0.20.81) Andy: "you should be able to shift click flint in mid air with a rock off hand to splinter it without causing
 * a fire": sneak + use with flint and a rock in your two hands splinters the flint into shards, as knapping it on a block
 * does, at the air or at any block, and never strikes fire (the rock is kept).
 * <p>Andy (captive escapes, 2026-12-03): flint knaps on <b>any</b> face of a hard block, not just the top, and splinters in
 * the hands only with the flint in the main hand and the rock in the off hand; striking fire almost never breaks it
 * ({@link #FLINT_CHIP_CHANCE}). Two rocks struck together spark weakly ({@link #ROCKS_STRIKE_CHANCE}); flint on iron
 * strikes as flint and steel does ({@link FlintAndIron}), which replaces it.
 */
public final class FirstTools {
	/** Shards one flint knaps into. */
	public static final int SHARDS_PER_FLINT = 2;
	/** Planks a log gives under an axe: crude ones (the flint hatchet, stone), copper-grade, and iron-grade or better. */
	public static final int PLANKS_CRUDE = 2;
	public static final int PLANKS_FAIR = 3;
	public static final int PLANKS_FINE = 4;
	/** An axe's speed on oak at or over these is fair, fine (stone is 4, copper 5, iron 6). */
	public static final float FAIR_SPEED = 4.5F;
	public static final float FINE_SPEED = 5.5F;
	/** Fibre from cutting a grass block with a knife (twice that for tall grass and large ferns). */
	public static final int FIBRE_PER_GRASS = 1;
	/** How often a strike of flint on a rock catches, and how often catching (on a rock or iron) chips the flint to a shard. */
	public static final float STRIKE_CHANCE = 0.35F;
	public static final float FLINT_CHIP_CHANCE = 0.02F;
	/** How often two rocks struck together catch: a quarter of flint on a rock. */
	public static final float ROCKS_STRIKE_CHANCE = 0.09F;

	/** What cuts plant fibre: the knives (a data tag, so other mods' knives can join). */
	public static final TagKey<Item> FIBRE_KNIVES = TagKey.create(Registries.ITEM, JaymosPowers.id("fiber_knives"));
	/** What gives plant fibre (a data tag): grass, ferns, dry grass, bushes. */
	public static final TagKey<Block> FIBRE_PLANTS = TagKey.create(Registries.BLOCK, JaymosPowers.id("fiber_plants"));

	public static Item FLINT_SHARD;
	public static Item PLANT_FIBRE;
	public static Item PLANT_STRING;
	/** (0.19.86) Plant Fibers pick: fibre woven into a mesh, soaked into pulp, dried over a fire into paper. */
	public static Item PLANT_MESH, WET_PAPER_PULP;

	private FirstTools() {
	}

	public static void init() {
		FLINT_SHARD = item("flint_shard");
		PLANT_FIBRE = item("plant_fiber");
		PLANT_STRING = item("plant_string");
		PLANT_MESH = item("plant_mesh");
		WET_PAPER_PULP = item("wet_paper_pulp");
		GrassBed.register();
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(FLINT_SHARD);
			output.accept(PLANT_FIBRE);
			output.accept(PLANT_STRING);
			output.accept(PLANT_MESH);
			output.accept(WET_PAPER_PULP);
		});

		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player.isSpectator()) {
				return InteractionResult.PASS;
			}
			ItemStack stack = player.getItemInHand(hand);
			BlockState state = level.getBlockState(hit.getBlockPos());
			// flint knaps on any face of a hard block (a rock or iron in the other hand strikes instead)
			if (stack.is(Items.FLINT) && (hand == InteractionHand.MAIN_HAND || player.getMainHandItem().isEmpty())
				&& hard(level, hit.getBlockPos(), state) && !state.hasBlockEntity() && !state.is(BlockTags.ANVIL)
				&& !striking(player) && !FlintAndIron.striking(player)) {
				return knap(player, level, hand, stack, hit);
			}
			if (hit.getDirection() != Direction.UP) {
				return InteractionResult.PASS;
			}
			if (stack.is(ItemTags.AXES) && state.is(BlockTags.LOGS)) {
				Item planks = planksOf(state);
				if (planks != null) {
					// sneak: cut the log down into a chopping block instead (Chopping)
					return player.isSecondaryUseActive() ? Chopping.carve(player, level, hand, stack, hit.getBlockPos(), planks)
						: plank(player, level, hand, stack, hit.getBlockPos(), planks);
				}
			}
			return InteractionResult.PASS;
		});

		// sneak + use with flint in the main hand and a rock in the off hand: splinter the flint in your hands, at the air
		// (a block is the strike handler's)
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (player.isSpectator() || !player.isSecondaryUseActive() || !splitting(player)) {
				return InteractionResult.PASS;
			}
			return splinter(player, level, hand);
		});

		// flint struck on a rock: after everything else (Kingdoms watches for fires being lit), so in a later phase
		Identifier late = JaymosPowers.id("strike_fire");
		UseBlockCallback.EVENT.addPhaseOrdering(net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE, late);
		UseBlockCallback.EVENT.register(late, (player, level, hand, hit) -> {
			if (player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (player.isSecondaryUseActive() && splitting(player)) {
				return splinter(player, level, hand);
			}
			if (FlintAndIron.ironHand(player, hand) != null) {
				// the server strikes this with a flint and steel in hand (FlintAndIron), so this is the client's swing, or a
				// click that didn't come through the player's own packet: lit as flint and steel would
				player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				if (level instanceof ServerLevel server) {
					light(server, player, hit);
				}
				return InteractionResult.SUCCESS;
			}
			if (striking(player)) {
				return strike(player, level, hand, hit, STRIKE_CHANCE);
			}
			return hand == InteractionHand.MAIN_HAND && rocks(player) ? strike(player, level, hand, hit, ROCKS_STRIKE_CHANCE) : InteractionResult.PASS;
		});

		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level.isClientSide() || player.getAbilities().instabuild || !state.is(FIBRE_PLANTS)
				|| !player.getMainHandItem().is(FIBRE_KNIVES)) {
				return;
			}
			boolean tall = state.is(Blocks.TALL_GRASS) || state.is(Blocks.LARGE_FERN) || state.is(Blocks.TALL_DRY_GRASS);
			Block.popResource(level, pos, new ItemStack(PLANT_FIBRE, tall ? FIBRE_PER_GRASS * 2 : FIBRE_PER_GRASS));
			player.getMainHandItem().hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		});
	}

	private static Item item(String id) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id(id));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)));
	}

	/**
	 * Stone, bricks, ore and the like: anything that wants a pickaxe and isn't soft. (0.20.2) Netherrack too, though it
	 * breaks quick, so flint can be knapped anywhere in the Nether.
	 */
	private static boolean hard(Level level, BlockPos pos, BlockState state) {
		return state.requiresCorrectToolForDrops() && (state.getDestroySpeed(level, pos) >= 1.0F || state.is(BlockTags.BASE_STONE_NETHER))
			&& state.is(BlockTags.MINEABLE_WITH_PICKAXE);
	}

	private static InteractionResult knap(Player player, Level level, InteractionHand hand, ItemStack flint, BlockHitResult hit) {
		if (level instanceof ServerLevel) {
			flint.consume(1, player);
			player.getInventory().placeItemBackInInventory(new ItemStack(FLINT_SHARD, SHARDS_PER_FLINT), net.minecraft.util.Prediction.SERVER_ONLY);
			level.playSound(null, hit.getBlockPos(), SoundEvents.STONE_HIT, SoundSource.PLAYERS, 1.0F, 1.4F + level.getRandom().nextFloat() * 0.3F);
		}
		player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return InteractionResult.SUCCESS;
	}

	/**
	 * Sneak + use with flint and a rock in your two hands: one flint splinters into {@link #SHARDS_PER_FLINT} shards in
	 * your hands, never a spark.
	 */
	private static InteractionResult splinter(Player player, Level level, InteractionHand hand) {
		ItemStack flint = player.getMainHandItem();
		InteractionHand flintHand = InteractionHand.MAIN_HAND;
		if (level instanceof ServerLevel server) {
			flint.consume(1, player);
			player.getInventory().placeItemBackInInventory(new ItemStack(FLINT_SHARD, SHARDS_PER_FLINT), net.minecraft.util.Prediction.SERVER_ONLY);
			server.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.STONE_HIT, SoundSource.PLAYERS, 1.0F,
				1.4F + server.getRandom().nextFloat() * 0.3F);
		}
		player.swing(flintHand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		return InteractionResult.SUCCESS;
	}

	/** A rock in one hand and flint in the other. */
	public static boolean striking(Player player) {
		ItemStack main = player.getMainHandItem(), off = player.getOffhandItem();
		return main.is(Items.FLINT) && rock(off) || rock(main) && off.is(Items.FLINT);
	}

	/** Flint in the main hand and a rock in the off hand: how flint is splintered in the hands (sneak + use). */
	public static boolean splitting(Player player) {
		return player.getMainHandItem().is(Items.FLINT) && rock(player.getOffhandItem());
	}

	/** A rock in each hand: they strike a weak spark together. */
	public static boolean rocks(Player player) {
		return rock(player.getMainHandItem()) && rock(player.getOffhandItem());
	}

	/** A loose rock ({@link GroundRocks}). */
	public static boolean rock(ItemStack stack) {
		return stack.getItem() instanceof net.minecraft.world.item.BlockItem item && (GroundRocks.ROCKS.containsValue(item.getBlock())
			|| com.jaymospowers.power.zfighter.farworld.FarWorlds.ROCKS.containsValue(item.getBlock()));
	}

	/**
	 * Flint struck on a rock, or two rocks together, at the clicked block: sparks, and {@code chance} of the time a fire
	 * (or a campfire or candle lit). A catch breaks a rock (the off hand's, of two rocks); the flint very seldom chips.
	 */
	private static InteractionResult strike(Player player, Level level, InteractionHand hand, BlockHitResult hit, float chance) {
		player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		if (!(level instanceof ServerLevel server)) {
			return InteractionResult.SUCCESS;
		}
		BlockPos pos = hit.getBlockPos();
		var at = hit.getLocation();
		boolean weak = rocks(player);
		server.playSound(null, pos, SoundEvents.STONE_HIT, SoundSource.PLAYERS, weak ? 0.7F : 0.9F, (weak ? 1.2F : 1.6F) + server.getRandom().nextFloat() * 0.3F);
		if (!weak) {
			server.sendParticles(net.minecraft.core.particles.ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 2, 0.05, 0.05, 0.05, 0.01);
		}
		// two rocks: a spark or two, no flame
		server.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, at.x, at.y, at.z, weak ? 1 + server.getRandom().nextInt(2) : 4,
			0.05, 0.05, 0.05, weak ? 0.08 : 0.15);
		// (kindling tucked in the fire: it can't miss)
		if (server.getRandom().nextFloat() >= chance && !Kindling.catches(server, pos) || !light(server, player, hit)) {
			return InteractionResult.SUCCESS;
		}
		if (!player.getAbilities().instabuild) {
			ItemStack main = player.getMainHandItem();
			ItemStack rock = main.is(Items.FLINT) || weak ? player.getOffhandItem() : main;
			ItemStack flint = main.is(Items.FLINT) ? main : player.getOffhandItem();
			rock.shrink(1);
			server.playSound(null, pos, SoundEvents.STONE_BREAK, SoundSource.PLAYERS, 0.8F, 1.2F);
			if (flint.is(Items.FLINT) && server.getRandom().nextFloat() < FLINT_CHIP_CHANCE) {
				flint.shrink(1);
				player.getInventory().placeItemBackInInventory(new ItemStack(FLINT_SHARD), net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		return InteractionResult.SUCCESS;
	}

	/** As flint and steel lights: a campfire or candle that's out, else fire on the clicked face. Whether it caught. */
	private static boolean light(ServerLevel level, Player player, BlockHitResult hit) {
		BlockPos pos = hit.getBlockPos();
		BlockState state = level.getBlockState(pos);
		if (state.is(GroundSticks.BONFIRE_EDGE)) {
			// a bonfire's ring: the fire is in the centre
			pos = BonfireEdgeBlock.centre(pos, state);
			state = level.getBlockState(pos);
		}
		if (net.minecraft.world.level.block.CampfireBlock.canLight(state) || net.minecraft.world.level.block.CandleBlock.canLight(state)
			|| net.minecraft.world.level.block.CandleCakeBlock.canLight(state)) {
			level.playSound(null, pos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, 0.9F + level.getRandom().nextFloat() * 0.2F);
			level.setBlock(pos, state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT, true), Block.UPDATE_ALL_IMMEDIATE);
			level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
			return true;
		}
		BlockPos fire = pos.relative(hit.getDirection());
		if (!net.minecraft.world.level.block.BaseFireBlock.canBePlacedAt(level, fire, player.getDirection())) {
			return false;
		}
		level.playSound(null, fire, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F, 0.9F + level.getRandom().nextFloat() * 0.2F);
		level.setBlock(fire, net.minecraft.world.level.block.BaseFireBlock.getState(level, fire), Block.UPDATE_ALL_IMMEDIATE);
		level.gameEvent(player, GameEvent.BLOCK_PLACE, fire);
		return true;
	}

	private static InteractionResult plank(Player player, Level level, InteractionHand hand, ItemStack axe, BlockPos pos, Item planks) {
		if (level instanceof ServerLevel) {
			int count = planksFor(axe);
			level.removeBlock(pos, false);
			level.gameEvent(player, GameEvent.BLOCK_DESTROY, pos);
			Block.popResource(level, pos.above(), new ItemStack(planks, count));
			level.playSound(null, pos, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 1.0F, 0.9F + level.getRandom().nextFloat() * 0.2F);
			axe.hurtAndBreak(1, player, hand);
		}
		return InteractionResult.SUCCESS;
	}

	/** Planks a log split on the ground gives under {@code axe}, by its speed on oak. */
	static int planksFor(ItemStack axe) {
		float speed = axe.getDestroySpeed(Blocks.OAK_LOG.defaultBlockState());
		return speed >= FINE_SPEED ? PLANKS_FINE : speed >= FAIR_SPEED ? PLANKS_FAIR : PLANKS_CRUDE;
	}

	/**
	 * The planks a log saws into, by name: {@code oak_log}, {@code stripped_oak_wood}, {@code crimson_stem},
	 * {@code bamboo_block}... become {@code oak_planks}, {@code crimson_planks}, {@code bamboo_planks} of the same
	 * namespace (so other mods' woods work too), or null if there are none.
	 */
	static Item planksOf(BlockState log) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(log.getBlock());
		String wood = id.getPath();
		if (wood.startsWith("stripped_")) {
			wood = wood.substring("stripped_".length());
		}
		for (String suffix : new String[] {"_log", "_wood", "_stem", "_hyphae", "_block"}) {
			if (wood.endsWith(suffix)) {
				wood = wood.substring(0, wood.length() - suffix.length());
				break;
			}
		}
		// failing that, drop leading words (an infected_guardian_log is guardian wood)
		while (true) {
			var planks = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath(id.getNamespace(), wood + "_planks"));
			if (planks.isPresent()) {
				return planks.get();
			}
			int cut = wood.indexOf('_');
			if (cut < 0) {
				return null;
			}
			wood = wood.substring(cut + 1);
		}
	}
}
