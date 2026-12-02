package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Hearthstead's furniture put to use (Andy's picks, 2026-12-02). Its blocks are decoration only; here, used (right
 * click, not sneaking):
 * <ul>
 * <li>a chair, stool, bench, armchair, rocking chair, log or garden bench or hay seat is sat on, facing the way it
 * faces ({@link Hearthstead#SEATS}; villagers sit on them too, {@link HearthWork});</li>
 * <li>a notice board opens the bounty board of the realm it stands in ({@link Bounties#open});</li>
 * <li>a wardrobe, dresser, storage trunk, cupboard or pantry shelf holds things like a chest ({@link Hearthstead#STORAGE},
 * each its own store, kept with its chunk and dropped when it's broken); a pantry is the house's larder for a home
 * cook's meals ({@link TownWork});</li>
 * <li>a cradle takes a baby (MCA's, held): laid in, it lies there to be seen, and is taken up again with an empty hand.
 * MCA's babies grow in their carrier's arms, so one in the cradle waits to grow until it's taken up.</li>
 * </ul>
 */
public final class HearthFurniture {
	/** Each block's store (wardrobes, chests of drawers, cradles), by its position, on its chunk. */
	static final AttachmentType<Map<String, List<ItemStack>>> STASHES = AttachmentRegistry.create(JaymosKingdoms.id("hearth_stashes"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, ItemStack.OPTIONAL_CODEC.listOf())));
	/** Marks a seat cushion that's only there while a player sits; a baby shown in a cradle. */
	static final String SEAT_TAG = "jaymoskingdoms.hearth_seat", CRADLE_TAG = "jaymoskingdoms.hearth_cradle";
	static final int SWEEP_TICKS = 10;

	private static final Set<Cushion> SEATS = new HashSet<>();
	/** Stores open just now (so two players at one wardrobe share it). */
	private static final Map<String, Stash> OPEN = new HashMap<>();

	private HearthFurniture() {
	}

	static void register() {
		if (!Hearthstead.LOADED) {
			return;
		}
		UseBlockCallback.EVENT.register(HearthFurniture::use);
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
			if (level instanceof ServerLevel server) {
				broken(server, pos, state);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % SWEEP_TICKS != 0 || SEATS.isEmpty()) {
				return;
			}
			for (Iterator<Cushion> it = SEATS.iterator(); it.hasNext();) {
				Cushion seat = it.next();
				if (seat.isRemoved()) {
					it.remove();
				} else if (!seat.isVehicle()) {
					seat.discard();
					it.remove();
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SEATS.clear();
			OPEN.clear();
		});
	}

	private static InteractionResult use(Player player, net.minecraft.world.level.Level level, InteractionHand hand, BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel server) || player.isShiftKeyDown()
			|| player.isSpectator()) {
			return InteractionResult.PASS;
		}
		BlockPos pos = hit.getBlockPos();
		BlockState state = level.getBlockState(pos);
		String name = Hearthstead.name(state);
		if (name == null) {
			return InteractionResult.PASS;
		}
		Double height = Hearthstead.SEATS.get(name);
		if (height != null) {
			return sit(server, pos, height, Hearthstead.facingOf(state), sp) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		if (name.equals("notice_board")) {
			Bounties.open(server, sp, pos);
			return InteractionResult.SUCCESS;
		}
		if (name.equals("cradle")) {
			return cradle(server, pos, state, sp) ? InteractionResult.SUCCESS : InteractionResult.PASS;
		}
		Integer rows = Hearthstead.STORAGE.get(name);
		if (rows != null) {
			Stash stash = stash(server, pos, rows);
			MenuType<?> type = rows == 2 ? MenuType.GENERIC_9x2 : MenuType.GENERIC_9x3;
			level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.5F, 1.1F);
			sp.openMenu(new SimpleMenuProvider((id, inventory, p) -> new ChestMenu(type, id, inventory, stash, rows), state.getBlock().getName()));
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	// ---- seats -------------------------------------------------------------------------------------------------------

	/** Seats {@code player} on the seat at {@code pos}, {@code height} up it, facing {@code facing}; false if it's taken. */
	static boolean sit(ServerLevel level, BlockPos pos, double height, Direction facing, Player player) {
		if (player.isPassenger()) {
			return false;
		}
		Vec3 at = new Vec3(pos.getX() + 0.5, pos.getY() + height, pos.getZ() + 0.5);
		if (!level.getEntitiesOfClass(Cushion.class, AABB.ofSize(at, 0.6, 0.8, 0.6), c -> c.isAlive() && c.isVehicle()).isEmpty()) {
			return false;
		}
		Cushion seat = EntityTypes.CUSHION.create(level, EntitySpawnReason.TRIGGERED);
		if (seat == null) {
			return false;
		}
		seat.setPermanentlyInvulnerable(true);
		seat.setInvisible(true);
		seat.setNoGravity(true);
		seat.addTag(SEAT_TAG);
		seat.snapTo(at, facing.toYRot(), 0.0F);
		level.addFreshEntity(seat);
		if (!player.startRiding(seat)) {
			seat.discard();
			return false;
		}
		SEATS.add(seat);
		return true;
	}

	/** The seats near {@code at} within {@code reach} (blocks) and how high each is sat on. */
	static Map<BlockPos, Double> seatsNear(ServerLevel level, BlockPos at, int reach, java.util.function.Predicate<String> which) {
		Map<BlockPos, Double> out = new HashMap<>();
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-reach, -2, -reach), at.offset(reach, 2, reach))) {
			if (!Loaded.made(level, p)) {
				continue;
			}
			String name = Hearthstead.name(level.getBlockState(p));
			if (name != null && Hearthstead.SEATS.containsKey(name) && which.test(name)) {
				out.put(p.immutable(), Hearthstead.SEATS.get(name));
			}
		}
		return out;
	}

	// ---- stores ------------------------------------------------------------------------------------------------------

	/** A store kept with its chunk; any change is saved at once. */
	static final class Stash extends SimpleContainer {
		private final ServerLevel level;
		private final BlockPos pos;

		Stash(ServerLevel level, BlockPos pos, int size) {
			super(size);
			this.level = level;
			this.pos = pos.immutable();
			List<ItemStack> held = stashes(level, pos).get(key(pos));
			if (held != null) {
				for (int i = 0; i < Math.min(size, held.size()); i++) {
					this.setItem(i, held.get(i).copy());
				}
			}
		}

		@Override
		public void setChanged() {
			super.setChanged();
			LevelChunk chunk = this.level.getChunkAt(this.pos);
			Map<String, List<ItemStack>> all = new HashMap<>(chunk.getAttachedOrElse(STASHES, Map.of()));
			NonNullList<ItemStack> items = NonNullList.withSize(this.getContainerSize(), ItemStack.EMPTY);
			boolean any = false;
			for (int i = 0; i < this.getContainerSize(); i++) {
				items.set(i, this.getItem(i).copy());
				any |= !this.getItem(i).isEmpty();
			}
			if (any) {
				all.put(key(this.pos), List.copyOf(items));
			} else {
				all.remove(key(this.pos));
			}
			chunk.setAttached(STASHES, all.isEmpty() ? null : all);
		}

		@Override
		public boolean stillValid(Player player) {
			return Hearthstead.name(this.level.getBlockState(this.pos)) != null && player.distanceToSqr(Vec3.atCenterOf(this.pos)) <= 64.0;
		}
	}

	private static String key(BlockPos pos) {
		return Long.toString(pos.asLong());
	}

	private static Map<String, List<ItemStack>> stashes(ServerLevel level, BlockPos pos) {
		return level.getChunkAt(pos).getAttachedOrElse(STASHES, Map.of());
	}

	/** The store of the block at {@code pos} ({@code rows} rows of nine). */
	static Stash stash(ServerLevel level, BlockPos pos, int rows) {
		String k = level.dimension().identifier() + "/" + key(pos);
		Stash open = OPEN.get(k);
		if (open == null || open.getContainerSize() != rows * 9) {
			open = new Stash(level, pos, rows * 9);
			OPEN.put(k, open);
			if (OPEN.size() > 256) {
				OPEN.clear();
				OPEN.put(k, open);
			}
		}
		return open;
	}

	/** The pantry shelf's store at {@code pos} as a larder, or null if it isn't one ({@link TownWork}). */
	static @Nullable Container pantry(ServerLevel level, BlockPos pos, BlockState state) {
		return Hearthstead.LOADED && Hearthstead.is(state, "pantry_shelf") ? stash(level, pos, Hearthstead.STORAGE.get("pantry_shelf")) : null;
	}

	/** A store or cradle broken: what it held drops, and a baby shown in the cradle goes. */
	private static void broken(ServerLevel level, BlockPos pos, BlockState state) {
		String name = Hearthstead.name(state);
		if (name == null || !Hearthstead.STORAGE.containsKey(name) && !name.equals("cradle")) {
			return;
		}
		OPEN.remove(level.dimension().identifier() + "/" + key(pos));
		LevelChunk chunk = level.getChunkAt(pos);
		Map<String, List<ItemStack>> all = new HashMap<>(chunk.getAttachedOrElse(STASHES, Map.of()));
		List<ItemStack> held = all.remove(key(pos));
		if (held != null) {
			for (ItemStack s : held) {
				Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s.copy());
			}
			chunk.setAttached(STASHES, all.isEmpty() ? null : all);
		}
		hideBaby(level, pos);
	}

	// ---- the cradle --------------------------------------------------------------------------------------------------

	/** A held baby is laid in the cradle, or the one in it taken up into an empty hand; false if neither. */
	private static boolean cradle(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
		Stash bed = stash(level, pos, 1);
		ItemStack held = player.getMainHandItem();
		ItemStack in = bed.getItem(0);
		if (in.isEmpty() && baby(held)) {
			bed.setItem(0, held.copy());
			player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			bed.setChanged();
			showBaby(level, pos, state, bed.getItem(0));
			level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.6F, 1.2F);
			return true;
		}
		if (!in.isEmpty() && held.isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, in.copy());
			bed.setItem(0, ItemStack.EMPTY);
			bed.setChanged();
			hideBaby(level, pos);
			level.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 0.6F, 1.2F);
			return true;
		}
		return false;
	}

	/** MCA's baby, carried as an item ({@code mca:baby_boy}, {@code mca:baby_girl}). */
	static boolean baby(ItemStack stack) {
		var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id.getNamespace().equals(McaCompat.MOD) && id.getPath().startsWith("baby_");
	}

	private static void showBaby(ServerLevel level, BlockPos pos, BlockState state, ItemStack baby) {
		hideBaby(level, pos);
		Display.ItemDisplay display = EntityTypes.ITEM_DISPLAY.create(level, EntitySpawnReason.TRIGGERED);
		if (display == null) {
			return;
		}
		CompoundTag tag = new CompoundTag();
		ItemStack.CODEC.encodeStart(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), baby.copyWithCount(1))
			.result().ifPresent(item -> tag.put("item", item));
		tag.putString("item_display", "fixed");
		CompoundTag transform = new CompoundTag();
		transform.put("translation", floats(0.0F, 0.0F, 0.0F));
		// lying on its back in the cradle
		transform.put("left_rotation", floats(-0.70710677F, 0.0F, 0.0F, 0.70710677F));
		transform.put("scale", floats(0.55F, 0.55F, 0.55F));
		transform.put("right_rotation", floats(0.0F, 0.0F, 0.0F, 1.0F));
		tag.put("transformation", transform);
		display.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
		display.addTag(CRADLE_TAG);
		display.snapTo(pos.getX() + 0.5, pos.getY() + 0.42, pos.getZ() + 0.5, Hearthstead.facingOf(state).toYRot(), 0.0F);
		level.addFreshEntity(display);
	}

	private static void hideBaby(ServerLevel level, BlockPos pos) {
		for (Display.ItemDisplay d : level.getEntitiesOfClass(Display.ItemDisplay.class, new AABB(pos).inflate(0.2), e -> e.entityTags().contains(CRADLE_TAG))) {
			d.discard();
		}
	}

	private static ListTag floats(float... values) {
		ListTag list = new ListTag();
		for (float value : values) {
			list.add(FloatTag.valueOf(value));
		}
		return list;
	}
}
