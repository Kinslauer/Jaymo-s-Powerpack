package com.jaymospowers.tinkering.smeltery;

import com.jaymospowers.tinkering.Tinkering;
import com.jaymospowers.tinkering.dangers.Cracks;
import com.jaymospowers.tinkering.dangers.ForgeDangers;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The smeltery's brain, in its controller. It checks the structure behind it (a seared floor and walls around an open
 * space up to {@link #MAX_SIZE} across and {@link #MAX_HEIGHT} high), melts what's put in (one item a slot, a slot a
 * block of space up to {@link #MAX_SLOTS}), burns lava for heat, alloys what it can, and holds the molten pool for the
 * drains' faucets. Things that fall in get melted too: items go into free slots, creatures cook into blood (and those
 * made of something into that too, {@link Melting#CREATURES}). (GTNH picks, the forge's dangers) Rain falling in wastes
 * its fuel and a thunderstorm puts it out; its seared bricks crack with use, and cracked ones leak.
 */
public class SmelteryEntity extends BlockEntity implements Container, MoltenHolder {
	/** Interior size across (each way) and up. */
	public static final int MAX_SIZE = 7, MAX_HEIGHT = 8;
	/** Item slots at most (one for each block of space inside). */
	public static final int MAX_SLOTS = 24;
	public static final int FUEL_SLOT = MAX_SLOTS, BUCKET_SLOT = MAX_SLOTS + 1, SIZE = MAX_SLOTS + 2;
	/** Molten metal each block of space holds (a block's worth). */
	static final int CAPACITY_PER_BLOCK = Molten.BLOCK;
	/** Lava it can hold for fuel (mB), what a bucket adds, and how many ticks of melting 1 mB lasts. */
	public static final int FUEL_MAX = 4000, FUEL_BUCKET = 1000, TICKS_PER_FUEL = 8;
	/** Alloy batches a tick at most. */
	static final int ALLOY_BATCHES = 2;
	/** How often the structure is checked (ticks), and the pool sent to players at most. */
	static final int CHECK_TICKS = 20, SYNC_TICKS = 5;
	/** Creatures inside: damage every second, and the blood each hit cooks out of them. */
	static final float COOK_DAMAGE = 2.0F;
	public static final int COOK_BLOOD = 20;
	/**
	 * (GTNH picks, the forge's dangers) Lava fuel (mB) lost each check while rain falls into it (it burns 1 mB every
	 * {@link #TICKS_PER_FUEL} melting ticks), the chance each finished melt cracks a seared brick, and each cracked brick's
	 * chance each check to leak {@link #LEAK_MB} of the bottom liquid.
	 */
	public static final int RAIN_FUEL_LOSS = 5;
	public static final float CRACK_CHANCE = 1 / 400F, LEAK_CHANCE = 1 / 40F;
	public static final int LEAK_MB = Molten.NUGGET;
	/** How long after a burn a creature stays held in the smeltery (an enderman can't teleport out). */
	static final int HELD_TICKS = 40;
	/** Creatures cooking in a smeltery, and until when (server thread only). */
	private static final Map<Entity, Long> COOKING = new WeakHashMap<>();

	/** This creature is cooking in a smeltery: it can't teleport out ({@code EndermanCookingMixin}). */
	public static boolean cooking(Entity entity) {
		Long until = COOKING.get(entity);
		return until != null && entity.level().getGameTime() <= until;
	}

	private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
	private final int[] progress = new int[MAX_SLOTS];
	private final Tank tank = new Tank();
	private int fuel;
	private int fuelTicks;
	private boolean formed;
	/** Inside corners (inclusive); valid while formed. */
	private BlockPos low = BlockPos.ZERO, high = BlockPos.ZERO;
	private int slots;
	private int ticks;
	private boolean dirty;
	/** (bellows) Melts faster until this game time. */
	private long blownUntil;
	/** (the forge's dangers) This storm has already cracked a brick. */
	private boolean stormCracked;
	/** (the forge's dangers) The seared bricks of its floor and walls, whole and cracked, as last checked. */
	private final List<BlockPos> whole = new ArrayList<>(), cracked = new ArrayList<>();

	/** What the screen shows: each slot's melting progress (0-100, or -1 when it can't melt), fuel, slots in use. */
	public final ContainerData data = new ContainerData() {
		@Override
		public int get(int index) {
			if (index < MAX_SLOTS) {
				return meltPercent(index);
			}
			return index == MAX_SLOTS ? fuel : slots;
		}

		@Override
		public void set(int index, int value) {
		}

		@Override
		public int getCount() {
			return MAX_SLOTS + 2;
		}
	};

	public SmelteryEntity(BlockPos pos, BlockState state) {
		super(Tinkering.SMELTERY_ENTITY, pos, state);
	}

	public Tank tank() {
		return tank;
	}

	public boolean formed() {
		return formed;
	}

	public BlockPos low() {
		return low;
	}

	public BlockPos high() {
		return high;
	}

	public int fuel() {
		return fuel;
	}

	private int meltPercent(int slot) {
		ItemStack stack = items.get(slot);
		Melting.Result result = stack.isEmpty() ? null : Melting.of(stack);
		if (result == null) {
			return stack.isEmpty() ? 0 : -1;
		}
		return Math.min(100, progress[slot] * 100 / result.ticks(stack));
	}

	public static void serverTick(Level level, BlockPos pos, BlockState state, SmelteryEntity smeltery) {
		smeltery.tick((ServerLevel) level, state);
	}

	private void tick(ServerLevel level, BlockState state) {
		if (ticks++ % CHECK_TICKS == 0) {
			checkStructure(level, state);
			if (formed) {
				leak(level);
				weather(level);
			}
			if (formed && fuel > 0) {
				ForgeDangers.working(level, worldPosition, low.offset(-1, -1, -1), high.offset(1, 0, 1));
			} else {
				ForgeDangers.cooled(level, worldPosition);
			}
		}
		takeFuel();
		boolean melting = false;
		if (formed && fuel > 0) {
			int speed = level.getGameTime() < blownUntil ? com.jaymospowers.tinkering.forge.BellowsBlock.MELT_SPEED : 1;
			for (int i = 0; i < slots; i++) {
				melting |= melt(i, speed);
			}
			if (ticks % 20 == 0) {
				cookInside(level);
			}
		}
		if (melting && ++fuelTicks >= TICKS_PER_FUEL) {
			fuelTicks = 0;
			fuel--;
			dirty = true;
		}
		if (formed && !foundry()) {
			alloy();
		}
		boolean lit = formed && fuel > 0;
		if (state.getValue(SmelteryBlock.LIT) != lit) {
			level.setBlock(worldPosition, state.setValue(SmelteryBlock.LIT, lit), Block.UPDATE_ALL);
		}
		if (dirty && ticks % SYNC_TICKS == 0) {
			dirty = false;
			setChanged();
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** Pours {@code amount} of {@code molten} straight into its pool (as much as there's room for); how much went in. */
	public int tipIn(Molten molten, int amount) {
		int in = tank.fill(molten, amount, false);
		if (in > 0) {
			dirty = true;
		}
		return in;
	}

	/** A lava bucket in the fuel slot goes in if there's room, and the empty bucket comes out. */
	private void takeFuel() {
		ItemStack in = items.get(FUEL_SLOT);
		ItemStack out = items.get(BUCKET_SLOT);
		if (in.is(Items.LAVA_BUCKET) && fuel + FUEL_BUCKET <= FUEL_MAX
			&& (out.isEmpty() || out.is(Items.BUCKET) && out.getCount() < out.getMaxStackSize())) {
			fuel += FUEL_BUCKET;
			items.set(FUEL_SLOT, ItemStack.EMPTY);
			if (out.isEmpty()) {
				items.set(BUCKET_SLOT, new ItemStack(Items.BUCKET));
			} else {
				out.grow(1);
			}
			dirty = true;
		}
	}

	/** Bellows blow into it: it melts faster until {@code until} (game time). */
	public void blow(long until) {
		blownUntil = Math.max(blownUntil, until);
	}

	/** One tick of melting a slot ({@code speed} ticks' worth); true if it's heating something. */
	private boolean melt(int slot, int speed) {
		ItemStack stack = items.get(slot);
		Melting.Result result = stack.isEmpty() ? null : Melting.of(stack);
		if (result == null) {
			progress[slot] = 0;
			return false;
		}
		if (progress[slot] < result.ticks(stack)) {
			progress[slot] = Math.min(result.ticks(stack), progress[slot] + speed);
			return true;
		}
		// (0.13) every liquid it holds (iron and gold for a paladin's helmet) goes in at once, or it waits for room
		if (tank.space() >= result.total()) {
			for (Melting.Input part : result.parts()) {
				tank.fill(part.molten(), part.amount(), false);
			}
			stack.shrink(1);
			progress[slot] = 0;
			dirty = true;
			if (level instanceof ServerLevel server && server.getRandom().nextFloat() < CRACK_CHANCE) {
				crackOne(server);
			}
		}
		return false;
	}

	// --- (GTNH picks, the forge's dangers) rain, cracks and leaks ---

	/**
	 * Rain falling in at the top: the lava fuel hisses away ({@link #RAIN_FUEL_LOSS} each check). A thunderstorm's
	 * downpour puts it out (the fuel is gone, and any put in goes too until the storm passes); the shock of the first
	 * dousing cracks a seared brick, once a storm.
	 */
	private void weather(ServerLevel level) {
		BlockPos open = new BlockPos((low.getX() + high.getX()) / 2, high.getY(), (low.getZ() + high.getZ()) / 2);
		boolean storm = ForgeDangers.storm(level, open);
		if (!storm && stormCracked) {
			stormCracked = false;
			dirty = true;
		}
		if (fuel <= 0) {
			return;
		}
		if (storm) {
			fuel = 0;
			dirty = true;
			ForgeDangers.hiss(level, open, true);
			if (!stormCracked) {
				stormCracked = true;
				crackOne(level);
			}
		} else if (ForgeDangers.wet(level, open)) {
			fuel = Math.max(0, fuel - RAIN_FUEL_LOSS);
			dirty = true;
			ForgeDangers.hiss(level, open, false);
		}
	}

	/** One of its whole seared bricks, at random, cracks. */
	private void crackOne(ServerLevel level) {
		if (!whole.isEmpty()) {
			BlockPos pos = whole.remove(level.getRandom().nextInt(whole.size()));
			if (Cracks.crack(level, pos)) {
				cracked.add(pos);
			}
		}
	}

	/** Each cracked brick now and then lets a little of the bottom liquid out: it drips down the outside and is lost. */
	private void leak(ServerLevel level) {
		for (BlockPos pos : cracked) {
			Tank.Layer bottom = tank.bottom();
			if (bottom == null) {
				return;
			}
			if (level.getRandom().nextFloat() < LEAK_CHANCE && tank.drain(bottom.molten, LEAK_MB, false) > 0) {
				dirty = true;
				level.sendParticles(ParticleTypes.DRIPPING_LAVA, pos.getX() + 0.5, pos.getY() + 0.3, pos.getZ() + 0.5, 4, 0.52, 0.3, 0.52, 0.0);
				level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0.4, 0.2, 0.4, 0.0);
				level.playSound(null, pos, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.4F, 0.8F + level.getRandom().nextFloat() * 0.3F);
			}
		}
	}

	/** A seared brick of the floor or walls, noted whole or cracked. */
	private void note(BlockPos pos, BlockState state) {
		if (state.is(Tinkering.SEARED_BRICKS)) {
			(state.getValue(SearedBricksBlock.CRACKED) ? cracked : whole).add(pos.immutable());
		}
	}

	/** A foundry: built of scorched bricks, and it never alloys what it melts. */
	private boolean foundry() {
		return getBlockState().is(SmelteryExtras.FOUNDRY);
	}

	private void alloy() {
		for (Melting.Alloy alloy : Melting.ALLOYS) {
			if (com.jaymospowers.tinkering.smithing.RealmSteels.realm(alloy.output())) {
				// (medieval picks) a realm steel is mixed only on purpose, in an alloyer by one who knows it (AlloyerEntity)
				continue;
			}
			for (int batch = 0; batch < ALLOY_BATCHES; batch++) {
				boolean ready = true;
				int used = 0;
				for (Melting.Input input : alloy.inputs()) {
					ready &= tank.amount(input.molten()) >= input.amount();
					used += input.amount();
				}
				if (!ready || alloy.amount() - used > tank.space()) {
					break;
				}
				for (Melting.Input input : alloy.inputs()) {
					tank.drain(input.molten(), input.amount(), false);
				}
				tank.fill(alloy.output(), alloy.amount(), false);
				dirty = true;
			}
		}
	}

	/** Items that fall in go into free slots; creatures inside cook, and what they lose becomes blood. */
	private void cookInside(ServerLevel level) {
		AABB inside = new AABB(low.getX(), low.getY(), low.getZ(), high.getX() + 1, high.getY() + 1, high.getZ() + 1);
		for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, inside)) {
			ItemStack stack = item.getItem();
			for (int i = 0; i < slots && !stack.isEmpty(); i++) {
				if (items.get(i).isEmpty() && Melting.of(stack) != null) {
					items.set(i, stack.split(1));
					progress[i] = 0;
				}
			}
			if (stack.isEmpty()) {
				item.discard();
			}
		}
		for (LivingEntity living : level.getEntitiesOfClass(LivingEntity.class, inside, LivingEntity::isAlive)) {
			// (GTNH picks, the forge's dangers) creatures made of something melt into it too, a blaze in spite of the fire
			Melting.Creature made = Melting.creature(living);
			if (living.fireImmune() && made == null) {
				continue;
			}
			DamageSource heat = living.fireImmune() ? level.damageSources().generic() : level.damageSources().lava();
			COOKING.put(living, level.getGameTime() + HELD_TICKS);
			if (living.hurtServer(level, heat, COOK_DAMAGE) && !(living instanceof Player)) {
				tank.fill(Molten.BLOOD, COOK_BLOOD, false);
				if (made != null) {
					tank.fill(made.molten(), made.perBurn(), false);
				}
				dirty = true;
			}
		}
	}

	// --- the structure ---

	private void checkStructure(ServerLevel level, BlockState state) {
		Direction inward = state.getValue(HorizontalDirectionalBlock.FACING).getOpposite();
		Direction side = inward.getClockWise();
		BlockPos start = worldPosition.relative(inward);
		boolean ok = level.isEmptyBlock(start);
		int left = 0, right = 0, depth = 0;
		if (ok) {
			left = reach(level, start, side.getOpposite());
			right = reach(level, start, side);
			depth = reach(level, start, inward) + 1;
			ok = left + right + 1 <= MAX_SIZE && depth <= MAX_SIZE;
		}
		int height = 0;
		List<BlockPos> drains = new ArrayList<>();
		whole.clear();
		cracked.clear();
		if (ok) {
			// the floor under the bottom layer
			for (int d = 0; d < depth && ok; d++) {
				for (int s = -left; s <= right && ok; s++) {
					BlockPos floor = start.relative(inward, d).relative(side, s).below();
					BlockState under = level.getBlockState(floor);
					ok = under.is(foundry() ? SmelteryExtras.SCORCHED_BRICKS : Tinkering.SEARED_BRICKS);
					note(floor, under);
				}
			}
			while (ok && height < MAX_HEIGHT) {
				int wholeBefore = whole.size(), crackedBefore = cracked.size();
				if (!layer(level, start.above(height), inward, side, left, right, depth, drains)) {
					// a failed (part-built) layer above the top isn't part of it: forget the bricks it noted
					whole.subList(wholeBefore, whole.size()).clear();
					cracked.subList(crackedBefore, cracked.size()).clear();
					break;
				}
				height++;
			}
			ok = height > 0;
		}
		if (!ok) {
			whole.clear();
			cracked.clear();
		}
		boolean was = formed;
		formed = ok;
		if (ok) {
			BlockPos a = start.relative(side, -left), b = start.relative(inward, depth - 1).relative(side, right).above(height - 1);
			low = new BlockPos(Math.min(a.getX(), b.getX()), a.getY(), Math.min(a.getZ(), b.getZ()));
			high = new BlockPos(Math.max(a.getX(), b.getX()), b.getY(), Math.max(a.getZ(), b.getZ()));
			int volume = (left + right + 1) * depth * height;
			slots = Math.min(volume, MAX_SLOTS);
			tank.setCapacity(volume * CAPACITY_PER_BLOCK);
			for (BlockPos drain : drains) {
				if (level.getBlockEntity(drain) instanceof DrainEntity entity) {
					entity.setController(worldPosition);
				}
			}
		} else {
			slots = 0;
		}
		if (was != formed || ok) {
			dirty = true;
		}
	}

	/** Open blocks from here that way (not counting this one), up to the size limit. */
	private static int reach(Level level, BlockPos from, Direction way) {
		int n = 0;
		while (n < MAX_SIZE && level.isEmptyBlock(from.relative(way, n + 1))) {
			n++;
		}
		return n;
	}

	/** One layer: open inside, seared (a foundry: scorched) walls all round (corners don't matter). */
	private boolean layer(Level level, BlockPos start, Direction inward, Direction side, int left, int right, int depth,
		List<BlockPos> drains) {
		for (int d = 0; d < depth; d++) {
			for (int s = -left; s <= right; s++) {
				if (!level.isEmptyBlock(start.relative(inward, d).relative(side, s))) {
					return false;
				}
			}
			if (!wall(level, start.relative(inward, d).relative(side, -left - 1), drains)
				|| !wall(level, start.relative(inward, d).relative(side, right + 1), drains)) {
				return false;
			}
		}
		for (int s = -left; s <= right; s++) {
			if (!wall(level, start.relative(inward, -1).relative(side, s), drains)
				|| !wall(level, start.relative(inward, depth).relative(side, s), drains)) {
				return false;
			}
		}
		return true;
	}

	private boolean wall(Level level, BlockPos pos, List<BlockPos> drains) {
		if (pos.equals(worldPosition)) {
			return true;
		}
		BlockState state = level.getBlockState(pos);
		boolean foundry = foundry();
		if (state.is(foundry ? SmelteryExtras.SCORCHED_DRAIN : Tinkering.DRAIN)) {
			drains.add(pos);
			return true;
		}
		if (!foundry) {
			note(pos, state);
		}
		return foundry ? state.is(SmelteryExtras.SCORCHED_BRICKS) || state.is(SmelteryExtras.SCORCHED_GLASS)
			: state.is(Tinkering.SEARED_BRICKS) || state.is(Tinkering.SEARED_GLASS);
	}

	// --- the screen and faucets ---

	public int slots() {
		return slots;
	}

	/** A player clicked a liquid in the screen: it goes to the bottom, so the faucets pour it next. */
	public void toBottom(int index) {
		tank.toBottom(index);
		dirty = true;
	}

	@Override
	public @Nullable Molten offers() {
		Tank.Layer bottom = tank.bottom();
		return bottom == null ? null : bottom.molten;
	}

	/** A faucet takes some of the bottom liquid. */
	@Override
	public int drain(Molten molten, int amount) {
		int taken = tank.drain(molten, amount, false);
		if (taken > 0) {
			dirty = true;
		}
		return taken;
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (level != null) {
			Containers.dropContents(level, pos, items);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		items.clear();
		ContainerHelper.loadAllItems(input, items);
		tank.load(input);
		fuel = input.getIntOr("fuel", 0);
		stormCracked = input.getBooleanOr("storm_cracked", false);
		formed = input.getBooleanOr("formed", false);
		low = BlockPos.of(input.getLongOr("low", 0L));
		high = BlockPos.of(input.getLongOr("high", 0L));
		slots = input.getIntOr("slots", 0);
		int[] saved = input.getIntArray("progress").orElse(new int[0]);
		System.arraycopy(saved, 0, progress, 0, Math.min(saved.length, progress.length));
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		ContainerHelper.saveAllItems(output, items, true);
		saveShared(output);
		output.putIntArray("progress", progress.clone());
	}

	private void saveShared(ValueOutput output) {
		tank.save(output);
		output.putInt("fuel", fuel);
		output.putBoolean("storm_cracked", stormCracked);
		output.putBoolean("formed", formed);
		output.putLong("low", low.asLong());
		output.putLong("high", high.asLong());
		output.putInt("slots", slots);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
		saveShared(output);
		return output.buildResult();
	}

	// --- as a container (the screen's slots, and hoppers) ---

	@Override
	public int getContainerSize() {
		return SIZE;
	}

	@Override
	public boolean isEmpty() {
		return items.stream().allMatch(ItemStack::isEmpty);
	}

	@Override
	public ItemStack getItem(int slot) {
		return items.get(slot);
	}

	@Override
	public ItemStack removeItem(int slot, int count) {
		ItemStack removed = ContainerHelper.removeItem(items, slot, count);
		if (slot < MAX_SLOTS && items.get(slot).isEmpty()) {
			progress[slot] = 0;
		}
		setChanged();
		return removed;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		return ContainerHelper.takeItem(items, slot);
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		items.set(slot, stack);
		if (slot < MAX_SLOTS) {
			progress[slot] = 0;
		}
		setChanged();
	}

	@Override
	public int getMaxStackSize() {
		return 64;
	}

	@Override
	public boolean canPlaceItem(int slot, ItemStack stack) {
		if (slot < MAX_SLOTS) {
			return slot < slots && items.get(slot).isEmpty() && Melting.of(stack) != null;
		}
		return slot == FUEL_SLOT && stack.is(Items.LAVA_BUCKET);
	}

	@Override
	public boolean stillValid(Player player) {
		return Container.stillValidBlockEntity(this, player);
	}

	@Override
	public void clearContent() {
		items.clear();
	}

	/** For the client: the pool as last sent. */
	public Tank.@Nullable Layer layer(int index) {
		return index >= 0 && index < tank.layers().size() ? tank.layers().get(index) : null;
	}
}
