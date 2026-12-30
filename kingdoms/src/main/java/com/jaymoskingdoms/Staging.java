package com.jaymoskingdoms;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * The cutscene engine: the acted part of a story scene ({@link StoryScenes}). Andy (2026-12-28): "Can we build a reliable
 * in game cutscene engine for things like this, so your character can act things out without your direct input, and there
 * are scripted scenes that play out reliably because of?"
 * <p>
 * A scene's node may have {@code play}, a list of cues (who walks where, what they say and do, where the camera is), and the
 * player's own body is one of the cast ({@code you}). docs/Cutscenes.md has every cue. What makes it play out the same
 * every time:
 * <ul>
 * <li><b>Nothing is left to a mob's own mind.</b> Everyone's way is worked out whole before the piece begins
 * ({@link SceneRoute}) and where they are is only a matter of the clock ({@link SceneTrack}). Their own AI is stopped while
 * they're on ({@link #held}); it isn't switched off on them, so nothing is left stuck if the game stops halfway.</li>
 * <li><b>One clock.</b> The server's ticks run it. Nothing waits for someone to arrive, for a click, or for a player's
 * game.</li>
 * <li><b>Nobody is missing.</b> One of the cast who isn't there (dead, gone, not loaded) is played by a stand-in brought on
 * for it, and gone after. No way through to a mark: a dark moment, and they're stood there.</li>
 * <li><b>Skipping changes nothing.</b> The end of a piece is asked of the same tracks, and everything in it that matters is
 * done ({@link #settle}).</li>
 * <li><b>Nothing breaks in.</b> Neither the players nor the cast can be hurt, and nothing outside goes for them.</li>
 * </ul>
 */
public final class Staging {
	/** How fast one walks, runs and creeps in a scene (blocks a tick). */
	static final double WALK = 0.15, RUN = 0.26, CREEP = 0.07;
	/** How near one who walks up to somebody stops (blocks). */
	static final double NEAR = 1.7;
	/** A dark moment to set a scene, and one that hides a cut: how long (ticks), and how far into it things change. */
	static final int DARK_SET = 24, SET_AT = 11, DARK_CUT = 16, CUT_AT = 8;
	/** A line's time on screen: at the least and most (ticks), and for each letter once it's out. */
	static final int LINE_LEAST = 45, LINE_MOST = 280;
	static final double LINE_LETTER = 1.05, LINE_HOLD = 26.0;
	/** Someone further than this from the stage isn't fetched for it: a stand-in plays them (blocks). */
	static final double FETCH = 64.0;
	/** A player's body this far from where it should be while standing is put right (blocks). */
	static final double ASTRAY = 0.9, ASTRAY_WALKING = 3.5;
	/** What marks a stand-in, so one left behind by a stopped game is cleared away. */
	static final String TAG = "jaymoskingdoms.scene_stand_in";
	/** The roles that are players: whoever the scene is for, and the one with them. */
	public static final String YOU = "you", ALLY = "ally";

	/** One of the cast as the scene's file has them ({@code cast}). */
	record Part(String role, String at, String name, String type, boolean female, boolean child, String head, String holds, boolean maybe) {
	}

	/** A spot measured from the middle of the stage: blocks ahead, to the right, up, and which way it faces (degrees from ahead). */
	record Mark(double ahead, double side, double up, float face) {
	}

	/** One of the cast on the stage. */
	static final class Actor {
		final Part part;
		final LivingEntity body;
		final boolean standIn;
		SceneTrack track;
		@Nullable ItemStack hadInHand;
		boolean gone;

		Actor(Part part, LivingEntity body, boolean standIn) {
			this.part = part;
			this.body = body;
			this.standIn = standIn;
			this.track = new SceneTrack(body.getX(), body.getY(), body.getZ(), body.getYRot(), 0.0F);
		}
	}

	/** A blow landed shakes the camera this much, a guarded one this much, for this long (ticks); how long a path shot travels. */
	private static final float BLOW_SHAKE = 0.6F, BLOW_SHAKE_GUARDED = 0.4F;
	private static final int BLOW_SHAKE_TICKS = 12, PATH_TICKS = 60;

	/** Something done at a moment of the piece: {@code lasts} for what must be so after it, watched or skipped. */
	private record Beat(int at, boolean lasts, Runnable run) {
	}

	/** A line on screen from {@code start} for {@code ticks}. */
	public record Line(int start, int ticks, Component speaker, int color, Component text) {
	}

	/**
	 * Where the camera is from {@code start}: {@code kind} (two, over, close, wide, low, high, track, back, still, eyes, path) on entity
	 * {@code on} with {@code with} beside it (-1: nobody), from {@code from} for a still one; {@code out} how much further or
	 * nearer than usual, {@code glide} for no cut. A {@code path} shot travels {@code way} in {@code time} ticks.
	 */
	public record Shot(int start, String kind, int on, int with, Vec3 from, float out, boolean glide, List<Vec3> way, int time) {
	}

	/** The camera is shaken from {@code start}, dying away over {@code ticks}: {@code strength} 1 is a great blow. */
	public record Shake(int start, int ticks, float strength) {
	}

	/** Dark from {@code start} for {@code ticks}, in and out of it. */
	public record Dark(int start, int ticks) {
	}

	/**
	 * Server → a watching player: a piece begins now. Who is on the stage, how this player's own body moves through it (null:
	 * they only watch), what is said, where the camera is.
	 */
	public record Reel(String scene, String node, int total, List<Integer> cast, @Nullable SceneTrack yours, List<Line> lines, List<Shot> shots, List<Dark> darks,
		List<Shake> shakes)
		implements CustomPacketPayload {
		public static final Type<Reel> TYPE = new Type<>(JaymosKingdoms.id("scene_reel"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Reel> CODEC = CustomPacketPayload.codec(Reel::write, Reel::read);

		private void write(RegistryFriendlyByteBuf buf) {
			buf.writeUtf(this.scene);
			buf.writeUtf(this.node);
			buf.writeVarInt(this.total);
			buf.writeVarInt(this.cast.size());
			for (int id : this.cast) {
				buf.writeVarInt(id);
			}
			buf.writeBoolean(this.yours != null);
			if (this.yours != null) {
				writeTrack(buf, this.yours);
			}
			buf.writeVarInt(this.lines.size());
			for (Line l : this.lines) {
				buf.writeVarInt(l.start);
				buf.writeVarInt(l.ticks);
				ComponentSerialization.STREAM_CODEC.encode(buf, l.speaker);
				buf.writeInt(l.color);
				ComponentSerialization.STREAM_CODEC.encode(buf, l.text);
			}
			buf.writeVarInt(this.shots.size());
			for (Shot s : this.shots) {
				buf.writeVarInt(s.start);
				buf.writeUtf(s.kind);
				buf.writeVarInt(s.on + 1);
				buf.writeVarInt(s.with + 1);
				Vec3.STREAM_CODEC.encode(buf, s.from);
				buf.writeFloat(s.out);
				buf.writeBoolean(s.glide);
				buf.writeVarInt(s.way.size());
				for (Vec3 at : s.way) {
					Vec3.STREAM_CODEC.encode(buf, at);
				}
				buf.writeVarInt(s.time);
			}
			buf.writeVarInt(this.darks.size());
			for (Dark d : this.darks) {
				buf.writeVarInt(d.start);
				buf.writeVarInt(d.ticks);
			}
			buf.writeVarInt(this.shakes.size());
			for (Shake s : this.shakes) {
				buf.writeVarInt(s.start);
				buf.writeVarInt(s.ticks);
				buf.writeFloat(s.strength);
			}
		}

		private static Reel read(RegistryFriendlyByteBuf buf) {
			String scene = buf.readUtf(), node = buf.readUtf();
			int total = buf.readVarInt();
			List<Integer> cast = new ArrayList<>();
			for (int n = buf.readVarInt(); n > 0; n--) {
				cast.add(buf.readVarInt());
			}
			SceneTrack yours = buf.readBoolean() ? readTrack(buf) : null;
			List<Line> lines = new ArrayList<>();
			for (int n = buf.readVarInt(); n > 0; n--) {
				lines.add(new Line(buf.readVarInt(), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readInt(),
					ComponentSerialization.STREAM_CODEC.decode(buf)));
			}
			List<Shot> shots = new ArrayList<>();
			for (int n = buf.readVarInt(); n > 0; n--) {
				int start = buf.readVarInt();
				String kind = buf.readUtf();
				int on = buf.readVarInt() - 1, with = buf.readVarInt() - 1;
				Vec3 from = Vec3.STREAM_CODEC.decode(buf);
				float out = buf.readFloat();
				boolean glide = buf.readBoolean();
				List<Vec3> way = new ArrayList<>();
				for (int p = buf.readVarInt(); p > 0; p--) {
					way.add(Vec3.STREAM_CODEC.decode(buf));
				}
				shots.add(new Shot(start, kind, on, with, from, out, glide, way, buf.readVarInt()));
			}
			List<Dark> darks = new ArrayList<>();
			for (int n = buf.readVarInt(); n > 0; n--) {
				darks.add(new Dark(buf.readVarInt(), buf.readVarInt()));
			}
			List<Shake> shakes = new ArrayList<>();
			for (int n = buf.readVarInt(); n > 0; n--) {
				shakes.add(new Shake(buf.readVarInt(), buf.readVarInt(), buf.readFloat()));
			}
			return new Reel(scene, node, total, cast, yours, lines, shots, darks, shakes);
		}

		private static void writeTrack(RegistryFriendlyByteBuf buf, SceneTrack t) {
			buf.writeDouble(t.x);
			buf.writeDouble(t.y);
			buf.writeDouble(t.z);
			buf.writeFloat(t.yaw);
			buf.writeFloat(t.pitch);
			buf.writeVarInt(t.events().size());
			for (SceneTrack.Event event : t.events()) {
				buf.writeVarInt(event.start());
				switch (event) {
					case SceneTrack.Leg leg -> {
						buf.writeByte(0);
						buf.writeVarInt(leg.ticks());
						buf.writeVarInt(leg.way().points().length);
						for (double[] p : leg.way().points()) {
							buf.writeDouble(p[0]);
							buf.writeDouble(p[1]);
							buf.writeDouble(p[2]);
						}
					}
					case SceneTrack.Turn turn -> {
						buf.writeByte(1);
						buf.writeVarInt(turn.ticks());
						buf.writeFloat(turn.yaw());
						buf.writeFloat(turn.pitch());
					}
					case SceneTrack.Put put -> {
						buf.writeByte(2);
						buf.writeDouble(put.x());
						buf.writeDouble(put.y());
						buf.writeDouble(put.z());
						buf.writeFloat(put.yaw());
					}
				}
			}
		}

		private static SceneTrack readTrack(RegistryFriendlyByteBuf buf) {
			SceneTrack t = new SceneTrack(buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat(), buf.readFloat());
			for (int n = buf.readVarInt(); n > 0; n--) {
				int start = buf.readVarInt();
				switch (buf.readByte()) {
					case 0 -> {
						int ticks = buf.readVarInt();
						List<double[]> points = new ArrayList<>();
						for (int p = buf.readVarInt(); p > 0; p--) {
							points.add(new double[] {buf.readDouble(), buf.readDouble(), buf.readDouble()});
						}
						t.add(new SceneTrack.Leg(start, ticks, SceneRoute.of(points)));
					}
					case 1 -> t.add(new SceneTrack.Turn(start, buf.readVarInt(), buf.readFloat(), buf.readFloat()));
					default -> t.add(new SceneTrack.Put(start, buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readFloat()));
				}
			}
			return t;
		}

		@Override
		public Type<Reel> type() {
			return TYPE;
		}
	}

	/** Everyone on a stage now, players and all: they can't be hurt; the mobs among them stand by the scene, not their own minds. */
	private static final Set<UUID> ON = new HashSet<>();
	/** Stand-ins out now. */
	private static final Set<UUID> STAND_INS = new HashSet<>();

	private final StoryScenes.Scene scene;
	private final ServerLevel level;
	/** The middle of the stage, on the ground, and which way is ahead (the game's yaw). */
	private final Vec3 middle;
	private final float ahead;
	private final Map<String, Actor> actors = new LinkedHashMap<>();
	/** The players watching, whoever it's for first. */
	private final List<ServerPlayer> watching;
	private boolean set, over;

	// the piece on now
	private final List<Beat> beats = new ArrayList<>();
	private int clock, total, next, looked;
	private boolean playing;

	private Staging(StoryScenes.Scene scene, ServerLevel level, Vec3 middle, float ahead, List<ServerPlayer> watching) {
		this.scene = scene;
		this.level = level;
		this.middle = middle;
		this.ahead = ahead;
		this.watching = watching;
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Reel.TYPE, Reel.CODEC);
		SceneActs.register();
		// nothing hurts anyone on a stage (StoryScenes says the same for its players)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> ON.isEmpty() || !ON.contains(entity.getUUID()));
		// a stand-in saved with the world (it was stopped mid-scene) is cleared away as it comes back
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && !STAND_INS.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ON.clear();
			STAND_INS.clear();
		});
	}

	/**
	 * {@code mob} is brought on outside a cutscene ({@link NightPlay}): nothing of its own is done, it can't be hurt and nothing goes
	 * for it, until {@link #exit}. {@code standIn}: made for it, so one left behind by a stopped game is cleared away.
	 */
	static void enter(Mob mob, boolean standIn) {
		ON.add(mob.getUUID());
		if (standIn) {
			STAND_INS.add(mob.getUUID());
			mob.addTag(TAG);
		}
		mob.getNavigation().stop();
		mob.setTarget(null);
	}

	static void exit(Mob mob) {
		ON.remove(mob.getUUID());
		STAND_INS.remove(mob.getUUID());
	}

	/** Whether {@code mob} is on a stage: its own AI doesn't run ({@code mixin.SceneHoldMixin}). */
	public static boolean held(Mob mob) {
		return !ON.isEmpty() && ON.contains(mob.getUUID());
	}

	/** Whether {@code attacker} leaves {@code target} be: either is on a stage. */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		return !ON.isEmpty() && (ON.contains(target.getUUID()) || ON.contains(attacker.getUUID()));
	}

	// ---- the stage ---------------------------------------------------------------------------------------------------------

	/**
	 * A stage for {@code scene} with its middle at {@code middle}, {@code ahead} being the way it faces (a yaw). {@code cast}
	 * has who plays which role; a role it leaves out, or whose person is gone, gets a stand-in. Null, with nothing changed, if
	 * somebody it can't do without can't be had.
	 */
	static @Nullable Staging set(StoryScenes.Scene scene, List<ServerPlayer> watching, Vec3 middle, float ahead, Map<String, LivingEntity> cast) {
		ServerLevel level = watching.get(0).level();
		BlockPos ground = Construction.standable(level, BlockPos.containing(middle), 3);
		Staging stage = new Staging(scene, level, new Vec3(middle.x, ground.getY(), middle.z), ahead, watching);
		stage.actors.put(YOU, new Actor(part(YOU, scene), watching.get(0), false));
		if (watching.size() > 1) {
			stage.actors.put(ALLY, new Actor(part(ALLY, scene), watching.get(1), false));
		}
		for (Part part : scene.cast().values()) {
			if (part.role().equals(YOU) || part.role().equals(ALLY)) {
				continue;
			}
			LivingEntity body = cast.get(part.role());
			boolean fit = body != null && body.isAlive() && !body.isRemoved() && body.level() == level && !ON.contains(body.getUUID())
				&& body.position().distanceTo(stage.middle) < FETCH;
			if (!fit && part.maybe()) {
				continue;
			}
			LivingEntity played = fit ? body : stage.standIn(part, body);
			if (played == null) {
				JaymosKingdoms.LOGGER.warn("Cutscene {}: nobody to play {}; it doesn't begin", scene.id(), part.role());
				stage.strike();
				return null;
			}
			stage.actors.put(part.role(), new Actor(part, played, !fit));
		}
		for (Actor a : stage.actors.values()) {
			ON.add(a.body.getUUID());
			if (a.body.isPassenger()) {
				a.body.stopRiding();
			}
			if (a.body instanceof ServerPlayer p) {
				if (p.getAbilities().flying) {
					p.getAbilities().flying = false;
					p.onUpdateAbilities();
				}
			} else if (a.body instanceof Mob mob) {
				mob.getNavigation().stop();
				mob.setTarget(null);
			}
		}
		return stage;
	}

	private static Part part(String role, StoryScenes.Scene scene) {
		Part p = scene.cast().get(role);
		return p != null ? p : new Part(role, "", "", "", false, false, "", "", true);
	}

	/** Somebody brought on to play {@code part} (in place of {@code body}, whose name they go by, if there was one). */
	private @Nullable LivingEntity standIn(Part part, @Nullable LivingEntity body) {
		Mark mark = this.scene.marks().get(part.at());
		Vec3 at = mark == null ? this.middle : spot(mark);
		LivingEntity made = null;
		Identifier type = Identifier.tryParse(part.type());
		if (!part.type().isEmpty() && type != null) {
			EntityType<?> kind = BuiltInRegistries.ENTITY_TYPE.getOptional(type).orElse(null);
			Entity e = kind == null ? null : kind.spawn(this.level, BlockPos.containing(at), EntitySpawnReason.EVENT);
			made = e instanceof LivingEntity l ? l : null;
			if (e != null && made == null) {
				e.discard();
			}
		}
		if (made == null) {
			String name = body != null ? body.getName().getString() : part.name().isEmpty() ? "" : Component.translatable(part.name()).getString();
			made = McaCompat.talePerson(this.level, at, null, part.female() ? Boolean.TRUE : Boolean.FALSE, name, false);
		}
		if (made == null) {
			return null;
		}
		STAND_INS.add(made.getUUID());
		made.addTag(TAG);
		if (made instanceof Mob mob) {
			mob.setPersistenceRequired();
		}
		if (part.child() && made instanceof Villager v) {
			v.setAge(-24000 * 5);
		}
		if (!part.head().isEmpty()) {
			made.setItemSlot(EquipmentSlot.HEAD, new ItemStack(TaleScenes.item(part.head())));
		}
		if (!part.holds().isEmpty()) {
			made.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(TaleScenes.item(part.holds())));
		}
		return made;
	}

	/** Whether this piece's players are all still here to see it. */
	private List<ServerPlayer> here() {
		return this.watching.stream().filter(p -> !p.isRemoved() && p.level() == this.level).toList();
	}

	@Nullable LivingEntity body(String role) {
		Actor a = this.actors.get(role);
		return a == null || a.gone ? null : a.body;
	}

	/** What {@code role} is called on screen. */
	Component name(String role) {
		Actor a = this.actors.get(role);
		if (a == null) {
			return Component.empty();
		}
		if (a.body instanceof ServerPlayer) {
			// (a player goes by their character's name, never their account's)
			return CharacterNames.nameOf(a.body);
		}
		return !a.part.name().isEmpty() && (a.standIn || a.part.type().isEmpty()) ? Component.translatable(a.part.name()) : a.body.getName();
	}

	/** Where {@code mark} is, in the air (for an elevated sightline mark). */
	private Vec3 airSpot(Mark mark) {
		Vec3 fore = Vec3.directionFromRotation(0.0F, this.ahead), right = new Vec3(-fore.z, 0.0, fore.x);
		return this.middle.add(fore.scale(mark.ahead())).add(right.scale(mark.side())).add(0.0, mark.up(), 0.0);
	}

	/** Where {@code mark} is, on the ground there. */
	private Vec3 spot(Mark mark) {
		return grounded(airSpot(mark));
	}

	/** {@code at}, if one can stand there; else the nearest spot that will do. */
	private Vec3 grounded(Vec3 at) {
		SceneRoute.Ground ground = ground(this.level);
		int x = Mth.floor(at.x), z = Mth.floor(at.z);
		for (int dy : new int[] {0, 1, -1, 2, -2, 3, -3}) {
			double floor = ground.floor(x, Mth.floor(at.y) + dy, z);
			if (!Double.isNaN(floor)) {
				return new Vec3(at.x, floor, at.z);
			}
		}
		BlockPos near = Construction.standable(this.level, BlockPos.containing(at), 4);
		double floor = ground.floor(near.getX(), near.getY(), near.getZ());
		return new Vec3(near.getX() + 0.5, Double.isNaN(floor) ? near.getY() : floor, near.getZ() + 0.5);
	}

	/** The world's ground, as a way through it needs it. */
	static SceneRoute.Ground ground(ServerLevel level) {
		return new SceneRoute.Ground() {
			private VoxelShape shape(int x, int y, int z) {
				BlockPos at = new BlockPos(x, y, z);
				return level.getBlockState(at).getCollisionShape(level, at);
			}

			@Override
			public double floor(int x, int y, int z) {
				if (!level.getFluidState(new BlockPos(x, y, z)).isEmpty()) {
					return Double.NaN;
				}
				VoxelShape in = shape(x, y, z);
				double up = in.isEmpty() ? 0.0 : in.max(Direction.Axis.Y);
				if (up > 0.95 || !clear(x, y + 1, z) || up > 0.2 && !clear(x, y + 2, z)) {
					return Double.NaN;
				}
				if (up > 0.0) {
					return y + up;
				}
				VoxelShape under = shape(x, y - 1, z);
				return !under.isEmpty() && Math.abs(under.max(Direction.Axis.Y) - 1.0) < 1.0E-3 ? y : Double.NaN;
			}

			@Override
			public boolean clear(int x, int y, int z) {
				return shape(x, y, z).isEmpty();
			}
		};
	}

	// ---- a piece -----------------------------------------------------------------------------------------------------------

	private final List<Line> lines = new ArrayList<>();
	private final List<Shot> shots = new ArrayList<>();
	private final List<Dark> darks = new ArrayList<>();
	private final List<Shake> shakes = new ArrayList<>();

	/**
	 * Begins {@code node}'s piece: its cues laid out on the clock, every way worked out, and the reel sent to whoever watches.
	 * {@code lead}: how long to wait first (your own answer still being said). False if there's nothing to play.
	 */
	boolean open(StoryScenes.Node node, int lead) {
		boolean opening = !this.set && this.scene.cast().values().stream().anyMatch(p -> !p.at().isEmpty());
		this.set = true;
		if (node.play().isEmpty() && !opening) {
			return false;
		}
		this.beats.clear();
		this.lines.clear();
		this.shots.clear();
		this.darks.clear();
		this.shakes.clear();
		this.clock = 0;
		this.next = 0;
		for (Actor a : this.actors.values()) {
			SceneTrack.Place at = a.track.at(Integer.MAX_VALUE);
			a.track = new SceneTrack(at.x(), at.y(), at.z(), at.yaw(), at.pitch());
		}
		int start = Math.max(0, lead);
		if (opening) {
			// a dark moment, and everyone's stood on their marks as it lifts
			this.darks.add(new Dark(start, DARK_SET));
			for (Actor a : this.actors.values()) {
				Mark mark = this.scene.marks().get(a.part.at());
				if (mark != null) {
					put(a, start + SET_AT, spot(mark), this.ahead + mark.face());
				}
			}
			start += DARK_SET - 6;
		}
		int before = start, end = start, last = start;
		for (JsonObject cue : node.play()) {
			int from = cue.has("at_tick") ? start + Tale.number(cue, "at_tick", 0)
				: (Tale.flag(cue, "together") ? before : Tale.flag(cue, "after_all") ? last : end) + Tale.number(cue, "wait", 0);
			int took = lay(cue, Math.max(0, from));
			before = from;
			end = from + took;
			last = Math.max(last, end);
		}
		this.total = Math.max(1, last);
		this.beats.sort((a, b) -> Integer.compare(a.at, b.at));
		this.playing = true;
		List<Integer> ids = this.actors.values().stream().map(a -> a.body.getId()).toList();
		for (ServerPlayer p : here()) {
			if (ServerPlayNetworking.canSend(p, Reel.TYPE)) {
				SceneTrack yours = this.actors.values().stream().filter(a -> a.body == p).map(a -> a.track).findFirst().orElse(null);
				ServerPlayNetworking.send(p, new Reel(this.scene.id(), node.id(), this.total, ids, yours, List.copyOf(this.lines), List.copyOf(this.shots), List.copyOf(this.darks), List.copyOf(this.shakes)));
			}
		}
		return true;
	}

	/** How long the piece on now takes (ticks), and how far into it the clock is. */
	int total() {
		return this.total;
	}

	int clock() {
		return this.clock;
	}

	boolean playing() {
		return this.playing;
	}

	/** Where {@code role} will be at the end of the piece laid out last. */
	SceneTrack.Place endOf(String role) {
		return this.actors.get(role).track.at(Integer.MAX_VALUE);
	}

	private void put(Actor a, int at, Vec3 spot, float yaw) {
		a.track.add(new SceneTrack.Put(at, spot.x, spot.y, spot.z, yaw));
	}

	/** One cue laid on the clock from {@code from}; how long it takes (ticks). */
	private int lay(JsonObject cue, int from) {
		String op = Tale.string(cue, "do", "");
		Actor who = this.actors.get(Tale.string(cue, "who", YOU));
		boolean needsWho = Set.of("walk", "face", "act", "rest", "say", "strike", "hold", "put", "leave").contains(op);
		if (needsWho && (who == null || who.gone)) {
			// (someone the scene can do without, and who isn't here)
			return 0;
		}
		switch (op) {
			case "pause" -> {
				return Tale.number(cue, "ticks", 20);
			}
			case "walk", "leave" -> {
				Vec3 to = target(cue, "to", who, from, op.equals("leave") ? 0.0 : Tale.decimal(cue, "near", NEAR));
				if (to == null) {
					return 0;
				}
				SceneTrack.Place now = who.track.at(from);
				SceneRoute way = SceneRoute.find(ground(this.level), now.x(), now.y(), now.z(), to.x, to.y, to.z);
				double pace = switch (Tale.string(cue, "pace", "walk")) {
					case "run" -> RUN;
					case "creep" -> CREEP;
					default -> WALK;
				};
				int took;
				if (way == null) {
					// no way there on foot: a dark moment, and they're there
					took = DARK_CUT;
					this.darks.add(new Dark(from, DARK_CUT));
					put(who, from + CUT_AT, to, now.yaw());
				} else {
					took = cue.has("ticks") ? Tale.number(cue, "ticks", 40) : Mth.ceil(way.length() / pace) + 4;
					if (way.length() > 0.05) {
						who.track.add(new SceneTrack.Leg(from, took, way));
					}
				}
				Mark mark = this.scene.marks().get(Tale.string(cue, "to", ""));
				if (cue.has("face")) {
					turn(who, cue, "face", from + took, 8);
				} else if (mark != null && op.equals("walk")) {
					who.track.add(new SceneTrack.Turn(from + took, 8, this.ahead + mark.face(), 0.0F));
				}
				if (op.equals("leave")) {
					Actor leaver = who;
					this.beats.add(new Beat(from + took, true, () -> goes(leaver)));
				}
				return took;
			}
			case "put" -> {
				Vec3 to = target(cue, "to", who, from, 0.0);
				Mark mark = this.scene.marks().get(Tale.string(cue, "to", ""));
				if (to != null) {
					put(who, from, to, mark != null ? this.ahead + mark.face() : who.track.at(from).yaw());
				}
				return 0;
			}
			case "face" -> {
				int ticks = Tale.number(cue, "ticks", 9);
				turn(who, cue, "at", from, ticks);
				return ticks;
			}
			case "say" -> {
				Component text = words(cue, "line");
				int ticks = cue.has("ticks") ? Tale.number(cue, "ticks", LINE_LEAST)
					: Mth.clamp((int)(text.getString().length() * LINE_LETTER + LINE_HOLD), LINE_LEAST, LINE_MOST);
				String role = who.part.role();
				boolean you = who.body instanceof ServerPlayer;
				this.lines.add(new Line(from, ticks, name(role), you ? 0xB0C8FF : this.scene.color(), text));
				if (!Tale.flag(cue, "still")) {
					Chats.Emote emote = SceneActs.emote(Tale.string(cue, "gesture", "gesture"));
					LivingEntity body = who.body;
					this.beats.add(new Beat(from + 2, false, () -> SceneActs.gesture(this.level, body, emote == null ? Chats.Emote.GESTURE : emote)));
				}
				return ticks;
			}
			case "act" -> {
				String pose = Tale.string(cue, "pose", "");
				LivingEntity body = who.body;
				SceneActs.Act act = SceneActs.act(pose);
				if (act != null) {
					int ticks = Tale.number(cue, "ticks", act.kept ? 0 : act.ticks);
					this.beats.add(new Beat(from, act.kept && ticks == 0, () -> SceneActs.play(body, act, ticks)));
					return ticks == 0 ? act.ticks : ticks;
				}
				Chats.Emote emote = SceneActs.emote(pose);
				if (emote == null) {
					JaymosKingdoms.LOGGER.warn("Cutscene {}: no pose '{}'", this.scene.id(), pose);
					return 0;
				}
				this.beats.add(new Beat(from, false, () -> SceneActs.gesture(this.level, body, emote)));
				return Tale.number(cue, "ticks", emote.ticks);
			}
			case "rest" -> {
				LivingEntity body = who.body;
				this.beats.add(new Beat(from, true, () -> SceneActs.rest(body)));
				return 10;
			}
			case "strike" -> {
				Actor at = this.actors.get(Tale.string(cue, "at", ""));
				LivingEntity body = who.body;
				if (at != null) {
					turnTo(who, at, from, 4);
				}
				this.beats.add(new Beat(from + 3, false, () -> SceneActs.play(body, SceneActs.Act.STRIKE, SceneActs.Act.STRIKE.ticks)));
				if (at != null) {
					boolean guarded = Tale.flag(cue, "guarded"), misses = Tale.flag(cue, "misses");
					if (!misses) {
						this.shakes.add(new Shake(from + 3 + SceneActs.BLOW, BLOW_SHAKE_TICKS, guarded ? BLOW_SHAKE_GUARDED : BLOW_SHAKE));
					}
					LivingEntity hit = at.body;
					if (guarded) {
						this.beats.add(new Beat(from + 4, false, () -> SceneActs.play(hit, SceneActs.Act.GUARD, SceneActs.Act.STRIKE.ticks)));
					}
					this.beats.add(new Beat(from + 3 + SceneActs.BLOW, false, () -> {
						sound(misses ? SoundEvents.PLAYER_ATTACK_SWEEP : guarded ? SoundEvents.SHIELD_BLOCK.value() : SoundEvents.PLAYER_ATTACK_STRONG, hit.position(), 1.0F, 0.9F);
						if (!misses && !guarded) {
							SceneActs.play(hit, SceneActs.Act.STAGGER, SceneActs.Act.STAGGER.ticks);
							TaleScenes.particles(this.level, "sparks", hit.getEyePosition(), 6);
						}
					}));
				}
				return SceneActs.Act.STRIKE.ticks + 3;
			}
			case "hold" -> {
				Actor holder = who;
				String item = Tale.string(cue, "item", "");
				this.beats.add(new Beat(from, true, () -> hold(holder, item)));
				return 0;
			}
			case "sound" -> {
				Identifier id = Identifier.tryParse(Tale.string(cue, "sound", ""));
				SoundEvent sound = id == null ? null : BuiltInRegistries.SOUND_EVENT.getOptional(id).orElse(null);
				Vec3 at = target(cue, "at", null, from, 0.0);
				if (sound != null) {
					Vec3 where = at == null ? this.middle : at;
					float volume = (float)Tale.decimal(cue, "volume", 1.0), pitch = (float)Tale.decimal(cue, "pitch", 1.0);
					this.beats.add(new Beat(from, false, () -> sound(sound, where, volume, pitch)));
				}
				return 0;
			}
			case "particles" -> {
				Vec3 at = target(cue, "at", null, from, 0.0);
				if (at != null) {
					Vec3 where = at.add(0.0, Tale.decimal(cue, "up", 1.0), 0.0);
					this.beats.add(new Beat(from, false, () -> TaleScenes.particles(this.level, Tale.string(cue, "kind", "smoke"), where, Tale.number(cue, "count", 12))));
				}
				return 0;
			}
			case "dark" -> {
				int ticks = Tale.number(cue, "ticks", DARK_CUT);
				this.darks.add(new Dark(from, ticks));
				return Tale.flag(cue, "through") ? ticks / 2 : ticks;
			}
			case "shot" -> {
				Actor on = this.actors.get(Tale.string(cue, "on", YOU)), with = this.actors.get(Tale.string(cue, "with", ""));
				Mark still = this.scene.marks().get(Tale.string(cue, "from", ""));
				Vec3 at = still == null ? Vec3.ZERO : spot(still).add(0.0, Tale.decimal(cue, "up", 1.6), 0.0);
				List<Vec3> way = new ArrayList<>();
				List<String> through = Tale.strings(cue.get("through"));
				double low = Tale.decimal(cue, "up", 1.6), high = Tale.decimal(cue, "up_to", low);
				for (int i = 0; i < through.size(); i++) {
					Mark mark = this.scene.marks().get(through.get(i));
					if (mark != null) {
						way.add(spot(mark).add(0.0, Mth.lerp(i / Math.max(1.0, through.size() - 1.0), low, high), 0.0));
					}
				}
				if (on != null) {
					String usual = !way.isEmpty() ? "path" : still != null ? "still" : "two";
					this.shots.add(new Shot(from, Tale.string(cue, "kind", usual), on.body.getId(), with == null ? -1 : with.body.getId(), at,
						(float)Tale.decimal(cue, "out", 1.0), Tale.flag(cue, "glide"), way, Math.max(1, Tale.number(cue, "time", PATH_TICKS))));
				}
				return Tale.number(cue, "ticks", 0);
			}
			case "shake" -> {
				this.shakes.add(new Shake(from, Math.max(1, Tale.number(cue, "ticks", BLOW_SHAKE_TICKS)), (float)Tale.decimal(cue, "strength", BLOW_SHAKE)));
				return 0;
			}
			case "outcome" -> {
				String hook = Tale.string(cue, "run", "");
				this.beats.add(new Beat(from, true, () -> StoryScenes.hook(this.watching.get(0), hook)));
				return 0;
			}
			default -> {
				JaymosKingdoms.LOGGER.warn("Cutscene {}: no cue '{}'", this.scene.id(), op);
				return 0;
			}
		}
	}

	/** The words at {@code key}, with the names of the roles in {@code names} filled in. */
	Component words(JsonObject in, String key) {
		return words(Tale.string(in, key, ""), Tale.strings(in.get("names")));
	}

	Component words(String key, List<String> roles) {
		return Component.translatable(key, roles.stream().map(this::name).toArray());
	}

	/** Where {@code key} of {@code cue} says: a mark, or somebody ({@code near} short of them, for one walking up). */
	private @Nullable Vec3 target(JsonObject cue, String key, @Nullable Actor walker, int from, double near) {
		String name = Tale.string(cue, key, "");
		Mark mark = this.scene.marks().get(name);
		if (mark != null) {
			return spot(mark);
		}
		Actor other = this.actors.get(name);
		if (other == null) {
			if (!name.isEmpty()) {
				JaymosKingdoms.LOGGER.warn("Cutscene {}: no mark or role '{}'", this.scene.id(), name);
			}
			return null;
		}
		SceneTrack.Place there = other.track.at(from);
		Vec3 at = new Vec3(there.x(), there.y(), there.z());
		if (walker == null || walker == other || near <= 0.0) {
			return at;
		}
		SceneTrack.Place mine = walker.track.at(from);
		Vec3 back = new Vec3(mine.x() - at.x, 0.0, mine.z() - at.z);
		if (back.length() <= near) {
			return new Vec3(mine.x(), mine.y(), mine.z());
		}
		return grounded(at.add(back.normalize().scale(near)));
	}

	private void turn(Actor who, JsonObject cue, String key, int from, int ticks) {
		String name = Tale.string(cue, key, "");
		Actor other = this.actors.get(name);
		if (other != null && other != who) {
			turnTo(who, other, from, ticks);
			return;
		}
		Mark mark = this.scene.marks().get(name);
		if (mark != null) {
			look(who, mark.up() > 3.0 ? airSpot(mark) : spot(mark).add(0.0, 1.2, 0.0), from, ticks);
		} else if (name.equals("ahead") || name.equals("away")) {
			who.track.add(new SceneTrack.Turn(from, ticks, name.equals("ahead") ? this.ahead : who.track.at(from).yaw() + 160.0F, 0.0F));
		}
	}

	private void turnTo(Actor who, Actor other, int from, int ticks) {
		SceneTrack.Place there = other.track.at(from + ticks);
		look(who, new Vec3(there.x(), there.y() + other.body.getEyeHeight(), there.z()), from, ticks);
	}

	private void look(Actor who, Vec3 at, int from, int ticks) {
		SceneTrack.Place mine = who.track.at(from);
		double x = at.x - mine.x(), y = at.y - mine.y() - who.body.getEyeHeight(), z = at.z - mine.z(), flat = Math.sqrt(x * x + z * z);
		if (flat > 0.05) {
			who.track.add(new SceneTrack.Turn(from, ticks, (float)(Math.toDegrees(Math.atan2(z, x)) - 90.0), Mth.clamp((float)-Math.toDegrees(Math.atan2(y, flat)), -50.0F, 50.0F)));
		}
	}

	private void sound(SoundEvent sound, Vec3 at, float volume, float pitch) {
		this.level.playSound(null, at.x, at.y, at.z, sound, SoundSource.NEUTRAL, volume, pitch);
	}

	/** {@code item} in {@code who}'s hand (nothing: what they had in it). A player's own hands are left alone. */
	private void hold(Actor who, String item) {
		if (who.body instanceof ServerPlayer) {
			return;
		}
		if (who.hadInHand == null) {
			who.hadInHand = who.body.getItemBySlot(EquipmentSlot.MAINHAND).copy();
		}
		who.body.setItemSlot(EquipmentSlot.MAINHAND, item.isEmpty() ? who.hadInHand.copy() : item.equals("none") ? ItemStack.EMPTY : new ItemStack(TaleScenes.item(item)));
	}

	/** {@code who} has walked off: a stand-in is gone; anyone real has their own day back. */
	private void goes(Actor who) {
		if (who.gone || who.body instanceof ServerPlayer) {
			return;
		}
		letGo(who);
		who.gone = true;
	}

	// ---- the clock --------------------------------------------------------------------------------------------------------

	/** One tick of the piece: everyone where they should be, what's due done. True once it's over. */
	boolean tick() {
		if (!this.playing) {
			stand(this.total, false);
			return false;
		}
		this.clock++;
		while (this.next < this.beats.size() && this.beats.get(this.next).at <= this.clock) {
			this.beats.get(this.next++).run.run();
			if (this.over) {
				return false;
			}
		}
		stand(this.clock, false);
		if (this.clock >= this.total) {
			this.playing = false;
			return true;
		}
		return false;
	}

	/** The piece is over now, just as if it had been watched: everyone where it leaves them, and whatever lasts done. */
	void settle() {
		if (!this.playing) {
			return;
		}
		this.clock = this.total;
		while (this.next < this.beats.size()) {
			Beat beat = this.beats.get(this.next++);
			if (beat.lasts) {
				beat.run.run();
				if (this.over) {
					return;
				}
			}
		}
		stand(this.total, true);
		this.playing = false;
	}

	/** Everyone put where they are {@code t} ticks in ({@code now}: the players too, however little they're off). */
	private void stand(int t, boolean now) {
		this.looked++;
		for (Actor a : this.actors.values()) {
			if (a.gone || a.body.isRemoved()) {
				continue;
			}
			SceneTrack.Place at = a.track.at(t);
			if (a.body instanceof ServerPlayer player) {
				// (their own game walks them; only one gone astray, or stood somewhere else at once, is put right)
				double off = player.position().distanceTo(new Vec3(at.x(), at.y(), at.z()));
				if (now ? off > 0.05 : off > ASTRAY_WALKING || !at.walking() && off > ASTRAY && this.looked % 5 == 0) {
					player.connection.teleport(at.x(), at.y(), at.z(), at.yaw(), at.pitch());
				}
				player.resetFallDistance();
				continue;
			}
			a.body.setPos(at.x(), at.y(), at.z());
			a.body.setDeltaMovement(Vec3.ZERO);
			a.body.resetFallDistance();
			a.body.setYRot(at.yaw());
			a.body.setYHeadRot(at.yaw());
			a.body.setYBodyRot(at.yaw());
			a.body.setXRot(at.pitch());
		}
	}

	private void letGo(Actor a) {
		ON.remove(a.body.getUUID());
		SceneActs.rest(a.body);
		if (a.hadInHand != null) {
			a.body.setItemSlot(EquipmentSlot.MAINHAND, a.hadInHand);
			a.hadInHand = null;
		}
		if (a.standIn) {
			STAND_INS.remove(a.body.getUUID());
			McaCompat.vanish(a.body);
		}
	}

	/** The stage cleared: stand-ins gone, everyone else let go where they stand. */
	void strike() {
		if (this.over) {
			return;
		}
		this.over = true;
		this.playing = false;
		for (Actor a : this.actors.values()) {
			if (!a.gone) {
				letGo(a);
				a.gone = true;
			}
		}
	}

	// ---- reading ----------------------------------------------------------------------------------------------------------

	static Map<String, Part> readCast(JsonObject scene) {
		Map<String, Part> out = new LinkedHashMap<>();
		JsonObject in = Tale.object(scene, "cast");
		for (String role : in.keySet()) {
			JsonObject p = Tale.object(in, role);
			out.put(role, new Part(role, Tale.string(p, "at", ""), Tale.string(p, "name", ""), Tale.string(p, "type", ""), Tale.flag(p, "female"), Tale.flag(p, "child"),
				Tale.string(p, "head", ""), Tale.string(p, "holds", ""), Tale.flag(p, "maybe")));
		}
		return out;
	}

	static Map<String, Mark> readMarks(JsonObject scene) {
		Map<String, Mark> out = new HashMap<>();
		JsonObject in = Tale.object(scene, "marks");
		for (String name : in.keySet()) {
			JsonObject m = Tale.object(in, name);
			out.put(name, new Mark(Tale.decimal(m, "ahead", 0.0), Tale.decimal(m, "side", 0.0), Tale.decimal(m, "up", 0.0), (float)Tale.decimal(m, "face", 0.0)));
		}
		return out;
	}

	static List<JsonObject> readPlay(JsonObject node) {
		return node.has("play") && node.get("play") instanceof JsonArray cues ? List.copyOf(Tale.objects(cues)) : List.of();
	}
}
