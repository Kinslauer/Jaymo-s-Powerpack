package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.DeadBodies;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Graves;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The work stance (Andy, 2026-12-08, spirit-stands picks b2 "Work", w1-w3, a6 and r9). In {@link SpiritStance#WORK} the
 * spirit doesn't fight: a tap of the spirit key (the Reaper's key, from its Reach) is a job for it instead of a move.
 * <ul>
 * <li><b>Shared tools</b> (w1): holding a pickaxe, axe, shovel or shears, a tap has it dig the block you look at up to
 * {@link #REACH} blocks off with your tool (your tool's speed and wear, the drops as yours); shears at a sheep shear it. A
 * tap at an animal or villager lifts it gently and carries it at your side; the next tap sets it down where you look (or
 * beside you). It catches you when you fall {@link #CATCH_FALL} blocks or more, once in {@link #CATCH_REST} ticks. No
 * whole-tree felling: trees fall our own way.</li>
 * <li><b>No drain</b> (w2): out of a fight, being out in the work stance costs nothing; struck by anything, it drops what it
 * carries and goes to the command stance ({@link #struck}).</li>
 * <li><b>Each one's own chore</b> (w3), on a tap when no shared job fits: Grimsby cuts grass, leaves, vines and cobwebs in an
 * arc in front ({@link #ARC_REACH}); Varro breaks the block you look at with his fist and puts what it drops in your pack (the
 * heavy work: anything short of obsidian); Thessaly drops the stack in your hand into the chest you look at, or, holding an
 * ore (or what it gives), dowses for the nearest of that ore within {@link #DOWSE_REACH}; the Quiet One holds a light up
 * over you wherever you walk, all the time (no tap).</li>
 * <li><b>Ambrose</b> (a6): on his own, he harvests ripe crops near you and replants them, and lifts a hurt animal or villager
 * out of harm's way (a hostile near it) to your side, setting it down once the danger is gone.</li>
 * <li><b>The Reaper</b> (r9): a tap at a body up to {@link #BODY_REACH} blocks off and it carries it to you; the next tap lays
 * it where you look, and in a dug pit it lays it in and fills the grave over it ({@link Graves#layIn}).</li>
 * </ul>
 */
public final class SpiritWork {
	/** How far a tap reaches (blocks); the Reaper's reach for bodies. */
	static final double REACH = 8.0, BODY_REACH = 16.0;
	/** The least fall it catches (blocks), and the rest between catches (ticks). */
	static final double CATCH_FALL = 4.0;
	static final int CATCH_REST = 60;
	/** Ticks between two taps. */
	static final int TAP_REST = 8;
	/** Grimsby's arc: reach (blocks), half-width (degrees), the most it cuts at once. */
	static final double ARC_REACH = 4.0, ARC_HALF = 60.0;
	static final int ARC_MOST = 32;
	/** Varro: the hardest block he breaks, and ticks per point of hardness (about an iron pickaxe). */
	static final float VARRO_HARDEST = 50.0F, VARRO_TICKS_PER_HARDNESS = 4.0F;
	/** Thessaly's dowsing reach (blocks) and how long the thread shows (ticks). */
	static final int DOWSE_REACH = 16, DOWSE_SHOW = 60;
	/** The Quiet One's light: its level. */
	static final int LIGHT_LEVEL = 14;
	/** Ambrose: how far he looks for ripe crops and the hurt (blocks), how hurt is hurt, how near is danger, how often. */
	static final int CROP_REACH = 4, AMBROSE_EVERY = 10;
	static final double HURT_REACH = 10.0, DANGER = 6.0;
	static final float HURT_BELOW = 0.5F;
	/** How long Ambrose holds a rescued one at least (ticks). */
	static final int RESCUE_HOLD = 60;

	/** Something carried: what, since when, and whether Ambrose took it out of harm's way. */
	private record Carry(Entity what, long since, boolean rescue, boolean hadGravity) {
	}

	/** A dig under way: where, the tool or the fist, the ticks it takes, when it started. */
	private record Dig(BlockPos pos, boolean fist, int ticks, long start) {
	}

	/** A light held up: where. */
	private record Glow(ServerLevel level, BlockPos at) {
	}

	private static final Map<UUID, Carry> CARRIED = new HashMap<>();
	private static final Map<UUID, Dig> DIGS = new HashMap<>();
	private static final Map<UUID, Glow> GLOWS = new HashMap<>();
	private static final Map<UUID, Long> NEXT_TAP = new HashMap<>(), NEXT_CATCH = new HashMap<>();
	/** Every carried thing's id, so two keepers never hold one. */
	private static final Set<UUID> HELD = new HashSet<>();

	private SpiritWork() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SpiritWork::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && source.getEntity() instanceof LivingEntity by && by != player) {
				struck(player);
			}
		});
		// (what it carries is held gently: nothing hurts it on the way)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !HELD.contains(entity.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (UUID id : new ArrayList<>(GLOWS.keySet())) {
				dark(id);
			}
			for (Carry c : CARRIED.values()) {
				release(c);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CARRIED.clear();
			DIGS.clear();
			GLOWS.clear();
			NEXT_TAP.clear();
			NEXT_CATCH.clear();
			HELD.clear();
		});
	}

	/** {@code id} left: what it carried is set down where it is, its light goes out. */
	static void forget(UUID id) {
		Carry c = CARRIED.remove(id);
		if (c != null) {
			release(c);
		}
		dark(id);
		DIGS.remove(id);
		NEXT_TAP.remove(id);
		NEXT_CATCH.remove(id);
	}

	/** Whether {@code player}'s spirit (or Reaper) is out and working now. */
	static boolean working(ServerPlayer player) {
		return SpiritStance.effective(player) == SpiritStance.WORK;
	}

	/** w2: struck by something: it drops its work and goes to the command stance. */
	private static void struck(ServerPlayer player) {
		if (!working(player)) {
			return;
		}
		put(player, null);
		DIGS.remove(player.getUUID());
		SpiritStance.pick(player, SpiritStance.COMMAND);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spirit.work.to_command").withStyle(ChatFormatting.GRAY));
	}

	// ---- a tap --------------------------------------------------------------------------------------------------------

	/** The spirit key tapped in the work stance: a job. {@code state} is null for the Reaper. */
	static void tap(ServerPlayer player, @Nullable SpiritState state) {
		long now = player.level().getGameTime();
		if (now < NEXT_TAP.getOrDefault(player.getUUID(), 0L) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		NEXT_TAP.put(player.getUUID(), now + TAP_REST);
		int kind = state == null ? -1 : state.kind();
		if (CARRIED.containsKey(player.getUUID())) {
			put(player, aimedBlock(player, kind == -1 ? BODY_REACH : REACH));
			return;
		}
		ItemStack hand = player.getMainHandItem();
		Entity aimed = aimedEntity(player, kind == -1 ? BODY_REACH : REACH);
		if (aimed != null) {
			if (kind == -1 && DeadBodies.isBody(aimed)) {
				lift(player, aimed, false, now);
				return;
			}
			if (hand.is(Items.SHEARS) && aimed instanceof Shearable s && s.readyForShearing() && aimed.distanceTo(player) <= REACH) {
				s.shear(level, SoundSource.PLAYERS, hand);
				hand.hurtAndBreak(1, player, net.minecraft.world.entity.EquipmentSlot.MAINHAND);
				reach(player, aimed.position());
				return;
			}
			if (carriable(aimed) && aimed.distanceTo(player) <= REACH) {
				lift(player, aimed, false, now);
				return;
			}
		}
		if (kind == Spirits.THESSALY && dowse(level, player, hand)) {
			return;
		}
		BlockPos block = aimedBlock(player, REACH);
		if (block != null && kind == Spirits.THESSALY && !hand.isEmpty() && stow(level, player, block, hand)) {
			return;
		}
		if (block != null && tool(hand) && dig(level, player, block, false, now)) {
			return;
		}
		if (kind == Spirits.VARRO && block != null && dig(level, player, block, true, now)) {
			return;
		}
		if (kind == Spirits.GRIMSBY && cut(level, player)) {
			return;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.5F, 0.6F);
	}

	private static boolean tool(ItemStack hand) {
		return hand.is(ItemTags.PICKAXES) || hand.is(ItemTags.AXES) || hand.is(ItemTags.SHOVELS) || hand.is(Items.SHEARS);
	}

	/** Whether the spirits carry {@code e} as a living load (an animal or a villager). */
	private static boolean carriable(Entity e) {
		return (e instanceof Animal || e instanceof AbstractVillager) && e.isAlive() && !e.isPassenger() && !e.isVehicle() && !HELD.contains(e.getUUID());
	}

	/** The arm shows where it reaches. */
	private static void reach(ServerPlayer player, Vec3 at) {
		if (Spirits.state(player) != null) {
			Spirits.show(player, Poses.REACH, Math.min(SpiritState.MAX_REACH, player.position().distanceTo(at)));
		}
	}

	private static @Nullable Entity aimedEntity(ServerPlayer player, double reach) {
		Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(reach));
		HitResult wall = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		double most = wall.getType() == HitResult.Type.MISS ? reach : wall.getLocation().distanceTo(eye);
		Entity best = null;
		double bestD = most;
		for (Entity e : player.level().getEntities(player, new AABB(eye, end).inflate(1.0), e -> e.isAlive() && !e.isSpectator())) {
			java.util.Optional<Vec3> hit = e.getBoundingBox().inflate(0.3).clip(eye, end);
			if (hit.isPresent() && hit.get().distanceTo(eye) < bestD) {
				bestD = hit.get().distanceTo(eye);
				best = e;
			}
		}
		return best;
	}

	private static @Nullable BlockPos aimedBlock(ServerPlayer player, double reach) {
		Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(reach));
		BlockHitResult hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : null;
	}

	// ---- carrying (w1, a6, r9) ----------------------------------------------------------------------------------------

	private static void lift(ServerPlayer player, Entity what, boolean rescue, long now) {
		CARRIED.put(player.getUUID(), new Carry(what, now, rescue, !what.isNoGravity()));
		HELD.add(what.getUUID());
		what.setNoGravity(true);
		if (what instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setTarget(null);
		}
		reach(player, what.position());
		player.level().playSound(null, what.getX(), what.getY(), what.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.7F, 1.2F);
	}

	/** Sets down what {@code player}'s spirit carries: on {@code at} (a body in a pit is laid in it), or beside them. */
	private static void put(ServerPlayer player, @Nullable BlockPos at) {
		Carry c = CARRIED.remove(player.getUUID());
		if (c == null) {
			return;
		}
		Entity what = c.what();
		release(c);
		if (!what.isAlive() || !(what.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 to;
		if (at != null && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()) {
			to = Vec3.atBottomCenterOf(at.above());
		} else if (at != null && level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
			// (a block that isn't solid: the pit's floor beneath it)
			BlockPos floor = at;
			for (int i = 0; i < 4 && level.getBlockState(floor.below()).getCollisionShape(level, floor.below()).isEmpty(); i++) {
				floor = floor.below();
			}
			to = Vec3.atBottomCenterOf(floor);
		} else {
			to = holdAt(player).subtract(0.0, 1.0, 0.0);
		}
		what.teleportTo(to.x, to.y, to.z);
		what.fallDistance = 0.0;
		reach(player, to);
		if (DeadBodies.isBody(what) && Graves.layIn(level, what)) {
			// (r9) laid in, and the earth over it
			Fx.ring(level, to.add(0.0, 1.0, 0.0), 0.8F, com.jaymoskingdoms.night.undead.Reaper.RED);
			return;
		}
		level.playSound(null, to.x, to.y, to.z, SoundEvents.AMETHYST_BLOCK_STEP, SoundSource.PLAYERS, 0.7F, 1.0F);
	}

	private static void release(Carry c) {
		HELD.remove(c.what().getUUID());
		if (c.hadGravity()) {
			c.what().setNoGravity(false);
		}
		c.what().fallDistance = 0.0;
	}

	/** Where a carried thing is held: at the keeper's side, a little up, where the figure's hands are. */
	private static Vec3 holdAt(ServerPlayer player) {
		float yaw = player.yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD;
		double fx = -net.minecraft.util.Mth.sin(yaw), fz = net.minecraft.util.Mth.cos(yaw);
		double rx = -net.minecraft.util.Mth.cos(yaw), rz = -net.minecraft.util.Mth.sin(yaw);
		return player.position().add(fx * 0.6 + rx * 1.3, 1.2, fz * 0.6 + rz * 1.3);
	}

	// ---- digging (w1, Varro) -------------------------------------------------------------------------------------------

	/** Starts a dig at {@code pos}: with the tool in hand, or ({@code fist}) Varro's fist. False if it can't be dug. */
	private static boolean dig(ServerLevel level, ServerPlayer player, BlockPos pos, boolean fist, long now) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || !level.mayInteract(player, pos) || !player.mayBuild()) {
			return false;
		}
		int ticks;
		if (fist) {
			float hardness = state.getDestroySpeed(level, pos);
			if (hardness < 0.0F || hardness >= VARRO_HARDEST) {
				return false;
			}
			ticks = Math.max(1, Math.round(hardness * VARRO_TICKS_PER_HARDNESS));
		} else {
			float progress = state.getDestroyProgress(player, level, pos);
			if (progress <= 0.0F) {
				return false;
			}
			ticks = Math.max(1, (int)Math.ceil(1.0F / progress));
		}
		Dig old = DIGS.put(player.getUUID(), new Dig(pos.immutable(), fist, ticks, now));
		if (old != null) {
			level.destroyBlockProgress(digId(player), old.pos(), -1);
		}
		reach(player, Vec3.atCenterOf(pos));
		return true;
	}

	private static int digId(ServerPlayer player) {
		// (its own crack id, not the player's)
		return -1000 - player.getId();
	}

	private static void digTick(ServerLevel level, ServerPlayer player, Dig d, long now) {
		BlockState state = level.getBlockState(d.pos());
		if (state.isAir() || player.distanceToSqr(Vec3.atCenterOf(d.pos())) > (REACH + 2.0) * (REACH + 2.0)) {
			DIGS.remove(player.getUUID());
			level.destroyBlockProgress(digId(player), d.pos(), -1);
			return;
		}
		long t = now - d.start();
		if (t < d.ticks()) {
			level.destroyBlockProgress(digId(player), d.pos(), (int)(t * 10L / d.ticks()));
			if (t % 4L == 0L) {
				reach(player, Vec3.atCenterOf(d.pos()));
				level.playSound(null, d.pos(), state.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.5F, 0.8F);
			}
			return;
		}
		DIGS.remove(player.getUUID());
		level.destroyBlockProgress(digId(player), d.pos(), -1);
		if (!d.fist()) {
			// (with your tool: its wear, its drops, as if you'd dug it)
			player.gameMode.destroyBlock(d.pos());
			return;
		}
		// Varro's fist: the drops, as an iron pick would have them, straight into your pack
		List<ItemStack> drops = Block.getDrops(state, level, d.pos(), level.getBlockEntity(d.pos()), player, new ItemStack(Items.IRON_PICKAXE));
		level.levelEvent(2001, d.pos(), Block.getId(state));
		level.removeBlock(d.pos(), false);
		for (ItemStack drop : drops) {
			if (!player.getInventory().add(drop)) {
				Block.popResource(level, player.blockPosition(), drop);
			}
		}
		com.jaymoskingdoms.PowersCompat.shake(player, 0.15F);
	}

	// ---- Grimsby's arc ----------------------------------------------------------------------------------------------------

	private static boolean cuttable(BlockState s) {
		return s.is(BlockTags.LEAVES) || s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN)
			|| s.is(Blocks.DEAD_BUSH) || s.is(Blocks.VINE) || s.is(Blocks.COBWEB) || s.is(Blocks.CAVE_VINES) || s.is(Blocks.CAVE_VINES_PLANT)
			|| s.is(Blocks.WEEPING_VINES) || s.is(Blocks.WEEPING_VINES_PLANT) || s.is(Blocks.TWISTING_VINES) || s.is(Blocks.TWISTING_VINES_PLANT)
			|| s.is(Blocks.GLOW_LICHEN) || s.is(Blocks.SEAGRASS) || s.is(Blocks.TALL_SEAGRASS);
	}

	private static boolean cut(ServerLevel level, ServerPlayer player) {
		Vec3 look = new Vec3(player.getLookAngle().x, 0.0, player.getLookAngle().z);
		if (look.lengthSqr() < 1.0E-4) {
			return false;
		}
		look = look.normalize();
		double cos = Math.cos(Math.toRadians(ARC_HALF));
		int r = (int)Math.ceil(ARC_REACH), n = 0;
		BlockPos feet = player.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-r, -1, -r), feet.offset(r, 2, r))) {
			if (n >= ARC_MOST) {
				break;
			}
			Vec3 to = Vec3.atCenterOf(pos).subtract(player.position());
			Vec3 flat = new Vec3(to.x, 0.0, to.z);
			if (flat.length() > ARC_REACH || flat.lengthSqr() > 0.25 && flat.normalize().dot(look) < cos) {
				continue;
			}
			BlockState s = level.getBlockState(pos);
			if (cuttable(s) && level.mayInteract(player, pos)) {
				level.destroyBlock(pos, true, player);
				n++;
			}
		}
		if (n == 0) {
			return false;
		}
		Vec3 at = player.position().add(look.scale(2.0)).add(0.0, 1.0, 0.0);
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1.2F);
		Spirits.show(player, Poses.SWORD, 2.0);
		return true;
	}

	// ---- Thessaly's errands -----------------------------------------------------------------------------------------------

	/** Drops {@code hand} into the container at {@code pos}: whether anything went in. */
	private static boolean stow(ServerLevel level, ServerPlayer player, BlockPos pos, ItemStack hand) {
		Container box = HopperBlockEntity.getContainerAt(level, pos);
		if (box == null || !level.mayInteract(player, pos)) {
			return false;
		}
		int before = hand.getCount();
		ItemStack left = HopperBlockEntity.addItem(null, box, hand.copy(), null);
		if (left.getCount() >= before) {
			return false;
		}
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, left);
		box.setChanged();
		Vec3 c = Vec3.atCenterOf(pos);
		Fx.stroke(level, ThessalyStand.origin(player), c, 0.06F, Spirits.of(Spirits.THESSALY).color() & 0xFFFFFF);
		reach(player, c);
		level.playSound(null, pos, SoundEvents.BUNDLE_INSERT, SoundSource.PLAYERS, 0.8F, 1.0F);
		return true;
	}

	/** The ore kind {@code item} names ("iron" for iron ore, raw iron, an iron ingot or nugget), or null. */
	static @Nullable String oreKind(ItemStack item) {
		if (item.isEmpty()) {
			return null;
		}
		String p = BuiltInRegistries.ITEM.getKey(item.getItem()).getPath();
		if (p.equals("ancient_debris") || p.startsWith("netherite_")) {
			return "ancient_debris";
		}
		if (p.equals("lapis_lazuli")) {
			return "lapis";
		}
		if (p.equals("quartz")) {
			return "quartz";
		}
		String k = p.replace("raw_", "").replace("deepslate_", "").replace("nether_", "");
		for (String end : new String[] {"_ore", "_ingot", "_nugget"}) {
			if (k.endsWith(end)) {
				return k.substring(0, k.length() - end.length());
			}
		}
		// (a gem or dust that is its own ore's drop: diamond, emerald, coal, redstone)
		return switch (k) {
			case "diamond", "emerald", "coal", "redstone" -> k;
			default -> null;
		};
	}

	private static boolean isOre(BlockState s, String kind) {
		String p = BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
		return kind.equals("ancient_debris") ? p.equals("ancient_debris") : p.endsWith("_ore") && p.contains(kind);
	}

	/** Holding an ore (or what one gives), Thessaly dowses for the nearest of it. Whether she did. */
	private static boolean dowse(ServerLevel level, ServerPlayer player, ItemStack hand) {
		String kind = oreKind(hand);
		if (kind == null) {
			return false;
		}
		BlockPos feet = player.blockPosition(), best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-DOWSE_REACH, -DOWSE_REACH, -DOWSE_REACH), feet.offset(DOWSE_REACH, DOWSE_REACH, DOWSE_REACH))) {
			double d = pos.distSqr(feet);
			if (d < bestD && isOre(level.getBlockState(pos), kind)) {
				bestD = d;
				best = pos.immutable();
			}
		}
		int colour = Spirits.of(Spirits.THESSALY).color() & 0xFFFFFF;
		Vec3 from = ThessalyStand.origin(player);
		if (best == null) {
			// (nothing near: the thread hangs slack)
			Fx.ring(level, player.position().add(0.0, 0.1, 0.0), 1.0F, colour);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.6F, 0.5F);
			return true;
		}
		Fx.beam(level, from, Vec3.atCenterOf(best), 0.04F, colour, DOWSE_SHOW);
		Spirits.show(player, Poses.SENSE, Math.min(SpiritState.MAX_REACH, Math.sqrt(bestD)));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.4F);
		return true;
	}

	// ---- every tick -------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Carry>> it = CARRIED.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Carry> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Carry c = e.getValue();
			if (player == null || !c.what().isAlive() || c.what().level() != player.level() || !working(player)
				|| c.what().distanceTo(player) > BODY_REACH * 2.0) {
				it.remove();
				release(c);
				continue;
			}
			Vec3 at = holdAt(player);
			Vec3 now = c.what().position();
			// (it is brought in, not snapped: a body far off floats to you)
			Vec3 step = at.subtract(now);
			Vec3 to = step.length() > 0.8 ? now.add(step.normalize().scale(0.8)) : at;
			c.what().teleportTo(to.x, to.y, to.z);
			c.what().setDeltaMovement(Vec3.ZERO);
			c.what().fallDistance = 0.0;
			if (c.what() instanceof Mob mob) {
				mob.getNavigation().stop();
			}
			if (c.rescue() && player.level().getGameTime() - c.since() >= RESCUE_HOLD && !danger(player.level(), c.what())) {
				it.remove();
				release(c);
				Vec3 down = player.position().add(at.subtract(player.position()).multiply(1.0, 0.0, 1.0));
				c.what().teleportTo(down.x, player.getY(), down.z);
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (!working(player) || !player.isAlive()) {
				if (GLOWS.containsKey(id)) {
					dark(id);
				}
				Dig d = DIGS.remove(id);
				if (d != null) {
					player.level().destroyBlockProgress(digId(player), d.pos(), -1);
				}
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			Dig d = DIGS.get(id);
			if (d != null) {
				digTick(level, player, d, now);
			}
			catchFall(level, player, now);
			SpiritState state = Spirits.state(player);
			int kind = state == null ? -1 : state.kind();
			if (kind == Spirits.QUIET) {
				glow(level, player);
			} else if (GLOWS.containsKey(id)) {
				dark(id);
			}
			if (kind == Spirits.AMBROSE && (now + player.getId()) % AMBROSE_EVERY == 0L) {
				harvest(level, player);
				rescue(level, player, now);
			}
		}
	}

	/** w1: a fall of {@link #CATCH_FALL} or more is caught, once in {@link #CATCH_REST}. */
	private static void catchFall(ServerLevel level, ServerPlayer player, long now) {
		if (player.fallDistance < CATCH_FALL || player.getDeltaMovement().y > -0.5 || player.isFallFlying() || player.onGround()
			|| now < NEXT_CATCH.getOrDefault(player.getUUID(), 0L)) {
			return;
		}
		NEXT_CATCH.put(player.getUUID(), now + CATCH_REST);
		Vec3 v = player.getDeltaMovement();
		player.setDeltaMovement(v.x * 0.3, -0.05, v.z * 0.3);
		player.fallDistance = 0.0;
		player.syncVelocity = true;
		if (Spirits.state(player) != null) {
			Spirits.show(player, Poses.CATCH);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.5F, 1.6F);
	}

	/** The Quiet One holds a light up over its keeper. */
	private static void glow(ServerLevel level, ServerPlayer player) {
		UUID id = player.getUUID();
		BlockPos want = BlockPos.containing(player.getX(), player.getEyeY() + 0.8, player.getZ());
		Glow g = GLOWS.get(id);
		if (g != null && g.level() == level && g.at().equals(want)) {
			if (level.getGameTime() % 10L == 0L) {
				level.sendParticles(ParticleTypes.SMALL_FLAME, want.getX() + 0.5, want.getY() + 0.3, want.getZ() + 0.5, 1, 0.02, 0.02, 0.02, 0.0);
			}
			return;
		}
		if (!level.getBlockState(want).isAir()) {
			return;
		}
		dark(id);
		level.setBlock(want, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, LIGHT_LEVEL), 3);
		GLOWS.put(id, new Glow(level, want));
	}

	private static void dark(UUID id) {
		Glow g = GLOWS.remove(id);
		if (g != null && g.level().getBlockState(g.at()).is(Blocks.LIGHT)) {
			g.level().setBlock(g.at(), Blocks.AIR.defaultBlockState(), 3);
		}
	}

	/** a6: one ripe crop near is harvested and replanted. */
	private static void harvest(ServerLevel level, ServerPlayer player) {
		BlockPos feet = player.blockPosition();
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-CROP_REACH, -1, -CROP_REACH), feet.offset(CROP_REACH, 1, CROP_REACH))) {
			BlockState s = level.getBlockState(pos);
			if (!(s.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(s) || !level.mayInteract(player, pos)) {
				continue;
			}
			List<ItemStack> drops = Block.getDrops(s, level, pos, null, player, ItemStack.EMPTY);
			net.minecraft.world.item.Item seed = s.getBlock().asItem();
			boolean replant = false;
			for (ItemStack drop : drops) {
				if (!replant && drop.is(seed)) {
					drop.shrink(1);
					replant = true;
				}
				if (!drop.isEmpty()) {
					Block.popResource(level, pos, drop);
				}
			}
			level.levelEvent(2001, pos, Block.getId(s));
			level.setBlock(pos, replant ? crop.getStateForAge(0) : Blocks.AIR.defaultBlockState(), 3);
			Spirits.show(player, Poses.REACH, Math.min(SpiritState.MAX_REACH, player.position().distanceTo(Vec3.atCenterOf(pos))));
			return;
		}
	}

	/** Whether anything hostile is near {@code e} (within {@link #DANGER}). */
	private static boolean danger(ServerLevel level, Entity e) {
		return !level.getEntitiesOfClass(Mob.class, e.getBoundingBox().inflate(DANGER),
			m -> m.isAlive() && (m instanceof Enemy || m.getTarget() == e)).isEmpty() || e.isOnFire();
	}

	/** a6: a hurt animal or villager in harm's way is lifted to your side. */
	private static void rescue(ServerLevel level, ServerPlayer player, long now) {
		if (CARRIED.containsKey(player.getUUID())) {
			return;
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(HURT_REACH),
			e -> carriable(e) && e.getHealth() < e.getMaxHealth() * HURT_BELOW)) {
			if (danger(level, e)) {
				lift(player, e, true, now);
				Fx.ring(level, e.position().add(0.0, 0.1, 0.0), 0.8F, Spirits.of(Spirits.AMBROSE).color() & 0xFFFFFF);
				return;
			}
		}
	}
}
