package com.jaymospowers.power.gravity;

import com.jaymospowers.combat.Stagger;
import com.jaymospowers.core.fx.EarthFx;
import com.jaymospowers.core.fx.MagicFx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The earth orders on the rocks' wheel (after the Avatar Addon's earth moves, GlitchyTurtle, GPL-3.0: the ideas only; Andy's
 * pick, 2026-12-09: "All three on the rock wheel", and the scrap-metal cable for Gravity users). Each spends what the holder
 * carries:
 * <ul>
 * <li><b>Pebble barrage</b> ({@link #BARRAGE}): rocks from the pack are fired one after another at what the holder aims at,
 * {@link #BARRAGE_SHOTS} at most, one every {@link #BARRAGE_GAP} ticks. Each spends a rock.</li>
 * <li><b>Spike line</b> ({@link #SPIKE_LINE}): stone spikes break out of the ground one after another along the aim, each
 * hurting and throwing up what stands on it. {@link #LINE_COST} rocks.</li>
 * <li><b>Big spike</b> ({@link #BIG_SPIKE}): one great spike under the foe looked at, thrown high; with no foe in sight, under
 * the holder, who rides it up. {@link #BIG_COST} rocks.</li>
 * <li><b>Scrap cable</b> ({@link #CABLE}): a cable of the scrap metal carried (nuggets, netherite scrap), {@link #CABLE_COST}
 * a throw. At a foe it yanks it in (one in heavy armour loses its balance); at a block it hauls the holder there; in the air,
 * looking down at nothing near, it hooks the ground and drags them down into a slam.</li>
 * </ul>
 */
public final class GravityEarthOrders {
	public static final int BARRAGE = 4, SPIKE_LINE = 5, BIG_SPIKE = 6, CABLE = 7;

	// tuning
	static final int BARRAGE_SHOTS = 20, BARRAGE_GAP = 2, BARRAGE_COOLDOWN = 160;
	static final double BARRAGE_RANGE = 24.0;
	static final float BARRAGE_DAMAGE = 1.5F;
	static final int LINE_SPIKES = 10, LINE_GAP = 2, LINE_COST = 6, LINE_COOLDOWN = 200;
	static final float LINE_DAMAGE = 5.0F;
	static final double LINE_LIFT = 0.55;
	static final int BIG_COST = 8, BIG_COOLDOWN = 240;
	static final double BIG_RANGE = 20.0, BIG_LIFT = 1.25, BIG_SELF_LIFT = 1.35;
	static final float BIG_DAMAGE = 9.0F;
	static final int CABLE_COST = 2, CABLE_COOLDOWN = 60;
	static final double CABLE_RANGE = 24.0, CABLE_PULL = 2.0, CABLE_YANK = 1.8;
	/** The total armour from which a yanked foe loses its balance. */
	static final double CABLE_HEAVY_ARMOUR = 8.0;
	/** The cable slam: how steeply down counts, how fast it drags, its reach and harm where it lands. */
	static final float SLAM_PITCH = 55.0F;
	static final double SLAM_SPEED = 2.2, SLAM_RADIUS = 4.0;
	static final float SLAM_DAMAGE = 6.0F;
	static final int SLAM_TICKS = 60;

	private record Barrage(UUID owner, long until, int left) {
	}

	private record Line(UUID owner, ServerLevel level, Vec3 from, Vec3 step, long start, int done) {
	}

	private static final Map<UUID, Barrage> BARRAGES = new HashMap<>();
	private static final List<Line> LINES = new ArrayList<>();
	/** Holders the cable is dragging down into a slam, until when. */
	private static final Map<UUID, Long> SLAMS = new HashMap<>();
	/** Holders the cable hauled: their fall is forgiven until they land (or this tick passes). */
	private static final Map<UUID, Long> HAULED = new HashMap<>();
	private static final Map<UUID, Long> BARRAGE_READY = new HashMap<>(), LINE_READY = new HashMap<>(), BIG_READY = new HashMap<>(),
		CABLE_READY = new HashMap<>();

	private GravityEarthOrders() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(GravityEarthOrders::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BARRAGES.clear();
			LINES.clear();
			SLAMS.clear();
			HAULED.clear();
		});
	}

	/** A pick on the wheel past the four rock orders: true if it was one of these. */
	static boolean pick(ServerPlayer player, int choice, GravityRocks.Rocks rocks) {
		long now = player.level().getGameTime();
		switch (choice) {
			case BARRAGE -> {
				if (!GravityRockOrders.waiting(player, BARRAGE_READY, now)) {
					BARRAGE_READY.put(player.getUUID(), now + BARRAGE_SHOTS * BARRAGE_GAP + BARRAGE_COOLDOWN);
					BARRAGES.put(player.getUUID(), new Barrage(player.getUUID(), now + BARRAGE_SHOTS * BARRAGE_GAP, Math.min(BARRAGE_SHOTS, rocks.count())));
				}
			}
			case SPIKE_LINE -> {
				if (!GravityRockOrders.waiting(player, LINE_READY, now) && spend(player, rocks, LINE_COST)) {
					LINE_READY.put(player.getUUID(), now + LINE_COOLDOWN);
					Vec3 flat = new Vec3(player.getLookAngle().x, 0.0, player.getLookAngle().z);
					Vec3 step = flat.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize().scale(1.2);
					LINES.add(new Line(player.getUUID(), player.level(), player.position().add(step.scale(1.5)), step, now, 0));
					player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DRIPSTONE_BLOCK_BREAK, SoundSource.PLAYERS, 1.0F, 0.6F);
				}
			}
			case BIG_SPIKE -> {
				if (!GravityRockOrders.waiting(player, BIG_READY, now) && spend(player, rocks, BIG_COST)) {
					BIG_READY.put(player.getUUID(), now + BIG_COOLDOWN);
					bigSpike(player, GravityRockOrders.looked(player, BIG_RANGE));
				}
			}
			case CABLE -> {
				if (!GravityRockOrders.waiting(player, CABLE_READY, now) && cable(player)) {
					CABLE_READY.put(player.getUUID(), now + CABLE_COOLDOWN);
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/** Takes {@code n} rocks from the pack (and the held count): false, and nothing taken, if there aren't that many. */
	private static boolean spend(ServerPlayer player, GravityRocks.Rocks rocks, int n) {
		if (rocks.count() < n && !player.getAbilities().instabuild) {
			GravityRockOrders.say(player, "too_few", ChatFormatting.GRAY);
			return false;
		}
		GravityRocks.take(player, n);
		int left = player.getAbilities().instabuild ? rocks.count() : rocks.count() - n;
		if (left <= 0) {
			GravityRockOrders.end(player);
			player.removeAttached(GravityRocks.ROCKS);
		} else {
			player.setAttached(GravityRocks.ROCKS, new GravityRocks.Rocks(rocks.form(), left, rocks.item(), rocks.target(), rocks.from(), rocks.shots()));
		}
		return true;
	}

	// ---- the barrage --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!BARRAGES.isEmpty()) {
			// A copy: a rock that downs another Gravity holder runs forget(), which drops their barrage mid-walk.
			for (Map.Entry<UUID, Barrage> e : new ArrayList<>(BARRAGES.entrySet())) {
				UUID id = e.getKey();
				Barrage b = e.getValue();
				if (BARRAGES.get(id) != b) {
					continue;
				}
				ServerPlayer player = server.getPlayerList().getPlayer(b.owner());
				GravityRocks.Rocks rocks = player == null ? null : player.getAttached(GravityRocks.ROCKS);
				if (player == null || rocks == null || !player.isAlive() || b.left() <= 0 || player.level().getGameTime() > b.until()) {
					BARRAGES.remove(id, b);
					continue;
				}
				if ((player.level().getGameTime() - b.until()) % BARRAGE_GAP == 0) {
					if (shoot(player, rocks)) {
						// Only if the shot didn't forget this barrage, so it doesn't come back.
						BARRAGES.replace(b.owner(), b, new Barrage(b.owner(), b.until(), b.left() - 1));
					} else {
						BARRAGES.remove(id, b);
					}
				}
			}
		}
		List<Line> next = new ArrayList<>();
		for (Iterator<Line> it = LINES.iterator(); it.hasNext(); ) {
			Line line = it.next();
			long now = line.level().getGameTime();
			if (line.done() >= LINE_SPIKES) {
				it.remove();
				continue;
			}
			if ((now - line.start()) % LINE_GAP != 0) {
				continue;
			}
			it.remove();
			ServerPlayer player = server.getPlayerList().getPlayer(line.owner());
			Vec3 base = player == null ? null : ground(line.level(), line.from().add(line.step().scale(line.done())));
			if (base == null) {
				continue;
			}
			spike(player, line.level(), base, 1.8, 0.8F, LINE_DAMAGE, LINE_LIFT);
			next.add(new Line(line.owner(), line.level(), line.from(), line.step(), line.start(), line.done() + 1));
		}
		LINES.addAll(next);
		if (!SLAMS.isEmpty()) {
			// A copy: a slam that downs another Gravity holder runs forget(), which drops their slam mid-walk.
			for (Map.Entry<UUID, Long> e : new ArrayList<>(SLAMS.entrySet())) {
				if (SLAMS.get(e.getKey()) != e.getValue()) {
					continue;
				}
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (player == null || !player.isAlive() || player.level().getGameTime() > e.getValue()) {
					SLAMS.remove(e.getKey(), e.getValue());
				} else if (player.onGround() || player.isInWater()) {
					SLAMS.remove(e.getKey(), e.getValue());
					slam(player);
				} else {
					player.setDeltaMovement(player.getDeltaMovement().multiply(0.6, 1.0, 0.6).add(0.0, -0.4, 0.0));
					player.syncVelocity = true;
					player.resetFallDistance();
				}
			}
		}
		if (!HAULED.isEmpty()) {
			HAULED.entrySet().removeIf(e -> {
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (player == null || player.level().getGameTime() > e.getValue()) {
					return true;
				}
				player.resetFallDistance();
				return player.onGround() && player.level().getGameTime() > e.getValue() - SLAM_TICKS + 5;
			});
		}
	}

	/** One rock of the barrage, from the pack to the first thing along the aim. */
	private static boolean shoot(ServerPlayer player, GravityRocks.Rocks rocks) {
		ServerLevel level = player.level();
		List<ItemStack> taken = GravityRocks.take(player, 1);
		if (taken.isEmpty() && !player.getAbilities().instabuild) {
			return false;
		}
		boolean metal = !taken.isEmpty() && GravityMetal.scrap(taken.get(0));
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Vec3 spread = look.add((level.getRandom().nextDouble() - 0.5) * 0.06, (level.getRandom().nextDouble() - 0.5) * 0.06,
			(level.getRandom().nextDouble() - 0.5) * 0.06).normalize();
		Vec3 end = eye.add(spread.scale(BARRAGE_RANGE));
		BlockHitResult block = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		LivingEntity hit = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(eye, end).inflate(1.0), e -> GravityRockOrders.fair(player, e))) {
			var clip = e.getBoundingBox().inflate(0.3).clip(eye, end);
			if (clip.isPresent() && eye.distanceToSqr(clip.get()) < best) {
				best = eye.distanceToSqr(clip.get());
				hit = e;
			}
		}
		Vec3 from = eye.add(look.scale(0.8)).add(0.0, -0.3, 0.0);
		Vec3 to = hit != null ? eye.add(spread.scale(Math.sqrt(best))) : end;
		MagicFx.shard(level, from, to, metal ? 0.6F : 0.75F, metal ? EarthFx.METAL : EarthFx.STONE, Math.max(2, (int) Math.round(from.distanceTo(to) / 3.0)));
		if (hit != null) {
			GravityRocks.hit(player, level, hit, BARRAGE_DAMAGE * (metal ? GravityMetal.heft(net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(taken.get(0).getItem())) : 1.0F), false);
			level.playSound(null, to.x, to.y, to.z, SoundEvents.STONE_HIT, SoundSource.PLAYERS, 0.7F, 1.1F + level.getRandom().nextFloat() * 0.3F);
		}
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.5F, 0.5F);
		if (!taken.isEmpty() && !player.getAbilities().instabuild) {
			int left = rocks.count() - 1;
			if (left <= 0) {
				GravityRockOrders.end(player);
				player.removeAttached(GravityRocks.ROCKS);
			} else {
				player.setAttached(GravityRocks.ROCKS, new GravityRocks.Rocks(rocks.form(), left, rocks.item(), rocks.target(), rocks.from(), rocks.shots()));
			}
		}
		return true;
	}

	// ---- the spikes ---------------------------------------------------------------------------------------------------------

	/** A spike breaks out of the ground at {@code base}: harm and a throw upward for what stands on it. */
	private static void spike(ServerPlayer player, ServerLevel level, Vec3 base, double height, float scale, float damage, double lift) {
		EarthFx.spike(level, base, height, scale);
		level.playSound(null, base.x, base.y, base.z, SoundEvents.POINTED_DRIPSTONE_LAND, SoundSource.PLAYERS, 1.0F, 0.6F + level.getRandom().nextFloat() * 0.2F);
		double r = 0.9 * scale + 0.3;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(base, base).inflate(r, height, r), e -> GravityRockOrders.fair(player, e))) {
			GravityRocks.hit(player, level, e, damage, true);
			e.setDeltaMovement(e.getDeltaMovement().x * 0.3, lift, e.getDeltaMovement().z * 0.3);
			e.syncVelocity = true;
		}
	}

	private static void bigSpike(ServerPlayer player, @Nullable LivingEntity target) {
		ServerLevel level = player.level();
		Vec3 base = ground(level, target != null ? target.position() : player.position());
		if (base == null) {
			GravityRockOrders.say(player, "no_ground", ChatFormatting.GRAY);
			return;
		}
		if (target == null) {
			// none in sight: the spike is under the holder, who rides it up
			EarthFx.spike(level, base, 3.5, 1.6F);
			player.setDeltaMovement(player.getDeltaMovement().x, BIG_SELF_LIFT, player.getDeltaMovement().z);
			player.syncVelocity = true;
			HAULED.put(player.getUUID(), level.getGameTime() + SLAM_TICKS * 2L);
		} else {
			spike(player, level, base, 3.5, 1.6F, BIG_DAMAGE, BIG_LIFT);
		}
		EarthFx.quake(level, base, 2.5F);
		level.playSound(null, base.x, base.y, base.z, SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	/** The top of the ground at or a little under {@code at} (the spike's foot), or null with none near. */
	static @Nullable Vec3 ground(ServerLevel level, Vec3 at) {
		BlockPos start = BlockPos.containing(at.x, at.y + 1.0, at.z);
		for (int dy = 0; dy <= 5; dy++) {
			BlockPos pos = start.below(dy);
			BlockState below = level.getBlockState(pos.below());
			if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && below.isFaceSturdy(level, pos.below(), Direction.UP)) {
				return new Vec3(at.x, pos.getY(), at.z);
			}
		}
		return null;
	}

	// ---- the cable ----------------------------------------------------------------------------------------------------------

	/** Scrap metal carried (nuggets, netherite scrap). */
	private static int scrap(ServerPlayer player) {
		int n = 0;
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize(); i++) {
			if (GravityMetal.scrap(inventory.getItem(i))) {
				n += inventory.getItem(i).getCount();
			}
		}
		return n;
	}

	private static void spendScrap(ServerPlayer player, int count) {
		if (player.getAbilities().instabuild) {
			return;
		}
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.getContainerSize() && count > 0; i++) {
			ItemStack stack = inventory.getItem(i);
			if (GravityMetal.scrap(stack)) {
				int n = Math.min(count, stack.getCount());
				stack.shrink(n);
				count -= n;
			}
		}
	}

	private static boolean cable(ServerPlayer player) {
		if (scrap(player) < CABLE_COST && !player.getAbilities().instabuild) {
			GravityRockOrders.say(player, "no_scrap", ChatFormatting.GRAY);
			return false;
		}
		ServerLevel level = player.level();
		Vec3 hand = player.getEyePosition().add(0.0, -0.35, 0.0);
		LivingEntity foe = GravityRockOrders.looked(player, CABLE_RANGE);
		if (foe != null) {
			Vec3 to = player.position().subtract(foe.position());
			foe.setDeltaMovement(to.normalize().scale(Math.min(CABLE_YANK, to.length() * 0.2)).add(0.0, 0.3, 0.0));
			foe.syncVelocity = true;
			if (foe.getAttributeValue(Attributes.ARMOR) >= CABLE_HEAVY_ARMOUR) {
				// heavy armour: the yank takes it off its feet
				Stagger.stagger(level, foe, player, player.position(), 1.0F, 0);
			}
			EarthFx.cable(level, hand, foe.getBoundingBox().getCenter(), 6);
			EarthFx.metalBlast(level, foe.getBoundingBox().getCenter(), 0.6F);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.7F);
			spendScrap(player, CABLE_COST);
			return true;
		}
		Vec3 eye = player.getEyePosition();
		BlockHitResult block = level.clip(new ClipContext(eye, eye.add(player.getLookAngle().scale(CABLE_RANGE)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		boolean down = !player.onGround() && player.getXRot() >= SLAM_PITCH;
		if (down && (block.getType() == HitResult.Type.MISS || block.getLocation().distanceTo(eye) > 3.0)) {
			// in the air, looking down: hooked to the ground below and dragged down into a slam
			Vec3 below = block.getType() == HitResult.Type.MISS ? eye.add(0.0, -CABLE_RANGE, 0.0) : block.getLocation();
			EarthFx.cable(level, hand, below, 8);
			player.setDeltaMovement(player.getDeltaMovement().multiply(0.4, 0.0, 0.4).add(0.0, -SLAM_SPEED, 0.0));
			player.syncVelocity = true;
			SLAMS.put(player.getUUID(), level.getGameTime() + SLAM_TICKS);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 0.5F);
			spendScrap(player, CABLE_COST);
			return true;
		}
		if (block.getType() == HitResult.Type.MISS) {
			GravityRockOrders.say(player, "no_target", ChatFormatting.GRAY);
			return false;
		}
		Vec3 to = block.getLocation().subtract(eye);
		player.setDeltaMovement(to.normalize().scale(Math.min(CABLE_PULL, to.length() * 0.22)).add(0.0, 0.35, 0.0));
		player.syncVelocity = true;
		HAULED.put(player.getUUID(), level.getGameTime() + SLAM_TICKS * 2L);
		EarthFx.cable(level, hand, block.getLocation(), 8);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.0F, 1.0F);
		spendScrap(player, CABLE_COST);
		return true;
	}

	/** The cable slam lands: a shockwave that hurts and throws back what is near. */
	private static void slam(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 at = player.position();
		EarthFx.quake(level, at, (float) SLAM_RADIUS);
		EarthFx.metalBlast(level, at.add(0.0, 0.3, 0.0), 1.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.0F, 0.8F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SLAM_RADIUS, 1.5, SLAM_RADIUS),
			e -> GravityRockOrders.fair(player, e) && e.distanceToSqr(player) <= SLAM_RADIUS * SLAM_RADIUS)) {
			GravityRocks.hit(player, level, e, SLAM_DAMAGE, false);
			Vec3 away = e.position().subtract(at);
			Vec3 flat = new Vec3(away.x, 0.0, away.z);
			Vec3 push = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(0.8);
			e.setDeltaMovement(e.getDeltaMovement().add(push.x, 0.35, push.z));
			e.syncVelocity = true;
		}
		player.resetFallDistance();
	}

	static void forget(ServerPlayer player) {
		UUID id = player.getUUID();
		BARRAGES.remove(id);
		SLAMS.remove(id);
		HAULED.remove(id);
	}
}
