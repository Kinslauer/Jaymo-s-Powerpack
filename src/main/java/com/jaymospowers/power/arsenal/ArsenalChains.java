package com.jaymospowers.power.arsenal;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * <b>Rift Chains</b>, the Arsenal's B (uncorrupted; the Void Arsenal's B is the Sword of Damocles):
 * <ul>
 * <li><b>Hold B</b> ({@link #HOLD_TICKS}): three small rifts tear open around the creature you're aiming at and chains
 * shoot out of them and hold it where it stands, in the air if that's where it was ({@link #HOLD} ticks,
 * {@link #HOLD_PLAYER} for a player).</li>
 * <li><b>Tap B</b>: while a target is bound, the chains drag it through the air to your feet (Sneak + tap reels you
 * to it instead). With nothing bound, a rift opens at the block you aim at and a chain pulls you straight there.</li>
 * </ul>
 *
 * <p>The bind ({@link #CHAINED}, on the bound creature) and the location anchor ({@link #ANCHOR}, on the player) are
 * synced to everyone; every client draws the rifts and chains from them ({@code ArsenalChainsRenderer}).
 */
public final class ArsenalChains {
	// tuning (ticks, blocks)
	public static final int COOLDOWN = 400;
	public static final int PULL_COOLDOWN = 160;
	public static final int HOLD_TICKS = 8;
	static final double RANGE = 24.0;
	/** How long the chains hold a creature, and a player (shorter: they have to be able to fight back). */
	static final int HOLD = 80;
	static final int HOLD_PLAYER = 40;
	/** The rifts open this far out from the creature's middle, and the chains take this long to reach it. */
	public static final double RIFT_DISTANCE = 2.4;
	public static final int SHOOT = 4;
	/** The yank: blocks per tick, the longest it pulls, and how close in front of you it stops. */
	static final double YANK_SPEED = 1.4;
	static final int YANK_MAX = 20;
	static final double YANK_STOP = 2.0;
	/** The reel / location pull: blocks per tick, the longest it pulls, how far short it stops, and how long the quick blow waits after. */
	static final double REEL_SPEED = 1.3;
	static final int REEL_MAX = 30;
	static final double REEL_STOP = 1.4;
	static final int REEL_BLOW_TICKS = 20;
	/** Held players are let back to where they were bound when they drift further than this. */
	static final double PLAYER_SLACK = 0.4;
	/** Dark road, Rift Maw: how fast the held are dragged toward the rift's edge (blocks per tick), and how far short of the rift they stop. */
	static final double MAW_DRAG = 0.07;
	static final double MAW_STOP = 0.7;
	/** Dark road: the harm the maw does every second, and how far from the held it reaches for bystanders, and how hard it pulls them (blocks per tick). */
	static final float MAW_DAMAGE = 2.0F;
	static final int MAW_EVERY = 20;
	static final double MAW_REACH = 6.0;
	static final double MAW_PULL = 0.3;

	/**
	 * A bind: who cast it (entity id, for drawing the yank), when it started, where it holds (x, y, z: the creature's
	 * feet), which way the rifts are turned (radians), and when the yank started (0 if it hasn't).
	 */
	public record Chained(int owner, long start, double x, double y, double z, float angle, long yank) {
		public static final StreamCodec<ByteBuf, Chained> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Chained::owner,
			ByteBufCodecs.VAR_LONG, Chained::start,
			ByteBufCodecs.DOUBLE, Chained::x,
			ByteBufCodecs.DOUBLE, Chained::y,
			ByteBufCodecs.DOUBLE, Chained::z,
			ByteBufCodecs.FLOAT, Chained::angle,
			ByteBufCodecs.VAR_LONG, Chained::yank,
			Chained::new);

		public Vec3 anchor() {
			return new Vec3(x, y, z);
		}

		Chained yanked(long now) {
			return new Chained(owner, start, x, y, z, angle, now);
		}

		/**
		 * Rift {@code i} of 3, around a creature this tall: two up and to either side, one low behind, all a little above
		 * the middle so the chains come down onto it.
		 */
		public Vec3 rift(int i, double height) {
			double a = angle + i * Mth.TWO_PI / 3.0;
			double up = i == 0 ? -0.2 : 0.9;
			return new Vec3(x + Math.cos(a) * RIFT_DISTANCE, y + height * 0.5 + up + height * 0.25, z + Math.sin(a) * RIFT_DISTANCE);
		}
	}

	public static final AttachmentType<Chained> CHAINED = AttachmentRegistry.create(JaymosPowers.id("arsenal_chained"),
		builder -> builder.syncWith(Chained.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** A chain anchored to a block location, pulling its caster there (synced to everyone for drawing). */
	public record Anchor(long start, double x, double y, double z) {
		public static final StreamCodec<ByteBuf, Anchor> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Anchor::start,
			ByteBufCodecs.DOUBLE, Anchor::x,
			ByteBufCodecs.DOUBLE, Anchor::y,
			ByteBufCodecs.DOUBLE, Anchor::z,
			Anchor::new);

		public Vec3 pos() {
			return new Vec3(x, y, z);
		}
	}

	public static final AttachmentType<Anchor> ANCHOR = AttachmentRegistry.create(JaymosPowers.id("arsenal_chain_anchor"),
		builder -> builder.syncWith(Anchor.STREAM_CODEC, AttachmentSyncPredicate.all()));

	private static final Identifier SPEED_ID = JaymosPowers.id("arsenal_chains_speed");
	private static final Identifier JUMP_ID = JaymosPowers.id("arsenal_chains_jump");
	private static final Identifier FLY_ID = JaymosPowers.id("arsenal_chains_fly");

	/** The server's side of a bind: the caster → what they hold and until when. */
	private static final class Bind {
		final ServerLevel level;
		final Entity target;
		final long until;
		/** The road it was cast on: dark, Rift Maw; light, Binding Chains. */
		final boolean dark;
		/** Light road: the held was downed in the chains and has been bound. */
		boolean tied;

		Bind(ServerLevel level, Entity target, long until, boolean dark) {
			this.level = level;
			this.target = target;
			this.until = until;
			this.dark = dark;
		}

		/** The same bind, running until {@code until}. */
		Bind until(long until) {
			Bind next = new Bind(level, target, until, dark);
			next.tied = tied;
			return next;
		}
	}

	/** A player pulling themselves to a targeted block location. */
	private record Pull(ServerLevel level, Vec3 dest, long until) {
	}

	private static final Map<UUID, Bind> BINDS = new HashMap<>();
	/** Who is reeling themselves in to what they hold, and till when. */
	private static final Map<UUID, Long> REELS = new HashMap<>();
	/** When B went down (-1: the hold already fired chains). */
	private static final Map<UUID, Long> PRESSED = new HashMap<>();
	/** Who is pulling themselves to a targeted location. */
	private static final Map<UUID, Pull> PULLS = new HashMap<>();

	private ArsenalChains() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ArsenalChains::serverTick);
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> onLost(handler.player));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BINDS.clear();
			REELS.clear();
			PRESSED.clear();
			PULLS.clear();
		});
	}

	/** B down or up: hold generates chains on the aimed foe; tap pulls a bound foe to you, or pulls you to a targeted location. */
	static void key(ServerPlayer player, boolean down) {
		UUID id = player.getUUID();
		if (down) {
			PRESSED.put(id, player.level().getGameTime());
			return;
		}
		Long pressed = PRESSED.remove(id);
		if (pressed == null || pressed < 0L) {
			return;
		}
		// tap: pull bound target to you (or reel to it on sneak), else pull yourself to a targeted location
		Bind bind = BINDS.get(id);
		if (bind != null) {
			if (player.isShiftKeyDown()) {
				reel(player, bind);
			} else {
				yank(player, bind);
			}
			return;
		}
		pullToLocation(player);
	}

	/** Hold B: generate chains around the aimed creature. */
	private static void bind(ServerPlayer player) {
		if (BINDS.containsKey(player.getUUID())) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		ArsenalPower.Cooldowns cd = ArsenalPower.cooldowns(player);
		if (now < cd.chains()) {
			denied(player, Component.translatable("message.jaymospowers.arsenal.chains_recharging", String.format("%.1f", (cd.chains() - now) / 20.0)));
			return;
		}
		Entity target = aimed(player);
		if (target == null) {
			denied(player, Component.translatable("message.jaymospowers.arsenal.chains_nothing"));
			return;
		}
		player.setAttached(ArsenalPower.COOLDOWNS, cd.withChains(now + COOLDOWN));
		// the chains pull it off whatever it rides
		target.stopRiding();
		Vec3 from = player.position().subtract(target.position());
		// one rift behind the creature (from where you stand), the other two up either side of it
		float angle = (float) Mth.atan2(-from.z, -from.x);
		target.setAttached(CHAINED, new Chained(player.getId(), now, target.getX(), target.getY(), target.getZ(), angle, 0L));
		BINDS.put(player.getUUID(), new Bind(level, target, now + (target instanceof ServerPlayer ? HOLD_PLAYER : HOLD),
			com.jaymospowers.core.Roads.dark(player, ArsenalPower.INSTANCE)));
		com.jaymospowers.core.trials.PowerTrials.count(player, "arsenal.chains", 1);
		if (target instanceof LivingEntity living) {
			slow(living, true);
		}
		Chained chained = target.getAttached(CHAINED);
		for (int i = 0; i < 3; i++) {
			Vec3 r = chained.rift(i, target.getBbHeight());
			level.sendParticles(MagicFx.VOID, r.x, r.y, r.z, 12, 0.15, 0.15, 0.15, 0.04);
		}
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 0.7F);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.4F, 0.6F);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 1.2F, 0.5F);
		if (target instanceof ServerPlayer bound) {
			bound.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.chains_bound").withStyle(ChatFormatting.DARK_PURPLE));
		}
	}

	/** Tap B with nothing bound: open a rift at the aimed block and pull yourself there. */
	private static void pullToLocation(ServerPlayer player) {
		if (PULLS.containsKey(player.getUUID())) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		ArsenalPower.Cooldowns cd = ArsenalPower.cooldowns(player);
		if (now < cd.chains()) {
			denied(player, Component.translatable("message.jaymospowers.arsenal.chains_recharging", String.format("%.1f", (cd.chains() - now) / 20.0)));
			return;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(RANGE));
		BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (hit.getType() == HitResult.Type.MISS) {
			denied(player, Component.translatable("message.jaymospowers.arsenal.chains_nothing"));
			return;
		}
		Vec3 anchor = hit.getLocation();
		Vec3 dest = anchor.add(hit.getDirection().getUnitVec3().scale(0.6));
		player.setAttached(ArsenalPower.COOLDOWNS, cd.withChains(now + PULL_COOLDOWN));
		player.stopRiding();
		player.setAttached(ANCHOR, new Anchor(now, anchor.x, anchor.y, anchor.z));
		PULLS.put(player.getUUID(), new Pull(level, dest, now + REEL_MAX));
		level.sendParticles(MagicFx.VOID, anchor.x, anchor.y, anchor.z, 14, 0.15, 0.15, 0.15, 0.04);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.2F, 0.9F);
		level.playSound(null, anchor.x, anchor.y, anchor.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 0.8F);
	}

	/** The creature in your sights, within {@link #RANGE} and not behind a wall. */
	private static @Nullable Entity aimed(ServerPlayer player) {
		ServerLevel level = player.level();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Vec3 end = eye.add(look.scale(RANGE));
		BlockHitResult blockHit = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (blockHit.getType() != HitResult.Type.MISS) {
			end = blockHit.getLocation();
		}
		AABB search = player.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(1.5);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, search,
			e -> e instanceof LivingEntity && !(e instanceof EnderDragon) && e.isAlive() && !e.isSpectator() && e != player
				&& !e.hasAttached(CHAINED) && !e.isPassengerOfSameVehicle(player), eye.distanceToSqr(end));
		return hit == null ? null : hit.getEntity();
	}

	/** B again: the chains haul it to you. */
	private static void yank(ServerPlayer player, Bind bind) {
		Chained chained = bind.target.getAttached(CHAINED);
		if (chained == null || chained.yank() != 0L) {
			return;
		}
		long now = bind.level.getGameTime();
		bind.target.setAttached(CHAINED, chained.yanked(now));
		if (bind.target instanceof LivingEntity living) {
			slow(living, false);
		}
		BINDS.put(player.getUUID(), bind.until(now + YANK_MAX));
		com.jaymospowers.core.trials.PowerTrials.count(player, "arsenal.chain_yank", 1);
		bind.level.playSound(null, bind.target.getX(), bind.target.getY(), bind.target.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 1.2F, 0.6F);
		bind.level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5F, 0.6F);
	}

	/** Sneak + tap of B: the chains pull you to it instead (it stays held till you get there). */
	private static void reel(ServerPlayer player, Bind bind) {
		Chained chained = bind.target.getAttached(CHAINED);
		if (chained == null || chained.yank() != 0L || REELS.containsKey(player.getUUID())) {
			return;
		}
		long now = bind.level.getGameTime();
		REELS.put(player.getUUID(), now + REEL_MAX);
		// the bind lasts as long as the reel needs
		BINDS.put(player.getUUID(), bind.until(Math.max(bind.until, now + REEL_MAX)));
		bind.level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 1.2F, 0.8F);
		bind.level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5F, 0.8F);
	}

	/** One tick of the reel: {@code owner} toward the spot in front of what they hold. False once they're there. */
	private static boolean reelIn(ServerPlayer owner, Entity target) {
		Vec3 from = owner.position().subtract(target.position());
		Vec3 flat = new Vec3(from.x, 0.0, from.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
		Vec3 stop = target.position().add(flat.scale(target.getBbWidth() * 0.5 + REEL_STOP));
		Vec3 to = stop.subtract(owner.position());
		double d = to.length();
		if (d < 0.9) {
			owner.setDeltaMovement(owner.getDeltaMovement().scale(0.2));
			owner.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(owner));
			return false;
		}
		Vec3 v = to.scale(Math.min(REEL_SPEED, d) / d).add(0.0, d > 3.0 ? 0.1 : 0.0, 0.0);
		owner.setDeltaMovement(v);
		owner.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(owner));
		owner.resetFallDistance();
		if (owner.tickCount % 2 == 0) {
			((ServerLevel)owner.level()).sendParticles(MagicFx.VOID, owner.getX(), owner.getY() + 1.0, owner.getZ(), 2, 0.2, 0.3, 0.2, 0.0);
		}
		return true;
	}

	/** One tick of a location pull: {@code owner} toward {@code dest}. False once they're there. */
	private static boolean pullPlayer(ServerPlayer owner, Vec3 dest) {
		Vec3 to = dest.subtract(owner.position());
		double d = to.length();
		if (d < 1.2) {
			owner.setDeltaMovement(owner.getDeltaMovement().scale(0.25));
			owner.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(owner));
			return false;
		}
		Vec3 v = to.scale(Math.min(REEL_SPEED, d) / d).add(0.0, d > 3.0 ? 0.1 : 0.0, 0.0);
		owner.setDeltaMovement(v);
		owner.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(owner));
		owner.resetFallDistance();
		if (owner.tickCount % 2 == 0) {
			owner.level().sendParticles(MagicFx.VOID, owner.getX(), owner.getY() + 1.0, owner.getZ(), 2, 0.2, 0.3, 0.2, 0.0);
		}
		return true;
	}

	private static void serverTick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Long>> it = PRESSED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Long> entry = it.next();
			long pressed = entry.getValue();
			if (pressed < 0L) {
				continue;
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
			if (owner == null || !owner.isAlive()) {
				it.remove();
				continue;
			}
			if (owner.level().getGameTime() - pressed >= HOLD_TICKS) {
				entry.setValue(-1L);
				bind(owner);
			}
		}
		for (Iterator<Map.Entry<UUID, Pull>> it = PULLS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Pull> entry = it.next();
			Pull pull = entry.getValue();
			ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
			long now = pull.level().getGameTime();
			boolean gone = owner == null || !owner.isAlive() || owner.level() != pull.level();
			if (gone || now >= pull.until() || !pullPlayer(owner, pull.dest())) {
				it.remove();
				if (owner != null) {
					owner.removeAttached(ANCHOR);
					owner.resetFallDistance();
					owner.level().playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8F, 1.1F);
				}
			}
		}
		// walk a copy: a Maw bite can down a bound Arsenal player, whose onLost takes their own bind out mid-walk
		for (UUID id : new java.util.ArrayList<>(BINDS.keySet())) {
			Bind bind = BINDS.get(id);
			if (bind == null) {
				continue; // let go earlier this tick
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(id);
			Entity target = bind.target;
			Chained chained = target.getAttached(CHAINED);
			long now = bind.level.getGameTime();
			boolean gone = owner == null || !owner.isAlive() || owner.level() != bind.level || !target.isAlive() || target.isRemoved()
				|| target.level() != bind.level || chained == null;
			Long reel = REELS.get(id);
			if (!gone && reel != null && (now >= reel || !reelIn(owner, target))) {
				// there (or out of time): it's let go, and the next blow comes out quick
				REELS.remove(id);
				BINDS.remove(id, bind);
				release(bind.level, target);
				com.jaymospowers.combat.Tempo.riposteReady(owner, REEL_BLOW_TICKS);
				owner.resetFallDistance();
				continue;
			}
			if (gone || now >= bind.until || chained.yank() != 0L && !pull(owner, target)) {
				BINDS.remove(id, bind);
				REELS.remove(id);
				release(bind.level, target);
				continue;
			}
			if (chained.yank() == 0L) {
				if (bind.dark) {
					maw(owner, bind, chained, now);
				} else {
					hold(target, chained.anchor());
					if (!bind.tied && target instanceof LivingEntity living && com.jaymospowers.core.wounds.Downed.isDowned(living)) {
						// light road, Binding Chains: a foe downed in the chains is bound, taken alive
						bind.tied = com.jaymospowers.core.Roads.bindAlive(bind.level, living);
					}
				}
			}
		}
	}

	/**
	 * Dark road, Rift Maw: the chains drag the held from where they caught it toward the edge of the rift behind it,
	 * hurting it every second, and pull nearby bystanders along the same way.
	 */
	private static void maw(ServerPlayer owner, Bind bind, Chained chained, long now) {
		long age = now - chained.start();
		double along = Math.min(RIFT_DISTANCE - MAW_STOP, age * MAW_DRAG);
		Vec3 edge = chained.anchor().add(Math.cos(chained.angle()) * along, 0.0, Math.sin(chained.angle()) * along);
		ServerLevel level = bind.level;
		// never dragged into a wall: where the way is blocked they're held where they are
		if (!level.noCollision(bind.target, bind.target.getBoundingBox().move(edge.subtract(bind.target.position())))) {
			edge = bind.target.position();
		}
		hold(bind.target, edge);
		if (age > 0L && age % MAW_EVERY == 0L && bind.target instanceof LivingEntity living) {
			living.hurtServer(level, owner.damageSources().playerAttack(owner), MAW_DAMAGE);
			level.sendParticles(MagicFx.VOID, living.getX(), living.getY() + living.getBbHeight() * 0.5, living.getZ(), 8, 0.3, 0.4, 0.3, 0.05);
		}
		Vec3 maw = chained.rift(0, bind.target.getBbHeight());
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, bind.target.getBoundingBox().inflate(MAW_REACH),
			e -> e != bind.target && !e.hasAttached(CHAINED) && !(e instanceof EnderDragon) && com.jaymospowers.core.Roads.bystander(owner, e))) {
			Vec3 to = edge.subtract(other.position());
			double d = to.length();
			if (d < 1.0) {
				continue;
			}
			other.setDeltaMovement(to.scale(Math.min(MAW_PULL, d) / d));
			other.needsSync = true;
			if (other instanceof ServerPlayer pulled) {
				pulled.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(pulled));
			}
			if (other.tickCount % 4 == 0) {
				level.sendParticles(MagicFx.VOID, other.getX(), other.getY() + 1.0, other.getZ(), 2, 0.2, 0.3, 0.2, 0.0);
			}
		}
		if (now % 4 == 0) {
			level.sendParticles(MagicFx.VOID, maw.x, maw.y, maw.z, 4, 0.2, 0.2, 0.2, 0.04);
		}
	}

	/** Held where the chains caught it: back to the spot, no momentum, no path to follow. */
	private static void hold(Entity target, Vec3 anchor) {
		if (target instanceof ServerPlayer player) {
			// the client moves its player: put them back only when they've drifted
			if (player.position().distanceToSqr(anchor) > PLAYER_SLACK * PLAYER_SLACK) {
				player.teleportTo(anchor.x, anchor.y, anchor.z);
			}
			player.setDeltaMovement(Vec3.ZERO);
			player.resetFallDistance();
			return;
		}
		if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		target.setPos(anchor);
		target.setDeltaMovement(Vec3.ZERO);
		target.resetFallDistance();
		target.needsSync = true;
	}

	/** One tick of the yank: toward the spot in front of you. False once it's there. */
	private static boolean pull(ServerPlayer owner, Entity target) {
		Vec3 look = owner.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize();
		Vec3 stop = owner.position().add(flat.scale(YANK_STOP));
		Vec3 to = stop.subtract(target.position());
		double d = to.length();
		if (d < 0.8) {
			target.setDeltaMovement(target.getDeltaMovement().scale(0.2));
			target.needsSync = true;
			return false;
		}
		// a little lift so it clears the ground on the way
		Vec3 v = to.scale(Math.min(YANK_SPEED, d) / d).add(0.0, d > 3.0 ? 0.12 : 0.0, 0.0);
		target.setDeltaMovement(v);
		target.needsSync = true;
		target.resetFallDistance();
		return true;
	}

	/** The chains let go and slip back into their rifts. */
	private static void release(ServerLevel level, Entity target) {
		Chained chained = target.getAttached(CHAINED);
		target.removeAttached(CHAINED);
		if (target instanceof LivingEntity living) {
			slow(living, false);
		}
		target.resetFallDistance();
		if (chained != null && chained.yank() == 0L) {
			for (int i = 0; i < 3; i++) {
				Vec3 r = chained.rift(i, target.getBbHeight());
				level.sendParticles(MagicFx.VOID, r.x, r.y, r.z, 8, 0.1, 0.1, 0.1, 0.06);
			}
		}
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8F, 1.1F);
	}

	/** Bound: no walking, jumping or flying (transient, so nothing is saved if the world closes mid-bind). */
	private static void slow(LivingEntity living, boolean on) {
		modifier(living.getAttribute(Attributes.MOVEMENT_SPEED), SPEED_ID, on);
		modifier(living.getAttribute(Attributes.JUMP_STRENGTH), JUMP_ID, on);
		modifier(living.getAttribute(Attributes.FLYING_SPEED), FLY_ID, on);
	}

	private static void modifier(@Nullable AttributeInstance attribute, Identifier id, boolean on) {
		if (attribute == null) {
			return;
		}
		attribute.removeModifier(id);
		if (on) {
			attribute.addTransientModifier(new AttributeModifier(id, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** The power is lost or the caster dies: whatever they hold goes free. */
	static void onLost(ServerPlayer player) {
		UUID id = player.getUUID();
		PRESSED.remove(id);
		PULLS.remove(id);
		player.removeAttached(ANCHOR);
		Bind bind = BINDS.remove(id);
		REELS.remove(id);
		if (bind != null) {
			release(bind.level, bind.target);
		}
	}

	private static void denied(ServerPlayer player, Component message) {
		player.sendOverlayMessage(message.copy().withStyle(ChatFormatting.GRAY));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DISPENSER_FAIL, SoundSource.PLAYERS, 0.3F, 1.6F);
	}
}
