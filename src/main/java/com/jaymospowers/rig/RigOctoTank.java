package com.jaymospowers.rig;

import com.jaymospowers.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.phys.AABB;

/**
 * The Octo Core's pressure tank (Andy's pick B4 from Adventurer's Harness's add-on, our own tank and code): a copper-banded
 * steel tank that sits in the hold's tank slot ({@link RigOctoWork#TANK}) and is slung on the back between the arms, which
 * spread to make room for it (client RigOctoClient). It is a second store of power: anything the Rig spends comes out of
 * the tank first and only then out of the Core's charge ({@link Rig#spend}), so it feeds every Rig piece, not just the arms.
 * It fills at a bellows: stand in the bellows' blast (just in front of it, where it blows) and each pump, by hand or by a
 * Wind Whistle's gust, packs air into a fitted tank, or into one in your hand.
 */
public final class RigOctoTank {
	/** How much a full tank holds (the Core holds {@link Rig#MAX_CHARGE}), and how much one bellows pump packs in. */
	public static final int TANK_MAX = 400, PUMP_FILL = 50;
	/** How far in front of a bellows its blast reaches (blocks). */
	static final int BLAST_REACH = 2;
	/** The item bar's colour: pressure-gauge brass. */
	static final int BAR_COLOR = 0xD8A050;

	/** On a tank: how much air is packed into it (0 to {@link #TANK_MAX}). */
	public static DataComponentType<Integer> PRESSURE;
	public static Item TANK;

	private RigOctoTank() {
	}

	static void init() {
		PRESSURE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("rig_octo_pressure"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosPowers.id("rig_octo_tank"));
		TANK = Registry.register(BuiltInRegistries.ITEM, key, new TankItem(new Item.Properties().setId(key).stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.accept(TANK);
			ItemStack full = new ItemStack(TANK);
			full.set(PRESSURE, TANK_MAX);
			output.accept(full);
		});
	}

	/** Whether {@code stack} is a pressure tank. */
	public static boolean isTank(ItemStack stack) {
		return TANK != null && stack.is(TANK);
	}

	/** How much air {@code tank} holds. */
	public static int pressure(ItemStack tank) {
		return isTank(tank) ? Mth.clamp(tank.getOrDefault(PRESSURE, 0), 0, TANK_MAX) : 0;
	}

	/** The tank fitted in {@code core}'s hold, or empty (none, or not an Octo Core). */
	public static ItemStack fitted(ItemStack core) {
		if (!RigOcto.is(core)) {
			return ItemStack.EMPTY;
		}
		ItemStack tank = RigOctoWork.hold(core).get(RigOctoWork.TANK);
		return isTank(tank) ? tank : ItemStack.EMPTY;
	}

	/** Whether {@code player}'s worn Core has a tank fitted (both sides: everyone sees it on the back). */
	public static boolean fitted(Player player) {
		return !fitted(Rig.core(player)).isEmpty();
	}

	/** How much air is in the tank on {@code player}'s worn Core (0 with none). */
	public static int pressure(Player player) {
		return pressure(fitted(Rig.core(player)));
	}

	/** The tank's air as a share of full (0..1; 0 with none). */
	public static float pressureShare(Player player) {
		return pressure(player) / (float)TANK_MAX;
	}

	/**
	 * Takes up to {@code amount} air out of the tank on {@code player}'s worn Core (server); returns how much it gave. Not
	 * while the hold is open, as the open hold would write its own copy of the tank back over it.
	 */
	static int draw(Player player, int amount) {
		ItemStack core = Rig.core(player);
		if (amount <= 0 || !RigOcto.is(core) || player.containerMenu instanceof RigOctoHoldMenu) {
			return 0;
		}
		NonNullList<ItemStack> items = RigOctoWork.hold(core);
		ItemStack tank = items.get(RigOctoWork.TANK);
		int have = pressure(tank);
		if (have <= 0) {
			return 0;
		}
		int taken = Math.min(have, amount);
		tank.set(PRESSURE, have - taken);
		RigOctoWork.setHold(core, items);
		return taken;
	}

	/**
	 * A bellows at {@code pos} facing {@code facing} pumps (from BellowsBlock: by hand or by a gust): everyone standing in
	 * its blast gets air packed into their worn Core's tank, or else into a tank in their hand.
	 */
	public static void pumped(ServerLevel level, BlockPos pos, Direction facing) {
		BlockPos near = pos.relative(facing), far = pos.relative(facing, BLAST_REACH);
		AABB blast = new AABB(Math.min(near.getX(), far.getX()), near.getY() - 1, Math.min(near.getZ(), far.getZ()),
			Math.max(near.getX(), far.getX()) + 1, near.getY() + 2, Math.max(near.getZ(), far.getZ()) + 1);
		for (ServerPlayer player : level.getEntitiesOfClass(ServerPlayer.class, blast, p -> p.isAlive() && !p.isSpectator())) {
			if (fill(player)) {
				level.playSound(null, player.getX(), player.getY() + 1.0, player.getZ(), SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 0.6F, 1.5F);
				level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 1.1, player.getZ(), 3, 0.2, 0.2, 0.2, 0.01);
			}
		}
	}

	/** One pump's air into {@code player}'s tank: the fitted one first, else one in hand. True if any went in. */
	private static boolean fill(ServerPlayer player) {
		ItemStack core = Rig.core(player);
		NonNullList<ItemStack> items = RigOcto.is(core) && !(player.containerMenu instanceof RigOctoHoldMenu) ? RigOctoWork.hold(core) : null;
		if (items != null && isTank(items.get(RigOctoWork.TANK))) {
			ItemStack tank = items.get(RigOctoWork.TANK);
			if (top(tank)) {
				RigOctoWork.setHold(core, items);
				return true;
			}
		}
		for (InteractionHand hand : InteractionHand.values()) {
			if (top(player.getItemInHand(hand))) {
				return true;
			}
		}
		return false;
	}

	/** Packs one pump's air into {@code tank}; false if it's no tank or already full. */
	private static boolean top(ItemStack tank) {
		int have = pressure(tank);
		if (!isTank(tank) || have >= TANK_MAX) {
			return false;
		}
		tank.set(PRESSURE, Math.min(TANK_MAX, have + PUMP_FILL));
		return true;
	}

	/** The tank: its air shown as the item bar and in its tooltip. */
	public static final class TankItem extends Item {
		TankItem(Properties properties) {
			super(properties);
		}

		@Override
		public boolean isBarVisible(ItemStack stack) {
			return true;
		}

		@Override
		public int getBarWidth(ItemStack stack) {
			return Math.round(13.0F * pressure(stack) / TANK_MAX);
		}

		@Override
		public int getBarColor(ItemStack stack) {
			return BAR_COLOR;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("item.jaymospowers.rig_octo_tank.pressure", Math.round(pressure(stack) * 100.0F / TANK_MAX))
				.withStyle(ChatFormatting.GOLD));
			builder.accept(Component.translatable("item.jaymospowers.rig_octo_tank.hint").withStyle(ChatFormatting.GRAY));
		}
	}
}
