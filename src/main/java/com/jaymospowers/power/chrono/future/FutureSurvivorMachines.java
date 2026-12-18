package com.jaymospowers.power.chrono.future;

import com.jaymospowers.compat.ButterfingersCompat;
import com.jaymospowers.compat.ButterfingersFuture;
import com.jaymospowers.rig.Rig;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.Merchant;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The holdouts' machines and their trade (docs/Butterfingers-Faction-Plan.md, patch 5), with Butterfingers only:
 * <ul>
 * <li>a Cradle at the camp with a survivor in it, kept on post round the camp by Butterfingers' own driving;</li>
 * <li>now and then a Nightjar standing guard;</li>
 * <li>one survivor in the UDF Combat Jacket;</li>
 * <li>a short siding of ordinary rail with a Station block and the Armoured Locomotive on it.</li>
 * </ul>
 * A player the holdout doesn't trust can't climb into or work any of these ({@link #HOLDOUT_TAG}). The trusted can buy
 * from the survivors ({@link #trade}): the faction's gear (the Jacket set, its ammo and kits, mines, the remote) at
 * {@link FutureSurvivors#TRUSTED}, and its mechs and rail at {@link #ARMS}, for emeralds and Rig Salvage.
 */
public final class FutureSurvivorMachines {
	/** Tag on the holdout's own machines: only those the holdout trusts can use them. */
	public static final String HOLDOUT_TAG = "jaymospowers_holdout_machine";
	/** Trust the survivors need before they part with a mech or the rail. */
	static final int ARMS = 30;
	/** How far out of the camp the Cradle, the Nightjar and the siding stand. */
	static final int PAD = 9;
	/** The siding's length, and how far a crewed Cradle wanders from its post. */
	static final int SIDING = 10, CRADLE_POST = 24;
	/** The share of holdouts that keep a Nightjar. */
	static final float NIGHTJAR = 0.5F;
	/** How many of each the survivors sell before they run out (a new screen each talk, so it's per visit). */
	static final int STOCK_AMMO = 16, STOCK_GEAR = 6, STOCK_MACHINE = 2;
	/** How near a player must stay to the survivor for the trade screen to stay open. */
	static final double TRADE_RANGE = 8.0;

	private FutureSurvivorMachines() {
	}

	static void init() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayer sp) || !entity.entityTags().contains(HOLDOUT_TAG) || FutureSurvivors.trusted(sp) && !FutureSurvivors.marked(sp)) {
				return InteractionResult.PASS;
			}
			sp.sendOverlayMessage(Component.translatable("message.jaymospowers.survivor.not_yours").withStyle(ChatFormatting.GRAY));
			return InteractionResult.FAIL;
		});
	}

	// ---------------------------------------------------------------- setting the holdout up

	/** Patch 5's machines for a newly raised holdout. Nothing without Butterfingers. */
	static void outfit(ServerLevel level, BlockPos core, BlockPos camp, int street, double gate, List<Mob> made, RandomSource random) {
		if (!ButterfingersFuture.LOADED) {
			return;
		}
		// a crewed Cradle (the light FA or the heavy H) outside the ring, a survivor at its controls
		BlockPos pad = pad(level, camp, gate + Math.PI * 0.5, street);
		if (pad != null && !made.isEmpty()) {
			Entity cradle = ButterfingersCompat.spawn(level, random.nextBoolean() ? "cradle_fa" : "cradle_h", pad, random.nextFloat() * 360.0F);
			if (cradle != null) {
				cradle.addTag(HOLDOUT_TAG);
				if (!ButterfingersCompat.board(made.get(0), cradle, camp, CRADLE_POST)) {
					// no pilot: it stands empty at the camp (and is still theirs)
					made.get(0).snapTo(Vec3.atBottomCenterOf(camp));
				}
			}
		}
		// a Nightjar at half of them, on the other side
		if (random.nextFloat() < NIGHTJAR) {
			BlockPos at = pad(level, camp, gate - Math.PI * 0.5, street);
			if (at != null) {
				Entity jar = ButterfingersCompat.spawn(level, "nightjar", at, random.nextFloat() * 360.0F);
				if (jar != null) {
					jar.addTag(HOLDOUT_TAG);
				}
			}
		}
		// one survivor in the Combat Jacket
		if (made.size() > 1) {
			ButterfingersCompat.dress(made.get(1));
		}
		siding(level, camp, street, gate);
	}

	/** An open street spot {@link #PAD} out of the camp, round from {@code angle}, or null. */
	private static @Nullable BlockPos pad(ServerLevel level, BlockPos camp, double angle, int street) {
		for (int i = 0; i < 8; i++) {
			double a = angle + i * Math.PI / 4.0;
			int x = camp.getX() + (int)Math.round(Math.cos(a) * PAD), z = camp.getZ() + (int)Math.round(Math.sin(a) * PAD);
			if (FutureHoldouts.openAt(level, x, z, street)) {
				return new BlockPos(x, street, z);
			}
		}
		return null;
	}

	/**
	 * A straight run of ordinary rail along open street behind the camp, a Station block at its end and the Armoured
	 * Locomotive on it (Butterfingers' train runs on vanilla rail and stops at a Station). False if no run fits.
	 */
	private static boolean siding(ServerLevel level, BlockPos camp, int street, double gate) {
		Direction behind = Direction.fromYRot(Math.toDegrees(gate) + 90.0);
		for (Direction way : new Direction[] {behind.getClockWise(), behind.getCounterClockWise(), behind, behind.getOpposite()}) {
			BlockPos start = camp.relative(behind, PAD).relative(way, -SIDING / 2).atY(street);
			if (!fits(level, start, way, street)) {
				continue;
			}
			RailShape shape = way.getAxis() == Direction.Axis.X ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
			for (int i = 0; i < SIDING; i++) {
				level.setBlock(start.relative(way, i), Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, shape), Block.UPDATE_ALL);
			}
			Block station = ButterfingersCompat.block("station");
			if (station != null) {
				BlockPos end = start.relative(way, SIDING);
				level.setBlock(end, station.defaultBlockState(), Block.UPDATE_ALL);
			}
			locomotive(level, start.relative(way, 1), way);
			return true;
		}
		return false;
	}

	private static boolean fits(ServerLevel level, BlockPos start, Direction way, int street) {
		for (int i = 0; i <= SIDING; i++) {
			BlockPos at = start.relative(way, i);
			if (!FutureHoldouts.openAt(level, at.getX(), at.getZ(), street)) {
				return false;
			}
		}
		return true;
	}

	/** The locomotive set on the rail at {@code rail}, the way its own item sets it, else stood there; tagged as theirs. */
	private static void locomotive(ServerLevel level, BlockPos rail, Direction way) {
		Item item = ButterfingersCompat.item("locomotive");
		List<Entity> before = level.getEntities((Entity)null, new net.minecraft.world.phys.AABB(rail).inflate(3.0), e -> ButterfingersCompat.isType(e, "locomotive"));
		boolean placed = false;
		if (item != null) {
			try {
				placed = item.useOn(new DirectionalPlaceContext(level, rail, way, new ItemStack(item), Direction.UP)).consumesAction();
			} catch (RuntimeException e) {
				placed = false;
			}
		}
		if (!placed) {
			Entity loco = ButterfingersCompat.spawn(level, "locomotive", rail, way.toYRot());
			if (loco != null) {
				loco.addTag(HOLDOUT_TAG);
			}
			return;
		}
		for (Entity e : level.getEntities((Entity)null, new net.minecraft.world.phys.AABB(rail).inflate(3.0), e -> ButterfingersCompat.isType(e, "locomotive"))) {
			if (!before.contains(e)) {
				e.addTag(HOLDOUT_TAG);
			}
		}
	}

	// ---------------------------------------------------------------- trade

	/** What one offer sells: Butterfingers' item {@code path} ({@code count} of it), for emeralds and Rig Salvage. */
	private record Ware(String path, int count, int emeralds, int salvage, int stock, boolean arms) {
	}

	/** The survivors' wares, the only way to get the faction's Butterfingers gear (its recipes are dropped). */
	static final List<Ware> WARES = List.of(
		// the Jacket's ammo and power
		new Ware("exo_rounds", 16, 3, 0, STOCK_AMMO, false),
		new Ware("exo_clip", 1, 4, 0, STOCK_AMMO, false),
		new Ware("exo_grenade", 4, 6, 0, STOCK_AMMO, false),
		new Ware("jacket_cell", 1, 5, 0, STOCK_AMMO, false),
		new Ware("longhammer_drum", 1, 8, 0, STOCK_AMMO, false),
		new Ware("proximity_mine", 4, 8, 0, STOCK_GEAR, false),
		// the UDF Combat Jacket set and its upgrades
		new Ware("udf_helmet", 1, 12, 0, STOCK_GEAR, false),
		new Ware("udf_visor_helmet", 1, 16, 1, STOCK_GEAR, false),
		new Ware("combat_jacket", 1, 24, 2, STOCK_GEAR, false),
		new Ware("exo_frame", 1, 20, 2, STOCK_GEAR, false),
		new Ware("shoulder_rig", 1, 18, 1, STOCK_GEAR, false),
		new Ware("armor_plate_1", 1, 10, 0, STOCK_GEAR, false),
		new Ware("armor_plate_2", 1, 16, 1, STOCK_GEAR, false),
		new Ware("armor_plate_3", 1, 24, 2, STOCK_GEAR, false),
		new Ware("jump_jet_1", 1, 10, 0, STOCK_GEAR, false),
		new Ware("jump_jet_2", 1, 16, 1, STOCK_GEAR, false),
		new Ware("jump_jet_3", 1, 24, 2, STOCK_GEAR, false),
		new Ware("targeting_core_1", 1, 14, 1, STOCK_GEAR, false),
		new Ware("targeting_core_2", 1, 22, 2, STOCK_GEAR, false),
		new Ware("autocannon_kit", 1, 20, 2, STOCK_GEAR, false),
		new Ware("heavy_cannon_kit", 1, 28, 3, STOCK_GEAR, false),
		new Ware("heavy_cannon_kit_3", 1, 36, 4, STOCK_GEAR, false),
		new Ware("scatter_rifle_kit", 1, 18, 1, STOCK_GEAR, false),
		new Ware("marksman_rifle_kit", 1, 22, 2, STOCK_GEAR, false),
		// machine kits and the remote
		new Ware("mine_layer_kit", 1, 16, 1, STOCK_GEAR, false),
		new Ware("forester_kit", 1, 12, 1, STOCK_GEAR, false),
		new Ware("mortar_kit", 1, 20, 2, STOCK_GEAR, false),
		new Ware("vanguard_kit", 1, 24, 2, STOCK_GEAR, false),
		new Ware("control_pod", 1, 20, 2, STOCK_GEAR, false),
		new Ware("terminal", 1, 16, 1, STOCK_GEAR, false),
		new Ware("relay_tower", 1, 20, 2, STOCK_GEAR, false),
		new Ware("orbiting_dish", 1, 24, 3, STOCK_GEAR, false),
		// the Cradle's gun and blade
		new Ware("longknife", 1, 18, 1, STOCK_GEAR, true),
		new Ware("longhammer", 1, 32, 3, STOCK_GEAR, true),
		// walkers and mechs
		new Ware("spider_quad_mortar", 1, 40, 4, STOCK_MACHINE, true),
		new Ware("nightjar", 1, 48, 5, STOCK_MACHINE, true),
		new Ware("nightjar_mk2", 1, 56, 6, STOCK_MACHINE, true),
		new Ware("cradle", 1, 48, 6, STOCK_MACHINE, true),
		new Ware("cradle_vanguard", 1, 56, 7, STOCK_MACHINE, true),
		new Ware("cradle_fa", 1, 60, 8, STOCK_MACHINE, true),
		new Ware("cradle_h", 1, 64, 8, STOCK_MACHINE, true),
		// the train
		new Ware("locomotive", 1, 48, 6, STOCK_MACHINE, true),
		new Ware("cargo_car", 1, 16, 2, STOCK_MACHINE, true),
		new Ware("gun_car", 1, 28, 3, STOCK_MACHINE, true),
		new Ware("tail_car", 1, 12, 1, STOCK_MACHINE, true),
		new Ware("monorail", 1, 40, 4, STOCK_MACHINE, true),
		new Ware("station", 1, 8, 0, STOCK_MACHINE, true));

	/** A modern handgun (TaCZ) from their own stores. */
	static final int HANDGUN = 20;

	/** Opens the survivors' trade screen for a player they trust (with mechs and rail once {@link #ARMS} is reached). */
	public static void trade(ServerPlayer player, LivingEntity survivor) {
		if (!FutureSurvivors.trustedBy(player, survivor) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (MawHoldouts.in(level)) {
			// under the Maw they have none of the future's finer kit: only what they carried and mended
			MawHoldouts.trade(player, survivor);
			return;
		}
		boolean arms = FutureSurvivors.trust(player) >= ARMS;
		MerchantOffers offers = new MerchantOffers();
		for (Ware ware : WARES) {
			Item item = ButterfingersCompat.item(ware.path());
			if (item == null || ware.arms() && !arms) {
				continue;
			}
			Optional<ItemCost> salvage = ware.salvage() > 0 && Rig.SALVAGE != null ? Optional.of(new ItemCost(Rig.SALVAGE, ware.salvage())) : Optional.empty();
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, ware.emeralds()), salvage, new ItemStack(item, ware.count()), ware.stock(), 0, 0.0F));
		}
		ItemStack gun = FutureGuns.handgun(level.getRandom());
		if (!gun.isEmpty()) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, HANDGUN), Optional.empty(), gun, STOCK_GEAR, 0, 0.0F));
		}
		if (offers.isEmpty()) {
			FutureSurvivors.say(level, player, survivor, "nothing");
			return;
		}
		if (!arms) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.survivor.arms_later").withStyle(ChatFormatting.GRAY));
		}
		new Stores(offers, survivor).openTradingScreen(player, survivor.getDisplayName(), 1);
	}

	/** The survivor as the one who sells: the trade screen's side of it. */
	static final class Stores implements Merchant {
		private final MerchantOffers offers;
		private final LivingEntity seller;
		private @Nullable Player trading;
		private int xp;

		Stores(MerchantOffers offers, LivingEntity seller) {
			this.offers = offers;
			this.seller = seller;
		}

		@Override
		public void setTradingPlayer(@Nullable Player player) {
			this.trading = player;
		}

		@Override
		public @Nullable Player getTradingPlayer() {
			return this.trading;
		}

		@Override
		public MerchantOffers getOffers() {
			return this.offers;
		}

		@Override
		public void overrideOffers(MerchantOffers offers) {
		}

		@Override
		public void notifyTrade(MerchantOffer offer) {
			offer.increaseUses();
		}

		@Override
		public void notifyTradeUpdated(ItemStack stack) {
		}

		@Override
		public int getVillagerXp() {
			return this.xp;
		}

		@Override
		public void overrideXp(int xp) {
			this.xp = xp;
		}

		@Override
		public boolean showProgressBar() {
			return false;
		}

		@Override
		public SoundEvent getNotifyTradeSound() {
			return SoundEvents.VILLAGER_YES;
		}

		@Override
		public boolean isClientSide() {
			return false;
		}

		@Override
		public boolean stillValid(Player player) {
			return this.seller.isAlive() && player.distanceTo(this.seller) < TRADE_RANGE;
		}
	}
}
