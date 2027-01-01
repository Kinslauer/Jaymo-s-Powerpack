package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.tinkering.Tinkering;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The great gun (Andy's pick: "a great gun stands at the planet's camp or a kingdom's seat. Anyone can load it with star
 * metal, each shot pushes the world back, and the raiders go for it"). While a world is falling one stands by the landing
 * ground of the planet under it, or by the kingdom's seat nearest you on the Overworld. It fires by itself as long as there's
 * star metal in it. The raiders ({@link Raids}) and their bombs wear it down, and iron mends it. Afterwards it's left standing,
 * for next time.
 */
public final class StarGun {
	// ---- tuning ----
	/** What one shot of star metal pushes ({@link Blows#PUSH} is the whole way, for one player), and how often it fires (ticks). */
	private static final float SHOT = 240.0F;
	private static final int FIRES_EVERY = 100;
	/** The one great shot two old friends can get out of it, and how often it fires for the rest of a fall with only one of them left ({@link #great}, {@link #slowed}). */
	private static final float GREAT = 750.0F;
	private static final int SLOW_EVERY = 200;
	/** How much star metal it holds. */
	static final int HOLDS = 16;
	/** Its hull, what one iron ingot mends of it, what a raider at it does to it a second, and the most a bomb does. */
	static final float WHOLE = 100.0F;
	private static final float MENDS = 10.0F, RAIDER = 1.5F, BOMB = 12.0F;
	private static final double RAIDER_REACH = 3.5, BOMB_REACH = 6.0;
	/** Raiders this near go for it unless somebody is this near them. */
	private static final double DRAWS = 72.0, FOE_NEAR = 10.0;
	/** Set up this far from the seat or the landing ground, once somebody is this near that, and never this near anyone. */
	private static final int SET_LEAST = 12, SET_MOST = 30;
	private static final double SET_WITHIN = 96.0, SET_UNSEEN = 14.0;
	/** How far off a kingdom's seat may be to have it. */
	private static final double SEAT_WITHIN = 160.0;
	/** How far up its shot is drawn (blocks). */
	private static final int STREAK = 60, FLASH = 0xFFBA92E8;

	/** One world's gun: where it stands, how much star metal is in it, its hull, who loaded it last, whether it's slow for want of hands, how
	 * far it has thrown the one that's falling back (blocks), and whether it's been blown up for the rest of this fall ({@link Charge}). */
	record Gun(BlockPos at, int loaded, float hull, Optional<UUID> by, boolean slow, double bought, boolean lost) {
		static final Codec<Gun> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("at").forGetter(Gun::at),
			Codec.INT.optionalFieldOf("loaded", 0).forGetter(Gun::loaded),
			Codec.FLOAT.optionalFieldOf("hull", WHOLE).forGetter(Gun::hull),
			UUIDUtil.CODEC.optionalFieldOf("by").forGetter(Gun::by),
			Codec.BOOL.optionalFieldOf("slow", false).forGetter(Gun::slow),
			Codec.DOUBLE.optionalFieldOf("bought", 0.0).forGetter(Gun::bought),
			Codec.BOOL.optionalFieldOf("lost", false).forGetter(Gun::lost)).apply(i, Gun::new));

		Gun(BlockPos at, int loaded, float hull, Optional<UUID> by, boolean slow) {
			this(at, loaded, hull, by, slow, 0.0, false);
		}

		Gun hurt(float by) {
			return new Gun(this.at, this.loaded, Math.clamp(this.hull - by, 0.0F, WHOLE), this.by, this.slow, this.bought, this.lost);
		}

		Gun load(int more, UUID who) {
			return new Gun(this.at, this.loaded + more, this.hull, Optional.of(who), this.slow, this.bought, this.lost);
		}

		Gun shot() {
			return new Gun(this.at, this.loaded - 1, this.hull, this.by, this.slow, this.bought, this.lost);
		}

		Gun buys(double more) {
			return new Gun(this.at, this.loaded, this.hull, this.by, this.slow, this.bought + Math.max(0.0, more), this.lost);
		}

		boolean fires() {
			return this.loaded > 0 && this.hull > 0.0F;
		}
	}

	/** Every world's gun, by the world. */
	public static final AttachmentType<Map<String, Gun>> GUNS = AttachmentRegistry.create(JaymosPowers.id("incursion_star_guns"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Gun.CODEC)));

	static Block BLOCK;

	private StarGun() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("star_gun"));
		BLOCK = Registry.register(BuiltInRegistries.BLOCK, key, new StarGunBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(20.0F, 3600000.0F)
			.noOcclusion().lightLevel(s -> s.getValue(StarGunBlock.ARMED) ? 9 : 0).noLootTable().sound(SoundType.NETHERITE_BLOCK).setId(key)));
	}

	// ---------------------------------------------------------------- kept

	static @Nullable Gun of(MinecraftServer server, int world) {
		return server.overworld().getAttachedOrElse(GUNS, Map.of()).get(Integer.toString(world));
	}

	static void set(MinecraftServer server, int world, @Nullable Gun gun) {
		Map<String, Gun> guns = new HashMap<>(server.overworld().getAttachedOrElse(GUNS, Map.of()));
		if (gun == null) {
			guns.remove(Integer.toString(world));
		} else {
			guns.put(Integer.toString(world), gun);
		}
		server.overworld().setAttached(GUNS, Map.copyOf(guns));
	}

	/** The gun a raid may go for within {@code reach} of {@code from}, on the world being fallen on. */
	static @Nullable BlockPos near(ServerLevel level, Vec3 from, double reach) {
		MinecraftServer server = level.getServer();
		Incursion.State state = Incursion.on(level);
		Gun gun = state.on() ? of(server, state.target()) : null;
		return gun != null && gun.hull() > 0.0F && Vec3.atCenterOf(gun.at()).distanceTo(from) < reach ? gun.at() : null;
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server, Incursion.State state) {
		int now = server.getTickCount();
		if (now % 20 != 0) {
			return;
		}
		ServerLevel level = Incursion.level(server, state.target());
		if (level == null || level.players().isEmpty()) {
			return;
		}
		Gun gun = of(server, state.target());
		if (gun == null) {
			if (now % 40 == 0) {
				setUp(server, level, state.target());
			}
			return;
		}
		if (gun.lost() || !level.isLoaded(gun.at())) {
			return;
		}
		BlockState there = level.getBlockState(gun.at());
		if (!there.is(BLOCK)) {
			// taken down since the last time: another is set up
			set(server, state.target(), null);
			return;
		}
		arm(level, gun.at(), there, true);
		raiders(server, level, state.target(), gun);
		gun = of(server, state.target());
		if (gun != null && gun.fires() && now % (gun.slow() ? SLOW_EVERY : FIRES_EVERY) == 0) {
			fire(server, level, state, gun);
		}
	}

	/** Nothing is falling on {@code world} any more. */
	static void rest(MinecraftServer server, int world) {
		ServerLevel level = Incursion.level(server, world);
		Gun gun = of(server, world);
		if (gun != null && gun.lost()) {
			// (the next one that falls has another set up)
			set(server, world, null);
			return;
		}
		if (gun != null && (gun.slow() || gun.bought() > 0.0)) {
			gun = new Gun(gun.at(), gun.loaded(), gun.hull(), gun.by(), false);
			set(server, world, gun);
		}
		if (level != null && gun != null && level.isLoaded(gun.at()) && level.getBlockState(gun.at()).is(BLOCK)) {
			arm(level, gun.at(), level.getBlockState(gun.at()), false);
			Lifts.leave(level, gun.at());
		}
	}

	private static void arm(ServerLevel level, BlockPos at, BlockState state, boolean armed) {
		if (state.getValue(StarGunBlock.ARMED) != armed) {
			level.setBlockAndUpdate(at, state.setValue(StarGunBlock.ARMED, armed));
			level.playSound(null, at, armed ? SoundEvents.BEACON_ACTIVATE : SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 3.0F, 0.6F);
		}
	}

	/** Stands one up by the seat or the landing ground, where nobody is looking right at it. */
	private static void setUp(MinecraftServer server, ServerLevel level, int world) {
		RandomSource random = level.getRandom();
		for (ServerPlayer player : List.copyOf(level.players())) {
			BlockPos middle = world == SpaceFlight.HOME ? ZFighterKingdoms.nearestSeat(level, player.blockPosition(), SEAT_WITHIN) : level.getAttached(ZFighterSpace.PAD);
			if (middle == null || Math.hypot(player.getX() - middle.getX(), player.getZ() - middle.getZ()) > SET_WITHIN) {
				continue;
			}
			double a = random.nextDouble() * Math.PI * 2.0, r = SET_LEAST + random.nextDouble() * (SET_MOST - SET_LEAST);
			BlockPos at = ZFighterSpace.surface(level, (int)Math.round(middle.getX() + Math.cos(a) * r), (int)Math.round(middle.getZ() + Math.sin(a) * r));
			if (at == null || !level.canSeeSky(at) || level.getNearestPlayer(at.getX(), at.getY(), at.getZ(), SET_UNSEEN, false) != null || !clear(level, at)) {
				continue;
			}
			for (int x = -1; x <= 1; x++) {
				for (int z = -1; z <= 1; z++) {
					level.setBlockAndUpdate(at.offset(x, -1, z), (x == 0 && z == 0 ? Blocks.IRON_BLOCK : Blocks.POLISHED_DEEPSLATE).defaultBlockState());
				}
			}
			level.setBlockAndUpdate(at, BLOCK.defaultBlockState().setValue(StarGunBlock.ARMED, true));
			set(server, world, new Gun(at, 0, WHOLE, Optional.empty(), false));
			return;
		}
	}

	/** Whether there's nothing but air and grass on the three by three it needs, and plain ground (nobody's floor) under it. */
	private static boolean clear(ServerLevel level, BlockPos at) {
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 2, 1))) {
			if (!level.getBlockState(pos).canBeReplaced()) {
				return false;
			}
		}
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, -1, 1))) {
			if (level.getBlockEntity(pos) != null) {
				return false;
			}
		}
		return true;
	}

	// ---------------------------------------------------------------- the last hour (Jaymo's Kingdoms' LastHour, by name)

	/** Where the Overworld's gun stands while a world is falling on it, and how near that is (0 as it first shows, 1 as they touch); null with none standing. */
	public static double @Nullable [] hour(MinecraftServer server) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		Gun gun = state.on() ? of(server, state.target()) : null;
		return gun == null || gun.hull() <= 0.0F ? null : new double[] {gun.at().getX(), gun.at().getY(), gun.at().getZ(), state.near()};
	}

	/** One great shot out of the Overworld's, with nothing loaded: far more than a shot of star metal, laid to {@code by}. */
	public static void great(MinecraftServer server, @Nullable ServerPlayer by) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		ServerLevel level = state.on() ? Incursion.level(server, state.target()) : null;
		Gun gun = level == null ? null : of(server, state.target());
		if (gun == null || gun.hull() <= 0.0F) {
			return;
		}
		if (level.isLoaded(gun.at())) {
			Vec3 from = streak(level, state, gun, 6, 2.0F);
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, from.x, from.y, from.z, 1, 0.0, 0.0, 0.0, 0.0);
			level.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 8.0F, 0.5F);
		}
		pushes(server, state.target(), by, GREAT);
	}

	/** One more piece of star metal in the Overworld's, put there by somebody other than a player but laid to {@code by}. False if it's full, broken, or there's none. */
	public static boolean fed(MinecraftServer server, @Nullable ServerPlayer by) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		Gun gun = state.on() ? of(server, state.target()) : null;
		if (gun == null || gun.hull() <= 0.0F || gun.loaded() >= HOLDS) {
			return false;
		}
		set(server, state.target(), new Gun(gun.at(), gun.loaded() + 1, gun.hull(), by == null ? gun.by() : Optional.of(by.getUUID()), gun.slow(), gun.bought(), gun.lost()));
		sounds(server, state.target(), gun.at(), SoundEvents.IRON_TRAPDOOR_CLOSE, 0.7F);
		return true;
	}

	/** Somebody other than a player mends the Overworld's by {@code hull} (broken or not). False if it's whole, blown up, or there's none. */
	public static boolean mended(MinecraftServer server, float hull) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		Gun gun = state.on() ? of(server, state.target()) : null;
		if (gun == null || gun.lost() || gun.hull() >= WHOLE) {
			return false;
		}
		set(server, state.target(), gun.hurt(-hull));
		sounds(server, state.target(), gun.at(), SoundEvents.ANVIL_USE, 1.3F);
		return true;
	}

	/** Where the Overworld's stands while a world is falling on it, broken or not; null with none, or once it's blown up. */
	public static double @Nullable [] stands(MinecraftServer server) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		Gun gun = state.on() ? of(server, state.target()) : null;
		return gun == null || gun.lost() ? null : new double[] {gun.at().getX(), gun.at().getY(), gun.at().getZ()};
	}

	private static void sounds(MinecraftServer server, int world, BlockPos at, net.minecraft.sounds.SoundEvent sound, float pitch) {
		ServerLevel level = Incursion.level(server, world);
		if (level != null && level.isLoaded(at)) {
			level.playSound(null, at, sound, SoundSource.BLOCKS, 0.8F, pitch);
		}
	}

	/** One of the two who work it is dead: slower for the rest of this fall. */
	public static void slowed(MinecraftServer server) {
		Incursion.State state = Incursion.state(server, SpaceFlight.HOME);
		Gun gun = state.on() ? of(server, state.target()) : null;
		if (gun != null) {
			set(server, state.target(), new Gun(gun.at(), gun.loaded(), gun.hull(), gun.by(), true, gun.bought(), gun.lost()));
		}
	}

	private static void fire(MinecraftServer server, ServerLevel level, Incursion.State state, Gun gun) {
		set(server, state.target(), gun.shot());
		streak(level, state, gun, 2, 1.3F);
		pushes(server, state.target(), gun.by().map(id -> server.getPlayerList().getPlayer(id)).orElse(null), SHOT);
	}

	/** One shot's worth at the one falling on {@code world}, and how far back that threw it is remembered. */
	static void pushes(MinecraftServer server, int world, @Nullable ServerPlayer by, float weight) {
		double before = Incursion.state(server, world).gap();
		Blows.push(server, world, by, weight);
		Incursion.State now = Incursion.state(server, world);
		Gun gun = of(server, world);
		if (now.on() && gun != null) {
			set(server, world, gun.buys(now.gap() - before));
		}
	}

	/** {@code world}'s gun is blown up, and none is set up again till this one's over. Returns how far it had thrown it back (blocks). */
	static double lost(MinecraftServer server, int world) {
		Gun gun = of(server, world);
		if (gun == null || gun.lost()) {
			return 0.0;
		}
		set(server, world, new Gun(gun.at(), 0, 0.0F, gun.by(), gun.slow(), 0.0, true));
		ServerLevel level = Incursion.level(server, world);
		if (level != null && level.isLoaded(gun.at()) && level.getBlockState(gun.at()).is(BLOCK)) {
			level.removeBlock(gun.at(), false);
			Lifts.leave(level, gun.at());
			for (ServerPlayer player : level.players()) {
				if (player.position().distanceTo(Vec3.atCenterOf(gun.at())) < DRAWS) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.star_gun.lost"));
				}
			}
		}
		return gun.bought();
	}

	/** Its shot, drawn up the sky {@code thick} sparks to the block. Returns its mouth. */
	private static Vec3 streak(ServerLevel level, Incursion.State state, Gun gun, int thick, float pitch) {
		Vec3 from = Vec3.atBottomCenterOf(gun.at()).add(0.0, 2.0, 0.0), way = Incursion.sky(state);
		for (int i = 0; i < STREAK; i++) {
			Vec3 at = from.add(way.scale(i));
			level.sendParticles(i % 4 == 0 ? ParticleTypes.ELECTRIC_SPARK : ParticleTypes.END_ROD, true, false, at.x, at.y, at.z, thick, 0.04 * thick, 0.04 * thick, 0.04 * thick, 0.0);
		}
		level.sendParticles(ColorParticleOption.create(ParticleTypes.FLASH, FLASH), true, false, from.x, from.y, from.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.BLOCKS, 6.0F, pitch);
		return from;
	}

	// ---------------------------------------------------------------- what's done to it

	/** The raiders round it go for it, and those at it wear it down. */
	private static void raiders(MinecraftServer server, ServerLevel level, int world, Gun gun) {
		if (gun.hull() <= 0.0F) {
			return;
		}
		Vec3 middle = Vec3.atCenterOf(gun.at());
		int at = 0;
		for (Mob raider : level.getEntitiesOfClass(Mob.class, new AABB(gun.at()).inflate(DRAWS), e -> e.isAlive() && e.entityTags().contains(Raids.TAG))) {
			LivingEntity foe = raider.getTarget();
			if (foe != null && foe.isAlive() && foe.distanceTo(raider) < FOE_NEAR) {
				continue;
			}
			if (raider.position().distanceTo(middle) < RAIDER_REACH) {
				raider.getLookControl().setLookAt(middle);
				at++;
			} else {
				raider.setTarget(null);
				raider.getNavigation().moveTo(middle.x, gun.at().getY(), middle.z, 1.1);
			}
		}
		if (at > 0) {
			level.playSound(null, gun.at(), SoundEvents.ANVIL_LAND, SoundSource.HOSTILE, 1.0F, 1.6F);
			hurt(server, level, world, gun, RAIDER * at);
		}
	}

	/** A bomb went off at {@code at}. */
	static void shaken(ServerLevel level, Vec3 at) {
		BlockPos gun = near(level, at, BOMB_REACH);
		if (gun != null) {
			int world = Incursion.on(level).target();
			double off = Vec3.atCenterOf(gun).distanceTo(at) / BOMB_REACH;
			hurt(level.getServer(), level, world, of(level.getServer(), world), BOMB * (float)(1.0 - off));
		}
	}

	private static void hurt(MinecraftServer server, ServerLevel level, int world, Gun gun, float by) {
		Gun now = gun.hurt(by);
		set(server, world, now);
		if (now.hull() <= 0.0F) {
			Vec3 at = Vec3.atCenterOf(gun.at());
			level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, true, false, at.x, at.y + 1.0, at.z, 1, 0.0, 0.0, 0.0, 0.0);
			level.playSound(null, gun.at(), SoundEvents.ITEM_BREAK.value(), SoundSource.BLOCKS, 4.0F, 0.5F);
			for (ServerPlayer player : level.players()) {
				if (player.position().distanceTo(at) < DRAWS) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.star_gun.broken"));
				}
			}
		}
	}

	/** {@code player} puts star metal in it, mends it with iron, or looks it over. */
	static void touched(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		Incursion.State state = Incursion.on(level);
		Gun gun = state.on() ? of(server, state.target()) : null;
		if (gun == null || !gun.at().equals(pos)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.star_gun.quiet"));
			return;
		}
		ItemStack hand = player.getMainHandItem();
		if (hand.is(Tinkering.STAR_METAL_INGOT) && gun.loaded() < HOLDS) {
			int in = Math.min(HOLDS - gun.loaded(), player.isSecondaryUseActive() ? hand.getCount() : 1);
			gun = gun.load(in, player.getUUID());
			hand.consume(in, player);
			level.playSound(null, pos, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.7F);
		} else if (hand.is(Items.IRON_INGOT) && gun.hull() < WHOLE) {
			gun = gun.hurt(-MENDS);
			hand.consume(1, player);
			level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.7F, 1.3F);
		}
		set(server, state.target(), gun);
		player.sendOverlayMessage(Component.translatable(gun.hull() <= 0.0F ? "message.jaymospowers.star_gun.mend" : gun.loaded() == 0 ? "message.jaymospowers.star_gun.empty"
			: "message.jaymospowers.star_gun.loaded", gun.loaded(), HOLDS, Math.round(gun.hull())));
	}
}
