package com.jaymoskingdoms;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A market stall's goods and terms ({@link ShopStalls}), after Celestial Ascent's {@code ShopStallBlockEntity} by lonitys
 * (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}): up to nine stacks its holder has laid out, the price of a
 * bundle (milli, in the city's coin) and how many make a bundle, who holds it and the day the rent runs to. The first
 * stack laid out is what's for sale.
 */
public class ShopStallEntity extends BlockEntity {
	/** The dearest a bundle may be (milli). */
	static final long MOST_PRICE = 1_000_000_000L;

	final SimpleContainer stock = new SimpleContainer(9) {
		@Override
		public void setChanged() {
			super.setChanged();
			ShopStallEntity.this.changed();
		}

		@Override
		public boolean stillValid(Player player) {
			return ShopStallEntity.this.isHolder(player) && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(ShopStallEntity.this.worldPosition)) < 64.0;
		}
	};
	private @Nullable UUID holder;
	private String holderName = "";
	private long price = 1000L;
	private int bundle = 1;
	/** The last day the rent covers (the stall is the market's again the day after). */
	private long paidTo = -1L;

	public ShopStallEntity(BlockPos pos, BlockState state) {
		super(TradeCityBlocks.STALL_ENTITY, pos, state);
	}

	boolean held() {
		return this.holder != null;
	}

	boolean isHolder(Player p) {
		return this.holder != null && this.holder.equals(p.getUUID());
	}

	@Nullable UUID holder() {
		return this.holder;
	}

	String holderName() {
		return this.holderName;
	}

	long price() {
		return this.price;
	}

	int bundle() {
		return this.bundle;
	}

	long paidTo() {
		return this.paidTo;
	}

	void rent(Player p, long paidTo) {
		this.holder = p.getUUID();
		this.holderName = CharacterNames.nameOf(p).getString();
		this.paidTo = paidTo;
		this.changed();
	}

	void giveUp() {
		this.holder = null;
		this.holderName = "";
		this.paidTo = -1L;
		this.changed();
	}

	void setPrice(long milli) {
		this.price = Math.max(ShopStalls.LEAST_PRICE, Math.min(MOST_PRICE, milli));
		this.changed();
	}

	void setBundle(int n) {
		this.bundle = Math.max(1, Math.min(64, n));
		this.changed();
	}

	/** What's for sale: the first stack laid out (one of it), or empty. */
	public ItemStack ware() {
		for (int i = 0; i < this.stock.getContainerSize(); i++) {
			ItemStack s = this.stock.getItem(i);
			if (!s.isEmpty()) {
				return s.copyWithCount(1);
			}
		}
		return ItemStack.EMPTY;
	}

	/** How many of the ware are laid out. */
	int inStock() {
		ItemStack ware = this.ware();
		if (ware.isEmpty()) {
			return 0;
		}
		int n = 0;
		for (int i = 0; i < this.stock.getContainerSize(); i++) {
			ItemStack s = this.stock.getItem(i);
			if (ItemStack.isSameItemSameComponents(s, ware)) {
				n += s.getCount();
			}
		}
		return n;
	}

	/** Takes {@code n} of the ware out of the stock (there must be that many). */
	void takeWare(int n) {
		ItemStack ware = this.ware();
		int left = n;
		for (int i = 0; i < this.stock.getContainerSize() && left > 0; i++) {
			ItemStack s = this.stock.getItem(i);
			if (ItemStack.isSameItemSameComponents(s, ware)) {
				int take = Math.min(left, s.getCount());
				s.shrink(take);
				left -= take;
			}
		}
		this.stock.setChanged();
	}

	boolean empty() {
		return this.stock.isEmpty();
	}

	void changed() {
		this.setChanged();
		if (this.level != null && !this.level.isClientSide()) {
			this.level.sendBlockUpdated(this.worldPosition, this.getBlockState(), this.getBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	@Override
	public void preRemoveSideEffects(BlockPos pos, BlockState state) {
		if (this.level != null) {
			Containers.dropContents(this.level, pos, this.stock);
		}
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		this.stock.clearContent();
		ContainerHelper.loadAllItems(input, this.stock.getItems());
		this.holder = input.read("holder", UUIDUtil.CODEC).orElse(null);
		this.holderName = input.getStringOr("holder_name", "");
		this.price = Math.max(ShopStalls.LEAST_PRICE, input.getLongOr("price", 1000L));
		this.bundle = Math.max(1, input.getIntOr("bundle", 1));
		this.paidTo = input.getLongOr("paid_to", -1L);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		ContainerHelper.saveAllItems(output, this.stock.getItems());
		if (this.holder != null) {
			output.store("holder", UUIDUtil.CODEC, this.holder);
		}
		output.putString("holder_name", this.holderName);
		output.putLong("price", this.price);
		output.putInt("bundle", this.bundle);
		output.putLong("paid_to", this.paidTo);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
		this.saveAdditional(out);
		return out.buildResult();
	}
}
