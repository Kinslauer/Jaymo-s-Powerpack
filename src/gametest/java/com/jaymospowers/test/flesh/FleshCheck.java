package com.jaymospowers.test.flesh;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/**
 * Test-only: whether a filmed case is what it says it is. Its people must stand whole, upright and with the right things in hand
 * before the first picture, and each thing they're told to do must be seen to happen soon after. A case of its own may ask for more:
 * "expect": [{"from": tick, "to": tick, "clip": a pattern of the fighter's clip, "guard": "body" or "me", "state": a pattern of the
 * body's state, "has": "Type.FIELD" (an attachment the player has), "moved": blocks it has come from where it began, "risen": the same
 * upward, "turned": degrees from the way it began, "always": in every one of those ticks, not once}]. Anything that doesn't come makes the whole film invalid.
 */
final class FleshCheck {
	/** What one tick showed: the body, and the player (the same one when the case films the player). */
	record Seen(String state, Vec3 at, boolean guards, String myState, Vec3 myPlace, boolean myGuard, boolean crouching, boolean using, float height, String clip, int hurt, float yaw) {
	}

	private static final class Due {
		final int from, to;
		final String what;
		final Predicate<Seen> comes;

		Due(final int from, final int to, final String what, final Predicate<Seen> comes) {
			this.from = from;
			this.to = to;
			this.what = what;
			this.comes = comes;
		}
	}

	private static final String GUARD = "com.jaymospowers.fight.Guard";
	final List<String> wrong = new ArrayList<>();
	private final List<Due> due = new ArrayList<>();
	private final Set<String> strokes = new HashSet<>();
	private int struck;
	/** The player is the body filmed: nobody else is there. */
	private boolean alone;
	private Seen last, first;
	/** What must hold in every tick of its time. */
	private final List<Due> always = new ArrayList<>();

	// ---- before the first picture (server thread)

	void start(final JsonObject one, final ServerPlayer me, final LivingEntity body, final boolean fights) {
		if (body == null) {
			this.wrong.add("there's no body");
			return;
		}
		this.alone = body == me;
		this.upright("the body", body, one.has("starts") ? one.get("starts").getAsString() : "standing");
		if (Mods.POWERS && (this.alone || fights) && !"none".equals(FleshShots.text(one, "fight", "on")) && !Boolean.TRUE.equals(Mods.call("com.jaymospowers.fight.FightMode", "on", me))) {
			this.wrong.add("the server doesn't have the player in combat mode");
		}
		if (body != me && fights) {
			this.upright("whoever shoves", me, "standing");
		}
		if (one.has("items")) {
			for (Map.Entry<String, JsonElement> each : one.getAsJsonObject("items").entrySet()) {
				final EquipmentSlot slot = switch (each.getKey()) {
					case "weapon.mainhand" -> EquipmentSlot.MAINHAND;
					case "weapon.offhand" -> EquipmentSlot.OFFHAND;
					case "armor.head" -> EquipmentSlot.HEAD;
					case "armor.chest" -> EquipmentSlot.CHEST;
					case "armor.legs" -> EquipmentSlot.LEGS;
					case "armor.feet" -> EquipmentSlot.FEET;
					default -> null;
				};
				if (slot != null) {
					this.has("the body's " + each.getKey(), body, slot, each.getValue().getAsString());
				}
			}
		}
		if (fights && one.has("shover")) {
			final JsonObject shover = one.getAsJsonObject("shover");
			if (shover.has("held")) {
				this.has("the shover's hand", me, EquipmentSlot.MAINHAND, shover.get("held").getAsString());
			}
			if (shover.has("off")) {
				this.has("the shover's off hand", me, EquipmentSlot.OFFHAND, shover.get("off").getAsString());
			}
		}
		if (one.has("hurt") == (wounds(body) == null) && Mods.POWERS) {
			this.wrong.add(one.has("hurt") ? "the body isn't hurt" : "the body has wounds from before");
		}
		if (body != me && fights && wounds(me) != null) {
			this.wrong.add("whoever shoves has wounds from before");
		}
		final ServerLevel level = me.level();
		if (level.isRaining() || level.isThundering()) {
			this.wrong.add("it rains");
		}
	}

	private static Object wounds(final LivingEntity of) {
		return Mods.POWERS ? ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) of).getAttached(
			(net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>) Mods.field("com.jaymospowers.core.wounds.Wounds", "PARTS")) : null;
	}

	private void upright(final String who, final LivingEntity it, final String starts) {
		final String state = Mods.state(it);
		if (!state.equals(starts)) {
			this.wrong.add(who + " is " + state + " at the start");
		}
		if (it.getPose() != Pose.STANDING || it.isPassenger()) {
			this.wrong.add(who + " starts " + (it.isPassenger() ? "riding" : it.getPose().name().toLowerCase(java.util.Locale.ROOT)));
		}
		if (it instanceof ServerPlayer && it.getBbHeight() < 1.7F) {
			this.wrong.add(who + " is only " + it.getBbHeight() + " high at the start");
		}
	}

	private void has(final String what, final LivingEntity it, final EquipmentSlot slot, final String wanted) {
		final String real = String.valueOf(BuiltInRegistries.ITEM.getKey(it.getItemBySlot(slot).getItem())), id = wanted.replaceAll("[\\[{ ].*$", "");
		if (!real.equals(id.contains(":") ? id : "minecraft:" + id)) {
			this.wrong.add(what + " holds " + real + ", not " + id);
		}
	}

	// ---- what the case asks for

	void expect(final JsonObject one) {
		if (!one.has("expect")) {
			return;
		}
		final JsonArray all = one.getAsJsonArray("expect");
		for (JsonElement each : all) {
			final JsonObject e = each.getAsJsonObject();
			final Pattern clip = e.has("clip") ? Pattern.compile(e.get("clip").getAsString()) : null, state = e.has("state") ? Pattern.compile(e.get("state").getAsString()) : null;
			final String guard = e.has("guard") ? e.get("guard").getAsString() : "", has = e.has("has") ? e.get("has").getAsString() : "";
			final double moved = FleshShots.number(e, "moved", 0.0), risen = FleshShots.number(e, "risen", 0.0), turned = FleshShots.number(e, "turned", 0.0);
			(e.has("always") && e.get("always").getAsBoolean() ? this.always : this.due).add(new Due(e.get("from").getAsInt(), e.get("to").getAsInt(), e.toString(), s -> (clip == null || clip.matcher(s.clip).find())
				&& (state == null || state.matcher(s.state).find()) && (guard.isEmpty() || (guard.equals("me") ? s.myGuard : s.guards))
				&& s.at.distanceTo(this.first.at) >= moved && s.at.y - this.first.at.y >= risen && Math.abs(net.minecraft.util.Mth.wrapDegrees(s.yaw - this.first.yaw)) >= turned
				&& (has.isEmpty() || Mods.attached(net.minecraft.client.Minecraft.getInstance().player, has))));
		}
	}

	/** A thing done at this tick: what must be seen of it, and by when. {@code until}: when the next thing is done. */
	void told(final JsonObject move, final int tick, final int until) {
		final String act = move.get("act").getAsString(), key = move.has("key") ? move.get("key").getAsString() : "";
		final Seen was = this.last;
		if (was == null) {
			return;
		}
		switch (act) {
			case "bash", "kick", "posture" -> this.due(tick, 10, act + " moves nobody", s -> !s.state.equals(was.state) || s.at.distanceTo(was.at) > 0.02);
			case "shoved" -> {
				this.due(tick, 10, "the shove moves nobody", s -> s.at.distanceTo(was.at) > 0.02);
				this.due(tick, 10, "whoever is shoved never catches their balance", s -> s.clip.contains("CATCHING"));
			}
			case "limp" -> this.due(tick, 5, "it never goes limp", s -> s.state.matches("limp|rising|dead"));
			case "crawl" -> {
				final boolean down = !move.has("down") || move.get("down").getAsInt() > 0;
				this.due(tick, 12, down ? "nobody lies down to crawl" : "nobody gets up from crawling", s -> down == s.height < 0.9F);
			}
			case "finisher" -> this.due(tick, 50, "the finisher finishes nobody", s -> s.state.matches("dead|limp"));
			case "struck" -> this.due(tick, 4, "the blow never shows", s -> s.hurt > 0);
			case "dragon" -> {
				final String does = move.get("do").getAsString();
				switch (does) {
					case "takeoff" -> {
						this.due(tick, 20, "it doesn't spread its wings to fly", s -> s.clip.contains("FLYING"));
						this.due(tick, until - tick, "it doesn't get up into the air", s -> s.state.equals("airborne") && s.at.y - was.at.y > 3.0);
					}
					case "land" -> this.due(tick, until - tick, "it never lands", s -> s.clip.contains("LANDING") && !s.state.equals("airborne"));
					case "sweep", "claw" -> {
						final Pattern shows = Pattern.compile(move.get("shows").getAsString());
						this.due(tick, 10, "no " + does + " is seen", s -> shows.matcher(s.clip).find());
					}
					case "stun" -> this.due(tick, 30, "it isn't stunned", s -> s.clip.contains("STUNNED"));
					case "sit" -> this.due(tick, 30, "it doesn't sit", s -> s.clip.contains("SITTING"));
					case "face" -> this.due(tick, move.get("ticks").getAsInt() + 3, "it doesn't turn round", s -> Math.abs(net.minecraft.util.Mth.wrapDegrees(s.yaw - was.yaw)) > 60.0F);
					default -> { }
				}
			}
			case "walk" -> this.due(tick, 30, "it doesn't walk", s -> s.at.distanceTo(was.at) > 0.3);
			case "mob_guard" -> {
				if (!move.has("up") || move.get("up").getAsInt() > 0) {
					this.due(tick, 8, "the mob's guard never goes up", s -> s.guards);
				}
			}
			case "strokes" -> {
				this.strokes.clear();
				this.struck = 0;
				final int count = move.get("count").getAsInt();
				this.due(tick, until - tick, "not " + count + " strokes of its string", s -> this.struck >= count && (count < 2 || this.strokes.contains("ATTACK_02")));
			}
			case "key" -> {
				switch (key) {
					case "guard" -> {
						if (Mods.POWERS) {
							this.due(tick, 10, "the guard never goes up", s -> s.myGuard);
						}
					}
					case "sprint" -> this.due(tick, 10, "the sprint key starts no sprint", s -> net.minecraft.client.Minecraft.getInstance().player.isSprinting());
					case "jump" -> this.due(tick, 8, "no jump", s -> s.myState.equals("airborne"));
					case "forward", "back", "left", "right" -> this.due(tick, 15, "no step " + key, s -> s.myPlace.distanceTo(was.myPlace) > 0.2);
					case "sneak" -> this.due(tick, 5, "no crouch", s -> s.crouching);
					case "attack" -> {
						if (Mods.POWERS) {
							// (with the guard up it's a shield bash, which is no stroke: whoever it's for is moved by it, or with nobody there it's seen on the player)
							this.due(tick, was.myGuard ? 12 : 8, "the blow never starts", s -> s.clip.matches(".*(ATTACK|PLUNGE|AERIAL|SCYTHE).*")
								|| was.myGuard && this.alone && s.clip.contains("BASH")
								|| was.myGuard && (!s.state.equals(was.state) || s.at.distanceTo(was.at) > 0.02));
						}
					}
					default -> { }
				}
			}
			default -> { }
		}
	}

	private void due(final int from, final int within, final String what, final Predicate<Seen> comes) {
		this.due.add(new Due(from, from + within, what, comes));
	}

	/** What this tick showed (drawing thread). */
	void saw(final int tick, final Seen now) {
		final String motion = now.clip.replaceAll("^\\S+ (\\S+).*$", "$1"), before = this.last == null ? "" : this.last.clip.replaceAll("^\\S+ (\\S+).*$", "$1");
		if (motion.startsWith("ATTACK") && !motion.equals(before)) {
			this.strokes.add(motion);
			this.struck++;
		}
		this.last = now;
		this.first = this.first == null ? now : this.first;
		this.always.removeIf(each -> {
			if (tick >= each.from && tick <= each.to && !each.comes.test(now)) {
				this.wrong.add("at tick " + tick + " not: " + each.what + " (" + now.clip + ")");
				return true;
			}
			return false;
		});
		this.due.removeIf(each -> tick >= each.from && tick <= each.to && each.comes.test(now));
		this.due.removeIf(each -> {
			if (tick > each.to) {
				this.wrong.add("from tick " + each.from + " to " + each.to + ": " + each.what);
				return true;
			}
			return false;
		});
	}

	void over() {
		this.due.forEach(each -> this.wrong.add("from tick " + each.from + " to the end: " + each.what));
		this.due.clear();
	}

	static boolean guards(final LivingEntity it) {
		return it.isBlocking() || Mods.POWERS && Boolean.TRUE.equals(Mods.call(GUARD, "guards", it));
	}
}
