package com.jaymoskitchen.pw.freerun;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.combat.WeaponKind;
import com.jaymoskitchen.pw.core.Ledge;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * The wall stab (Andy's picks): falling with a wall in reach and a blade in the main hand (an edged or pointed weapon, a
 * trident, a pickaxe or a hoe), hold right-click or the guard key to drive it into the wall. The bite brakes you hard
 * and takes away all the fall so far; then you grind down slowly for as long as you hold, and only what you fall after
 * letting go counts. Any solid wall bites, ice too, but not glass or leaves. It costs no Feathers, but it ruins the
 * blade: {@link #BITE_WEAR} of its full durability on the bite, then {@link #GRIND_WEAR} more every
 * {@link #WEAR_TICKS}, with Unbreaking no help; run out and it breaks in the wall and you drop. The blade cracks the
 * wall as it goes (the cracks fade) and tears soft blocks out ({@link BladeMarks}). Jump at a ledge's top pulls you up
 * as the ledge grab does.
 * <p>Like the wall slide ({@link WallSlide}) the move is the client's ({@code client/freerun/WeaponStabClient}); it
 * tells the server as it bites and lets go ({@link Stab}). The server checks the wall and the blade, takes the fall
 * away, wears the blade and leaves the marks. {@link #STAB} tells everyone which wall the blade is in (the pose).
 */
public final class WeaponStab {
	// ===== the knobs ================================================================================================
	/** The bite keeps this share of the fall's speed. */
	public static final double BITE_KEEP = 0.25;
	/** Dug in you grind down no faster than this (blocks/tick), braking toward it by this share of the excess each tick. */
	public static final double GRIND_SPEED = 0.1, BRAKE = 0.4;
	/** The wall must be within this far of the body (blocks): the client's reach to bite, to stay in, and the server's check. */
	public static final double REACH = 0.35, HOLD_REACH = 0.5, SERVER_REACH = 0.8;
	/** Pressed into the wall this hard each tick (blocks/tick). */
	public static final double HUG = 0.03;
	/** The blade is in the wall this high over the feet (blocks): both hands on the hilt overhead. */
	public static final double BLADE_UP = 1.9;
	/** Wear: this share of full durability on the bite, then this share every this many ticks dug in. */
	public static final float BITE_WEAR = 0.1F, GRIND_WEAR = 0.05F;
	public static final int WEAR_TICKS = 10;
	/** Chips off the blade every this many ticks, and the grind's sound every this many. */
	static final int CHIP_TICKS = 2, SOUND_TICKS = 4;
	/** Points of wear dealt to break the blade at the end: enough that Unbreaking can't skip them all. */
	static final int BREAK_POINTS = 1000;
	/** Server: a stab not heard to end is dropped after this long (ticks: the longest fall there is). */
	static final int MAX_TICKS = 1200;
	// ================================================================================================================

	/** Synced: the wall the player's blade is in (a horizontal direction's 2D value), absent when not dug in. */
	public static final AttachmentType<Integer> STAB = AttachmentRegistry.create(JaymosPowers.id("weapon_stab"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	/** Client → server: the blade bit the wall on side {@code face} (a horizontal direction's 2D value), or -1: let go. */
	public record Stab(int face) implements CustomPacketPayload {
		public static final Type<Stab> TYPE = new Type<>(JaymosPowers.id("weapon_stab"));
		public static final StreamCodec<ByteBuf, Stab> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Stab::face, Stab::new);

		@Override
		public Type<Stab> type() {
			return TYPE;
		}
	}

	/** Server: a stab in progress (the wall's side, the blade, the ticks dug in and the block the blade is in). */
	private static final class Stabbing {
		final Direction face;
		final ItemStack blade;
		int ticks;
		BlockPos in;

		Stabbing(Direction face, ItemStack blade, BlockPos in) {
			this.face = face;
			this.blade = blade;
			this.in = in;
		}
	}

	private static final Map<UUID, Stabbing> STABBING = new HashMap<>();

	private WeaponStab() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Stab.TYPE, Stab.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Stab.TYPE, (payload, ctx) -> stab(ctx.player(), payload.face()));
		ServerTickEvents.END_SERVER_TICK.register(WeaponStab::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STABBING.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STABBING.clear());
		BladeMarks.init();
	}

	// ---- both sides -------------------------------------------------------------------------------------------------

	/**
	 * Whether {@code stack} bites into a wall: an edged or pointed weapon (a dagger, claw, sword, rapier, greatsword, axe,
	 * polearm or spear), a trident, a pickaxe or a hoe, with durability left. Blunt ones (maces, hammers, staves, fists,
	 * polehammers) don't.
	 */
	public static boolean bites(ItemStack stack) {
		if (stack.isEmpty() || stack.isDamageableItem() && stack.getDamageValue() >= stack.getMaxDamage()) {
			return false;
		}
		if (stack.is(Items.TRIDENT) || stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.HOES)) {
			return true;
		}
		WeaponKind kind = WeaponKind.of(stack);
		return kind != null && switch (kind) {
			case DAGGER, CLAW, SWORD, RAPIER, GREATSWORD, AXE, POLEARM, SPEAR -> true;
			default -> false;
		};
	}

	/** Whether this player may stab a wall right now: free to freerun and in the air ({@link WallSlide#canSlide}), a blade in hand. */
	public static boolean canStab(Player player) {
		return WallSlide.canSlide(player) && bites(player.getMainHandItem());
	}

	/** A wall the blade bites, on side {@code face} within {@code reach}: there knee-high and chest-high, no glass or leaves in it. */
	public static boolean biteWall(Level level, Player player, Direction face, double reach) {
		if (!FreerunWalls.wallAtBox(level, player, player.getBoundingBox(), face, reach)) {
			return false;
		}
		for (double up : new double[] {0.5, 1.2}) {
			BlockState state = level.getBlockState(WallSlide.wallBlock(player, face, reach, up));
			if (state.is(BlockTags.LEAVES) || state.getSoundType() == SoundType.GLASS) {
				return false;
			}
		}
		return true;
	}

	/** The block the blade is in: the wall on side {@code face}, {@link #BLADE_UP} over the feet. */
	public static BlockPos bladeBlock(Player player, Direction face) {
		return WallSlide.wallBlock(player, face, 0.2, BLADE_UP);
	}

	/** The wall this player's blade is in (from the synced {@link #STAB}), or null. */
	public static @Nullable Direction stabbed(Player player) {
		Integer face = player.getAttached(STAB);
		return face == null || face < 0 || face > 3 ? null : Direction.from2DDataValue(face);
	}

	/** Whether this player is dug into a wall (the server's own record). */
	public static boolean stabbing(ServerPlayer player) {
		return STABBING.containsKey(player.getUUID());
	}

	// ---- server -----------------------------------------------------------------------------------------------------

	private static void stab(ServerPlayer player, int face) {
		if (face < 0 || face > 3) {
			end(player);
			return;
		}
		Direction side = Direction.from2DDataValue(face);
		if (STABBING.containsKey(player.getUUID()) || !canStab(player) || Ledge.powerMoving(player)
			|| !biteWall(player.level(), player, side, SERVER_REACH)) {
			return;
		}
		ItemStack blade = player.getMainHandItem();
		BlockPos in = bladeBlock(player, side);
		STABBING.put(player.getUUID(), new Stabbing(side, blade, in));
		player.setAttached(STAB, face);
		player.resetFallDistance();
		Freerun.moved(player);
		BladeMarks.mark(player, in);
		double[] at = bladeAt(player, side);
		BladeMarks.chips(player.level(), in, at[0], at[1], at[2], 12);
		BladeMarks.grind(player.level(), in, at[0], at[1], at[2], 1.0F);
		if (!wear(player, BITE_WEAR)) {
			end(player);
		}
	}

	private static void end(ServerPlayer player) {
		STABBING.remove(player.getUUID());
		player.removeAttached(STAB);
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<UUID, Stabbing>> it = STABBING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Stabbing> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Stabbing stab = entry.getValue();
			if (player == null) {
				it.remove();
				continue;
			}
			if (!player.isAlive() || !canStab(player) || player.getMainHandItem() != stab.blade || stab.ticks > MAX_TICKS
				|| !biteWall(player.level(), player, stab.face, SERVER_REACH)) {
				it.remove();
				player.removeAttached(STAB);
				continue;
			}
			stab.ticks++;
			// dug in, nothing of the fall counts
			player.resetFallDistance();
			ServerLevel level = player.level();
			double[] at = bladeAt(player, stab.face);
			BlockPos in = bladeBlock(player, stab.face);
			if (!in.equals(stab.in)) {
				stab.in = in;
				BladeMarks.mark(player, in);
			}
			if (stab.ticks % CHIP_TICKS == 0) {
				BladeMarks.chips(level, in, at[0], at[1], at[2], 3);
			}
			if (stab.ticks % SOUND_TICKS == 0) {
				BladeMarks.grind(level, in, at[0], at[1], at[2], 0.6F);
			}
			if (stab.ticks % WEAR_TICKS == 0 && !wear(player, GRIND_WEAR)) {
				it.remove();
				player.removeAttached(STAB);
			}
		}
	}

	/** Where the blade meets the wall (x, y, z). */
	private static double[] bladeAt(ServerPlayer player, Direction face) {
		double out = player.getBbWidth() * 0.5 + 0.05;
		return new double[] {player.getX() + face.getStepX() * out, player.getY() + BLADE_UP, player.getZ() + face.getStepZ() * out};
	}

	/**
	 * Wear the blade in the main hand by {@code share} of its full durability, Unbreaking no help. False if that broke it
	 * (the break goes the vanilla way: its sound, the bits, and whatever else listens for a broken item).
	 */
	static boolean wear(ServerPlayer player, float share) {
		ItemStack stack = player.getMainHandItem();
		if (!stack.isDamageableItem() || player.hasInfiniteMaterials()) {
			return true;
		}
		int max = stack.getMaxDamage();
		int add = Math.max(1, Mth.ceil(max * share));
		if (stack.getDamageValue() + add < max) {
			stack.setDamageValue(stack.getDamageValue() + add);
			return true;
		}
		stack.setDamageValue(max - 1);
		stack.hurtAndBreak(BREAK_POINTS, player, EquipmentSlot.MAINHAND);
		return false;
	}
}
