package com.jaymospowers.test.flesh;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.test.flesh.Recorder.Box;
import com.jaymospowers.test.flesh.mixin.GoalsAccessor;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only film set for bodies (tools/flesh/README.md says what its dump holds). Plays each case in the file FLESH_CASES
 * names, films it from fixed cameras (a picture a tick, however slowly they're drawn) and writes every box the game drew
 * for the body. Runs only with FLESH_CASES set; films and dumps land in FLESH_OUT. Cases: tools/flesh/cases.json.
 */
@SuppressWarnings("UnstableApiUsage")
public class FleshShots implements FabricClientGameTest {
	private static final int WIDTH = 1280, HEIGHT = 720;
	/** The window while only dumping: the boxes don't depend on it. */
	private static final int SMALL_WIDTH = 320, SMALL_HEIGHT = 180;
	/** The cameras: degrees round from the body's front, up, and how much nearer (1) or farther they stand. */
	private static final Map<String, double[]> VIEWS = new LinkedHashMap<>();

	static {
		VIEWS.put("film", new double[] {-50, 12, 1.1});
		VIEWS.put("front", new double[] {0, 0, 1});
		VIEWS.put("45", new double[] {45, 0, 1});
		VIEWS.put("side", new double[] {90, 0, 1});
		VIEWS.put("back", new double[] {180, 0, 1});
	}

	/** The one view of a case with "eyes": what its player sees, in first person. */
	private static final String EYES = "eyes";
	/** How wide the eyes see (degrees up and down, as the game's own setting starts), and every other camera. */
	private static final int EYES_FOV = 70, FOV = 50;
	/** The case playing is seen through the player's eyes: the view is the game's own, and it may change it as in play (a finisher is watched from behind). */
	private static boolean eyes;

	ClientGameTestContext context;
	TestServerContext server;
	Path out;
	private int floor;
	/** Pictures asked for that aren't written yet. */
	private int stills;

	@Override
	public void runTest(final ClientGameTestContext context) {
		final String cases = System.getenv("FLESH_CASES");
		if (cases == null) {
			return;
		}
		this.context = context;
		this.out = Path.of(System.getenv("FLESH_OUT"));
		context.getInput().resizeWindow(WIDTH, HEIGHT);
		final List<String> failed = new ArrayList<>();
		if (KINGDOMS && Mods.has("net.conczin.mca.Config")) {
			// (MCA's own screen for a new character)
			Mods.set(Mods.call("net.conczin.mca.Config", "getInstance"), "launchIntoDestiny", false);
		}
		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(made -> made.setGenerateStructures(false)).create()) {
			this.chunks = () -> world.getConnection().waitForChunksRender();
			this.chunks.run();
			Files.createDirectories(this.out);
			this.server = world.getServer();
			for (String command : List.of("time set noon", "weather clear", "gamerule advance_time false", "gamerule advance_weather false", "gamerule spawn_mobs false",
				"gamerule send_command_feedback false", "gamemode survival @a", "effect give @a minecraft:resistance infinite 4 true",
				"effect give @a minecraft:saturation infinite 0 true")) {
				this.server.runCommand(command);
			}
			if (KINGDOMS) {
				this.story();
			}
			// (Kingdoms' towns stand in this world whatever it was made with: well above their roofs then)
			this.floor = KINGDOMS ? HIGH : this.server.computeOnServer(s -> player(s).getBlockY());
			if (KINGDOMS) {
				this.server.runOnServer(s -> {
					Stages.field(player(s).level(), new BlockPos(0, HIGH, 0));
					player(s).teleportTo(0.5, HIGH, 0.5);
				});
				this.drawn();
			}
			this.server.runOnServer(s -> FleshBodies.remember(player(s)));
			context.runOnClient(client -> {
				if (!client.gui.hud.isHidden()) {
					client.gui.hud.toggle();
				}
				final Options o = client.options;
				o.setCameraType(CameraType.THIRD_PERSON_BACK);
				o.cloudStatus().set(CloudStatus.OFF);
				o.bobView().set(false);
				o.fovEffectScale().set(0.0);
				o.fov().set(FOV);
				o.framerateLimit().set(260);
				o.enableVsync().set(false);
				keysAsSet();
				FleshClock.start();
			});
			boolean between = false;
			for (JsonElement each : JsonParser.parseString(Files.readString(Path.of(cases))).getAsJsonArray()) {
				between |= number(each.getAsJsonObject(), "fps", 20) > 20;
			}
			FleshProof.clips(this, new BlockPos(0, this.floor, 0), between);
			int plot = 0;
			FleshCensus census = null;
			for (JsonElement each : JsonParser.parseString(Files.readString(Path.of(cases))).getAsJsonArray()) {
				final JsonObject one = each.getAsJsonObject();
				final long began = System.nanoTime();
				if (one.has("census")) {
					// (many of these to a set, and one that can't be played is an answer, not a failure)
					if (census == null) {
						context.getInput().resizeWindow(SMALL_WIDTH, SMALL_HEIGHT);
						census = new FleshCensus(this, new BlockPos(++plot * 48, this.floor, 0));
					}
					System.out.println("[flesh] " + census.play(one));
					continue;
				}
				try {
					this.play(one, ++plot);
					System.out.println("[flesh] filmed " + text(one, "id", "") + " in " + (System.nanoTime() - began) / 1_000_000_000L + " s");
				} catch (IllegalStateException | IOException | InterruptedException e) {
					// (one bad case doesn't cost the others theirs)
					failed.add(text(one, "id", "") + ": " + e);
					e.printStackTrace(System.out);
				}
			}
			FleshCamera.on = eyes = false;
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		if (!failed.isEmpty()) {
			throw new IllegalStateException("Not filmed: " + failed);
		}
		System.out.println("[flesh] done");
	}

	/**
	 * A townsman or -woman as the game makes one. Summoned with tags of their own they skip that, and have no sex, skin or clothes: a
	 * head and arms in the air. Their looks are the same each time, so that old and new can be told apart by how they move.
	 */
	private void born(final ServerPlayer[] me, final Vec3 stand, final String who, final String kind, final String nbt) {
		this.server.runOnServer(s -> {
			final ServerLevel level = me[0].level();
			if (near(me[0], stand) instanceof Mob mob) {
				mob.finalizeSpawn(level, level.getCurrentDifficultyAt(mob.blockPosition()), net.minecraft.world.entity.EntitySpawnReason.COMMAND, null);
				if (Mods.has("com.jaymoskingdoms.HeritageVariants")) {
					Mods.attach(mob, "com.jaymoskingdoms.Heritage", "HERITAGE", "earthling");
					Mods.attach(mob, "com.jaymoskingdoms.HeritageVariants", "VARIANT", "base");
				}
				for (net.minecraft.world.entity.EquipmentSlot slot : net.minecraft.world.entity.EquipmentSlot.values()) {
					mob.setItemSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
				}
			}
		});
		final boolean child = nbt.contains("Age:-"), woman = kind.contains("female");
		this.server.runCommand("data merge entity " + who + " {Skin:\"\",Clothes:\"mca:skins/clothing/normal/" + (woman ? "female" : "male") + (child ? "/child" : "/farmer")
			+ "/0.png\"" + (child ? "" : ",Age:0") + "}");
		if (!nbt.equals("{}")) {
			this.server.runCommand("data merge entity " + who + " " + nbt);
		}
	}

	/**
	 * The keys as the game itself works them. The test harness gives every key its first binding again but leaves the game's table of
	 * which key does what as it was, and a mod may have moved some of them at the start (sprint, off the Wheel pick's Left Control):
	 * the sprint key pressed by its name then never reached the sprint. What the table says is what's played with.
	 */
	private static void keysAsSet() {
		final java.util.Map<com.mojang.blaze3d.platform.InputConstants.Key, List<KeyMapping>> table = Mods.keyTable();
		table.forEach((bound, keys) -> keys.forEach(key -> key.setKey(bound)));
	}

	private static final boolean KINGDOMS = Mods.has("com.jaymoskingdoms.LifeStory");

	private Runnable chunks;

	/** Lets the ground that was just laid come to the client and be drawn: what stands where it isn't yet isn't drawn either. */
	private void drawn() {
		this.context.waitTicks(10);
		this.chunks.run();
	}

	/** How high a set stands in a world with Kingdoms' towns. */
	private static final int HIGH = 150;

	/** (Kingdoms) a new character hangs over the world till their life's story is told: it's told here, and they're let down. */
	private void story() {
		this.server.runOnServer(s -> Mods.attach(player(s), "com.jaymoskingdoms.LifeStory", "STORY", List.of("", "", "", "", "", "wild")));
		for (int i = 0; i < 240; i++) {
			this.context.waitTicks(5);
			if (!this.server.computeOnServer(s -> (Boolean) Mods.call("com.jaymoskingdoms.StoryStasis", "holding", player(s)) || (Boolean) Mods.call("com.jaymoskingdoms.StoryGround", "unseen", player(s)))) {
				this.context.waitTicks(40);
				this.context.runOnClient(client -> client.gui.setScreen(null));
				return;
			}
		}
		throw new IllegalStateException("Kingdoms still holds the player");
	}

	private void play(final JsonObject one, final int plot) throws IOException, InterruptedException {
		final String id = text(one, "id", "case");
		final String kind = text(one, "body", "minecraft:vindicator");
		final boolean isPlayer = kind.equals("player");
		final BlockPos at = new BlockPos(plot * 48, this.floor, 0);
		final List<KeyMapping> held = new ArrayList<>();
		final ServerPlayer[] me = new ServerPlayer[1];
		// the set
		for (String command : List.of("clear @a", "weather clear", "time set noon")) {
			this.server.runCommand(command);
		}
		ScytheMesh.noTrail();
		final FleshCheck check = new FleshCheck();
		this.strokes = this.strokeWait = this.turns = this.faces = 0;
		eyes = one.has(EYES) && one.get(EYES).getAsBoolean();
		this.server.runOnServer(s -> {
			FleshBodies.undress(player(s));
			FleshBodies.heal(player(s));
		});
		this.context.runOnClient(client -> {
			KeyMapping.releaseAll();
			client.options.setCameraType(eyes ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
			client.options.fov().set(eyes ? (int) number(one, "fov", EYES_FOV) : FOV);
			client.level.setRainLevel(0.0F);
			client.level.setThunderLevel(0.0F);
			client.options.mainHand().set("left".equals(text(one, "hand", "right")) ? net.minecraft.world.entity.HumanoidArm.LEFT : net.minecraft.world.entity.HumanoidArm.RIGHT);
			client.options.broadcastOptions();
			if (Mods.POWERS && Boolean.TRUE.equals(Mods.call("com.jaymospowers.client.CrawlTaps", "prone"))) {
				Mods.call("com.jaymospowers.client.CrawlTaps", "stop");
			}
		});
		this.server.runOnServer(s -> {
			me[0] = player(s);
			me[0].level().getEntitiesOfClass(Entity.class, me[0].getBoundingBox().inflate(80.0), e -> !(e instanceof Player)).forEach(Entity::discard);
			me[0].teleportTo(at.getX() + 0.5, at.getY() + 12, at.getZ() - 12.5);
		});
		this.context.waitTicks(10);
		if (KINGDOMS) {
			this.server.runOnServer(s -> Stages.field(me[0].level(), at));
		}
		this.server.runOnServer(s -> Stages.build(me[0].level(), at, text(one, "ground", "flat")));
		if (KINGDOMS) {
			this.drawn();
		}
		final double top = this.server.computeOnServer(s -> Stages.top(me[0].level(), at.getX() + 0.5, at.getZ() + 0.5, at.getY() + 8));
		final Vec3 stand = new Vec3(at.getX() + 0.5, top, at.getZ() + 0.5);
		final JsonObject shover = one.has("shover") ? one.getAsJsonObject("shover") : null;
		// the body stands facing south (+z); whoever shoves it stands off at their own angle round it, facing it
		final int body = this.server.computeOnServer(s -> {
			final ServerLevel level = me[0].level();
			if (isPlayer) {
				place(me[0], stand, 0.0F);
				return me[0].getId();
			}
			me[0].teleportTo(stand.x, at.getY(), stand.z + 24);
			return 0;
		});
		if (!isPlayer) {
			this.server.runCommand("summon " + kind + " " + stand.x + " " + stand.y + " " + stand.z + " " + text(one, "nbt",
				"{Tags:[\"flesh\"],Silent:1b,PersistenceRequired:1b,Rotation:[0f,0f]}"));
			// (a dragon's growl, by chance and most often soon after it's there, throws its wings open)
			this.server.runOnServer(s -> me[0].level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, me[0].getBoundingBox().inflate(80.0))
				.forEach(mob -> mob.ambientSoundTime = -1_000_000));
		}
		final String who = isPlayer ? "@p" : "@e[tag=flesh,limit=1,sort=nearest,x=" + stand.x + ",y=" + stand.y + ",z=" + stand.z + "]";
		if (kind.startsWith("mca:")) {
			this.born(me, stand, who, kind, text(one, "nbt", "{}"));
		}
		if (one.has("items")) {
			for (Map.Entry<String, JsonElement> item : one.getAsJsonObject("items").entrySet()) {
				this.server.runCommand("item replace entity " + who + " " + item.getKey() + " with " + item.getValue().getAsString());
			}
		}
		final int watched = isPlayer ? body : this.server.computeOnServer(s -> {
			final LivingEntity found = near(me[0], stand);
			if (found instanceof Mob mob && !one.has("mind")) {
				// it does only what the case tells it to, but moves, falls and is pushed as in play
				((GoalsAccessor) mob).flesh$goals().removeAllGoals(goal -> true);
				((GoalsAccessor) mob).flesh$targets().removeAllGoals(goal -> true);
				mob.getBrain().removeAllBehaviors();
			}
			if (found instanceof Mob mob && one.has("mind")) {
				// (it thinks once it's told whom it fights)
				mob.setNoAi(true);
			}
			found.snapTo(stand.x, stand.y, stand.z, 0.0F, 0.0F);
			if (found instanceof Mob mob && mob.isNoAi()) {
				// (without a mind it isn't moved, and so never finds the ground it stands on)
				mob.setOnGround(true);
			}
			found.setYBodyRot(0.0F);
			found.setYHeadRot(0.0F);
			if (one.has("perched")) {
				FleshDragons.perch(found);
			}
			return found.getId();
		});
		if (shover != null) {
			if (shover.has("held")) {
				this.server.runCommand("item replace entity @p weapon.mainhand with " + shover.get("held").getAsString());
			}
			if (shover.has("off")) {
				this.server.runCommand("item replace entity @p weapon.offhand with " + shover.get("off").getAsString());
			}
			if (shover.has("items")) {
				for (Map.Entry<String, JsonElement> item : shover.getAsJsonObject("items").entrySet()) {
					this.server.runCommand("item replace entity @p " + item.getKey() + " with " + item.getValue().getAsString());
				}
			}
			this.server.runOnServer(s -> {
				final double angle = Math.toRadians(number(shover, "from", 0)), gap = number(shover, "gap", 1.5);
				final double x = stand.x - Math.sin(angle) * gap, z = stand.z + Math.cos(angle) * gap;
				place(me[0], new Vec3(x, Stages.top(me[0].level(), x, z, at.getY() + 12), z), (float) number(shover, "from", 0) + 180.0F);
				me[0].lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, stand.add(0, 1.2, 0));
			});
		}
		if (one.has("worn")) {
			// (what isn't put on as armour is: on the hands, on the wrists, a suit)
			final Map<String, FleshBodies.Look> looks = this.context.computeOnClient(client -> {
				final Map<String, FleshBodies.Look> found = new java.util.HashMap<>();
				one.getAsJsonArray("worn").forEach(each -> {
					if (each.getAsString().startsWith("look:")) {
						found.put(each.getAsString(), FleshBodies.look(new JsonObject(), each.getAsString().substring(5), isPlayer));
					}
				});
				return found;
			});
			this.server.runOnServer(s -> one.getAsJsonArray("worn").forEach(each -> {
				final String what = each.getAsString();
				if (looks.containsKey(what)) {
					// (a look of the census, by its name there: "look:bb.heraldry_cloak")
					FleshBodies.wear(isPlayer ? me[0] : near(me[0], stand), looks.get(what));
				} else if (what.startsWith("as:")) {
					// (a body of the census: "as:xenoform.wyrm")
					FleshBodies.become(me[0], what.substring(3));
				} else {
					FleshBodies.dress(me[0], what);
				}
			}));
		}
		if (one.has("hurt")) {
			this.hurt(me[0], watched, text(one, "hurt", ""));
		}
		final int other = shover != null ? this.context.computeOnClient(client -> client.player.getId()) : -1;
		if (shover != null || isPlayer) {
			this.fightMode(!"none".equals(text(one, "fight", "on")));
		}
		// the cameras stand round where the body starts, or a place off it ("aim": x, y, z), and don't follow it
		final JsonArray off = one.getAsJsonArray("aim");
		final Vec3 look = off == null ? stand.add(0, 1, 0) : stand.add(off.get(0).getAsDouble(), off.get(1).getAsDouble(), off.get(2).getAsDouble());
		if (one.has("bond")) {
			// (Powers) bonded with a symbiote, calm and fed, its parts out by WebSymbioteState's numbers (1: the suit, 2: Living Armor, 32: the tendrils)
			this.server.runOnServer(s -> bond(me[0], (int) number(one, "bond", 1)));
		}
		if (one.has("mayfly")) {
			// (Powers) whoever can fly may strike on in the air
			this.server.runOnServer(s -> {
				me[0].getAbilities().mayfly = true;
				me[0].onUpdateAbilities();
			});
		}
		final double distance = number(one, "distance", 5.0);
		final String[] views = eyes ? new String[] {EYES} : text(one, "views", String.join(",", VIEWS.keySet())).split(",");
		this.context.runOnClient(client -> {
			Recorder.WATCHED.clear();
			Recorder.WATCHED.add(watched);
			if (other >= 0) {
				Recorder.WATCHED.add(other);
			}
			Recorder.SKIPPED.clear();
			Recorder.SHOWN.clear();
			client.player.setYBodyRot(client.player.getYRot());
			if (FleshDragons.is(client.level.getEntity(watched))) {
				FleshDragons.still(client.level.getEntity(watched));
			}
			aim(views[0], look, distance, one);
		});
		this.context.waitTicks(20);
		// every camera looks a few times first, so the land each sees is ready
		for (int i = 0; i < 4; i++) {
			this.context.waitTicks(2);
			this.context.runOnClient(client -> {
				tidy(client);
				for (String view : views) {
					aim(view, look, distance, one);
					Film.draw(client);
				}
			});
		}
		this.context.runOnClient(client -> {
			if (FleshDragons.is(client.level.getEntity(watched))) {
				FleshDragons.still(client.level.getEntity(watched));
			}
		});
		this.server.runOnServer(s -> check.start(one, me[0], me[0].level().getEntity(watched) instanceof LivingEntity living ? living : null, shover != null));
		this.context.runOnClient(client -> {
			if (client.level.getRainLevel(1.0F) > 0.0F) {
				check.wrong.add("it rains where it's seen");
			}
			if (eyes && (!client.options.getCameraType().isFirstPerson() || !isPlayer && other < 0)) {
				check.wrong.add("it isn't seen through a player's eyes");
			}
			if (eyes && !Boolean.TRUE.equals(Mods.call("dev.tr7zw.firstperson.api.FirstPersonAPI", "isEnabled"))) {
				check.wrong.add("First-person Model isn't there to draw the body");
			}
		});
		check.expect(one);
		// ("follow": the cameras go along with the body, and a film that cuts any of it off is none)
		final boolean follow = one.has("follow") && one.get("follow").getAsBoolean();
		final Vec3 above = look.subtract(stand);
		final double[] fills = new double[views.length];
		if (one.has("before")) {
			this.before(one.getAsJsonObject("before"), me[0], watched, stand, held, check, client -> {
				aim(views[0], follow ? client.level.getEntity(watched).getPosition(1.0F).add(above) : look, distance, one);
				Film.draw(client);
			});
		}
		// (pictures a tick: more than one shows what happens between two ticks)
		final int subs = Math.max(1, (int) number(one, "fps", 20) / 20);
		final int ticks = (int) number(one, "ticks", 80);
		final JsonArray moves = one.has("do") ? one.getAsJsonArray("do") : new JsonArray();
		final List<Film> films = new ArrayList<>();
		for (String view : views) {
			films.add(new Film(view, this.out.resolve(id + "." + view + ".mp4"), WIDTH, HEIGHT, 20 * subs));
		}
		final List<Integer> stills = new ArrayList<>();
		if (one.has("stills")) {
			one.getAsJsonArray("stills").forEach(e -> stills.add(e.getAsInt()));
		}
		final String ground = this.server.computeOnServer(s -> Stages.boxes(me[0].level(), at));
		final String armour = this.server.computeOnServer(s -> {
			final LivingEntity living = (LivingEntity) me[0].level().getEntity(watched);
			return String.join(",", List.of(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.entity.EquipmentSlot.CHEST,
				net.minecraft.world.entity.EquipmentSlot.LEGS, net.minecraft.world.entity.EquipmentSlot.FEET).stream().map(living::getItemBySlot)
				.filter(i -> !i.isEmpty()).map(i -> String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i.getItem()))).toList());
		});
		final String hand = this.server.computeOnServer(s -> ((LivingEntity) me[0].level().getEntity(watched)).getMainHandItem().isEmpty() ? "" : String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(
			((LivingEntity) me[0].level().getEntity(watched)).getMainHandItem().getItem())));
		final int[] now = {watched};
		try (Writer dump = gz(id + ".jsonl.gz"); Writer second = other >= 0 && other != watched ? gz(id + ".shover.jsonl.gz") : null; Writer cameras = gz(id + ".views.jsonl.gz");
			Writer fine = subs > 1 ? gz(id + ".fine.jsonl.gz") : null; Writer proofs = gz(id + ".stills.jsonl.gz")) {
			final String commit = System.getenv().getOrDefault("FLESH_COMMIT", "");
			dump.write(head(id, kind, armour, hand, text(one, "move", ""), commit, ground));
			if (fine != null) {
				fine.write(head(id, kind, armour, hand, text(one, "move", ""), commit, ground).replace("\"fps\":20", "\"fps\":" + 20 * subs));
			}
			if (second != null) {
				second.write(head(id, "player", "", "", "shover", commit, ground));
			}
			for (int tick = 0; tick < ticks; tick++) {
				for (JsonElement each : moves) {
					final JsonObject move = each.getAsJsonObject();
					if ((int) number(move, "at", 0) == tick) {
						int until = ticks - 1;
						for (JsonElement next : moves) {
							final int at2 = (int) number(next.getAsJsonObject(), "at", 0);
							until = at2 > tick && !"look".equals(text(next.getAsJsonObject(), "act", "")) ? Math.min(until, at2) : until;
						}
						check.told(move, tick, until);
						if ("dragon".equals(text(move, "act", ""))) {
							this.server.runOnServer(s -> FleshDragons.act(move, me[0], (LivingEntity) me[0].level().getEntity(watched), stand));
							this.faces = "face".equals(text(move, "do", "")) ? (int) number(move, "ticks", 20) : this.faces;
						} else {
							this.act(move, me[0], watched, held);
						}
					}
					if (move.has("for") && (int) (number(move, "at", 0) + number(move, "for", 0)) == tick) {
						this.letGo(text(move, "key", ""), held);
					}
				}
				if (this.turns > 0) {
					this.turns--;
					this.context.runOnClient(client -> {
						client.player.setYRot(client.player.getYRot() + this.turnBy);
					});
				}
				if (this.faces > 0) {
					this.faces--;
					this.server.runOnServer(s -> FleshDragons.face((LivingEntity) me[0].level().getEntity(watched), me[0]));
				}
				this.nextStroke(me[0]);
				this.context.waitTicks(1);
				final int f = tick;
				// (the dead lie on as a corpse in their place)
				this.server.runOnServer(s -> {
					final net.minecraft.server.level.ServerLevel level = me[0].level();
					if (level.getEntity(now[0]) == null) {
						for (Entity left : level.getEntitiesOfClass(Entity.class, new net.minecraft.world.phys.AABB(at).inflate(8.0), e -> e.getClass().getName().endsWith(".CorpseEntity"))) {
							now[0] = left.getId();
						}
					}
				});
				Recorder.WATCHED.add(now[0]);
				final String state = this.server.computeOnServer(s -> me[0].level().getEntity(now[0]) instanceof LivingEntity living ? Mods.state(living) : "dead");
				final String otherState = second == null ? "" : this.server.computeOnServer(s -> Mods.state(me[0]));
				final boolean[] grounds = this.server.computeOnServer(s -> new boolean[] {me[0].level().getEntity(now[0]) instanceof Entity e && e.onGround(), me[0].onGround()});
				final FleshCheck.Seen there = this.server.computeOnServer(s -> {
					final LivingEntity it = me[0].level().getEntity(now[0]) instanceof LivingEntity living ? living : null;
					return new FleshCheck.Seen(state, it == null ? Vec3.ZERO : it.position(), it != null && FleshCheck.guards(it), Mods.state(me[0]), me[0].position(), FleshCheck.guards(me[0]),
						me[0].isShiftKeyDown(), me[0].isUsingItem(), me[0].getBbHeight(), "", 0, it == null ? 0.0F : it.yBodyRot);
				});
				final StringBuilder line = new StringBuilder(), otherLine = new StringBuilder(), between = new StringBuilder(), looks = new StringBuilder(), proof = new StringBuilder();
				this.context.runOnClient(client -> {
					tidy(client);
					if (Mods.POWERS && (isPlayer || other >= 0)) {
						// (which of its clips the fighter is in, in the log as it changes)
						final Object anim = Mods.call("com.jaymospowers.client.fight.SwingAnim", "get", client.player);
						final String clip = (anim == null ? "none" : Mods.get(anim, "state") + " " + Mods.get(anim, "motion") + " guard " + Mods.get(anim, "guard")) + (bashing(client, anim) ? " BASH" : "")
							+ ScytheMesh.shows(client.player) + (isPlayer && Mods.catching(client.player) ? " CATCHING" : "");
						if (!clip.equals(this.clip)) {
							System.out.println("[flesh] " + id + " tick " + f + ": " + clip);
							this.clip = clip;
						}
					} else {
						final Entity it = client.level.getEntity(now[0]);
						final String clip = FleshDragons.is(it) ? FleshDragons.shows(client, it) : Mods.catching(it) ? "CATCHING" : "";
						if (!clip.equals(this.clip)) {
							System.out.println("[flesh] " + id + " tick " + f + ": " + clip);
							this.clip = clip;
						}
					}
					// (the player is only there for the game's sake, unless they ride it)
					final boolean unseen = !isPlayer && other < 0 && !client.player.isPassenger();
					check.saw(f, new FleshCheck.Seen(there.state(), there.at(), there.guards(), there.myState(), there.myPlace(), there.myGuard(), there.crouching(), there.using(), there.height(),
						this.clip, client.level.getEntity(now[0]) instanceof LivingEntity living ? living.hurtTime : 0, there.yaw()));
					for (int sub = 1; sub < subs; sub++) {
						final float part = sub / (float) subs;
						FleshClock.part(part);
						for (int v = 0; v < views.length; v++) {
							aim(views[v], follow && client.level.getEntity(now[0]) != null ? client.level.getEntity(now[0]).getPosition(part).add(above) : look, distance, one);
							if (unseen) {
								Recorder.HIDDEN.add(client.player.getId());
							}
							if (v == 0) {
								Recorder.begin();
							}
							Film.draw(client, part, v == 0 ? 1.0F / subs : 0.0F);
							if (v == 0) {
								Recorder.end();
								frame(between, f * subs + sub - 1, state, grounds[0], client.level.getEntity(now[0]), now[0], part);
							}
							films.get(v).take(client, null);
						}
					}
					if (subs > 1) {
						FleshClock.part(1.0);
					}
					for (int v = 0; v < views.length; v++) {
						aim(views[v], follow && client.level.getEntity(now[0]) != null ? client.level.getEntity(now[0]).getPosition(1.0F).add(above) : look, distance, one);
						if (unseen) {
							Recorder.HIDDEN.add(client.player.getId());
						}
						// one who'd stand between this camera and the body is left out of its picture
						final boolean blocked = !eyes && other >= 0 && number(shover, "from", 0) == VIEWS.get(views[v])[0];
						if (blocked) {
							Recorder.HIDDEN.add(other);
						}
						if (v == 0) {
							Recorder.begin();
						}
						Film.draw(client, 1.0F, subs == 1 ? 1.0F : v == 0 ? 1.0F / subs : 0.0F);
						if (v == 0) {
							Recorder.end();
							if (subs > 1) {
								frame(between, f * subs + subs - 1, state, grounds[0], client.level.getEntity(now[0]), now[0], 1.0F);
							}
							frame(line, f, state, grounds[0], client.level.getEntity(now[0]), now[0]);
							if (otherState.length() > 0) {
								frame(otherLine, f, otherState, grounds[1], client.level.getEntity(other), other);
							}
						}
						fills[v] = Math.max(fills[v], follow ? fills(now[0]) : 0.0);
						looks.append("{\"f\":").append(f).append(",\"view\":\"").append(views[v]).append("\",\"without_shover\":").append(blocked)
							.append(eyes ? ",\"first\":" + client.options.getCameraType().isFirstPerson() : "").append(",\"camera\":[")
							.append(Recorder.camera.x).append(',').append(Recorder.camera.y).append(',').append(Recorder.camera.z).append("],\"vp\":[");
						for (int r = 0; r < 4; r++) {
							for (int c = 0; c < 4; c++) {
								looks.append(r + c == 0 ? "" : ",").append(Recorder.view.get(c, r));
							}
						}
						looks.append("]}\n");
						films.get(v).take(client, stills.contains(f) ? this.out.resolve(id + "." + views[v] + "." + String.format(java.util.Locale.ROOT, "%03d", f) + ".png") : null);
						// (your own body is drawn by another way in first person, and can't be left out of the picture)
						if (stills.contains(f) && !eyes) {
							// the same moment without shadows, with the bodies and then without: what differs is the bodies alone
							client.options.entityShadows().set(false);
							final String name = id + "." + views[v] + "." + String.format(java.util.Locale.ROOT, "%03d", f);
							// (its boxes are caught again: some poses go a little further each time they're drawn)
							Recorder.begin();
							Film.draw(client);
							Recorder.end();
							proof.append("{\"view\":\"").append(views[v]).append("\",\"body\":");
							frame(proof, f, state, grounds[0], client.level.getEntity(now[0]), now[0]);
							if (otherState.length() > 0) {
								proof.append(",\"shover\":");
								frame(proof, f, otherState, grounds[1], client.level.getEntity(other), other);
							}
							proof.append("}\n");
							this.still(client, name + ".with.png");
							Recorder.HIDDEN.addAll(Recorder.WATCHED);
							Film.draw(client);
							this.still(client, name + ".without.png");
							client.options.entityShadows().set(true);
						}
						Recorder.HIDDEN.clear();
					}
				});
				dump.write(line.toString());
				if (fine != null) {
					fine.write(between.toString());
				}
				if (second != null) {
					second.write(otherLine.toString());
				}
				cameras.write(looks.toString());
				// (a row a still: the line ends inside it go)
				proofs.write(proof.toString().replace("]}\n,", "]},").replace("]}\n}", "]}}"));
			}
		} finally {
			for (KeyMapping key : List.copyOf(held)) {
				this.context.getInput().releaseKey(key);
			}
			for (int i = 0; i < 200 && !this.context.computeOnClient(client -> this.stills == 0 && films.stream().allMatch(Film::done)); i++) {
				this.context.waitTick();
			}
			for (Film film : films) {
				film.close();
			}
		}
		if (!films.stream().allMatch(Film::done)) {
			throw new IllegalStateException("Pictures lost");
		}
		check.over();
		for (int v = 0; follow && v < views.length; v++) {
			System.out.println("[flesh] " + id + " " + views[v] + ": at most " + Math.round(fills[v] * 100.0) + " % of the way to the picture's edge");
			if (fills[v] > 1.0) {
				check.wrong.add("the " + views[v] + " camera cuts some of it off (" + Math.round(fills[v] * 100.0) + " %)");
			}
		}
		if (!check.wrong.isEmpty()) {
			this.leaveOut(id, String.join("; ", check.wrong));
			throw new IllegalStateException("not what it says it is: " + check.wrong);
		}
		this.context.runOnClient(client -> System.out.println("[flesh] " + id + " drawn but not in the dump: " + Recorder.SKIPPED));
	}

	/** A film that isn't what it says it is: put by under "invalid", why in its dumps' first lines, by names no measurer reads. */
	private void leaveOut(final String id, final String why) throws IOException {
		final Path by = Files.createDirectories(this.out.resolve("invalid"));
		final List<Path> files;
		try (var all = Files.list(this.out)) {
			files = all.filter(each -> each.getFileName().toString().startsWith(id + ".")).toList();
		}
		for (Path each : files) {
			final String name = each.getFileName().toString();
			if (!name.endsWith(".jsonl.gz")) {
				Files.move(each, by.resolve(name), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				continue;
			}
			final String text;
			try (var in = new java.util.zip.GZIPInputStream(Files.newInputStream(each))) {
				text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
			final String marked = text.startsWith("{\"v\":1,") ? text.replaceFirst("\\{", java.util.regex.Matcher.quoteReplacement("{\"invalid\":" + new com.google.gson.JsonPrimitive(why) + ",")) : text;
			try (var to = new GZIPOutputStream(Files.newOutputStream(by.resolve(name.replace(".jsonl.gz", ".jsonl.invalid.gz"))))) {
				to.write(marked.getBytes(StandardCharsets.UTF_8));
			}
			Files.delete(each);
		}
	}

	private void still(final Minecraft client, final String name) {
		this.stills++;
		net.minecraft.client.Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), image -> {
			try (image) {
				image.writeToFile(this.out.resolve(name));
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
			this.stills--;
		});
	}

	// ---- what happens

	/** What goes on unfilmed first: {"do": [things, one after the other], "until": a pattern of what the body shows, "near": blocks from its stand, "least" and "most": ticks}. */
	private void before(final JsonObject first, final ServerPlayer me, final int body, final Vec3 stand, final List<KeyMapping> held, final FleshCheck check,
		final java.util.function.Consumer<Minecraft> draw) {
		final JsonArray moves = first.has("do") ? first.getAsJsonArray("do") : new JsonArray();
		final java.util.regex.Pattern until = java.util.regex.Pattern.compile(text(first, "until", ""));
		final double near = number(first, "near", Double.MAX_VALUE);
		final int most = (int) number(first, "most", 400);
		int last = (int) number(first, "least", 0);
		for (JsonElement each : moves) {
			last = Math.max(last, (int) number(each.getAsJsonObject(), "at", 0));
		}
		String shows = "";
		for (int tick = 0; tick < most; tick++) {
			for (JsonElement each : moves) {
				final JsonObject move = each.getAsJsonObject();
				if ((int) number(move, "at", 0) == tick) {
					if ("dragon".equals(text(move, "act", ""))) {
						this.server.runOnServer(s -> FleshDragons.act(move, me, (LivingEntity) me.level().getEntity(body), stand));
					} else {
						this.act(move, me, body, held);
					}
				}
				if (move.has("for") && (int) (number(move, "at", 0) + number(move, "for", 0)) == tick) {
					this.letGo(text(move, "key", ""), held);
				}
			}
			this.context.waitTicks(1);
			shows = this.context.computeOnClient(client -> {
				tidy(client);
				draw.accept(client);
				return client.level.getEntity(body) instanceof Entity it && it.position().subtract(stand).horizontalDistance() <= near
					? FleshDragons.is(it) ? FleshDragons.shows(client, it) : "there" : null;
			});
			if (tick > last && shows != null && until.matcher(shows).find()) {
				System.out.println("[flesh] filmed from tick " + tick + ": " + shows);
				return;
			}
		}
		check.wrong.add("it never came to what is filmed: " + first + " (" + shows + ")");
	}

	/** How far towards the edge of the picture just drawn the body goes (1: to it), by the painted part of its boxes. */
	private static double fills(final int id) {
		double most = 0.0;
		for (Box box : Recorder.BOXES) {
			if (box.entity() != id) {
				continue;
			}
			final float[] b = box.shown() == null ? box.bounds() : box.shown();
			final double[] m = box.matrix();
			for (int corner = 0; corner < 8; corner++) {
				final double x = b[(corner & 1) * 3], y = b[1 + (corner >> 1 & 1) * 3], z = b[2 + (corner >> 2) * 3];
				final org.joml.Vector4f at = Recorder.view.transform(new org.joml.Vector4f((float) (m[0] * x + m[1] * y + m[2] * z + m[3] - Recorder.camera.x),
					(float) (m[4] * x + m[5] * y + m[6] * z + m[7] - Recorder.camera.y), (float) (m[8] * x + m[9] * y + m[10] * z + m[11] - Recorder.camera.z), 1.0F));
				most = Math.max(most, at.w <= 0.0F ? 99.0 : Math.max(Math.abs(at.x), Math.abs(at.y)) / at.w);
			}
		}
		return most;
	}

	private void act(final JsonObject move, final ServerPlayer me, final int body, final List<KeyMapping> held) {
		final String what = text(move, "act", "");
		switch (what) {
			// (Kitchen without Powers) the bash as its key would do it
			case "bash" -> this.server.runOnServer(s -> Mods.must("com.jaymoskitchen.pw.combat.Bash", "bash", me, (float) number(move, "share", 1.0)));
			// (Powers) their guard broken by whoever stands before them, as a worn-down stance or a parry breaks it
			case "posture" -> this.server.runOnServer(s -> {
				if (Mods.POWERS) {
					Mods.must("com.jaymospowers.fight.Posture", "breakGuard", me.level().getEntity(body), me, false);
				} else {
					Mods.must("com.jaymoskitchen.pw.combat.Stagger", "stagger", me.level(), me.level().getEntity(body), me, me.position(), 1.0F, 0);
				}
			});
			case "calm" -> this.server.runOnServer(s -> ((Mob) me.level().getEntity(body)).setAggressive(false));
			// (Powers) a mob's guard, up or down, as its fighting would hold it
			case "mob_guard" -> this.server.runOnServer(s -> Mods.must("com.jaymospowers.fight.Guard", "hold", me.level().getEntity(body), number(move, "up", 1) > 0,
				Mods.constant("com.jaymospowers.fight.GuardStance", "MIDDLE")));
			// ("finisher_begun": the same, for a case that doesn't let it come to its end)
			case "finisher", "finisher_begun" -> this.server.runOnServer(s -> {
				final String in = Mods.POWERS ? "com.jaymospowers.core.finisher.Finishers" : "com.jaymoskitchen.pw.core.finisher.Finishers";
				Mods.must(in, Mods.POWERS ? "play" : "begin", me.level(), me, me.level().getEntity(body), Mods.constant(in + "$Kind", text(move, "kind", "")));
			});
			// (Kitchen without Powers) their posture broken, down on a knee for so long, as worn down by blows
			case "broken" -> this.server.runOnServer(s -> {
				final LivingEntity it = (LivingEntity) me.level().getEntity(body);
				Mods.must("com.jaymoskitchen.pw.combat.Poise", "guardBroken", it, me);
				Mods.must("com.jaymoskitchen.pw.combat.Poise", "holdBroken", it, (int) number(move, "ticks", 60));
			});
			// (Powers) the bond made only now: a symbiote that's there from the start goes for whoever lies beside it, on its own
			case "bond" -> this.server.runOnServer(s -> bond(me, (int) number(move, "parts", 1)));
			// (Powers) a symbiote's execution with empty hands: needs "bond"
			case "execution" -> this.server.runOnServer(s -> Mods.must("com.jaymospowers.power.web.WebExecutions", "begin", me.level(), me, me.level().getEntity(body),
				Mods.constant("com.jaymospowers.power.web.WebExecutions$Move", text(move, "kind", ""))));
			case "look" -> this.context.runOnClient(client -> {
				client.player.setYRot((float) number(move, "yaw", 0));
				client.player.setYHeadRot((float) number(move, "yaw", 0));
				client.player.setXRot((float) number(move, "pitch", 0));
			});
			// turning on the spot, so many degrees a tick for so long
			case "turn" -> {
				this.turnBy = (float) number(move, "by", 9);
				this.turns = (int) number(move, "ticks", 10);
			}
			// shoved at so many blocks a tick, and catching their balance for so long: what a bash does to whoever it meets, with nobody there to give it
			case "shoved" -> this.server.runOnServer(s -> {
				final LivingEntity it = (LivingEntity) me.level().getEntity(body);
				final double x = number(move, "x", 0), y = number(move, "y", 0.1), z = number(move, "z", -0.4);
				it.push(x, y, z);
				it.syncVelocity = true;
				Mods.must("com.jaymoskitchen.ragdoll.BalanceShoves", "shove", it, x, y, z, 0.6, (float) number(move, "strength", 0.5), (int) number(move, "reel", 20));
			});
			case "kick" -> this.server.runOnServer(s -> Mods.must("com.jaymoskitchen.pw.combat.Bash", "kick", me));
			case "key" -> {
				final KeyMapping key = this.key(text(move, "key", ""));
				if (move.has("for")) {
					this.context.getInput().holdKey(key);
					held.add(key);
				} else {
					this.context.getInput().pressKey(key);
				}
			}
			// (the wheel: with a guard up, its next stance)
			case "scroll" -> this.context.getInput().scroll(number(move, "by", 1));
			// so many strokes of a string, each clicked as the one before it is done
			case "strokes" -> {
				this.strokes = (int) number(move, "count", 1);
			}
			// (Powers) struck on a part, as a blow that landed there shows
			case "struck" -> this.server.runOnServer(s -> {
				final LivingEntity it = (LivingEntity) me.level().getEntity(body);
				final net.minecraft.world.damagesource.DamageSource source = new net.minecraft.world.damagesource.DamageSource(it.damageSources().generic().typeHolder(),
					it.position().add(0.0, 1.0, 2.0));
				me.level().broadcastDamageEvent(it, source);
				Mods.must("com.jaymospowers.core.HitReactions", "onHit", it, source, Mods.constant("com.jaymospowers.core.wounds.BodyPart", text(move, "part", "")), (float) number(move, "by", 5));
			});
			// flat on the belly, or up again, as its key does it (it has none set)
			case "crawl" -> this.context.runOnClient(client -> {
				if (number(move, "down", 1) > 0) {
					Mods.must("com.jaymospowers.client.CrawlTaps", "goProne", client.player, false);
				} else {
					Mods.must("com.jaymospowers.client.CrawlTaps", "stop");
				}
			});
			// (a mob with its own mind) whom it fights
			case "target" -> this.server.runOnServer(s -> {
				((Mob) me.level().getEntity(body)).setNoAi(false);
				((Mob) me.level().getEntity(body)).setTarget(me);
				((Mob) me.level().getEntity(body)).setAggressive(true);
			});
			case "walk" -> this.server.runOnServer(s -> {
				final Mob mob = (Mob) me.level().getEntity(body);
				mob.getNavigation().moveTo(mob.getX() + number(move, "x", 0), mob.getY(), mob.getZ() + number(move, "z", 0), number(move, "speed", 1.0));
			});
			case "strafe" -> this.server.runOnServer(s -> {
				// (a mob fighting with a bow or a spear goes so: for one tick, so it's told each tick)
				final Mob mob = (Mob) me.level().getEntity(body);
				mob.getMoveControl().strafe((float) number(move, "ahead", 0), (float) number(move, "side", 0.5));
			});
			case "swing" -> this.server.runOnServer(s -> {
				final Mob mob = (Mob) me.level().getEntity(body);
				mob.setAggressive(true);
				mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			});
			case "aggressive" -> this.server.runOnServer(s -> ((Mob) me.level().getEntity(body)).setAggressive(true));
			case "limp" -> this.server.runOnServer(s -> {
				final Entity entity = me.level().getEntity(body);
				final double x = number(move, "x", 0), y = number(move, "y", 0.2), z = number(move, "z", -0.4);
				if (entity instanceof ServerPlayer player) {
					Mods.must("com.jaymoskitchen.ragdoll.LivingRagdolls", "knock", player, x, y, z);
				} else {
					Mods.must("com.jaymoskitchen.ragdoll.MobRagdolls", "thrown", entity, x, y, z);
				}
			});
			case "command" -> this.server.runCommand(text(move, "command", ""));
			default -> throw new IllegalStateException("No such act: " + what);
		}
	}

	/** (Powers) hurts a part of the body by little blows till it shows in how it stands and walks, its health made good each time. */
	private void hurt(final ServerPlayer me, final int body, final String part) {
		for (int i = 0; i < 40; i++) {
			final boolean shows = this.server.computeOnServer(s -> {
				final LivingEntity it = (LivingEntity) me.level().getEntity(body);
				if ((Integer) Mods.call("com.jaymospowers.core.MobHurtStances", "hurt", it) != 0) {
					return true;
				}
				Mods.must("com.jaymospowers.core.wounds.Wounds", "hurtPart", it, Mods.constant("com.jaymospowers.core.wounds.BodyPart", part), 1.0F, null);
				Mods.call("com.jaymospowers.core.MobHurtStances", "refresh", it);
				it.setHealth(it.getMaxHealth());
				return false;
			});
			if (shows) {
				return;
			}
			this.context.waitTicks(5);
		}
		throw new IllegalStateException("It doesn't show a hurt " + part);
	}

	private void letGo(final String name, final List<KeyMapping> held) {
		final KeyMapping key = this.key(name);
		this.context.getInput().releaseKey(key);
		held.remove(key);
	}

	KeyMapping key(final String name) {
		return this.context.computeOnClient(client -> switch (name) {
			case "forward" -> client.options.keyUp;
			case "back" -> client.options.keyDown;
			case "left" -> client.options.keyLeft;
			case "right" -> client.options.keyRight;
			case "sneak" -> client.options.keyShift;
			case "sprint" -> client.options.keySprint;
			case "jump" -> client.options.keyJump;
			case "attack" -> client.options.keyAttack;
			case "use" -> client.options.keyUse;
			case "combat" -> (KeyMapping) Mods.field("com.jaymoskitchen.pw.client.combat.CombatModeClient", "key");
			case "shove" -> (KeyMapping) Mods.field("com.jaymoskitchen.pw.client.combat.ShoveClient", "shoveKey");
			case "dodge" -> (KeyMapping) Mods.call("com.jaymospowers.client.fight.DodgeClient", "key");
			case "guard" -> (KeyMapping) Mods.call(Mods.POWERS ? "com.jaymospowers.client.fight.GuardKeyClient" : "com.jaymoskitchen.pw.client.combat.GuardKeyClient", "key");
			default -> throw new IllegalStateException("No such key: " + name);
		});
	}

	/** Strokes of a string still to click, and the clip last said in the log. */
	private int strokes, strokeWait;
	/** Ticks still to turn on the spot, and the degrees of each. */
	private int turns;
	private float turnBy;
	/** Ticks a dragon still turns to the player. */
	private int faces;
	private String clip = "";

	private void nextStroke(final ServerPlayer me) {
		if (this.strokes < 1 || this.strokeWait-- > 0) {
			return;
		}
		final boolean now = this.server.computeOnServer(s -> {
			final Object swing = Mods.call("com.jaymospowers.fight.Swing", "of", me);
			return swing == null || !String.valueOf(Mods.get(swing, "state")).equals("ATTACK");
		});
		if (now) {
			this.context.getInput().pressKey(this.key("attack"));
			this.strokes--;
			this.strokeWait = 3;
		}
	}

	/** (Powers) Bonded with a symbiote, calm and fed, {@code parts} of it out (WebSymbioteState's numbers). */
	private static void bond(final ServerPlayer player, final int parts) {
		Mods.attach(player, "com.jaymospowers.power.web.WebSymbiote", "STATE",
			Mods.make("com.jaymospowers.power.web.WebSymbioteState", true, 100, 0, 0, parts, 0, 100, 0));
	}

	/** Whether the player is drawn in the middle of a bash with their guard up, which is no clip of its own. */
	private static boolean bashing(final Minecraft client, final Object anim) {
		try {
			return anim != null && (Float) Mods.on(anim, "bashProgress", (float) client.player.tickCount) > 0.0F;
		} catch (IllegalStateException e) {
			// (a version without it: then a bash shows only by whom it moves)
			return false;
		}
	}

	/** The player ready to fight, or not, as either pack has it. */
	@SuppressWarnings("unchecked")
	void fightMode(final boolean on) {
		if (Mods.POWERS) {
			// (always off first: the client tells the server only of a change, and what a case before left the server with was wiped)
			this.context.runOnClient(client -> {
				Mods.call("com.jaymospowers.client.fight.FightModeClient", "sheathed");
				if (on) {
					Mods.call("com.jaymospowers.client.fight.FightModeClient", "engage");
				}
			});
			for (int i = 0; i < 20 && this.server.computeOnServer(s -> !Boolean.valueOf(on).equals(Mods.call("com.jaymospowers.fight.FightMode", "on", player(s)))); i++) {
				this.context.waitTicks(1);
			}
		} else {
			this.server.runOnServer(s -> ((AttachmentTarget) player(s)).setAttached((AttachmentType<Boolean>) Mods.field("com.jaymoskitchen.pw.combat.CombatStance", "MODE"), on));
		}
	}

	static void tidy(final Minecraft client) {
		Mods.call(Mods.POWERS ? "com.jaymospowers.client.KeyClashes" : "com.jaymoskitchen.pw.client.KeyClashes", "skipAll");
		if (client.gui.screen() != null) {
			client.gui.setScreen(null);
		}
		// (in first person your own body isn't drawn, and the packs change the view on their own)
		if (!eyes) {
			client.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		}
	}

	private static void aim(final String view, final Vec3 look, final double distance, final JsonObject one) {
		if (eyes) {
			FleshCamera.on = false;
			return;
		}
		final double[] v = VIEWS.get(view);
		final JsonObject around = one.has("around") ? one.getAsJsonObject("around") : new JsonObject(), up = one.has("elevations") ? one.getAsJsonObject("elevations") : new JsonObject();
		FleshCamera.round(look.x, look.y, look.z, 0.0F, number(around, view, v[0]), number(up, view, v[1]), distance * v[2]);
	}

	static void place(final ServerPlayer player, final Vec3 at, final float yaw) {
		player.teleportTo(player.level(), at.x, at.y, at.z, java.util.Set.of(), yaw, 0.0F, true);
	}

	private static LivingEntity near(final ServerPlayer player, final Vec3 at) {
		return player.level().getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(3.0), e -> !(e instanceof Player) && e.entityTags().contains("flesh")).getFirst();
	}

	static ServerPlayer player(final MinecraftServer server) {
		return server.getPlayerList().getPlayers().getFirst();
	}

	// ---- writing it down

	Writer gz(final String name) throws IOException {
		return new PrintWriter(new java.io.OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(this.out.resolve(name))), StandardCharsets.UTF_8));
	}

	static String head(final String id, final String body, final String armour, final String held, final String move, final String commit, final String ground) {
		return "{\"v\":1,\"case\":\"" + id + "\",\"body\":\"" + body + "\",\"armour\":\"" + armour + "\",\"held\":\"" + held + "\",\"move\":\"" + move + "\",\"seed\":1,\"commit\":\""
			+ commit + "\",\"fps\":20,\"ground\":" + ground + "}\n";
	}

	static void frame(final StringBuilder to, final int f, final String state, final boolean grounded, final Entity entity, final int id) {
		frame(to, f, state, grounded, entity, id, 1.0F);
	}

	/** {@code part} of the way from the last tick to this one. */
	private static void frame(final StringBuilder to, final int f, final String state, final boolean grounded, final Entity entity, final int id, final float part) {
		final Vec3 at = entity == null ? Vec3.ZERO : entity.getPosition(part);
		final float yaw = entity instanceof LivingEntity living ? net.minecraft.util.Mth.rotLerp(part, living.yBodyRotO, living.yBodyRot) : 0.0F;
		to.append("{\"f\":").append(f).append(",\"t\":").append(f).append(",\"state\":\"").append(state.equals("standing") && Mods.catching(entity) ? "staggering" : state)
			.append("\",\"on_ground\":").append(grounded).append(",\"root\":[").append(round(at.x)).append(',').append(round(at.y))
			.append(',').append(round(at.z)).append("],\"yaw\":").append(round(yaw))
			.append(",\"width\":").append(entity == null ? 0.0 : round(entity.getBbWidth())).append(",\"height\":").append(entity == null ? 0.0 : round(entity.getBbHeight())).append(",\"cubes\":[");
		boolean first = true;
		for (Box box : Recorder.BOXES) {
			if (box.entity() != id) {
				continue;
			}
			to.append(first ? "" : ",").append("{\"p\":\"").append(box.path()).append("\",\"l\":\"").append(box.layer()).append("\",\"k\":\"").append(box.texture().replace("\"", ""))
				.append("\",\"n\":").append(box.n()).append(",\"b\":[");
			for (int i = 0; i < 6; i++) {
				to.append(i == 0 ? "" : ",").append(round(box.bounds()[i]));
			}
			if (box.shown() != null) {
				to.append("],\"d\":[");
				for (int i = 0; i < 6; i++) {
					to.append(i == 0 ? "" : ",").append(round(box.shown()[i]));
				}
			}
			to.append("],\"m\":[");
			for (int i = 0; i < 12; i++) {
				to.append(i == 0 ? "" : ",").append(round(box.matrix()[i]));
			}
			to.append("]}");
			first = false;
		}
		to.append("]}\n");
	}

	static double round(final double value) {
		return Math.round(value * 1.0E5) / 1.0E5;
	}

	static String text(final JsonObject from, final String key, final String otherwise) {
		return from.has(key) ? from.get(key).getAsString() : otherwise;
	}

	static double number(final JsonObject from, final String key, final double otherwise) {
		return from.has(key) ? from.get(key).getAsDouble() : otherwise;
	}
}
