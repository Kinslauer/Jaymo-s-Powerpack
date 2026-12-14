package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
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
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Chamber-Worn's Years (Andy's Z Fighter beat sheet, CW1 to CW4): who the Keeper's trial boss is, and how a fighter
 * reaches him. A Kingdoms tale ({@code zf_chamber}) the Keeper starts once a fighter has been into the Time Chamber twice
 * ({@link #VISITS}); its steps are the ops here.
 * <ul>
 * <li><b>CW1, marks in the white</b> ({@code cw_marks}): far out from the Chamber's door stands a wall of tally marks no
 * one ever cleared ({@link #TALLY_WALL}, its own block), and at its foot a pupil's training band frayed to threads. Then
 * ({@code cw_ask}) ask the Keeper about it: he goes quiet, and says only "not today".</li>
 * <li><b>CW2, the Keeper's pupil</b> ({@code cw_story}): come back to him on the Lookout on a later night and he tells it,
 * drawing it in ki strokes over the courtyard as he goes: his best pupil went in to beat time itself and never came out
 * the same. He asks you not to pity him in the trial: "He would hate that."</li>
 * <li><b>CW3, the trial, with his name</b> ({@code cw_trial}, {@link ZFighterLookoutBoss}): for one who has heard it, the
 * trial opens with words ({@link ZFighterWords}): he knows you've been in his room. While he's spent after his great wave,
 * the hails wheel reaches him; speak calm (defuse, apologise, stand down) and he stops for the first time, and the Keeper
 * comes forward. The prize is paid as if he fell. Beat him without it and the Keeper says you didn't reach him; the trial
 * is there again tomorrow.</li>
 * <li><b>CW4, coming out</b>: the Super goes out of him, he walks to the Lookout's edge and sees the world for the first
 * time in his years: a long shot from behind him, bars, the wind ({@link ZFighterScenes#vista}). He stays there after, as
 * a second master who teaches one thing, how to hold out: the Last Stand style ({@link #talk}). Out, he's out for the
 * world ({@link #OUT}); the Keeper's daily trial stays (Andy's answer), and he steps up from the edge for it.</li>
 * </ul>
 */
public final class ZFighterChamberWorn {
	/** On the Chamber-Worn living on the Lookout (out of the trial): calm, still, talked to with a right click. */
	static final String RESIDENT = "jaymospowers_chamber_worn";
	/** The memory count of trips into the Time Chamber ({@link ZFighterSites#pass}). */
	static final String VISITS = "chamber_visits";
	/** Notes: the day the Keeper went quiet; that he told the story. */
	static final String QUIET_DAY = "cw_quiet_day", TOLD = "cw_told";
	static final String BAND_KEY = "jaymospowers_worn_band";
	static final int KI = 0xCFE8FF, GOLD = 0xFFD966, WHITE = 0xFFFFFF;

	/** The wall: this far out from the Chamber's door (north), this wide and high; the band is shown from this near, found this near. */
	static final int WALL_Z = 80, WALL_HALF = 4, WALL_HIGH = 4;
	static final double BAND_SHOWN = 40.0, WALL_FOUND = 6.0, SCRATCH_HEARD = 32.0;
	/** The Keeper hears you from this near; night on the Lookout (time of day). */
	static final double KEEPER_NEAR = 10.0, KEEPER_FIND = 32.0;
	static final long NIGHT_FROM = 13000L, NIGHT_TO = 23000L;
	/** The story: ticks between its lines, how long each drawing stays, and the walk-off that breaks it (blocks). */
	static final int STORY_GAP = 100, DRAWN = 90, STORY_LINES = 6;
	static final double STORY_LEFT = 20.0;
	/** Coming out: ticks of each part, and how long the long shot holds. */
	static final int OUT_TICKS = 520, VISTA_TICKS = 220;
	/** The edge he stands at: this far from the pole (blocks). */
	static final double EDGE = ZFighterLookout.RADIUS - 2.0;
	/** The Lookout counts as near (for his being there) this far from the pole (flat). */
	static final double LOOKOUT_NEAR = 64.0;
	/** Out before you reached him, he's met this near (blocks). */
	static final double MET_NEAR = 6.0;

	/** Out of the trial for good: he lives on the Lookout (on the overworld; saved). */
	public static final AttachmentType<Boolean> OUT = AttachmentRegistry.create(JaymosPowers.id("zfighter_chamber_worn_out"),
		builder -> builder.persistent(Codec.BOOL));

	public static Block TALLY_WALL;

	/** A beat one fighter is on. */
	private static final class Beat {
		final String op;
		final long since;
		/** (the story) 0 waiting, 1 telling, 2 told; and which telling it is, so a broken one's lines stay unsaid. */
		int phase, telling;
		boolean heard;
		@Nullable String result;

		Beat(String op, long since) {
			this.op = op;
			this.since = since;
		}
	}

	/** Coming out: the scene after he stops, for the fighter who stopped him. */
	private static final class Scene {
		final UUID player;
		final ZFighterRogue worn;
		final @Nullable LivingEntity keeper;
		final Vec3 edge;
		final float yaw;
		int ticks;

		Scene(UUID player, ZFighterRogue worn, @Nullable LivingEntity keeper, Vec3 edge, float yaw) {
			this.player = player;
			this.worn = worn;
			this.keeper = keeper;
			this.edge = edge;
			this.yaw = yaw;
		}
	}

	private static final Map<UUID, Beat> BEATS = new HashMap<>();
	private static final Map<UUID, Scene> SCENES = new HashMap<>();

	private ZFighterChamberWorn() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("tally_wall"));
		TALLY_WALL = Registry.register(BuiltInRegistries.BLOCK, key, new Block(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW)
			.strength(-1.0F, 3600000.0F).noLootTable().sound(SoundType.STONE).pushReaction(PushReaction.IMMOVEABLE).setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("tally_wall"));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(TALLY_WALL, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
		ServerTickEvents.END_SERVER_TICK.register(ZFighterChamberWorn::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			BEATS.clear();
			SCENES.clear();
		});
	}

	/** Whether {@code op} is one of this saga's. */
	static boolean op(String op) {
		return op.startsWith("cw_");
	}

	/** Whether the Chamber-Worn is out of the trial for good (in this world). */
	static boolean out(MinecraftServer server) {
		return Boolean.TRUE.equals(server.overworld().getAttached(OUT));
	}

	/** Whether {@code player} has heard the Keeper's story (the trial plays with words for them). */
	static boolean heard(ServerPlayer player) {
		return !ZFighterMemory.note(player, TOLD).isEmpty();
	}

	/** Whether {@code player} is at the trial step: speaking calm to him while he's spent stops him. */
	static boolean onTrial(ServerPlayer player) {
		Beat b = BEATS.get(player.getUUID());
		return b != null && b.op.equals("cw_trial") && b.result == null;
	}

	// ---- the tale's steps ---------------------------------------------------------------------------------------------

	static void begin(ServerPlayer player, String op) {
		BEATS.put(player.getUUID(), new Beat(op, player.level().getGameTime()));
	}

	/** How the beat came out, or null while it runs (asked every second). */
	static @Nullable String check(ServerPlayer player, String op) {
		Beat b = BEATS.get(player.getUUID());
		if (b == null || !b.op.equals(op)) {
			begin(player, op);
			b = BEATS.get(player.getUUID());
		}
		if (b.result == null) {
			switch (op) {
				case "cw_marks" -> b.result = marks(player, b);
				case "cw_story" -> {
					if (b.phase == 0 && canTell(player)) {
						story(player, b);
					}
				}
				// (the Keeper's quiet answers from his talk, the trial from the fight)
				case "cw_ask" -> {
				}
				case "cw_trial" -> b.result = met(player);
				default -> b.result = "none";
			}
		}
		if (b.result != null) {
			BEATS.remove(player.getUUID());
			return b.result;
		}
		return null;
	}

	// ---- CW1: marks in the white ---------------------------------------------------------------------------------------

	private static @Nullable String marks(ServerPlayer player, Beat b) {
		ServerLevel level = player.level();
		if (level.dimension() != ZFighterSites.TIME_CHAMBER) {
			return null;
		}
		// (the Within) out in the white of the realm they're in
		BlockPos foot = com.jaymospowers.core.within.Within.centreOf(player.blockPosition()).offset(0, 0, -WALL_Z);
		if (!level.getBlockState(foot).is(TALLY_WALL)) {
			wall(level, foot);
		}
		Vec3 middle = Vec3.atBottomCenterOf(foot).add(0.0, WALL_HIGH / 2.0, 0.0);
		double d = player.position().distanceTo(Vec3.atBottomCenterOf(foot));
		if (!b.heard && d <= SCRATCH_HEARD) {
			// (a scrape on stone, out in the quiet, from the wall's way)
			b.heard = true;
			level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 1.2F, 0.5F);
		}
		Vec3 bandAt = Vec3.atBottomCenterOf(foot.south(2));
		if (d <= BAND_SHOWN && !hasBand(player) && level.getEntitiesOfClass(ItemEntity.class,
			new net.minecraft.world.phys.AABB(bandAt, bandAt).inflate(6.0), e -> isBand(e.getItem())).isEmpty()) {
			ItemEntity item = new ItemEntity(level, bandAt.x, bandAt.y + 0.1, bandAt.z, band(), 0.0, 0.0, 0.0);
			item.setUnlimitedLifetime();
			level.addFreshEntity(item);
		}
		if (d <= WALL_FOUND && hasBand(player)) {
			ZFighterScenes.look(player, middle, 70);
			ZFighterSagaBeats.hear(player, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.AMBIENT, 0.6F, 0.5F);
			return "found";
		}
		return null;
	}

	/** The wall of tallies, built once: white stone scratched full, a short stub of plain stone at each end. */
	private static void wall(ServerLevel level, BlockPos foot) {
		for (int dx = -WALL_HALF; dx <= WALL_HALF; dx++) {
			for (int up = 0; up < WALL_HIGH; up++) {
				boolean end = Math.abs(dx) == WALL_HALF && up == WALL_HIGH - 1;
				BlockState state = end ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : TALLY_WALL.defaultBlockState();
				level.setBlockAndUpdate(foot.offset(dx, up, 0), state);
			}
		}
	}

	/** His training band, as it lies at the wall's foot. */
	static ItemStack band() {
		ItemStack band = new ItemStack(Items.STRING);
		band.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymospowers.worn_band"));
		band.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("item.jaymospowers.worn_band.lore"))));
		CustomData.update(DataComponents.CUSTOM_DATA, band, tag -> tag.putBoolean(BAND_KEY, true));
		return band;
	}

	static boolean isBand(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(BAND_KEY, false);
	}

	static boolean hasBand(Player player) {
		for (ItemStack stack : player.getInventory()) {
			if (isBand(stack)) {
				return true;
			}
		}
		return false;
	}

	// ---- CW1: the Keeper goes quiet --------------------------------------------------------------------------------------

	/** (In {@link ZFighterSites#keeperTalk}) The question about the marks, while the saga waits on it; else null. */
	static ZFighterNpcs.@Nullable Option keeperOption(ServerPlayer player, LivingEntity keeper) {
		Beat b = BEATS.get(player.getUUID());
		if (b == null || !b.op.equals("cw_ask") || b.result != null) {
			return null;
		}
		return ZFighterNpcs.Option.of("talk.jaymospowers.keeper.marks", true, () -> quiet(player, keeper, b));
	}

	private static void quiet(ServerPlayer player, LivingEntity keeper, Beat b) {
		ZFighterMemory.note(player, QUIET_DAY, Long.toString(day(player.level())));
		// he says nothing a long while, turns away, and then two words
		ZFighterTales.tell(player, keeper, Component.translatable("beats.jaymospowers.chamber.quiet.0"));
		if (keeper instanceof Mob mob) {
			Vec3 away = keeper.position().subtract(player.position()).horizontal();
			mob.getLookControl().setLookAt(keeper.position().add(away.scale(4.0)).add(0.0, 1.5, 0.0));
		}
		ZFighterSagaBeats.later(80, () -> {
			if (keeper.isAlive()) {
				ZFighterTales.tell(player, keeper, Component.translatable("beats.jaymospowers.chamber.quiet.1"));
			}
			b.result = "quiet";
		});
	}

	// ---- CW2: the Keeper's pupil -----------------------------------------------------------------------------------------

	/** Night, on a later day than he went quiet, on the Lookout near him. */
	private static boolean canTell(ServerPlayer player) {
		ServerLevel level = player.level();
		if (level != level.getServer().overworld() || SCENES.containsKey(player.getUUID())) {
			return false;
		}
		String quiet = ZFighterMemory.note(player, QUIET_DAY);
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		if (!quiet.isEmpty() && Long.parseLong(quiet) >= day(level) || time < NIGHT_FROM || time > NIGHT_TO) {
			return false;
		}
		LivingEntity keeper = keeper(level, player.position(), KEEPER_NEAR);
		return keeper != null && !com.jaymospowers.core.wounds.Downed.isDowned(keeper);
	}

	/** He tells it, a line at a time, drawing each in ki over the courtyard; walk off and it stops, to be told again. */
	private static void story(ServerPlayer player, Beat b) {
		ServerLevel level = player.level();
		LivingEntity keeper = keeper(level, player.position(), KEEPER_NEAR);
		if (keeper == null) {
			return;
		}
		b.phase = 1;
		int telling = ++b.telling;
		Vec3 mid = keeper.position().add(player.position()).scale(0.5).add(0.0, 2.6, 0.0);
		Vec3 toward = player.position().subtract(keeper.position()).horizontal();
		toward = toward.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : toward.normalize();
		// (the drawing hangs a little to one side of the line between you, so neither of you stands in it)
		Vec3 right = new Vec3(-toward.z, 0.0, toward.x);
		Vec3 centre = mid.add(right.scale(1.5));
		ZFighterScenes.look(player, centre, 60);
		ZFighterTales.tell(player, keeper, Component.translatable("beats.jaymospowers.chamber.story.sit"));
		for (int line = 0; line < STORY_LINES; line++) {
			int n = line;
			ZFighterSagaBeats.later(40 + line * STORY_GAP, () -> {
				if (b.phase != 1 || b.telling != telling) {
					return;
				}
				if (!keeper.isAlive() || player.isRemoved() || player.level() != level || player.distanceTo(keeper) > STORY_LEFT) {
					// walked off: it's told again another night, from the start
					b.phase = 0;
					return;
				}
				ZFighterTales.tell(player, keeper, Component.translatable("beats.jaymospowers.chamber.story." + n));
				draw(level, centre, right, n);
				if (n == STORY_LINES - 1) {
					ZFighterMemory.note(player, TOLD, "1");
					b.phase = 2;
					b.result = "told";
				}
			});
		}
	}

	/** The drawing for line {@code n} of the story, in strokes of ki facing you. */
	private static void draw(ServerLevel level, Vec3 c, Vec3 right, int n) {
		level.playSound(null, c.x, c.y, c.z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.8F, 0.6F);
		switch (n) {
			case 0 -> figure(level, c, right, 0.0);
			case 1 -> {
				// the door, and him small beside it
				line(level, c, right, -0.7, -1.2, -0.7, 1.3);
				line(level, c, right, -0.7, 1.3, 0.5, 1.3);
				line(level, c, right, 0.5, 1.3, 0.5, -1.2);
				figure(level, c, right, 1.3);
			}
			case 2 -> {
				// mark after mark, scratched one by one
				for (int group = 0; group < 3; group++) {
					for (int i = 0; i < 5; i++) {
						int g = group, k = i;
						ZFighterSagaBeats.later(g * 24 + k * 5, () -> {
							double x = -1.6 + g * 1.2;
							if (k < 4) {
								line(level, c, right, x + k * 0.22, -0.4, x + k * 0.22, 0.6);
							} else {
								line(level, c, right, x - 0.15, -0.3, x + 0.8, 0.5);
							}
							level.playSound(null, c.x, c.y, c.z, SoundEvents.GRINDSTONE_USE, SoundSource.NEUTRAL, 0.25F, 1.6F);
						});
					}
				}
			}
			case 3 -> {
				// him again, alone, a ring round him
				figure(level, c, right, 0.0);
				for (int i = 0; i < 12; i++) {
					double a0 = i * Math.PI * 2.0 / 12.0, a1 = (i + 1) * Math.PI * 2.0 / 12.0;
					line(level, c, right, Math.cos(a0) * 1.5, 0.2 + Math.sin(a0) * 1.5, Math.cos(a1) * 1.5, 0.2 + Math.sin(a1) * 1.5);
				}
			}
			case 4 -> {
				// two of them, face to face: the trial
				figure(level, c, right, -1.0);
				figure(level, c, right, 1.0);
			}
			default -> {
				// (the last line: nothing drawn, the old strokes fade)
			}
		}
	}

	/** A man in strokes, {@code u} across from the drawing's middle. */
	private static void figure(ServerLevel level, Vec3 c, Vec3 right, double u) {
		double h = 1.55, r = 0.22;
		line(level, c, right, u - r, h, u, h + r);
		line(level, c, right, u, h + r, u + r, h);
		line(level, c, right, u + r, h, u, h - r);
		line(level, c, right, u, h - r, u - r, h);
		line(level, c, right, u, h - r, u, 0.2);
		line(level, c, right, u - 0.55, 0.95, u + 0.55, 0.95);
		line(level, c, right, u, 0.2, u - 0.4, -0.6);
		line(level, c, right, u, 0.2, u + 0.4, -0.6);
	}

	/** One stroke, from (u0, v0) to (u1, v1) in the drawing's plane (u across, v up from its middle). */
	private static void line(ServerLevel level, Vec3 c, Vec3 right, double u0, double v0, double u1, double v1) {
		Vec3 from = c.add(right.scale(u0)).add(0.0, v0, 0.0);
		Vec3 to = c.add(right.scale(u1)).add(0.0, v1, 0.0);
		MagicFx.stroke(level, from, to, null, 0.14F, KI, DRAWN);
	}

	// ---- CW3: the trial, with his name ----------------------------------------------------------------------------------

	/**
	 * (From {@link ZFighterLookoutBoss#begin}) The trial has begun at {@code asker}'s asking: for one who has heard the
	 * story, or once he's out, there are words first.
	 */
	static void trialBegins(ServerPlayer asker, ZFighterRogue boss) {
		boolean out = out(asker.level().getServer());
		if (out || heard(asker)) {
			ZFighterWords.begin(asker, boss, out ? "chamber_worn_out" : "chamber_worn", null, how -> {
			});
		}
	}

	/** (From {@link ZFighterLookoutBoss}) Whether anyone fighting him could stop him with a calm word while he's spent. */
	static boolean anyOnTrial(List<ServerPlayer> fighters) {
		for (ServerPlayer p : fighters) {
			if (onTrial(p)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (From {@link ZFighterLookoutBoss}) While he's spent, a lock on him stays social for those on the trial step, so the
	 * hails wheel opens on him mid-fight ({@code on}); or that's over.
	 */
	static void parley(List<ServerPlayer> fighters, ZFighterRogue boss, boolean on) {
		for (ServerPlayer p : fighters) {
			if (!on || onTrial(p)) {
				ZFighterScenes.words(p, boss, on);
			}
		}
	}

	/** (From {@link ZFighterLookoutBoss#fell}) He was beaten without being reached: the Keeper says so. */
	static void beaten(ServerLevel level, ZFighterRogue boss) {
		for (ServerPlayer player : level.players()) {
			if (onTrial(player) && player.distanceTo(boss) <= 48.0) {
				LivingEntity keeper = keeper(level, player.position(), 64.0);
				if (keeper != null) {
					ZFighterSagaBeats.later(60, () -> ZFighterTales.tell(player, keeper, Component.translatable("beats.jaymospowers.chamber.beaten")));
				}
			}
		}
	}

	/**
	 * (From {@link ZFighterLookoutBoss#hailed}) {@code player} spoke calm to him while he was spent: he stops. The Super goes
	 * out of him; he comes out.
	 */
	static void stopped(ServerPlayer player, ZFighterRogue boss) {
		ServerLevel level = player.level();
		Vec3 at = boss.position();
		float yaw = boss.getYRot();
		level.sendParticles(MagicFx.wisp(ZFighterLookoutBoss.COLOR, 1.6F), at.x, at.y + 1.0, at.z, 40, 0.5, 1.0, 0.5, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 2.0F, 0.6F);
		boss.discard();
		ZFighterRogue worn = resident(level, at, yaw);
		if (worn == null) {
			finish(player);
			return;
		}
		worn.setShiftKeyDown(true);
		BlockPos tower = ZFighterSites.data(level.getServer()).tower().orElse(worn.blockPosition());
		Vec3 edge = edge(level, tower);
		LivingEntity keeper = keeper(level, at, 64.0);
		Scene scene = new Scene(player.getUUID(), worn, keeper, edge, outward(tower, edge));
		SCENES.put(player.getUUID(), scene);
		ZFighterKingdoms.say(worn, Component.translatable("beats.jaymospowers.chamber.out.stopped"), WHITE, 24.0);
	}

	/** The coming-out scene, a tick of it. True when it's over. */
	private static boolean scene(MinecraftServer server, Scene s) {
		ServerPlayer player = server.getPlayerList().getPlayer(s.player);
		ZFighterRogue worn = s.worn;
		if (worn.isRemoved() || player == null) {
			if (player != null) {
				finish(player);
			}
			return true;
		}
		ServerLevel level = (ServerLevel)worn.level();
		int t = ++s.ticks;
		if (s.keeper instanceof Mob keeper && keeper.isAlive() && t < 200 && t % 10 == 0 && keeper.distanceTo(worn) > 2.5) {
			keeper.getNavigation().moveTo(worn, 0.6);
		}
		switch (t) {
			case 60 -> {
				if (s.keeper != null) {
					ZFighterTales.tell(player, s.keeper, Component.translatable("beats.jaymospowers.chamber.out.keeper.0"));
				}
			}
			case 120 -> {
				worn.setShiftKeyDown(false);
				ZFighterKingdoms.say(worn, Component.translatable("beats.jaymospowers.chamber.out.why"), WHITE, 24.0);
			}
			case 190 -> {
				if (s.keeper != null) {
					ZFighterTales.tell(player, s.keeper, Component.translatable("beats.jaymospowers.chamber.out.keeper.1"));
				}
			}
			case 230 -> {
				worn.setNoAi(false);
				worn.getNavigation().moveTo(s.edge.x, s.edge.y, s.edge.z, 0.6);
			}
			default -> {
			}
		}
		if (t > 230 && t < 300 && t % 10 == 0 && worn.position().distanceTo(s.edge) > 1.2) {
			worn.getNavigation().moveTo(s.edge.x, s.edge.y, s.edge.z, 0.6);
		}
		if (t == 300) {
			// at the edge: he looks out, and so do you (bars, from behind him, the wind)
			worn.getNavigation().stop();
			worn.teleportTo(s.edge.x, s.edge.y, s.edge.z);
			face(worn, s.yaw);
			worn.setNoAi(true);
			for (ServerPlayer near : level.players()) {
				if (near.distanceTo(worn) <= 48.0) {
					ZFighterScenes.vista(near, worn, VISTA_TICKS);
				}
			}
		}
		if (t > 300 && t < 300 + VISTA_TICKS && t % 4 == 0) {
			// the wind, off the edge and past him
			Vec3 out = new Vec3(-Mth.sin(s.yaw * Mth.DEG_TO_RAD), 0.0, Mth.cos(s.yaw * Mth.DEG_TO_RAD));
			Vec3 from = worn.position().add(out.scale(6.0)).add(0.0, 1.0 + level.getRandom().nextDouble() * 2.0, 0.0);
			Vec3 blow = out.scale(-0.35);
			level.sendParticles(ParticleTypes.CLOUD, from.x, from.y, from.z, 0, blow.x, 0.02, blow.z, 1.0);
		}
		switch (t - 300) {
			case 50 -> ZFighterKingdoms.say(worn, Component.translatable("beats.jaymospowers.chamber.out.big"), WHITE, 32.0);
			case 120 -> ZFighterKingdoms.say(worn, Component.translatable("beats.jaymospowers.chamber.out.how_long"), WHITE, 32.0);
			case 190 -> {
				if (s.keeper != null) {
					ZFighterTales.tell(player, s.keeper, Component.translatable("beats.jaymospowers.chamber.out.keeper.2"));
				}
			}
			default -> {
			}
		}
		if (t >= OUT_TICKS) {
			finish(player);
			return true;
		}
		return false;
	}

	/**
	 * Someone else reached him first (he's out before this fighter faced him): he's met at the Lookout's edge instead, and
	 * knows them for one who's been in his room. "met", or null.
	 */
	private static @Nullable String met(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		if (!out(server) || SCENES.containsKey(player.getUUID()) || player.level() != server.overworld()) {
			return null;
		}
		for (ZFighterRogue worn : player.level().getEntitiesOfClass(ZFighterRogue.class, player.getBoundingBox().inflate(MET_NEAR),
			ZFighterChamberWorn::resident)) {
			ZFighterKingdoms.say(worn, Component.translatable("beats.jaymospowers.chamber.met"), WHITE, 16.0);
			return "met";
		}
		return null;
	}

	/** He's out, for the world, and the fighter's step is done. */
	private static void finish(ServerPlayer player) {
		player.level().getServer().overworld().setAttached(OUT, true);
		Beat b = BEATS.get(player.getUUID());
		if (b != null && b.op.equals("cw_trial")) {
			b.result = "stopped";
		}
	}

	// ---- CW4: he stays, as a second master -------------------------------------------------------------------------------

	/** The Chamber-Worn, out and calm, at {@code at} facing {@code yaw}: a fighter in the trial's dark gi, Super gone. */
	private static @Nullable ZFighterRogue resident(ServerLevel level, Vec3 at, float yaw) {
		ZFighterRogue worn = ZFighterRaids.ROGUE.create(level, EntitySpawnReason.EVENT);
		if (worn == null) {
			return null;
		}
		worn.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		worn.become(ZFighterRogue.CHAMPION, Component.translatable("entity.jaymospowers.rogue_fighter.chamber_worn"));
		worn.look(ZFighterRogue.LOOK_WORN);
		worn.form(0);
		Item[] iron = {Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS};
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		for (int i = 0; i < slots.length; i++) {
			worn.setItemSlot(slots[i], new ItemStack(iron[i]));
			worn.setDropChance(slots[i], 0.0F);
		}
		worn.addTag(RESIDENT);
		worn.addTag(ZFighterCrown.CALM_TAG);
		worn.setNoAi(true);
		face(worn, yaw);
		level.addFreshEntity(worn);
		return worn;
	}

	/** Whether {@code e} is the Chamber-Worn living on the Lookout. */
	static boolean resident(net.minecraft.world.entity.Entity e) {
		return e.entityTags().contains(RESIDENT);
	}

	/**
	 * (From {@link ZFighterLookoutBoss#begin}) Out for good, he steps up for the trial from where he stands: his spot,
	 * and he's gone from it for the fight; or null (he isn't out, or isn't here), and the trial's own comes through the door.
	 */
	static @Nullable Vec3 stepUp(ServerLevel level, BlockPos tower) {
		if (!out(level.getServer())) {
			return null;
		}
		for (ZFighterRogue worn : level.getEntitiesOfClass(ZFighterRogue.class, aroundLookout(tower), ZFighterChamberWorn::resident)) {
			if (SCENES.values().stream().anyMatch(s -> s.worn == worn)) {
				return null;
			}
			Vec3 at = worn.position();
			worn.discard();
			return at;
		}
		return null;
	}

	/** Right click on him: what he teaches, and a word or two. */
	static void talk(ServerPlayer player, ZFighterRogue worn) {
		boolean fighter = Powers.has(player, ZFighterPower.INSTANCE);
		boolean learned = ZFighterStyles.learned(player);
		Runnable back = () -> talk(player, worn);
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.chamber_worn.learn", fighter && !learned,
			() -> ZFighterNpcs.reply(player, worn, () -> {
				ZFighterStyles.teach(player, ZFighterStyles.LAST_STAND);
				ZFighterKingdoms.say(worn, Component.translatable("talk.jaymospowers.chamber_worn.taught"), WHITE, 16.0);
			}, back)));
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.chamber_worn.years", true,
			() -> ZFighterNpcs.ask(player, worn, Component.translatable("talk.jaymospowers.chamber_worn.years." + player.getRandom().nextInt(3)),
				List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)))));
		if (hasBand(player)) {
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.chamber_worn.band", true, () -> {
				for (ItemStack stack : player.getInventory()) {
					if (isBand(stack)) {
						stack.shrink(1);
						break;
					}
				}
				ZFighterNpcs.ask(player, worn, Component.translatable("talk.jaymospowers.chamber_worn.band_taken"),
					List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
			}));
		}
		String greet = !fighter ? "not_fighter" : learned ? "has_style" : "greet";
		ZFighterNpcs.ask(player, worn, Component.translatable("talk.jaymospowers.chamber_worn." + greet), options);
	}

	// ---- every tick -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (Iterator<Scene> it = SCENES.values().iterator(); it.hasNext();) {
			if (scene(server, it.next())) {
				it.remove();
			}
		}
		if (server.overworld().getGameTime() % 40 != 0) {
			return;
		}
		// out for good: he's on the Lookout's edge whenever someone's near and no trial is on
		ServerLevel level = server.overworld();
		BlockPos tower = ZFighterSites.data(server).tower().orElse(null);
		if (tower == null || ZFighterLookoutBoss.on() || !SCENES.isEmpty()) {
			return;
		}
		boolean near = false;
		for (ServerPlayer player : level.players()) {
			double dx = player.getX() - tower.getX(), dz = player.getZ() - tower.getZ();
			if (dx * dx + dz * dz <= LOOKOUT_NEAR * LOOKOUT_NEAR && player.getY() >= ZFighterSites.LOOKOUT_Y - 40) {
				near = true;
				break;
			}
		}
		if (!near) {
			return;
		}
		List<ZFighterRogue> here = level.getEntitiesOfClass(ZFighterRogue.class, aroundLookout(tower), ZFighterChamberWorn::resident);
		boolean out = out(server);
		for (int i = out ? 1 : 0; i < here.size(); i++) {
			// (one too many; or one left from a coming-out cut short by a restart, before he was out: the trial has him yet)
			here.get(i).discard();
		}
		if (out && here.isEmpty()) {
			Vec3 edge = edge(level, tower);
			resident(level, edge, outward(tower, edge));
		}
	}

	// ---- places and people -------------------------------------------------------------------------------------------

	private static net.minecraft.world.phys.AABB aroundLookout(BlockPos tower) {
		return new net.minecraft.world.phys.AABB(tower.getX() - 40, ZFighterSites.LOOKOUT_Y - 30, tower.getZ() - 40,
			tower.getX() + 40, ZFighterSites.LOOKOUT_Y + 30, tower.getZ() + 40);
	}

	/**
	 * Where he stands looking out: a spot on the Lookout's rim, open to the sky with room to stand, tried round from the
	 * south (away from the palace and the door); the pole's south side if none is.
	 */
	static Vec3 edge(ServerLevel level, BlockPos tower) {
		double cx = tower.getX() + 0.5, cz = tower.getZ() + 0.5;
		for (int i = 0; i < 24; i++) {
			// south first, then either side of it in turn
			double a = Math.PI / 2.0 + (i % 2 == 0 ? 1 : -1) * ((i + 1) / 2) * Math.PI / 12.0;
			double x = cx + Math.cos(a) * EDGE, z = cz + Math.sin(a) * EDGE;
			for (int y = ZFighterSites.LOOKOUT_Y + 4; y >= ZFighterSites.LOOKOUT_Y - 2; y--) {
				BlockPos at = BlockPos.containing(x, y, z);
				if (level.getBlockState(at.below()).isSolid() && level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()
					&& level.canSeeSky(at)) {
					return new Vec3(x, y, z);
				}
			}
		}
		return new Vec3(cx, ZFighterSites.LOOKOUT_Y + 2, cz + EDGE);
	}

	/** Facing out from the pole, at {@code edge}. */
	private static float outward(BlockPos tower, Vec3 edge) {
		double dx = edge.x - tower.getX() - 0.5, dz = edge.z - tower.getZ() - 0.5;
		return (float)(Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
	}

	private static void face(Mob mob, float yaw) {
		mob.setYRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setYHeadRot(yaw);
	}

	/** The Keeper nearest {@code at}, within {@code range}, or null. */
	static @Nullable LivingEntity keeper(ServerLevel level, Vec3 at, double range) {
		LivingEntity best = null;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(at, at).inflate(range),
			e -> e.isAlive() && e.entityTags().contains(ZFighterSites.KEEPER_TAG))) {
			if (best == null || e.distanceToSqr(at) < best.distanceToSqr(at)) {
				best = e;
			}
		}
		return best;
	}

	private static long day(ServerLevel level) {
		return level.getServer().overworld().getOverworldClockTime() / 24000L;
	}
}
