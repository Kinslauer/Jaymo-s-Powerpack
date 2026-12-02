package com.jaymoskingdoms;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The wayfarer's ring (Black Panther port, row A17): the relic of the {@link MountainShrine mountain sanctum}. It answers
 * only someone with mana of their own ({@link Mana#hasMana}). Sneak + use in the air turns it to its next working (sneak +
 * use looking up, while it seeks, turns it to the next land); use works it:
 * <ul>
 * <li><b>Seek</b>: a pair of doors, one in front of you and one on the nearest ground of the land it is turned to (within
 * {@link #SEEK_RANGE} blocks).</li>
 * <li><b>Pair</b>: sneak + use on a block marks it; use opens a pair of doors between you and the mark (same world,
 * within {@link #PAIR_RANGE}).</li>
 * <li><b>Trap</b>: a tear opens under what you look at (within {@link #TRAP_RANGE}); a moment later it drops through and
 * falls out of the sky {@link #DROP_AWAY} blocks away.</li>
 * <li><b>Mirror</b>: one door in front of you, its twin where you look (within {@link #MIRROR_RANGE}): shots that go into
 * the first come out of the second, flying back at whoever shot them.</li>
 * </ul>
 * Arsenal's rifts are Powers' own drawing, which Kingdoms can't call; these doors are drawn with the shared magic shapes
 * ({@link Fx}, Powers' {@code MagicFx}: a standing ring, with motes).
 * <p>
 * <b>The cost</b> (so it never empties the roads and caravans): every door pair takes {@link #SEEK_MANA} or
 * {@link #PAIR_MANA} mana and an ender pearl; the ring then rests a tick for every {@link #REST_PER_TICK} blocks folded
 * (never less than {@link #REST_MIN}, never more than {@link #REST_MAX}); whoever crosses comes out wayworn (hungry and
 * reeling); and only people on foot and the pets that follow them go through: never a rider, a mount, a cart or a boat, and
 * never anyone's villagers or caravans. Doors stand {@link #DOOR_TICKS} ticks.
 */
public final class WayRing extends Item {
	// ---- tuning ----
	/** Seek: how far it looks for the land (blocks), how finely, and the mana. Pair: the farthest mark, and the mana. */
	static final int SEEK_RANGE = 2400, SEEK_STEP = 32;
	static final float SEEK_MANA = 40.0F, PAIR_MANA = 30.0F;
	static final double PAIR_RANGE = 2000.0;
	/** The rest after a fold: a tick per this many blocks, never less or more than these (ticks: 1 and 20 minutes). */
	static final double REST_PER_TICK = 0.5;
	static final int REST_MIN = 20 * 60, REST_MAX = 20 * 60 * 20;
	/** Trap: reach, mana, rest; how long before it drops; how far off and how high it falls from. */
	static final double TRAP_RANGE = 16.0;
	static final float TRAP_MANA = 20.0F;
	static final int TRAP_REST = 20 * 30, TRAP_DELAY = 12, DROP_AWAY = 18, DROP_HIGH = 18;
	/** Mirror: reach, mana, rest. */
	static final double MIRROR_RANGE = 24.0;
	static final float MIRROR_MANA = 25.0F;
	static final int MIRROR_REST = 20 * 45;
	/** A door: how long it stands, how far in front of you it opens, how close counts as going in, and the wait before going back. */
	static final int DOOR_TICKS = 200, CROSS_WAIT = 40;
	static final double DOOR_AHEAD = 2.5, DOOR_REACH = 0.8;
	/** Wayworn: hunger and reeling after a crossing (ticks). */
	static final int WAYWORN_HUNGER = 20 * 30, WAYWORN_REEL = 60;
	/** The doors' colour, and how often they are drawn (ticks). */
	static final int COLOR = 0x9A6BFF, DRAW_EVERY = 6;

	static final int SEEK = 0, PAIR = 1, TRAP = 2, MIRROR = 3;
	static final String[] MODES = {"seek", "pair", "trap", "mirror"};
	/** The lands it can seek, by words in the biome's name. */
	static final String[][] LANDS = {
		{"plains", "plains", "meadow"}, {"forest", "forest"}, {"taiga", "taiga", "grove"}, {"snow", "snowy", "frozen", "ice"},
		{"desert", "desert"}, {"savanna", "savanna"}, {"jungle", "jungle", "bamboo"}, {"swamp", "swamp"},
		{"badlands", "badlands"}, {"peaks", "peaks", "slopes"}, {"beach", "beach"}, {"cherry", "cherry"}, {"mushroom", "mushroom"}};
	private static final String MODE_KEY = "way_mode", LAND_KEY = "way_land", MARK_KEY = "way_mark", MARK_WORLD_KEY = "way_mark_world";

	public static Item RING;

	/** A standing door, and its twin. */
	private static final class Door {
		final ResourceKey<Level> world;
		final Vec3 at, facing;
		final long until;
		final boolean mirror;
		@Nullable Door twin;

		Door(ResourceKey<Level> world, Vec3 at, Vec3 facing, long until, boolean mirror) {
			this.world = world;
			this.at = at;
			this.facing = facing;
			this.until = until;
			this.mirror = mirror;
		}
	}

	/** A tear under something, and when it drops. */
	private record Trap(ResourceKey<Level> world, UUID who, Vec3 at, long drops) {
	}

	private static final List<Door> DOORS = new ArrayList<>();
	private static final List<Trap> TRAPS = new ArrayList<>();
	/** Who just came through a door, until when they may go in again. */
	private static final Map<UUID, Long> CROSSED = new HashMap<>();

	WayRing(Properties properties) {
		super(properties);
	}

	static void register() {
		RING = Arcana.item("wayfarers_ring", p -> new WayRing(p.stacksTo(1)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.accept(RING));
		ServerTickEvents.END_SERVER_TICK.register(WayRing::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DOORS.clear();
			TRAPS.clear();
			CROSSED.clear();
		});
	}

	private static void say(ServerPlayer player, String key, Object... args) {
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.way_ring." + key, args).withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	private static int get(ItemStack stack, String key) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data == null ? 0 : data.copyTag().getIntOr(key, 0);
	}

	private static Component turned(ItemStack stack) {
		int mode = Math.floorMod(get(stack, MODE_KEY), MODES.length);
		Component name = Component.translatable("message.jaymoskingdoms.way_ring.mode." + MODES[mode]);
		if (mode == SEEK) {
			return Component.translatable("message.jaymoskingdoms.way_ring.seeking", name,
				Component.translatable("message.jaymoskingdoms.way_ring.land." + LANDS[Math.floorMod(get(stack, LAND_KEY), LANDS.length)][0]));
		}
		return name;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (!(context.getPlayer() instanceof ServerPlayer player) || !player.isShiftKeyDown() || Math.floorMod(get(context.getItemInHand(), MODE_KEY), MODES.length) != PAIR) {
			return InteractionResult.PASS;
		}
		if (!Mana.hasMana(player)) {
			say(player, "deaf");
			return InteractionResult.FAIL;
		}
		BlockPos mark = context.getClickedPos().relative(context.getClickedFace());
		String world = player.level().dimension().identifier().toString();
		CustomData.update(DataComponents.CUSTOM_DATA, context.getItemInHand(), tag -> {
			tag.putLong(MARK_KEY, mark.asLong());
			tag.putString(MARK_WORLD_KEY, world);
		});
		Fx.sigil(player.level(), Vec3.atBottomCenterOf(mark), 1.0F, COLOR, 40);
		player.level().playSound(null, mark, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 0.8F);
		say(player, "marked");
		return InteractionResult.SUCCESS;
	}

	@Override
	public InteractionResult use(Level level, Player who, InteractionHand hand) {
		if (!(who instanceof ServerPlayer player)) {
			return InteractionResult.SUCCESS;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (!Mana.hasMana(player)) {
			say(player, "deaf");
			return InteractionResult.FAIL;
		}
		int mode = Math.floorMod(get(stack, MODE_KEY), MODES.length);
		if (player.isShiftKeyDown()) {
			if (mode == SEEK && player.getXRot() < -50.0F) {
				CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(LAND_KEY, Math.floorMod(get(stack, LAND_KEY) + 1, LANDS.length)));
			} else {
				CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putInt(MODE_KEY, Math.floorMod(mode + 1, MODES.length)));
			}
			player.sendOverlayMessage(turned(stack).copy().withStyle(ChatFormatting.LIGHT_PURPLE));
			level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_STEP, SoundSource.PLAYERS, 0.8F, 1.4F);
			return InteractionResult.SUCCESS;
		}
		ServerLevel server = player.level();
		return switch (mode) {
			case SEEK -> seek(server, player, stack);
			case PAIR -> pair(server, player, stack);
			case TRAP -> trap(server, player, stack);
			default -> mirror(server, player, stack);
		};
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> builder, TooltipFlag flag) {
		builder.accept(turned(stack).copy().withStyle(ChatFormatting.DARK_PURPLE));
		builder.accept(Component.translatable("item.jaymoskingdoms.wayfarers_ring.hint").withStyle(ChatFormatting.DARK_GRAY));
	}

	// ---- the workings ------------------------------------------------------------------------------------------------

	/** Where a door opens in front of {@code player}: {@link #DOOR_AHEAD} along their facing, on the ground. */
	private static Vec3 ahead(ServerPlayer player) {
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		return player.position().add(look.scale(DOOR_AHEAD));
	}

	/** An ender pearl and {@code mana}, paid; false (and nothing taken) if either is short. */
	private static boolean payFold(ServerPlayer player, float mana) {
		if (!player.isCreative() && player.getInventory().countItem(Items.ENDER_PEARL) < 1) {
			say(player, "no_pearl");
			return false;
		}
		if (!Mana.pay(player, mana, Mana.WILL)) {
			return false;
		}
		if (!player.isCreative()) {
			for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
				ItemStack s = player.getInventory().getItem(i);
				if (s.is(Items.ENDER_PEARL)) {
					s.shrink(1);
					break;
				}
			}
		}
		return true;
	}

	/** How long the ring rests after folding {@code distance} blocks. */
	static int rest(double distance) {
		return Mth.clamp((int)Math.round(distance / REST_PER_TICK), REST_MIN, REST_MAX);
	}

	private static InteractionResult seek(ServerLevel level, ServerPlayer player, ItemStack stack) {
		String[] land = LANDS[Math.floorMod(get(stack, LAND_KEY), LANDS.length)];
		Pair<BlockPos, Holder<Biome>> found = level.findClosestBiome3d(h -> h.unwrapKey().map(k -> {
			String path = k.identifier().getPath();
			for (int i = 1; i < land.length; i++) {
				if (path.contains(land[i])) {
					return true;
				}
			}
			return false;
		}).orElse(false), player.blockPosition(), SEEK_RANGE, SEEK_STEP, 64);
		if (found == null) {
			say(player, "no_land");
			return InteractionResult.FAIL;
		}
		BlockPos to = footing(level, found.getFirst());
		if (to == null) {
			say(player, "no_footing");
			return InteractionResult.FAIL;
		}
		return fold(level, player, stack, Vec3.atBottomCenterOf(to), SEEK_MANA);
	}

	private static InteractionResult pair(ServerLevel level, ServerPlayer player, ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null || !data.copyTag().contains(MARK_KEY)) {
			say(player, "no_mark");
			return InteractionResult.FAIL;
		}
		if (!data.copyTag().getStringOr(MARK_WORLD_KEY, "").equals(level.dimension().identifier().toString())) {
			say(player, "other_world");
			return InteractionResult.FAIL;
		}
		BlockPos mark = BlockPos.of(data.copyTag().getLongOr(MARK_KEY, 0L));
		if (Math.sqrt(mark.distSqr(player.blockPosition())) > PAIR_RANGE) {
			say(player, "too_far");
			return InteractionResult.FAIL;
		}
		return fold(level, player, stack, Vec3.atBottomCenterOf(mark), PAIR_MANA);
	}

	/** Two doors: one ahead of {@code player}, one at {@code there}, paid for and the ring set to rest. */
	private static InteractionResult fold(ServerLevel level, ServerPlayer player, ItemStack stack, Vec3 there, float mana) {
		Vec3 here = ahead(player);
		double distance = here.distanceTo(there);
		if (!payFold(player, mana)) {
			return InteractionResult.FAIL;
		}
		long until = level.getGameTime() + DOOR_TICKS;
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		Door a = new Door(level.dimension(), here, facing.scale(-1.0), until, false);
		Door b = new Door(level.dimension(), there, facing, until, false);
		a.twin = b;
		b.twin = a;
		DOORS.add(a);
		DOORS.add(b);
		player.getCooldowns().addCooldown(stack, rest(distance));
		opened(level, here);
		opened(level, there);
		say(player, "opened");
		return InteractionResult.SUCCESS;
	}

	private static InteractionResult trap(ServerLevel level, ServerPlayer player, ItemStack stack) {
		LivingEntity target = lookedAt(level, player, TRAP_RANGE);
		if (target == null) {
			say(player, "no_target");
			return InteractionResult.FAIL;
		}
		if (!Mana.pay(player, TRAP_MANA, Mana.WILL)) {
			return InteractionResult.FAIL;
		}
		TRAPS.add(new Trap(level.dimension(), target.getUUID(), target.position(), level.getGameTime() + TRAP_DELAY));
		Fx.shape(level, 2, target.position().add(0.0, 0.05, 0.0), Vec3.ZERO, Math.max(1.0F, target.getBbWidth()), COLOR, TRAP_DELAY + 4);
		level.playSound(null, target.blockPosition(), SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.6F, 1.6F);
		player.getCooldowns().addCooldown(stack, TRAP_REST);
		return InteractionResult.SUCCESS;
	}

	private static InteractionResult mirror(ServerLevel level, ServerPlayer player, ItemStack stack) {
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		HitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(MIRROR_RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 there = hit.getType() == HitResult.Type.MISS ? eye.add(look.scale(MIRROR_RANGE)) : hit.getLocation().subtract(look.scale(1.0));
		if (!Mana.pay(player, MIRROR_MANA, Mana.WILL)) {
			return InteractionResult.FAIL;
		}
		long until = level.getGameTime() + DOOR_TICKS;
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		Door a = new Door(level.dimension(), eye.add(look.scale(DOOR_AHEAD)).subtract(0.0, 1.0, 0.0), facing, until, true);
		Door b = new Door(level.dimension(), there.subtract(0.0, 1.0, 0.0), facing.scale(-1.0), until, true);
		a.twin = b;
		DOORS.add(a);
		DOORS.add(b);
		opened(level, a.at);
		opened(level, b.at);
		player.getCooldowns().addCooldown(stack, MIRROR_REST);
		return InteractionResult.SUCCESS;
	}

	private static @Nullable LivingEntity lookedAt(ServerLevel level, ServerPlayer player, double range) {
		Vec3 eye = player.getEyePosition(), look = player.getLookAngle();
		LivingEntity best = null;
		double bestDot = 0.97;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range), e -> e != player && e.isAlive() && !e.isSpectator())) {
			Vec3 to = e.position().add(0.0, e.getBbHeight() * 0.5, 0.0).subtract(eye);
			double d = to.length();
			if (d > range || d < 1.0E-3) {
				continue;
			}
			double dot = to.scale(1.0 / d).dot(look);
			if (dot > bestDot && player.hasLineOfSight(e)) {
				bestDot = dot;
				best = e;
			}
		}
		return best;
	}

	/** Dry ground to stand on at {@code near}'s column (the chunk is loaded for it), or null (open water). */
	private static @Nullable BlockPos footing(ServerLevel level, BlockPos near) {
		level.getChunk(near.getX() >> 4, near.getZ() >> 4);
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, near);
		return level.getFluidState(top.below()).isEmpty() && level.getFluidState(top).isEmpty() ? top : null;
	}

	private static void opened(ServerLevel level, Vec3 at) {
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.5F, 1.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	// ---- the doors -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (DOORS.isEmpty() && TRAPS.isEmpty()) {
			return;
		}
		drop(server);
		for (Iterator<Door> it = DOORS.iterator(); it.hasNext(); ) {
			Door door = it.next();
			ServerLevel level = server.getLevel(door.world);
			if (level == null || level.getGameTime() >= door.until) {
				it.remove();
				continue;
			}
			if (!level.hasChunkAt(BlockPos.containing(door.at))) {
				continue;
			}
			long now = level.getGameTime();
			Vec3 centre = door.at.add(0.0, 1.0, 0.0);
			if (now % DRAW_EVERY == 0) {
				Fx.shape(level, 2, centre, door.facing, 1.1F, COLOR, DRAW_EVERY + 2);
				level.sendParticles(Fx.wisp(COLOR, 0.8F), centre.x, centre.y, centre.z, 4, 0.3, 0.6, 0.3, 0.01);
			}
			if (door.twin == null) {
				continue;
			}
			AABB box = new AABB(centre, centre).inflate(DOOR_REACH, 1.0, DOOR_REACH);
			if (door.mirror) {
				for (Projectile shot : level.getEntitiesOfClass(Projectile.class, box, p -> p.isAlive() && CROSSED.getOrDefault(p.getUUID(), 0L) <= now)) {
					turnBack(level, door.twin, shot, now);
				}
				continue;
			}
			for (Entity e : level.getEntitiesOfClass(Entity.class, box, e -> e.isAlive() && CROSSED.getOrDefault(e.getUUID(), 0L) <= now)) {
				cross(level, door, e, now);
			}
		}
		if (server.getTickCount() % 200 == 0) {
			long now = server.overworld().getGameTime();
			CROSSED.values().removeIf(t -> t < now);
		}
	}

	/** Who may go through: people on foot and the pets that follow them; never a rider, a mount, a cart, a boat, or anyone else's folk. */
	static boolean mayCross(Entity e) {
		if (e.isPassenger() || e.isVehicle()) {
			return false;
		}
		return e instanceof Player p && !p.isSpectator() || e instanceof OwnableEntity pet && pet.getOwnerReference() != null;
	}

	private static void cross(ServerLevel level, Door door, Entity e, long now) {
		if (!mayCross(e)) {
			if (e instanceof ServerPlayer rider && (rider.isPassenger() || rider.isVehicle())) {
				say(rider, "no_mounts");
				CROSSED.put(rider.getUUID(), now + CROSS_WAIT);
			}
			return;
		}
		Door to = door.twin;
		Vec3 out = to.at.add(to.facing.scale(1.2));
		ServerLevel there = level.getServer().getLevel(to.world);
		if (there == null) {
			return;
		}
		CROSSED.put(e.getUUID(), now + CROSS_WAIT);
		float yaw = (float)(Mth.atan2(-to.facing.x, to.facing.z) * Mth.RAD_TO_DEG);
		e.teleportTo(there, out.x, out.y, out.z, Set.<Relative>of(), yaw, e.getXRot(), true);
		if (e instanceof LivingEntity living) {
			living.addEffect(new MobEffectInstance(MobEffects.HUNGER, WAYWORN_HUNGER, 1));
			living.addEffect(new MobEffectInstance(MobEffects.NAUSEA, WAYWORN_REEL, 0));
		}
		Fx.burst(there, out.x, out.y + 1.0, out.z, COLOR, 1.0F, 16, 0.4, 0.6, 0.4);
		there.playSound(null, out.x, out.y, out.z, SoundEvents.PLAYER_TELEPORT, SoundSource.PLAYERS, 0.8F, 0.9F);
	}

	/** A shot gone into a mirror door comes out of its twin, flying back at whoever shot it (or straight out). */
	private static void turnBack(ServerLevel level, Door to, Projectile shot, long now) {
		double speed = Math.max(0.6, shot.getDeltaMovement().length());
		Vec3 out = to.at.add(0.0, 1.0, 0.0).add(to.facing.scale(0.8));
		Entity shooter = shot.getOwner();
		Vec3 way = shooter != null && shooter.isAlive() && shooter.level() == level
			? shooter.position().add(0.0, shooter.getBbHeight() * 0.6, 0.0).subtract(out).normalize() : to.facing;
		CROSSED.put(shot.getUUID(), now + CROSS_WAIT);
		shot.teleportTo(out.x, out.y, out.z);
		shot.setDeltaMovement(way.scale(speed));
		shot.needsSync = true;
		level.sendParticles(Fx.wisp(COLOR, 0.8F), out.x, out.y, out.z, 6, 0.2, 0.2, 0.2, 0.02);
	}

	/** Tears whose moment has come: what stood on them drops through and falls out of the sky some way off. */
	private static void drop(MinecraftServer server) {
		for (Iterator<Trap> it = TRAPS.iterator(); it.hasNext(); ) {
			Trap trap = it.next();
			ServerLevel level = server.getLevel(trap.world());
			if (level == null) {
				it.remove();
				continue;
			}
			if (level.getGameTime() < trap.drops()) {
				continue;
			}
			it.remove();
			Entity e = level.getEntity(trap.who());
			if (!(e instanceof LivingEntity target) || !target.isAlive() || target.distanceToSqr(trap.at()) > 2.5 * 2.5 || target.isPassenger()) {
				// it stepped off in time
				continue;
			}
			double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
			int x = Mth.floor(target.getX() + Math.cos(angle) * DROP_AWAY), z = Mth.floor(target.getZ() + Math.sin(angle) * DROP_AWAY);
			if (!level.hasChunkAt(new BlockPos(x, target.getBlockY(), z))) {
				continue;
			}
			int y = Math.min(level.getMaxY() - 2, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + DROP_HIGH);
			Fx.burst(level, target.getX(), target.getY() + 0.5, target.getZ(), COLOR, 1.0F, 20, 0.5, 0.3, 0.5);
			target.teleportTo(level, x + 0.5, y, z + 0.5, Set.<Relative>of(), target.getYRot(), target.getXRot(), true);
			Fx.shape(level, 2, new Vec3(x + 0.5, y + 1.0, z + 0.5), new Vec3(0.0, -1.0, 0.0), Math.max(1.0F, target.getBbWidth()), COLOR, 12);
			level.playSound(null, x + 0.5, y, z + 0.5, SoundEvents.PORTAL_TRAVEL, SoundSource.PLAYERS, 0.4F, 1.8F);
		}
	}
}
