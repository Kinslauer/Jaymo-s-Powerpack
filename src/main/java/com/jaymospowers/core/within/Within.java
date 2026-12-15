package com.jaymospowers.core.within;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Meditate;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.ZFighterSites;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * <b>The Within</b> (Andy's picks, 2026-12-14, step 3 of the Within plan): a white, quiet place inside yourself to train in.
 * It is the old white training world behind the Lookout's door, renamed; its internal id ({@code jaymospowers:time_chamber},
 * {@link ZFighterSites#TIME_CHAMBER}) is kept so saved worlds still find it.
 *
 * <ul>
 * <li><b>Each player has a realm of their own</b>: realm {@code n} is centred at x {@code n * }{@link #SPACING}, z 0, on the
 * white floor at {@link #FLOOR} (the Proving Grounds' and the Pocket's pattern). The number is kept on the player
 * ({@link #REALM}); the first one handed out is realm 0, the old shared hall at the world's middle, so whatever stood there
 * still stands in someone's realm.</li>
 * <li><b>Going within</b>: pick Go within from Utility to sit down and enter, or use the ] wheel while seated (only the
 * meditation picks appear then). It shows only once someone has taught you about the Within ({@link #TAUGHT}): monks and fist teachers do,
 * in Jaymo's Kingdoms (its WithinTalk). Without Kingdoms there is no one to teach it, so everyone knows it.</li>
 * <li><b>Your body stays behind</b>: a stand-in of you, solid with ki and a faint light about it, sits where you sat
 * ({@link Body}). If you are attuned to ki ({@link #attuned}) nothing can hurt it. If you aren't, it can be struck, and
 * monsters nearby will go for it, so sit somewhere safe: <b>a blow on it pulls you straight back out</b>, into your body,
 * and you take that blow yourself (so a killing blow there can still kill you). That is the choice made for a stand-in
 * that is "killed": it never dies on its own, the hit lands on you instead.</li>
 * <li><b>Coming back</b>: meditate in the Within and pick Come back, or use the door in your realm; you wake exactly where
 * you sat ({@link #BACK}), sat down again. Struck down inside the Within you wake in your body instead of dying there.
 * Leaving the game while within puts you back at your body when you return.</li>
 * <li><b>Sparring</b>: meditate near someone who is within (by their stand-in, within {@link #JOIN_RANGE}) and Go within
 * takes you into the realm they are in.</li>
 * <li><b>The door</b> on the Lookout still works: it leads into your own realm, and its twin in your realm leads back to the
 * Lookout (or to your body, if you came by meditating).</li>
 * <li>In each realm stands a <b>weapon rack</b> ({@link #rack}, a plain placeholder for the editor to come) and there is room
 * three pale pads for training dummies ({@link #dummySpot}): use one empty-handed and a dummy stands up on it
 * ({@link WithinDummies}).</li>
 * </ul>
 * Everything kept on the player is in the pack's namespace, so reincarnation (Mortality.wipe) clears it.
 */
public final class Within {
	/** The Within's world (the old internal id, kept so saves load). */
	public static final ResourceKey<Level> LEVEL = ZFighterSites.TIME_CHAMBER;
	/** Realms sit this far apart on x. */
	public static final int SPACING = 512;
	/** The floor you stand on (the flat world's top layer is at y 3). */
	public static final int FLOOR = 4;
	/** How near a stand-in you must sit for Go within to take you into its owner's realm (blocks). */
	public static final double JOIN_RANGE = 8.0;
	/** An unattuned stand-in draws monsters this near that have no target (blocks), checked this often (ticks). */
	static final double LURE_RANGE = 16.0;
	static final int LURE_EVERY = 20;
	/** The stand-in's light: a mote or two this often (ticks), and its colour. */
	static final int AURA_EVERY = 10;
	static final int AURA_COLOR = 0xEAF4FF;
	/** Where the weapon rack stands, from a realm's middle (west of the floor, facing it). */
	static final int RACK_X = -7;
	/** The three dummy spots to come (east of the floor), from a realm's middle: x, z each. */
	static final int[][] DUMMY_SPOTS = {{7, -3}, {7, 0}, {7, 3}};
	/** Tag on every stand-in. */
	static final String TAG = "jaymospowers_within_body";

	/** Where someone went within from, to come back to. */
	public record Back(ResourceKey<Level> dimension, Vec3 pos, float yaw, float pitch) {
		public static final Codec<Back> CODEC = RecordCodecBuilder.create(i -> i.group(
			ResourceKey.codec(Registries.DIMENSION).fieldOf("dimension").forGetter(Back::dimension),
			Vec3.CODEC.fieldOf("pos").forGetter(Back::pos),
			Codec.FLOAT.fieldOf("yaw").forGetter(Back::yaw),
			Codec.FLOAT.fieldOf("pitch").forGetter(Back::pitch)
		).apply(i, Back::new));
	}

	/** Whether someone taught this player about the Within (synced to them, for the ] wheel). */
	public static final AttachmentType<Boolean> TAUGHT = AttachmentRegistry.create(JaymosPowers.id("within_taught"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.targetOnly()));
	/** The player's own realm number, kept for good (till reincarnation). */
	public static final AttachmentType<Integer> REALM = AttachmentRegistry.create(JaymosPowers.id("within_realm"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());
	/** Where the player sat when they went within; there only while they are within by meditating. */
	public static final AttachmentType<Back> BACK = AttachmentRegistry.create(JaymosPowers.id("within_back"),
		builder -> builder.persistent(Back.CODEC).copyOnDeath());
	/** On the overworld: the next realm number to hand out. */
	public static final AttachmentType<Integer> NEXT_REALM = AttachmentRegistry.create(JaymosPowers.id("within_next_realm"),
		builder -> builder.persistent(Codec.INT));

	/** Client to server: a meditation pick on the ] wheel ({@link #GO}, {@link #OUT}, {@link #STAND}). */
	public record Ask(int what) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosPowers.id("within_ask"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = ByteBufCodecs.VAR_INT.map(Ask::new, Ask::what);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	public static final int GO = 0, OUT = 1, STAND = 2;

	/** A stand-in sitting where its owner went within from. */
	record Body(ServerLevel level, UUID entity, Vec3 pos, float yaw, boolean attuned) {
	}

	/** Owner to their stand-in. */
	private static final Map<UUID, Body> BODIES = new HashMap<>();
	/** Owners to wake next tick, and the blow each takes once back (null: none). */
	private static final Map<UUID, Blow> WAKE = new HashMap<>();
	/** Players just woken, to sit down again once they're on the ground. */
	private static final Map<UUID, Integer> RESIT = new HashMap<>();
	/** How many ticks a woken player is given to land and sit again. */
	static final int RESIT_TICKS = 10;

	record Blow(DamageSource source, float amount) {
	}

	/** The mannequin's skin, which only a mannequin's own code may set: read through a subclass that's never made. */
	private abstract static class Profile extends Mannequin {
		private Profile(Level level) {
			super(level);
		}

		static EntityDataAccessor<ResolvableProfile> key() {
			return DATA_PROFILE;
		}
	}

	private Within() {
	}

	public static void init() {
		// first, so a dummy's blow stops you short before being struck down here wakes you in your body
		WithinDummies.init();
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, ctx) -> ask(ctx.player(), payload.what()));
		ServerTickEvents.END_SERVER_TICK.register(Within::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!(entity instanceof Mannequin) || !entity.entityTags().contains(TAG)) {
				return true;
			}
			struck(entity, source, amount);
			return false;
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player && player.level().dimension() == LEVEL && player.hasAttached(BACK)) {
				// struck down in the Within: you wake in your body instead
				player.setHealth(1.0F);
				WAKE.putIfAbsent(player.getUUID(), null);
				return false;
			}
			if (entity instanceof Mannequin && entity.entityTags().contains(TAG)) {
				// (it never takes damage, but nothing that ends it should leave its owner lost)
				UUID owner = ownerOf(entity.getUUID());
				if (owner != null) {
					WAKE.putIfAbsent(owner, null);
				}
			}
			return true;
		});
		// one left over (a crash, or its owner long gone) has no one to stand in for: it goes
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mannequin && entity.entityTags().contains(TAG) && ownerOf(entity.getUUID()) == null) {
				entity.discard();
			}
		});
		// leaving the game while within: the stand-in goes now, and you wake at your body when you come back
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Body body = BODIES.remove(handler.player.getUUID());
			if (body != null) {
				Entity entity = body.level().getEntity(body.entity());
				if (entity != null) {
					entity.discard();
				}
			}
			WAKE.remove(handler.player.getUUID());
			RESIT.remove(handler.player.getUUID());
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (handler.player.hasAttached(BACK)) {
				WAKE.putIfAbsent(handler.player.getUUID(), null);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Body body : BODIES.values()) {
				Entity entity = body.level().getEntity(body.entity());
				if (entity != null) {
					entity.discard();
				}
			}
			BODIES.clear();
			WAKE.clear();
			RESIT.clear();
		});
	}

	// ---------------------------------------------------------------- who may go

	/** Whether {@code player} was taught about the Within (everyone is, without Jaymo's Kingdoms: there's no one to teach it). */
	public static boolean taught(Player player) {
		return !FabricLoader.getInstance().isModLoaded("jaymoskingdoms") || Boolean.TRUE.equals(player.getAttached(TAUGHT));
	}

	/**
	 * (From Jaymo's Kingdoms' WithinTalk) A teacher tells {@code player} about the Within: "taught" the first time,
	 * "known" if they already knew.
	 */
	public static String teach(ServerPlayer player) {
		if (Boolean.TRUE.equals(player.getAttached(TAUGHT))) {
			return "known";
		}
		player.setAttached(TAUGHT, true);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.taught").withStyle(ChatFormatting.AQUA));
		return "taught";
	}

	/** Whether {@code player} is attuned to ki: Jaymo's Kingdoms' ki attunement (the attuned and monks), or a Z Fighter. */
	public static boolean attuned(Player player) {
		if (Powers.has(player, com.jaymospowers.power.zfighter.ZFighterPower.INSTANCE)) {
			return true;
		}
		// (Kingdoms' Disciplines.KI is 1)
		return Boolean.TRUE.equals(KingdomsCompat.call("Disciplines", "attuned", new Class<?>[] {Player.class, int.class}, false, player, 1));
	}

	/** Whether {@code player} is in the Within now. */
	public static boolean inside(Player player) {
		return player.level().dimension() == LEVEL;
	}

	/** Whether {@code player} sits in meditation (not shadowboxing): the ] wheel then shows only meditation picks. */
	public static boolean meditating(Player player) {
		Meditate.State state = Meditate.of(player);
		return state != null && state.kind() == Meditate.MEDITATING;
	}

	private static void ask(ServerPlayer player, int what) {
		switch (what) {
			case GO -> goWithin(player);
			case OUT -> {
				if (inside(player) && !wake(player, null)) {
					// (came in by the Lookout's door) out by it
					ZFighterSites.pass(player, LEVEL);
				}
			}
			case STAND -> Meditate.standUp(player);
			default -> {
			}
		}
	}

	// ---------------------------------------------------------------- the realms

	/** The middle of realm {@code realm}, on its floor. */
	public static BlockPos centre(int realm) {
		return new BlockPos(realm * SPACING, FLOOR, 0);
	}

	/** Which realm a spot in the Within belongs to (the nearest). */
	public static int realmAt(BlockPos pos) {
		return Math.floorDiv(pos.getX() + SPACING / 2, SPACING);
	}

	/** The middle of the realm {@code pos} is in: what the story walls inside the Within are placed from. */
	public static BlockPos centreOf(BlockPos pos) {
		return centre(realmAt(pos));
	}

	/** The player's own realm number, handed out the first time. */
	public static int realm(ServerPlayer player) {
		Integer realm = player.getAttached(REALM);
		if (realm == null) {
			ServerLevel overworld = player.level().getServer().overworld();
			realm = overworld.getAttachedOrElse(NEXT_REALM, 0);
			overworld.setAttached(NEXT_REALM, realm + 1);
			player.setAttached(REALM, realm);
		}
		return realm;
	}

	/** The foot of the weapon rack in realm {@code realm} (its middle post). */
	public static BlockPos rack(int realm) {
		return centre(realm).offset(RACK_X, 0, 0);
	}

	/** Where training dummy {@code i} (0 to 2) stands in realm {@code realm}; its pad is the block below ({@link WithinDummies}). */
	public static BlockPos dummySpot(int realm, int i) {
		int[] at = DUMMY_SPOTS[Math.floorMod(i, DUMMY_SPOTS.length)];
		return centre(realm).offset(at[0], 0, at[1]);
	}

	/**
	 * Builds what's missing of realm {@code realm}: the pale floor with the door and its lantern and basin (as the old hall
	 * was), the weapon rack and the dummies' pads. Each part is looked for first, so an old hall keeps what it has.
	 */
	public static void build(ServerLevel within, int realm) {
		BlockPos c = centre(realm);
		within.getChunk(c.getX() >> 4, c.getZ() >> 4);
		if (!within.getBlockState(c).is(ZFighterSites.CHAMBER_DOOR)) {
			for (int dx = -4; dx <= 4; dx++) {
				for (int dz = -4; dz <= 4; dz++) {
					set(within, c.offset(dx, -1, dz), Blocks.QUARTZ_BRICKS.defaultBlockState());
				}
			}
			for (int up = 0; up < 2; up++) {
				set(within, c.above(up), ZFighterSites.CHAMBER_DOOR.defaultBlockState());
			}
			set(within, c.offset(-3, 0, -3), Blocks.LANTERN.defaultBlockState());
			set(within, c.offset(3, 0, -3), Blocks.WATER_CAULDRON.defaultBlockState());
		}
		BlockPos rack = rack(realm);
		if (!within.getBlockState(rack.above(2)).is(Blocks.DARK_OAK_SLAB)) {
			// a plain rack of dark wood (a stand-in itself, till the editor gives it its use): two posts, a rail and a shelf
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos foot = rack.offset(0, 0, dz);
				boolean post = dz != 0;
				set(within, foot, post ? Blocks.DARK_OAK_FENCE.defaultBlockState() : Blocks.DARK_OAK_TRAPDOOR.defaultBlockState());
				set(within, foot.above(), post ? Blocks.DARK_OAK_FENCE.defaultBlockState() : Blocks.AIR.defaultBlockState());
				set(within, foot.above(2), Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
			}
		}
		WithinDummies.build(within, realm);
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS);
	}

	/**
	 * Builds realm {@code realm} if need be and takes {@code player} into it (a visitor stands a little aside); returns where
	 * they stand. The Lookout's door comes in here too ({@link ZFighterSites#pass}).
	 */
	public static Vec3 arrive(ServerPlayer player, ServerLevel within, int realm, boolean visitor) {
		build(within, realm);
		BlockPos c = centre(realm);
		Vec3 at = new Vec3(c.getX() + (visitor ? 2.5 : 0.5), FLOOR, c.getZ() + 2.5);
		if (player.isPassenger()) {
			player.stopRiding();
		}
		player.teleportTo(within, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), true);
		return at;
	}

	// ---------------------------------------------------------------- going within

	/** Go within from the ] wheel: a stand-in sits down where you were, and you are in a realm. */
	static void goWithin(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || inside(player) || !taught(player)
			|| BODIES.containsKey(player.getUUID())) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		ServerLevel within = server.getLevel(LEVEL);
		// Utility can start a ground sit. Keep the same safety checks as sitting by hand.
		if (within == null || !meditating(player) && !Meditate.sitHere(player)) {
			return;
		}
		ServerLevel from = player.level();
		// sat near someone who is within: into the realm they're in, to spar
		ServerPlayer host = hostNear(player);
		int realm = host != null ? realmAt(host.blockPosition()) : realm(player);
		Meditate.State sat = Meditate.of(player);
		Vec3 seat = player.position();
		float yaw = player.getYRot();
		player.setAttached(BACK, new Back(from.dimension(), seat, yaw, player.getXRot()));
		boolean attuned = attuned(player);
		Mannequin body = standIn(player, from, seat, yaw, sat);
		if (body != null) {
			BODIES.put(player.getUUID(), new Body(from, body.getUUID(), seat, yaw, attuned));
			if (!from.addFreshEntity(body)) {
				BODIES.remove(player.getUUID());
			} else if (!attuned) {
				lure(from, body, player);
			}
		}
		// (Kingdoms) one nearby who doesn't hold with it says so, under their breath
		KingdomsCompat.call("WithinTalk", "mutter", new Class<?>[] {ServerPlayer.class}, null, player);
		solidify(from, seat);
		Meditate.standUp(player);
		Vec3 at = arrive(player, within, realm, host != null);
		within.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.8F, 1.2F);
		player.sendOverlayMessage(Component.translatable(host != null ? "message.jaymospowers.within.join" : "message.jaymospowers.within.enter",
			host != null ? host.getDisplayName() : Component.empty()).withStyle(ChatFormatting.AQUA));
		if (!attuned) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.within.body_open").withStyle(ChatFormatting.GRAY));
		}
	}

	/** Someone within whose stand-in sits within {@link #JOIN_RANGE} of {@code player}, the nearest; or null. */
	private static @Nullable ServerPlayer hostNear(ServerPlayer player) {
		ServerPlayer best = null;
		double bestDistance = JOIN_RANGE * JOIN_RANGE;
		for (Map.Entry<UUID, Body> e : BODIES.entrySet()) {
			Body body = e.getValue();
			if (body.level() != player.level() || e.getKey().equals(player.getUUID())) {
				continue;
			}
			double d = body.pos().distanceToSqr(player.position());
			ServerPlayer owner = player.level().getServer().getPlayerList().getPlayer(e.getKey());
			if (d <= bestDistance && owner != null && inside(owner)) {
				best = owner;
				bestDistance = d;
			}
		}
		return best;
	}

	/** The stand-in: a mannequin in the player's skin, sat as they sat, named for them. Not yet added to the world. */
	private static @Nullable Mannequin standIn(ServerPlayer player, ServerLevel level, Vec3 at, float yaw, Meditate.@Nullable State sat) {
		Mannequin body = EntityTypes.MANNEQUIN.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (body == null) {
			return null;
		}
		body.getEntityData().set(Profile.key(), ResolvableProfile.createResolved(player.getGameProfile()));
		body.addTag(TAG);
		body.setCustomName(Component.translatable("entity.jaymospowers.within_body", player.getDisplayName()));
		body.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		body.setYHeadRot(player.getYHeadRot());
		body.setYBodyRot(player.yBodyRot);
		// sat as they sat (MeditatePose draws any figure that carries it), settled from the first moment
		long settled = level.getGameTime() - Meditate.SETTLE;
		body.setAttached(Meditate.STATE, new Meditate.State(Math.min(settled, sat != null ? sat.since() : settled), Meditate.MEDITATING, 0,
			sat != null ? sat.pose() : 0, sat != null ? sat.seatYaw() : Float.NaN));
		return body;
	}

	/** The body solidifying in ki: light gathering round it from below, and a low ring. */
	private static void solidify(ServerLevel level, Vec3 at) {
		level.sendParticles(MagicFx.mote(AURA_COLOR, 1.0F), at.x, at.y + 0.6, at.z, 18, 0.35, 0.5, 0.35, 0.02);
		level.sendParticles(MagicFx.LIGHT, at.x, at.y + 1.0, at.z, 6, 0.3, 0.4, 0.3, 0.01);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.35F, 1.6F);
	}

	/** Monsters near an unattuned stand-in, with nothing else in mind, go for it ({@link #LURE_RANGE}). */
	private static void lure(ServerLevel level, Mannequin body, @Nullable ServerPlayer owner) {
		for (Mob mob : level.getEntitiesOfClass(Monster.class, new AABB(body.position(), body.position()).inflate(LURE_RANGE),
			m -> m.isAlive() && (m.getTarget() == null || m.getTarget() == owner) && m.hasLineOfSight(body))) {
			mob.setTarget(body);
		}
	}

	private static @Nullable UUID ownerOf(UUID entity) {
		for (Map.Entry<UUID, Body> e : BODIES.entrySet()) {
			if (e.getValue().entity().equals(entity)) {
				return e.getKey();
			}
		}
		return null;
	}

	/** A blow on a stand-in: nothing if its owner is attuned; else they are pulled back into their body and take it. */
	private static void struck(Entity body, DamageSource source, float amount) {
		UUID owner = ownerOf(body.getUUID());
		if (owner == null) {
			// a leftover nobody stands behind
			body.discard();
			return;
		}
		Body held = BODIES.get(owner);
		ServerPlayer player = body.level().getServer().getPlayerList().getPlayer(owner);
		if (held == null || held.attuned() || player != null && attuned(player) || amount <= 0.0F) {
			return;
		}
		WAKE.put(owner, new Blow(source, amount));
	}

	// ---------------------------------------------------------------- coming back

	/**
	 * Back into the body: {@code player} wakes where they sat, the stand-in gone; with {@code blow}, they take it then. False if
	 * they weren't within by meditating (nothing to come back to).
	 */
	static boolean wake(ServerPlayer player, @Nullable Blow blow) {
		Back back = player.getAttached(BACK);
		Body body = BODIES.remove(player.getUUID());
		if (body != null) {
			Entity entity = body.level().getEntity(body.entity());
			if (entity != null) {
				entity.discard();
			}
		}
		if (back == null) {
			return false;
		}
		player.removeAttached(BACK);
		MinecraftServer server = player.level().getServer();
		ServerLevel to = server.getLevel(back.dimension());
		Vec3 at;
		float yaw = back.yaw();
		float pitch = back.pitch();
		if (to == null || to.dimension() == LEVEL) {
			to = server.overworld();
			at = Vec3.atBottomCenterOf(to.getRespawnData().pos());
		} else {
			at = back.pos();
		}
		if (player.isPassenger()) {
			player.stopRiding();
		}
		if (inside(player)) {
			player.level().sendParticles(MagicFx.mote(AURA_COLOR, 0.8F), player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.3, 0.6, 0.3, 0.02);
		}
		player.teleportTo(to, at.x, at.y, at.z, Set.of(), yaw, pitch, true);
		player.resetFallDistance();
		to.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 0.8F);
		if (blow != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.struck").withStyle(ChatFormatting.RED));
			player.hurtServer(to, blow.source(), blow.amount());
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.within.back").withStyle(ChatFormatting.AQUA));
			RESIT.put(player.getUUID(), RESIT_TICKS);
		}
		return true;
	}

	/** Back into the body from the Within (its door): true if {@code player} was within by meditating and is back now. */
	public static boolean comeBack(ServerPlayer player) {
		return wake(player, null);
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		if (!WAKE.isEmpty()) {
			Map<UUID, Blow> due = new HashMap<>(WAKE);
			WAKE.clear();
			for (Map.Entry<UUID, Blow> e : due.entrySet()) {
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				if (player != null) {
					wake(player, e.getValue());
				}
			}
		}
		if (!RESIT.isEmpty()) {
			for (Iterator<Map.Entry<UUID, Integer>> it = RESIT.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Integer> e = it.next();
				ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
				int left = e.getValue() - 1;
				if (player == null || left <= 0 || Meditate.sitHere(player)) {
					it.remove();
				} else {
					e.setValue(left);
				}
			}
		}
		if (BODIES.isEmpty() || server.getTickCount() % AURA_EVERY != 0) {
			return;
		}
		boolean lure = server.getTickCount() % LURE_EVERY == 0;
		List<UUID> gone = new ArrayList<>();
		for (Map.Entry<UUID, Body> e : BODIES.entrySet()) {
			Body body = e.getValue();
			ServerPlayer owner = server.getPlayerList().getPlayer(e.getKey());
			if (owner == null || !owner.hasAttached(BACK) || !inside(owner)) {
				// out by some other way (a death and a respawn, a command): nothing left to come back to
				gone.add(e.getKey());
				continue;
			}
			if (!(body.level().getEntity(body.entity()) instanceof Mannequin standIn)) {
				// (its chunk is asleep, nobody near: it waits there)
				continue;
			}
			if (standIn.position().distanceToSqr(body.pos()) > 0.01) {
				// pushed: it doesn't budge
				standIn.snapTo(body.pos().x, body.pos().y, body.pos().z, body.yaw(), 0.0F);
				standIn.setDeltaMovement(Vec3.ZERO);
			}
			body.level().sendParticles(MagicFx.mote(AURA_COLOR, 0.6F), body.pos().x, body.pos().y + 0.8, body.pos().z, 1, 0.3, 0.4, 0.3, 0.01);
			if (lure && !body.attuned()) {
				lure(body.level(), standIn, owner);
			}
		}
		for (UUID id : gone) {
			Body body = BODIES.remove(id);
			Entity entity = body == null ? null : body.level().getEntity(body.entity());
			if (entity != null) {
				entity.discard();
			}
			ServerPlayer owner = server.getPlayerList().getPlayer(id);
			if (owner != null && !inside(owner)) {
				owner.removeAttached(BACK);
			}
		}
	}
}
