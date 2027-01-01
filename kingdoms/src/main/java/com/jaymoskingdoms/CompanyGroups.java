package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.TreeLocks;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Your company's groups without commands (Andy's pick c1, after Villager Legion's squads; ideas only): the Companions
 * page's Groups (client {@code CompanionsScreen}) makes up to {@link #MOST} named groups, renames them, breaks them up,
 * puts the soldier picked on the page (or everyone of yours near) in one or takes them out, and gives each group a
 * standing order it keeps while you're away: Follow you, Hold here, Patrol (its route, marked with the surveyor's rod
 * for the group) or Guard a post ({@link Followers}' FOLLOW, STAND, PATROL and HOLD, given as the orders screen gives
 * them: {@link Company#hear}). A soldier can be let go from the page as well. The groups are kept in the company's roll
 * ({@link Company.Roll}, saved on the Overworld); the server checks every act (yours, near enough, the limits).
 */
public final class CompanyGroups {
	/** The most groups one player keeps, and the longest name. */
	public static final int MOST = 8, NAME_MOST = 16;
	/** One soldier is reached from the page this near (blocks); "everyone of yours near" is everyone this near. */
	static final double REACH = CompanionRoster.NEAR, NEAR = Followers.ALL_RANGE;
	/** Renamed and broken-up groups remembered for soldiers away at the time. */
	static final int GONE_MOST = 32;
	/** The page's acts. */
	public static final int MAKE = 0, RENAME = 1, BREAK = 2, JOIN = 3, JOIN_NEAR = 4, OUT = 5, ORDER = 6, PICK = 7, CLEAR_ROUTE = 8, DISMISS = 9;
	/** The standing orders a group can keep, in the page's order: Follow you, Hold here, Patrol, Guard a post. */
	public static final int[] ORDERS = {Followers.FOLLOW, Followers.STAND, Followers.PATROL, Followers.HOLD};
	/** No soldier, in an act about a group. */
	public static final UUID NOBODY = new UUID(0L, 0L);

	/** One group as the page shows it: its name, standing order (-1 none), how many are in it, its patrol route's points. */
	public record View(String name, int order, int members, int route) {
		static final StreamCodec<RegistryFriendlyByteBuf, View> STREAM = StreamCodec.of((buf, v) -> {
			buf.writeUtf(v.name);
			buf.writeVarInt(v.order + 1);
			buf.writeVarInt(v.members);
			buf.writeVarInt(v.route);
		}, buf -> new View(buf.readUtf(), buf.readVarInt() - 1, buf.readVarInt(), buf.readVarInt()));
	}

	/** Server → client: your groups, which group each of your soldiers is in, and the group your orders go to. */
	public record State(List<View> groups, Map<UUID, String> members, String picked) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(JaymosKingdoms.id("company_groups"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = StreamCodec.of((buf, st) -> {
			buf.writeVarInt(st.groups.size());
			for (View v : st.groups) {
				View.STREAM.encode(buf, v);
			}
			buf.writeVarInt(st.members.size());
			for (Map.Entry<UUID, String> e : st.members.entrySet()) {
				buf.writeUUID(e.getKey());
				buf.writeUtf(e.getValue());
			}
			buf.writeUtf(st.picked);
		}, buf -> {
			int n = buf.readVarInt();
			List<View> groups = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				groups.add(View.STREAM.decode(buf));
			}
			int m = buf.readVarInt();
			Map<UUID, String> members = new HashMap<>();
			for (int i = 0; i < m; i++) {
				members.put(buf.readUUID(), buf.readUtf());
			}
			return new State(List.copyOf(groups), Map.copyOf(members), buf.readUtf());
		});

		@Override
		public Type<State> type() {
			return TYPE;
		}
	}

	/** Client → server: one act ({@link #MAKE} and the rest) on a group, a soldier ({@link #NOBODY} if none), with a name or an order. */
	public record Act(int what, String group, String text, UUID soldier, int order) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosKingdoms.id("company_group_act"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Act> CODEC = StreamCodec.of((buf, a) -> {
			buf.writeVarInt(a.what);
			buf.writeUtf(a.group, 64);
			buf.writeUtf(a.text, 64);
			buf.writeUUID(a.soldier);
			buf.writeVarInt(a.order + 1);
		}, buf -> new Act(buf.readVarInt(), buf.readUtf(64), buf.readUtf(64), buf.readUUID(), buf.readVarInt() - 1));

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	private CompanyGroups() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		if (!McaCompat.LOADED) {
			return;
		}
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, context) -> act(context.player(), payload));
	}

	/** {@code player}'s groups to their page (with the roster: {@link CompanionRoster}). */
	static void send(ServerPlayer player) {
		if (!McaCompat.LOADED || !ServerPlayNetworking.canSend(player, State.TYPE)) {
			return;
		}
		Company.Roll r = Company.roll(player.level().getServer(), player.getUUID().toString());
		List<View> groups = new ArrayList<>();
		for (Company.Group g : r.groups()) {
			int n = 0;
			for (String in : r.members().values()) {
				if (in.equals(g.name())) {
					n++;
				}
			}
			groups.add(new View(g.name(), g.order(), n, r.routes().getOrDefault(g.name(), List.of()).size()));
		}
		Map<UUID, String> members = new HashMap<>();
		for (Map.Entry<String, String> e : r.members().entrySet()) {
			try {
				members.put(UUID.fromString(e.getKey()), e.getValue());
			} catch (IllegalArgumentException ignored) {
				// (not an id: skipped)
			}
		}
		ServerPlayNetworking.send(player, new State(groups, members, Company.PICKED.getOrDefault(player.getUUID(), "")));
	}

	private static void act(ServerPlayer player, Act act) {
		if (!player.isAlive() || player.isSpectator()) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		String me = player.getUUID().toString();
		Company.Roll r = Company.roll(server, me);
		boolean done = switch (act.what()) {
			case MAKE -> make(server, player, r, act.text());
			case RENAME -> rename(server, player, r, act.group(), act.text());
			case BREAK -> breakUp(server, player, r, act.group());
			case JOIN -> join(player, r, act.group(), act.soldier());
			case JOIN_NEAR -> joinNear(player, r, act.group());
			case OUT -> out(player, act.soldier());
			case ORDER -> order(server, player, r, act.group(), act.order());
			case PICK -> pick(player, r, act.group());
			case CLEAR_ROUTE -> clearRoute(server, player, r, act.group());
			case DISMISS -> dismiss(player, act.soldier());
			default -> false;
		};
		if (done) {
			player.level().playSound(null, player.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 1.1F);
		}
		CompanionRoster.send(player);
	}

	private static void tell(ServerPlayer player, String key, ChatFormatting style, Object... args) {
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.company_groups." + key, args).withStyle(style));
	}

	/** A name the page may give a group: trimmed, 1 to {@link #NAME_MOST} letters, digits, spaces, dashes or apostrophes; else null. */
	static @Nullable String cleanName(String raw) {
		String name = raw.trim().replaceAll("\\s+", " ");
		if (name.isEmpty() || name.length() > NAME_MOST) {
			return null;
		}
		for (int i = 0; i < name.length(); i++) {
			char c = name.charAt(i);
			if (!Character.isLetterOrDigit(c) && c != ' ' && c != '-' && c != '\'' && c != '_') {
				return null;
			}
		}
		return name;
	}

	/** Another group of {@code r} than {@code except} is already called {@code name} (any case). */
	private static boolean taken(Company.Roll r, String name, String except) {
		for (Company.Group g : r.groups()) {
			if (!g.name().equals(except) && g.name().toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))) {
				return true;
			}
		}
		return false;
	}

	private static boolean make(MinecraftServer server, ServerPlayer player, Company.Roll r, String raw) {
		String name = cleanName(raw);
		if (name == null) {
			tell(player, "bad_name", ChatFormatting.GRAY, NAME_MOST);
			return false;
		}
		if (r.groups().size() >= MOST) {
			tell(player, "full", ChatFormatting.GRAY, MOST);
			return false;
		}
		if (taken(r, name, "")) {
			tell(player, "taken", ChatFormatting.GRAY, name);
			return false;
		}
		List<Company.Group> groups = new ArrayList<>(r.groups());
		groups.add(new Company.Group(name, -1, 0L));
		Company.putRoll(server, player.getUUID().toString(), r.grouped(groups, r.members(), r.gone()));
		tell(player, "made", ChatFormatting.GOLD, name);
		return true;
	}

	private static boolean rename(MinecraftServer server, ServerPlayer player, Company.Roll r, String old, String raw) {
		Company.Group g = r.group(old);
		String name = cleanName(raw);
		if (g == null) {
			return false;
		}
		if (name == null) {
			tell(player, "bad_name", ChatFormatting.GRAY, NAME_MOST);
			return false;
		}
		if (name.equals(old)) {
			return false;
		}
		if (taken(r, name, old)) {
			tell(player, "taken", ChatFormatting.GRAY, name);
			return false;
		}
		List<Company.Group> groups = new ArrayList<>();
		for (Company.Group each : r.groups()) {
			groups.add(each.name().equals(old) ? new Company.Group(name, each.order(), each.stamp()) : each);
		}
		Map<String, List<Long>> routes = new HashMap<>(r.routes());
		List<Long> route = routes.remove(old);
		if (route != null) {
			routes.put(name, route);
		}
		Company.putRoll(server, player.getUUID().toString(), r.routed(routes).grouped(groups, follow(r.members(), old, name), gone(r.gone(), old, name)));
		Company.PICKED.replace(player.getUUID(), old, name);
		for (Villager v : Company.LOADED.values()) {
			Company.Soldier s = v.getAttached(Company.SOLDIER);
			if (s != null && s.of(player) && s.group().equals(old)) {
				v.setAttached(Company.SOLDIER, s.renamed(name));
			}
		}
		tell(player, "renamed", ChatFormatting.GOLD, old, name);
		return true;
	}

	private static boolean breakUp(MinecraftServer server, ServerPlayer player, Company.Roll r, String old) {
		if (r.group(old) == null) {
			return false;
		}
		List<Company.Group> groups = new ArrayList<>(r.groups());
		groups.removeIf(g -> g.name().equals(old));
		Map<String, List<Long>> routes = new HashMap<>(r.routes());
		routes.remove(old);
		Company.putRoll(server, player.getUUID().toString(), r.routed(routes).grouped(groups, follow(r.members(), old, ""), gone(r.gone(), old, "")));
		Company.PICKED.replace(player.getUUID(), old, "");
		for (Villager v : Company.LOADED.values()) {
			Company.Soldier s = v.getAttached(Company.SOLDIER);
			if (s != null && s.of(player) && s.group().equals(old)) {
				// (out of the group; the order they were under they keep)
				v.setAttached(Company.SOLDIER, s.inGroup(""));
			}
		}
		tell(player, "broken", ChatFormatting.GOLD, old);
		return true;
	}

	/** The members map with everyone in {@code old} moved to {@code now}. */
	private static Map<String, String> follow(Map<String, String> members, String old, String now) {
		Map<String, String> out = new HashMap<>(members);
		out.replaceAll((id, g) -> g.equals(old) ? now : g);
		return out;
	}

	/** The renamed and broken-up groups with {@code old} now {@code now} (and whatever had become {@code old} too), kept to {@link #GONE_MOST}. */
	private static Map<String, String> gone(Map<String, String> was, String old, String now) {
		Map<String, String> out = new HashMap<>(was);
		out.replaceAll((from, to) -> to.equals(old) ? now : to);
		out.put(old, now);
		for (Iterator<String> it = out.keySet().iterator(); out.size() > GONE_MOST && it.hasNext();) {
			String from = it.next();
			if (!from.equals(old)) {
				it.remove();
			}
		}
		return out;
	}

	/** {@code player}'s soldier {@code id}, loaded and within {@link #REACH} of them; else null (and they're told). */
	private static @Nullable Villager reach(ServerPlayer player, UUID id) {
		Villager v = Company.LOADED.get(id);
		if (v == null || !v.isAlive() || v.isRemoved() || !Company.ownedBy(v, player) || v.level() != player.level() || v.distanceToSqr(player) > REACH * REACH) {
			tell(player, "too_far", ChatFormatting.GRAY);
			return null;
		}
		return v;
	}

	/** {@code v} into {@code g}: kept, and its standing order taken at once. */
	private static void into(ServerPlayer player, Villager v, Company.Group g) {
		Company.setGroup(player.level().getServer(), v, g.name());
		Company.Soldier s = v.getAttached(Company.SOLDIER);
		if (s != null) {
			Company.hear(v, s, g, player);
		}
	}

	private static boolean join(ServerPlayer player, Company.Roll r, String group, UUID id) {
		Company.Group g = r.group(group);
		Villager v = g == null ? null : reach(player, id);
		if (v == null) {
			return false;
		}
		into(player, v, g);
		tell(player, "joined", ChatFormatting.GOLD, v.getDisplayName(), g.name());
		return true;
	}

	private static boolean joinNear(ServerPlayer player, Company.Roll r, String group) {
		Company.Group g = r.group(group);
		if (g == null) {
			return false;
		}
		List<Villager> near = player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(NEAR), v -> v.isAlive() && Company.ownedBy(v, player));
		if (near.isEmpty()) {
			tell(player, "none_near", ChatFormatting.GRAY);
			return false;
		}
		for (Villager v : near) {
			into(player, v, g);
		}
		tell(player, "joined_near", ChatFormatting.GOLD, near.size(), g.name());
		return true;
	}

	private static boolean out(ServerPlayer player, UUID id) {
		Villager v = reach(player, id);
		Company.Soldier s = v == null ? null : v.getAttached(Company.SOLDIER);
		if (s == null || s.group().isEmpty()) {
			return false;
		}
		Company.setGroup(player.level().getServer(), v, "");
		tell(player, "left", ChatFormatting.GOLD, v.getDisplayName(), s.group());
		return true;
	}

	private static boolean order(MinecraftServer server, ServerPlayer player, Company.Roll r, String group, int order) {
		Company.Group g = r.group(group);
		boolean known = false;
		for (int o : ORDERS) {
			known |= o == order;
		}
		if (g == null || !known) {
			return false;
		}
		if (!TreeLocks.check(player, TreeLocks.Lock.ORDERS)) {
			// (Andy's skill-tree locks) giving orders is learned: Command
			return false;
		}
		Company.Group now = new Company.Group(g.name(), order, Math.max(g.stamp() + 1, Factions.level(server).getGameTime()));
		List<Company.Group> groups = new ArrayList<>();
		for (Company.Group each : r.groups()) {
			groups.add(each.name().equals(g.name()) ? now : each);
		}
		Company.putRoll(server, player.getUUID().toString(), r.grouped(groups, r.members(), r.gone()));
		// those loaded take it now; those away, when next they're loaded (Company's tick)
		for (Villager v : List.copyOf(Company.LOADED.values())) {
			Company.Soldier s = v.getAttached(Company.SOLDIER);
			if (s != null && s.of(player) && s.group().equals(g.name()) && v.isAlive()) {
				Company.hear(v, s, now, player);
			}
		}
		// (class trees) an order given: the Warlord's
		ClassTrees.giveEvery(player, Classes.PlayerClass.WARLORD, ClassTrees.XP_ORDER, "order", 100L);
		tell(player, "ordered", ChatFormatting.GOLD, g.name(), Component.translatable(orderKey(order)));
		return true;
	}

	/** The page's name for a group's standing order. */
	public static String orderKey(int order) {
		return switch (order) {
			case Followers.FOLLOW -> "menu.jaymoskingdoms.company_groups.order.follow";
			case Followers.STAND -> "menu.jaymoskingdoms.company_groups.order.hold";
			case Followers.PATROL -> "menu.jaymoskingdoms.company_groups.order.patrol";
			case Followers.HOLD -> "menu.jaymoskingdoms.company_groups.order.guard";
			default -> "menu.jaymoskingdoms.company_groups.order.none";
		};
	}

	private static boolean pick(ServerPlayer player, Company.Roll r, String group) {
		if (r.group(group) == null) {
			return false;
		}
		Company.PICKED.put(player.getUUID(), group);
		tell(player, "picked", ChatFormatting.GOLD, group);
		return true;
	}

	private static boolean clearRoute(MinecraftServer server, ServerPlayer player, Company.Roll r, String group) {
		if (r.group(group) == null || !r.routes().containsKey(group)) {
			return false;
		}
		Map<String, List<Long>> routes = new HashMap<>(r.routes());
		routes.remove(group);
		Company.putRoll(server, player.getUUID().toString(), r.routed(routes));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.company.route_cleared", Company.groupName(group)).withStyle(ChatFormatting.GRAY));
		return true;
	}

	/** Let go, as {@code /company dismiss} does: back to their old work ({@link Company#leave}). */
	private static boolean dismiss(ServerPlayer player, UUID id) {
		Villager v = reach(player, id);
		Company.Soldier s = v == null ? null : v.getAttached(Company.SOLDIER);
		if (s == null) {
			return false;
		}
		Company.leave(player.level(), v, s, "dismissed");
		return true;
	}
}
