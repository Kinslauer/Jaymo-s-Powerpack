package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/**
 * (0.7.488) The mason's table's screen ({@code MasonScreen} on the client): the server sends the designs on the world,
 * what the table is doing and what it still needs; the screen sends back what's chosen (draw a design on a plan, take the
 * plan back, try skipped blocks again, offer the design to the settlement). The server decides everything and sends the
 * screen again with the result.
 */
public final class MasonNet {
	/** What the screen asks for. */
	public static final int REFRESH = 0, DRAW = 1, TAKE = 2, RETRY = 3, SUBMIT = 4, SAVE = 5;
	/** Copy a pattern book among your designs and draw it on a plan ({@link Library}). */
	public static final int COPY = 6;
	/** Ask for the full material list of the plan on the table ({@code PlanMaterialsScreen}). */
	public static final int MATERIALS = 7;
	/** Look at a world design, or a pattern book ({@link HouseView#look}), as a turnable model. */
	public static final int LOOK = 8, LOOK_BOOK = 9;
	/** Open the realm's town plan ({@link TownPlan}), for a table on the land of a realm the player belongs to. */
	public static final int TOWN_PLAN = 10;

	/** A design on the world: its name, size, blocks, who drew it, and whether a settlement's builders can put it up. */
	public record Design(String name, int w, int d, int h, int blocks, String author, boolean crews) {
		static void write(FriendlyByteBuf buf, Design d) {
			buf.writeUtf(d.name, 64);
			buf.writeVarInt(d.w);
			buf.writeVarInt(d.d);
			buf.writeVarInt(d.h);
			buf.writeVarInt(d.blocks);
			buf.writeUtf(d.author, 128);
			buf.writeBoolean(d.crews);
		}

		static Design read(FriendlyByteBuf buf) {
			return new Design(buf.readUtf(64), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128), buf.readBoolean());
		}
	}

	/**
	 * A masons' pattern book ({@link Library}): its id, name, size, blocks, who drew it, its land ({@code PLAINS}...,
	 * "" if none) and whether a settlement's builders also draw it.
	 */
	public record Book(String id, String name, int w, int d, int h, int blocks, String author, String land, boolean builders) {
		static void write(FriendlyByteBuf buf, Book b) {
			buf.writeUtf(b.id, 64);
			buf.writeUtf(b.name, 96);
			buf.writeVarInt(b.w);
			buf.writeVarInt(b.d);
			buf.writeVarInt(b.h);
			buf.writeVarInt(b.blocks);
			buf.writeUtf(b.author, 128);
			buf.writeUtf(b.land, 16);
			buf.writeBoolean(b.builders);
		}

		static Book read(FriendlyByteBuf buf) {
			return new Book(buf.readUtf(64), buf.readUtf(96), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(128),
				buf.readUtf(16), buf.readBoolean());
		}
	}

	/** One material still to lay, and how many. */
	public record Need(ItemStack item, int count) {
	}

	/**
	 * Server to client: open (or refresh) the screen of the table at {@code pos}. {@code plan}: the design in the table
	 * ("" for none); {@code laid}/{@code total}: blocks done; {@code waiting}: the item it waits for (empty for none);
	 * {@code blankPlans}: building plans the player carries; {@code marked}: they've two corners marked with a surveyor's
	 * rod (so the build between can be saved); {@code townPlan}: the table stands on the land of a realm they belong to,
	 * so it opens that realm's town plan; {@code note}: the last answer, to show at the bottom; {@code books}: the masons'
	 * pattern books.
	 */
	public record Open(BlockPos pos, List<Design> designs, List<Book> books, String plan, int laid, int total, boolean done, int skipped, ItemStack waiting, List<Need> needs,
		int blankPlans, boolean marked, boolean townPlan, Component note) implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosKingdoms.id("mason_open"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.pos);
			buf.writeVarInt(p.designs.size());
			p.designs.forEach(d -> Design.write(buf, d));
			buf.writeVarInt(p.books.size());
			p.books.forEach(b -> Book.write(buf, b));
			buf.writeUtf(p.plan, 64);
			buf.writeVarInt(p.laid);
			buf.writeVarInt(p.total);
			buf.writeBoolean(p.done);
			buf.writeVarInt(p.skipped);
			ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, p.waiting);
			buf.writeVarInt(p.needs.size());
			for (Need n : p.needs) {
				ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, n.item);
				buf.writeVarInt(n.count);
			}
			buf.writeVarInt(p.blankPlans);
			buf.writeBoolean(p.marked);
			buf.writeBoolean(p.townPlan);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.note);
		}, buf -> {
			BlockPos pos = buf.readBlockPos();
			int n = buf.readVarInt();
			List<Design> designs = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				designs.add(Design.read(buf));
			}
			int nb = buf.readVarInt();
			List<Book> books = new ArrayList<>();
			for (int i = 0; i < nb; i++) {
				books.add(Book.read(buf));
			}
			String plan = buf.readUtf(64);
			int laid = buf.readVarInt(), total = buf.readVarInt();
			boolean done = buf.readBoolean();
			int skipped = buf.readVarInt();
			ItemStack waiting = ItemStack.OPTIONAL_STREAM_CODEC.decode(buf);
			int m = buf.readVarInt();
			List<Need> needs = new ArrayList<>();
			for (int i = 0; i < m; i++) {
				needs.add(new Need(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readVarInt()));
			}
			return new Open(pos, designs, books, plan, laid, total, done, skipped, waiting, needs, buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
				ComponentSerialization.STREAM_CODEC.decode(buf));
		});

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** One material a plan still needs: how many, how many the player carries (dirt counted for grass and paths). */
	public record Mat(ItemStack item, int need, int have) {
		public int shortBy() {
			return Math.max(0, this.need - this.have);
		}
	}

	/**
	 * Server to client: the full material list of plan {@code design}, short first. {@code table}: the table it's in, to go
	 * back to (null for a plan in hand); {@code laid}: it's laid out here, so what's already in place isn't counted.
	 */
	public record Materials(String design, java.util.Optional<BlockPos> table, boolean laid, List<Mat> mats) implements CustomPacketPayload {
		public static final Type<Materials> TYPE = new Type<>(JaymosKingdoms.id("mason_materials"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Materials> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeUtf(p.design, 64);
			buf.writeOptional(p.table, BlockPos.STREAM_CODEC);
			buf.writeBoolean(p.laid);
			buf.writeVarInt(p.mats.size());
			for (Mat m : p.mats) {
				ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, m.item);
				buf.writeVarInt(m.need);
				buf.writeVarInt(m.have);
			}
		}, buf -> {
			String design = buf.readUtf(64);
			java.util.Optional<BlockPos> table = buf.readOptional(BlockPos.STREAM_CODEC);
			boolean laid = buf.readBoolean();
			int n = Math.min(buf.readVarInt(), MAX_MATS);
			List<Mat> mats = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				mats.add(new Mat(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt()));
			}
			return new Materials(design, table, laid, mats);
		});

		@Override
		public Type<Materials> type() {
			return TYPE;
		}
	}

	/** The most materials one list holds (more kinds of block than any design has). */
	static final int MAX_MATS = 2048;

	/** Client to server: {@code action} at the table at {@code pos}, on design {@code name} (DRAW, SUBMIT, SAVE). */
	public record Act(BlockPos pos, int action, String name) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("mason_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBlockPos(p.pos);
			buf.writeVarInt(p.action);
			buf.writeUtf(p.name, 64);
		}, buf -> new Act(buf.readBlockPos(), buf.readVarInt(), buf.readUtf(64)));

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	private MasonNet() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Materials.TYPE, Materials.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> MasonTable.act(context.player(), payload));
	}
}
