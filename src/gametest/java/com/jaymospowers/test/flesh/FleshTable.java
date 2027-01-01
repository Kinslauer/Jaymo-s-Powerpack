package com.jaymospowers.test.flesh;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jaymospowers.test.flesh.FleshMoves.Cannot;
import com.jaymospowers.test.flesh.FleshMoves.Play;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only: the moves of tools/flesh/moves/*.json, each begun by what in the game begins it. A row is {"class": a pose class's
 * full name} or {"act": an act's set, as the census writes it}, "ticks", "held" (an item it needs in the hand), "why" (it can't be
 * played; "player_why": not by a player), "names" ({an act's name: what's its own in the row}), "note", and "steps". A step is done "at" one tick, or at each from "from" to "to", and is one of
 * {"attach": "Type.FIELD", "value": V} (one of our attachments, on the body, server side), {"call": "Type.method", "with": [V...],
 * "side": "server" or "client"}, {"put": "Type.MAP", "value": V} (a client map by the body's id), and {"state": "Type.KEY",
 * "value": V} (what the body's drawing state says, in place of what the game read: the pose alone, drawn as the game draws it).
 * A value V is a number, true, null, a "text"; "=..." a sum of t (ticks since the start), now (game time at the start), id; or
 * {"make": "Type", "with": [V...]}, {"enum": "Type.NAME"}, {"field": "Type.NAME"}, {"get": V, "of": "field"}, {"call": ...},
 * {"floats": [...]}, {"ints": [...]}, {"list": [...]}, {"vec": [x, y, z]} (off the body's feet, x to its left and z ahead),
 * {"item": "id"}, {"is": "body", "me", "foe", "level"}. {name} and {NAME} are the last part of an act's own id.
 */
public final class FleshTable {
	private static final List<JsonObject> ROWS = new ArrayList<>();

	private record Forced(RenderStateDataKey<?> key, Supplier<Object> value) {
	}

	/** What this body's drawing state is made to say, now. Render thread only. */
	private static final List<Forced> FORCED = new ArrayList<>();
	private static int forcedOn = -1;
	private static LivingEntity foe;

	private FleshTable() {
	}

	/** The attachments these moves put on a body, to take off your own before the next case. */
	private static final java.util.Set<String> PUT_ON = new java.util.LinkedHashSet<>();

	/** Server thread. */
	static void undo(final ServerPlayer me) {
		for (String each : PUT_ON) {
			final String[] at = split(each);
			Mods.attach(me, at[0], at[1], null);
		}
		PUT_ON.clear();
	}

	static void nothing() {
		FORCED.clear();
		forcedOn = -1;
		foe = null;
	}

	/** A body's drawing state has just been read from it. */
	@SuppressWarnings("unchecked")
	public static void read(final Entity entity, final Object state) {
		if (entity.getId() == forcedOn) {
			for (Forced each : FORCED) {
				((FabricRenderState) state).setData((RenderStateDataKey<Object>) each.key, each.value.get());
			}
		}
	}

	private static final String TWIN = "com.jaymoskitchen.pw.";

	/**
	 * The row for a pose class, or for an act's set; null if there's none. Kitchen carries copies of some of Powers' poses under
	 * {@link #TWIN}, drawn only where Powers isn't: they begin as Powers' own do.
	 */
	static JsonObject row(final String field, final String name) {
		if (name.startsWith(TWIN) && !Mods.POWERS) {
			final JsonObject other = find(field, "com.jaymospowers." + name.substring(TWIN.length()));
			if (other != null) {
				return JsonParser.parseString(other.toString().replace("com.jaymospowers.", TWIN)).getAsJsonObject();
			}
		}
		return find(field, name);
	}

	private static JsonObject find(final String field, final String name) {
		if (ROWS.isEmpty()) {
			try (var files = Files.list(Path.of(System.getenv().getOrDefault("FLESH_MOVES", "tools/flesh/moves")))) {
				for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
					JsonParser.parseString(Files.readString(file)).getAsJsonArray().forEach(each -> ROWS.add(each.getAsJsonObject()));
				}
			} catch (IOException e) {
				throw new IllegalStateException(e);
			}
		}
		JsonObject found = null;
		for (JsonObject each : ROWS) {
			if (each.has(field) && each.get(field).getAsString().equals(name)) {
				found = each;
			}
		}
		return found;
	}

	/** Sets {@code play} up as {@code row} says; {@code name} is what an act's own id ends in. */
	static void play(final Play play, final JsonObject whole, final String name, final boolean isPlayer, final Supplier<LivingEntity> body, final Supplier<ServerPlayer> me) {
		// (one name's own steps, where they differ)
		final JsonObject own = whole.has("names") && whole.getAsJsonObject("names").has(name) ? whole.getAsJsonObject("names").getAsJsonObject(name) : whole;
		final JsonObject row = own == whole ? whole : whole.deepCopy();
		if (own != whole) {
			own.entrySet().forEach(each -> row.add(each.getKey(), each.getValue()));
		}
		if (row.has("player_why") && isPlayer) {
			throw new Cannot(row.get("player_why").getAsString());
		}
		if (row.has("why")) {
			throw new Cannot(row.get("why").getAsString());
		}
		play.ticks = row.has("ticks") ? row.get("ticks").getAsInt() : 40;
		play.fight = row.has("fight") && row.get("fight").getAsBoolean();
		if (row.has("keys")) {
			final List<String> keys = new ArrayList<>();
			row.getAsJsonArray("keys").forEach(each -> keys.add(each.getAsString()));
			play.keys = keys.toArray(String[]::new);
		}
		if (row.has("note")) {
			play.note = row.get("note").getAsString();
		}
		final JsonArray steps = row.has("steps") ? row.getAsJsonArray("steps") : new JsonArray();
		final long[] began = {-1L, -1L};
		final List<JsonObject> server = new ArrayList<>(), client = new ArrayList<>();
		for (JsonElement each : steps) {
			final JsonObject step = each.getAsJsonObject();
			(step.has("attach") || step.has("call") && !(step.has("side") && step.get("side").getAsString().equals("client")) ? server : client).add(step);
			if (step.has("state") && !play.note.contains("drawing state")) {
				play.note += (play.note.isEmpty() ? "" : "; ") + "the pose alone, put in the drawing state";
			}
		}
		play.server = t -> {
			final LivingEntity it = body.get();
			if (t == 0) {
				began[0] = it.level().getGameTime();
				if (row.has("held")) {
					it.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, item(row.get("held").getAsString()));
				}
				if (row.has("foe")) {
					foe = FleshMoves.victim(me.get(), row.get("foe").getAsDouble());
				}
			}
			final Scene scene = new Scene(t, began[0], it, me.get(), name);
			server.stream().filter(step -> due(step, t)).forEach(scene::step);
		};
		play.client = t -> {
			final Minecraft game = Minecraft.getInstance();
			if (t == 0) {
				began[1] = game.level.getGameTime();
				FORCED.clear();
				forcedOn = body.get().getId();
			}
			final Scene scene = new Scene(t, began[1], body.get(), game.player, name);
			FORCED.clear();
			client.stream().filter(step -> due(step, t)).forEach(scene::step);
		};
	}

	private static boolean due(final JsonObject step, final int t) {
		if (step.has("from") || step.has("to") || step.has("state")) {
			return t >= (step.has("from") ? step.get("from").getAsInt() : 0) && t <= (step.has("to") ? step.get("to").getAsInt() : Integer.MAX_VALUE);
		}
		return t == (step.has("at") ? step.get("at").getAsInt() : 0);
	}

	private static ItemStack item(final String id) {
		return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.parse(id))
			.orElseThrow(() -> new Cannot("the game has no item " + id)));
	}

	/** One tick of a move: who's in it, and the numbers its values are made of. */
	private record Scene(int t, long now, LivingEntity body, Entity me, String name) {
		void step(final JsonObject step) {
			if (step.has("attach")) {
				final String[] at = split(step.get("attach").getAsString());
				Mods.attach(this.body, at[0], at[1], this.value(step.get("value"), null));
				PUT_ON.add(step.get("attach").getAsString());
			} else if (step.has("put")) {
				final String[] at = split(step.get("put").getAsString());
				@SuppressWarnings("unchecked")
				final java.util.Map<Object, Object> map = (java.util.Map<Object, Object>) Mods.field(at[0], at[1]);
				map.put(this.body.getId(), this.value(step.get("value"), null));
			} else if (step.has("state")) {
				final String[] at = split(step.get("state").getAsString());
				final Object value = this.value(step.get("value"), null);
				FORCED.add(new Forced((RenderStateDataKey<?>) Mods.field(at[0], at[1]), () -> value));
			} else if (step.has("call")) {
				this.call(step);
			} else {
				throw new IllegalStateException("No such step: " + step);
			}
		}

		private Object call(final JsonObject step) {
			final JsonArray with = step.has("with") ? step.getAsJsonArray("with") : new JsonArray();
			if (step.has("on")) {
				final Object on = this.value(step.get("on"), null);
				final Object[] args = new Object[with.size()];
				for (Class<?> type = on.getClass(); type != null; type = type.getSuperclass()) {
					for (Method each : type.getDeclaredMethods()) {
						if (each.getName().equals(step.get("call").getAsString()) && each.getParameterCount() == args.length && this.fill(args, with, each.getParameterTypes())) {
							return Mods.on(on, each.getName(), args);
						}
					}
				}
				throw new IllegalStateException("No " + step.get("call").getAsString() + " on " + on.getClass());
			}
			final String[] at = split(step.get("call").getAsString());
			final Object[] args = new Object[with.size()];
			try {
				for (Method each : Class.forName(at[0]).getDeclaredMethods()) {
					if (each.getName().equals(at[1]) && Modifier.isStatic(each.getModifiers()) && each.getParameterCount() == args.length && this.fill(args, with, each.getParameterTypes())) {
						each.setAccessible(true);
						return each.invoke(null, args);
					}
				}
			} catch (ClassNotFoundException e) {
				throw new Cannot("no class " + at[0]);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(at[0] + "." + at[1], e);
			}
			throw new IllegalStateException("No " + at[0] + "." + at[1] + " of " + args.length);
		}

		/** Works the values out as these types; false if one doesn't fit. */
		private boolean fill(final Object[] args, final JsonArray with, final Class<?>[] types) {
			for (int i = 0; i < args.length; i++) {
				args[i] = this.value(with.get(i), types[i]);
				if (args[i] == null ? types[i].isPrimitive() : !types[i].isPrimitive() && !types[i].isInstance(args[i])) {
					return false;
				}
			}
			return true;
		}

		Object value(final JsonElement from, final Class<?> wanted) {
			if (from == null || from.isJsonNull()) {
				return null;
			}
			if (from.isJsonPrimitive()) {
				if (from.getAsJsonPrimitive().isBoolean()) {
					return from.getAsBoolean();
				}
				final String text = from.getAsString();
				if (from.getAsJsonPrimitive().isNumber() || text.startsWith("=")) {
					return number(text.startsWith("=") ? new Sum(this.fill(text.substring(1)), this).all() : from.getAsDouble(), wanted);
				}
				final String said = this.fill(text);
				return wanted == net.minecraft.resources.Identifier.class ? net.minecraft.resources.Identifier.parse(said) : said;
			}
			if (from.isJsonArray()) {
				throw new IllegalStateException("A bare list: " + from);
			}
			final JsonObject o = from.getAsJsonObject();
			if (o.has("as")) {
				// (a number of a kind the place it goes to doesn't say: an attachment's, a map's)
				return number(((Number) this.value(o.get("value"), double.class)).doubleValue(), switch (o.get("as").getAsString()) {
					case "int" -> int.class;
					case "long" -> long.class;
					case "byte" -> byte.class;
					case "short" -> short.class;
					case "double" -> double.class;
					default -> float.class;
				});
			} else if (o.has("make")) {
				final String type = o.get("make").getAsString();
				final JsonArray with = o.has("with") ? o.getAsJsonArray("with") : new JsonArray();
				final Object[] args = new Object[with.size()];
				try {
					for (Constructor<?> each : Class.forName(type).getDeclaredConstructors()) {
						if (each.getParameterCount() == args.length && this.fill(args, with, each.getParameterTypes())) {
							each.setAccessible(true);
							return each.newInstance(args);
						}
					}
				} catch (ClassNotFoundException e) {
					throw new Cannot("no class " + type);
				} catch (ReflectiveOperationException e) {
					throw new IllegalStateException(type, e);
				}
				throw new IllegalStateException("No " + type + " of " + with);
			} else if (o.has("enum")) {
				final String[] at = split(this.fill(o.get("enum").getAsString()));
				return Mods.constant(at[0], at[1]);
			} else if (o.has("field")) {
				final String[] at = split(this.fill(o.get("field").getAsString()));
				return Mods.field(at[0], at[1]);
			} else if (o.has("get")) {
				return Mods.get(this.value(o.get("get"), null), o.get("of").getAsString());
			} else if (o.has("call")) {
				return this.call(o);
			} else if (o.has("floats")) {
				final JsonArray all = o.getAsJsonArray("floats");
				final float[] made = new float[all.size()];
				for (int i = 0; i < made.length; i++) {
					made[i] = ((Number) this.value(all.get(i), float.class)).floatValue();
				}
				return made;
			} else if (o.has("ints")) {
				return o.getAsJsonArray("ints").asList().stream().mapToInt(each -> ((Number) this.value(each, int.class)).intValue()).toArray();
			} else if (o.has("list")) {
				return o.getAsJsonArray("list").asList().stream().map(each -> this.value(each, null)).toList();
			} else if (o.has("vec")) {
				final JsonArray v = o.getAsJsonArray("vec");
				final Vec3 off = new Vec3(((Number) this.value(v.get(0), double.class)).doubleValue(), ((Number) this.value(v.get(1), double.class)).doubleValue(),
					((Number) this.value(v.get(2), double.class)).doubleValue());
				return o.has("off") && !o.get("off").getAsBoolean() ? off : this.body.position().add(off);
			} else if (o.has("item")) {
				return item(o.get("item").getAsString());
			} else if (o.has("is")) {
				return switch (o.get("is").getAsString()) {
					case "body" -> this.body;
					case "me" -> this.me;
					case "level" -> this.body.level();
					case "foe" -> foe;
					case "foe_id" -> foe.getId();
					case "pos" -> this.body.blockPosition();
					default -> throw new IllegalStateException("Nobody is " + o.get("is"));
				};
			}
			throw new IllegalStateException("No such value: " + from);
		}

		private String fill(final String text) {
			return text.replace("{name}", this.name).replace("{NAME}", this.name.toUpperCase(Locale.ROOT));
		}
	}

	private static Object number(final double value, final Class<?> wanted) {
		if (wanted == int.class || wanted == Integer.class) {
			return (int) Math.floor(value);
		} else if (wanted == long.class || wanted == Long.class) {
			return (long) Math.floor(value);
		} else if (wanted == byte.class || wanted == Byte.class) {
			return (byte) value;
		} else if (wanted == short.class || wanted == Short.class) {
			return (short) value;
		} else if (wanted == double.class || wanted == Double.class) {
			return value;
		}
		return (float) value;
	}

	private static String[] split(final String path) {
		final int dot = path.lastIndexOf('.');
		return new String[] {path.substring(0, dot), path.substring(dot + 1)};
	}

	/** A sum of numbers, t, now, id, + - * / ( ), and min, max, sin, cos, abs, floor, clamp (to 0..1) and ease (the same, smoothed). */
	private static final class Sum {
		private final String text;
		private final Scene scene;
		private int at;

		Sum(final String text, final Scene scene) {
			this.text = text.replace(" ", "");
			this.scene = scene;
		}

		double all() {
			final double value = this.sum();
			if (this.at < this.text.length()) {
				throw new IllegalStateException("Can't read " + this.text + " at " + this.at);
			}
			return value;
		}

		private boolean eat(final char c) {
			if (this.at < this.text.length() && this.text.charAt(this.at) == c) {
				this.at++;
				return true;
			}
			return false;
		}

		private double sum() {
			double value = this.product();
			while (true) {
				if (this.eat('+')) {
					value += this.product();
				} else if (this.eat('-')) {
					value -= this.product();
				} else {
					return value;
				}
			}
		}

		private double product() {
			double value = this.one();
			while (true) {
				if (this.eat('*')) {
					value *= this.one();
				} else if (this.eat('/')) {
					value /= this.one();
				} else {
					return value;
				}
			}
		}

		private double one() {
			if (this.eat('-')) {
				return -this.one();
			}
			if (this.eat('(')) {
				final double value = this.sum();
				this.eat(')');
				return value;
			}
			final int from = this.at;
			while (this.at < this.text.length() && (Character.isLetterOrDigit(this.text.charAt(this.at)) || this.text.charAt(this.at) == '.')) {
				this.at++;
			}
			final String word = this.text.substring(from, this.at);
			if (!this.eat('(')) {
				return switch (word) {
					case "t" -> this.scene.t;
					case "now" -> this.scene.now;
					case "id" -> this.scene.body.getId();
					case "pi" -> Math.PI;
					default -> Double.parseDouble(word);
				};
			}
			final double a = this.sum(), b = this.eat(',') ? this.sum() : 0.0;
			this.eat(')');
			final double share = Math.clamp(a, 0.0, 1.0);
			return switch (word) {
				case "min" -> Math.min(a, b);
				case "max" -> Math.max(a, b);
				case "sin" -> Math.sin(a);
				case "cos" -> Math.cos(a);
				case "abs" -> Math.abs(a);
				case "floor" -> Math.floor(a);
				case "clamp" -> share;
				case "ease" -> share * share * (3.0 - 2.0 * share);
				default -> throw new IllegalStateException("No " + word + " in " + this.text);
			};
		}
	}
}
