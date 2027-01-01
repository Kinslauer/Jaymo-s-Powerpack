package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The older quest kinds, given scenes (Andy's beat sheet, 2026-12-02, "Villager and king quests": each was three beats in
 * one, asked, done, handed in). What happens around each now:
 * <ul>
 * <li><b>Carry a letter</b>: the one it's for reads it in front of you and it lands (anger, tears, laughter, or a long
 * quiet look); sometimes they hand you a reply to take back, read out when you hand the errand in. A letter's seal can be
 * broken (sneak and use it): you read it, it's cracked from then on, and the one it's for notices and asks why.</li>
 * <li><b>Slay so many</b>: the giver walks you out to show you the damage first (the trampled crop, the gnawed fence).
 * The kill that makes the count leaves a trophy (an ear, a fang, a jawbone); bring it back and they nail it up by a door.</li>
 * <li><b>Fetch from a ruin</b>: handed over, they unwrap it slowly and tell you why it matters. Something else lay with it
 * in the chest (a letter, or bones wrapped in their family's colour): show them, and there's a second talk.</li>
 * <li><b>Bring so many</b>: they use what you brought in front of you (the smith quenches, the farmer feeds the beasts,
 * a struck town shares the food out), and a day later send for you: something made from it, for you.</li>
 * <li><b>A king's charge</b>: given with the court looking on and the king saying it aloud to the hall; brought back to a
 * cheer, the title Champion of the Crown the first time, and after that a cup at the king's table.</li>
 * <li><b>A villager's grudge</b>: they point their enemy out to you from where you stand first. Days after it's settled
 * the enemy finds out who set them on, and comes to ask you why.</li>
 * <li><b>Disaster relief</b>: survivors come and dig beside you; halfway through, a family digs with you for something of
 * theirs in the rubble and finds it. Handed in, a mark for you is carved over the door of the house you dug out.</li>
 * <li><b>Animals on a lead</b>: the buyer walks round each beast and looks it over before paying; and one may be the
 * poster's own lost pet, wandering out by the town, which they know at once and hug.</li>
 * </ul>
 */
public final class ErrandScenes {
	// ---- tuning ----
	/** How far the court watches and hears a king's charge, and cheers its end (blocks). */
	static final double COURT_RANGE = 18.0;
	/** How far a giver looks for damage to show you, and how near they must have you to show it (blocks); how long they try (ticks). */
	static final int DAMAGE_NEAR = 22;
	static final double SHOW_NEAR = 7.0;
	static final int WALK_TICKS = 20 * 60;
	/** How many crops are trampled where they show you. */
	static final int TRAMPLED = 5;
	/** A trophy's nail: how near the giver a door must be (blocks). */
	static final int DOOR_NEAR = 16;
	/** The chance a letter's reader sends a reply back with you. */
	static final float REPLY_CHANCE = 0.4F;
	/** The chance you're believed when you say a letter came already opened. */
	static final float BELIEVED_CHANCE = 0.5F;
	/** How far an enemy you were pointed at may be to be pointed at (blocks). */
	static final double POINT_RANGE = 64.0;
	/** Visits owed: how near they must be to come (blocks), and how many days they keep trying. */
	static final double VISIT_NEAR = 40.0;
	static final int VISIT_DAYS = 6;
	/** Relief: how many survivors dig beside you, from how far, for how long, and how near your digging they dig (blocks, ticks). */
	static final int HELPERS = 2, HELP_TICKS = 20 * 120, HELP_EVERY = 40;
	static final double HELPERS_FROM = 24.0, HELP_NEAR = 5.0;
	/** The family's dig: how long it lasts (ticks). */
	static final int FAMILY_TICKS = 20 * 6;
	/** A lost pet: the chance one's out there, how far from the poster it wanders (blocks). */
	static final float PET_CHANCE = 0.5F;
	static final int PET_NEAR = 24, PET_FAR = 44;
	/** Looking a beast over (ticks each); how far you may stand off while they do (blocks). */
	static final int LOOK_OVER_TICKS = 40;
	static final double LOOK_OVER_LEAVE = 16.0;
	/** Lines each kind of these has in the lang ({@code errand.jaymoskingdoms.*.N}). */
	static final int LINES = 3;
	/** On items: a broken seal, a reply, a trophy, what lay with a keepsake (each the quest's id). */
	static final String OPENED = "jaymoskingdoms_seal_broken", REPLY = "jaymoskingdoms_reply", TROPHY = "jaymoskingdoms_trophy",
		FOUND = "jaymoskingdoms_found_with";
	/** On a pet animal: whose it is ({@code PET + uuid}). */
	static final String PET = "jaymoskingdoms.lost_pet.";

	/** A visit owed the player later: a made gift ({@code made}: spec the item), or a set-up enemy's question ({@code grudge}). */
	record Owed(String kind, UUID mob, String name, String spec, long day) {
		static final Codec<Owed> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("kind").forGetter(Owed::kind),
				UUIDUtil.STRING_CODEC.fieldOf("mob").forGetter(Owed::mob),
				Codec.STRING.optionalFieldOf("name", "").forGetter(Owed::name),
				Codec.STRING.optionalFieldOf("spec", "").forGetter(Owed::spec),
				Codec.LONG.fieldOf("day").forGetter(Owed::day))
			.apply(i, Owed::new));
	}

	/** On a player: the visits owed them. Saved, kept through death. */
	/** An owed visit from anyone of a town's, not one person. */
	private static final UUID ANYONE = new UUID(0L, 0L);
	static final AttachmentType<List<Owed>> OWED = AttachmentRegistry.create(JaymosKingdoms.id("errand_visits"),
		builder -> builder.persistent(Owed.CODEC.listOf()).copyOnDeath());

	private record Later(ServerLevel level, long at, Runnable run) {
	}

	/** Someone taking the player somewhere to show them something. */
	private static final class Walk {
		final ServerPlayer player;
		final Mob mob;
		final Vec3 to;
		final long until;
		final Consumer<Walk> there;
		/** Coming to the player (wherever they are), not leading them somewhere. */
		boolean coming;

		Walk(ServerPlayer player, Mob mob, Vec3 to, long until, Consumer<Walk> there) {
			this.player = player;
			this.mob = mob;
			this.to = to;
			this.until = until;
			this.there = there;
		}
	}

	/** Survivors digging beside someone: who, where they last dug, until when. */
	private static final class Dig {
		final List<Villager> helpers = new ArrayList<>();
		BlockPos at;
		long until;

		Dig(BlockPos at, long until) {
			this.at = at;
			this.until = until;
		}
	}

	private static final List<Later> LATER = new ArrayList<>();
	private static final List<Walk> WALKS = new ArrayList<>();
	private static final Map<UUID, Dig> DIGS = new HashMap<>();
	/** Relief quests whose family has dug already; givers looking beasts over (so they're not started twice). */
	private static final Set<String> FAMILY_DUG = new HashSet<>();
	private static final Set<UUID> LOOKING_OVER = new HashSet<>();

	private ErrandScenes() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("errand visits: {}", OWED);
		ServerTickEvents.END_SERVER_TICK.register(ErrandScenes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LATER.clear();
			WALKS.clear();
			DIGS.clear();
			FAMILY_DUG.clear();
			LOOKING_OVER.clear();
		});
		// (a letter's seal broken: sneak and use it)
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer sp && hand == InteractionHand.MAIN_HAND && sp.isShiftKeyDown()
				&& breakSeal(server, sp)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}

	// ---- hooks from Quests -------------------------------------------------------------------------------------------------

	/** {@code player} has just taken {@code q} from {@code giver}. */
	static void accepted(ServerLevel level, ServerPlayer player, LivingEntity giver, Quest q) {
		if (q.kind() == Quest.RACE) {
			// (a crowd at the start, the flag, a rival rider: ErrandsAfield)
			ErrandsAfield.raceStart(level, player, giver, q);
		} else if (q.royal() && q.kind() != Quest.REGICIDE) {
			court(level, player, giver, q);
		} else if (q.kind() == Quest.HUNT || q.kind() == Quest.SURVIVE) {
			ErrandsAfield.witness(level, player, giver, q);
		} else if (q.kind() == Quest.RESCUE) {
			ErrandsAfield.emptyCot(level, player, giver);
		} else if (q.kind() == Quest.SLAY && giver instanceof Mob mob) {
			showDamage(level, player, mob);
		} else if (q.kind() == Quest.GRUDGE) {
			pointOut(level, player, giver, q);
		}
		if (q.kind() == Quest.LEAD) {
			lostPet(level, q, giver.blockPosition());
		}
	}

	/** {@code player} took {@code q} down off a town notice (its poster may be anywhere). */
	static void taken(ServerLevel level, ServerPlayer player, Quest q) {
		if (q.kind() == Quest.LEAD) {
			Entity poster = level.getEntity(q.giver().uuid());
			lostPet(level, q, poster != null ? poster.blockPosition() : player.blockPosition());
		}
	}

	/** {@code q} handed in to {@code giver} (paid already): what they do with it. */
	static void handedIn(ServerLevel level, ServerPlayer player, LivingEntity giver, Quest q) {
		if (q.kind() == Quest.WARBAND || q.royal() && (q.kind() == Quest.CHAMPION || q.kind() == Quest.CHIEF)) {
			cheer(level, player, giver, q);
		}
		if (!(giver instanceof Mob mob)) {
			return;
		}
		switch (q.kind()) {
			case Quest.DELIVER -> replyRead(level, player, mob, q);
			case Quest.SLAY -> nailTrophy(level, player, mob, q);
			case Quest.FETCH -> unwrapKeepsake(level, player, mob, q);
			case Quest.GATHER -> useGathered(level, player, mob, q);
			case Quest.GRUDGE -> owe(level, player, new Owed("grudge", q.objective().other().orElse(mob.getUUID()), q.giver().name(),
				mob.getStringUUID(), Tales.day(level) + 1 + level.getRandom().nextInt(2)), q.objective().other().isPresent());
			case Quest.RELIEF -> carveMark(level, player, mob);
			default -> {
			}
		}
	}

	// ---- carry a letter ----------------------------------------------------------------------------------------------------

	/** A letter handed to the one it's for ({@code letter}, before it's taken): a broken seal is asked about, then it's read. */
	static void letterRead(ServerLevel level, ServerPlayer player, LivingEntity to, Quest q, ItemStack letter) {
		boolean opened = flag(letter, OPENED);
		if (!(to instanceof Mob reader)) {
			return;
		}
		stop(reader);
		reader.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (!opened) {
			read(level, player, reader, q);
			return;
		}
		// (the crack in the seal: they turn it over and look at you)
		String k = "errand.jaymoskingdoms.letter.opened.";
		Menus.ask(player, reader, Component.translatable(k + "ask." + level.getRandom().nextInt(LINES)), List.of(
			Menus.Choice.of(Component.translatable(k + "own"), p -> {
				McaCompat.hearts(reader, p, -2);
				Speech.tell(level, reader, p, Component.translatable(k + "own.said"), Speech.WHITE);
				later(level, 30, () -> read(level, p, reader, q));
			}),
			Menus.Choice.of(Component.translatable(k + "lie"), p -> {
				// (Andy's noble tyrant, q15) never by him, nor at his audience
				Faction court = NobleTyrants.seesThrough(reader);
				boolean believed = court == null && level.getRandom().nextFloat() < BELIEVED_CHANCE;
				if (court != null) {
					NobleTyrants.liedTo(level, p, reader, court);
				}
				McaCompat.hearts(reader, p, believed ? 0 : -6);
				Speech.tell(level, reader, p, Component.translatable(k + (believed ? "lie.believed" : "lie.caught")), Speech.WHITE);
				later(level, 30, () -> read(level, p, reader, q));
			}),
			Menus.Choice.of(Component.translatable(k + "rude"), p -> {
				McaCompat.hearts(reader, p, -8);
				Speech.tell(level, reader, p, Component.translatable(k + "rude.said"), Speech.WHITE);
				later(level, 30, () -> read(level, p, reader, q));
			})));
	}

	/** They read it, there and then, and it lands; maybe a reply to carry back. */
	private static void read(ServerLevel level, ServerPlayer player, Mob reader, Quest q) {
		if (!reader.isAlive()) {
			return;
		}
		hold(level, reader, new ItemStack(Items.PAPER), 70);
		level.playSound(null, reader.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 1.1F);
		for (int t = 0; t < 50; t += 10) {
			later(level, t, () -> reader.getLookControl().setLookAt(reader.getX() + reader.getLookAngle().x * 0.5, reader.getEyeY() - 0.6,
				reader.getZ() + reader.getLookAngle().z * 0.5, 20.0F, 40.0F));
		}
		later(level, 30, () -> level.playSound(null, reader.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 0.9F));
		// (how it lands is the letter's own: the same letter always reads the same way)
		String[] moods = {"anger", "tears", "laughter", "quiet"};
		String mood = moods[Math.floorMod(q.id().hashCode(), moods.length)];
		later(level, 55, () -> {
			if (!reader.isAlive()) {
				return;
			}
			reader.getLookControl().setLookAt(player, 30.0F, 30.0F);
			Vec3 eye = reader.getEyePosition();
			switch (mood) {
				case "anger" -> {
					// (Andy's pick a3: a heart-down bubble for the one they're cross with, not a puff for all)
					ThoughtBubbles.felt(player, reader, true);
					level.playSound(null, reader.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 0.8F);
				}
				case "tears" -> {
					level.sendParticles(ParticleTypes.FALLING_WATER, eye.x, eye.y - 0.05, eye.z, 6, 0.15, 0.05, 0.15, 0.0);
					level.playSound(null, reader.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 0.4F, 1.3F);
				}
				case "laughter" -> {
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, eye.x, eye.y + 0.3, eye.z, 5, 0.3, 0.2, 0.3, 0.0);
					level.playSound(null, reader.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.1F);
				}
				default -> level.playSound(null, reader.blockPosition(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.6F, 0.8F);
			}
			Speech.tell(level, reader, player, Component.translatable("errand.jaymoskingdoms.letter.react." + mood + "." + level.getRandom().nextInt(LINES),
				q.giver().name()), Speech.WHITE);
		});
		if (level.getRandom().nextFloat() < REPLY_CHANCE) {
			later(level, 95, () -> {
				if (!reader.isAlive() || player.isRemoved() || Quests.quest(player, q.id()) == null) {
					return;
				}
				// (folded, and pressed into your hand: to carry back)
				reader.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				Speech.tell(level, reader, player, Component.translatable("errand.jaymoskingdoms.letter.reply." + level.getRandom().nextInt(LINES), q.giver().name()),
					Speech.WHITE);
				ItemStack reply = new ItemStack(Items.PAPER);
				reply.set(DataComponents.CUSTOM_NAME, Component.translatable("errand.jaymoskingdoms.letter.reply.name", q.giver().name())
					.withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GOLD)));
				reply.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("errand.jaymoskingdoms.letter.reply.from", reader.getName())
					.withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)))));
				reply.set(DataComponents.MAX_STACK_SIZE, 1);
				mark(reply, REPLY, q.id());
				give(player, reply);
				level.playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.3F);
			});
		}
	}

	/** Handing a delivery in: a reply you carried back is read out by the one who sent the letter. */
	private static void replyRead(ServerLevel level, ServerPlayer player, Mob giver, Quest q) {
		int slot = slot(player, REPLY, q.id());
		if (slot < 0) {
			return;
		}
		player.getInventory().getItem(slot).shrink(1);
		hold(level, giver, new ItemStack(Items.PAPER), 60);
		level.playSound(null, giver.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 0.8F, 1.0F);
		McaCompat.hearts(giver, player, 3);
		later(level, 50, () -> {
			if (giver.isAlive()) {
				Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.letter.reply.read." + level.getRandom().nextInt(LINES)), Speech.GOLD);
			}
		});
	}

	/** Sneak and use a letter you carry: its seal is broken, and you read it. True if it was one. */
	private static boolean breakSeal(ServerLevel level, ServerPlayer player) {
		ItemStack held = player.getMainHandItem();
		String id = Quests.questOf(held);
		Quest q = id == null ? null : Quests.quest(player, id);
		if (q == null || q.kind() != Quest.DELIVER || q.counted()) {
			return false;
		}
		if (!flag(held, OPENED)) {
			// (it becomes the letter itself, open: still theirs, still to be handed over, but cracked)
			ItemStack open = new ItemStack(Items.WRITTEN_BOOK);
			open.applyComponents(held.getComponentsPatch());
			int n = Math.floorMod(q.id().hashCode(), LINES);
			List<Filterable<Component>> pages = List.of(Filterable.passThrough(Component.translatable("errand.jaymoskingdoms.letter.body." + n,
				Quests.addressee(q), q.giver().name())));
			open.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Letter"), q.giver().name(), 0, pages, true));
			List<Component> lore = new ArrayList<>(held.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
			lore.add(Component.translatable("errand.jaymoskingdoms.letter.cracked").withStyle(style -> style.withItalic(true).withColor(ChatFormatting.DARK_RED)));
			open.set(DataComponents.LORE, new ItemLore(lore));
			open.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
			mark(open, OPENED, q.id());
			player.setItemInHand(InteractionHand.MAIN_HAND, open);
			level.playSound(null, player.blockPosition(), SoundEvents.TURTLE_EGG_CRACK, SoundSource.PLAYERS, 0.7F, 1.6F);
			held = open;
		}
		player.containerMenu.broadcastChanges();
		player.openItemGui(held, InteractionHand.MAIN_HAND);
		return true;
	}

	// ---- slay so many ------------------------------------------------------------------------------------------------------

	/** The giver walks you out to the damage the beasts did (trampled crops, a gnawed fence) and shows it to you. */
	private static void showDamage(ServerLevel level, ServerPlayer player, Mob giver) {
		BlockPos crop = null, fence = null;
		double cropD = Double.MAX_VALUE, fenceD = Double.MAX_VALUE;
		BlockPos from = giver.blockPosition();
		for (BlockPos p : BlockPos.betweenClosed(from.offset(-DAMAGE_NEAR, -4, -DAMAGE_NEAR), from.offset(DAMAGE_NEAR, 4, DAMAGE_NEAR))) {
			BlockState s = level.getBlockState(p);
			double d = p.distSqr(from);
			if (s.getBlock() instanceof CropBlock && d < cropD) {
				crop = p.immutable();
				cropD = d;
			} else if (s.getBlock() instanceof FenceBlock && d < fenceD && d > 9.0) {
				fence = p.immutable();
				fenceD = d;
			}
		}
		BlockPos spot = crop != null ? crop : fence;
		if (spot == null) {
			return;
		}
		boolean crops = crop != null;
		// (what they did in the night: crops flattened, a rail chewed through)
		if (crops) {
			int n = 0;
			for (BlockPos p : BlockPos.betweenClosed(spot.offset(-2, -1, -2), spot.offset(2, 1, 2))) {
				if (n < TRAMPLED && level.getBlockState(p).getBlock() instanceof CropBlock) {
					level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState());
					if (level.getBlockState(p.below()).is(Blocks.FARMLAND)) {
						level.setBlockAndUpdate(p.below(), Blocks.DIRT.defaultBlockState());
					}
					n++;
				}
			}
		} else {
			level.destroyBlock(spot, false);
		}
		Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.slay.come." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		BlockPos shown = spot;
		walk(player, giver, Vec3.atBottomCenterOf(spot), level.getGameTime() + WALK_TICKS, w -> {
			w.mob.getLookControl().setLookAt(Vec3.atCenterOf(shown));
			w.mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Glimpses.show(w.player, null, Vec3.atCenterOf(shown), 50);
			Speech.tell(level, w.mob, w.player, Component.translatable("errand.jaymoskingdoms.slay.damage." + (crops ? "crops." : "fence.")
				+ level.getRandom().nextInt(LINES)), Speech.WHITE);
		});
	}

	/** The kill that made {@code q}'s count: it leaves a trophy (an ear, a fang, a jawbone) to bring back. */
	static void slain(ServerLevel level, ServerPlayer killer, Quest q, LivingEntity dead) {
		String kind;
		Item base;
		if (dead instanceof Spider) {
			kind = "fang";
			base = Items.SPIDER_EYE;
		} else if (dead instanceof AbstractSkeleton) {
			kind = "jawbone";
			base = Items.BONE;
		} else if (dead instanceof Animal) {
			kind = "fang";
			base = Items.BONE;
		} else if (dead.getType().builtInRegistryHolder().is(net.minecraft.tags.EntityTypeTags.UNDEAD)) {
			kind = "ear";
			base = Items.ROTTEN_FLESH;
		} else {
			kind = "ear";
			base = Items.LEATHER;
		}
		ItemStack trophy = new ItemStack(base);
		trophy.set(DataComponents.CUSTOM_NAME, Component.translatable("errand.jaymoskingdoms.trophy." + kind, dead.getType().getDescription())
			.withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GOLD)));
		trophy.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("errand.jaymoskingdoms.trophy.for", q.giver().name())
			.withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)))));
		trophy.set(DataComponents.MAX_STACK_SIZE, 1);
		trophy.remove(DataComponents.FOOD);
		trophy.remove(DataComponents.CONSUMABLE);
		mark(trophy, TROPHY, q.id());
		ItemEntity drop = new ItemEntity(level, dead.getX(), dead.getY() + 0.3, dead.getZ(), trophy);
		drop.setDefaultPickUpDelay();
		level.addFreshEntity(drop);
	}

	/** A trophy brought back with a slaying: nailed up by a door near the giver, three blows. */
	private static void nailTrophy(ServerLevel level, ServerPlayer player, Mob giver, Quest q) {
		int slot = slot(player, TROPHY, q.id());
		if (slot < 0) {
			return;
		}
		ItemStack trophy = player.getInventory().getItem(slot).split(1);
		BlockPos door = door(level, giver.blockPosition(), DOOR_NEAR);
		Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.trophy.take." + level.getRandom().nextInt(LINES)), Speech.GOLD);
		hold(level, giver, trophy.copy(), WALK_TICKS);
		if (door == null) {
			return;
		}
		// (on the wall beside the door, at eye height, facing out)
		BlockPos frameAt = null;
		Direction facing = null;
		for (Direction side : Direction.Plane.HORIZONTAL) {
			BlockPos wall = door.relative(side).above();
			if (!level.getBlockState(wall).isFaceSturdy(level, wall, side.getOpposite()) && !level.getBlockState(wall).isSolid()) {
				continue;
			}
			for (Direction out : Direction.Plane.HORIZONTAL) {
				BlockPos at = wall.relative(out);
				if (out.getAxis() != side.getAxis() && level.getBlockState(at).isAir() && level.getBlockState(wall).isFaceSturdy(level, wall, out)) {
					if (frameAt == null || level.canSeeSky(at)) {
						frameAt = at;
						facing = out;
					}
				}
			}
		}
		if (frameAt == null) {
			return;
		}
		BlockPos at = frameAt;
		Direction dir = facing;
		walk(player, giver, Vec3.atBottomCenterOf(at), level.getGameTime() + WALK_TICKS, w -> {
			for (int i = 0; i < 3; i++) {
				later(level, 8 * i, () -> {
					w.mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, at, SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 1.0F, 0.9F + level.getRandom().nextFloat() * 0.2F);
				});
			}
			later(level, 24, () -> {
				ItemFrame frame = new ItemFrame(level, at, dir);
				if (level.getBlockState(at).isAir() && frame.survives()) {
					frame.setItem(trophy);
					level.addFreshEntity(frame);
				}
				w.mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				Speech.tell(level, w.mob, w.player, Component.translatable("errand.jaymoskingdoms.trophy.nailed." + level.getRandom().nextInt(LINES)), Speech.GOLD);
			});
		});
	}

	// ---- fetch from a ruin -------------------------------------------------------------------------------------------------

	/** A ruin's cache for {@code q} is laid: something else lies with the keepsake (a letter, or bones in the family's colour). */
	static void cached(ServerLevel level, ChestBlockEntity chest, Quest q) {
		RandomSource random = level.getRandom();
		ItemStack with;
		if (random.nextBoolean()) {
			with = new ItemStack(Items.WRITTEN_BOOK);
			with.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Letter"), "", 0,
				List.of(Filterable.passThrough(Component.translatable("errand.jaymoskingdoms.fetch.letter." + random.nextInt(LINES), q.giver().name()))), true));
			with.set(DataComponents.CUSTOM_NAME, Component.translatable("errand.jaymoskingdoms.fetch.letter.name")
				.withStyle(style -> style.withItalic(false)));
		} else {
			with = new ItemStack(Items.BONE);
			with.set(DataComponents.CUSTOM_NAME, Component.translatable("errand.jaymoskingdoms.fetch.bones", colour(q.giver().uuid()))
				.withStyle(style -> style.withItalic(false)));
			with.set(DataComponents.MAX_STACK_SIZE, 1);
		}
		mark(with, FOUND, q.id());
		chest.setItem(14, with);
	}

	/** The family's colour, by their name's owner: a dye's name. */
	private static Component colour(UUID giver) {
		DyeColor dye = DyeColor.values()[Math.floorMod(giver.hashCode(), DyeColor.values().length)];
		return Component.translatable("color.minecraft." + dye.getName());
	}

	/** A keepsake handed over: unwrapped slowly, why it matters, and (if you bring it) what lay with it. */
	private static void unwrapKeepsake(ServerLevel level, ServerPlayer player, Mob giver, Quest q) {
		String[] spec = q.objective().otherName().split("\\|");
		String key = spec.length > 1 ? spec[1] : "family_heirloom";
		stop(giver);
		hold(level, giver, Quests.keepsake(q), 90);
		level.playSound(null, giver.blockPosition(), SoundEvents.WOOL_BREAK, SoundSource.NEUTRAL, 0.6F, 1.2F);
		for (int t = 0; t < 60; t += 10) {
			later(level, t, () -> giver.getLookControl().setLookAt(giver.getX() + giver.getLookAngle().x * 0.5, giver.getEyeY() - 0.6,
				giver.getZ() + giver.getLookAngle().z * 0.5, 15.0F, 40.0F));
		}
		later(level, 20, () -> level.playSound(null, giver.blockPosition(), SoundEvents.WOOL_BREAK, SoundSource.NEUTRAL, 0.5F, 1.4F));
		later(level, 40, () -> {
			if (giver.isAlive()) {
				giver.getLookControl().setLookAt(player, 30.0F, 30.0F);
				Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.fetch.why." + key), Speech.GOLD);
			}
		});
		int slot = slot(player, FOUND, q.id());
		if (slot < 0) {
			return;
		}
		boolean letter = player.getInventory().getItem(slot).is(Items.WRITTEN_BOOK);
		later(level, 100, () -> {
			if (!giver.isAlive() || player.isRemoved() || player.distanceTo(giver) > 10.0) {
				return;
			}
			String k = "errand.jaymoskingdoms.fetch.found.";
			Menus.ask(player, giver, Component.translatable(k + "ask." + level.getRandom().nextInt(LINES)), List.of(
				Menus.Choice.of(Component.translatable(k + (letter ? "show.letter" : "show.bones")), p -> {
					int at = slot(p, FOUND, q.id());
					if (at < 0) {
						return;
					}
					ItemStack it = p.getInventory().getItem(at).split(1);
					hold(level, giver, it, 80);
					McaCompat.hearts(giver, p, 6);
					Recollections.remember(giver, p, Recollections.Kind.QUEST_DONE, it.getHoverName());
					level.playSound(null, giver.blockPosition(), letter ? SoundEvents.BOOK_PAGE_TURN : SoundEvents.BONE_BLOCK_HIT, SoundSource.NEUTRAL, 0.7F, 0.9F);
					later(level, 50, () -> {
						if (giver.isAlive()) {
							Speech.tell(level, giver, p, Component.translatable(k + (letter ? "letter." : "bones.") + level.getRandom().nextInt(LINES)), Speech.GOLD);
						}
					});
				}),
				Menus.Choice.of(Component.translatable(k + "keep"), p -> Speech.tell(level, giver, p, Component.translatable(k + "kept"), Speech.WHITE))));
		});
	}

	// ---- bring so many -----------------------------------------------------------------------------------------------------

	/** What you brought, used in front of you; then something made from it is owed you (a day on). */
	private static void useGathered(ServerLevel level, ServerPlayer player, Mob giver, Quest q) {
		Identifier id = Identifier.tryParse(Quests.itemId(q.objective().target()));
		Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
		if (item == Items.AIR) {
			return;
		}
		if (q.template().startsWith("relief.food")) {
			// (a struck town: it's shared out there and then)
			hold(level, giver, new ItemStack(item), 80);
			List<Villager> hungry = level.getEntitiesOfClass(Villager.class, giver.getBoundingBox().inflate(12.0), v -> v != giver && v.isAlive());
			int i = 0;
			for (Villager v : hungry.subList(0, Math.min(6, hungry.size()))) {
				later(level, 15 + 10 * i++, () -> {
					if (v.isAlive()) {
						v.getLookControl().setLookAt(giver, 30.0F, 30.0F);
						level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getEyeY() + 0.3, v.getZ(), 3, 0.2, 0.2, 0.2, 0.0);
						level.playSound(null, v.blockPosition(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.6F, 1.0F);
					}
				});
			}
			Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.gather.share." + level.getRandom().nextInt(LINES)), Speech.GOLD);
			return;
		}
		String job = q.giver().job();
		stop(giver);
		hold(level, giver, new ItemStack(item), 80);
		boolean smith = job.equals("armorer") || job.equals("weaponsmith") || job.equals("toolsmith");
		Animal beast = null;
		if (job.equals("farmer") || job.equals("shepherd") || job.equals("butcher") || job.equals("leatherworker")) {
			List<Animal> near = level.getEntitiesOfClass(Animal.class, giver.getBoundingBox().inflate(12.0), a -> a.isAlive());
			beast = near.isEmpty() ? null : near.getFirst();
		}
		SoundEvent work = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.withDefaultNamespace("entity.villager.work_" + job));
		if (beast != null) {
			// (the beasts fed, or seen to, with what you brought)
			Animal fed = beast;
			walk(player, giver, fed.position(), level.getGameTime() + 20 * 20, w -> {
				w.mob.getLookControl().setLookAt(fed, 30.0F, 30.0F);
				w.mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.sendParticles(ParticleTypes.HEART, fed.getX(), fed.getEyeY() + 0.4, fed.getZ(), 3, 0.3, 0.2, 0.3, 0.0);
				level.playSound(null, fed.blockPosition(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.7F, 1.0F);
				Speech.tell(level, w.mob, w.player, Component.translatable("errand.jaymoskingdoms.gather.use.beasts." + level.getRandom().nextInt(LINES)), Speech.GOLD);
			});
		} else {
			for (int t = 10; t <= 50; t += 20) {
				later(level, t, () -> {
					if (!giver.isAlive()) {
						return;
					}
					giver.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					if (work != null) {
						level.playSound(null, giver.blockPosition(), work, SoundSource.NEUTRAL, 0.9F, 1.0F);
					}
				});
			}
			if (smith) {
				// (the quench: a hiss and a cloud off the iron)
				later(level, 60, () -> {
					Vec3 hand = giver.getEyePosition().add(giver.getLookAngle().scale(0.5)).subtract(0.0, 0.6, 0.0);
					level.sendParticles(ParticleTypes.CLOUD, hand.x, hand.y, hand.z, 8, 0.15, 0.2, 0.15, 0.02);
					level.playSound(null, giver.blockPosition(), SoundEvents.LAVA_EXTINGUISH, SoundSource.NEUTRAL, 0.8F, 1.1F);
				});
			}
			later(level, 66, () -> {
				if (giver.isAlive()) {
					Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.gather.use." + (smith ? "smith." : "work.")
						+ level.getRandom().nextInt(LINES)), Speech.GOLD);
				}
			});
		}
		owe(level, player, new Owed("made", giver.getUUID(), q.giver().name(), made(job), Tales.day(level) + 1), true);
	}

	/** What a giver of {@code job} makes you from what you brought ({@code id*count}). */
	private static String made(String job) {
		return switch (job) {
			case "armorer" -> "minecraft:iron_helmet";
			case "weaponsmith" -> "minecraft:iron_sword";
			case "toolsmith" -> "minecraft:iron_pickaxe";
			case "farmer" -> "minecraft:bread*8";
			case "shepherd" -> "minecraft:white_carpet*4";
			case "butcher" -> "minecraft:cooked_beef*6";
			case "fletcher" -> "minecraft:arrow*16";
			case "cleric" -> "minecraft:honey_bottle*2";
			case "librarian" -> "minecraft:writable_book";
			case "cartographer" -> "minecraft:map";
			case "leatherworker" -> "minecraft:leather_boots";
			case "mason" -> "minecraft:chiseled_stone_bricks*8";
			case "fisherman" -> "minecraft:cooked_cod*6";
			default -> "minecraft:bread*4";
		};
	}

	/** The thing made for you, held out in a bundle once they've found you: taken (unwrapped on camera) or turned down. */
	private static void handMade(ServerLevel level, ServerPlayer player, Mob giver, Owed o) {
		int star = o.spec().indexOf('*');
		Identifier id = Identifier.tryParse(star < 0 ? o.spec() : o.spec().substring(0, star));
		Item item = id == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
		if (item == Items.AIR) {
			return;
		}
		ItemStack gift = new ItemStack(item, star < 0 ? 1 : Math.max(1, parse(o.spec().substring(star + 1))));
		gift.set(DataComponents.LORE, new ItemLore(List.of(Component.translatable("errand.jaymoskingdoms.gather.made.lore", o.name())
			.withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC))));
		giver.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BUNDLE));
		Menus.ask(player, giver, Component.translatable("errand.jaymoskingdoms.gather.made." + level.getRandom().nextInt(LINES)), List.of(
			Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.gift.take"), p -> {
				giver.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				giver.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				give(p, gift);
				PrivateWords.unwrap(p, giver);
				level.playSound(null, p.blockPosition(), SoundEvents.BUNDLE_REMOVE_ONE, SoundSource.PLAYERS, 0.8F, 0.9F);
				Speech.tell(level, giver, p, Component.translatable("tale.jaymoskingdoms.gift.taken." + level.getRandom().nextInt(3)), Speech.GOLD);
			}),
			Menus.Choice.of(Component.translatable("tale.jaymoskingdoms.gift.refuse"), p -> {
				giver.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				McaCompat.hearts(giver, p, 5);
				Speech.tell(level, giver, p, Component.translatable("tale.jaymoskingdoms.gift.kept." + level.getRandom().nextInt(2)), Speech.GOLD);
			})));
	}

	// ---- a king's charge ---------------------------------------------------------------------------------------------------

	/** Who stands about {@code ruler} to watch and cheer: grown folk and villagers, guards among them. */
	private static List<Mob> court(ServerLevel level, LivingEntity ruler) {
		return level.getEntitiesOfClass(Mob.class, ruler.getBoundingBox().inflate(COURT_RANGE),
			m -> m != ruler && m.isAlive() && !m.isBaby() && (m instanceof Villager || m instanceof Folk));
	}

	/** A king's charge given before the court: they turn to look at you, and he says it aloud to the hall. */
	private static void court(ServerLevel level, ServerPlayer player, LivingEntity king, Quest q) {
		List<Mob> court = court(level, king);
		for (int t = 0; t <= 60; t += 15) {
			later(level, t, () -> court.forEach(m -> {
				if (m.isAlive()) {
					m.getLookControl().setLookAt(player, 20.0F, 20.0F);
				}
			}));
		}
		Speech.say(level, king, Component.translatable("errand.jaymoskingdoms.court.charge." + level.getRandom().nextInt(LINES), CharacterNames.nameOf(player),
			Quests.title(q)), Speech.GOLD, COURT_RANGE + 6.0);
		if (court.isEmpty()) {
			return;
		}
		// (a murmur goes round the hall)
		for (int i = 0; i < Math.min(4, court.size()); i++) {
			Mob m = court.get(i);
			later(level, 25 + i * 6, () -> level.playSound(null, m.blockPosition(), SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, 0.5F,
				0.8F + level.getRandom().nextFloat() * 0.3F));
		}
		Mob one = court.get(level.getRandom().nextInt(court.size()));
		later(level, 45, () -> {
			if (one.isAlive()) {
				Speech.say(level, one, Component.translatable("errand.jaymoskingdoms.court.murmur." + level.getRandom().nextInt(LINES)), Speech.WHITE, 12.0);
			}
		});
	}

	/** Back before the court with it done: a cheer, and the title the first time, a cup at the king's table after. */
	private static void cheer(ServerLevel level, ServerPlayer player, LivingEntity king, Quest q) {
		List<Mob> court = court(level, king);
		int i = 0;
		for (Mob m : court) {
			int at = 10 + (i++ % 6) * 4;
			later(level, at, () -> {
				if (m.isAlive()) {
					m.getLookControl().setLookAt(player, 30.0F, 30.0F);
					m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, m.getX(), m.getEyeY() + 0.4, m.getZ(), 2, 0.2, 0.2, 0.2, 0.0);
					if (level.getRandom().nextBoolean()) {
						level.playSound(null, m.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 0.9F + level.getRandom().nextFloat() * 0.3F);
					}
				}
			});
		}
		if (!court.isEmpty()) {
			Mob one = court.getFirst();
			later(level, 20, () -> {
				if (one.isAlive()) {
					Speech.say(level, one, Component.translatable("errand.jaymoskingdoms.court.cheer." + level.getRandom().nextInt(LINES), CharacterNames.nameOf(player)),
						Speech.GOLD, 16.0);
				}
			});
		}
		later(level, 50, () -> {
			if (!king.isAlive() || player.isRemoved()) {
				return;
			}
			if (q.kind() == Quest.WARBAND) {
				// (back from the sack: a feast at the warlord's side)
				Speech.tell(level, king, player, Component.translatable("errand.jaymoskingdoms.court.feast." + level.getRandom().nextInt(LINES), CharacterNames.nameOf(player)), Speech.GOLD);
				player.addEffect(new MobEffectInstance(MobEffects.SATURATION, 20 * 6, 0));
				give(player, new ItemStack(Items.COOKED_BEEF, 4));
				give(player, new ItemStack(Items.BREAD, 2));
				level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.7F, 1.0F);
			} else if (!DeedTitles.has(player, DeedTitles.Deed.CHAMPION)) {
				Speech.say(level, king, Component.translatable("errand.jaymoskingdoms.court.title", CharacterNames.nameOf(player), DeedTitles.title(DeedTitles.Deed.CHAMPION)),
					Speech.GOLD, COURT_RANGE + 6.0);
				DeedTitles.add(player, DeedTitles.Deed.CHAMPION, 1);
				level.playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.6F, 1.0F);
			} else {
				// (a seat at the king's table: a cup poured, and fed well)
				Speech.tell(level, king, player, Component.translatable("errand.jaymoskingdoms.court.table." + level.getRandom().nextInt(LINES)), Speech.GOLD);
				player.addEffect(new MobEffectInstance(MobEffects.SATURATION, 20 * 4, 0));
				give(player, new ItemStack(Items.COOKED_BEEF, 3));
				level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.7F, 1.0F);
			}
		});
	}

	// ---- a villager's grudge -----------------------------------------------------------------------------------------------

	/** Taking a grudge: the giver points their enemy out to you, from where you stand. */
	private static void pointOut(ServerLevel level, ServerPlayer player, LivingEntity giver, Quest q) {
		Entity enemy = q.objective().other().map(level::getEntity).orElse(null);
		String name = q.objective().otherName();
		if (!(giver instanceof Mob mob)) {
			return;
		}
		if (enemy == null || !enemy.isAlive() || enemy.distanceTo(giver) > POINT_RANGE) {
			Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.grudge.away." + level.getRandom().nextInt(LINES), name), Speech.WHITE);
			return;
		}
		later(level, 10, () -> {
			mob.getLookControl().setLookAt(enemy, 30.0F, 30.0F);
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.grudge.point." + level.getRandom().nextInt(LINES), name), Speech.WHITE);
			Glimpses.show(player, enemy, enemy.getEyePosition(), 50);
		});
	}

	/** A set-up enemy, days on, finds you to ask why (the one who set them on is {@code o.spec}, named {@code o.name}). */
	private static void askedWhy(ServerLevel level, ServerPlayer player, Mob enemy, Owed o) {
		String k = "errand.jaymoskingdoms.grudge.why.";
		Menus.ask(player, enemy, Component.translatable(k + "ask." + level.getRandom().nextInt(LINES), o.name()), List.of(
			Menus.Choice.of(Component.translatable(k + "name", o.name()), p -> {
				McaCompat.hearts(enemy, p, 3);
				Speech.tell(level, enemy, p, Component.translatable(k + "named." + level.getRandom().nextInt(LINES), o.name()), Speech.WHITE);
				Entity setter = level.getEntity(UUID.fromString(o.spec()));
				if (setter instanceof LivingEntity l) {
					Recollections.remember(enemy, p, Recollections.Kind.QUEST_FAILED, l.getName());
				}
			}),
			Menus.Choice.of(Component.translatable(k + "own"), p -> {
				McaCompat.hearts(enemy, p, -10);
				// (Andy's pick a3: the heart-down bubble, not a puff for all)
				ThoughtBubbles.felt(p, enemy, true);
				Speech.tell(level, enemy, p, Component.translatable(k + "owned." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			}),
			Menus.Choice.of(Component.translatable(k + "sorry"), p -> {
				McaCompat.hearts(enemy, p, 2);
				Speech.tell(level, enemy, p, Component.translatable(k + "sorried." + level.getRandom().nextInt(LINES)), Speech.WHITE);
			})));
	}

	// ---- disaster relief ---------------------------------------------------------------------------------------------------

	/** {@code player} cleared rubble at {@code pos} for {@code q} (counted): survivors come to dig beside them, and halfway, a family. */
	static void dug(ServerLevel level, ServerPlayer player, Quest q, BlockPos pos) {
		long now = level.getGameTime();
		Dig dig = DIGS.get(player.getUUID());
		if (dig == null) {
			dig = new Dig(pos.immutable(), now + HELP_TICKS);
			for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(HELPERS_FROM),
				v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && Approaches.free(v) && !PrivateWords.taken(v))) {
				if (dig.helpers.size() >= HELPERS) {
					break;
				}
				dig.helpers.add(v);
				if (dig.helpers.size() == 1) {
					Speech.tell(level, v, player, Component.translatable("errand.jaymoskingdoms.relief.help." + level.getRandom().nextInt(LINES)), Speech.WHITE);
				}
			}
			DIGS.put(player.getUUID(), dig);
		} else {
			dig.at = pos.immutable();
			dig.until = Math.max(dig.until, now + HELP_TICKS / 2);
		}
		if (q.objective().progress() * 2 >= q.objective().count() && FAMILY_DUG.add(q.id())) {
			family(level, player, q, pos.immutable());
		}
	}

	/** A family digs beside you for something of theirs in the rubble, and finds it. */
	private static void family(ServerLevel level, ServerPlayer player, Quest q, BlockPos near) {
		Entity giver = level.getEntity(q.giver().uuid());
		Villager v = giver instanceof Villager g && g.isAlive() && g.distanceTo(player) < 32.0 ? g : null;
		if (v == null) {
			List<Villager> any = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(HELPERS_FROM),
				o -> o.isAlive() && !o.isBaby() && Approaches.free(o) && !PrivateWords.taken(o));
			v = any.isEmpty() ? null : any.getFirst();
		}
		if (v == null) {
			return;
		}
		Villager digger = v;
		Speech.tell(level, digger, player, Component.translatable("errand.jaymoskingdoms.relief.family.ask." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		walk(player, digger, Vec3.atBottomCenterOf(near), level.getGameTime() + WALK_TICKS, w -> {
			BlockState ground = level.getBlockState(near.below());
			for (int t = 0; t < FAMILY_TICKS; t += 10) {
				later(level, t, () -> {
					if (digger.isAlive()) {
						digger.getLookControl().setLookAt(Vec3.atCenterOf(near.below()));
						digger.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						level.levelEvent(2001, near.below(), Block.getId(ground));
					}
				});
			}
			int n = level.getRandom().nextInt(LINES);
			later(level, FAMILY_TICKS, () -> {
				if (!digger.isAlive()) {
					return;
				}
				ItemStack found = new ItemStack(n == 0 ? Items.STICK : n == 1 ? Items.FLOWER_POT : Items.BOOK);
				hold(level, digger, found, 80);
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, digger.getX(), digger.getEyeY() + 0.4, digger.getZ(), 5, 0.3, 0.2, 0.3, 0.0);
				level.playSound(null, digger.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 1.0F);
				McaCompat.hearts(digger, player, 4);
				Speech.tell(level, digger, player, Component.translatable("errand.jaymoskingdoms.relief.family.found." + n), Speech.GOLD);
			});
		});
	}

	/** A dig beside you: each helper to a bit of rubble near where you dug, and clears it (it counts for you). */
	private static void helpDig(ServerLevel level, ServerPlayer player, Dig dig) {
		for (Villager v : dig.helpers) {
			if (!v.isAlive() || v.isSleeping()) {
				continue;
			}
			BlockPos best = null;
			double bestD = Double.MAX_VALUE;
			for (BlockPos p : BlockPos.betweenClosed(dig.at.offset(-4, -1, -4), dig.at.offset(4, 2, 4))) {
				BlockState s = level.getBlockState(p);
				if (!DisasterRelief.rubble(s) || s.is(BlockTags.LOGS) || s.is(BlockTags.PLANKS) || !level.getBlockState(p.above()).isAir()
					|| p.closerThan(player.blockPosition(), 1.5)) {
					continue;
				}
				double d = p.distSqr(v.blockPosition());
				if (d < bestD && p.closerThan(dig.at, HELP_NEAR)) {
					best = p.immutable();
					bestD = d;
				}
			}
			if (best == null) {
				continue;
			}
			if (bestD > 3.0 * 3.0) {
				v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(best, 0.6F, 1));
				continue;
			}
			stop(v);
			v.getLookControl().setLookAt(Vec3.atCenterOf(best));
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			BlockState was = level.getBlockState(best);
			if (level.destroyBlock(best, false, v)) {
				DisasterRelief.cleared(level, player, best, was);
			}
		}
	}

	/** The house you dug out has a mark carved for you over its door. */
	private static void carveMark(ServerLevel level, ServerPlayer player, Mob giver) {
		BlockPos around = giver instanceof Villager v ? McaCompat.home(v).map(g -> g.pos()).orElse(giver.blockPosition()) : giver.blockPosition();
		BlockPos door = door(level, around, DOOR_NEAR);
		if (door == null) {
			return;
		}
		BlockPos wall = door.above(2);
		for (Direction out : Direction.Plane.HORIZONTAL) {
			BlockPos at = wall.relative(out);
			if (!level.getBlockState(at).isAir() || !level.getBlockState(wall).isFaceSturdy(level, wall, out) || !level.canSeeSky(at)) {
				continue;
			}
			level.setBlockAndUpdate(at, Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, out));
			if (level.getBlockEntity(at) instanceof SignBlockEntity be) {
				List<Component> rows = List.of(Component.translatable("errand.jaymoskingdoms.relief.carved.0"), Component.literal(CharacterNames.nameOf(player).getString()),
					Component.translatable("errand.jaymoskingdoms.relief.carved.1"), Component.empty());
				be.setText(new SignText(rows, rows, DyeColor.BROWN, false), SignTextSlot.FRONT);
				be.setWaxed(true);
			}
			level.playSound(null, at, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.8F, 1.2F);
			Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.relief.carved.said." + level.getRandom().nextInt(LINES)), Speech.GOLD);
			return;
		}
	}

	// ---- animals on a lead -------------------------------------------------------------------------------------------------

	/** Maybe one of the beasts asked for is the poster's own, wandered off: out there, near the town, waiting to be led in. */
	private static void lostPet(ServerLevel level, Quest q, BlockPos from) {
		RandomSource random = level.getRandom();
		if (random.nextFloat() >= PET_CHANCE) {
			return;
		}
		Identifier typeId = Identifier.tryParse(q.objective().target());
		EntityType<?> type = typeId == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(typeId).orElse(null);
		if (type == null) {
			return;
		}
		double angle = random.nextDouble() * Math.PI * 2.0;
		int far = PET_NEAR + random.nextInt(PET_FAR - PET_NEAR + 1);
		BlockPos at = Construction.standable(level, from.offset((int)(Math.cos(angle) * far), 0, (int)(Math.sin(angle) * far)), 6);
		if (at == null || !(type.create(level, EntitySpawnReason.EVENT) instanceof Mob pet)) {
			return;
		}
		pet.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		pet.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		pet.setPersistenceRequired();
		pet.addTag(PET + q.giver().uuid());
		level.addFreshEntity(pet);
	}

	/**
	 * A lead errand handed in to {@code giver}: they walk round the beasts and look each over before paying ({@code paid}
	 * runs once they have), and know their own lost pet among them. True if that's under way (now or already).
	 */
	static boolean lookOver(ServerLevel level, ServerPlayer player, Mob giver, Quest q, Runnable paid) {
		if (!LOOKING_OVER.add(giver.getUUID())) {
			return true;
		}
		List<Mob> beasts = new ArrayList<>(Quests.led(player, q.objective().target()));
		beasts = beasts.subList(0, Math.min(beasts.size(), q.objective().count()));
		Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.lead.look." + level.getRandom().nextInt(LINES)), Speech.WHITE);
		int t = 10;
		for (Mob beast : beasts) {
			boolean pet = beast.entityTags().contains(PET + giver.getUUID());
			later(level, t, () -> {
				if (!giver.isAlive() || !beast.isAlive()) {
					return;
				}
				walkTo(giver, beast.position(), 0.6F);
				giver.getLookControl().setLookAt(beast, 30.0F, 30.0F);
			});
			later(level, t + LOOK_OVER_TICKS - 10, () -> {
				if (!giver.isAlive() || !beast.isAlive()) {
					return;
				}
				giver.getLookControl().setLookAt(beast, 30.0F, 30.0F);
				giver.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				if (pet) {
					// (their own, come home: they know it at once)
					level.sendParticles(ParticleTypes.HEART, beast.getX(), beast.getEyeY() + 0.5, beast.getZ(), 6, 0.4, 0.3, 0.4, 0.0);
					level.playSound(null, giver.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 1.0F, 1.1F);
					Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.lead.pet." + level.getRandom().nextInt(LINES),
						beast.getType().getDescription()), Speech.GOLD);
					McaCompat.hearts(giver, player, 8);
					beast.removeTag(PET + giver.getUUID());
				}
			});
			t += pet ? LOOK_OVER_TICKS + 30 : LOOK_OVER_TICKS;
		}
		later(level, t, () -> {
			LOOKING_OVER.remove(giver.getUUID());
			if (!giver.isAlive() || player.isRemoved() || player.distanceTo(giver) > LOOK_OVER_LEAVE) {
				return;
			}
			giver.getLookControl().setLookAt(player, 30.0F, 30.0F);
			Speech.tell(level, giver, player, Component.translatable("errand.jaymoskingdoms.lead.done." + level.getRandom().nextInt(LINES)), Speech.GOLD);
			paid.run();
		});
		return true;
	}

	// ---- visits owed -------------------------------------------------------------------------------------------------------

	private static void owe(ServerLevel level, ServerPlayer player, Owed o, boolean really) {
		if (!really) {
			return;
		}
		List<Owed> list = new ArrayList<>(player.getAttachedOrElse(OWED, List.of()));
		list.add(o);
		player.setAttached(OWED, List.copyOf(list));
	}

	/** Someone of town {@code faction} (whichever of its grown folk you're near) owes {@code player} a visit of {@code kind}, from {@code days} on. */
	static void owe(ServerPlayer player, String kind, String name, int faction, int days) {
		if (player.level() instanceof ServerLevel level) {
			owe(level, player, new Owed(kind, ANYONE, name, Integer.toString(faction), Tales.day(level) + days), true);
		}
	}

	/** Anyone of a town's: the visit's {@code spec} is its faction. */
	private static @Nullable Mob anyoneOf(ServerLevel level, ServerPlayer player, String faction) {
		int id;
		try {
			id = Integer.parseInt(faction);
		} catch (NumberFormatException e) {
			return null;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(VISIT_NEAR), v -> v.isAlive() && !v.isBaby() && !v.isSleeping()
			&& !PrivateWords.taken(v))) {
			Faction f = Quests.settlement(level, v);
			if (f != null && f.id() == id) {
				return v;
			}
		}
		return null;
	}

	/** A contract's cursed person's family: about what you chose (killed, or the curse lifted). */
	private static void family(ServerLevel level, ServerPlayer player, Mob kin, Owed o) {
		boolean killed = o.kind().endsWith("killed");
		String k = "board.jaymoskingdoms.contract.family." + (killed ? "killed" : "lifted") + ".";
		Speech.tell(level, kin, player, Component.translatable(k + level.getRandom().nextInt(LINES), o.name()), killed ? Speech.WHITE : Speech.GOLD);
		if (killed) {
			level.sendParticles(ParticleTypes.FALLING_WATER, kin.getX(), kin.getEyeY() - 0.05, kin.getZ(), 5, 0.15, 0.05, 0.15, 0.0);
			McaCompat.hearts(kin, player, -5);
		} else {
			later(level, 50, () -> {
				if (kin.isAlive()) {
					kin.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					give(player, new ItemStack(Items.CAKE));
					Speech.tell(level, kin, player, Component.translatable(k + "gift"), Speech.GOLD);
				}
			});
			McaCompat.hearts(kin, player, 10);
		}
	}

	/** Visits due: whoever owes one, near and free, comes for a word aside. */
	private static void visits(ServerLevel level, ServerPlayer player) {
		List<Owed> list = player.getAttachedOrElse(OWED, List.of());
		if (list.isEmpty() || PrivateWords.busy(player.getUUID())) {
			return;
		}
		long today = Tales.day(level);
		List<Owed> keep = new ArrayList<>(list);
		for (Owed o : list) {
			if (today > o.day() + VISIT_DAYS) {
				keep.remove(o);
				continue;
			}
			Mob mob = o.mob().equals(ANYONE) ? anyoneOf(level, player, o.spec()) : level.getEntity(o.mob()) instanceof Mob m ? m : null;
			if (today < o.day() || mob == null || !mob.isAlive() || mob.distanceTo(player) > VISIT_NEAR || mob.isSleeping()) {
				continue;
			}
			boolean began = PrivateWords.begin(player, mob, PrivateWords.Why.ERRAND, p -> {
				if (o.kind().equals("made")) {
					handMade(level, p, mob, o);
				} else if (o.kind().startsWith("contract.")) {
					family(level, p, mob, o);
				} else {
					askedWhy(level, p, mob, o);
				}
			});
			if (began) {
				keep.remove(o);
				break;
			}
		}
		if (keep.size() != list.size()) {
			player.setAttached(OWED, List.copyOf(keep));
		}
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!LATER.isEmpty()) {
			List<Later> due = new ArrayList<>();
			Iterator<Later> it = LATER.iterator();
			while (it.hasNext()) {
				Later l = it.next();
				if (l.level().getGameTime() >= l.at()) {
					due.add(l);
					it.remove();
				}
			}
			due.forEach(l -> l.run().run());
		}
		if (server.getTickCount() % 10 == 0 && !WALKS.isEmpty()) {
			Iterator<Walk> it = WALKS.iterator();
			while (it.hasNext()) {
				Walk w = it.next();
				ServerLevel level = (ServerLevel)w.mob.level();
				if (!w.mob.isAlive() || w.player.isRemoved() || w.player.level() != level || level.getGameTime() > w.until) {
					it.remove();
					continue;
				}
				if (w.coming) {
					if (w.mob.distanceTo(w.player) <= 2.5) {
						it.remove();
						stop(w.mob);
						w.mob.getLookControl().setLookAt(w.player, 30.0F, 30.0F);
						w.there.accept(w);
					} else {
						walkTo(w.mob, w.player.position(), 0.6F);
					}
					continue;
				}
				boolean arrived = w.mob.position().distanceTo(w.to) <= 2.2;
				double behind = w.player.distanceTo(w.mob);
				if (arrived && behind <= SHOW_NEAR) {
					it.remove();
					stop(w.mob);
					w.there.accept(w);
				} else if (behind > SHOW_NEAR * 1.5) {
					// (they wait, and look back for you)
					stop(w.mob);
					w.mob.getLookControl().setLookAt(w.player, 30.0F, 30.0F);
				} else if (!arrived) {
					walkTo(w.mob, w.to, 0.55F);
				}
			}
		}
		if (server.getTickCount() % HELP_EVERY == 0 && !DIGS.isEmpty()) {
			Iterator<Map.Entry<UUID, Dig>> it = DIGS.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, Dig> e = it.next();
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				if (p == null || !(p.level() instanceof ServerLevel level) || level.getGameTime() > e.getValue().until) {
					it.remove();
					continue;
				}
				helpDig(level, p, e.getValue());
			}
		}
		if (server.getTickCount() % 40 == 0) {
			ServerLevel level = Factions.level(server);
			for (ServerPlayer p : level.players()) {
				if (p.isAlive() && !p.isSpectator()) {
					visits(level, p);
				}
			}
		}
	}

	// ---- helpers -----------------------------------------------------------------------------------------------------------

	public static void later(ServerLevel level, int ticks, Runnable run) {
		LATER.add(new Later(level, level.getGameTime() + ticks, run));
	}

	/** {@code mob} takes {@code player} to {@code to} and, once both are there, does {@code there}. */
	private static void walk(ServerPlayer player, Mob mob, Vec3 to, long until, Consumer<Walk> there) {
		WALKS.removeIf(w -> w.mob == mob);
		WALKS.add(new Walk(player, mob, to, until, there));
		walkTo(mob, to, 0.55F);
	}

	/** {@code mob} leads {@code player} to {@code to}; once both are there (before {@code until}), {@code there} runs. */
	static void walkThere(ServerPlayer player, Mob mob, Vec3 to, long until, Runnable there) {
		walk(player, mob, to, until, w -> there.run());
	}

	/** {@code mob} comes over to {@code player}, wherever they are; once there (before {@code until}), {@code there} runs. */
	static void comeTo(ServerPlayer player, Mob mob, long until, Runnable there) {
		walk(player, mob, player.position(), until, w -> there.run());
		WALKS.getLast().coming = true;
	}

	private static void walkTo(Mob mob, Vec3 to, float speed) {
		if (mob instanceof Villager v) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(BlockPos.containing(to), speed, 1));
		} else {
			mob.getNavigation().moveTo(to.x, to.y, to.z, speed * 1.6);
		}
	}

	private static void stop(Mob mob) {
		if (mob instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		mob.getNavigation().stop();
	}

	/** {@code mob} holds {@code stack} in hand for {@code ticks}, then what it held before. */
	private static void hold(ServerLevel level, Mob mob, ItemStack stack, int ticks) {
		ItemStack before = mob.getItemBySlot(EquipmentSlot.MAINHAND).copy();
		mob.setItemSlot(EquipmentSlot.MAINHAND, stack);
		later(level, ticks, () -> {
			if (mob.isAlive() && ItemStack.isSameItemSameComponents(mob.getItemBySlot(EquipmentSlot.MAINHAND), stack)) {
				mob.setItemSlot(EquipmentSlot.MAINHAND, before);
			}
		});
	}

	/** The nearest door's lower half within {@code radius} of {@code at}, or null. */
	private static @Nullable BlockPos door(ServerLevel level, BlockPos at, int radius) {
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-radius, -3, -radius), at.offset(radius, 3, radius))) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER) {
				double d = p.distSqr(at);
				if (d < bestD) {
					best = p.immutable();
					bestD = d;
				}
			}
		}
		return best;
	}

	private static void mark(ItemStack stack, String key, String id) {
		CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
		tag.putString(key, id);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
	}

	private static boolean flag(ItemStack stack, String key) {
		CustomData data = stack.isEmpty() ? null : stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().contains(key);
	}

	/** The slot holding an item marked {@code key} for quest {@code id}, or -1. */
	private static int slot(ServerPlayer player, String key, String id) {
		var inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			CustomData data = inv.getItem(i).isEmpty() ? null : inv.getItem(i).get(DataComponents.CUSTOM_DATA);
			if (data != null && id.equals(data.copyTag().getString(key).orElse(null))) {
				return i;
			}
		}
		return -1;
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		Quests.give(player, stack);
	}

	private static int parse(String s) {
		try {
			return Integer.parseInt(s.trim());
		} catch (NumberFormatException e) {
			return 1;
		}
	}
}
