package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * A player paints (pick p-player; Andy's answers r-phow, r-psize, r-pgrade). At an easel ({@link Easel}), with a blank
 * canvas in hand and dyes in the pack, hold use to paint: {@link #TICKS_PER_BLOCK} for every block of the picture, and
 * the bar keeps how far it got if you let go. Sneak and use the easel to pick the size (1x1, 1x2, 2x1, 2x2). Which
 * picture comes out is random among those that size; the grade goes by the Painter rank ({@link Careers.Job#PAINTER}):
 * an Apprentice paints sketches, a Journeyman now and then a fine work, a Master now and then a masterwork. It uses up
 * the canvas and a dye for every block. The work is signed with the player's name, and sells like any other.
 */
final class EaselPainting {
	/** My pick: five seconds a block of picture (a 2x2 takes twenty). */
	static final int TICKS_PER_BLOCK = 100;
	static final int HOLD_GRACE = 8;
	static final double REACH = 4.5;
	/** The sizes to pick from: width, height (bigger canvases while Immersive Paintings is loaded: {@link ImmersiveArt#SIZES}). */
	static final int[][] SIZES = ImmersiveArt.LOADED ? ImmersiveArt.SIZES : new int[][] {{1, 1}, {1, 2}, {2, 1}, {2, 2}};
	/** My picks for how often a rank's work comes out better: Journeyman fine; Master fine, masterwork. */
	static final float JOURNEYMAN_FINE = 0.3F, MASTER_FINE = 0.4F, MASTER_MASTER = 0.1F;

	/** Player → the size they picked (index in {@link #SIZES}). */
	private static final Map<UUID, Integer> SIZE = new HashMap<>();
	private static final Map<UUID, Work> PAINTING = new HashMap<>();
	/** Easel → how far a stopped painting got (ticks), and its size. */
	private static final Map<BlockPos, long[]> KEPT = new HashMap<>();

	private static final class Work {
		final BlockPos easel;
		final int size;
		final long need;
		long done;
		long held;

		Work(BlockPos easel, int size, long need, long done, long now) {
			this.easel = easel;
			this.size = size;
			this.need = need;
			this.done = done;
			this.held = now;
		}
	}

	private EaselPainting() {
	}

	static void register() {
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || Easel.BLOCK == null || !world.getBlockState(hit.getBlockPos()).is(Easel.BLOCK)) {
				return InteractionResult.PASS;
			}
			if (world.isClientSide() || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel level)) {
				return player.isShiftKeyDown() || player.getMainHandItem().is(Easel.CANVAS) ? InteractionResult.SUCCESS : InteractionResult.PASS;
			}
			BlockPos easel = hit.getBlockPos().immutable();
			if (sp.isShiftKeyDown()) {
				int next = (SIZE.getOrDefault(sp.getUUID(), 0) + 1) % SIZES.length;
				SIZE.put(sp.getUUID(), next);
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.easel.size", SIZES[next][0], SIZES[next][1]).withStyle(ChatFormatting.GOLD));
				return InteractionResult.SUCCESS;
			}
			if (!sp.getMainHandItem().is(Easel.CANVAS)) {
				return InteractionResult.PASS;
			}
			long now = level.getGameTime();
			Work w = PAINTING.get(sp.getUUID());
			if (w != null && w.easel.equals(easel)) {
				w.held = now;
				return InteractionResult.SUCCESS;
			}
			int size = SIZE.getOrDefault(sp.getUUID(), 0);
			int blocks = SIZES[size][0] * SIZES[size][1];
			if (dyes(sp) < blocks) {
				sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.easel.dyes", blocks).withStyle(ChatFormatting.RED));
				return InteractionResult.SUCCESS;
			}
			long[] kept = KEPT.get(easel);
			long done = kept != null && kept[1] == size ? kept[0] : 0L;
			long need = (long)TICKS_PER_BLOCK * blocks;
			PAINTING.put(sp.getUUID(), new Work(easel, size, need, Math.min(need - 1, done), now));
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(EaselPainting::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PAINTING.clear();
			KEPT.clear();
			SIZE.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (PAINTING.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, Work>> it = PAINTING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Work> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Work w = e.getValue();
			if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level) || !level.getBlockState(w.easel).is(Easel.BLOCK)) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			if (now - w.held > HOLD_GRACE || !player.getMainHandItem().is(Easel.CANVAS)
				|| player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(w.easel)) > REACH * REACH) {
				it.remove();
				KEPT.put(w.easel, new long[] {w.done, w.size});
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.easel.let_go").withStyle(ChatFormatting.GRAY));
				continue;
			}
			w.done++;
			if (w.done % 10 == 0) {
				player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, w.easel, SoundEvents.BRUSH_GENERIC, SoundSource.PLAYERS, 0.4F, 1.3F);
			}
			if (w.done < w.need) {
				if (w.done % 2 == 0) {
					HudBars.hold(player, "easel", w.done / (float)w.need, HudBars.GOLD, Component.translatable("bar.jaymoskingdoms.easel"), true);
				}
				continue;
			}
			it.remove();
			KEPT.remove(w.easel);
			finish(level, player, w);
		}
	}

	/** The picture is done: the canvas and the dyes go, a work comes off the easel. */
	private static void finish(ServerLevel level, ServerPlayer player, Work w) {
		int width = SIZES[w.size][0], height = SIZES[w.size][1];
		RandomSource random = level.getRandom();
		if (ImmersiveArt.LOADED) {
			canvas(level, player, w, width, height, random);
			return;
		}
		Holder<PaintingVariant> variant = picture(level, random, width, height);
		if (variant == null || dyes(player) < width * height) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.easel.dyes", width * height).withStyle(ChatFormatting.RED));
			return;
		}
		useDyes(player, width * height);
		player.getMainHandItem().shrink(1);
		Artworks.Grade grade = grade(random, Careers.of(player).rank(Careers.Job.PAINTER.key), variant);
		Faction f = Theft.lawAt(level, w.easel);
		Artworks.Work work = new Artworks.Work(player.getUUID(), CharacterNames.nameOf(player).getString(), grade.ordinal(), level.getGameTime() / 24000L,
			f == null ? -1 : f.id(), false);
		ItemStack stack = Artworks.stack(variant, work);
		Component title = Artworks.title(stack);
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		level.playSound(null, w.easel, SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.PLAYERS, 0.8F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.easel.done", title, Artworks.gradeName(grade)).withStyle(ChatFormatting.GOLD));
	}

	/**
	 * (Andy's Immersive Paintings pick i1) With Immersive Paintings loaded the easel stretches a canvas instead: signed and
	 * graded the same, blank until its painter hangs it and puts a picture of their own on it ({@link ImmersiveArt}).
	 */
	private static void canvas(ServerLevel level, ServerPlayer player, Work w, int width, int height, RandomSource random) {
		if (dyes(player) < width * height) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.easel.dyes", width * height).withStyle(ChatFormatting.RED));
			return;
		}
		useDyes(player, width * height);
		player.getMainHandItem().shrink(1);
		Artworks.Grade grade = grade(random, Careers.of(player).rank(Careers.Job.PAINTER.key), null);
		Faction f = Theft.lawAt(level, w.easel);
		Artworks.Work work = new Artworks.Work(player.getUUID(), CharacterNames.nameOf(player).getString(), grade.ordinal(), level.getGameTime() / 24000L,
			f == null ? -1 : f.id(), false);
		ItemStack stack = ImmersiveArt.canvas(player, width, height, work);
		if (!player.getInventory().add(stack) && !stack.isEmpty()) {
			player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		level.playSound(null, w.easel, SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.PLAYERS, 0.8F, 1.0F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.easel.canvas_done", width, height, Artworks.gradeName(grade))
			.withStyle(ChatFormatting.GOLD));
	}

	/** A picture exactly {@code w} by {@code h}, at random among ours. */
	private static @Nullable Holder<PaintingVariant> picture(ServerLevel level, RandomSource random, int w, int h) {
		List<Holder<PaintingVariant>> fits = new ArrayList<>();
		for (List<String> names : List.of(Artworks.MASTERS, Artworks.MOBS)) {
			for (String name : names) {
				Holder<PaintingVariant> v = Artworks.variant(level, name);
				if (v != null && v.value().width() == w && v.value().height() == h) {
					fits.add(v);
				}
			}
		}
		return fits.isEmpty() ? null : fits.get(random.nextInt(fits.size()));
	}

	/** The grade by Painter rank (a mob portrait is always a sketch; no picture yet: a canvas). */
	static Artworks.Grade grade(RandomSource random, int rank, @Nullable Holder<PaintingVariant> variant) {
		if (variant != null && Artworks.isMob(variant) || rank <= Careers.APPRENTICE) {
			return Artworks.Grade.SKETCH;
		}
		float r = random.nextFloat();
		if (rank >= Careers.MASTER) {
			return r < MASTER_MASTER ? Artworks.Grade.MASTER : r < MASTER_MASTER + MASTER_FINE ? Artworks.Grade.FINE : Artworks.Grade.SKETCH;
		}
		return r < JOURNEYMAN_FINE ? Artworks.Grade.FINE : Artworks.Grade.SKETCH;
	}

	private static int dyes(ServerPlayer player) {
		int n = 0;
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (inventory.getItem(i).is(ItemTags.DYES)) {
				n += inventory.getItem(i).getCount();
			}
		}
		return n;
	}

	private static void useDyes(ServerPlayer player, int n) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize() && n > 0; i++) {
			ItemStack s = inventory.getItem(i);
			if (s.is(ItemTags.DYES)) {
				int take = Math.min(n, s.getCount());
				s.shrink(take);
				n -= take;
			}
		}
		inventory.setChanged();
	}
}
