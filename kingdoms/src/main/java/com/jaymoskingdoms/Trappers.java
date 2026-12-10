package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The farmstead trapper's own work (Andy's picks t1 to t3, 2026-12-10). Homesteads gives the trade ("home_steader", shown
 * Trapper) and its Tanning Rack; the work is ours.
 * <ul>
 * <li><b>Snares</b> (t1): at dusk they lay {@link #SNARES_MOST} snares ({@link SnareBlock}, our own: two stakes and a
 * cord loop) on the ground near home where small game goes, and walk round them at dawn. A rabbit or a chicken that steps
 * into a set snare is caught and held there for real, but only where there's game to spare: with fewer than
 * {@link #SPARE} others of its kind about it slips the loop, so the land isn't trapped out. At dawn they kill what's held,
 * carry the body home (or gather what it left without Kitchen) and take the snares up. A player who steps in one is held
 * a moment ({@link #HELD_TICKS}) and it's sprung. A player may spring one by hand or take it up; if it's someone else's
 * and any villager sees it done, that's theft: its trapper thinks less of them ({@link #THEFT_HEARTS}) and the one who saw
 * says so.</li>
 * <li><b>Hunts</b> (t2): every {@link #HUNT_DAYS} days they go after game like a town's hunter ({@link Hunters#pastime}:
 * wild game only, never on a realm's land or a homestead, never named or on a lead).</li>
 * <li><b>Skins and tans at the rack</b> (t3): a catch carried home is cut up beside the Tanning Rack (Kitchen's corpses);
 * its hide (and spare rotten flesh from the chests) hangs on the rack for a day where it can be seen, and then it's
 * leather in the chests. While something hangs there, their work at the rack is scraping it (TownWork).</li>
 * </ul>
 */
final class Trappers {
	/** Snares laid a dusk; game to spare (others of its kind within {@link #SPARE_RANGE}) for a catch to hold. */
	static final int SNARES_MOST = 3, SPARE = 2;
	static final double SPARE_RANGE = 24.0;
	/** Snares laid this far round home at most, and not nearer than this. */
	static final int LAY_RANGE = 24, LAY_LEAST = 6;
	/** Dusk (lay) and dawn (check) times of day. */
	static final long DUSK_FROM = 11000L, DUSK_TO = 12800L, DAWN_FROM = 23200L, DAWN_TO = 1800L;
	/** A player caught in one is held this long (ticks). */
	static final int HELD_TICKS = 30;
	static final int THEFT_HEARTS = -3;
	static final double WITNESS_RANGE = 24.0;
	/** Days between hunts. */
	static final int HUNT_DAYS = 2;
	/** A hide hangs on the rack this long (ticks: a day). */
	static final long HANG_TICKS = 24000L;
	/** Rotten flesh hung at a time (it comes down as one leather). */
	static final int FLESH = 4;
	static final int EVERY = 5;
	static final double REACH = 2.0, WALK = 0.6;
	static final long GIVE_UP = 1200L;
	static final int LINES = 3;
	static final double SPEECH_RANGE = 12.0;
	private static final String RACK_TAG = "jaymoskingdoms.rack_hide";

	public static final BooleanProperty SET = BooleanProperty.create("set");
	public static Block SNARE;
	public static Item SNARE_ITEM;

	/** A snare's owner (a trapper's id), by the snare's place. Saved. */
	static final AttachmentType<Map<String, String>> OWNERS = AttachmentRegistry.create(JaymosKingdoms.id("snare_owners"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING)));

	/** What hangs on a tanning rack: the item, how many, and when it comes down as leather. */
	record Hanging(BlockPos rack, Item item, int count, long until, int steading) {
		static final Codec<Hanging> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("rack").forGetter(Hanging::rack),
			BuiltInRegistries.ITEM.byNameCodec().fieldOf("item").forGetter(Hanging::item),
			Codec.INT.fieldOf("count").forGetter(Hanging::count),
			Codec.LONG.fieldOf("until").forGetter(Hanging::until),
			Codec.INT.optionalFieldOf("steading", 0).forGetter(Hanging::steading)).apply(i, Hanging::new));
	}

	/** On the Overworld: what hangs on each rack. Saved. */
	static final AttachmentType<List<Hanging>> RACKS = AttachmentRegistry.create(JaymosKingdoms.id("tanning_racks"),
		builder -> builder.persistent(Hanging.CODEC.listOf()));

	private static final int IDLE = 0, LAY = 1, CHECK = 2, CARRY = 3;

	private static final class Job {
		int phase = IDLE;
		final List<BlockPos> todo = new ArrayList<>();
		@Nullable Entity body;
		final List<ItemStack> bag = new ArrayList<>();
		long started, next;
	}

	private static final Map<UUID, Job> JOBS = new HashMap<>();
	/** Day of the last dusk round, dawn round and hunt, by trapper. */
	private static final Map<UUID, long[]> DONE = new HashMap<>();
	/** The animal each sprung snare holds. */
	private static final Map<BlockPos, UUID> HELD = new HashMap<>();

	private Trappers() {
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("snare"));
		SNARE = Registry.register(BuiltInRegistries.BLOCK, key, new SnareBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD)
			.noCollision().instabreak().sound(SoundType.WOOD).noOcclusion().setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("snare"));
		SNARE_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(SNARE, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		ServerTickEvents.END_SERVER_TICK.register(Trappers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			DONE.clear();
			HELD.clear();
		});
	}

	/** {@code v} is out at their snares or carrying a catch home. */
	static boolean busy(Villager v) {
		Job j = JOBS.get(v.getUUID());
		return j != null && j.phase != IDLE;
	}

	/** (Hails) What {@code v} says while at the snares, else null. */
	static @Nullable Component line(ServerLevel level, Villager v) {
		Job j = JOBS.get(v.getUUID());
		if (j == null || j.phase == IDLE) {
			return null;
		}
		String what = j.phase == LAY ? "lay" : j.phase == CHECK ? "check" : "carry";
		return Component.translatable("hail.jaymoskingdoms.doing.snares." + what + "." + level.getRandom().nextInt(LINES));
	}

	/** (TownWork) Something hangs on the rack at {@code site}: the trapper's work there is scraping it. */
	static boolean tending(ServerLevel level, BlockPos site) {
		for (Hanging h : racks(level.getServer())) {
			if (h.rack().equals(site)) {
				return true;
			}
		}
		return false;
	}

	// ---- the snare ------------------------------------------------------------------------------------------------------

	private static Map<String, String> owners(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(OWNERS, Map.of());
	}

	private static @Nullable UUID owner(ServerLevel level, BlockPos pos) {
		String o = owners(level.getServer()).get(Long.toString(pos.asLong()));
		return o == null ? null : UUID.fromString(o);
	}

	private static void own(ServerLevel level, BlockPos pos, @Nullable UUID who) {
		Map<String, String> all = new HashMap<>(owners(level.getServer()));
		if (who == null) {
			all.remove(Long.toString(pos.asLong()));
		} else {
			all.put(Long.toString(pos.asLong()), who.toString());
		}
		Factions.level(level.getServer()).setAttached(OWNERS, Map.copyOf(all));
	}

	/** A snare: two stakes and a cord, its loop raised while set, lying slack once sprung. Nothing stands on it. */
	static final class SnareBlock extends Block {
		private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 5.0, 14.0);

		SnareBlock(Properties properties) {
			super(properties);
			this.registerDefaultState(this.stateDefinition.any().setValue(SET, true));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(SET);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}

		@Override
		protected boolean canSurvive(BlockState state, net.minecraft.world.level.LevelReader level, BlockPos pos) {
			return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
		}

		@Override
		protected BlockState updateShape(BlockState state, net.minecraft.world.level.LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks,
			BlockPos pos, Direction direction, BlockPos neighbourPos, BlockState neighbour, net.minecraft.util.RandomSource random) {
			// (its ground dug out from under it: it comes up)
			return direction == Direction.DOWN && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState()
				: super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
		}

		@Override
		protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier applier, boolean intersects) {
			if (!(level instanceof ServerLevel server) || !(entity instanceof LivingEntity living) || entity.isSpectator()) {
				return;
			}
			UUID held = HELD.get(pos);
			if (held != null && held.equals(entity.getUUID())) {
				// (the loop round its leg: it isn't going anywhere)
				entity.makeStuckInBlock(state, new Vec3(0.02, 0.75, 0.02));
				return;
			}
			if (!state.getValue(SET)) {
				return;
			}
			if (entity instanceof Player player) {
				// (caught by the foot a moment, and it's sprung)
				player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, HELD_TICKS, 6, false, false, true));
				spring(server, pos, state);
				return;
			}
			if (smallGame(living) && spare(server, living)) {
				HELD.put(pos.immutable(), entity.getUUID());
				spring(server, pos, state);
			}
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (!state.getValue(SET)) {
				return InteractionResult.PASS;
			}
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
				// (sprung by hand: someone else's, that's theft if it's seen)
				spring(server, pos, state);
				theft(server, sp, pos);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp) {
				theft(server, sp, pos);
				own(server, pos, null);
				HELD.remove(pos);
			}
			return super.playerWillDestroy(level, pos, state, player);
		}
	}

	private static void spring(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state.setValue(SET, false), Block.UPDATE_ALL);
		level.playSound(null, pos, SoundEvents.TRIPWIRE_CLICK_OFF, SoundSource.BLOCKS, 0.8F, 1.2F);
	}

	private static boolean smallGame(LivingEntity e) {
		return (e instanceof Rabbit || e instanceof Chicken) && e instanceof Animal a && ForestRangers.wild(a);
	}

	/** Enough others of its kind about that one taken won't empty the land of them. */
	private static boolean spare(ServerLevel level, LivingEntity caught) {
		return level.getEntitiesOfClass(caught.getClass(), caught.getBoundingBox().inflate(SPARE_RANGE), e -> e != caught && e.isAlive()).size() >= SPARE;
	}

	/** {@code player} sprang or took up a snare at {@code pos} that isn't theirs: if any villager saw, it's theft. */
	private static void theft(ServerLevel level, ServerPlayer player, BlockPos pos) {
		UUID owner = owner(level, pos);
		if (owner == null || owner.equals(player.getUUID())) {
			return;
		}
		List<Villager> saw = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(WITNESS_RANGE),
			v -> v.isAlive() && !v.isSleeping() && v.hasLineOfSight(player));
		if (saw.isEmpty()) {
			return;
		}
		if (level.getEntity(owner) instanceof Villager trapper) {
			McaCompat.hearts(trapper, player, THEFT_HEARTS);
		}
		Speech.say(level, saw.getFirst(), Component.translatable("snare.jaymoskingdoms.theft." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SPEECH_RANGE);
	}

	// ---- the trapper's day --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		long day = Festivals.day(level);
		Set<UUID> seen = new HashSet<>();
		for (Steadings.Steading s : Steadings.all()) {
			for (Villager v : Steadings.folk(level, s.faction(), 0.0)) {
				if (v.isBaby() || HomesteadTrades.of(v) != HomesteadTrades.TRAPPER) {
					continue;
				}
				seen.add(v.getUUID());
				Job j = JOBS.computeIfAbsent(v.getUUID(), id -> new Job());
				if (j.phase == IDLE) {
					if (now % 40 == 0) {
						start(level, s, v, j, t, day, now);
					}
				} else if (!step(level, s, v, j, now) || now - j.started > GIVE_UP * 3) {
					finish(level, s, v, j);
				}
			}
			if (now % 200 == 0) {
				racks(level, s, now);
			}
		}
		JOBS.keySet().removeIf(id -> !seen.contains(id));
		if (now % 200 == 0) {
			HELD.entrySet().removeIf(e -> !(level.getEntity(e.getValue()) instanceof LivingEntity l) || !l.isAlive()
				|| !level.getBlockState(e.getKey()).is(SNARE));
		}
	}

	private static boolean free(Villager v) {
		return Routines.idle(v) && !Routines.busy(v) && !Meals.eating(v) && !SteadingTrips.away(v) && !Downed.isDowned(v) && !Hunters.busy(v);
	}

	private static void start(ServerLevel level, Steadings.Steading s, Villager v, Job j, long t, long day, long now) {
		long[] done = DONE.computeIfAbsent(v.getUUID(), id -> new long[] {-1L, -1L, -1L});
		boolean dawn = t >= DAWN_FROM || t < DAWN_TO;
		if (v.isSleeping() && !dawn || !v.isSleeping() && !free(v)) {
			return;
		}
		BlockPos home = home(level, s, v);
		if (dawn && done[1] != day) {
			done[1] = day;
			j.todo.clear();
			j.todo.addAll(snaresOf(level, v));
			if (!j.todo.isEmpty()) {
				if (v.isSleeping()) {
					v.stopSleeping();
				}
				begin(v, j, CHECK, now);
			}
			return;
		}
		if (t >= DUSK_FROM && t < DUSK_TO && done[0] != day && snaresOf(level, v).isEmpty()) {
			done[0] = day;
			j.todo.clear();
			j.todo.addAll(spots(level, home));
			if (!j.todo.isEmpty()) {
				ErrandWork.hold(v, SNARE_ITEM);
				begin(v, j, LAY, now);
			}
			return;
		}
		// (t2) a hunt every couple of days, by day, like a town's hunter
		if (t >= 1000L && t < 8000L && (done[2] < 0 || day - done[2] >= HUNT_DAYS) && Hunters.pastime(level, s.faction(), v)) {
			done[2] = day;
		}
	}

	private static void begin(Villager v, Job j, int phase, long now) {
		j.phase = phase;
		j.started = now;
		j.next = now;
		walk(v, j.todo.getFirst());
	}

	/** One think at the round: false once it's over. */
	private static boolean step(ServerLevel level, Steadings.Steading s, Villager v, Job j, long now) {
		if (Downed.isDowned(v)) {
			return false;
		}
		if (j.phase == CARRY) {
			BlockPos rack = rack(level, s, v);
			if (v.position().distanceToSqr(Vec3.atBottomCenterOf(rack)) <= REACH * REACH * 4 || now - j.started > GIVE_UP) {
				home(level, s, v, j, rack);
				return false;
			}
			if (now % 20 == 0 || v.getNavigation().isDone()) {
				walk(v, rack);
			}
			return true;
		}
		if (j.todo.isEmpty()) {
			if (j.body != null || !j.bag.isEmpty()) {
				j.phase = CARRY;
				j.started = now;
				walk(v, rack(level, s, v));
				return true;
			}
			return false;
		}
		BlockPos at = j.todo.getFirst();
		if (v.position().distanceToSqr(Vec3.atBottomCenterOf(at)) > REACH * REACH) {
			if (now - j.next > GIVE_UP / 2) {
				j.todo.removeFirst();
				j.next = now;
			} else if (now % 20 == 0 || v.getNavigation().isDone()) {
				walk(v, at);
			}
			return true;
		}
		v.getNavigation().stop();
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (j.phase == LAY) {
			if (level.getBlockState(at).canBeReplaced() && SNARE.defaultBlockState().canSurvive(level, at)) {
				level.setBlock(at, SNARE.defaultBlockState(), Block.UPDATE_ALL);
				own(level, at, v.getUUID());
				level.playSound(null, at, SoundEvents.TRIPWIRE_ATTACH, SoundSource.BLOCKS, 0.8F, 1.0F);
			}
		} else {
			take(level, v, j, at);
		}
		j.todo.removeFirst();
		j.next = now;
		if (!j.todo.isEmpty()) {
			walk(v, j.todo.getFirst());
		}
		return true;
	}

	/** At a snare at dawn: whatever it holds killed and taken, and the snare up. */
	private static void take(ServerLevel level, Villager v, Job j, BlockPos at) {
		UUID heldId = HELD.remove(at);
		if (heldId != null && level.getEntity(heldId) instanceof LivingEntity caught && caught.isAlive()) {
			Vec3 where = caught.position();
			caught.hurtServer(level, level.damageSources().mobAttack(v), caught.getMaxHealth() * 4.0F);
			Entity body = KitchenCompat.makesCorpses() ? KitchenCompat.freeCorpseNear(level, where, 2.0) : null;
			if (body != null && j.body == null && KitchenCompat.carry(body, v)) {
				j.body = body;
			} else {
				for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(BlockPos.containing(where)).inflate(2.0), ItemEntity::isAlive)) {
					j.bag.add(drop.getItem().copy());
					drop.discard();
				}
			}
		}
		if (level.getBlockState(at).is(SNARE)) {
			level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		}
		own(level, at, null);
	}

	private static void finish(ServerLevel level, Steadings.Steading s, Villager v, Job j) {
		if (j.body != null && KitchenCompat.carrier(j.body) == v) {
			KitchenCompat.throwAt(j.body, v.position());
		}
		for (ItemStack stack : j.bag) {
			ItemStack left = Storage.loaded(level, s.faction()) ? Storage.put(level, s.faction(), stack.copy()) : stack.copy();
			if (!left.isEmpty()) {
				NpcPockets.give(level, v, left);
			}
		}
		j.bag.clear();
		j.body = null;
		j.todo.clear();
		j.phase = IDLE;
		ErrandWork.letGo(v);
	}

	/** Home with the catch: cut up beside the rack (Kitchen's), the hide hung, the meat put by. */
	private static void home(ServerLevel level, Steadings.Steading s, Villager v, Job j, BlockPos rack) {
		List<ItemStack> got = new ArrayList<>(j.bag);
		j.bag.clear();
		if (j.body != null && !j.body.isRemoved()) {
			if (KitchenCompat.carrier(j.body) == v) {
				KitchenCompat.throwAt(j.body, Vec3.atBottomCenterOf(rack.relative(Direction.Plane.HORIZONTAL.getRandomDirection(level.getRandom()))));
			}
			got.addAll(KitchenCompat.butcherWhereLies(j.body));
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		j.body = null;
		for (ItemStack stack : got) {
			if (hide(stack) && hang(level, s, rack, stack.getItem(), stack.getCount())) {
				continue;
			}
			j.bag.add(stack);
		}
	}

	private static boolean hide(ItemStack s) {
		return s.is(Items.RABBIT_HIDE) || BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().contains("hide");
	}

	/** {@code count} of {@code item} hung on the rack at {@code rack} for a day, where it can be seen; false if the rack's taken. */
	private static boolean hang(ServerLevel level, Steadings.Steading s, BlockPos rack, Item item, int count) {
		if (!isRack(level, rack)) {
			return false;
		}
		List<Hanging> all = new ArrayList<>(racks(level.getServer()));
		for (Hanging h : all) {
			if (h.rack().equals(rack)) {
				return false;
			}
		}
		all.add(new Hanging(rack.immutable(), item, count, level.getGameTime() + HANG_TICKS, s.faction().id()));
		Factions.level(level.getServer()).setAttached(RACKS, List.copyOf(all));
		show(level, rack, item);
		level.playSound(null, rack, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.7F, 0.9F);
		return true;
	}

	private static List<Hanging> racks(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(RACKS, List.of());
	}

	/** {@code s}'s racks: a hide whose day is up taken down as leather; spare rotten flesh hung on an empty one. */
	private static void racks(ServerLevel level, Steadings.Steading s, long now) {
		List<Hanging> all = new ArrayList<>(racks(level.getServer()));
		boolean changed = false;
		for (Hanging h : List.copyOf(all)) {
			if (h.steading() != s.faction().id() || !Loaded.made(level, h.rack())) {
				continue;
			}
			if (displayAt(level, h.rack()) == null && now < h.until()) {
				show(level, h.rack(), h.item());
			}
			if (now < h.until()) {
				continue;
			}
			all.remove(h);
			changed = true;
			Entity d = displayAt(level, h.rack());
			if (d != null) {
				d.discard();
			}
			int leather = h.item() == Items.RABBIT_HIDE || h.item() == Items.ROTTEN_FLESH ? Math.max(1, h.count() / FLESH) : h.count();
			ItemStack out = new ItemStack(Items.LEATHER, leather);
			ItemStack left = Storage.loaded(level, s.faction()) ? Storage.put(level, s.faction(), out) : out;
			if (!left.isEmpty()) {
				Block.popResource(level, h.rack().above(), left);
			}
		}
		if (changed) {
			Factions.level(level.getServer()).setAttached(RACKS, List.copyOf(all));
		}
		// (spare rotten flesh: it goes on the rack too, t3)
		for (Villager v : Steadings.folk(level, s.faction(), 0.0)) {
			if (HomesteadTrades.of(v) != HomesteadTrades.TRAPPER) {
				continue;
			}
			BlockPos rack = jobSite(level, v);
			if (rack != null && isRack(level, rack) && !tending(level, rack) && Storage.loaded(level, s.faction())) {
				ItemStack hide = Storage.take(level, s.faction(), Trappers::hide, 64);
				if (hide.isEmpty() && Storage.count(level, s.faction(), Items.ROTTEN_FLESH) >= FLESH) {
					hide = Storage.take(level, s.faction(), Items.ROTTEN_FLESH, FLESH);
				}
				if (!hide.isEmpty() && !hang(level, s, rack, hide.getItem(), hide.getCount())) {
					Storage.put(level, s.faction(), hide);
				}
			}
		}
	}

	/** The thing shown hanging on {@code rack}: an item display over it, tagged ours. */
	private static void show(ServerLevel level, BlockPos rack, Item item) {
		Display.ItemDisplay display = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
		if (display == null) {
			return;
		}
		CompoundTag tag = new CompoundTag();
		ItemStack.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), new ItemStack(item))
			.result().ifPresent(i -> tag.put("item", i));
		tag.putString("item_display", "fixed");
		CompoundTag transform = new CompoundTag();
		transform.put("translation", floats(0.0F, 0.0F, 0.0F));
		transform.put("left_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
		transform.put("scale", floats(0.7F, 0.7F, 0.7F));
		transform.put("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
		tag.put("transformation", transform);
		display.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		display.addTag(RACK_TAG);
		display.snapTo(rack.getX() + 0.5, rack.getY() + 0.75, rack.getZ() + 0.5, 0.0F, 0.0F);
		level.addFreshEntity(display);
	}

	private static @Nullable Entity displayAt(ServerLevel level, BlockPos rack) {
		List<Display.ItemDisplay> found = level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(rack).inflate(0.5),
			d -> d.entityTags().contains(RACK_TAG));
		return found.isEmpty() ? null : found.getFirst();
	}

	private static ListTag floats(float... values) {
		ListTag list = new ListTag();
		for (float value : values) {
			list.add(FloatTag.valueOf(value));
		}
		return list;
	}

	// ---- places ---------------------------------------------------------------------------------------------------------------

	/** The snares {@code v} has out. */
	private static List<BlockPos> snaresOf(ServerLevel level, Villager v) {
		List<BlockPos> out = new ArrayList<>();
		String me = v.getUUID().toString();
		for (Map.Entry<String, String> e : owners(level.getServer()).entrySet()) {
			if (e.getValue().equals(me)) {
				BlockPos p = BlockPos.of(Long.parseLong(e.getKey()));
				if (Loaded.made(level, p) && level.getBlockState(p).is(SNARE)) {
					out.add(p);
				} else if (Loaded.made(level, p)) {
					own(level, p, null);
				}
			}
		}
		return out;
	}

	/** Where to lay tonight's snares: open grass round home, nearest the small game about, never on a realm's land or a homestead. */
	private static List<BlockPos> spots(ServerLevel level, BlockPos home) {
		List<BlockPos> out = new ArrayList<>();
		List<Animal> game = level.getEntitiesOfClass(Animal.class, new AABB(home).inflate(LAY_RANGE), a -> smallGame(a));
		var random = level.getRandom();
		for (int tries = 0; tries < 40 && out.size() < SNARES_MOST; tries++) {
			BlockPos near = !game.isEmpty() && random.nextBoolean() ? game.get(random.nextInt(game.size())).blockPosition()
				: home.offset(random.nextInt(LAY_RANGE * 2 + 1) - LAY_RANGE, 0, random.nextInt(LAY_RANGE * 2 + 1) - LAY_RANGE);
			BlockPos p = near.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2);
			if (!Loaded.made(level, p)) {
				continue;
			}
			p = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p);
			if (p.distSqr(home) < LAY_LEAST * LAY_LEAST || !level.getBlockState(p).isAir() || !level.getBlockState(p.below()).is(BlockTags.DIRT)
				|| Theft.lawAt(level, p) != null || Homesteads.ownerAt(level, p) != null || out.stream().anyMatch(o -> o.closerThan(near, 4))) {
				continue;
			}
			out.add(p.immutable());
		}
		return out;
	}

	private static @Nullable BlockPos jobSite(ServerLevel level, Villager v) {
		return v.getBrain().getMemoryInternal(MemoryModuleType.JOB_SITE).filter(g -> g.dimension() == level.dimension())
			.map(GlobalPos::pos).orElse(null);
	}

	private static BlockPos rack(ServerLevel level, Steadings.Steading s, Villager v) {
		BlockPos site = jobSite(level, v);
		return site != null ? site : home(level, s, v);
	}

	/** A Homesteads Tanning Rack stands at {@code pos}. */
	private static boolean isRack(ServerLevel level, BlockPos pos) {
		Block bench = HomesteadTrades.TRAPPER.benchBlock();
		return bench != null && Loaded.made(level, pos) && level.getBlockState(pos).is(bench);
	}

	private static BlockPos home(ServerLevel level, Steadings.Steading s, Villager v) {
		return McaCompat.home(v).filter(h -> h.dimension() == level.dimension()).map(GlobalPos::pos).orElse(s.faction().seat());
	}

	private static void walk(Villager v, BlockPos to) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, to, (float) WALK, 1);
	}
}
