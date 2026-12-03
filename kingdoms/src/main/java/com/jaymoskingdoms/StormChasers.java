package com.jaymoskingdoms;

import com.jaymoskingdoms.disasters.Calamities;
import com.jaymoskingdoms.disasters.Disasters;
import com.jaymoskingdoms.disasters.Storm;
import com.jaymoskingdoms.disasters.Storms;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The storm-chaser (Andy's Disasterpiece picks, n-chaser; our own twist): a half-mad wanderer who follows supercells
 * across the land. While one is about ({@link #STORM_NEAR} of a player out on the road, not in a town), now and then a
 * chaser turns up near them (an MCA traveller like the changed hunters, {@link ChangedHunters}), spyglass in hand,
 * muttering about the sky, and walks after the storm. Talk to them (sneak and right click, or the talk wheel's
 * "storm-chaser" line) and they'll sell you a sky reading: every storm cell for hundreds of blocks round, where it is and
 * which way it's going, any funnel down under it, and what the almanac foretells (Calamities#foretold, and
 * {@link Storms#skyReading}). They pay for what storms leave behind: great hailstones out of giant hail, and fulgurites,
 * sand a storm's bolt fused to glass ({@link Disasters#HAILSTONE}, {@link Disasters#FULGURITE}). Once the storm's gone
 * (or after {@link #LIFE}) they wander off out of the world while nobody is near.
 */
public final class StormChasers {
	/** The answer in MCA's talk menu, and the talk wheel's. */
	public static final String ANSWER = "jaymoskingdoms_storm_chaser";
	static final String TAG = "jaymoskingdoms.storm_chaser";
	/** How often (ticks) one may turn up, the chance each time for each player with a supercell this near (blocks). */
	static final int EVERY = 600;
	static final float CHANCE = 0.2F;
	static final double STORM_NEAR = 400.0;
	/** The least time between chasers for one player; how long one stays at most; how long after the storm's gone. */
	static final long COOLDOWN = 24_000L * 2, LIFE = 24_000L, STORM_GONE = 2_400L;
	/** How far from a player one turns up; the player is on the road (this far from a town at least, and no further than this). */
	static final int SPAWN_NEAR = 22, SPAWN_FAR = 38;
	static final double TOWN_NEAR = 64.0, TOWN_FAR = 300.0;
	/** Walking after the storm: a leg this long at a time (blocks), set again this often (ticks); a player this near stops them. */
	static final int LEG = 16, WALK_EVERY = 60;
	static final double STOP_FOR = 8.0;
	/** Muttering when someone's near: how near (blocks), how often at most (ticks), how many lines. */
	static final double MUTTER_NEAR = 14.0;
	static final long MUTTER_GAP = 600L;
	static final int MUTTER_LINES = 6, HELLO_LINES = 3;
	/** Prices (milli): a sky reading; what they pay for a great hailstone and a fulgurite. */
	static final long READING_PRICE = 3_000L, HAILSTONE_PRICE = 4_000L, FULGURITE_PRICE = 12_000L;
	static final String[] NAMES = {"Wilhelmina", "Thaddeus", "Ezra", "Odile", "Barnaby", "Prue", "Ignatius", "Coralie"};

	/** The chasers about (uuid to when they came), when the storm they follow was last near, when they last muttered; when each player last met one. */
	private static final Map<UUID, Long> ABOUT = new HashMap<>(), STORMY = new HashMap<>(), MUTTERED = new HashMap<>(), MET = new HashMap<>();

	private StormChasers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StormChasers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ABOUT.clear();
			STORMY.clear();
			MUTTERED.clear();
			MET.clear();
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (is(entity) && !ABOUT.containsKey(entity.getUUID())) {
				// one from before the world was last left: on their way
				ABOUT.put(entity.getUUID(), -LIFE);
			}
		});
	}

	public static boolean is(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	/** Whether {@code player} can talk storms with {@code who} (MCA's menu shows the line). */
	public static boolean canAsk(LivingEntity who) {
		return is(who) && who.isAlive();
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!ABOUT.isEmpty() && now % 20 == 0) {
			follow(level, now);
		}
		if (now % EVERY == 0) {
			come(level, now);
		}
	}

	/** Each chaser walks after the nearest supercell, stops for anyone near, mutters; gone when its time's up and nobody's near. */
	private static void follow(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, Long>> it = ABOUT.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Long> e = it.next();
			if (!(level.getEntity(e.getKey()) instanceof Villager v)) {
				continue;
			}
			UUID id = e.getKey();
			if (!v.isAlive()) {
				it.remove();
				STORMY.remove(id);
				MUTTERED.remove(id);
				continue;
			}
			Storm storm = Storms.supercellNear(v.getX(), v.getZ(), STORM_NEAR * 1.5);
			if (storm != null) {
				STORMY.put(id, now);
			}
			Player near = level.getNearestPlayer(v, MUTTER_NEAR);
			boolean done = now - e.getValue() > LIFE || now - STORMY.getOrDefault(id, now) > STORM_GONE;
			if (done && level.getNearestPlayer(v, SPAWN_NEAR) == null && !Downed.isDowned(v)) {
				McaCompat.vanish(v);
				it.remove();
				STORMY.remove(id);
				MUTTERED.remove(id);
				continue;
			}
			if (near != null && !Downed.isDowned(v) && now - MUTTERED.getOrDefault(id, -MUTTER_GAP) >= MUTTER_GAP) {
				MUTTERED.put(id, now);
				Speech.say(level, v, Component.translatable("chaser.jaymoskingdoms.mutter." + level.getRandom().nextInt(MUTTER_LINES)), Speech.WHITE, MUTTER_NEAR);
			}
			if (storm == null || Downed.isDowned(v) || level.getNearestPlayer(v, STOP_FOR) != null || (now + v.getId()) % WALK_EVERY >= 20) {
				continue;
			}
			// after it, a leg at a time, the spyglass up now and then
			double dx = storm.x - v.getX(), dz = storm.z - v.getZ(), d = Math.sqrt(dx * dx + dz * dz);
			if (d < 24.0) {
				v.getLookControl().setLookAt(storm.x, v.getY() + 40.0, storm.z);
				continue;
			}
			int x = Mth.floor(v.getX() + dx / d * LEG), z = Mth.floor(v.getZ() + dz / d * LEG);
			if (Loaded.made(level, x, z)) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z), 0.65F, 2);
			}
		}
	}

	/** While a supercell is about, now and then a chaser near a player out on the road. */
	private static void come(ServerLevel level, long now) {
		MinecraftServer server = level.getServer();
		if (!ABOUT.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		for (ServerPlayer player : level.players()) {
			BlockPos at = player.blockPosition();
			if (player.isCreative() || player.isSpectator() || !player.isAlive() || now - MET.getOrDefault(player.getUUID(), -COOLDOWN) < COOLDOWN
				|| random.nextFloat() >= CHANCE || Storms.supercellNear(player.getX(), player.getZ(), STORM_NEAR) == null
				|| Factions.around(server, level, at, TOWN_NEAR) != null || Factions.around(server, level, at, TOWN_FAR) == null) {
				continue;
			}
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = SPAWN_NEAR + random.nextInt(SPAWN_FAR - SPAWN_NEAR);
			BlockPos column = BlockPos.containing(player.getX() + Math.cos(angle) * r, player.getY(), player.getZ() + Math.sin(angle) * r);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getFluidState(ground.below()).isEmpty()) {
				continue;
			}
			Villager chaser = McaCompat.visitor(level, Vec3.atBottomCenterOf(ground), null, false);
			if (chaser == null) {
				continue;
			}
			chaser.addTag(TAG);
			McaCompat.rename(chaser, NAMES[random.nextInt(NAMES.length)] + " the Storm-Chaser");
			chaser.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.SPYGLASS));
			chaser.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			ABOUT.put(chaser.getUUID(), now);
			STORMY.put(chaser.getUUID(), now);
			MET.put(player.getUUID(), now);
			JaymosKingdoms.LOGGER.info("A storm-chaser turns up on the road near {}, following a supercell", player.getName().getString());
			return;
		}
	}

	/** The chaser {@code who} talks storms with {@code player}: a reading for sale, and what storms leave behind bought. */
	public static void talk(ServerPlayer player, LivingEntity who) {
		if (!(player.level() instanceof ServerLevel level) || !is(who)) {
			return;
		}
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("chaser.jaymoskingdoms.reading", Money.text(player, READING_PRICE)), Money.canPay(player, READING_PRICE),
			p -> reading(level, p, who)));
		int hail = count(player, Disasters.HAILSTONE), fulgurite = count(player, Disasters.FULGURITE);
		if (hail > 0) {
			choices.add(Menus.Choice.of(Component.translatable("chaser.jaymoskingdoms.sell_hail", hail, Money.text(player, HAILSTONE_PRICE * hail)),
				p -> buy(level, p, who, Disasters.HAILSTONE, HAILSTONE_PRICE)));
		}
		if (fulgurite > 0) {
			choices.add(Menus.Choice.of(Component.translatable("chaser.jaymoskingdoms.sell_fulgurite", fulgurite, Money.text(player, FULGURITE_PRICE * fulgurite)),
				p -> buy(level, p, who, Disasters.FULGURITE, FULGURITE_PRICE)));
		}
		if (hail == 0 && fulgurite == 0) {
			choices.add(Menus.Choice.of(Component.translatable("chaser.jaymoskingdoms.wants"), p ->
				Speech.tell(level, who, p, Component.translatable("chaser.jaymoskingdoms.wants.said"), Speech.WHITE)));
		}
		Menus.ask(player, who, Component.translatable("chaser.jaymoskingdoms.hello." + level.getRandom().nextInt(HELLO_LINES)), choices);
	}

	private static int count(ServerPlayer player, Item item) {
		int n = 0;
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(item)) {
				n += stack.getCount();
			}
		}
		return n;
	}

	/** The sky read for {@code player}: every storm cell about, and what's foretold. */
	private static void reading(ServerLevel level, ServerPlayer player, LivingEntity who) {
		if (!Money.charge(player, READING_PRICE)) {
			return;
		}
		List<Component> lines = new ArrayList<>(Storms.skyReading(player.blockPosition()));
		lines.addAll(Calamities.foretold(level, player.blockPosition()));
		Speech.tell(level, who, player, Component.translatable(lines.isEmpty() ? "chaser.jaymoskingdoms.read.clear" : "chaser.jaymoskingdoms.read"), Speech.GOLD);
		for (Component line : lines) {
			player.sendSystemMessage(Component.translatable("chaser.jaymoskingdoms.read.line", line).withStyle(ChatFormatting.GOLD));
		}
		level.playSound(null, who.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1.0F, 0.9F);
	}

	/** They buy every {@code item} {@code player} carries, at {@code price} each. */
	private static void buy(ServerLevel level, ServerPlayer player, LivingEntity who, Item item, long price) {
		int n = 0;
		for (ItemStack stack : player.getInventory()) {
			if (stack.is(item)) {
				n += stack.getCount();
				stack.setCount(0);
			}
		}
		if (n <= 0) {
			return;
		}
		player.getInventory().setChanged();
		Money.pay(player, price * n);
		Speech.tell(level, who, player, Component.translatable("chaser.jaymoskingdoms.bought." + (item == Disasters.FULGURITE ? "fulgurite" : "hail")), Speech.GOLD);
	}
}
