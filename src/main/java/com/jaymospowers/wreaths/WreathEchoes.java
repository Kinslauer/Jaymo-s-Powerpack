package com.jaymospowers.wreaths;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A sigil wreath's wearer leaves a copy of themselves in its light ({@link #MOVE}, {@link WreathEcho}), one at a time, and gives it a job in a
 * window: to stand, keep monsters off, gather what lies about, tend a field, or lead them home; or to take their pack home to the chests by
 * their bed. It works on wherever they go, as long as the wreath can feed it, and goes back into the wreath when it can't or they leave the game.
 */
public final class WreathEchoes {
	public static final String MOVE = "wreath_echo";

	// ---- tuning ----
	/** What leaving one, taking the pack home, and each {@link #FEEDS_EVERY} ticks of it take of the wreath's charge. */
	static final int COST = 60, CARRY_COST = 40, FEEDS = 1, FEEDS_EVERY = 100;
	/** How far from where it stands, and from the bed, a chest or a barrel counts (blocks), and how few slots are too few for one. */
	static final double BOX_NEAR = 12.0, HOME_NEAR = 10.0;
	private static final int BOX_SLOTS = 27;

	/** What the window asks for beyond a {@link WreathEcho.Job}: the pack taken home, and the echo back in the wreath. */
	public static final int CARRY = 100, BACK = 101;

	private static final Map<UUID, WreathEcho> OUT = new HashMap<>();

	/** Server to client: the window, and how things are: its job, how far off it is (blocks, -1 on another world), the wreath's charge (0 to 1), and whether they've a bed and are on its world. */
	public record Window(int job, int off, float charge, int color, boolean bed, boolean here) implements CustomPacketPayload {
		public static final Type<Window> TYPE = new Type<>(JaymosPowers.id("wreath_echo_window"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Window> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.job);
			buf.writeVarInt(p.off + 1);
			buf.writeFloat(p.charge);
			buf.writeInt(p.color);
			buf.writeBoolean(p.bed);
			buf.writeBoolean(p.here);
		}, buf -> new Window(buf.readVarInt(), buf.readVarInt() - 1, buf.readFloat(), buf.readInt(), buf.readBoolean(), buf.readBoolean()));

		@Override
		public Type<Window> type() {
			return TYPE;
		}
	}

	/** Client to server: what it's to do, a {@link WreathEcho.Job}'s place, {@link #CARRY} or {@link #BACK}. */
	public record Order(int what) implements CustomPacketPayload {
		public static final Type<Order> TYPE = new Type<>(JaymosPowers.id("wreath_echo_order"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Order> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeVarInt(p.what), buf -> new Order(buf.readVarInt()));

		@Override
		public Type<Order> type() {
			return TYPE;
		}
	}

	private WreathEchoes() {
	}

	static void init() {
		WreathEcho.init();
		PayloadTypeRegistry.clientboundPlay().register(Window.TYPE, Window.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Order.TYPE, Order.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Order.TYPE, (order, context) -> context.server().execute(() -> told(context.player(), order.what())));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> back(handler.getPlayer().getUUID()));
	}

	static void clear() {
		OUT.values().forEach(WreathEcho::discard);
		OUT.clear();
	}

	/** {@code player}'s echo, or null while they've none out. */
	public static @Nullable WreathEcho of(ServerPlayer player) {
		WreathEcho echo = OUT.get(player.getUUID());
		return echo == null || echo.isRemoved() ? null : echo;
	}

	// ---- the power ----------------------------------------------------------------------------------------------------

	/** Leaves one where {@code player} stands and opens its window; with one out, only the window, or crouching, calls it back. */
	static boolean cast(ServerPlayer player, SigilWreath wreath, ItemStack stack) {
		if (of(player) != null) {
			if (player.isShiftKeyDown()) {
				back(player.getUUID());
			} else {
				open(player);
			}
			return true;
		}
		int price = SigilWreaths.price(player, wreath, COST);
		if (!player.isCreative() && SigilWreaths.charge(stack) < price) {
			SigilWreaths.tooLow(player, stack);
			return false;
		}
		ServerLevel level = player.level();
		WreathEcho echo = WreathEcho.TYPE.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (echo == null) {
			return false;
		}
		echo.snapTo(player.getX(), player.getY(), player.getZ(), player.getYRot(), 0.0F);
		echo.setYHeadRot(player.getYRot());
		echo.setYBodyRot(player.getYRot());
		// (left in the air, or out among the stars, it hangs there)
		echo.setNoGravity(!player.onGround() && WreathFlight.flying(player));
		echo.of(player, wreath);
		if (!level.addFreshEntity(echo)) {
			return false;
		}
		if (!player.isCreative()) {
			SigilWreaths.addCharge(stack, -price);
		}
		OUT.put(player.getUUID(), echo);
		MagicFx.ring(level, player.position().add(0.0, 0.1, 0.0), 1.2F, wreath.color);
		WreathWork.motes(level, echo, wreath.color, 20);
		WreathWork.sound(level, echo.position(), SoundEvents.BEACON_POWER_SELECT, 0.6F, 1.8F);
		open(player);
		return true;
	}

	static void open(ServerPlayer player) {
		WreathEcho echo = of(player);
		SigilWreath wreath = SigilWreaths.working(player);
		if (echo != null && wreath != null && ServerPlayNetworking.canSend(player, Window.TYPE)) {
			ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
			ServerPlayNetworking.send(player, new Window(echo.job().ordinal(), echo.level() == player.level() ? (int) echo.distanceTo(player) : -1,
				SigilWreaths.charge(SigilWreaths.worn(player, wreath)) / (float) SigilWreaths.CAPACITY, wreath.color, bed != null, home(player) != null));
		}
	}

	/** What the window sent. */
	static void told(ServerPlayer player, int what) {
		WreathEcho echo = of(player);
		if (echo == null || SigilWreaths.working(player) == null || !player.isAlive()) {
			return;
		}
		if (what == BACK) {
			back(player.getUUID());
		} else if (what == CARRY) {
			carry(player, echo);
		} else if (what >= 0 && what < WreathEcho.Job.values().length) {
			WreathEcho.Job job = WreathEcho.Job.values()[what];
			if (job == WreathEcho.Job.LEAD) {
				if (home(player) == null) {
					says(player, player.getRespawnConfig() == null ? "no_bed" : "far_bed");
					return;
				}
				echo.setNoGravity(false);
				if (echo.level() != player.level()) {
					says(player, "elsewhere");
					return;
				}
			}
			echo.takes(job);
			WreathWork.sound(player.level(), player.position(), SoundEvents.AMETHYST_BLOCK_CHIME, 0.7F, 1.6F);
		}
	}

	private static void says(ServerPlayer player, String what) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.wreath_echo." + what).withStyle(ChatFormatting.GRAY));
	}

	/** The echo of whoever {@code id} is goes back into their wreath. */
	static void back(UUID id) {
		WreathEcho echo = OUT.remove(id);
		if (echo == null || echo.isRemoved()) {
			return;
		}
		if (echo.level() instanceof ServerLevel level) {
			WreathWork.motes(level, echo, echo.wreath().color, 24);
			MagicFx.orb(level, WreathWork.chest(echo), 0.5F, echo.wreath().color, 10);
			WreathWork.sound(level, echo.position(), SoundEvents.BEACON_DEACTIVATE, 0.4F, 1.9F);
		}
		echo.discard();
	}

	/** Takes {@code cost} from {@code player}'s wreath for something their echo does; false if it hasn't that much. */
	static boolean pays(ServerPlayer player, int cost) {
		SigilWreath wreath = SigilWreaths.working(player);
		if (wreath == null) {
			return false;
		}
		ItemStack stack = SigilWreaths.worn(player, wreath);
		int price = player.isCreative() ? 0 : SigilWreaths.price(player, wreath, cost);
		if (SigilWreaths.charge(stack) < price) {
			return false;
		}
		SigilWreaths.addCharge(stack, -price);
		return true;
	}

	/** Every server tick: nothing while nobody has one out. */
	static void tick(MinecraftServer server) {
		if (OUT.isEmpty() || server.getTickCount() % 20 != 0) {
			return;
		}
		for (UUID id : List.copyOf(OUT.keySet())) {
			WreathEcho echo = OUT.get(id);
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (echo.isRemoved()) {
				OUT.remove(id);
			} else if (player == null || SigilWreaths.working(player) != echo.wreath() || server.getTickCount() % FEEDS_EVERY == 0 && !pays(player, FEEDS)) {
				back(id);
			} else {
				echo.keepAwake();
			}
		}
	}

	// ---- chests -------------------------------------------------------------------------------------------------------

	/** The chests and barrels within {@code range} of {@code at}, the nearest first. */
	private static List<BaseContainerBlockEntity> boxes(ServerLevel level, Vec3 at, double range, boolean load) {
		List<BaseContainerBlockEntity> found = new ArrayList<>();
		int x0 = (int) Math.floor(at.x - range) >> 4, x1 = (int) Math.floor(at.x + range) >> 4, z0 = (int) Math.floor(at.z - range) >> 4, z1 = (int) Math.floor(at.z + range) >> 4;
		for (int x = x0; x <= x1; x++) {
			for (int z = z0; z <= z1; z++) {
				net.minecraft.world.level.chunk.LevelChunk chunk = load ? level.getChunk(x, z) : level.getChunkSource().getChunkNow(x, z);
				if (chunk == null) {
					continue;
				}
				for (BlockEntity block : chunk.getBlockEntities().values()) {
					if (block instanceof BaseContainerBlockEntity box && box.getContainerSize() >= BOX_SLOTS && box.getBlockPos().distToCenterSqr(at) <= range * range) {
						found.add(box);
					}
				}
			}
		}
		found.sort(Comparator.comparingDouble(box -> box.getBlockPos().distToCenterSqr(at)));
		return found;
	}

	static @Nullable BaseContainerBlockEntity box(ServerLevel level, Vec3 at) {
		List<BaseContainerBlockEntity> boxes = boxes(level, at, BOX_NEAR, false);
		return boxes.isEmpty() ? null : boxes.get(0);
	}

	/** Puts {@code stack} in the chests near {@code at}; what's left of it. */
	static ItemStack put(ServerLevel level, Vec3 at, ItemStack stack) {
		return into(boxes(level, at, BOX_NEAR, false), stack);
	}

	private static ItemStack into(List<BaseContainerBlockEntity> boxes, ItemStack stack) {
		for (BaseContainerBlockEntity box : boxes) {
			if (stack.isEmpty()) {
				break;
			}
			stack = HopperBlockEntity.addItem(null, box, stack, null);
		}
		return stack;
	}

	// ---- home ---------------------------------------------------------------------------------------------------------

	/** Where {@code player}'s bed is, if it's on the world they're on, or null. */
	static @Nullable BlockPos home(ServerPlayer player) {
		ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
		return bed == null || bed.respawnData().dimension() != player.level().dimension() ? null : bed.respawnData().pos();
	}

	/** Everything in {@code player}'s pack but the bar, taken to the chests by their bed, whatever world it's on; what won't go in stays with them. */
	private static void carry(ServerPlayer player, WreathEcho echo) {
		ServerPlayer.RespawnConfig bed = player.getRespawnConfig();
		ServerLevel there = bed == null ? null : player.level().getServer().getLevel(bed.respawnData().dimension());
		if (there == null) {
			says(player, "no_bed");
			return;
		}
		Inventory pack = player.getInventory();
		boolean any = false;
		for (int i = Inventory.getSelectionSize(); i < Inventory.INVENTORY_SIZE; i++) {
			any |= !pack.getItem(i).isEmpty();
		}
		if (!any) {
			says(player, "empty");
			return;
		}
		List<BaseContainerBlockEntity> boxes = boxes(there, Vec3.atBottomCenterOf(bed.respawnData().pos()), HOME_NEAR, true);
		if (boxes.isEmpty()) {
			says(player, "no_chest");
			return;
		}
		if (!pays(player, CARRY_COST)) {
			SigilWreaths.tooLow(player, SigilWreaths.worn(player, echo.wreath()));
			return;
		}
		int took = 0, left = 0;
		for (int i = Inventory.getSelectionSize(); i < Inventory.INVENTORY_SIZE; i++) {
			ItemStack stack = pack.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			ItemStack rest = into(boxes, stack.copy());
			took += stack.getCount() - rest.getCount();
			left += rest.getCount();
			pack.setItem(i, rest);
		}
		ServerLevel level = player.level();
		Vec3 chest = WreathWork.chest(player);
		MagicFx.beam(level, chest, chest.add(0.0, 30.0, 0.0), 0.2F, echo.wreath().color, 14);
		WreathWork.motes(level, player, echo.wreath().color, 16);
		WreathWork.sound(level, chest, SoundEvents.ENDERMAN_TELEPORT, 0.5F, 1.7F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.wreath_echo." + (left > 0 ? "carried_some" : "carried"), took, left).withColor(echo.wreath().color));
	}
}
