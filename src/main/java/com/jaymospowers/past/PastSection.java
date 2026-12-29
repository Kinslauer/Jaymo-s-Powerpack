package com.jaymospowers.past;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Sixteen blocks cubed of the world as they once stood: every block, lowest layer first (x, then z, then y), and what the
 * chests, signs and machines among them held. Blocks are written by name, so a copy outlives the game's own numbering of
 * them, which changes with every mod added.
 */
public record PastSection(BlockState[] blocks, List<CompoundTag> holders) {
	public static final int SIZE = 16 * 16 * 16;
	private static final int FORMAT = 1;

	public BlockState at(int x, int y, int z) {
		return this.blocks[(y & 15) << 8 | (z & 15) << 4 | x & 15];
	}

	byte[] write() throws IOException {
		Reference2IntOpenHashMap<BlockState> numbers = new Reference2IntOpenHashMap<>();
		numbers.defaultReturnValue(-1);
		List<BlockState> kinds = new ArrayList<>();
		short[] cells = new short[SIZE];
		for (int i = 0; i < SIZE; i++) {
			int number = numbers.getInt(this.blocks[i]);
			if (number < 0) {
				number = kinds.size();
				numbers.put(this.blocks[i], number);
				kinds.add(this.blocks[i]);
			}
			cells[i] = (short) number;
		}
		ByteArrayOutputStream bytes = new ByteArrayOutputStream(1024);
		Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
		try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes, deflater))) {
			out.writeByte(FORMAT);
			out.writeShort(kinds.size());
			for (BlockState kind : kinds) {
				NbtIo.write(NbtUtils.writeBlockState(kind), out);
			}
			if (kinds.size() > 1) {
				// (the high halves first, all together: nearly always nothing but noughts)
				if (kinds.size() > 256) {
					for (short cell : cells) {
						out.writeByte(cell >> 8);
					}
				}
				for (short cell : cells) {
					out.writeByte(cell);
				}
			}
			out.writeInt(this.holders.size());
			for (CompoundTag holder : this.holders) {
				NbtIo.write(holder, out);
			}
		} finally {
			deflater.end();
		}
		return bytes.toByteArray();
	}

	static PastSection read(byte[] bytes) throws IOException {
		try (DataInputStream in = new DataInputStream(new InflaterInputStream(new ByteArrayInputStream(bytes)))) {
			int format = in.readByte();
			if (format != FORMAT) {
				throw new IOException("a past section of format " + format);
			}
			BlockState[] kinds = new BlockState[in.readUnsignedShort()];
			for (int i = 0; i < kinds.length; i++) {
				// (a block whose mod has gone reads as air)
				kinds[i] = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, NbtIo.read(in));
			}
			int[] cells = new int[SIZE];
			if (kinds.length > 1) {
				if (kinds.length > 256) {
					for (int i = 0; i < SIZE; i++) {
						cells[i] = in.readUnsignedByte() << 8;
					}
				}
				for (int i = 0; i < SIZE; i++) {
					cells[i] |= in.readUnsignedByte();
				}
			}
			BlockState[] blocks = new BlockState[SIZE];
			for (int i = 0; i < SIZE; i++) {
				blocks[i] = kinds[cells[i]];
			}
			List<CompoundTag> holders = new ArrayList<>();
			for (int left = in.readInt(); left > 0; left--) {
				holders.add(NbtIo.read(in));
			}
			return new PastSection(blocks, holders);
		}
	}
}
