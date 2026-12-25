package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Echoes (Andy's pick B1, after Crimson Desert's lantern visions): what happened in a place, played again as grey figures
 * only the one holding the light can see. Only a soul fire lantern brings them out (Andy). Held in hand near one, its flame
 * flickers; crouch and hold use for about three seconds and the echo plays. An echo is never proof (Andy): it is shown to
 * you alone, nobody else sees it and no law hears of it; what it showed goes in the journal's Secrets page.
 * <ul>
 * <li><b>Real echoes</b>: the world keeps the last {@link #MOST_PER_AREA} killings and crimes in each patch of land for
 * {@link #KEEP_TICKS} (seven days), played as they were done, by figures in the clothes they wore then, so you can tell
 * who. What you did yourself is kept too.</li>
 * <li><b>Lore echoes</b>: the old age's ruins, the old battlefields, the barrows, the keep above the ford, the council
 * halls, hanging trees and cairns each keep one scene of their past ({@link #LORE}), played round whoever holds the light.</li>
 * <li><b>Clue echoes</b>: some tales' scenes keep what really happened there; seen, it counts as a clue found
 * ({@link Tales#echoSpots}).</li>
 * </ul>
 */
public final class Echoes {
	// ---- tuning ----------------------------------------------------------------------------------------------------------
	/** How long a real echo stays (ticks): seven days. */
	static final long KEEP_TICKS = 7L * 24000L;
	/** The most real echoes one patch of land keeps (the oldest go first), the patch's size (blocks, as a shift), and the most kept in all. */
	static final int MOST_PER_AREA = 5, AREA_SHIFT = 6, MOST_KEPT = 240;
	/** How near (blocks) a real echo, a tale's scene, an old battlefield and a barrow must be for the lantern to stir. */
	static final double REAL_NEAR = 16.0, CLUE_NEAR = 24.0, FIELD_NEAR = 10.0, BARROW_NEAR = 10.0, FORD_NEAR = 40.0;
	/** The same one doing the same thing in the same patch this soon after (ticks) is the same echo. */
	static final long SAME_GAP = 600L;
	/** How often (ticks) lantern holders are looked over; the least gap (ticks) between two echoes played by one player. */
	static final int LOOK_EVERY = 20, PLAY_GAP = 40;
	/** The most a figure's look may weigh (bytes); past it the figure is drawn as its kind alone. */
	static final int LOOK_MOST = 6000;
	/** The most old battlefields remembered on a level. */
	static final int MOST_FIELDS = 512;
	// ------------------------------------------------------------------------------------------------------------------------

	/** The look's parts that aren't the look: what a figure carries, knows or is doing. */
	private static final String[] NOT_LOOK = {"UUID", "Pos", "Motion", "Rotation", "Brain", "Inventory", "Offers", "Gossips", "Passengers", "leash",
		"fabric:attachments", "Health", "DeathTime", "HurtTime", "HurtByTimestamp", "active_effects", "attributes", "equipment", "drop_chances",
		"FallDistance", "Fire", "Air", "PortalCooldown", "sleeping_pos", "home_pos", "Tags"};
	private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	static final TagKey<Structure> FALLEN_TOWNS = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("ruins_with_heirs"));
	/** The old battlefields' finds' table, as their saved block names it. */
	static final String FIELD_TABLE = JaymosKingdoms.id("archaeology/old_battlefield").toString();

	/**
	 * One figure: its kind ({@code minecraft:player} for a player), its look (its saved self, less what isn't its look), what
	 * it wore (head to feet), whose it is (a UUID), a player's name, what to call it if you don't know it ("man", "woman",
	 * "someone", "creature"), where it stood and which way it faced.
	 */
	public record Actor(String type, CompoundTag look, List<ItemStack> gear, String uuid, String name, String kind, Vec3 at, float yaw) {
		static final Codec<Actor> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("type").forGetter(Actor::type),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Actor::look),
			ItemStack.OPTIONAL_CODEC.listOf().optionalFieldOf("gear", List.of()).forGetter(Actor::gear),
			Codec.STRING.optionalFieldOf("uuid", "").forGetter(Actor::uuid),
			Codec.STRING.optionalFieldOf("name", "").forGetter(Actor::name),
			Codec.STRING.optionalFieldOf("kind", "someone").forGetter(Actor::kind),
			Vec3.CODEC.fieldOf("at").forGetter(Actor::at),
			Codec.FLOAT.optionalFieldOf("yaw", 0.0F).forGetter(Actor::yaw)).apply(i, Actor::new));

		void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(type);
			buf.writeNbt(look);
			buf.writeVarInt(gear.size());
			for (ItemStack s : gear) {
				ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, s);
			}
			buf.writeUtf(uuid);
			buf.writeUtf(name);
			buf.writeUtf(kind);
			buf.writeDouble(at.x);
			buf.writeDouble(at.y);
			buf.writeDouble(at.z);
			buf.writeFloat(yaw);
		}

		static Actor read(RegistryFriendlyByteBuf buf) {
			String type = buf.readUtf();
			CompoundTag look = buf.readNbt();
			List<ItemStack> gear = new ArrayList<>();
			for (int n = Math.min(buf.readVarInt(), 8); n > 0; n--) {
				gear.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
			}
			return new Actor(type, look == null ? new CompoundTag() : look, gear, buf.readUtf(), buf.readUtf(), buf.readUtf(), new Vec3(buf.readDouble(), buf.readDouble(),
				buf.readDouble()), buf.readFloat());
		}
	}

	/**
	 * One thing a figure does, {@code at} ticks in: {@code walk} to {@code to} over {@code n} ticks, {@code face} {@code to},
	 * {@code swing}, {@code crouch} ({@code n} 1) or stand ({@code n} 0), {@code fall}, {@code fade}; or, with no figure
	 * ({@code who} -1), {@code flame}, {@code smoke} or {@code light} at {@code to} for {@code n} ticks.
	 */
	public record Beat(int who, int at, String op, Vec3 to, int n) {
		void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(who + 1);
			buf.writeVarInt(at);
			buf.writeUtf(op);
			buf.writeDouble(to.x);
			buf.writeDouble(to.y);
			buf.writeDouble(to.z);
			buf.writeVarInt(n);
		}

		static Beat read(RegistryFriendlyByteBuf buf) {
			return new Beat(buf.readVarInt() - 1, buf.readVarInt(), buf.readUtf(), new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readVarInt());
		}
	}

	/** A real echo: its id, what was done ({@link #crime}, {@link #dying}), where, when, and who (the doer first). */
	record Echo(long id, String act, BlockPos pos, long made, List<Actor> actors) {
		static final Codec<Echo> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.fieldOf("id").forGetter(Echo::id),
			Codec.STRING.fieldOf("act").forGetter(Echo::act),
			BlockPos.CODEC.fieldOf("pos").forGetter(Echo::pos),
			Codec.LONG.fieldOf("made").forGetter(Echo::made),
			Actor.CODEC.listOf().fieldOf("actors").forGetter(Echo::actors)).apply(i, Echo::new));
	}

	/** On a level: its real echoes, oldest first. Saved. */
	static final AttachmentType<List<Echo>> KEPT = AttachmentRegistry.create(JaymosKingdoms.id("echoes"),
		builder -> builder.persistent(Echo.CODEC.listOf()));
	/** On a level: the old battlefields found there (their middles' finds), so their echo stays once their finds are dug. Saved. */
	static final AttachmentType<List<Long>> FIELDS = AttachmentRegistry.create(JaymosKingdoms.id("echo_fields"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	/** Where an echo is, as the lantern feels it: its id ("r" real, "l:" lore, "c:" a tale's) and its spot. */
	public record Spot(String id, BlockPos pos) {
	}

	/** Server to player: the echoes near the lantern they hold (none: they hold none, or nothing is near). */
	public record Near(List<Spot> spots) implements CustomPacketPayload {
		public static final Type<Near> TYPE = new Type<>(JaymosKingdoms.id("echoes_near"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Near> CODEC = CustomPacketPayload.codec(Near::write, Near::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(spots.size());
			for (Spot s : spots) {
				buf.writeUtf(s.id());
				buf.writeBlockPos(s.pos());
			}
		}

		private static Near read(RegistryFriendlyByteBuf buf) {
			List<Spot> out = new ArrayList<>();
			for (int n = Math.min(buf.readVarInt(), 64); n > 0; n--) {
				out.add(new Spot(buf.readUtf(), buf.readBlockPos()));
			}
			return new Near(out);
		}

		@Override
		public Type<Near> type() {
			return TYPE;
		}
	}

	/** Player to server: they held the lantern long enough over the echo {@code id}. */
	public record Play(String id) implements CustomPacketPayload {
		public static final Type<Play> TYPE = new Type<>(JaymosKingdoms.id("echo_play"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Play> CODEC = CustomPacketPayload.codec(Play::write, Play::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(id, 256);
		}

		private static Play read(RegistryFriendlyByteBuf buf) {
			return new Play(buf.readUtf(256));
		}

		@Override
		public Type<Play> type() {
			return TYPE;
		}
	}

	/** Server to player: an echo to play, for them alone: its figures, what they do and when, and how long it runs (ticks). */
	public record Scene(List<Actor> actors, List<Beat> beats, int length) implements CustomPacketPayload {
		public static final Type<Scene> TYPE = new Type<>(JaymosKingdoms.id("echo_scene"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Scene> CODEC = CustomPacketPayload.codec(Scene::write, Scene::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeVarInt(actors.size());
			for (Actor a : actors) {
				a.write(buf);
			}
			buf.writeVarInt(beats.size());
			for (Beat b : beats) {
				b.write(buf);
			}
			buf.writeVarInt(length);
		}

		private static Scene read(RegistryFriendlyByteBuf buf) {
			List<Actor> actors = new ArrayList<>();
			for (int n = Math.min(buf.readVarInt(), 32); n > 0; n--) {
				actors.add(Actor.read(buf));
			}
			List<Beat> beats = new ArrayList<>();
			for (int n = Math.min(buf.readVarInt(), 512); n > 0; n--) {
				beats.add(Beat.read(buf));
			}
			return new Scene(actors, beats, Math.min(buf.readVarInt(), 20 * 60));
		}

		@Override
		public Type<Scene> type() {
			return TYPE;
		}
	}

	/** The near list last sent to each player (their ids, joined), and when each last played one. Not kept. */
	private static final Map<UUID, String> SENT = new HashMap<>();
	private static final Map<UUID, Long> PLAYED = new HashMap<>();
	/** Set by the client: whether its lantern stirs (so crouching with it there doesn't set it down). */
	public static volatile boolean clientNear;

	private Echoes() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Near.TYPE, Near.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Scene.TYPE, Scene.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Play.TYPE, Play.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Play.TYPE, (payload, context) -> play(context.player(), payload.id()));
		ServerTickEvents.END_SERVER_TICK.register(Echoes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SENT.clear();
			PLAYED.clear();
		});
		// crouching with the lantern over an echo is calling it up, not setting the lantern down
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!player.isShiftKeyDown() || !lantern(player.getItemInHand(hand))) {
				return InteractionResult.PASS;
			}
			boolean near = world.isClientSide() ? clientNear : player instanceof ServerPlayer sp && !near(sp).isEmpty();
			return near ? InteractionResult.FAIL : InteractionResult.PASS;
		});
	}

	// ---- the lantern -----------------------------------------------------------------------------------------------------

	/** Whether {@code s} is a soul fire lantern (those never go out). */
	public static boolean lantern(ItemStack s) {
		return !s.isEmpty() && (s.is(Items.SOUL_LANTERN) || GutteringLamps.SOUL_LANTERN != null && s.is(GutteringLamps.SOUL_LANTERN.asItem()));
	}

	/** Whether {@code player} holds one, in either hand. */
	public static boolean holding(Player player) {
		return lantern(player.getMainHandItem()) || lantern(player.getOffhandItem());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!ServerPlayNetworking.canSend(player, Near.TYPE)) {
				continue;
			}
			List<Spot> spots = holding(player) ? near(player) : List.of();
			StringBuilder sig = new StringBuilder();
			for (Spot s : spots) {
				sig.append(s.id()).append('@').append(s.pos().asLong()).append(';');
			}
			String was = SENT.get(player.getUUID());
			if (!sig.toString().equals(was)) {
				SENT.put(player.getUUID(), sig.toString());
				ServerPlayNetworking.send(player, new Near(spots));
			}
		}
	}

	/** The echoes near {@code player}: real ones, the place's own, and their tales' scenes. */
	static List<Spot> near(ServerPlayer player) {
		ServerLevel level = player.level();
		BlockPos at = player.blockPosition();
		List<Spot> out = new ArrayList<>();
		long now = level.getGameTime();
		for (Echo e : level.getAttachedOrElse(KEPT, List.of())) {
			if (now - e.made() <= KEEP_TICKS && e.pos().closerThan(at, REAL_NEAR)) {
				out.add(new Spot("r" + e.id(), e.pos()));
			}
		}
		String lore = loreAt(level, at);
		if (lore != null) {
			out.add(new Spot("l:" + lore, at));
		}
		Ford.Site ford = Ford.site(level.getServer());
		if (ford != null && level == level.getServer().overworld() && ford.keep().closerThan(at, FORD_NEAR)) {
			out.add(new Spot("l:ford", ford.keep()));
		}
		BlockPos field = field(level, at);
		if (field != null) {
			out.add(new Spot("l:field:" + field.asLong(), field));
		}
		BlockPos barrow = barrow(level, at);
		if (barrow != null) {
			out.add(new Spot("l:barrow:" + barrow.asLong(), barrow));
		}
		// (Andy's pick B6) a staged scene's, round its chest
		BlockPos staged = nearestBlockEntity(level, at, StagedScenes.ECHO_NEAR, be -> StagedScenes.echoOf(be) != null);
		if (staged != null) {
			BlockEntity be = level.getBlockEntity(staged);
			String key = be == null ? null : StagedScenes.echoOf(be);
			if (key != null) {
				out.add(new Spot("l:" + key + ":" + staged.asLong(), staged));
			}
		}
		out.addAll(Tales.echoSpots(player));
		return out;
	}

	private static void play(ServerPlayer player, String id) {
		if (!holding(player) || !player.isShiftKeyDown()) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = PLAYED.get(player.getUUID());
		if (last != null && now - last < PLAY_GAP) {
			return;
		}
		Spot spot = null;
		for (Spot s : near(player)) {
			if (s.id().equals(id)) {
				spot = s;
			}
		}
		if (spot == null) {
			return;
		}
		Scene scene = scene(player, spot);
		if (scene == null || !ServerPlayNetworking.canSend(player, Scene.TYPE)) {
			return;
		}
		PLAYED.put(player.getUUID(), now);
		ServerPlayNetworking.send(player, scene);
	}

	private static @Nullable Scene scene(ServerPlayer player, Spot spot) {
		ServerLevel level = player.level();
		String id = spot.id();
		if (id.startsWith("r")) {
			long n = parse(id.substring(1));
			for (Echo e : level.getAttachedOrElse(KEPT, List.of())) {
				if (e.id() == n) {
					learnt(player, level, e);
					return real(level, e);
				}
			}
			return null;
		}
		if (id.startsWith("l:")) {
			String[] parts = id.substring(2).split(":");
			String key = parts[0];
			Lore lore = LORE.get(key);
			if (lore == null) {
				return null;
			}
			boolean placed = key.equals("field") || key.equals("barrow") || key.startsWith("staged_");
			Vec3 base = placed ? Vec3.atBottomCenterOf(spot.pos()) : player.position();
			Stage stage = new Stage(level, base, facing(player, base));
			if (key.equals("ford")) {
				Ford.Site ford = Ford.site(level.getServer());
				stage.ford = ford == null ? null : Vec3.atCenterOf(ford.ford());
			}
			lore.build().accept(stage);
			Crumbs.note(player, Crumbs.SECRETS, "echo:l:" + key + (key.startsWith("staged_") ? ":" + spot.pos().asLong() : ""),
				Component.translatable("echo.jaymoskingdoms.lore." + key + ".title"),
				Component.translatable("echo.jaymoskingdoms.lore." + key), spot.pos());
			return stage.scene();
		}
		if (id.startsWith("c:")) {
			return Tales.echoScene(player, id.substring(2));
		}
		return null;
	}

	/** Which way a scene at {@code base} plays for {@code player}: away from them, or the way they look if they stand on it. */
	static Vec3 facing(ServerPlayer player, Vec3 base) {
		Vec3 d = base.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (d.lengthSqr() < 4.0) {
			d = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		}
		return d.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : d.normalize();
	}

	private static long parse(String s) {
		try {
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			return Long.MIN_VALUE;
		}
	}

	// ---- keeping what happened -----------------------------------------------------------------------------------------

	/** Whether {@code e} is a person whose killing an echo keeps. */
	static boolean person(LivingEntity e) {
		return e instanceof Player || e instanceof AbstractVillager || e instanceof Folk || e instanceof AbstractIllager;
	}

	/** (At the start of a death) {@code dead} is killed: a person's killing is kept, by whoever struck (from afar or near). */
	public static void dying(LivingEntity dead, DamageSource source) {
		if (!(dead.level() instanceof ServerLevel level) || !person(dead) || !(source.getEntity() instanceof LivingEntity killer) || killer == dead) {
			return;
		}
		Entity direct = source.getDirectEntity();
		boolean far = direct != null && direct != killer || killer.distanceTo(dead) > 4.0;
		keep(level, far ? "shot" : "kill", dead.blockPosition(), List.of(actor(level, killer), actor(level, dead)));
	}

	/** {@code player} did {@code crime} where they stand: a deed that shows is kept (the killings are kept as they die). */
	static void crime(ServerPlayer player, ServerLevel level, Theft.Crime crime) {
		String act = switch (crime) {
			case RUMMAGE, TAKE, CHEST, STOREHOUSE, SADDLEBAG, ROBBING, LIVESTOCK, PAINTING -> "reach";
			case PICKPOCKET -> "lift";
			case CROP, BED, JOB_BLOCK, BELL, BURGLARY, GRAFFITI -> "break";
			case ASSAULT -> "strike";
			case ARSON -> "kindle";
			case BLOODLETTING -> "feed";
			case SORCERY, NECROMANCY, BLOOD_MAGIC -> "cast";
			default -> null;
		};
		if (act == null) {
			return;
		}
		List<Actor> actors = new ArrayList<>();
		actors.add(actor(level, player));
		if (act.equals("lift") || act.equals("strike") || act.equals("feed")) {
			LivingEntity victim = null;
			double best = 16.0;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(4.0), e -> e != player && e.isAlive() && person(e))) {
				double d = e.distanceToSqr(player);
				if (d < best) {
					best = d;
					victim = e;
				}
			}
			if (victim != null) {
				actors.add(actor(level, victim));
			}
		}
		keep(level, act, player.blockPosition(), actors);
	}

	private static long area(BlockPos pos) {
		return ChunkPos.pack(pos.getX() >> AREA_SHIFT, pos.getZ() >> AREA_SHIFT);
	}

	private static void keep(ServerLevel level, String act, BlockPos pos, List<Actor> actors) {
		long now = level.getGameTime();
		List<Echo> all = new ArrayList<>(level.getAttachedOrElse(KEPT, List.of()));
		all.removeIf(e -> now - e.made() > KEEP_TICKS);
		long area = area(pos);
		int inArea = 0;
		for (Echo e : all) {
			if (area(e.pos()) == area) {
				if (e.act().equals(act) && !actors.isEmpty() && !e.actors().isEmpty() && e.actors().getFirst().uuid().equals(actors.getFirst().uuid())
					&& now - e.made() < SAME_GAP) {
					// (the same thing again, just now: one echo, not five)
					return;
				}
				inArea++;
			}
		}
		for (int i = 0; i < all.size() && inArea >= MOST_PER_AREA; i++) {
			if (area(all.get(i).pos()) == area) {
				all.remove(i--);
				inArea--;
			}
		}
		all.add(new Echo(now * 1000L + level.getRandom().nextInt(1000), act, pos.immutable(), now, List.copyOf(actors)));
		while (all.size() > MOST_KEPT) {
			all.removeFirst();
		}
		level.setAttached(KEPT, List.copyOf(all));
	}

	/** {@code e} as a figure: its kind, its look and what it wore, as it stands now. */
	static Actor actor(ServerLevel level, LivingEntity e) {
		List<ItemStack> gear = new ArrayList<>();
		for (EquipmentSlot slot : WORN) {
			gear.add(e.getItemBySlot(slot).copyWithCount(1));
		}
		String type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
		if (e instanceof Player p) {
			return new Actor("minecraft:player", new CompoundTag(), gear, p.getStringUUID(), p.getGameProfile().name(), "player", p.position(), p.getYRot());
		}
		CompoundTag look;
		try {
			TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			e.saveWithoutId(out);
			look = out.buildResult();
			for (String gone : NOT_LOOK) {
				look.remove(gone);
			}
			if (look.sizeInBytes() > LOOK_MOST) {
				look = new CompoundTag();
			}
		} catch (RuntimeException x) {
			look = new CompoundTag();
		}
		String kind = McaCompat.isMca(e) ? McaCompat.female(e) ? "woman" : "man" : e instanceof AbstractVillager || e instanceof Folk || e instanceof AbstractIllager
			? "someone" : "creature";
		return new Actor(type, look, gear, e.getStringUUID(), "", kind, e.position(), e.getYRot());
	}

	/** A figure of {@code type} that never stood anywhere: its look, what it wears, where and which way it faces. */
	static Actor figure(String type, CompoundTag look, List<ItemStack> gear, Vec3 at, float yaw) {
		return new Actor(type, look, gear, "", "", "someone", at, yaw);
	}

	// ---- a real echo, played --------------------------------------------------------------------------------------------

	/** What {@code e} showed, as its figures did it. */
	private static Scene real(ServerLevel level, Echo e) {
		List<Actor> actors = e.actors();
		Actor doer = actors.getFirst();
		Actor victim = actors.size() > 1 ? actors.get(1) : null;
		Vec3 base = victim != null ? victim.at() : doer.at();
		Vec3 fwd = victim != null ? victim.at().subtract(doer.at()).multiply(1.0, 0.0, 1.0) : Vec3.directionFromRotation(0.0F, doer.yaw());
		Stage st = new Stage(level, doer.at(), fwd.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : fwd.normalize());
		int a = st.cast(doer);
		int b = victim == null ? -1 : st.cast(victim);
		switch (e.act()) {
			case "kill", "strike", "feed" -> {
				// they come in from a little way back and strike; the struck goes down
				Vec3 near = victim == null ? doer.at() : victim.at().add(doer.at().subtract(victim.at()).normalize().scale(1.3));
				Vec3 back = near.subtract(st.fwd.scale(4.0));
				st.place(a, back);
				st.face(a, 0, base).face(b, 0, back).walk(a, 15, near, 25).crouch(b, 30, true);
				if (e.act().equals("feed")) {
					st.crouch(a, 42, true).crouch(a, 110, false).fall(b, 100);
				} else {
					st.swing(a, 42).swing(a, 52).swing(a, 62).fall(b, 66);
				}
				st.face(a, 120, back.add(st.side.scale(6.0))).face(a, 140, back.subtract(st.side.scale(6.0)))
					.walk(a, 160, near.add(st.side.scale(6.0)).add(st.fwd.scale(4.0)), 45).fade(a, 200).fade(b, 210).end(230);
			}
			case "shot" -> {
				st.face(a, 0, base).face(b, 0, doer.at()).swing(a, 30).fall(b, 40).face(a, 90, base.add(st.side.scale(5.0)))
					.walk(a, 110, doer.at().subtract(st.fwd.scale(6.0)), 50).fade(a, 170).fade(b, 180).end(200);
			}
			case "lift" -> {
				Vec3 near = victim == null ? doer.at() : victim.at().subtract(st.fwd.scale(0.9));
				st.place(a, near.subtract(st.fwd.scale(4.0)));
				st.walk(a, 10, near, 30).swing(a, 44).walk(a, 60, near.add(st.side.scale(5.0)).add(st.fwd.scale(3.0)), 40).face(a, 105, near)
					.fade(a, 130).fade(b, 140).end(160);
			}
			case "kindle" -> {
				Vec3 spot = doer.at().add(st.fwd.scale(1.2));
				st.crouch(a, 10, true).swing(a, 20).swing(a, 34).flame(44, spot, 90).crouch(a, 50, false).face(a, 60, spot.add(st.side.scale(5.0)))
					.walk(a, 70, doer.at().subtract(st.fwd.scale(7.0)), 45).fade(a, 125).end(150);
			}
			case "cast" -> {
				Vec3 spot = doer.at().add(st.fwd.scale(2.0));
				st.swing(a, 15).light(20, spot, 30).swing(a, 40).light(45, spot, 30).swing(a, 65).smoke(70, spot, 30).fade(a, 120).end(140);
			}
			case "break" -> {
				st.swing(a, 10).swing(a, 22).swing(a, 34).swing(a, 46).smoke(48, doer.at().add(st.fwd.scale(1.2)), 20)
					.face(a, 70, doer.at().add(st.side.scale(5.0))).walk(a, 85, doer.at().subtract(st.fwd.scale(6.0)), 40).fade(a, 130).end(150);
			}
			default -> {
				// a hand in where it shouldn't be: crouched to it, a look over the shoulder, gone
				st.crouch(a, 10, true).swing(a, 20).swing(a, 32).swing(a, 44).crouch(a, 55, false).face(a, 65, doer.at().subtract(st.fwd.scale(4.0)))
					.face(a, 80, doer.at().add(st.fwd.scale(4.0))).walk(a, 95, doer.at().subtract(st.fwd.scale(6.0)).add(st.side.scale(3.0)), 40)
					.fade(a, 140).end(160);
			}
		}
		return st.scene();
	}

	/** {@code player} has seen {@code e}: what it showed goes in their journal's Secrets page, with names they know. */
	private static void learnt(ServerPlayer player, ServerLevel level, Echo e) {
		Component who = name(player, e.actors().getFirst());
		Component whom = e.actors().size() > 1 ? name(player, e.actors().get(1)) : null;
		Component line = whom == null ? Component.translatable("echo.jaymoskingdoms.real." + e.act(), who)
			: Component.translatable("echo.jaymoskingdoms.real." + e.act() + ".on", who, whom);
		Faction in = Theft.lawAt(level, e.pos());
		Component title;
		if (in != null) {
			title = Component.translatable("echo.jaymoskingdoms.title.in", in.name());
		} else {
			Faction close = null;
			double best = 600.0 * 600.0;
			for (Faction f : Factions.all(level.getServer())) {
				double d = f.seat().distSqr(e.pos());
				if (!f.fallen() && d < best) {
					best = d;
					close = f;
				}
			}
			title = close != null ? Component.translatable("echo.jaymoskingdoms.title.near", close.name()) : Component.translatable("echo.jaymoskingdoms.title.wild");
		}
		Crumbs.note(player, Crumbs.SECRETS, "echo:r" + e.id(), title, line, e.pos());
	}

	/** What {@code viewer} calls {@code a}: you, a name they know, or what they could see of them. */
	private static Component name(ServerPlayer viewer, Actor a) {
		if (a.uuid().equals(viewer.getStringUUID())) {
			return Component.translatable("echo.jaymoskingdoms.you");
		}
		String known = viewer.getAttachedOrElse(JournalLog.PEOPLE, Map.of()).get(a.uuid());
		if (known != null && !known.isBlank()) {
			return Component.literal(known);
		}
		return Component.translatable("echo.jaymoskingdoms.kind." + switch (a.kind()) {
			case "man", "woman", "creature" -> a.kind();
			default -> "someone";
		});
	}

	// ---- the places' own echoes -----------------------------------------------------------------------------------------

	/** A place's echo: what it plays, built round where it plays. */
	record Lore(String key, java.util.function.Consumer<Stage> build) {
	}

	/** The places' structures whose echo is which (by structure id; the fallen towns by their tag). */
	private static final Map<String, String> LORE_AT = Map.ofEntries(
		Map.entry("jaymoskingdoms:pillared_ruins", "consul"),
		Map.entry("jaymoskingdoms:sunstep_ruins", "sunstep"),
		Map.entry("jaymoskingdoms:mound_ruins", "crowning"),
		Map.entry("jaymoskingdoms:court_ruins", "court"),
		Map.entry("jaymoskingdoms:anvil_ruins", "seam"),
		Map.entry("jaymoskingdoms:deep_ruins", "lamps"),
		Map.entry("jaymoskingdoms:grove_ruins", "grove"),
		Map.entry("jaymoskingdoms:truth_ruins", "truth"),
		Map.entry("structures:ruined_council", "sitting"),
		Map.entry("jaymoskingdoms:stormborn_tomb", "host"),
		Map.entry("structures:dungeon", "host"),
		Map.entry("jaymoskingdoms:hanging_tree", "gibbet"),
		Map.entry("jaymoskingdoms:cairn", "cairn"));

	/** The echo of the structure {@code at} stands in, if it keeps one. */
	private static @Nullable String loreAt(ServerLevel level, BlockPos at) {
		var registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		// (only chunks made and loaded: the vanilla lookups load or make the start chunks on the server thread)
		for (Map.Entry<Structure, StructureStart> found : Loaded.structuresWithPieceAt(level, at).entrySet()) {
			Structure structure = found.getKey();
			StructureStart start = found.getValue();
			Identifier id = registry.getKey(structure);
			String key = id == null ? null : LORE_AT.get(id.toString());
			if (key == null && registry.wrapAsHolder(structure).is(FALLEN_TOWNS)) {
				key = "town";
			}
			if (key != null) {
				return key + ":" + start.getChunkPos().pack();
			}
		}
		return null;
	}

	/** An old battlefield within reach of {@code at}: one found before, or one whose finds still lie under it. */
	private static @Nullable BlockPos field(ServerLevel level, BlockPos at) {
		List<Long> known = level.getAttachedOrElse(FIELDS, List.of());
		for (long l : known) {
			if (BlockPos.of(l).closerThan(at, FIELD_NEAR)) {
				return BlockPos.of(l);
			}
		}
		BlockPos found = nearestBlockEntity(level, at, FIELD_NEAR, be -> be instanceof BrushableBlockEntity
			&& FIELD_TABLE.equals(be.saveWithoutMetadata(level.registryAccess()).getStringOr("LootTable", "")));
		if (found != null) {
			List<Long> more = new ArrayList<>(known);
			more.add(found.asLong());
			while (more.size() > MOST_FIELDS) {
				more.removeFirst();
			}
			level.setAttached(FIELDS, List.copyOf(more));
		}
		return found;
	}

	/** A barrow within reach of {@code at}: an old buried room's spawner ({@link com.jaymoskingdoms.barrow.Barrows#grave}). */
	private static @Nullable BlockPos barrow(ServerLevel level, BlockPos at) {
		return nearestBlockEntity(level, at, BARROW_NEAR, be -> be instanceof SpawnerBlockEntity && com.jaymoskingdoms.barrow.Barrows.grave(level, be.getBlockPos()));
	}

	private static @Nullable BlockPos nearestBlockEntity(ServerLevel level, BlockPos at, double range, java.util.function.Predicate<BlockEntity> wanted) {
		BlockPos best = null;
		double bestSq = range * range;
		int cx = at.getX() >> 4, cz = at.getZ() >> 4;
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				if (!Loaded.made(level, (cx + dx) << 4, (cz + dz) << 4)) {
					continue;
				}
				for (BlockEntity be : level.getChunk(cx + dx, cz + dz).getBlockEntities().values()) {
					double d = be.getBlockPos().distSqr(at);
					if (d < bestSq && wanted.test(be)) {
						bestSq = d;
						best = be.getBlockPos();
					}
				}
			}
		}
		return best;
	}

	// ---- staging ------------------------------------------------------------------------------------------------------------

	/**
	 * A scene being built: round {@code base}, played toward {@code fwd} ({@code side} its right hand). Places are given in
	 * blocks to the right and ahead of the base, or as points in the world.
	 */
	static final class Stage {
		final ServerLevel level;
		final Vec3 base, fwd, side;
		final List<Actor> actors = new ArrayList<>();
		final List<Beat> beats = new ArrayList<>();
		/** The ford, for the keep's echo. */
		@Nullable Vec3 ford;
		int length = 200;

		Stage(ServerLevel level, Vec3 base, Vec3 fwd) {
			this.level = level;
			this.base = base;
			this.fwd = fwd;
			this.side = new Vec3(-fwd.z, 0.0, fwd.x);
		}

		/** The point {@code right} blocks to the right of the base and {@code ahead} ahead of it. */
		Vec3 at(double right, double ahead) {
			return base.add(side.scale(right)).add(fwd.scale(ahead));
		}

		static float yaw(Vec3 from, Vec3 to) {
			return (float)(Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90.0F;
		}

		/** A figure who really stood here ({@link #actor}): its index. */
		int cast(Actor a) {
			actors.add(a);
			return actors.size() - 1;
		}

		/** A figure of {@code type} at ({@code right}, {@code ahead}), facing ({@code faceRight}, {@code faceAhead}): its index. */
		int add(String type, CompoundTag look, List<ItemStack> gear, double right, double ahead, double faceRight, double faceAhead) {
			Vec3 p = at(right, ahead);
			actors.add(figure(type, look, gear, p, yaw(p, at(faceRight, faceAhead))));
			return actors.size() - 1;
		}

		/** Puts figure {@code who} somewhere else to begin with. */
		void place(int who, Vec3 to) {
			Actor a = actors.get(who);
			actors.set(who, new Actor(a.type(), a.look(), a.gear(), a.uuid(), a.name(), a.kind(), to, a.yaw()));
		}

		Stage beat(int who, int at, String op, Vec3 to, int n) {
			if (who >= -1 && who < actors.size()) {
				beats.add(new Beat(who, at, op, to, n));
			}
			return this;
		}

		Stage walk(int who, int at, Vec3 to, int ticks) {
			return who < 0 ? this : beat(who, at, "walk", to, Math.max(1, ticks));
		}

		Stage walk(int who, int at, double right, double ahead, int ticks) {
			return walk(who, at, at(right, ahead), ticks);
		}

		Stage face(int who, int at, Vec3 to) {
			return who < 0 ? this : beat(who, at, "face", to, 0);
		}

		Stage face(int who, int at, double right, double ahead) {
			return face(who, at, at(right, ahead));
		}

		Stage swing(int who, int at) {
			return who < 0 ? this : beat(who, at, "swing", Vec3.ZERO, 0);
		}

		Stage crouch(int who, int at, boolean down) {
			return who < 0 ? this : beat(who, at, "crouch", Vec3.ZERO, down ? 1 : 0);
		}

		Stage fall(int who, int at) {
			return who < 0 ? this : beat(who, at, "fall", Vec3.ZERO, 0);
		}

		Stage fade(int who, int at) {
			return who < 0 ? this : beat(who, at, "fade", Vec3.ZERO, 0);
		}

		Stage flame(int at, Vec3 to, int ticks) {
			return beat(-1, at, "flame", to, ticks);
		}

		Stage smoke(int at, Vec3 to, int ticks) {
			return beat(-1, at, "smoke", to, ticks);
		}

		Stage light(int at, Vec3 to, int ticks) {
			return beat(-1, at, "light", to, ticks);
		}

		Stage end(int at) {
			length = at;
			return this;
		}

		Scene scene() {
			return new Scene(List.copyOf(actors), List.copyOf(beats), length);
		}
	}

	// ---- looks for the past's figures ---------------------------------------------------------------------------------------

	static final String FOLK = "jaymoskingdoms:folk", RULER = "jaymoskingdoms:old_ruler", GUARD = "jaymoskingdoms:tomb_guard", VILLAGER = "minecraft:villager";

	/** One of the realms' people: their role ({@link Folk}), kind of realm and land. */
	static CompoundTag folk(int role, FactionType style, Climate climate) {
		CompoundTag t = new CompoundTag();
		t.putInt("role", role);
		t.putInt("style", style.ordinal());
		t.putInt("climate", climate.ordinal());
		return t;
	}

	/** One of the old age's peoples ({@link com.jaymoskingdoms.oldage.People}). */
	static CompoundTag people(com.jaymoskingdoms.oldage.People p) {
		CompoundTag t = new CompoundTag();
		t.putInt("people", p.ordinal());
		return t;
	}

	/** A full set of {@code set}'s armour ({@link Armory}), head to feet. */
	static List<ItemStack> set(String set) {
		List<ItemStack> out = new ArrayList<>();
		for (ArmorType type : new ArmorType[] {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS}) {
			var piece = Armory.piece(set, type);
			out.add(piece == null ? ItemStack.EMPTY : new ItemStack(piece));
		}
		return out;
	}

	/** Head to feet, as given (none for nothing). */
	static List<ItemStack> wearing(net.minecraft.world.item.@Nullable Item head, net.minecraft.world.item.@Nullable Item chest,
		net.minecraft.world.item.@Nullable Item legs, net.minecraft.world.item.@Nullable Item feet) {
		List<ItemStack> out = new ArrayList<>();
		for (var item : new net.minecraft.world.item.Item[] {head, chest, legs, feet}) {
			out.add(item == null ? ItemStack.EMPTY : new ItemStack(item));
		}
		return out;
	}

	private static final CompoundTag NONE = new CompoundTag();

	/** Every place's echo, by key. */
	static final Map<String, Lore> LORE = new HashMap<>();

	private static void lore(String key, java.util.function.Consumer<Stage> build) {
		LORE.put(key, new Lore(key, build));
	}

	static {
		// the keep above the ford: the dead go past the gatehouse wall, and the last of them turns and looks at the ford
		lore("ford", st -> {
			int warden = st.add(FOLK, folk(Folk.GUARD, FactionType.KINGDOM, Climate.TAIGA), wearing(Items.IRON_HELMET, Items.CHAINMAIL_CHESTPLATE, null, Items.LEATHER_BOOTS),
				-3, 4, 0, 6);
			int[] dead = new int[4];
			for (int i = 0; i < dead.length; i++) {
				dead[i] = st.add(FOLK, folk(Folk.GUARD, FactionType.KINGDOM, Climate.TAIGA), i % 2 == 0 ? wearing(null, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, null)
					: wearing(Items.CHAINMAIL_HELMET, Items.IRON_CHESTPLATE, null, Items.IRON_BOOTS), -8 - i * 2, 7, 8, 7);
				st.walk(dead[i], 10 + i * 18, 9, 7, 90).fade(dead[i], 100 + i * 18 + (i == dead.length - 1 ? 60 : 0));
			}
			int last = dead[dead.length - 1];
			Vec3 ford = st.ford != null ? st.ford : st.at(0, 20);
			st.face(warden, 10, st.at(0, 7)).face(last, 125, ford).face(warden, 130, ford).fade(warden, 200).end(220);
		});
		// the Pillared city: the Last Consul goes down into the tomb, and his legion follows him of their own will
		lore("consul", st -> {
			var pillared = com.jaymoskingdoms.oldage.People.PILLARED;
			int consul = st.add(RULER, people(pillared), set("heavy_bronze"), 0, 6, 0, 20);
			st.walk(consul, 20, 0, 14, 80).fade(consul, 105);
			for (int i = 0; i < 4; i++) {
				double r = i % 2 == 0 ? -1.6 : 1.6, a = i < 2 ? 3.5 : 1.5;
				int g = st.add(GUARD, people(pillared), set("crested_bronze"), r, a, r, 20);
				if (i == 3) {
					// the last turns back to the street, once, before he goes down after them
					st.walk(g, 50, r * 0.5, 7, 40).face(g, 95, 0, -6).face(g, 130, 0, 20).walk(g, 135, 0, 14, 40).fade(g, 175);
				} else {
					st.walk(g, 40 + i * 6, r * 0.5, 13, 70).fade(g, 115 + i * 6);
				}
			}
			st.end(195);
		});
		// the Sunstep tomb: the ruler laid down with the guard, and the Lantern Warden's light kept over them
		lore("sunstep", st -> {
			var sun = com.jaymoskingdoms.oldage.People.SUNSTEP;
			int ruler = st.add(RULER, people(sun), List.of(), 0, 3, 0, 10);
			st.walk(ruler, 15, 0, 8, 60).fall(ruler, 85);
			for (int i = 0; i < 4; i++) {
				double r = i % 2 == 0 ? -2.0 : 2.0, a = i < 2 ? 2.0 : 4.0;
				int g = st.add(GUARD, people(sun), set("crested_bronze"), r, a, r, 10);
				st.walk(g, 20 + i * 4, r, 7 + (i < 2 ? -1 : 1), 55).face(g, 90, 0, 8).crouch(g, 100 + i * 5, true);
			}
			int keeper = st.add(VILLAGER, NONE, List.of(), 0, 12, 0, 8);
			st.swing(keeper, 115).light(118, st.at(0, 10), 80).fade(ruler, 190).end(215);
			for (int i = 0; i < st.actors.size(); i++) {
				if (i != ruler) {
					st.fade(i, 185 + i * 3);
				}
			}
		});
		// the Mound-kin's long hall: a king crowned on his knees, and the hall kneeling with him
		lore("crowning", st -> {
			int king = st.add(FOLK, folk(Folk.KING, FactionType.KINGDOM, Climate.SNOWY), wearing(null, Items.CHAINMAIL_CHESTPLATE, null, Items.LEATHER_BOOTS), 0, 6, 0, 2);
			int elder = st.add(VILLAGER, NONE, List.of(), 0, 8, 0, 6);
			st.crouch(king, 20, true).face(elder, 0, 0, 6).swing(elder, 60).swing(elder, 75);
			for (int i = 0; i < 4; i++) {
				double r = i % 2 == 0 ? -3.0 : 3.0, a = 4.0 + (i / 2) * 2.5;
				int f = st.add(FOLK, folk(Folk.GUARD, FactionType.KINGDOM, Climate.SNOWY), wearing(null, Items.LEATHER_CHESTPLATE, null, null), r, a, 0, 6);
				st.crouch(f, 85 + i * 4, true).fade(f, 180 + i * 2);
			}
			st.crouch(king, 110, false).face(king, 115, 0, -4).fade(king, 185).fade(elder, 175).end(205);
		});
		// the Walled Court's palace: its heirs led through doors nobody else could find, while the guard faced the other way
		lore("court", st -> {
			var court = com.jaymoskingdoms.oldage.People.COURT;
			int steward = st.add(GUARD, people(court), set("crested_bronze"), 0, 2, 0, 10);
			int child1 = st.add(VILLAGER, baby(), List.of(), -1, 1, 0, 10);
			int child2 = st.add(VILLAGER, baby(), List.of(), 1, 1, 0, 10);
			st.walk(steward, 15, 3, 9, 50).walk(child1, 18, 2, 8.5, 50).walk(child2, 21, 4, 8.5, 50);
			st.fade(child1, 80).fade(child2, 92).fade(steward, 104);
			int guard = st.add(GUARD, people(court), set("heavy_bronze"), -2, 6, -2, -6);
			st.face(guard, 110, -2, 20).face(guard, 125, -2, -6).fall(guard, 150).fade(guard, 190).end(210);
		});
		// the Anvil-Father's hall: the first seam opened, and the fire lit at it
		lore("seam", st -> {
			var anvil = com.jaymoskingdoms.oldage.People.ANVIL;
			int[] smiths = new int[3];
			for (int i = 0; i < smiths.length; i++) {
				smiths[i] = st.add(GUARD, people(anvil), wearing(null, Items.LEATHER_CHESTPLATE, null, Items.LEATHER_BOOTS), -2 + i * 2, 5, -2 + i * 2, 9);
				for (int k = 0; k < 6; k++) {
					st.swing(smiths[i], 10 + k * 14 + i * 4);
				}
			}
			st.smoke(70, st.at(0, 7), 30).crouch(smiths[1], 100, true).crouch(smiths[1], 120, false).flame(125, st.at(0, 7), 60);
			st.face(smiths[0], 130, 0, 7).face(smiths[2], 132, 0, 7);
			for (int s : smiths) {
				st.fade(s, 185);
			}
			st.end(205);
		});
		// the Deep Mother's colonnade: the sea-stone lamps lit one by one, by hand
		lore("lamps", st -> {
			var deep = com.jaymoskingdoms.oldage.People.DEEP_FOLK;
			int keeper = st.add(GUARD, people(deep), List.of(), -6, 4, 6, 4);
			int second = st.add(GUARD, people(deep), List.of(), -7, 2, 6, 2);
			for (int k = 0; k < 4; k++) {
				double r = -4 + k * 3.5;
				st.walk(keeper, 10 + k * 40, r, 4, 25).face(keeper, 36 + k * 40, r, 6).swing(keeper, 40 + k * 40).light(42 + k * 40, st.at(r, 6), 120 - k * 20);
				st.walk(second, 20 + k * 40, r - 1.5, 2, 25);
			}
			st.walk(keeper, 175, 6, 14, 40).walk(second, 180, 5, 13, 40).fade(keeper, 200).fade(second, 205).end(225);
		});
		// the Green Huntsman's grove: antler and bone laid at the shrine after a hunt
		lore("grove", st -> {
			var grove = com.jaymoskingdoms.oldage.People.GROVE;
			int h1 = st.add(GUARD, people(grove), wearing(null, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS), -4, -2, 0, 6);
			int h2 = st.add(GUARD, people(grove), wearing(null, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS), 4, -2, 0, 6);
			st.walk(h1, 10, -1, 5, 50).walk(h2, 16, 1, 5, 50).crouch(h1, 70, true).crouch(h2, 74, true).swing(h1, 80).swing(h2, 86).crouch(h1, 110, false)
				.crouch(h2, 112, false).walk(h1, 120, -1, 3, 15).walk(h2, 120, 1, 3, 15).face(h1, 140, 0, 6).face(h2, 140, 0, 6).fade(h1, 175).fade(h2, 178)
				.end(200);
		});
		// the Truth's bare house: a ring of them, facing nothing, saying nothing, and one word at the end
		lore("truth", st -> {
			var truth = com.jaymoskingdoms.oldage.People.TRUTH_FOLK;
			int[] ring = new int[5];
			for (int i = 0; i < ring.length; i++) {
				double t = i * Math.PI * 2.0 / ring.length;
				double r = Math.cos(t) * 3.0, a = 6.0 + Math.sin(t) * 3.0;
				ring[i] = st.add(GUARD, people(truth), List.of(), r, a, 0, 6);
			}
			st.swing(ring[2], 140);
			for (int i = 0; i < ring.length; i++) {
				st.fade(ring[i], 165 + i * 4);
			}
			st.end(200);
		});
		// the council hall: the last sitting, the vote that each hold its own walls, and the envoys going home by their own roads
		lore("sitting", st -> {
			var peoples = com.jaymoskingdoms.oldage.People.values();
			int n = Math.min(6, peoples.length);
			for (int i = 0; i < n; i++) {
				double t = i * Math.PI * 2.0 / n;
				double r = Math.cos(t) * 3.5, a = 6.0 + Math.sin(t) * 3.5;
				int e = st.add(RULER, people(peoples[i]), List.of(), r, a, 0, 6);
				st.swing(e, 20 + i * 15).swing(e, 120).walk(e, 150, Math.cos(t) * 12.0, 6.0 + Math.sin(t) * 12.0, 50).fade(e, 190 + i * 2);
			}
			st.end(220);
		});
		// a Stormborn tomb: the Frostborn jailer stops the raiders where they stand, and their king is laid down under the floor
		lore("host", st -> {
			int jailer = st.add(FOLK, folk(Folk.GUARD, FactionType.KINGDOM, Climate.SNOWY), List.of(), 0, 0, 0, 10);
			int king = st.add(FOLK, folk(Folk.CHIEF, FactionType.BARBARIAN, Climate.SNOWY), wearing(Items.IRON_HELMET, Items.CHAINMAIL_CHESTPLATE, null, Items.LEATHER_BOOTS),
				0, 14, 0, 0);
			int[] raiders = new int[4];
			for (int i = 0; i < raiders.length; i++) {
				double r = i % 2 == 0 ? -3.0 - i : 3.0 + i;
				raiders[i] = st.add(FOLK, folk(Folk.BARBARIAN, FactionType.BARBARIAN, Climate.SNOWY),
					wearing(Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS), r, 13 + i % 2, r * 0.5, 0);
				// they come on, and stop dead where the jailer's hand finds them
				st.walk(raiders[i], 8 + i * 3, r * 0.8, 7.5 - i * 0.5, 70);
			}
			st.walk(king, 12, 0, 6, 60).swing(jailer, 40).light(42, st.at(0, 7), 40).swing(jailer, 55).light(57, st.at(-4, 8), 40).swing(jailer, 70)
				.light(72, st.at(4, 8), 40);
			// the king last: brought to his knees and laid down, and the host still standing round him
			st.swing(jailer, 100).crouch(king, 104, true).fall(king, 125).smoke(140, st.at(0, 6), 40).face(jailer, 165, 0, -6).walk(jailer, 175, 0, -8, 45)
				.fade(jailer, 215).fade(king, 200);
			for (int i = 0; i < raiders.length; i++) {
				st.fade(raiders[i], 225 + i * 3);
			}
			st.end(250);
		});
		// an old battlefield: the line, the host coming on, and the line giving way
		lore("field", st -> {
			int[] line = new int[4];
			for (int i = 0; i < line.length; i++) {
				List<ItemStack> kit = switch (i) {
					case 0 -> wearing(Items.IRON_HELMET, Items.CHAINMAIL_CHESTPLATE, null, Items.LEATHER_BOOTS);
					case 1 -> wearing(null, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, null);
					case 2 -> wearing(Items.CHAINMAIL_HELMET, Items.IRON_CHESTPLATE, null, null);
					default -> wearing(Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, null, Items.LEATHER_BOOTS);
				};
				line[i] = st.add(FOLK, folk(Folk.GUARD, FactionType.KINGDOM, Climate.PLAINS), kit, -3 + i * 2, 0, -3 + i * 2, 10);
			}
			int[] host = new int[5];
			for (int i = 0; i < host.length; i++) {
				String type = i == 2 ? FOLK : "jaymoskingdoms:risen_orc";
				CompoundTag look = i == 2 ? folk(Folk.BARBARIAN, FactionType.BARBARIAN, Climate.PLAINS) : NONE;
				host[i] = st.add(type, look, List.of(), -4 + i * 2, 14, -4 + i * 2, 0);
				st.walk(host[i], 10 + i * 3, -4 + i * 2 + (i % 2 == 0 ? 0.5 : -0.5), 1.4, 60);
				for (int k = 0; k < 3; k++) {
					st.swing(host[i], 75 + k * 12 + i * 2);
				}
			}
			for (int i = 0; i < line.length; i++) {
				for (int k = 0; k < 3; k++) {
					st.swing(line[i], 72 + k * 12 + i * 3);
				}
			}
			st.fall(line[1], 110).fall(line[2], 128).crouch(line[0], 135, true).crouch(line[0], 160, false).walk(line[0], 165, -2, -8, 45)
				.walk(line[3], 140, 4, -9, 45).face(line[3], 186, 0, 2);
			for (int i = 0; i < host.length; i++) {
				st.walk(host[i], 140 + i * 2, -4 + i * 2, -2, 50).fade(host[i], 200 + i * 2);
			}
			for (int l : line) {
				st.fade(l, 205);
			}
			st.end(230);
		});
		// a barrow: the lantern-keepers lay one of their own down and leave a light with them
		lore("barrow", st -> {
			int laid = st.add(VILLAGER, NONE, List.of(), 0, 1.5, 0, 6);
			st.fall(laid, 1);
			int k1 = st.add(VILLAGER, NONE, List.of(), -1.5, 0.5, 0, 1.5);
			int k2 = st.add(VILLAGER, NONE, List.of(), 1.5, 2.5, 0, 1.5);
			st.crouch(k1, 20, true).crouch(k2, 24, true).swing(k1, 60).crouch(k1, 75, false).light(80, st.at(0, 2.5), 110).crouch(k2, 100, false)
				.face(k1, 120, 0, -6).face(k2, 124, 0, -6).walk(k1, 135, -1, -7, 45).walk(k2, 140, 1, -7, 45).fade(k1, 175).fade(k2, 180).fade(laid, 195).end(215);
		});
		// a fallen town: the day the raiders came, the folk running, and one who stood in a doorway
		lore("town", st -> {
			for (int i = 0; i < 3; i++) {
				int f = st.add(VILLAGER, i == 1 ? baby() : NONE, List.of(), -6 + i, 5 + i, 8, -3);
				st.walk(f, 8 + i * 6, 9 - i, -4 + i, 35).fade(f, 55 + i * 6);
			}
			int stood = st.add(VILLAGER, NONE, List.of(), 0, 4, 0, 14);
			int[] raiders = new int[3];
			for (int i = 0; i < raiders.length; i++) {
				raiders[i] = st.add(FOLK, folk(Folk.BARBARIAN, FactionType.BARBARIAN, Climate.PLAINS), List.of(), -2 + i * 2, 16, 0, 4);
				st.walk(raiders[i], 40 + i * 5, -1 + i, 5.5, 45).swing(raiders[i], 92 + i * 6);
			}
			st.swing(stood, 88).swing(stood, 96).fall(stood, 108);
			for (int i = 0; i < raiders.length; i++) {
				st.walk(raiders[i], 130 + i * 4, -4 + i * 4, -6, 45).fade(raiders[i], 185 + i * 3);
			}
			st.fade(stood, 200).end(220);
		});
		// a hanging tree: the Sun's law brings a road thief out to the tree, and the road watches
		lore("gibbet", st -> {
			int thief = st.add(VILLAGER, NONE, List.of(), 0, -3, 0, 6);
			int g1 = st.add(FOLK, folk(Folk.GUARD, FactionType.KINGDOM, Climate.PLAINS), wearing(Items.IRON_HELMET, Items.IRON_CHESTPLATE, null, null), -1.2, -4.5, 0, 6);
			int g2 = st.add(FOLK, folk(Folk.GUARD, FactionType.KINGDOM, Climate.PLAINS), wearing(Items.IRON_HELMET, Items.IRON_CHESTPLATE, null, null), 1.2, -4.5, 0, 6);
			st.walk(thief, 10, 0, 4, 60).walk(g1, 12, -1.2, 2.5, 60).walk(g2, 12, 1.2, 2.5, 60).crouch(thief, 80, true).face(g1, 90, 0, 4).face(g2, 90, 0, 4);
			int w1 = st.add(VILLAGER, NONE, List.of(), -5, 6, 0, 4);
			int w2 = st.add(VILLAGER, NONE, List.of(), 5, 5, 0, 4);
			st.face(w1, 100, 0, 8).face(w2, 110, 0, 8).fade(thief, 150).fade(g1, 170).fade(g2, 172).fade(w1, 180).fade(w2, 182).end(205);
		});
		// a cairn: a stone laid on it by each who sets out, for the way
		lore("cairn", st -> {
			for (int i = 0; i < 3; i++) {
				int t = st.add(VILLAGER, NONE, List.of(), -1.5, -6, 0, 1);
				int s = 10 + i * 55;
				st.walk(t, s, -0.8, 0.0, 25).crouch(t, s + 26, true).swing(t, s + 30).crouch(t, s + 38, false).walk(t, s + 42, 1.5, 9, 35).fade(t, s + 70);
			}
			st.end(205);
		});
	}

	/** A child's look (a villager not yet grown). */
	private static CompoundTag baby() {
		CompoundTag t = new CompoundTag();
		t.putInt("Age", -24000);
		return t;
	}

	// ---- echo acts for the tales -----------------------------------------------------------------------------------------

	/**
	 * A tale's echo ({@link Tales#echoScene}): {@code who} the cast that did it, {@code with} the creatures they had, doing
	 * {@code act} at the stage's base: {@code lead} (led away), {@code take} (came in, took, went), {@code strike} (struck
	 * the second, or the first creature, down), {@code meet} (two met and talked), {@code watch} (stood and watched it),
	 * {@code dig} (crouched at it a long while), {@code bar} (lifted something down and walked through), {@code douse}
	 * (put out the fire), {@code write} (sat at it, working).
	 */
	static void act(Stage st, String act, List<Integer> who, List<Integer> with) {
		int a = who.isEmpty() ? -1 : who.getFirst();
		int b = who.size() > 1 ? who.get(1) : with.isEmpty() ? -1 : with.getFirst();
		switch (act) {
			case "lead" -> {
				st.place(a, st.at(0, 0));
				st.walk(a, 15, 0, 12, 140).face(a, 70, 0, -4).face(a, 85, 0, 14).fade(a, 175);
				for (int i = 0; i < with.size(); i++) {
					int w = with.get(i);
					double r = (i % 2 == 0 ? -1.0 : 1.0) * (1 + i / 2);
					st.place(w, st.at(r, -1.5 - i));
					st.walk(w, 25 + i * 4, r * 0.6, 10.5 - i, 140).fade(w, 178 + i * 3);
				}
				st.end(200);
			}
			case "take" -> {
				st.place(a, st.at(3, -6));
				st.walk(a, 10, 0, 0, 35).crouch(a, 48, true).swing(a, 55).swing(a, 67).swing(a, 79).crouch(a, 90, false).face(a, 98, 0, -6).face(a, 110, 6, 2)
					.walk(a, 120, -4, 10, 55).fade(a, 180).end(200);
			}
			case "strike" -> {
				if (b >= 0) {
					st.place(b, st.at(0, 0));
				}
				st.place(a, st.at(0, -4));
				st.face(a, 0, 0, 0).walk(a, 15, 0, -1.2, 25).swing(a, 45).swing(a, 55).fall(b, 60).face(a, 90, 5, 6).walk(a, 105, 6, 10, 50).fade(a, 165)
					.fade(b, 175).end(195);
			}
			case "meet" -> {
				st.place(a, st.at(-6, 0));
				st.place(b, st.at(6, 0));
				st.walk(a, 10, -1, 0, 40).walk(b, 14, 1, 0, 40).face(a, 56, 1, 0).face(b, 56, -1, 0);
				for (int k = 0; k < 4; k++) {
					st.swing(k % 2 == 0 ? a : b, 65 + k * 14);
				}
				st.walk(a, 130, -7, 6, 45).walk(b, 135, 7, 6, 45).fade(a, 180).fade(b, 182).end(200);
			}
			case "watch" -> {
				st.place(a, st.at(-4, -2));
				st.face(a, 0, 0, 0).face(a, 60, 0, 6).face(a, 90, 0, 0).walk(a, 130, -8, -8, 45).fade(a, 180).end(200);
			}
			case "dig" -> {
				st.place(a, st.at(0, -1));
				st.face(a, 0, 0, 0).crouch(a, 10, true);
				for (int k = 0; k < 6; k++) {
					st.swing(a, 20 + k * 15);
				}
				st.crouch(a, 115, false).walk(a, 125, 5, -8, 45).fade(a, 175).end(195);
			}
			case "bar" -> {
				st.place(a, st.at(-3, -5));
				st.walk(a, 10, 0, -1, 35).swing(a, 50).crouch(a, 58, true).crouch(a, 70, false).face(a, 80, 0, -6).walk(a, 95, 0, 6, 45).fade(a, 160).end(180);
				if (b >= 0) {
					st.place(b, st.at(0, 8));
					st.face(b, 0, 0, 0).fade(b, 165);
				}
			}
			case "douse" -> {
				st.place(a, st.at(0, -4));
				st.walk(a, 10, 0, -1, 30).swing(a, 48).smoke(50, st.at(0, 0), 60).swing(a, 62).swing(a, 76).face(a, 100, 0, -6).walk(a, 110, -3, -9, 45)
					.fade(a, 165).end(185);
			}
			default -> {
				// write: sat to it, working a long while, and up
				st.place(a, st.at(0, -1));
				st.face(a, 0, 0, 0).crouch(a, 10, true);
				for (int k = 0; k < 8; k++) {
					st.swing(a, 25 + k * 12);
				}
				st.crouch(a, 130, false).walk(a, 140, -5, -6, 40).fade(a, 185).end(200);
			}
		}
	}

	/** Whether {@code act} is one {@link #act} plays. */
	static boolean playable(String act) {
		return Set.of("lead", "take", "strike", "meet", "watch", "dig", "bar", "douse", "write").contains(act);
	}
}
