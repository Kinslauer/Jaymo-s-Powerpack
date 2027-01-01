package com.jaymospowers.test.flesh;

import com.google.gson.JsonObject;
import com.jaymospowers.test.flesh.FleshMoves.Cannot;
import com.jaymospowers.test.flesh.FleshMoves.Play;
import com.jaymospowers.test.flesh.Recorder.Box;
import com.jaymospowers.test.flesh.mixin.GoalsAccessor;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only: cases of the census (tools/flesh/census.py), one after another on one set, with no film: each only dumped.
 * census.tsv says of each what came of it: "played", "still" (played, but nothing of the body moved), or why it can't be;
 * how long it took; how far the body moved in itself (blocks); and the notes.
 */
final class FleshCensus {
	/** A body that moved less than this in itself (blocks) has only breathed. */
	private static final double MOVED = 0.03;

	private final FleshShots rig;
	private final BlockPos at;
	private final Vec3 stand;
	private final String ground;
	private int watched;

	FleshCensus(final FleshShots rig, final BlockPos at) {
		this.rig = rig;
		this.at = at;
		rig.server.runOnServer(s -> {
			final ServerPlayer me = FleshShots.player(s);
			me.teleportTo(at.getX() + 0.5, at.getY() + 12, at.getZ() - 12.5);
		});
		rig.context.waitTicks(20);
		rig.server.runOnServer(s -> Stages.build(FleshShots.player(s).level(), at, "flat"));
		rig.server.runCommand("gamerule immediate_respawn false");
		this.stand = new Vec3(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		this.ground = rig.server.computeOnServer(s -> Stages.boxes(FleshShots.player(s).level(), at));
		rig.context.waitTicks(40);
	}

	/** Plays a case; what came of it, as a line of census.tsv. */
	String play(final JsonObject one) throws IOException {
		final String id = one.get("id").getAsString();
		final long began = System.nanoTime();
		final double[] moved = new double[1];
		final int[] frames = new int[1];
		String how, note = "";
		try {
			final Play play = this.film(one, id, moved, frames);
			note = play.note;
			if (play.forced && Force.played == 0) {
				how = "its model never plays this clip";
			} else {
				how = moved[0] >= MOVED || id.endsWith("__state.standing") || id.endsWith("__rest") ? "played" : "still";
			}
		} catch (Cannot e) {
			how = e.getMessage();
		} catch (RuntimeException e) {
			e.printStackTrace(System.out);
			Throwable deep = e;
			while (deep.getCause() != null) {
				deep = deep.getCause();
			}
			how = deep instanceof Cannot ? deep.getMessage() : "failed: " + e.getMessage() + " (" + deep + ")";
		} finally {
			Recorder.end();
		}
		if (!how.equals("played") && !how.equals("still")) {
			Files.deleteIfExists(this.rig.out.resolve(id + ".jsonl.gz"));
		}
		final String line = String.join("\t", id, how.replaceAll("\\s+", " "), String.format(java.util.Locale.ROOT, "%.2f", (System.nanoTime() - began) / 1.0E9), String.valueOf(frames[0]),
			String.format(java.util.Locale.ROOT, "%.3f", moved[0]), note);
		Files.writeString(this.rig.out.resolve("census.tsv"), line + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		return line;
	}

	private ServerPlayer me(final net.minecraft.server.MinecraftServer server) {
		this.serverNow = server;
		return FleshShots.player(server);
	}

	/** The body now: itself, or what's left of it. */
	private LivingEntity body(final net.minecraft.server.MinecraftServer server) {
		// (a corpse lies there in its place: no living body any more)
		return this.me(server).level().getEntity(this.watched) instanceof LivingEntity it ? it : null;
	}

	private Play film(final JsonObject one, final String id, final double[] moved, final int[] frames) throws IOException {
		final JsonObject body = one.getAsJsonObject("body"), move = one.getAsJsonObject("move");
		final String key = body.get("key").getAsString(), worn = one.get("worn").getAsString(), held = one.get("held").getAsString();
		final boolean isPlayer = key.startsWith("player.");
		// the set as it was
		this.rig.context.runOnClient(client -> {
			Force.nothing();
			FleshTable.nothing();
			FleshClips.stop();
			FleshBodies.plainSeen(client.player.getUUID());
			if (client.player.isDeadOrDying()) {
				client.player.respawn();
				client.gui.setScreen(null);
			}
		});
		for (int i = 0; i < 40 && !this.rig.context.computeOnClient(client -> client.player != null && !client.player.isDeadOrDying()); i++) {
			this.rig.context.waitTick();
		}
		this.rig.server.runOnServer(s -> {
			final ServerPlayer me = this.me(s);
			me.stopRiding();
			me.level().getEntitiesOfClass(Entity.class, new AABB(Vec3.atCenterOf(this.at), Vec3.atCenterOf(this.at)).inflate(60.0), e -> !(e instanceof Player)).forEach(Entity::discard);
			for (BlockPos p : BlockPos.betweenClosed(this.at.offset(-12, 0, -12), this.at.offset(12, 6, 12))) {
				if (!me.level().getBlockState(p).isAir()) {
					me.level().setBlock(p, Blocks.AIR.defaultBlockState(), 2);
				}
			}
			if (me.isSleeping()) {
				me.stopSleeping();
			}
			FleshTable.undo(me);
			FleshBodies.plain(me);
			me.getInventory().clearContent();
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				me.setItemSlot(slot, net.minecraft.world.item.ItemStack.EMPTY);
			}
			FleshBodies.heal(me);
			me.setDeltaMovement(Vec3.ZERO);
			FleshShots.place(me, isPlayer ? this.stand : this.stand.add(0, 0, 24), 0.0F);
		});
		final FleshBodies.Look look = worn.equals("none") ? null : this.rig.context.computeOnClient(client -> FleshBodies.look(one, worn, isPlayer));
		int wait = 3;
		if (isPlayer) {
			wait = this.rig.server.computeOnServer(s -> {
				this.watched = this.me(s).getId();
				return FleshBodies.become(this.me(s), key.substring(7));
			});
		} else {
			if (body.get("id").getAsString().equals("jaymoskingdoms:fog_wisp")) {
				this.wisp();
			} else {
			this.rig.server.runCommand("summon " + body.get("id").getAsString() + " " + this.stand.x + " " + this.stand.y + " " + this.stand.z
				+ " {Tags:[\"flesh\"],Silent:1b,PersistenceRequired:1b,Rotation:[0f,0f]}");
			}
			this.watched = this.rig.server.computeOnServer(s -> {
				final List<Entity> found = this.me(s).level().getEntitiesOfClass(Entity.class, new AABB(this.stand, this.stand).inflate(4.0), e -> e.entityTags().contains("flesh"));
				if (found.isEmpty()) {
					throw new Cannot("the game wouldn't summon " + body.get("id").getAsString());
				}
				if (!(found.getFirst() instanceof LivingEntity it)) {
					throw new Cannot("not a living body");
				}
				if (it instanceof Mob mob) {
					((GoalsAccessor) mob).flesh$goals().removeAllGoals(goal -> true);
					((GoalsAccessor) mob).flesh$targets().removeAllGoals(goal -> true);
					mob.getBrain().removeAllBehaviors();
				}
				if (it.getClass().getSimpleName().equals("Xenophage")) {
					// (it comes up out of the ground when it's made, for longer than most films last)
					Mods.on(it, "setAction", 0, 0);
				}
				it.snapTo(this.stand.x, this.stand.y, this.stand.z, 0.0F, 0.0F);
				it.setYBodyRot(0.0F);
				it.setYHeadRot(0.0F);
				return it.getId();
			});
		}
		final String[] on = this.rig.server.computeOnServer(s -> {
			final LivingEntity it = this.body(s);
			if (look != null) {
				FleshBodies.wear(it, look);
			}
			if (!held.equals("none")) {
				it.setItemSlot(EquipmentSlot.MAINHAND, FleshBodies.held(held));
			}
			return new String[] {FleshBodies.armour(it), held.equals("none") ? "" : String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it.getMainHandItem().getItem()))};
		});
		// (asked on the drawing thread: some of what a move is read from is the client's)
		final Play play = this.rig.context.computeOnClient(client -> FleshMoves.of(move, isPlayer, () -> client.isSameThread() ? this.seen() : this.living(), this::meNow));
		if (isPlayer && Mods.POWERS) {
			this.rig.fightMode(play.fight);
		}
		final float tall = this.rig.server.computeOnServer(s -> this.body(s).getBbHeight());
		this.rig.context.runOnClient(client -> {
			Recorder.WATCHED.clear();
			Recorder.WATCHED.add(this.watched);
			Recorder.SKIPPED.clear();
			client.player.setYBodyRot(0.0F);
			this.aim(client, tall);
		});
		this.rig.context.waitTicks(wait + 3);
		final List<KeyMapping> keys = new ArrayList<>();
		final Map<String, double[]> rest = new HashMap<>();
		final int[] air = new int[1];
		this.rig.context.runOnClient(client -> {
			this.draw(client, tall);
			this.places(client, rest);
			if (rest.isEmpty()) {
				throw new Cannot("nothing is drawn for this body");
			}
			if (worn.startsWith("bb.") && !worn.startsWith("bb.golem_gear_") && Recorder.BOXES.stream().noneMatch(box -> Names.part(box.texture()).contains(worn.substring(worn.lastIndexOf('.') + 1)))) {
				play.note += (play.note.isEmpty() ? "" : "; ") + "no texture drawn is named " + worn.substring(worn.lastIndexOf('.') + 1);
			}
		});
		try (Writer dump = this.rig.gz(id + ".jsonl.gz")) {
			dump.write(FleshShots.head(id, key, on[0], on[1], move.get("key").getAsString(), System.getenv().getOrDefault("FLESH_COMMIT", ""), this.ground));
			for (String name : play.keys) {
				final KeyMapping press = this.rig.key(name);
				this.rig.context.getInput().holdKey(press);
				keys.add(press);
			}
			for (int tick = 0; tick < play.ticks; tick++) {
				final int f = tick;
				this.rig.server.runOnServer(s -> {
					if (this.body(s) != null) {
						play.server.at(f);
					} else if (this.me(s).level().getEntity(this.watched) instanceof Entity left) {
						play.corpse.accept(f, left);
					}
				});
				if (f == 0) {
					this.rig.context.runOnClient(client -> play.client.at(0));
				}
				this.rig.context.waitTicks(1);
				final String state = this.rig.server.computeOnServer(s -> this.follow(s));
				if (state == null) {
					// (gone, as the dead go: what was filmed of it stands)
					break;
				}
				final boolean grounded = this.rig.server.computeOnServer(s -> this.me(s).level().getEntity(this.watched).onGround());
				air[0] += grounded ? 0 : 1;
				final StringBuilder line = new StringBuilder();
				this.rig.context.runOnClient(client -> {
					if (f > 0 && client.level.getEntity(this.watched) != null) {
						play.client.at(f);
					}
					this.draw(client, tall);
					FleshShots.frame(line, f, state, grounded, client.level.getEntity(this.watched), this.watched);
					final Map<String, double[]> now = new HashMap<>();
					this.places(client, now);
					now.forEach((part, place) -> {
						final double[] was = rest.get(part);
						if (was != null) {
							moved[0] = Math.max(moved[0], Math.sqrt((place[0] - was[0]) * (place[0] - was[0]) + (place[1] - was[1]) * (place[1] - was[1]) + (place[2] - was[2]) * (place[2] - was[2])));
						}
					});
				});
				dump.write(line.toString());
				frames[0]++;
			}
		} finally {
			for (KeyMapping key2 : keys) {
				this.rig.context.getInput().releaseKey(key2);
			}
		}
		if (air[0] > 0) {
			play.note += (play.note.isEmpty() ? "" : "; ") + "off the ground in " + air[0] + " of " + frames[0];
		}
		return play;
	}

	/** A fog-wight's wisp comes apart at once unless its wight lives: one of them stands off behind the camera, and sends it out as a light. */
	private void wisp() {
		this.rig.server.runOnServer(s -> {
			final net.minecraft.server.level.ServerLevel level = this.me(s).level();
			final Entity wight = make(level, "jaymoskingdoms:fog_wight"), wisp = make(level, "jaymoskingdoms:fog_wisp");
			((Mob) wight).setNoAi(true);
			wight.snapTo(this.stand.x - 20.0, this.stand.y, this.stand.z + 20.0, 0.0F, 0.0F);
			wisp.snapTo(this.stand.x, this.stand.y, this.stand.z, 0.0F, 0.0F);
			wisp.addTag("flesh");
			wisp.setSilent(true);
			Mods.on(wisp, "setup", wight, null, this.stand);
			level.addFreshEntity(wight);
			level.addFreshEntity(wisp);
		});
	}

	private static Entity make(final net.minecraft.server.level.ServerLevel level, final String id) {
		return net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.parse(id)).create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
	}

	private LivingEntity living() {
		return this.body(this.serverNow);
	}

	private LivingEntity seen() {
		return (LivingEntity) Minecraft.getInstance().level.getEntity(this.watched);
	}

	private net.minecraft.server.MinecraftServer serverNow;

	private ServerPlayer meNow() {
		return this.me(this.serverNow);
	}

	/** What the body is doing; its corpse is watched on in its place. Null when nothing is left. */
	private String follow(final net.minecraft.server.MinecraftServer server) {
		final Entity now = this.me(server).level().getEntity(this.watched);
		if (now instanceof LivingEntity living) {
			return Mods.state(living);
		}
		if (now != null) {
			return "dead";
		}
		for (Entity left : this.me(server).level().getEntitiesOfClass(Entity.class, new AABB(this.stand, this.stand).inflate(8.0), e -> e.getClass().getName().endsWith(".CorpseEntity"))) {
			this.watched = left.getId();
			return "dead";
		}
		return null;
	}

	/** One camera, off its front corner, that goes along with it. */
	private void aim(final Minecraft client, final float tall) {
		final Entity it = client.level.getEntity(this.watched);
		final Vec3 to = it == null ? this.stand : it.position();
		FleshCamera.round(to.x, to.y + tall * 0.5, to.z, 0.0F, -50, 12, Math.max(4.0, tall * 2.5));
	}

	private void draw(final Minecraft client, final float tall) {
		FleshShots.tidy(client);
		Recorder.WATCHED.clear();
		Recorder.WATCHED.add(this.watched);
		this.aim(client, tall);
		Recorder.begin();
		Film.draw(client);
		Recorder.end();
	}

	/** Where the middle of each box of the body is, from its feet. */
	private void places(final Minecraft client, final Map<String, double[]> to) {
		final Entity it = client.level.getEntity(this.watched);
		final Vec3 feet = it == null ? this.stand : it.position();
		for (Box box : Recorder.BOXES) {
			if (box.layer().equals("held")) {
				continue;
			}
			final float[] b = box.bounds();
			final double x = (b[0] + b[3]) / 2, y = (b[1] + b[4]) / 2, z = (b[2] + b[5]) / 2;
			final double[] m = box.matrix();
			to.put(box.path() + "#" + box.layer() + "#" + box.texture() + "#" + box.n(), new double[] {m[0] * x + m[1] * y + m[2] * z + m[3] - feet.x,
				m[4] * x + m[5] * y + m[6] * z + m[7] - feet.y, m[8] * x + m[9] * y + m[10] * z + m[11] - feet.z});
		}
	}
}
