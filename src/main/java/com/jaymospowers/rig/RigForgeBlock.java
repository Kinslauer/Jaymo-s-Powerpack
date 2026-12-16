package com.jaymospowers.rig;

import com.jaymospowers.core.Prosthetics;
import com.jaymospowers.core.fx.MagicFx;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Rig Forge: where salvage becomes a suit. Over it the suit stands as a turning hologram ({@link RigForgeEntity}).
 * <ul>
 * <li>Salvage in hand, right-click: it is fed in (up to {@link RigForgeEntity#MAX_FED} points) and the hologram's
 * plates for the picked piece light as it goes. Builds spend what was fed first, then salvage carried.</li>
 * <li>Right-click with a free hand: the Forge's screen (client {@code RigForgeScreen}, in the Costume Table's style): a
 * preview of you in the suit, the piece and frame ({@link RigFrame}), the four paints (dyes or a mixed colour), the cost
 * and Build ({@link #set}).</li>
 * <li>A dye in hand still works: the plates' paint; with Sneak, the trim's. What is worn is repainted too, and what is
 * built next takes it. A water bucket washes every paint off.</li>
 * <li>A worn-down Rig piece in hand refits it ({@link #REFIT_POINTS}). Creative builds for free.</li>
 * <li>The Octo Core ({@link RigOcto}) is one more pick, for a Tinkerer or a web slinger only. Wearing one, a chestplate in
 * hand is built into it, and Sneak with a free hand takes it out again ({@link RigOctoPlate}).</li>
 * </ul>
 */
public class RigForgeBlock extends Block implements EntityBlock {
	/** What each salvage is worth at the Forge. */
	static final int SALVAGE_POINTS = 3, SCRAP_POINTS = 1;
	/** Refitting a damaged piece to new. */
	static final int REFIT_POINTS = 2;
	/** A Rig limb's salvage and iron in the standard frame. */
	static final int LIMB_POINTS = 4, LIMB_IRON = 3;
	/** The hologram floats this high over the Forge's base (blocks), and the colour of the Forge's lights. */
	public static final double HOLOGRAM_HEIGHT = 1.9;
	public static final int FX_COLOR = 0x5FE6FF;

	/** A piece's price: salvage points, then two plain materials. */
	public record Cost(int points, Item first, int firstCount, Item second, int secondCount) {
	}

	/** The standard frame's price for each piece ({@link Rig.Piece} order). */
	static Cost baseCost(Rig.Piece piece) {
		return switch (piece) {
			case HELM -> new Cost(6, Items.IRON_INGOT, 3, Items.REDSTONE, 4);
			case CORE -> new Cost(9, Items.IRON_INGOT, 4, Items.REDSTONE_BLOCK, 1);
			case ARMS -> new Cost(9, Items.IRON_INGOT, 5, Items.GUNPOWDER, 4);
			case THRUSTERS -> new Cost(6, Items.IRON_INGOT, 4, Items.BLAZE_POWDER, 2);
		};
	}

	/** A piece's price in a frame: the salvage and the iron scale; the cheap build also asks for less of the second material. */
	public static Cost cost(Rig.Piece piece, RigFrame frame) {
		Cost base = baseCost(piece);
		return new Cost(frame.points(base.points()), base.first(), frame.iron(base.firstCount()), base.second(),
			frame == RigFrame.SCRAP ? Math.max(1, base.secondCount() / 2) : base.secondCount());
	}

	/** A Rig limb's price in a frame (limb: {@link RigForgeEntity#ARM} or {@link RigForgeEntity#LEG}). */
	public static Cost limbCost(int limb, RigFrame frame) {
		boolean arm = limb == RigForgeEntity.ARM;
		Item second = arm ? Items.REDSTONE : Items.BLAZE_POWDER;
		int secondCount = arm ? 2 : 1;
		return new Cost(frame.points(LIMB_POINTS), Items.IRON_INGOT, frame.iron(LIMB_IRON), second,
			frame == RigFrame.SCRAP ? Math.max(1, secondCount / 2) : secondCount);
	}

	/** What the Forge is set to build costs. */
	static Cost costOf(RigForgeEntity forge) {
		if (forge.octo()) {
			return RigOcto.cost(forge.frame());
		}
		Rig.Piece piece = forge.piece();
		return piece != null ? cost(piece, forge.frame()) : limbCost(forge.limb(), forge.frame());
	}

	/** The salvage points the Forge's pick costs (for the hologram's lights). */
	public static int pointsFor(RigForgeEntity forge) {
		return costOf(forge).points();
	}

	public RigForgeBlock(Block.Properties properties) {
		super(properties);
	}

	@Override
	public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new RigForgeEntity(pos, state);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
		BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer server) {
			work(server, stack, pos, state, hit.getDirection());
		}
		return InteractionResult.SUCCESS;
	}

	private static void work(ServerPlayer player, ItemStack held, BlockPos pos, BlockState state, Direction face) {
		RigForgeEntity forge = RigForgeEntity.of(player.level(), pos, state);
		if (held.get(DataComponents.DYE) != null && held.getItem() instanceof DyeItem || held.is(Items.WATER_BUCKET)) {
			paint(player, held, forge, pos);
			return;
		}
		if (RigOctoArms.forgeMend(player, held)) {
			// (Andy's nanite suit pick f4) a worn Octo Core's arms are mended with salvage first
			return;
		}
		if (held.is(Rig.SALVAGE) || held.is(Rig.SCRAP)) {
			feed(player, held, forge, pos);
			return;
		}
		if (RigOctoPlate.work(player, held, forge, pos)) {
			// a chestplate built into the worn Octo Core, or taken back out
			return;
		}
		if (held.getItem() instanceof RigItem && (held.isDamaged() || RigTiers.of(held) < forge.tier() || RigOctoArms.anyWorn(held)
			|| RigOctoChip.burnt(held))) {
			if (!player.isCreative() && points(player) + forge.fed() < REFIT_POINTS) {
				player.sendSystemMessage(Component.translatable("message.jaymospowers.rig_forge.refit_missing", REFIT_POINTS).withStyle(ChatFormatting.RED));
				return;
			}
			if (!player.isCreative()) {
				spendPoints(player, forge, REFIT_POINTS);
			}
			held.setDamageValue(0);
			RigOctoArms.mendAll(held); // (an Octo Core's arms come out whole too)
			RigOctoChip.fit(held); // (and with a new control chip, pick c4)
			// a piece of a lower tier comes out at the Forge's
			if (RigTiers.of(held) < forge.tier()) {
				RigTiers.stamp(held, forge.tier());
			}
			player.level().playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1.0F, 0.8F);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_forge.refit", held.getHoverName()));
			return;
		}
		if (!held.isEmpty()) {
			return;
		}
		net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, new RigNet.ForgeOpen(pos, RigOcto.canBuild(player)));
	}

	/** How far from the Forge its screen still works (blocks, squared). */
	static final double SCREEN_REACH_SQR = 64.0;

	/**
	 * From the Forge's screen: the pick, the four paints (each new one costs one dye: its own, or for a mixed colour the
	 * nearest; none if it is what the Forge has), and the build.
	 */
	static void set(ServerPlayer player, RigNet.ForgeSet set) {
		BlockPos pos = set.pos();
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > SCREEN_REACH_SQR || !com.jaymospowers.core.Loaded.made(player.level(), pos)) {
			return;
		}
		BlockState state = player.level().getBlockState(pos);
		if (!(state.getBlock() instanceof RigForgeBlock)) {
			return;
		}
		RigForgeEntity forge = RigForgeEntity.of(player.level(), pos, state);
		if (set.selection() != forge.selection() && set.selection() >= 0 && set.selection() < RigForgeEntity.SELECTIONS) {
			if (set.selection() == RigForgeEntity.OCTO && !RigOcto.canBuild(player)) {
				// the Octo Core's drawings are a Tinkerer's or a web slinger's
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_octo.cant_build").withStyle(ChatFormatting.GRAY));
			} else {
				forge.setSelection(set.selection());
			}
		}
		RigFrame[] frames = RigFrame.values();
		if (set.frame() >= 0 && set.frame() < frames.length && frames[set.frame()] != forge.frame()) {
			forge.setFrame(frames[set.frame()]);
		}
		java.util.List<Integer> paints = set.paints();
		for (int which = 0; which < RigForgeEntity.PAINTS && which < paints.size(); which++) {
			int wanted = paints.get(which), has = forge.paint(which);
			if (wanted == RigNet.PAINT_LEAVE || wanted < RigNet.PAINT_LEAVE || wanted > 0xFFFFFF) {
				continue;
			}
			int rgb = wanted == RigNet.PAINT_WASH ? RigForgeEntity.NO_PAINT : wanted;
			if (rgb == has) {
				continue;
			}
			// a new paint takes a dye: the one it is, or for a mixed colour the nearest
			DyeColor dye = rgb == RigForgeEntity.NO_PAINT ? null : nearestDye(rgb);
			if (dye != null && !player.isCreative() && !takeDye(player, dye)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_forge.no_dye",
					Component.translatable("color.minecraft." + dye.getName())));
				continue;
			}
			forge.setPaint(which, rgb);
			repaintWorn(player, which, rgb);
			player.level().playSound(null, pos, dye == null ? SoundEvents.BUCKET_EMPTY : SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		}
		if (set.build()) {
			build(player, forge, pos);
		}
	}

	/**
	 * From the Forge's screen: raise the Forge one tier ({@link RigTiers}), for its two metals and {@link RigTiers#RAISE_POINTS}
	 * salvage points (free in creative).
	 */
	static void raise(ServerPlayer player, BlockPos pos) {
		if (player.distanceToSqr(Vec3.atCenterOf(pos)) > SCREEN_REACH_SQR || !com.jaymospowers.core.Loaded.made(player.level(), pos)) {
			return;
		}
		BlockState state = player.level().getBlockState(pos);
		if (!(state.getBlock() instanceof RigForgeBlock)) {
			return;
		}
		RigForgeEntity forge = RigForgeEntity.of(player.level(), pos, state);
		int next = forge.tier() + 1;
		if (next > RigTiers.MAX_TIER) {
			return;
		}
		RigTiers.Raise raise = RigTiers.raise(next);
		boolean free = player.isCreative();
		if (!free && (points(player) + forge.fed() < RigTiers.RAISE_POINTS || count(player, raise.first()) < raise.firstCount()
			|| count(player, raise.second()) < raise.secondCount())) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_forge.raise_missing").withStyle(ChatFormatting.RED));
			return;
		}
		if (!free) {
			spendPoints(player, forge, RigTiers.RAISE_POINTS);
			take(player, raise.first(), raise.firstCount());
			take(player, raise.second(), raise.secondCount());
		}
		forge.setTier(next);
		player.level().playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1.0F, 0.7F);
		player.level().playSound(null, pos, SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6F, 1.2F);
		if (player.level() instanceof ServerLevel level) {
			Vec3 above = Vec3.atBottomCenterOf(pos).add(0.0, 1.0, 0.0);
			MagicFx.ring(level, above, null, 1.2F, FX_COLOR, 16);
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_forge.raised", next).withStyle(ChatFormatting.AQUA));
	}

	/** One dye of {@code colour} out of the pack; false if there is none. */
	private static boolean takeDye(Player player, DyeColor colour) {
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (stack.getItem() instanceof DyeItem && stack.get(DataComponents.DYE) == colour) {
				stack.shrink(1);
				return true;
			}
		}
		return false;
	}

	/** The dye nearest a colour (a mixed paint costs one of it). */
	public static DyeColor nearestDye(int rgb) {
		DyeColor best = DyeColor.WHITE;
		long bestFar = Long.MAX_VALUE;
		for (DyeColor colour : DyeColor.values()) {
			int c = colour.getTextureDiffuseColor();
			long dr = (c >> 16 & 0xFF) - (rgb >> 16 & 0xFF), dg = (c >> 8 & 0xFF) - (rgb >> 8 & 0xFF), db = (c & 0xFF) - (rgb & 0xFF);
			// weighted the way the eye weighs them
			long far = 3 * dr * dr + 4 * dg * dg + 2 * db * db;
			if (far < bestFar) {
				bestFar = far;
				best = colour;
			}
		}
		return best;
	}

	/** Puts one paint on a Rig piece ({@link RigForgeEntity#NO_PAINT}: takes it off). */
	static void paintOn(ItemStack stack, int which, int rgb) {
		if (which == RigForgeEntity.PLATES) {
			if (rgb == RigForgeEntity.NO_PAINT) {
				stack.remove(DataComponents.DYED_COLOR);
			} else {
				stack.set(DataComponents.DYED_COLOR, new DyedItemColor(rgb));
			}
			return;
		}
		net.minecraft.core.component.DataComponentType<Integer> type = which == RigForgeEntity.TRIM ? Rig.TRIM : which == RigForgeEntity.UNDER ? Rig.UNDER
			: Rig.LIGHTS;
		if (rgb == RigForgeEntity.NO_PAINT) {
			stack.remove(type);
		} else {
			stack.set(type, rgb);
		}
	}

	/** Puts one paint ({@link RigForgeEntity#NO_PAINT}: none) on every Rig piece worn; how many took it. */
	private static int repaintWorn(Player player, int which, int rgb) {
		int pieces = 0;
		for (Rig.Piece piece : Rig.Piece.values()) {
			ItemStack worn = player.getItemBySlot(piece.slot);
			if (piece.item() == null || !worn.is(piece.item())) {
				continue;
			}
			paintOn(worn, which, rgb);
			pieces++;
		}
		return pieces;
	}

	private static void build(ServerPlayer player, RigForgeEntity forge, BlockPos pos) {
		Rig.Piece piece = forge.piece();
		Cost cost = costOf(forge);
		boolean free = player.isCreative();
		if (forge.octo() && !RigOcto.canBuild(player)) {
			// set by someone who could, built by someone who can't
			player.sendSystemMessage(Component.translatable("message.jaymospowers.rig_octo.cant_build").withStyle(ChatFormatting.RED));
			return;
		}
		if (!free && (points(player) + forge.fed() < cost.points() || count(player, cost.first()) < cost.firstCount()
			|| count(player, cost.second()) < cost.secondCount())) {
			describe(player, forge);
			player.sendSystemMessage(Component.translatable("message.jaymospowers.rig_forge.missing").withStyle(ChatFormatting.RED));
			return;
		}
		if (!free) {
			spendPoints(player, forge, cost.points());
			take(player, cost.first(), cost.firstCount());
			take(player, cost.second(), cost.secondCount());
		}
		ItemStack made = new ItemStack(piece != null ? piece.item() : forge.limb() == RigForgeEntity.ARM ? Prosthetics.RIG_ARM_ITEM : Prosthetics.RIG_LEG_ITEM);
		Rig.stamp(made, forge.frame());
		if (piece != null) {
			RigTiers.stamp(made, forge.tier());
		}
		if (forge.octo()) {
			RigOcto.make(made);
		}
		if (piece != null) {
			for (int which = 0; which < RigForgeEntity.PAINTS; which++) {
				if (forge.paint(which) != RigForgeEntity.NO_PAINT) {
					paintOn(made, which, forge.paint(which));
				}
			}
		}
		player.getInventory().placeItemBackInInventory(made, Prediction.SERVER_ONLY);
		player.level().playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.8F, 0.9F);
		player.level().playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.5F, 1.6F);
		if (player.level() instanceof ServerLevel level) {
			Vec3 above = Vec3.atBottomCenterOf(pos).add(0.0, HOLOGRAM_HEIGHT, 0.0);
			MagicFx.ring(level, above, null, 0.9F, FX_COLOR, 12);
			MagicFx.blast(level, above, 0.6F, FX_COLOR);
		}
		player.sendSystemMessage(Component.translatable("message.jaymospowers.rig_forge.built", made.getHoverName()).withStyle(ChatFormatting.AQUA));
	}

	/** Feeds the held salvage in, as much as fits. */
	private static void feed(ServerPlayer player, ItemStack held, RigForgeEntity forge, BlockPos pos) {
		int worth = held.is(Rig.SALVAGE) ? SALVAGE_POINTS : SCRAP_POINTS;
		int fed = forge.fed();
		int used = 0;
		while (used < held.getCount() && fed + worth <= RigForgeEntity.MAX_FED) {
			fed += worth;
			used++;
		}
		if (used == 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_forge.full"));
			return;
		}
		if (!player.isCreative()) {
			held.shrink(used);
		}
		forge.setFed(fed);
		player.level().playSound(null, pos, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.BLOCKS, 0.7F, 1.3F);
		if (player.level() instanceof ServerLevel level) {
			MagicFx.burst(level, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, FX_COLOR, 0.5F, 6, 0.0, 0.05, 0.0);
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.rig_forge.fed", fed, costOf(forge).points()));
	}

	/**
	 * A dye on the Forge: the plates' paint (Sneak: the trim's), also put on every Rig piece you wear; a water bucket washes
	 * every paint off (plates, trim, second colour and lights). What the Forge builds next takes the paint.
	 */
	private static void paint(ServerPlayer player, ItemStack held, RigForgeEntity forge, BlockPos pos) {
		DyeColor dye = held.get(DataComponents.DYE);
		boolean trim = player.isShiftKeyDown();
		int rgb = dye == null ? RigForgeEntity.NO_PAINT : dye.getTextureDiffuseColor() & 0xFFFFFF;
		if (dye == null) {
			forge.wash();
		} else {
			forge.setPaint(trim ? RigForgeEntity.TRIM : RigForgeEntity.PLATES, rgb);
		}
		int pieces = 0;
		for (Rig.Piece piece : Rig.Piece.values()) {
			ItemStack worn = player.getItemBySlot(piece.slot);
			if (piece.item() == null || !worn.is(piece.item())) {
				continue;
			}
			if (dye == null) {
				for (int which = 0; which < RigForgeEntity.PAINTS; which++) {
					paintOn(worn, which, RigForgeEntity.NO_PAINT);
				}
			} else {
				paintOn(worn, trim ? RigForgeEntity.TRIM : RigForgeEntity.PLATES, rgb);
			}
			pieces++;
		}
		if (dye != null && !player.isCreative()) {
			held.shrink(1);
		}
		player.level().playSound(null, pos, dye == null ? SoundEvents.BUCKET_EMPTY : SoundEvents.DYE_USE, SoundSource.BLOCKS, 1.0F, 1.0F);
		player.sendOverlayMessage(Component.translatable(dye == null ? "message.jaymospowers.rig_forge.washed" : trim
			? "message.jaymospowers.rig_forge.trim_painted" : "message.jaymospowers.rig_forge.plates_painted", pieces));
	}

	private static void describe(ServerPlayer player, RigForgeEntity forge) {
		Rig.Piece piece = forge.piece();
		Cost cost = costOf(forge);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.rig_forge.selected",
			Component.translatable(forge.octo() ? "item.jaymospowers.rig_octo_core" : piece != null ? "item.jaymospowers.rig_" + piece.id()
				: forge.limb() == RigForgeEntity.ARM ? "item.jaymospowers.rig_arm" : "item.jaymospowers.rig_leg").withStyle(ChatFormatting.AQUA),
			Component.translatable("rig.jaymospowers.frame." + forge.frame().id()).withStyle(ChatFormatting.AQUA),
			cost.points(), points(player) + forge.fed(),
			cost.firstCount(), new ItemStack(cost.first()).getHoverName(), cost.secondCount(), new ItemStack(cost.second()).getHoverName()));
	}

	/** Salvage points carried (main inventory). */
	public static int points(Player player) {
		return count(player, Rig.SALVAGE) * SALVAGE_POINTS + count(player, Rig.SCRAP) * SCRAP_POINTS;
	}

	public static int count(Player player, Item item) {
		int n = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (stack.is(item)) {
				n += stack.getCount();
			}
		}
		return n;
	}

	/** Spends points: what was fed into the Forge first, then carried scrap, then whole salvage (no change given). */
	static void spendPoints(Player player, RigForgeEntity forge, int points) {
		int fedUsed = Math.min(forge.fed(), points);
		forge.setFed(forge.fed() - fedUsed);
		points -= fedUsed;
		if (points <= 0) {
			return;
		}
		int scrap = Math.min(count(player, Rig.SCRAP), points / SCRAP_POINTS);
		take(player, Rig.SCRAP, scrap);
		int left = points - scrap * SCRAP_POINTS;
		if (left > 0) {
			take(player, Rig.SALVAGE, (left + SALVAGE_POINTS - 1) / SALVAGE_POINTS);
		}
	}

	private static void take(Player player, Item item, int count) {
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) {
			if (count <= 0) {
				return;
			}
			if (stack.is(item)) {
				int n = Math.min(count, stack.getCount());
				stack.shrink(n);
				count -= n;
			}
		}
	}
}
