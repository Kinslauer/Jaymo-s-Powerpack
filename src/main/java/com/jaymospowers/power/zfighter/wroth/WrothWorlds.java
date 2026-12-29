package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.tinkering.Tinkering;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Taking worlds for the {@link Wroth} (Andy's picks: "the two pay differently", and the Overworld can only be conquered).
 * <ul>
 * <li><b>The way.</b> Whoever rules a hold can have its crew open a way to another world. It stays open behind them, at the spot
 * they came out, until they go back through it ({@link #WAY}).</li>
 * <li><b>Taking one.</b> Some of the crew come too, and may die there. That world's own come at them three times over, and then
 * its champion, who yields when beaten.</li>
 * <li><b>Keeping it</b> pays: its champion serves you, brings what the world owes every few days, and comes when you're struck.</li>
 * <li><b>Or let the Wroth fall on it</b> ({@code incursion.Incursion}, and anybody may still stop that). If it lands, that world
 * is gone, and you're stronger for good. Never our own.</li>
 * </ul>
 */
public final class WrothWorlds {
	// ---- tuning ----
	private static final long DAY = 24000L;
	/** The worlds a way can be opened to; Solmere only by one who knows where it is. */
	static final int[] WORLDS = {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER, ZFighterSpace.VERDANT, ZFighterSpace.SOLMERE, SpaceFlight.HOME};
	/** How many of the crew come, how many of that world's own come each time, and how many with their champion. */
	private static final int CREW = 5;
	private static final int[] WAVES = {4, 6, 8};
	private static final int LAST = 3;
	/** The breath between one lot and the next, and how long the whole of it may take (ticks). */
	private static final int REST = 160, MOST = 18000;
	/** Where they come from, how far they see, and how far off is running away (blocks). */
	private static final double FROM_LEAST = 14.0, FROM_MOST = 24.0, SEES = 56.0, RAN = 140.0;
	/** Those who defend a world: their health and blows, their champion's, and how much more our own and the Solmeri are. */
	private static final double HEALTH = 26.0, CHAMPION_HEALTH = 170.0, STOUT = 1.4;
	private static final float BLOW = 4.5F, CHAMPION_BLOW = 9.0F;
	private static final String[] GIFTS = {"gravity", "resonance", "cryo", "fire", "wind", "smoke", "darktide"};
	/** What a kept world owes comes this often, for at most so many times at once. */
	private static final long PAYS = 3 * DAY;
	private static final int OWED = 3;
	/** A champion of yours comes when you're struck, no oftener than this and for this long (ticks), and stays this long with what's owed. */
	private static final int AGAIN = 12000, HELPS = 1200, STAYS = 240;
	/** For each world destroyed: blows (a share) and health; and the most that count. */
	private static final double MORE_BLOWS = 0.10, MORE_HEALTH = 4.0;
	private static final int COUNTS = 6;
	/** The way: how near is through it, and how far you must have been from it first (blocks). */
	private static final double THROUGH = 1.4, CLEAR = 4.0;
	private static final int LINES = 3, COLOR = 0xFFE0D0B0;

	/** A world kept: which, whose, its champion (no name: dead), their gift, and when it last paid. */
	record Kept(int world, String owner, String champion, boolean female, CompoundTag look, String gift, long paid) {
		static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("world").forGetter(Kept::world),
			Codec.STRING.fieldOf("owner").forGetter(Kept::owner),
			Codec.STRING.optionalFieldOf("champion", "").forGetter(Kept::champion),
			Codec.BOOL.optionalFieldOf("female", false).forGetter(Kept::female),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Kept::look),
			Codec.STRING.optionalFieldOf("gift", "").forGetter(Kept::gift),
			Codec.LONG.optionalFieldOf("paid", 0L).forGetter(Kept::paid)).apply(i, Kept::new));

		Kept paid(long now) {
			return new Kept(this.world, this.owner, this.champion, this.female, this.look, this.gift, now);
		}

		Kept bereft() {
			return new Kept(this.world, this.owner, "", false, new CompoundTag(), "", this.paid);
		}
	}

	/** On the Overworld: every world kept, and how many each Vile soul has destroyed. */
	public static final AttachmentType<List<Kept>> KEPT = AttachmentRegistry.create(JaymosPowers.id("wroth_kept"), b -> b.persistent(Kept.CODEC.listOf()));
	public static final AttachmentType<Map<String, Integer>> BROKEN = AttachmentRegistry.create(JaymosPowers.id("wroth_broken"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** On the Overworld: who the falling Wroth was brought down by. */
	public static final AttachmentType<String> BROUGHT = AttachmentRegistry.create(JaymosPowers.id("wroth_brought"), b -> b.persistent(Codec.STRING));

	/** A way left open: the world it's in and where. */
	record Way(ResourceKey<Level> level, BlockPos at) {
		static final Codec<Way> CODEC = RecordCodecBuilder.create(i -> i.group(
			ResourceKey.codec(Registries.DIMENSION).fieldOf("level").forGetter(Way::level),
			BlockPos.CODEC.fieldOf("at").forGetter(Way::at)).apply(i, Way::new));
	}

	/** On a player: the way they came by, open till they go back. */
	public static final AttachmentType<Way> WAY = AttachmentRegistry.create(JaymosPowers.id("wroth_way"), b -> b.persistent(Way.CODEC).copyOnDeath());

	/** On everyone of these about; what's about is here too, and anything with the tag that isn't was left by a server stopping. */
	static final String TAG = "jaymospowers_wroth_war";
	private static final List<Entity> STALE = new ArrayList<>();

	/** A world being taken. */
	private static final class War {
		final UUID player;
		final int world, ends;
		final Vec3 at;
		final Map<String, PathfinderMob> crew = new HashMap<>();
		final List<PathfinderMob> foes = new ArrayList<>();
		@Nullable PathfinderMob champion;
		String gift = "";
		boolean female, yielded;
		int wave, next;

		War(ServerPlayer player, int world, Vec3 at, int now) {
			this.player = player.getUUID();
			this.world = world;
			this.at = at;
			this.next = now + REST;
			this.ends = now + MOST;
		}
	}

	/** One of a player's champions, come to them. */
	private record Served(PathfinderMob mob, UUID player, int world, int until, boolean fights) {
	}

	private static final Map<UUID, War> WARS = new HashMap<>();
	private static final List<Served> SERVED = new ArrayList<>();
	private static final Map<UUID, Integer> CALLED = new HashMap<>();
	/** Those who've been clear of the way they came by. */
	private static final Set<UUID> CLEARED = new java.util.HashSet<>();

	private WrothWorlds() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			for (War war : WARS.values()) {
				if (war.champion == entity && !war.yielded) {
					yields(war, (ServerLevel) entity.level());
					return false;
				}
			}
			return true;
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> died(entity));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof ServerPlayer player && source.getEntity() instanceof LivingEntity by && by != player && taken > 0.0F) {
				struck(player, by);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (a new one gets its tag once it's in)
			if (entity.entityTags().contains(TAG) && !about(entity)) {
				STALE.add(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WARS.clear();
			SERVED.clear();
			CALLED.clear();
			CLEARED.clear();
			STALE.clear();
		});
	}

	private static boolean about(Entity e) {
		return WARS.values().stream().anyMatch(w -> w.champion == e || w.foes.contains(e) || w.crew.containsValue(e)) || SERVED.stream().anyMatch(s -> s.mob() == e)
			|| WrothHunted.about(e);
	}

	/** Whether {@code player} is taking a world just now. */
	static boolean busy(ServerPlayer player) {
		return WARS.containsKey(player.getUUID());
	}

	static List<Kept> kept(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(KEPT, List.of());
	}

	/** {@code kept} in the place of whatever was kept of that world; null for nothing. */
	private static void keep(MinecraftServer server, int world, @Nullable Kept kept) {
		List<Kept> all = new ArrayList<>(kept(server));
		all.removeIf(k -> k.world() == world);
		if (kept != null) {
			all.add(kept);
		}
		server.overworld().setAttached(KEPT, List.copyOf(all));
	}

	/** How many worlds {@code player} has destroyed. */
	static int broken(ServerPlayer player) {
		return player.level().getServer().overworld().getAttachedOrElse(BROKEN, Map.of()).getOrDefault(player.getStringUUID(), 0);
	}

	private static Component name(int world) {
		return Component.translatable("space.jaymospowers.dest." + (world == SpaceFlight.HOME ? "home" : ZFighterSpace.DESTS[world].key()));
	}

	static @Nullable ServerLevel level(MinecraftServer server, int world) {
		return world == SpaceFlight.HOME ? server.overworld() : server.getLevel(ZFighterSpace.DESTS[world].level());
	}

	/** Whether {@code player} may go and take {@code world}: it's still there, nothing's falling on it, and it isn't theirs. */
	static boolean open(ServerPlayer player, int world) {
		MinecraftServer server = player.level().getServer();
		return level(server, world) != null && !LostWorlds.is(server, world) && !Incursion.state(server, world).on()
			&& (world != ZFighterSpace.SOLMERE || player.getAttachedOrElse(com.jaymospowers.power.zfighter.solmere.Solmere.CHARTED, false))
			&& kept(server).stream().noneMatch(k -> k.world() == world && k.owner().equals(player.getStringUUID()));
	}

	// ---------------------------------------------------------------- what the ruler of a hold is asked

	/** What {@code npc} of {@code player}'s own hold can do for them about other worlds. */
	static void options(ServerPlayer player, LivingEntity npc, List<ZFighterNpcs.Option> options) {
		if (WARS.containsKey(player.getUUID())) {
			return;
		}
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.wroth.opt.war", true, () -> {
			List<ZFighterNpcs.Option> worlds = new ArrayList<>();
			for (int world : WORLDS) {
				if (open(player, world)) {
					worlds.add(new ZFighterNpcs.Option(name(world), true, () -> go(player, world, true)));
				}
			}
			ZFighterNpcs.ask(player, npc, Component.translatable("talk.jaymospowers.wroth.which." + npc.getRandom().nextInt(LINES)), worlds);
		}));
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.wroth.opt.cross", true, () -> go(player, SpaceFlight.HOME, false)));
	}

	/** A way opens, and {@code player} is through it: to take {@code world} with some of their hold ({@code war}), or only to be there. */
	static boolean go(ServerPlayer player, int world, boolean war) {
		MinecraftServer server = player.level().getServer();
		ServerLevel to = level(server, world), from = player.level();
		if (to == null || LostWorlds.is(server, world) || WARS.containsKey(player.getUUID()) || !player.isAlive()) {
			return false;
		}
		Vec3 at = arrives(to, player, world);
		WrothHolds.Hold hold = from.dimension() == Wroth.LEVEL ? WrothHolds.of(from, player.getStringUUID()) : null;
		tear(from, player.position());
		player.stopRiding();
		player.teleportTo(to, at.x, at.y, at.z, Set.of(), player.getYRot(), 0.0F, true);
		player.resetFallDistance();
		player.setAttached(WAY, new Way(to.dimension(), BlockPos.containing(at)));
		CLEARED.remove(player.getUUID());
		tear(to, at);
		if (!war) {
			return true;
		}
		War on = new War(player, world, at, server.getTickCount());
		on.gift = GIFTS[Math.floorMod(world, GIFTS.length)];
		if (hold != null && hold.owned(player)) {
			for (WrothHolds.Member member : WrothHolds.muster(from, hold, CREW)) {
				Vec3 beside = around(to, at, 1.5, 4.0);
				PathfinderMob mob = beside == null ? null : WrothHolds.body(to, member, hold.life().side(), hold.rung(member.id()), hold.crew().size(), beside, player.getYRot());
				if (mob == null) {
					WrothHolds.back(member.id());
				} else {
					mob.addTag(TAG);
					on.crew.put(member.id(), mob);
				}
			}
		}
		WARS.put(player.getUUID(), on);
		return true;
	}

	/** Where in {@code to} a way opens for {@code player}: by the town they know there, or its landing ground, or where the world begins. */
	private static Vec3 arrives(ServerLevel to, ServerPlayer player, int world) {
		BlockPos about = world == SpaceFlight.HOME ? player.getAttached(WrothTwin.TWIN) instanceof WrothTwin.Twin twin && twin.state() != WrothTwin.UNMET ? twin.home()
			: Wroth.middle(to.getServer()) : to.getAttachedOrElse(ZFighterSpace.PAD, BlockPos.ZERO);
		for (int i = 0; i < 16; i++) {
			double a = i * 2.4, r = i == 0 ? 6.0 : 6.0 + i * 3.0;
			int x = Mth.floor(about.getX() + Math.cos(a) * r), z = Mth.floor(about.getZ() + Math.sin(a) * r);
			to.getChunk(x >> 4, z >> 4);
			BlockPos spot = about.getY() != 0 ? ground(to, x, about.getY(), z) : null;
			if (spot == null) {
				spot = ZFighterSpace.surface(to, x, z);
			}
			if (spot != null) {
				return Vec3.atBottomCenterOf(spot);
			}
		}
		return Vec3.atBottomCenterOf(about.atY(to.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, about.getX(), about.getZ())));
	}

	/** A place to stand at (x, z) within a few blocks up or down of {@code y}, or null. */
	private static @Nullable BlockPos ground(ServerLevel level, int x, int y, int z) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, y, z);
		for (int up = 8; up >= -12; up--) {
			at.setY(y + up);
			if (level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty()
				&& level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) {
				return at.immutable();
			}
		}
		return null;
	}

	static @Nullable Vec3 around(ServerLevel level, Vec3 at, double least, double most) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 12; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = Mth.lerp(random.nextDouble(), least, most);
			int x = Mth.floor(at.x + Math.cos(a) * r), z = Mth.floor(at.z + Math.sin(a) * r);
			BlockPos spot = level.hasChunk(x >> 4, z >> 4) ? ground(level, x, Mth.floor(at.y), z) : null;
			if (spot != null) {
				return Vec3.atBottomCenterOf(spot);
			}
		}
		return null;
	}

	private static void tear(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, true, false, at.x, at.y + 1.0, at.z, 80, 0.4, 0.9, 0.4, 0.15);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, true, false, at.x, at.y + 1.0, at.z, 30, 0.3, 0.9, 0.3, 0.03);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.7F, 0.6F);
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server) {
		List.copyOf(STALE).forEach(Entity::discard);
		STALE.clear();
		int now = server.getTickCount();
		if (now % 5 == 0) {
			for (War war : List.copyOf(WARS.values())) {
				if (war(server, war, now)) {
					WARS.remove(war.player);
					ends(war);
				}
			}
			for (Served served : List.copyOf(SERVED)) {
				if (serves(server, served, now)) {
					SERVED.remove(served);
				}
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				way(server, player, now);
			}
		}
		if (now % 40 == 0) {
			long time = server.overworld().getGameTime();
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (player.hasAttached(Wroth.OF_IT)) {
					stronger(player);
					owed(server, player, time);
				}
			}
		}
	}

	/** The way {@code player} came by, and whether they've gone back through it. */
	private static void way(MinecraftServer server, ServerPlayer player, int now) {
		Way way = player.getAttached(WAY);
		if (way == null || player.level().dimension() != way.level()) {
			return;
		}
		ServerLevel level = player.level();
		Vec3 at = Vec3.atBottomCenterOf(way.at());
		double far = player.position().distanceTo(at);
		if (far < 64.0) {
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, false, false, at.x, at.y + 1.1, at.z, 6, 0.25, 0.7, 0.25, 0.02);
			level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, false, false, at.x, at.y + 1.1, at.z, 2, 0.2, 0.8, 0.2, 0.005);
			if (now % 80 == 0) {
				level.playSound(null, at.x, at.y, at.z, SoundEvents.PORTAL_AMBIENT, SoundSource.AMBIENT, 0.4F, 0.5F);
			}
		}
		if (far > CLEAR) {
			CLEARED.add(player.getUUID());
		} else if (far < THROUGH && CLEARED.contains(player.getUUID()) && player.isAlive() && !player.isSpectator()) {
			back(server, player);
		}
	}

	/** Back into the Wroth, by their own hold. */
	private static void back(MinecraftServer server, ServerPlayer player) {
		ServerLevel level = Wroth.level(server);
		if (level == null) {
			return;
		}
		WrothHolds.Hold hold = WrothHolds.of(level, player.getStringUUID());
		BlockPos at = hold == null ? Wroth.middle(server) : hold.at();
		level.getChunk(at.getX() >> 4, at.getZ() >> 4);
		int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
		tear(player.level(), player.position());
		player.removeAttached(WAY);
		CLEARED.remove(player.getUUID());
		player.setAttached(Wroth.OF_IT, true);
		player.teleportTo(level, at.getX() + 0.5, y, at.getZ() + 0.5, Set.of(), player.getYRot(), player.getXRot(), true);
		player.resetFallDistance();
		tear(level, player.position());
	}

	// ---------------------------------------------------------------- taking one

	/** A moment of it; true once it's over. */
	private static boolean war(MinecraftServer server, War war, int now) {
		ServerPlayer player = server.getPlayerList().getPlayer(war.player);
		ServerLevel level = level(server, war.world);
		if (level == null || player == null || !player.isAlive() || player.level() != level || player.position().distanceTo(war.at) > RAN || now > war.ends) {
			return true;
		}
		war.foes.removeIf(f -> !f.isAlive() || f.isRemoved());
		war.crew.values().removeIf(Entity::isRemoved);
		if (war.yielded) {
			if (war.champion == null || war.champion.isRemoved()) {
				return true;
			}
			war.champion.getNavigation().stop();
			war.champion.setTarget(null);
			war.champion.getLookControl().setLookAt(player, 30.0F, 30.0F);
			war.champion.setShiftKeyDown(true);
			return false;
		}
		List<LivingEntity> ours = new ArrayList<>(war.crew.values());
		if (!player.isCreative() && !player.isSpectator()) {
			ours.add(player);
		}
		List<LivingEntity> theirs = new ArrayList<>(war.foes);
		if (war.champion != null) {
			if (war.champion.isRemoved()) {
				// (lost to the land, not to them: another stands up)
				war.champion = null;
				war.wave = WAVES.length;
				war.next = now + REST;
			} else {
				theirs.add(war.champion);
			}
		}
		if (theirs.isEmpty() && now >= war.next) {
			comes(level, war, player);
			return false;
		}
		if (theirs.isEmpty()) {
			return false;
		}
		war.next = now + REST;
		float more = stout(war.world);
		List.copyOf(war.crew.values()).forEach(mob -> fight(level, mob, theirs, BLOW * 1.3F, 2));
		List.copyOf(war.foes).forEach(mob -> fight(level, mob, ours, BLOW * more, 2));
		if (war.champion != null && !war.yielded) {
			LivingEntity foe = nearest(war.champion, ours);
			if (foe != null) {
				ZFighterPatrol.champion(level, war.champion, foe, CHAMPION_BLOW * more, war.world == ZFighterSpace.SOLMERE);
			}
		}
		return false;
	}

	private static float stout(int world) {
		return world == SpaceFlight.HOME || world == ZFighterSpace.SOLMERE ? (float) STOUT : 1.0F;
	}

	private static void fight(ServerLevel level, PathfinderMob mob, List<? extends LivingEntity> foes, float blow, int rank) {
		LivingEntity foe = nearest(mob, foes);
		if (foe != null) {
			ZFighterPatrol.brawl(level, mob, foe, blow, rank);
		}
	}

	private static @Nullable LivingEntity nearest(LivingEntity of, List<? extends LivingEntity> from) {
		LivingEntity best = null;
		for (LivingEntity e : from) {
			if (e.isAlive() && e.level() == of.level() && e.distanceTo(of) < SEES && (best == null || e.distanceToSqr(of) < best.distanceToSqr(of))) {
				best = e;
			}
		}
		return best;
	}

	/** The next lot of that world's own. */
	private static void comes(ServerLevel level, War war, ServerPlayer player) {
		boolean last = war.wave >= WAVES.length;
		int many = last ? LAST : WAVES[war.wave];
		float more = stout(war.world);
		for (int i = 0; i < many; i++) {
			PathfinderMob mob = defender(level, war.world, around(level, player.position(), FROM_LEAST, FROM_MOST), level.getRandom().nextBoolean(), "", new CompoundTag());
			if (mob != null) {
				health(mob, HEALTH * more);
				arm(mob, i % 3 == 0 ? Items.IRON_AXE : Items.IRON_SWORD, Items.LEATHER_CHESTPLATE);
				war.foes.add(mob);
			}
		}
		if (last) {
			boolean female = level.getRandom().nextBoolean();
			PathfinderMob mob = defender(level, war.world, around(level, player.position(), FROM_LEAST, FROM_MOST), female, "", new CompoundTag());
			if (mob != null) {
				war.champion = mob;
				war.female = female;
				champion(mob, war.gift, CHAMPION_HEALTH * more);
				say(mob, "champion");
			}
		}
		if (!war.foes.isEmpty() || war.champion != null) {
			war.wave++;
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 24.0F, last ? 0.6F : 0.9F);
		}
	}

	static @Nullable PathfinderMob defender(ServerLevel level, int world, @Nullable Vec3 at, boolean female, String name, CompoundTag look) {
		String blood = world == ZFighterSpace.SOLMERE ? "solmeri" : world == ZFighterSpace.GLACIA ? "frostborn" : "";
		if (at != null && KingdomsCompat.call("WrothFolk", "defender",
			new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class, String.class, CompoundTag.class}, null, level, at,
			level.getRandom().nextFloat() * 360.0F, female, blood, name, look) instanceof PathfinderMob mob) {
			mob.addTag(TAG);
			return mob;
		}
		return null;
	}

	static void champion(PathfinderMob mob, String gift, double health) {
		health(mob, health);
		arm(mob, Items.DIAMOND_SWORD, Items.IRON_CHESTPLATE);
		if (Gifted.giftable().contains(gift)) {
			Gifted.give(mob, gift, Gifted.BOLD, true, true);
		}
	}

	private static void health(PathfinderMob mob, double to) {
		var health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(to);
			mob.setHealth(mob.getMaxHealth());
		}
	}

	private static void arm(PathfinderMob mob, Item weapon, Item chest) {
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
		mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(chest));
		mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		mob.setDropChance(EquipmentSlot.CHEST, 0.0F);
	}

	private static void say(PathfinderMob mob, String what) {
		ZFighterKingdoms.say(mob, Component.translatable("talk.jaymospowers.wroth.world." + what + "." + mob.getRandom().nextInt(LINES)), COLOR, 48.0);
	}

	/** Its champion is beaten, and lives. */
	private static void yields(War war, ServerLevel level) {
		war.yielded = true;
		war.champion.setHealth(1.0F);
		war.champion.setPermanentlyInvulnerable(true);
		war.foes.forEach(f -> {
			level.sendParticles(ParticleTypes.CLOUD, f.getX(), f.getY() + 1.0, f.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
			f.discard();
		});
		war.foes.clear();
		say(war.champion, "yields");
		level.playSound(null, war.champion.getX(), war.champion.getY(), war.champion.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 12.0F, 0.5F);
	}

	private static void died(LivingEntity dead) {
		for (War war : WARS.values()) {
			for (Map.Entry<String, PathfinderMob> one : List.copyOf(war.crew.entrySet())) {
				if (one.getValue() == dead) {
					war.crew.remove(one.getKey());
					WrothHolds.lost(dead.level().getServer(), one.getKey());
				}
			}
		}
		for (Served served : SERVED) {
			if (served.mob() == dead) {
				MinecraftServer server = dead.level().getServer();
				kept(server).stream().filter(k -> k.world() == served.world()).findFirst().ifPresent(k -> keep(server, k.world(), k.bereft()));
			}
		}
	}

	/** Over, one way or another: whoever's left of the crew goes home. */
	private static void ends(War war) {
		war.crew.forEach((id, mob) -> {
			WrothHolds.back(id);
			mob.discard();
		});
		war.foes.forEach(Entity::discard);
		if (war.champion != null) {
			war.champion.discard();
		}
	}

	/** {@code player} talks to one of these. False if {@code npc} isn't one. */
	static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (!npc.entityTags().contains(TAG)) {
			return false;
		}
		War war = WARS.get(player.getUUID());
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		String line = "busy";
		if (war != null && war.champion == npc && war.yielded) {
			MinecraftServer server = player.level().getServer();
			line = "asks";
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.wroth.world.opt.keep", true, () -> keeps(player, war)));
			if (war.world != SpaceFlight.HOME) {
				options.add(ZFighterNpcs.Option.of("talk.jaymospowers.wroth.world.opt.fall", !Incursion.falling(server), () -> falls(player, war)));
			}
		} else if (SERVED.stream().anyMatch(s -> s.mob() == npc && s.player().equals(player.getUUID()))) {
			line = "serves";
		}
		ZFighterNpcs.ask(player, npc, Component.translatable("talk.jaymospowers.wroth.world." + line + "." + npc.getRandom().nextInt(LINES)), options);
		return true;
	}

	/** It's theirs. */
	private static void keeps(ServerPlayer player, War war) {
		if (WARS.get(player.getUUID()) != war || war.champion == null) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		CompoundTag look = KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, war.champion) instanceof CompoundTag tag ? tag : new CompoundTag();
		keep(server, war.world, new Kept(war.world, player.getStringUUID(), war.champion.getName().getString(), war.female, look, war.gift, server.overworld().getGameTime()));
		say(war.champion, "kept");
		WrothHunted.held(player, WrothHunted.KEPT);
		WARS.remove(war.player);
		ends(war);
	}

	/** The Wroth falls on it. */
	private static void falls(ServerPlayer player, War war) {
		MinecraftServer server = player.level().getServer();
		if (WARS.get(player.getUUID()) != war || war.champion == null || war.world == SpaceFlight.HOME || !Incursion.bring(server, war.world)) {
			return;
		}
		server.overworld().setAttached(BROUGHT, player.getStringUUID());
		say(war.champion, "falls");
		WARS.remove(war.player);
		ends(war);
	}

	// ---------------------------------------------------------------- the Wroth has fallen on one

	/** (From {@code incursion.Endings}) what was falling on {@code world} has landed, or ({@code landed} false) hasn't; {@code wroth}: whether it was the Wroth. */
	public static void over(MinecraftServer server, int world, boolean landed, boolean wroth) {
		// (one that wasn't is nobody's doing, and the Wroth may be falling still)
		String by = wroth ? server.overworld().removeAttached(BROUGHT) : null;
		if (!landed) {
			return;
		}
		keep(server, world, null);
		if (by == null) {
			return;
		}
		Map<String, Integer> broken = new HashMap<>(server.overworld().getAttachedOrElse(BROKEN, Map.of()));
		broken.merge(by, 1, Integer::sum);
		server.overworld().setAttached(BROKEN, Map.copyOf(broken));
		if (server.getPlayerList().getPlayer(UUID.fromString(by)) instanceof ServerPlayer player) {
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_ROAR, SoundSource.PLAYERS, 2.0F, 0.5F);
			player.level().sendParticles(ParticleTypes.SCULK_SOUL, player.getX(), player.getY() + 1.0, player.getZ(), 60, 0.5, 1.0, 0.5, 0.05);
			stronger(player);
			WrothHunted.broke(player);
		}
	}

	/** What {@code player} has from the worlds they've destroyed. */
	private static void stronger(ServerPlayer player) {
		int worlds = Math.min(COUNTS, broken(player));
		set(player.getAttribute(Attributes.ATTACK_DAMAGE), worlds * MORE_BLOWS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		set(player.getAttribute(Attributes.MAX_HEALTH), worlds * MORE_HEALTH, AttributeModifier.Operation.ADD_VALUE);
	}

	private static void set(@Nullable AttributeInstance attribute, double amount, AttributeModifier.Operation how) {
		if (attribute == null) {
			return;
		}
		AttributeModifier was = attribute.getModifier(JaymosPowers.id("wroth_broken"));
		if (was != null && was.amount() == amount || was == null && amount == 0.0) {
			return;
		}
		attribute.removeModifier(JaymosPowers.id("wroth_broken"));
		if (amount != 0.0) {
			attribute.addTransientModifier(new AttributeModifier(JaymosPowers.id("wroth_broken"), amount, how));
		}
	}

	// ---------------------------------------------------------------- what a kept world gives

	/** Whether one of {@code player}'s champions could come to them where they are. */
	private static boolean reachable(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && player.level().dimension() != SpaceFlight.DEEP_SPACE && !WARS.containsKey(player.getUUID())
			&& SERVED.stream().noneMatch(s -> s.player().equals(player.getUUID()));
	}

	/** What's owed {@code player} is brought to them. */
	private static void owed(MinecraftServer server, ServerPlayer player, long time) {
		if (!reachable(player)) {
			return;
		}
		for (Kept kept : kept(server)) {
			int times = (int) Math.min(OWED, (time - kept.paid()) / PAYS);
			if (!kept.owner().equals(player.getStringUUID()) || times <= 0) {
				continue;
			}
			// (with its champion dead, one of its own nobody's heard of has to do it)
			PathfinderMob mob = serve(player, kept, STAYS, false);
			if (mob != null) {
				keep(server, kept.world(), kept.paid(time));
				say(mob, "brings");
				for (int i = 0; i < times; i++) {
					tribute(kept.world(), player.getRandom()).forEach(stack -> player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY));
				}
			}
			return;
		}
	}

	/** One time's tribute from {@code world}: what it has, and coin. */
	static List<ItemStack> tribute(int world, RandomSource random) {
		ItemStack own = switch (world) {
			case ZFighterSpace.MOON -> new ItemStack(Items.QUARTZ, 12 + random.nextInt(13));
			case ZFighterSpace.RUSTFALL -> new ItemStack(Items.IRON_INGOT, 12 + random.nextInt(13));
			case ZFighterSpace.GLACIA -> new ItemStack(Items.DIAMOND, 3 + random.nextInt(3));
			case ZFighterSpace.CINDER -> new ItemStack(Items.NETHERITE_SCRAP, 1 + random.nextInt(2));
			case ZFighterSpace.VERDANT -> new ItemStack(Items.GOLDEN_CARROT, 12 + random.nextInt(13));
			case ZFighterSpace.SOLMERE -> new ItemStack(Tinkering.STAR_METAL_INGOT, 1 + random.nextInt(2));
			default -> new ItemStack(Items.GOLD_INGOT, 12 + random.nextInt(13));
		};
		return List.of(own, new ItemStack(Items.EMERALD, 8 + random.nextInt(9)));
	}

	/** {@code player} is struck by {@code by}: one of their champions answers for it. */
	private static void struck(ServerPlayer player, LivingEntity by) {
		MinecraftServer server = player.level().getServer();
		int now = server.getTickCount();
		if (!player.hasAttached(Wroth.OF_IT) || !reachable(player) || now < CALLED.getOrDefault(player.getUUID(), Integer.MIN_VALUE)) {
			return;
		}
		for (Kept kept : kept(server)) {
			if (kept.owner().equals(player.getStringUUID()) && !kept.champion().isEmpty()) {
				PathfinderMob mob = serve(player, kept, HELPS, true);
				if (mob != null) {
					CALLED.put(player.getUUID(), now + AGAIN);
					say(mob, "comes");
				}
				return;
			}
		}
	}

	private static @Nullable PathfinderMob serve(ServerPlayer player, Kept kept, int stays, boolean fights) {
		ServerLevel level = player.level();
		PathfinderMob mob = defender(level, kept.world(), around(level, player.position(), 2.0, 5.0), kept.female(), kept.champion(), kept.look());
		if (mob == null) {
			return null;
		}
		if (!kept.champion().isEmpty()) {
			champion(mob, kept.gift(), CHAMPION_HEALTH * stout(kept.world()));
		}
		SERVED.add(new Served(mob, player.getUUID(), kept.world(), level.getServer().getTickCount() + stays, fights));
		tear(level, mob.position());
		return mob;
	}

	/** A moment of one come to their master; true once they've gone. */
	private static boolean serves(MinecraftServer server, Served served, int now) {
		PathfinderMob mob = served.mob();
		ServerPlayer player = server.getPlayerList().getPlayer(served.player());
		if (!mob.isAlive() || mob.isRemoved()) {
			return true;
		}
		if (now > served.until() || player == null || player.level() != mob.level()) {
			if (mob.level() instanceof ServerLevel level) {
				tear(level, mob.position());
			}
			mob.discard();
			return true;
		}
		LivingEntity foe = served.fights() ? foe(player, mob) : null;
		if (foe != null) {
			ZFighterPatrol.champion((ServerLevel) mob.level(), mob, foe, CHAMPION_BLOW * stout(served.world()), served.world() == ZFighterSpace.SOLMERE);
		} else {
			mob.setTarget(null);
			if (mob.distanceTo(player) > 5.0) {
				mob.getNavigation().moveTo(player, 1.1);
			} else {
				mob.getNavigation().stop();
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			}
		}
		return false;
	}

	/** Whoever's after {@code player}, or struck them last. */
	private static @Nullable LivingEntity foe(ServerPlayer player, PathfinderMob by) {
		LivingEntity last = player.getLastHurtByMob();
		if (last != null && last != by && last.isAlive() && last.level() == by.level() && last.distanceTo(player) < 40.0) {
			return last;
		}
		Predicate<Mob> after = m -> m != by && m.isAlive() && (m.getTarget() == player || m.getTarget() == by);
		return nearest(by, player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(24.0), after));
	}

	/** Which world an operator means by {@code name}. */
	static int byKey(String name) {
		return Arrays.stream(WORLDS).filter(w -> key(w).equals(name)).findFirst().orElse(SpaceFlight.NONE);
	}

	static String key(int world) {
		return world == SpaceFlight.HOME ? "overworld" : ZFighterSpace.DESTS[world].key();
	}
}
