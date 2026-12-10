package com.jaymospowers.power.nanite.seed;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Every seeded block and every block of seeded water in one world (dimension): whose they are, and, for a block
 * that's opened to let its owner through, the block itself until it closes again. Kept with the world.
 */
public final class SeedData {
	/** One seeded spot: whose, water or a block, and (while it's open for its owner) the block that's away. */
	public record Seed(UUID owner, boolean water, Optional<BlockState> open) {
		public Seed withOpen(final @Nullable BlockState state) {
			return new Seed(this.owner, this.water, Optional.ofNullable(state));
		}
	}

	private record Entry(long pos, UUID owner, boolean water, Optional<BlockState> open) {
		static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("pos").forGetter(Entry::pos),
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Entry::owner),
			Codec.BOOL.optionalFieldOf("water", false).forGetter(Entry::water),
			BlockState.CODEC.optionalFieldOf("open").forGetter(Entry::open)
		).apply(i, Entry::new));
	}

	public static final Codec<SeedData> CODEC = Entry.CODEC.listOf().xmap(SeedData::of, SeedData::entries);

	public static final AttachmentType<SeedData> SEEDS = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "seeds"),
		builder -> builder.initializer(SeedData::new).persistent(CODEC)
	);

	final Long2ObjectOpenHashMap<Seed> seeds = new Long2ObjectOpenHashMap<>();
	/** The spots open for their owners right now (to close them again). */
	final it.unimi.dsi.fastutil.longs.LongOpenHashSet open = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
	/** Goes up with every change, so players' games know when to be told again. */
	int version;

	public SeedData() {
	}

	private static SeedData of(final List<Entry> entries) {
		final SeedData data = new SeedData();
		for (Entry entry : entries) {
			data.seeds.put(entry.pos(), new Seed(entry.owner(), entry.water(), entry.open()));
			if (entry.open().isPresent()) {
				data.open.add(entry.pos());
			}
		}
		return data;
	}

	private List<Entry> entries() {
		final List<Entry> out = new ArrayList<>(this.seeds.size());
		for (Long2ObjectMap.Entry<Seed> entry : this.seeds.long2ObjectEntrySet()) {
			final Seed seed = entry.getValue();
			out.add(new Entry(entry.getLongKey(), seed.owner(), seed.water(), seed.open()));
		}
		return out;
	}

	/** This world's seeds. */
	public static SeedData of(final ServerLevel level) {
		return level.getAttachedOrCreate(SEEDS);
	}

	public @Nullable Seed get(final long pos) {
		return this.seeds.get(pos);
	}

	public void put(final ServerLevel level, final long pos, final Seed seed) {
		this.seeds.put(pos, seed);
		if (seed.open().isPresent()) {
			this.open.add(pos);
		} else {
			this.open.remove(pos);
		}
		this.changed(level);
	}

	public @Nullable Seed remove(final ServerLevel level, final long pos) {
		final Seed was = this.seeds.remove(pos);
		this.open.remove(pos);
		if (was != null) {
			this.changed(level);
		}
		return was;
	}

	public boolean isEmpty() {
		return this.seeds.isEmpty();
	}

	public int size() {
		return this.seeds.size();
	}

	/** (Saved with the world again, and players near it told.) */
	void changed(final ServerLevel level) {
		this.version++;
		level.setAttached(SEEDS, this);
	}

	Long2ObjectOpenHashMap<Seed> all() {
		return this.seeds;
	}
}
