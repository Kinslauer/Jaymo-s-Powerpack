package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;

/**
 * An outlaw's habits (Andy's pick B8, after Fable's crumbs): what a wanted notice says of them besides the price. Two
 * habits from their real routine, as they've been seen living it: where they are at a time of day (their commonest
 * haunt, "of an evening, in Oakvale"), and the horse they ride or, failing a horse, what they wear or carry. Watched on
 * whoever has a price on them while they're about ({@link Bounties}); nothing is made up, and until they've been seen the
 * notice says nothing of them. Full pay if brought in alive, half for the head, as the notice always said.
 */
public final class Habits {
	/** How often one target is looked at (ticks); a haunt this far from a settlement is the wilds about it (blocks). */
	static final long EVERY = 1200L;
	static final double NEAR_TOWN = 600.0;
	/** The most haunts kept for one target (the least seen go first). */
	static final int MOST_SPOTS = 12;

	/** What's been seen of one target: haunts ("part|place" to how often), the horse they ride, what they wear or carry. */
	record Seen(Map<String, Integer> spots, String mount, String look) {
		static final Codec<Seen> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("spots").forGetter(Seen::spots),
			Codec.STRING.optionalFieldOf("mount", "").forGetter(Seen::mount),
			Codec.STRING.optionalFieldOf("look", "").forGetter(Seen::look)).apply(i, Seen::new));
	}

	/** On the Overworld: what's been seen of each target (a bounty's target id). Saved. */
	static final AttachmentType<Map<String, Seen>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("outlaw_habits"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Seen.CODEC)));

	/** When each target was last looked at. Not kept. */
	private static final Map<String, Long> LAST = new HashMap<>();

	private Habits() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("habits attachment: {}", SEEN);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST.clear());
	}

	/** The time of day, as a habit says it: morning, afternoon, evening, night. */
	static String part(ServerLevel level) {
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return t < 6000L ? "morning" : t < 12000L ? "afternoon" : t < 14000L ? "evening" : "night";
	}

	/** (Bounties' tick) {@code who}, wanted as {@code target}, is about: where they are now, their horse, their look. */
	static void watch(ServerLevel level, String target, LivingEntity who) {
		long now = level.getGameTime();
		Long last = LAST.get(target);
		if (last != null && now - last < EVERY) {
			return;
		}
		LAST.put(target, now);
		MinecraftServer server = level.getServer();
		Map<String, Seen> all = new HashMap<>(server.overworld().getAttachedOrElse(SEEN, Map.of()));
		Seen was = all.getOrDefault(target, new Seen(Map.of(), "", ""));
		Map<String, Integer> spots = new HashMap<>(was.spots());
		String place = place(server, level, who.blockPosition());
		if (place != null) {
			spots.merge(part(level) + "|" + place, 1, Integer::sum);
			while (spots.size() > MOST_SPOTS) {
				String least = null;
				for (var e : spots.entrySet()) {
					if (least == null || e.getValue() < spots.get(least)) {
						least = e.getKey();
					}
				}
				spots.remove(least);
			}
		}
		String mount = was.mount();
		if (who.getVehicle() instanceof AbstractHorse horse) {
			mount = horse instanceof Horse h ? "horse." + h.getVariant().getSerializedName() : BuiltInRegistries.ENTITY_TYPE.getKey(horse.getType()).getPath();
		}
		String look = look(who);
		all.put(target, new Seen(Map.copyOf(spots), mount, look.isEmpty() ? was.look() : look));
		server.overworld().setAttached(SEEN, Map.copyOf(all));
	}

	/** Where {@code at} is, as a habit says it: "in:" a settlement's id, "near:" one's id and a heading, or null in the far wilds. */
	private static @org.jspecify.annotations.Nullable String place(MinecraftServer server, ServerLevel level, BlockPos at) {
		Faction in = Theft.lawAt(level, at);
		if (in != null) {
			return "in:" + in.id();
		}
		Faction best = null;
		double bestSq = NEAR_TOWN * NEAR_TOWN;
		for (Faction f : Factions.all(server)) {
			double sq = f.seat().distSqr(at);
			if (!f.fallen() && sq < bestSq) {
				bestSq = sq;
				best = f;
			}
		}
		if (best == null) {
			return null;
		}
		double dx = at.getX() - best.seat().getX(), dz = at.getZ() - best.seat().getZ();
		int eighth = (int)Math.floorMod(Math.round(Math.toDegrees(Math.atan2(dx, -dz)) / 45.0), 8);
		return "near:" + best.id() + ":" + new String[] {"n", "ne", "e", "se", "s", "sw", "w", "nw"}[eighth];
	}

	/** What {@code who} wears over their body, or on their head, or failing those carries in hand: an item's id. */
	private static String look(LivingEntity who) {
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.CHEST, EquipmentSlot.HEAD, EquipmentSlot.MAINHAND}) {
			ItemStack s = who.getItemBySlot(slot);
			if (!s.isEmpty()) {
				return (slot == EquipmentSlot.MAINHAND ? "carries|" : "wears|") + BuiltInRegistries.ITEM.getKey(s.getItem());
			}
		}
		return "";
	}

	/** The two habits a notice gives for {@code target}: their commonest haunt and time, and their horse (or their look). */
	static List<Component> lines(MinecraftServer server, String target) {
		Seen s = server.overworld().getAttachedOrElse(SEEN, Map.of()).get(target);
		List<Component> out = new ArrayList<>();
		if (s == null) {
			return out;
		}
		String best = null;
		for (var e : s.spots().entrySet()) {
			if (best == null || e.getValue() > s.spots().get(best)) {
				best = e.getKey();
			}
		}
		if (best != null) {
			Component haunt = haunt(server, best);
			if (haunt != null) {
				out.add(haunt);
			}
		}
		if (!s.mount().isEmpty()) {
			out.add(Component.translatable("habit.jaymoskingdoms.rides", Component.translatableWithFallback("habit.jaymoskingdoms.mount." + s.mount(), "a horse")));
		} else if (!s.look().isEmpty()) {
			String[] parts = s.look().split("\\|", 2);
			var item = BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.tryParse(parts[1])).orElse(null);
			if (item != null) {
				out.add(Component.translatable("habit.jaymoskingdoms." + parts[0], new ItemStack(item).getHoverName()));
			}
		}
		return out;
	}

	private static @org.jspecify.annotations.Nullable Component haunt(MinecraftServer server, String spot) {
		String[] parts = spot.split("\\|", 2);
		Component when = Component.translatable("habit.jaymoskingdoms.part." + parts[0]);
		String place = parts[1];
		if (place.startsWith("in:")) {
			Faction f = Factions.get(server, Mth.getInt(place.substring(3), -1));
			return f == null ? null : Component.translatable("habit.jaymoskingdoms.in", when, f.name());
		}
		String[] near = place.substring(5).split(":");
		Faction f = near.length == 2 ? Factions.get(server, Mth.getInt(near[0], -1)) : null;
		return f == null ? null : Component.translatable("habit.jaymoskingdoms.near", when, Component.translatable("directions.jaymoskingdoms.dir." + near[1]), f.name());
	}
}
