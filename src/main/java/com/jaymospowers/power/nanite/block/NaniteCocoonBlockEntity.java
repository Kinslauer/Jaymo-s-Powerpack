package com.jaymospowers.power.nanite.block;

import com.jaymospowers.power.nanite.server.CocoonServer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/** What a Nanite Cocoon holds: whose it is, their things, since when, and how far anyone has cut into it (see {@link CocoonServer}). */
public class NaniteCocoonBlockEntity extends BlockEntity {
	private @Nullable UUID owner;
	private String ownerName = "";
	private final List<ItemStack> items = new ArrayList<>();
	/** The game time it formed. */
	private long since;
	/** How long it has been cut at (ticks, of CocoonServer.CUT_TICKS), and the game time of the last cut. */
	private int cut;
	private long lastCut;
	/** Whether looters have already passed it by with nobody there (they get one chance at it: CocoonServer.passed). */
	private boolean passed;

	public NaniteCocoonBlockEntity(final BlockPos pos, final BlockState state) {
		super(NanoBlocks.NANITE_COCOON_ENTITY, pos, state);
	}

	public void fill(final UUID who, final String name, final List<ItemStack> things, final long now) {
		this.owner = who;
		this.ownerName = name;
		this.since = now;
		this.items.clear();
		for (ItemStack stack : things) {
			if (!stack.isEmpty()) {
				this.items.add(stack.copy());
			}
		}
		this.setChanged();
	}

	public @Nullable UUID owner() {
		return this.owner;
	}

	public String ownerName() {
		return this.ownerName;
	}

	public long since() {
		return this.since;
	}

	public int cut() {
		return this.cut;
	}

	public long lastCut() {
		return this.lastCut;
	}

	public void cut(final int ticks, final long now) {
		this.cut = ticks;
		this.lastCut = now;
		this.setChanged();
	}

	/** True the first time this is asked of it, ever. */
	public boolean pass() {
		final boolean first = !this.passed;
		this.passed = true;
		this.setChanged();
		return first;
	}

	/** How many stacks it holds. */
	public int stacks() {
		return this.items.size();
	}

	/** Its things, taken out (it's empty after). */
	public List<ItemStack> takeAll() {
		final List<ItemStack> out = new ArrayList<>(this.items);
		this.items.clear();
		this.setChanged();
		return out;
	}

	/**
	 * Gone some other way than being opened (broken in creative, replaced by a command): what's in it drops where it was, and
	 * it's off its owner's list (their energy comes back).
	 */
	@Override
	public void preRemoveSideEffects(final BlockPos pos, final BlockState state) {
		if (this.level instanceof ServerLevel server) {
			for (ItemStack stack : this.takeAll()) {
				Containers.dropItemStack(server, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, stack);
			}
			CocoonServer.forget(server, pos, this.owner);
		}
	}

	@Override
	protected void saveAdditional(final ValueOutput output) {
		super.saveAdditional(output);
		if (this.owner != null) {
			output.store("owner", UUIDUtil.CODEC, this.owner);
		}
		output.putString("owner_name", this.ownerName);
		output.putLong("since", this.since);
		output.putInt("cut", this.cut);
		output.putLong("last_cut", this.lastCut);
		output.putBoolean("passed", this.passed);
		output.store("items", ItemStack.OPTIONAL_CODEC.listOf(), List.copyOf(this.items));
	}

	@Override
	protected void loadAdditional(final ValueInput input) {
		super.loadAdditional(input);
		this.owner = input.read("owner", UUIDUtil.CODEC).orElse(null);
		this.ownerName = input.getStringOr("owner_name", "");
		this.since = input.getLongOr("since", 0L);
		this.cut = input.getIntOr("cut", 0);
		this.lastCut = input.getLongOr("last_cut", 0L);
		this.passed = input.getBooleanOr("passed", false);
		this.items.clear();
		input.read("items", ItemStack.OPTIONAL_CODEC.listOf()).ifPresent(list -> list.stream().filter(stack -> !stack.isEmpty()).forEach(this.items::add));
	}
}
