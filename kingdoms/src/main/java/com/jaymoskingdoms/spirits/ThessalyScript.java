package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Mana;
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
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Thessaly's scripts as a stand (Andy, 2026-12-08, spirit-stands picks t2, t3, t6, and t7's alarm thread): what she writes on
 * the field.
 * <ul>
 * <li><b>Tripwire script</b> (t2, level {@value #TRIP_LEVEL}): a line of script from the block you look at across to the far
 * wall or tree (a wall you look at: straight out from it; the ground: across your way, both sides); the first foe through is held
 * {@link #TRIP_HOLD} ticks and hurt. Up to {@link #LINES_MOST} lines.</li>
 * <li><b>Alarm thread</b> (t7, the ] wheel, as Andy's note has it for a key we don't have): a thread strung the same way that
 * chimes for you alone when anything not yours crosses it. Up to {@link #LINES_MOST} threads.</li>
 * <li><b>Glyph stream</b> (t3, level {@value #STREAM_LEVEL}): hold the spirit key to gather, let go and a stream of mana glyphs
 * pours from her at what you aim at, and follows your aim; a little hurt each, {@link #GLYPH_COST} mana a glyph. Under
 * {@link #LAST_BELOW} of your health it becomes one last great volley, all at once and harder, and then she rests long.
 * A glyph bounces once off the first wall at {@link ThessalyStand#BOUNCE} (t4). Magic, so the no-free-projectiles rule allows it.</li>
 * <li><b>The whole-field lecture</b> (t6, her highest art, level {@value #LECTURE_LEVEL}): a dome of script {@link #DOME_RADIUS}
 * blocks round where you stand for {@link #DOME_TICKS} ticks; any foe that moves inside is struck by glyphs from every side.</li>
 * </ul>
 */
public final class ThessalyScript {
	static final int ROSE = ThessalyArts.ROSE;
	/** t2, t7: how far the line is strung from (blocks), the longest it runs (blocks each way), the shortest; how many of each kind. */
	static final double LINE_REACH = 20.0, LINE_LONG = 12.0, LINE_SHORT = 1.0;
	static final int LINES_MOST = 3;
	/** t2: the art's level, cost, rest; how long a line waits (ticks), how long it holds (ticks), its hurt. */
	static final int TRIP_LEVEL = 6, TRIP_REST = 60, TRIP_TICKS = 2400, TRIP_HOLD = 40;
	static final float TRIP_COST = 10.0F, TRIP_DAMAGE = 4.0F;
	/** t7: the alarm thread's mana, how long it waits (ticks), and the rest between two chimes (ticks). */
	static final float ALARM_COST = 4.0F;
	static final int ALARM_TICKS = 12000, ALARM_REST = 60;
	/** How often the lines look for what crosses (ticks), and show themselves. */
	static final int LINE_LOOK = 2, LINE_SHOW = 10;

	/** t3: the art's level and rest; glyphs at the least and most, ticks of gathering for each more; mana a glyph. */
	static final int STREAM_LEVEL = 7, STREAM_REST = 60, GLYPHS_LEAST = 3, GLYPHS_MOST = 12, GATHER_PER = 4;
	static final float GLYPH_COST = 2.0F, GLYPH_DAMAGE = 2.0F;
	/** t3: ticks between glyphs in a stream, their speed (blocks a tick), their life (ticks), how hard they turn to your aim. */
	static final int STREAM_EVERY = 2, GLYPH_LIFE = 40;
	static final double GLYPH_SPEED = 1.4, STEER = 0.25, AIM_REACH = 32.0;
	/** t3: the last volley: under this share of your health; its glyphs times; their hurt times; its rest times; its spread. */
	static final float LAST_BELOW = 0.3F, LAST_GLYPHS = 2.0F, LAST_HURT = 1.5F;
	static final int LAST_REST = 3;
	static final double LAST_SPREAD = 0.12;

	/** t6: the art's level, cost, rest (90 s); the dome's size and life; how often it looks, how far a foe must move, its hurt. */
	static final int LECTURE_LEVEL = 17, LECTURE_REST = 20 * 90, DOME_TICKS = 20 * 15, DOME_LOOK = 5, DOME_HIT_REST = 10;
	static final float LECTURE_COST = 40.0F, DOME_DAMAGE = 3.0F;
	static final double DOME_RADIUS = 16.0, DOME_MOVED = 0.15;

	static final Move TRIPWIRE = new Ambrose.Def("tripwire", TRIP_COST, TRIP_REST, TRIP_LEVEL, Poses.TRAP, Mana.WARD, (p, s, c) -> string(p, false));
	static final Move STREAM = new StreamMove();
	static final Move LECTURE = new Ambrose.Def("lecture", LECTURE_COST, LECTURE_REST, LECTURE_LEVEL, Poses.MIRROR, Mana.HARM, (p, s, c) -> lecture(p));

	/** A line of script: where, between which points, an alarm or a tripwire, until when; an alarm's next chime. */
	private static final class Line {
		final ResourceKey<Level> dimension;
		final Vec3 a, b;
		final boolean alarm;
		final long until;
		long rest;

		Line(ResourceKey<Level> dimension, Vec3 a, Vec3 b, boolean alarm, long until) {
			this.dimension = dimension;
			this.a = a;
			this.b = b;
			this.alarm = alarm;
			this.until = until;
		}
	}

	/** A glyph in flight. */
	private static final class Glyph {
		final UUID owner;
		final ServerLevel level;
		Vec3 pos, vel;
		float damage;
		int life = GLYPH_LIFE;
		boolean bounced;

		Glyph(UUID owner, ServerLevel level, Vec3 pos, Vec3 vel, float damage) {
			this.owner = owner;
			this.level = level;
			this.pos = pos;
			this.vel = vel;
			this.damage = damage;
		}
	}

	/** A stream still pouring: glyphs left, each one's hurt. */
	private static final class Stream {
		int left;
		final float damage;

		Stream(int left, float damage) {
			this.left = left;
			this.damage = damage;
		}
	}

	/** A lecture under way: where, until when; where each foe was last looked at, and when each may be struck again. */
	private static final class Dome {
		final ServerLevel level;
		final Vec3 at;
		final long until;
		final Map<Integer, Vec3> seen = new HashMap<>();
		final Map<Integer, Long> struck = new HashMap<>();

		Dome(ServerLevel level, Vec3 at, long until) {
			this.level = level;
			this.at = at;
			this.until = until;
		}
	}

	private static final Map<UUID, List<Line>> LINES = new HashMap<>();
	private static final Map<UUID, Stream> STREAMS = new HashMap<>();
	private static final List<Glyph> GLYPHS = new ArrayList<>();
	private static final Map<UUID, Dome> DOMES = new HashMap<>();

	private ThessalyScript() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ThessalyScript::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LINES.clear();
			STREAMS.clear();
			GLYPHS.clear();
			DOMES.clear();
		});
	}

	/** She was put away: her stream and lecture end (her lines stay strung). */
	static void putAway(UUID id) {
		STREAMS.remove(id);
		DOMES.remove(id);
	}

	/** {@code id} left: everything of theirs goes. */
	static void forget(UUID id) {
		putAway(id);
		LINES.remove(id);
		GLYPHS.removeIf(g -> g.owner.equals(id));
	}

	// ---- t2, t7: lines --------------------------------------------------------------------------------------------------

	/** t7: the ] wheel's alarm thread, strung where {@code player} looks. */
	static void alarm(ServerPlayer player) {
		if (!Mana.canPay(player, ALARM_COST)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spirit.no_mana").withStyle(ChatFormatting.BLUE));
			return;
		}
		if (string(player, true)) {
			Mana.pay(player, ALARM_COST, Mana.WARD);
			Spirits.show(player, Poses.TRAP);
		} else {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.5F, 0.6F);
		}
	}

	/** Strings a line from the block {@code player} looks at across to the far side; false if there's nothing to tie it to. */
	private static boolean string(ServerPlayer player, boolean alarm) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		HitResult hit = player.pick(LINE_REACH, 0.0F, false);
		if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		Direction face = block.getDirection();
		Vec3 a, b;
		if (face.getAxis().isHorizontal()) {
			// a wall: straight out from it to the far one
			Vec3 out = Vec3.atLowerCornerOf(face.getUnitVec3i());
			a = hit.getLocation().add(out.scale(0.05));
			b = across(level, player, a, out);
		} else {
			// the ground (or a ceiling): across your way, to both sides
			Vec3 look = player.getLookAngle();
			Vec3 side = new Vec3(-look.z, 0.0, look.x);
			if (side.lengthSqr() < 1.0E-4) {
				return false;
			}
			side = side.normalize();
			Vec3 mid = hit.getLocation().add(0.0, face == Direction.UP ? 0.4 : -0.4, 0.0);
			a = across(level, player, mid, side.scale(-1.0));
			b = across(level, player, mid, side);
		}
		if (a == null || b == null || a.distanceTo(b) < LINE_SHORT) {
			return false;
		}
		List<Line> mine = LINES.computeIfAbsent(player.getUUID(), k -> new ArrayList<>());
		int same = 0;
		for (Line l : mine) {
			same += l.alarm == alarm ? 1 : 0;
		}
		if (same >= LINES_MOST) {
			// the oldest of its kind fades
			for (Iterator<Line> it = mine.iterator(); it.hasNext();) {
				if (it.next().alarm == alarm) {
					it.remove();
					break;
				}
			}
		}
		mine.add(new Line(level.dimension(), a, b, alarm, level.getGameTime() + (alarm ? ALARM_TICKS : TRIP_TICKS)));
		CastHints.setReach(player, player.getEyePosition().distanceTo(hit.getLocation()));
		show(level, a, b, true);
		level.playSound(null, hit.getLocation().x, hit.getLocation().y, hit.getLocation().z, alarm ? SoundEvents.TRIPWIRE_ATTACH : SoundEvents.AMETHYST_BLOCK_PLACE,
			SoundSource.PLAYERS, 0.8F, 1.4F);
		return true;
	}

	/** Where a line from {@code from} along {@code way} meets a block within {@link #LINE_LONG}; null if it meets none. */
	private static @Nullable Vec3 across(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 way) {
		BlockHitResult far = level.clip(new ClipContext(from, from.add(way.scale(LINE_LONG)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		return far.getType() == HitResult.Type.MISS ? null : far.getLocation().subtract(way.scale(0.05));
	}

	/** A line's look: motes the attuned see along it, and (as it is strung) a faint run of glyphs everyone sees. */
	private static void show(ServerLevel level, Vec3 a, Vec3 b, boolean strung) {
		Vec3 step = b.subtract(a);
		int n = Math.max(2, (int)(step.length() * 2.0));
		for (int i = 0; i <= n; i++) {
			Vec3 p = a.add(step.scale(i / (double)n));
			Mana.sendSeen(level, Mana.MOTE, p.x, p.y, p.z, 1, 0.01, 0.01, 0.01, 0.0);
			if (strung) {
				level.sendParticles(Fx.rune(ROSE, 0.5F), p.x, p.y, p.z, 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
	}

	private static void tickLines(MinecraftServer server, long now) {
		for (Iterator<Map.Entry<UUID, List<Line>>> outer = LINES.entrySet().iterator(); outer.hasNext();) {
			Map.Entry<UUID, List<Line>> entry = outer.next();
			ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
			for (Iterator<Line> it = entry.getValue().iterator(); it.hasNext();) {
				Line line = it.next();
				ServerLevel level = server.getLevel(line.dimension);
				if (level == null || level.getGameTime() > line.until) {
					it.remove();
					continue;
				}
				if (!com.jaymoskingdoms.Loaded.made(level, BlockPos.containing(line.a), BlockPos.containing(line.b))) {
					continue;
				}
				if (now % LINE_SHOW == 0) {
					show(level, line.a, line.b, false);
				}
				if (owner == null || !owner.isAlive() || now % LINE_LOOK != 0 || line.alarm && level.getGameTime() < line.rest) {
					continue;
				}
				LivingEntity crossed = null;
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(line.a, line.b).inflate(0.2),
					e -> e.isAlive() && !e.isSpectator() && e != owner && e.getBoundingBox().clip(line.a, line.b).isPresent())) {
					if (line.alarm ? !HandMoves.ally(owner, e) : HandMoves.foe(owner, e) || SpiritFoes.foe(owner, e, false)) {
						crossed = e;
						break;
					}
				}
				if (crossed == null) {
					continue;
				}
				if (line.alarm) {
					line.rest = level.getGameTime() + ALARM_REST;
					chime(owner, crossed);
				} else {
					spring(level, owner, crossed, line);
					it.remove();
				}
			}
			if (entry.getValue().isEmpty()) {
				outer.remove();
			}
		}
	}

	/** t2: the tripwire takes {@code foe}: held where it stands, and hurt. */
	private static void spring(ServerLevel level, ServerPlayer owner, LivingEntity foe, Line line) {
		SpiritState state = Spirits.state(owner);
		foe.setInvulnerableTime(0);
		SpiritFoes.strike(level, owner, foe, TRIP_DAMAGE * (state == null ? 1.0F : Spirits.damageScale(state)));
		if (foe.isAlive()) {
			Staggered.root(owner, foe, TRIP_HOLD);
		}
		SpiritGrowth.nature(owner, Spirits.THESSALY, SpiritGrowth.ARTS, 3);
		show(level, line.a, line.b, true);
		Vec3 at = foe.getBoundingBox().getCenter();
		level.sendParticles(Fx.rune(ROSE, 1.0F), at.x, at.y, at.z, 10, 0.3, 0.4, 0.3, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.TRIPWIRE_CLICK_ON, SoundSource.PLAYERS, 1.0F, 1.2F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 1.2F);
		owner.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spirit.trap.sprung", foe.getDisplayName()).withStyle(ChatFormatting.LIGHT_PURPLE));
	}

	/** t7: an alarm thread was crossed: a chime only its keeper hears, from where it was crossed. */
	private static void chime(ServerPlayer owner, LivingEntity by) {
		Vec3 at = by.position();
		owner.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvents.AMETHYST_BLOCK_CHIME), SoundSource.PLAYERS, at.x, at.y + 1.0, at.z,
			2.0F, 1.6F, owner.getRandom().nextLong()));
		owner.connection.send(new ClientboundSoundPacket(Holder.direct(SoundEvents.AMETHYST_BLOCK_CHIME), SoundSource.PLAYERS, owner.getX(), owner.getEyeY(),
			owner.getZ(), 0.6F, 1.9F, owner.getRandom().nextLong()));
	}

	// ---- t3: the glyph stream -------------------------------------------------------------------------------------------

	/** Hold to gather, let go to pour; the cost and the rest follow the glyphs it poured. */
	private static final class StreamMove implements Move {
		@Override
		public String id() {
			return "glyph_stream";
		}

		@Override
		public float cost() {
			return GLYPH_COST * GLYPHS_LEAST;
		}

		@Override
		public int cooldown() {
			return STREAM_REST;
		}

		@Override
		public int level() {
			return STREAM_LEVEL;
		}

		@Override
		public boolean charges() {
			return true;
		}

		@Override
		public int pose() {
			return Poses.VOLLEY;
		}

		@Override
		public int intent() {
			return Mana.HARM;
		}

		@Override
		public boolean cast(ServerPlayer player, SpiritState state, int charge) {
			if (STREAMS.containsKey(player.getUUID()) || !(player.level() instanceof ServerLevel level)) {
				return false;
			}
			boolean last = player.getHealth() < player.getMaxHealth() * LAST_BELOW;
			int n = Math.min(GLYPHS_MOST, GLYPHS_LEAST + charge / GATHER_PER);
			float damage = GLYPH_DAMAGE * Spirits.damageScale(state);
			if (last) {
				n = Math.round(n * LAST_GLYPHS);
				damage *= LAST_HURT;
			}
			while (n > GLYPHS_LEAST && !Mana.canPay(player, GLYPH_COST * n)) {
				n--;
			}
			if (!Mana.canPay(player, GLYPH_COST * n)) {
				return false;
			}
			CastHints.setCost(player, GLYPH_COST * n);
			if (last) {
				// one last great volley: every glyph at once, and then she rests long
				Vec3 from = ThessalyStand.origin(player);
				Vec3 way = ThessalyStand.aim(player, from, AIM_REACH);
				for (int i = 0; i < n; i++) {
					launch(level, player, from, way, damage, LAST_SPREAD);
				}
				CastHints.setCooldown(player, STREAM_REST * LAST_REST);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EVOKER_CAST_SPELL, SoundSource.PLAYERS, 1.0F, 1.4F);
			} else {
				STREAMS.put(player.getUUID(), new Stream(n, damage));
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.PLAYERS, 0.8F, 1.6F);
			}
			return true;
		}
	}

	private static void launch(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 way, float damage, double spread) {
		var random = player.getRandom();
		Vec3 dir = way.add(random.nextGaussian() * spread, random.nextGaussian() * spread, random.nextGaussian() * spread).normalize();
		GLYPHS.add(new Glyph(player.getUUID(), level, from, dir.scale(GLYPH_SPEED), damage));
	}

	private static void tickStreams(MinecraftServer server, long now) {
		for (Iterator<Map.Entry<UUID, Stream>> it = STREAMS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Stream> e = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			if (player == null || !player.isAlive() || !Spirits.out(player) || !(player.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			if (now % STREAM_EVERY != 0) {
				continue;
			}
			Vec3 from = ThessalyStand.origin(player);
			launch(level, player, from, ThessalyStand.aim(player, from, AIM_REACH), e.getValue().damage, 0.03);
			Spirits.show(player, Poses.VOLLEY);
			level.playSound(null, from.x, from.y, from.z, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.5F, 1.6F + player.getRandom().nextFloat() * 0.3F);
			if (--e.getValue().left <= 0) {
				it.remove();
			}
		}
	}

	private static void tickGlyphs(MinecraftServer server) {
		Map<UUID, Vec3> aims = new HashMap<>();
		for (Iterator<Glyph> it = GLYPHS.iterator(); it.hasNext();) {
			Glyph g = it.next();
			ServerPlayer owner = server.getPlayerList().getPlayer(g.owner);
			if (owner == null || owner.level() != g.level || --g.life <= 0) {
				it.remove();
				continue;
			}
			if (!g.bounced) {
				// it follows your aim (not after a bounce: it would only turn back into the wall)
				Vec3 aim = aims.computeIfAbsent(g.owner, k -> ThessalyStand.aimPoint(owner, AIM_REACH));
				Vec3 want = aim.subtract(g.pos);
				if (want.lengthSqr() > 1.0) {
					g.vel = g.vel.normalize().lerp(want.normalize(), STEER).normalize().scale(GLYPH_SPEED);
				}
			}
			Vec3 next = g.pos.add(g.vel);
			EntityHitResult struck = ProjectileUtil.getEntityHitResult(g.level, owner, g.pos, next, new AABB(g.pos, next).inflate(0.4),
				e -> e instanceof LivingEntity l && l.isAlive() && !l.isSpectator() && !HandMoves.ally(owner, l), 0.3F);
			BlockHitResult wall = g.level.clip(new ClipContext(g.pos, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
			if (struck != null && (wall.getType() == HitResult.Type.MISS || struck.getLocation().distanceToSqr(g.pos) < wall.getLocation().distanceToSqr(g.pos))
				&& struck.getEntity() instanceof LivingEntity target) {
				target.setInvulnerableTime(0);
				SpiritFoes.strike(g.level, owner, target, SpiritInstincts.far(owner, target, g.damage));
				Vec3 at = struck.getLocation();
				g.level.sendParticles(Fx.rune(ROSE, 1.0F), at.x, at.y, at.z, 5, 0.15, 0.15, 0.15, 0.05);
				g.level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_HIT, SoundSource.PLAYERS, 0.6F, 1.5F);
				it.remove();
				continue;
			}
			if (wall.getType() != HitResult.Type.MISS) {
				Vec3 at = wall.getLocation();
				if (g.bounced) {
					g.level.sendParticles(Fx.rune(ROSE, 0.7F), at.x, at.y, at.z, 3, 0.1, 0.1, 0.1, 0.02);
					it.remove();
					continue;
				}
				// (t4) once off the first wall, at four fifths
				Vec3 n = Vec3.atLowerCornerOf(wall.getDirection().getUnitVec3i());
				g.vel = g.vel.subtract(n.scale(2.0 * g.vel.dot(n))).scale(ThessalyStand.BOUNCE);
				g.damage *= ThessalyStand.BOUNCE;
				g.bounced = true;
				g.pos = at.add(n.scale(0.05));
				g.level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.5F, 1.8F);
				continue;
			}
			g.pos = next;
			g.level.sendParticles(Fx.rune(ROSE, 0.9F), g.pos.x, g.pos.y, g.pos.z, 1, 0.0, 0.0, 0.0, 0.0);
			if (g.life % 2 == 0) {
				g.level.sendParticles(Fx.wisp(ROSE, 0.5F), g.pos.x, g.pos.y, g.pos.z, 1, 0.05, 0.05, 0.05, 0.0);
			}
		}
	}

	// ---- t6: the whole-field lecture --------------------------------------------------------------------------------

	private static boolean lecture(ServerPlayer player) {
		ServerLevel level = (ServerLevel)player.level();
		Vec3 at = player.position();
		DOMES.put(player.getUUID(), new Dome(level, at, level.getGameTime() + DOME_TICKS));
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), (float)DOME_RADIUS, ROSE, DOME_TICKS);
		Fx.ring(level, at.add(0.0, 0.1, 0.0), (float)DOME_RADIUS, ROSE);
		dome(level, at);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.EVOKER_PREPARE_ATTACK, SoundSource.PLAYERS, 1.0F, 1.3F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.7F);
		return true;
	}

	/** The dome's look: its script written over it, arc by arc. */
	private static void dome(ServerLevel level, Vec3 at) {
		for (int arc = 0; arc < 8; arc++) {
			double yaw = arc * Math.PI / 4.0 + level.getGameTime() * 0.01;
			for (int k = 1; k <= 8; k++) {
				double pitch = k * Math.PI / 18.0;
				double r = DOME_RADIUS * Math.cos(pitch);
				level.sendParticles(Fx.rune(ROSE, 1.2F), at.x + Math.cos(yaw) * r, at.y + DOME_RADIUS * Math.sin(pitch), at.z + Math.sin(yaw) * r,
					1, 0.0, 0.0, 0.0, 0.0);
			}
		}
	}

	private static boolean inDome(Dome dome, LivingEntity e) {
		return e.position().distanceToSqr(dome.at) <= DOME_RADIUS * DOME_RADIUS && e.getY() >= dome.at.y - 2.0;
	}

	private static void tickDomes(MinecraftServer server, long now) {
		for (Iterator<Map.Entry<UUID, Dome>> it = DOMES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Dome> e = it.next();
			Dome dome = e.getValue();
			ServerPlayer owner = server.getPlayerList().getPlayer(e.getKey());
			long time = dome.level.getGameTime();
			if (owner == null || !owner.isAlive() || owner.level() != dome.level || time > dome.until) {
				it.remove();
				continue;
			}
			if (now % 20 == 0) {
				dome(dome.level, dome.at);
			}
			if (now % DOME_LOOK != 0) {
				continue;
			}
			SpiritState state = Spirits.state(owner);
			float damage = DOME_DAMAGE * (state == null ? 1.0F : Spirits.damageScale(state));
			for (LivingEntity foe : dome.level.getEntitiesOfClass(LivingEntity.class, new AABB(dome.at, dome.at).inflate(DOME_RADIUS),
				f -> f.isAlive() && inDome(dome, f) && (SpiritFoes.foe(owner, f, false) || f instanceof Mob m && m.getTarget() == owner))) {
				Vec3 was = dome.seen.put(foe.getId(), foe.position());
				if (was == null || was.distanceTo(foe.position()) < DOME_MOVED || time < dome.struck.getOrDefault(foe.getId(), Long.MIN_VALUE)) {
					continue;
				}
				// it moved: glyphs from every side
				dome.struck.put(foe.getId(), time + DOME_HIT_REST);
				Vec3 at = foe.getBoundingBox().getCenter();
				var random = owner.getRandom();
				for (int i = 0; i < 3; i++) {
					double yaw = random.nextDouble() * Math.PI * 2.0, up = random.nextDouble() * 0.8;
					Vec3 from = at.add(Math.cos(yaw) * 4.0, up * 4.0, Math.sin(yaw) * 4.0);
					Fx.stroke(dome.level, from, at, 0.25F, ROSE);
				}
				foe.setInvulnerableTime(0);
				SpiritFoes.strike(dome.level, owner, foe, damage);
				dome.level.sendParticles(ParticleTypes.ENCHANTED_HIT, at.x, at.y, at.z, 6, 0.25, 0.3, 0.25, 0.1);
				dome.level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_CLUSTER_HIT, SoundSource.PLAYERS, 0.7F, 1.3F);
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (LINES.isEmpty() && STREAMS.isEmpty() && GLYPHS.isEmpty() && DOMES.isEmpty()) {
			return;
		}
		long now = server.getTickCount();
		tickLines(server, now);
		tickStreams(server, now);
		tickGlyphs(server);
		tickDomes(server, now);
	}
}
