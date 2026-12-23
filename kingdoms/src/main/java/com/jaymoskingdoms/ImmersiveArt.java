package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Immersive Paintings (GPL-3.0-only, by Conczin / Luke100000; shipped unchanged) tied into our art trade, from Andy's
 * picks i1 to i6. Only vanilla types here: what touches his classes is in {@link ImmersiveLink}, called only while the mod
 * is loaded ({@link #LOADED}).
 * <ul>
 * <li>(i1) His painting is no longer crafted: our easel ({@link EaselPainting}) stretches a canvas, taking the time and dyes
 * it takes now, in more sizes. Hung, the canvas opens his screen, and its painter (and nobody else) puts a picture of
 * their own on it that fits it. Then it is set for good. A glow ink sac in the pack makes it a glowing canvas.</li>
 * <li>(i2) The canvas carries the painter's signed work ({@link Artworks.Work}), so it sells to nobles (who hang it in
 * their seat), can be lifted off a realm's wall and fenced, as any other work.</li>
 * <li>(i3) His graffiti stays, but a picture sprayed on where a realm's law holds is vandalism, and its guards come
 * and scrub it off ({@link #scrub}).</li>
 * <li>(i4) His bundled pictures are switched off: they are by 22 outside artists, not his to give.</li>
 * <li>(i5) Frames, materials and depth stay, and come down with the picture.</li>
 * <li>(i6) His server settings stay at his defaults: anyone uploads, everyone sees everyone's, unsafe pictures blurred.</li>
 * </ul>
 */
public final class ImmersiveArt {
	public static final String MOD_ID = "immersive_paintings";
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD_ID);

	/** Easel sizes while his mod is loaded: ours, then bigger canvases (width, height). */
	static final int[][] SIZES = {{1, 1}, {1, 2}, {2, 1}, {2, 2}, {3, 2}, {2, 3}, {3, 3}, {4, 2}, {4, 3}, {4, 4}};

	/** How far a guard comes to scrub graffiti off; how close he works; how long it takes (ticks); how often this runs. */
	static final double SCRUB_SEEK = 24.0, SCRUB_REACH = 2.5;
	static final int SCRUB_TICKS = 80, SCRUB_EVERY = 10;
	static final double SCRUB_WALK = 0.8;

	/** A graffiti sprayed where a realm's law holds: that realm's id, for its guards to scrub off. On the graffiti. */
	static final AttachmentType<Integer> GRAFFITI = AttachmentRegistry.create(JaymosKingdoms.id("graffiti_realm"), b -> b.persistent(Codec.INT));

	private static final class Scrub {
		final ResourceKey<Level> dimension;
		final int realm;
		@Nullable UUID guard;
		int done;

		Scrub(ResourceKey<Level> dimension, int realm) {
			this.dimension = dimension;
			this.realm = realm;
		}
	}

	/** Graffiti waiting to be scrubbed, by entity: only loaded ones (a graffiti loading again comes back in). */
	private static final Map<UUID, Scrub> SCRUBS = new HashMap<>();

	private ImmersiveArt() {
	}

	static void register() {
		bundledOff();
		ServerLifecycleEvents.SERVER_STARTING.register(server -> bundledOff());
		ServerLifecycleEvents.START_DATA_PACK_RELOAD.register((server, resources) -> bundledOff());
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			Integer realm = entity.getAttached(GRAFFITI);
			if (realm != null) {
				SCRUBS.put(entity.getUUID(), new Scrub(level.dimension(), realm));
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> SCRUBS.remove(entity.getUUID()));
		ServerTickEvents.END_SERVER_TICK.register(ImmersiveArt::scrub);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SCRUBS.clear());
	}

	/**
	 * (i4) His bundled pictures off: his common config's {@code enableBundledPaintings}, read when data packs load, so it is
	 * set before every load. By reflection, so nothing here needs his config classes.
	 */
	private static void bundledOff() {
		try {
			Object common = Class.forName("net.conczin.immersive_paintings.registry.Config").getField("COMMON").get(null);
			common.getClass().getField("enableBundledPaintings").setBoolean(common, false);
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosKingdoms.LOGGER.warn("Couldn't switch Immersive Paintings' bundled pictures off", e);
		}
	}

	// ---- what is his ------------------------------------------------------------------------------------------------

	/** One of his items (painting, glowing painting, graffiti, glowing graffiti). */
	static boolean isItem(ItemStack stack) {
		return LOADED && !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(MOD_ID);
	}

	/** One of his pictures on a wall. */
	static boolean isPicture(@Nullable Entity entity) {
		return LOADED && entity instanceof HangingEntity && BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getNamespace().equals(MOD_ID);
	}

	static int blocks(HangingEntity picture) {
		return Math.max(1, ImmersiveLink.width(picture)) * Math.max(1, ImmersiveLink.height(picture));
	}

	/** What {@code picture} remembers: its canvas (or its own size), the picture on it and how it was framed. */
	private static Artworks.Canvas canvasOf(HangingEntity picture) {
		Artworks.Canvas hung = picture.getAttached(Artworks.HUNG_CANVAS);
		int w = hung != null ? hung.width() : ImmersiveLink.width(picture), h = hung != null ? hung.height() : ImmersiveLink.height(picture);
		String motive = ImmersiveLink.motive(picture);
		String name = hung != null && hung.motive().equals(motive) ? hung.name() : "";
		if (name.isEmpty() && !motive.isEmpty() && picture.level() instanceof ServerLevel level) {
			name = ImmersiveLink.name(level.getServer(), motive);
		}
		return new Artworks.Canvas(w, h, motive, name, ImmersiveLink.frame(picture), ImmersiveLink.material(picture), ImmersiveLink.depth(picture));
	}

	/** (i5) The item {@code picture} comes down as: its kind, its work, and its canvas (picture, frame, depth kept). */
	static ItemStack takenDown(HangingEntity picture) {
		ItemStack stack = new ItemStack(ImmersiveLink.item(picture));
		Artworks.Work work = Artworks.work(picture);
		if (work != null) {
			stack.set(Artworks.WORK, work);
		}
		Artworks.Canvas canvas = canvasOf(picture);
		if (work != null || canvas.painted() || picture.getAttached(Artworks.HUNG_CANVAS) != null) {
			stack.set(Artworks.CANVAS, canvas);
		}
		return stack;
	}

	// ---- the easel (i1) -----------------------------------------------------------------------------------------------

	/**
	 * A canvas stretched at our easel: his painting (glowing, using up a glow ink sac, if {@code player} has one), carrying
	 * the work signed {@code work} and a blank canvas {@code w} by {@code h}.
	 */
	static ItemStack canvas(ServerPlayer player, int w, int h, Artworks.Work work) {
		boolean glow = take(player, Items.GLOW_INK_SAC);
		Item item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(MOD_ID, glow ? "glow_painting" : "painting"));
		ItemStack stack = new ItemStack(item);
		stack.set(Artworks.WORK, work);
		stack.set(Artworks.CANVAS, Artworks.Canvas.blank(w, h));
		return stack;
	}

	private static boolean take(ServerPlayer player, Item item) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			ItemStack s = inventory.getItem(i);
			if (s.is(item)) {
				s.shrink(1);
				inventory.setChanged();
				return true;
			}
		}
		return false;
	}

	// ---- hanging -----------------------------------------------------------------------------------------------------

	/** Before {@code entity} is checked for room: the picture, frame and depth its item remembers go back on it. */
	public static void restore(Entity entity, ItemStack stack) {
		Artworks.Canvas c = stack.get(Artworks.CANVAS);
		if (c != null) {
			ImmersiveLink.restore(entity, c);
		}
	}

	/** {@code player} hung {@code entity} from {@code stack}: its canvas and work go on it, and it is theirs. */
	public static void hung(Entity entity, ItemStack stack, @Nullable Player player) {
		if (!(entity instanceof HangingEntity picture) || entity.level().isClientSide()) {
			return;
		}
		Artworks.Canvas c = stack.get(Artworks.CANVAS);
		if (c != null) {
			picture.setAttached(Artworks.HUNG_CANVAS, c);
		}
		Artworks.placed(entity, stack, player);
		if (player instanceof ServerPlayer sp && c != null && c.painted() && ImmersiveLink.graffiti(picture)) {
			// (a graffiti taken down and sprayed on again is the same vandalism)
			vandal(sp, picture);
		}
	}

	/**
	 * (i1, i3) May {@code player} put picture {@code motive} on {@code picture}? Graffiti always (where it is a crime is
	 * {@link #chosen}); a canvas only by its painter, only while blank, only with their own upload that fits it. Says why not.
	 */
	public static boolean mayChoose(Player player, HangingEntity picture, Identifier motive) {
		if (!(player instanceof ServerPlayer sp) || !(picture.level() instanceof ServerLevel level) || ImmersiveLink.graffiti(picture)) {
			return true;
		}
		Artworks.Canvas c = picture.getAttached(Artworks.HUNG_CANVAS);
		Artworks.Work work = Artworks.work(picture);
		boolean op = sp.isCreative() || Commands.LEVEL_GAMEMASTERS.check(sp.permissions());
		if (c == null || work == null) {
			return op || refuse(sp, "not_canvas");
		}
		if (c.painted()) {
			return refuse(sp, "set");
		}
		if (op) {
			return true;
		}
		if (!work.painter().equals(sp.getUUID())) {
			return refuse(sp, "not_yours");
		}
		MinecraftServer server = level.getServer();
		UUID author = ImmersiveLink.author(server, motive.toString());
		if (author != null && !author.equals(sp.getUUID())) {
			return refuse(sp, "not_your_picture");
		}
		int[] size = ImmersiveLink.size(server, motive.toString());
		if (size != null && (size[0] > c.width() || size[1] > c.height())) {
			sp.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.canvas.too_big", size[0], size[1], c.width(), c.height())
				.withStyle(ChatFormatting.RED));
			return false;
		}
		return true;
	}

	private static boolean refuse(ServerPlayer player, String why) {
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.canvas." + why).withStyle(ChatFormatting.RED));
		return false;
	}

	/** {@code player} put picture {@code motive} on {@code picture}: a canvas is set for good; graffiti may be a crime. */
	public static void chosen(Player player, HangingEntity picture, Identifier motive) {
		if (!(player instanceof ServerPlayer sp) || !(picture.level() instanceof ServerLevel level)) {
			return;
		}
		if (ImmersiveLink.graffiti(picture)) {
			vandal(sp, picture);
			return;
		}
		Artworks.Canvas c = picture.getAttached(Artworks.HUNG_CANVAS);
		if (c != null && !c.painted()) {
			String id = motive.toString();
			picture.setAttached(Artworks.HUNG_CANVAS, new Artworks.Canvas(c.width(), c.height(), id, ImmersiveLink.name(level.getServer(), id),
				c.frame(), c.material(), c.depth()));
			level.playSound(null, picture.blockPosition(), SoundEvents.VILLAGER_WORK_CARTOGRAPHER, SoundSource.PLAYERS, 0.8F, 1.0F);
		}
	}

	/**
	 * Server side, may {@code player} change {@code picture} at all (his screen, his hits)? Not one of a realm's own on its
	 * wall, which is lifted down or left alone ({@link PaintingTheft}).
	 */
	public static boolean mayModify(Player player, HangingEntity picture) {
		return !(player instanceof ServerPlayer sp) || !(picture.level() instanceof ServerLevel level) || PaintingTheft.owner(level, picture, sp) == null;
	}

	/** (i5) {@code picture} was broken: it comes down as itself (work, picture and frame kept). True: done here. */
	public static boolean dropped(HangingEntity picture, ServerLevel level, @Nullable Entity breaker) {
		SCRUBS.remove(picture.getUUID());
		if (Artworks.dropped(picture, level, breaker)) {
			return true;
		}
		if (!level.getGameRules().get(GameRules.ENTITY_DROPS)) {
			return true;
		}
		picture.playSound(SoundEvents.PAINTING_BREAK, 1.0F, 1.0F);
		if (breaker instanceof Player p && p.hasInfiniteMaterials()) {
			return true;
		}
		ItemStack stack = Artworks.takenDown(picture);
		if (!stack.isEmpty()) {
			picture.spawnAtLocation(level, stack);
		}
		return true;
	}

	// ---- nobles hang what they buy (i2) ---------------------------------------------------------------------------------

	/** A canvas a noble of {@code f} bought goes up on the walls round its seat (true if it found a place). */
	static boolean hangBought(ServerLevel level, Faction f, ItemStack sold, Artworks.Work work) {
		Artworks.Canvas canvas = sold.get(Artworks.CANVAS);
		if (canvas == null || !canvas.painted()) {
			// (a blank canvas is bought for the painter's name, and put away)
			return false;
		}
		BlockPos min = HungWorks.seatMin(f), max = HungWorks.seatMax(f);
		RandomSource random = level.getRandom();
		int sx = max.getX() - min.getX() + 1, sy = max.getY() - min.getY() + 1, sz = max.getZ() - min.getZ() + 1;
		for (int t = 0; t < HungWorks.TRIES; t++) {
			BlockPos pos = new BlockPos(min.getX() + random.nextInt(sx), min.getY() + random.nextInt(sy), min.getZ() + random.nextInt(sz));
			if (!Loaded.made(level, pos) || !Loaded.made(level, pos.offset(-3, 0, -3), pos.offset(3, 0, 3)) || !level.getBlockState(pos).isAir()
				|| level.canSeeSky(pos)) {
				continue;
			}
			int turn = random.nextInt(4);
			for (int i = 0; i < 4; i++) {
				Direction facing = Direction.from2DDataValue((turn + i) % 4);
				if (!level.getBlockState(pos.relative(facing.getOpposite())).isSolidRender()) {
					continue;
				}
				HangingEntity picture = ImmersiveLink.create(level, sold, pos, facing, canvas);
				if (picture == null) {
					continue;
				}
				picture.setAttached(Artworks.HUNG_CANVAS, canvas);
				picture.setAttached(Artworks.HANG, new Artworks.Hang(Optional.of(work), f.id(), false, Optional.empty(), Optional.empty()));
				level.addFreshEntity(picture);
				return true;
			}
		}
		return false;
	}

	// ---- graffiti (i3) -------------------------------------------------------------------------------------------------

	/** {@code player} sprayed a picture on as graffiti: where a realm's law holds, vandalism, and its guards will scrub it off. */
	private static void vandal(ServerPlayer player, HangingEntity picture) {
		if (!(picture.level() instanceof ServerLevel level) || player.isCreative()) {
			return;
		}
		Faction f = Theft.lawAt(level, picture.blockPosition());
		if (f == null || !f.type().isRealm() || Theft.exempt(player, f)) {
			return;
		}
		picture.setAttached(GRAFFITI, f.id());
		SCRUBS.put(picture.getUUID(), new Scrub(level.dimension(), f.id()));
		Theft.commit(player, level, f, Theft.Crime.GRAFFITI, picture.blockPosition(), null, false);
	}

	/** A guard of the realm walks to each graffiti on its walls and scrubs it off: a few seconds of brushing, then it's gone. */
	private static void scrub(MinecraftServer server) {
		if (SCRUBS.isEmpty() || server.getTickCount() % SCRUB_EVERY != 0) {
			return;
		}
		Iterator<Map.Entry<UUID, Scrub>> it = SCRUBS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Scrub> e = it.next();
			Scrub s = e.getValue();
			ServerLevel level = server.getLevel(s.dimension);
			Entity entity = level == null ? null : level.getEntity(e.getKey());
			Faction f = Factions.get(server, s.realm);
			if (!(entity instanceof HangingEntity picture) || entity.isRemoved() || f == null || f.fallen()) {
				it.remove();
				continue;
			}
			PathfinderMob guard = guard(level, f, picture, s);
			if (guard == null) {
				s.done = 0;
				continue;
			}
			double cx = picture.getX(), cy = picture.getY(), cz = picture.getZ();
			if (guard.distanceToSqr(cx, cy, cz) > SCRUB_REACH * SCRUB_REACH) {
				guard.getNavigation().moveTo(cx, cy, cz, SCRUB_WALK);
				continue;
			}
			guard.getNavigation().stop();
			guard.getLookControl().setLookAt(cx, cy, cz);
			guard.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, picture.blockPosition(), SoundEvents.BRUSH_GENERIC, SoundSource.NEUTRAL, 0.7F, 0.9F);
			level.sendParticles(ParticleTypes.SPLASH, cx, cy, cz, 4, 0.3, 0.3, 0.3, 0.0);
			s.done += SCRUB_EVERY;
			if (s.done >= SCRUB_TICKS) {
				it.remove();
				picture.removeAttached(GRAFFITI);
				level.sendParticles(ParticleTypes.SPLASH, cx, cy, cz, 16, 0.5, 0.5, 0.5, 0.0);
				picture.discard();
			}
		}
	}

	/** The guard on {@code picture}: the one already at it if he still can, else the nearest free one of {@code f}'s. */
	private static @Nullable PathfinderMob guard(ServerLevel level, Faction f, HangingEntity picture, Scrub s) {
		AABB box = picture.getBoundingBox().inflate(SCRUB_SEEK);
		PathfinderMob best = null;
		double bestD = Double.MAX_VALUE;
		for (Worker w : Underworld.guards(level, f, box)) {
			PathfinderMob mob = w.mob();
			if (mob.getTarget() != null || Arrests.busy(mob)) {
				continue;
			}
			if (mob.getUUID().equals(s.guard)) {
				return mob;
			}
			double d = mob.distanceToSqr(picture);
			if (d < bestD) {
				bestD = d;
				best = mob;
			}
		}
		if (best != null && !best.getUUID().equals(s.guard)) {
			s.guard = best.getUUID();
			s.done = 0;
		}
		return best;
	}
}
