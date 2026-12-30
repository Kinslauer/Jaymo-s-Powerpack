package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.OutOfView;
import com.jaymoskingdoms.ScoutDrones;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedBook.Standing;
import com.jaymoskingdoms.spared.SparedFolk.Role;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The foundry that makes the east's weapons. Its barrels hold what the machines and the drones are made of ({@link #PARTS}); the free town
 * wants four, and there are two ways in: with a band behind you, or under a false name and a day's work ({@link #hire}), when nobody looks twice
 * at you unless they see your hand in a barrel. Brought home, they keep the east's drones on the ground for a few days. Till then its drones
 * follow whoever slips over the line ({@link #tick}). Whoever runs the place is carried round it by {@link SparedArms a dead man's arms}.
 */
public final class SparedFoundry {
	// ---- tuning ----
	/** How many parts the free town wants, and how long the drones are grounded for them, or once the arms are broken (ticks). */
	static final int WANTS = 4;
	private static final long GROUNDED = 72000L, GROUNDED_ARMS = 168000L;
	/** The day's work: how many loads, and what it pays (in the coins of the land); and how long the name's good for (ticks). */
	static final int LOADS = 4, WAGE = 10;
	private static final long NAMED = 24000L;
	/** How near one of theirs must be to see your hand in a barrel (blocks), and how much nearer they look while you work there. */
	private static final double SEEN = 12.0, SEEN_NAMED = 6.0;
	/** The band the free town sends: how many. */
	private static final int BAND = 3;
	/** The drones: how long over the line before one comes (ticks), and how long before another. */
	private static final int OVER = 100;
	private static final long DRONE_AGAIN = 9000L;
	/** How many of the watch come where one has seen somebody. */
	private static final int COME = 2;

	static final String BOSS = "boss";
	private static final String NAME = "foundry_name", LOAD = "foundry_load", CARRYING = "foundry_carrying", DRONES = "drones_until", FREE = "arms_broken", FILLED = "barrel_";

	public static Item PARTS;
	public static EntityType<SparedArms> ARMS_TYPE;
	private static @Nullable SparedArms arms;
	private static final Map<UUID, Integer> OVER_FOR = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private SparedFoundry() {
	}

	static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("spared_parts"));
		PARTS = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(16)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(PARTS));
		ResourceKey<EntityType<?>> arms = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("spared_arms"));
		ARMS_TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, arms, EntityType.Builder.<SparedArms>of(SparedArms::new, MobCategory.MISC)
			.noLootTable().noSave().sized(1.3F, 1.5F).clientTrackingRange(10).updateInterval(2).build(arms));
		FabricDefaultAttributeRegistry.register(ARMS_TYPE, SparedArms.createAttributes());
		UseBlockCallback.EVENT.register(SparedFoundry::use);
	}

	static void clear() {
		arms = null;
		OVER_FOR.clear();
		NEXT.clear();
	}

	static void home() {
		if (arms != null) {
			arms.discard();
			arms = null;
		}
		OVER_FOR.clear();
	}

	private static @Nullable BlockPos middle(ServerLevel level) {
		Country land = SparedPlan.now();
		return land == null ? null : land.at(Place.FOUNDRY).atY(SparedFolk.ground(level, land, Place.FOUNDRY));
	}

	/** Where they stand him when there's nobody to go after: before the stand the arms were kept on. */
	static @Nullable Vec3 stand(ServerLevel level) {
		BlockPos middle = middle(level);
		return middle == null ? null : Vec3.atBottomCenterOf(middle.offset(-20, 1, -9));
	}

	private static boolean about(ServerLevel level, BlockPos at) {
		BlockPos middle = middle(level);
		return middle != null && Math.abs(at.getX() - middle.getX()) <= 50 && Math.abs(at.getZ() - middle.getZ()) <= 44 && Math.abs(at.getY() - middle.getY()) < 16;
	}

	// ---------------------------------------------------------------- a false name

	/** Whether {@code player} works there today, under whatever name they gave. */
	static boolean named(ServerPlayer player, Standing now) {
		return now.rest().getLongOr(NAME, 0L) > player.level().getGameTime();
	}

	/** Whether the name they gave keeps the east off {@code player} just now: it does while they're there. */
	static boolean covered(ServerPlayer player, Standing now) {
		return named(player, now) && player.level() instanceof ServerLevel level && about(level, player.blockPosition());
	}

	static void hire(ServerPlayer player) {
		Standing now = SparedBook.of(player);
		now.rest().putLong(NAME, player.level().getGameTime() + NAMED);
		now.rest().putInt(LOAD, 0);
		now.rest().putBoolean(CARRYING, false);
		now.save(player);
		SparedFolk.anger(Side.EAST, player, 0L);
	}

	/** Loads carried so far today. */
	static int loads(Standing now) {
		return now.rest().getIntOr(LOAD, 0);
	}

	static void wage(ServerPlayer player) {
		Standing now = SparedBook.of(player);
		now.rest().putInt(LOAD, Integer.MIN_VALUE);
		now.save(player);
		Money.pay(player, Money.worth(WAGE));
	}

	/** They know who {@code player} is now. */
	static void blown(ServerLevel level, ServerPlayer player) {
		Standing now = SparedBook.of(player);
		now.rest().remove(NAME);
		now.wanted = true;
		now.save(player);
		SparedLaw.say(player, "blown", ChatFormatting.RED);
	}

	// ---------------------------------------------------------------- the yard

	private static InteractionResult use(Player who, Level level, InteractionHand hand, BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !(who instanceof ServerPlayer player) || !(level instanceof ServerLevel server) || !Spared.in(level) || !about(server, hit.getBlockPos())) {
			return InteractionResult.PASS;
		}
		BlockPos at = hit.getBlockPos();
		BlockState state = level.getBlockState(at);
		if (state.is(Blocks.BARREL)) {
			fill(server, at);
			hand(server, player);
			return InteractionResult.PASS;
		}
		Standing now = SparedBook.of(player);
		if (!named(player, now) || loads(now) < 0 || loads(now) >= LOADS || !state.is(Blocks.IRON_BLOCK) && !state.is(Blocks.BLAST_FURNACE)) {
			return InteractionResult.PASS;
		}
		boolean carrying = now.rest().getBooleanOr(CARRYING, false);
		if (state.is(Blocks.IRON_BLOCK) != carrying) {
			now.rest().putBoolean(CARRYING, !carrying);
			if (carrying) {
				now.rest().putInt(LOAD, loads(now) + 1);
			}
			now.save(player);
			server.playSound(null, at, carrying ? SoundEvents.LAVA_POP : SoundEvents.IRON_PLACE, SoundSource.BLOCKS, 1.2F, 0.7F);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spared." + (carrying ? "poured" : "lifted"), loads(now), LOADS).withStyle(ChatFormatting.YELLOW));
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	/** What's been made since is put away in the barrel at {@code at}: once a day for each. */
	private static void fill(ServerLevel level, BlockPos at) {
		String key = FILLED + at.asLong();
		long day = SparedLaw.day(level);
		if (SparedBook.read(level).getLongOr(key, -1L) == day || !(level.getBlockEntity(at) instanceof BarrelBlockEntity barrel)) {
			return;
		}
		SparedBook.write(level, book -> book.putLong(key, day));
		if (!barrel.isEmpty()) {
			return;
		}
		barrel.setItem(13, new ItemStack(PARTS, 1 + (level.getRandom().nextInt(3) == 0 ? 1 : 0)));
		barrel.setItem(4 + level.getRandom().nextInt(5), new ItemStack(Items.IRON_NUGGET, 4 + level.getRandom().nextInt(9)));
		barrel.setItem(18 + level.getRandom().nextInt(8), new ItemStack(level.getRandom().nextBoolean() ? Items.COPPER_INGOT : Items.REDSTONE, 2 + level.getRandom().nextInt(5)));
	}

	/** {@code player} has their hand in a barrel: one of theirs may see it. */
	private static void hand(ServerLevel level, ServerPlayer player) {
		if (player.isCreative()) {
			return;
		}
		double near = named(player, SparedBook.of(player)) ? SEEN_NAMED : SEEN;
		for (PathfinderMob mob : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(near), m -> m.isAlive() && m.hasLineOfSight(player))) {
			SparedFolk.Post post = SparedFolk.post(mob);
			if (post != null && post.side() == Side.EAST && !player.isInvisible()) {
				Speech.say(level, mob, Component.translatable("speech.jaymoskingdoms.spared.thief"), Speech.RED, 24.0);
				blown(level, player);
				return;
			}
		}
	}

	// ---------------------------------------------------------------- the free town's side of it

	/** Three of the west's hunters go along with {@code player}. Whether there was room for any. */
	static boolean band(ServerLevel level, ServerPlayer player) {
		int came = 0;
		for (int i = 0; i < BAND * 5 && came < BAND; i++) {
			double turn = level.getRandom().nextDouble() * Math.PI * 2.0;
			BlockPos at = SparedFolk.top(level, player.getX() + Math.cos(turn) * 4.0, player.getZ() + Math.sin(turn) * 4.0);
			if (at != null && Math.abs(at.getY() - player.getY()) < 6.0 && SparedFolk.friend(level, "band_" + player.getStringUUID() + "_" + came, Role.HUNTER, at, player)) {
				came++;
			}
		}
		return came > 0;
	}

	static int parts(ServerPlayer player) {
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			n += stack.is(PARTS) ? stack.getCount() : 0;
		}
		return n;
	}

	/** {@code player} hands the free town the parts it wants: the drones stay down a while. */
	static void hand(ServerPlayer player) {
		for (int i = 0; i < WANTS; i++) {
			SparedRoad.take(player, PARTS);
		}
		ground(player.level(), GROUNDED);
	}

	private static void ground(ServerLevel level, long ticks) {
		SparedBook.write(level, book -> book.putLong(DRONES, Math.max(book.getLongOr(DRONES, 0L), level.getGameTime() + ticks)));
	}

	/** Whether the east has no drones to send just now. */
	static boolean grounded(ServerLevel level) {
		return SparedBook.read(level).getLongOr(DRONES, 0L) > level.getGameTime();
	}

	// ---------------------------------------------------------------- the arms

	/** Whether the arms are broken, and he's his own again. */
	static boolean free(ServerLevel level) {
		return SparedBook.read(level).getBooleanOr(FREE, false);
	}

	static void freed(ServerLevel level, @Nullable ServerPlayer by) {
		arms = null;
		SparedBook.write(level, book -> book.putBoolean(FREE, true));
		ground(level, GROUNDED_ARMS);
		PathfinderMob boss = SparedFolk.about(BOSS);
		if (boss != null) {
			boss.setNoGravity(false);
			Speech.say(level, boss, Component.translatable("speech.jaymoskingdoms.spared.freed"), Speech.WHITE, 32.0);
		}
	}

	/** Whether they've got him just now, so he goes nowhere by himself. */
	static boolean carried() {
		return arms != null && arms.isAlive() && !arms.isRemoved();
	}

	// ---------------------------------------------------------------- every second

	static void tick(ServerLevel level, Country land) {
		if (level.getGameTime() % 20L != 13L) {
			return;
		}
		PathfinderMob boss = SparedFolk.about(BOSS);
		if (boss == null) {
			if (arms != null && (arms.isRemoved() || !arms.isAlive())) {
				arms = null;
			}
		} else if (!carried() && !free(level)) {
			arms = new SparedArms(ARMS_TYPE, level);
			arms.snapTo(boss.getX(), boss.getY(), boss.getZ(), boss.getYRot(), 0.0F);
			arms.setPersistenceRequired();
			level.addFreshEntity(arms);
		}
		long time = level.getGameTime();
		for (ServerPlayer player : level.players()) {
			UUID id = player.getUUID();
			if (!follows(player) || !level.canSeeSky(player.blockPosition().above())) {
				OVER_FOR.remove(id);
				continue;
			}
			if (OVER_FOR.merge(id, 20, Integer::sum) >= OVER && NEXT.getOrDefault(id, 0L) <= time && !grounded(level) && !ScoutDrones.warned(player, ScoutDrones.SPARED)) {
				Vec3 from = OutOfView.spot(level, player.position(), 30.0, 16.0, 10, 8, 12);
				if (from != null && ScoutDrones.spared(level, from, id) != null) {
					NEXT.put(id, time + DRONE_AGAIN);
				}
			}
		}
	}

	/** Whether the east's drones go after {@code player}: over the line in the open, wanted or gifted and out of order, and not on the road to the gate. */
	public static boolean follows(ServerPlayer player) {
		Country land = SparedPlan.now();
		if (land == null || !Spared.in(player.level()) || !player.isAlive() || player.isCreative() || player.isSpectator() || SparedPlan.side(player.getX(), player.getZ()) != Side.EAST) {
			return false;
		}
		Standing now = SparedBook.of(player);
		return !covered(player, now) && (now.wanted || !SparedGate.papers(player, now) && !land.road(player.getX(), player.getZ(), 10.0));
	}

	/** One of its drones has had a good look at {@code player}: two of the watch come to see for themselves. */
	public static void saw(ServerLevel level, ServerPlayer player) {
		Standing now = SparedBook.of(player);
		if (!now.wanted) {
			now.wanted = true;
			now.save(player);
			SparedLaw.say(player, "wanted", ChatFormatting.RED);
		}
		int came = 0;
		double way = level.getRandom().nextDouble() * Math.PI * 2.0;
		for (int i = 0; i < COME * 5 && came < COME; i++) {
			BlockPos at = SparedFolk.top(level, player.getX() + Math.cos(way + i * 0.2) * 26.0, player.getZ() + Math.sin(way + i * 0.2) * 26.0);
			if (at != null && Math.abs(at.getY() - player.getY()) < 14.0 && SparedFolk.loose(level, "sent_" + player.getStringUUID() + "_" + came, Role.GUARD, at, player)) {
				came++;
			}
		}
	}
}
