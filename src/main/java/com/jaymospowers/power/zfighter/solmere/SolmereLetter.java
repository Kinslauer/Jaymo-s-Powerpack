package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.power.nanite.server.SuitSeal;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The letter the {@link Solmeri} never answered (Andy's tale, 2026-12-24; Jaymo's Kingdoms tells the rest of it,
 * {@code the_unanswered_letter}): what is done with it on Solmere, and how that ended.
 * <ul>
 * <li><b>On the way.</b> Whoever has seen where the old table points sees motes drift that way in deep space, not quite straight,
 * till Solmere is on their map.</li>
 * <li><b>Carried.</b> Its bearer gets a hearing: no day is counted, the castle is open to them, and only a blow crosses the
 * Solmeri. Anyone knows the seal. The ruler knows more.</li>
 * <li><b>How it ends</b> ({@link Ending}): read aloud under the open sky to whoever is there, given to the ruler, or burnt in
 * front of them unread. Any of the three gives leave to stay. Whoever stands by with the same letter shares it.</li>
 * </ul>
 * The world remembers ({@link #ended}): only a letter that was read has told the Solmeri the truth.
 */
public final class SolmereLetter {
	/** The tale, which is also what Kingdoms writes on the letter ({@code Tales.KEY_THING}), and its tag on the one with the gold hand. */
	static final String TALE = "the_unanswered_letter", THING = "jaymoskingdoms_tale_thing", GOLDEN_HAND = "jaymoskingdoms.golden_hand";
	/** A reading: how long each line is left (ticks), how many of them make a crowd, how many come, from how far, and how near. */
	static final int LINE = 70, LEAST = 3, MOST = 14;
	static final double HEARS = 48.0, RING = 6.0;
	/** The reader may go this far from where they began. */
	static final double STRAYS = 12.0;
	/** The letter's lines; those about the lamp; after which one some of them walk away. */
	static final int LINES = 10, LAMP_FROM = 8, LAMP_TO = 8, WALK_AFTER = 5;
	/** Those who walk away fly up and off for this long (ticks). */
	static final int WALKS = 120;
	/** Whoever carries the letter this near shares its end. */
	static final double SHARES = 32.0;
	/** In deep space: how often the motes come (ticks), how far off, and how far they are wrong. */
	static final int MOTES = 8;
	static final double MOTE_NEAR = 7.0, MOTE_FAR = 15.0, WOBBLE = 0.35;

	/** What became of the letter. */
	public enum Ending {
		READ, GIVEN, BURNT;

		static final Codec<Ending> CODEC = Codec.STRING.xmap(s -> valueOf(s.toUpperCase(Locale.ROOT)), Ending::key);

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** How the letter ended in this world, and which player chose it. */
	public record Ended(Ending how, UUID by) {
		static final Codec<Ended> CODEC = RecordCodecBuilder.create(i -> i.group(
			Ending.CODEC.fieldOf("how").forGetter(Ended::how),
			UUIDUtil.CODEC.fieldOf("by").forGetter(Ended::by)).apply(i, Ended::new));
	}

	/** On the Overworld. */
	private static final AttachmentType<Ended> WORLD = AttachmentRegistry.create(JaymosPowers.id("solmere_letter"), builder -> builder.persistent(Ended.CODEC));
	/** On a player: how it ended for them; whether they are looking for Solmere; whether they told the ruler they would read it. */
	private static final AttachmentType<Ending> MINE = AttachmentRegistry.create(JaymosPowers.id("solmere_letter_mine"),
		builder -> builder.persistent(Ending.CODEC).copyOnDeath());
	private static final AttachmentType<Boolean> SOUGHT = AttachmentRegistry.create(JaymosPowers.id("solmere_letter_sought"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	private static final AttachmentType<Boolean> TO_READ = AttachmentRegistry.create(JaymosPowers.id("solmere_letter_to_read"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** A letter being read out. */
	private static final class Reading {
		final ServerPlayer reader;
		final ServerLevel level;
		final Vec3 at;
		final List<PathfinderMob> crowd;
		final Set<PathfinderMob> walked = new HashSet<>();
		int line;
		long next;
		boolean asked;

		Reading(ServerPlayer reader, List<PathfinderMob> crowd, long next) {
			this.reader = reader;
			this.level = reader.level();
			this.at = reader.position();
			this.crowd = crowd;
			this.next = next;
		}
	}

	private static final List<Reading> READINGS = new ArrayList<>();
	/** Those who walked away from a reading, and until when they fly. */
	private static final Map<PathfinderMob, Long> WALKING = new WeakHashMap<>();

	private SolmereLetter() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SolmereLetter::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			READINGS.clear();
			WALKING.clear();
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (player instanceof ServerPlayer p && is(p.getItemInHand(hand)) && p.level().dimension() == Solmere.LEVEL && p.getAttachedOrElse(TO_READ, false)) {
				read(p);
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	// ---- how it ended -----------------------------------------------------------------------------------------------------

	/** How the letter ended in this world and who chose it, or null while it hasn't. Once it was read to them, that stands. */
	public static @Nullable Ended ended(MinecraftServer server) {
		return server.overworld().getAttached(WORLD);
	}

	/** Whether the Solmeri know that somebody asked. */
	public static boolean known(MinecraftServer server) {
		Ended e = ended(server);
		return e != null && e.how() == Ending.READ;
	}

	/** How it ended for {@code player}, or null while it hasn't. */
	public static @Nullable Ending of(ServerPlayer player) {
		return player.getAttached(MINE);
	}

	/** Whether {@code player} has the letter on them, still to be answered. */
	static boolean carries(ServerPlayer player) {
		return of(player) == null && !letter(player).isEmpty();
	}

	private static boolean is(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getStringOr(THING, "").equals(TALE);
	}

	private static ItemStack letter(ServerPlayer player) {
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			if (is(player.getInventory().getItem(i))) {
				return player.getInventory().getItem(i);
			}
		}
		return ItemStack.EMPTY;
	}

	/** It has ended for {@code player} and for whoever is by with the same letter: it is gone, they may stay, and each keeps what is left of it. */
	static void end(ServerPlayer player, Ending how) {
		MinecraftServer server = player.level().getServer();
		if (!known(server)) {
			server.overworld().setAttached(WORLD, new Ended(how, player.getUUID()));
		}
		for (ServerPlayer p : List.copyOf(player.level().players())) {
			if (p != player && (p.distanceTo(player) > SHARES || !carries(p))) {
				continue;
			}
			for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
				if (is(p.getInventory().getItem(i))) {
					p.getInventory().setItem(i, ItemStack.EMPTY);
				}
			}
			p.setAttached(MINE, how);
			p.removeAttached(TO_READ);
			p.removeAttached(SOUGHT);
			SolmereVisitors.earn(p);
			p.getInventory().placeItemBackInInventory(kept(how), Prediction.SERVER_ONLY);
		}
	}

	/** What is left of it: the open letter, its seal, or a pinch of ash. */
	static ItemStack kept(Ending how) {
		String key = "item.jaymospowers.solmere_letter." + how.key();
		if (how == Ending.READ) {
			ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
			List<Filterable<Component>> pages = new ArrayList<>();
			for (int page = 1; page <= 5; page++) {
				pages.add(Filterable.passThrough(Component.translatable("book.jaymospowers.solmere_letter.page" + page)));
			}
			book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("The Open Letter"), "the low river", 0, pages, true));
			return book;
		}
		Item as = how == Ending.GIVEN ? Items.HONEYCOMB : Items.PAPER;
		ItemStack stack = new ItemStack(as);
		stack.set(DataComponents.ITEM_NAME, Component.translatable(key));
		stack.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable(key + ".lore").withStyle(ChatFormatting.GRAY))));
		return stack;
	}

	// ---- the tale's steps -------------------------------------------------------------------------------------------------

	/** Whether {@code op} is one of the tale's: {@code letter_sky} (they can get out past the sky), {@code letter} (how it ended). */
	public static boolean op(String op) {
		return op.equals("letter_sky") || op.equals("letter");
	}

	public static @Nullable String check(ServerPlayer player, String op) {
		Ending mine = of(player);
		if (op.equals("letter")) {
			seek(player);
			return mine == null ? null : mine.key();
		}
		if (mine != null) {
			return "over";
		}
		if (!reaches(player)) {
			return null;
		}
		seek(player);
		return "done";
	}

	private static void seek(ServerPlayer player) {
		if (of(player) == null && !player.getAttachedOrElse(SOUGHT, false)) {
			player.setAttached(SOUGHT, true);
		}
	}

	/** Whether {@code player} can get out into deep space: they have been, they have a pod, or they can fly there and breathe. */
	static boolean reaches(ServerPlayer player) {
		if (player.isCreative() || player.hasAttached(ZFighterSpace.HOME) || Solmere.charted(player)
			|| player.getInventory().contains(stack -> stack.is(ZFighterSpace.POD_ITEM))) {
			return true;
		}
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			return ZFighterPower.INSTANCE.slotUnlocked(player, "mode");
		}
		return player.getAbilities().mayfly && (Baubles.wearing(player, Baubles.SKY_MASK) || SuitSeal.protectsAir(player));
	}

	// ---- on the way -------------------------------------------------------------------------------------------------------

	/** Motes for {@code player} alone, a little off to where Solmere is. */
	private static void motes(ServerLevel space, ServerPlayer player) {
		Vec3 way = Solmere.centre().subtract(player.getEyePosition());
		if (way.lengthSqr() < 1.0) {
			return;
		}
		RandomSource random = player.getRandom();
		way = way.normalize();
		for (int i = 0; i < 3; i++) {
			Vec3 off = way.add((random.nextDouble() - 0.5) * WOBBLE * 2.0, (random.nextDouble() - 0.5) * WOBBLE * 2.0, (random.nextDouble() - 0.5) * WOBBLE * 2.0).normalize();
			Vec3 at = player.getEyePosition().add(off.scale(MOTE_NEAR + random.nextDouble() * (MOTE_FAR - MOTE_NEAR)));
			// (none of a kind, so the three numbers are the way it drifts)
			space.sendParticles(player, ParticleTypes.END_ROD, true, false, at.x, at.y, at.z, 0, way.x, way.y, way.z, 0.12);
		}
	}

	// ---- talk -------------------------------------------------------------------------------------------------------------

	private static Component words(String key) {
		return Component.translatable("talk.jaymospowers.solmeri.letter." + key);
	}

	private static Option option(String key, Runnable pick) {
		return Option.of("talk.jaymospowers.solmeri.letter.ask." + key, true, pick);
	}

	/** What the letter's bearer can say to {@code npc}: the seal, held up. Null for a child, and with no letter. */
	static @Nullable Option seal(ServerPlayer player, PathfinderMob npc) {
		if (!carries(player) || Solmeri.child(npc)) {
			return null;
		}
		boolean ruler = Solmeri.standing(npc) == Solmeri.RULER;
		return option("seal", () -> {
			player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.8F);
			if (ruler) {
				ZFighterNpcs.ask(player, npc, words("ruler.seal"), List.of(option("wait", () -> passedOn(player, npc))));
			} else {
				ZFighterNpcs.ask(player, npc, words("folk.seal"), List.of(option("whose", () -> ZFighterNpcs.ask(player, npc, words("folk.ruler"), List.of()))));
			}
		});
	}

	private static void passedOn(ServerPlayer player, PathfinderMob ruler) {
		ZFighterNpcs.ask(player, ruler, words("ruler.line"), List.of(option("wait", () -> {
			LivingEntity her = goldenHand(player);
			if (her == null) {
				choice(player, ruler);
				return;
			}
			ruler.getLookControl().setLookAt(her, 30.0F, 30.0F);
			SolmereArms.glint(her);
			ZFighterNpcs.ask(player, ruler, words("ruler.whose"), List.of(option("wait", () -> ZFighterNpcs.ask(player, her, words("her.well"),
				List.of(option("wait", () -> choice(player, ruler)))))));
		})));
	}

	private static void choice(ServerPlayer player, PathfinderMob ruler) {
		ZFighterNpcs.ask(player, ruler, words("ruler.teach"), List.of(
			option("read", () -> {
				if (carries(player)) {
					player.setAttached(TO_READ, true);
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.solmere.letter.read"));
				}
			}),
			option("give", () -> {
				if (carries(player)) {
					end(player, Ending.GIVEN);
					ZFighterNpcs.ask(player, ruler, words("ruler.given"), List.of());
				}
			}),
			option("burn", () -> {
				if (carries(player)) {
					burn(player, ruler);
				}
			})));
	}

	/** Burnt in front of {@code ruler}, the seal whole. */
	private static void burn(ServerPlayer player, PathfinderMob ruler) {
		ServerLevel level = player.level();
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.7)).subtract(0.0, 0.35, 0.0);
		level.sendParticles(ParticleTypes.FLAME, at.x, at.y, at.z, 18, 0.08, 0.1, 0.08, 0.01);
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 14, 0.1, 0.2, 0.1, 0.01);
		level.playSound(null, player.blockPosition(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.PLAYERS, 0.8F, 0.9F);
		level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.3F, 0.7F);
		end(player, Ending.BURNT);
		ZFighterNpcs.ask(player, ruler, words("ruler.burnt"), List.of(option("wait", () -> ZFighterNpcs.ask(player, ruler, words("ruler.know"), List.of()))));
	}

	/** The one whose hand turned gold, if they came along and are near {@code player}. */
	private static @Nullable LivingEntity goldenHand(ServerPlayer player) {
		return player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(16.0), e -> e.isAlive() && e.entityTags().contains(GOLDEN_HAND))
			.stream().findFirst().orElse(null);
	}

	/** Now and then, once it was read to them, what {@code npc} has to say is about that; else null. */
	static @Nullable Component after(ServerPlayer player, PathfinderMob npc) {
		RandomSource random = npc.getRandom();
		return known(player.level().getServer()) && !Solmeri.child(npc) && Solmeri.standing(npc) != Solmeri.RULER && random.nextInt(5) < 2
			? words("after." + random.nextInt(3)) : null;
	}

	// ---- read aloud -------------------------------------------------------------------------------------------------------

	/** {@code player} opens it, if there is anyone to hear. */
	static boolean read(ServerPlayer player) {
		ServerLevel level = player.level();
		if (!carries(player) || READINGS.stream().anyMatch(r -> r.reader == player)) {
			return false;
		}
		List<PathfinderMob> crowd = Solmeri.in(level).stream()
			.filter(m -> m.isAlive() && m.distanceTo(player) <= HEARS && Solmeri.standing(m) != Solmeri.RULER && !m.isPassenger() && !SolmereDuel.dueling(m) && !SolmereThrone.busy(m))
			.sorted(Comparator.comparingDouble(m -> m.distanceToSqr(player))).limit(MOST).toList();
		if (SolmereVisitors.crossed(player) || crowd.size() < LEAST || !level.canSeeSky(player.blockPosition().above())) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.solmere.letter.nobody"));
			return false;
		}
		read(player, crowd);
		return true;
	}

	/** {@code player} reads it to {@code crowd}. */
	static void read(ServerPlayer player, List<PathfinderMob> crowd) {
		ServerLevel level = player.level();
		level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.6F);
		READINGS.add(new Reading(player, crowd, level.getGameTime() + LINE));
	}

	/** One step of {@code r}. True once it is over, whichever way. */
	private static boolean step(Reading r) {
		ServerPlayer reader = r.reader;
		if (reader.isRemoved() || !reader.isAlive() || !carries(reader) || SolmereVisitors.crossed(reader) || reader.level() != r.level
			|| reader.position().distanceTo(r.at) > STRAYS) {
			return true;
		}
		ServerLevel level = reader.level();
		long now = level.getGameTime();
		if (now < r.next) {
			return false;
		}
		r.next = now + LINE;
		if (r.line < LINES) {
			ZFighterKingdoms.say(reader, words("line." + r.line), 0xFFFFFF, HEARS);
			if (r.line == WALK_AFTER) {
				walkAway(r, now);
			}
			r.line++;
			return false;
		}
		if (!r.asked) {
			r.asked = true;
			r.crowd.stream().filter(m -> m.isAlive() && !r.walked.contains(m) && !Solmeri.child(m))
				.min(Comparator.comparingInt(m -> Solmeri.standing(m) == Solmeri.WARRIOR ? 0 : 1)).ifPresent(m -> Solmeri.say(m, words("again")));
			return false;
		}
		int lamp = LAMP_FROM + r.line - LINES;
		if (lamp <= LAMP_TO) {
			ZFighterKingdoms.say(reader, words("line." + lamp), 0xFFFFFF, HEARS);
			r.line++;
			return false;
		}
		end(reader, Ending.READ);
		return true;
	}

	/** About a third of them have heard enough. */
	private static void walkAway(Reading r, long now) {
		for (int i = 0; i < r.crowd.size(); i += 3) {
			PathfinderMob mob = r.crowd.get(i);
			r.walked.add(mob);
			WALKING.put(mob, now + WALKS);
		}
	}

	/** Whether {@code mob} is listening to a letter, or walking away from one. */
	static boolean leads(ServerLevel level, PathfinderMob mob, long now) {
		Long until = WALKING.get(mob);
		if (until != null) {
			if (now < until) {
				Vec3 off = new Vec3(mob.getLookAngle().x, 0.0, mob.getLookAngle().z).normalize().scale(20.0);
				Brawl.flyOver(mob, mob.position().add(off.x, 16.0, off.z), Solmeri.STEP + 4);
				return true;
			}
			WALKING.remove(mob);
		}
		for (Reading r : READINGS) {
			if (!r.crowd.contains(mob) || r.walked.contains(mob) || r.level != level) {
				continue;
			}
			double d = mob.distanceTo(r.reader);
			if (d > HEARS / 2.0 || Brawl.flying(mob) && d > RING) {
				Brawl.flyTo(mob, r.reader);
			} else if (d > RING) {
				mob.getNavigation().moveTo(r.reader, 0.8);
			} else {
				mob.getNavigation().stop();
				mob.getLookControl().setLookAt(r.reader, 30.0F, 30.0F);
			}
			return true;
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		READINGS.removeIf(SolmereLetter::step);
		if (server.getTickCount() % MOTES == 0) {
			ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
			if (space != null) {
				for (ServerPlayer player : space.players()) {
					if (player.getAttachedOrElse(SOUGHT, false) && !player.getAttachedOrElse(Solmere.CHARTED, false)) {
						motes(space, player);
					}
				}
			}
		}
	}
}
