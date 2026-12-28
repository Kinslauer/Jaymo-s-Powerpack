package com.jaymospowers.power.zfighter.farshore.life;

import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import net.minecraft.world.entity.EntityType;

/** The Far Shore's eighteen beasts, three to a world (Andy's page, by its suggestions), and the numbers of each. They begin about where the Maw's leave off. */
public enum ShoreKind {
	DUSKSTRIDER(ShoreWorld.HALFDAY, 60, 6, 2, 0.28, 1.3F, 2.9F, false, "entity.camel.ambient", "entity.camel.hurt", "entity.camel.death", 0.8F),
	SUNBACK(ShoreWorld.HALFDAY, 120, 14, 14, 0.2, 1.7F, 1.0F, true, "entity.ravager.ambient", "entity.ravager.hurt", "entity.ravager.death", 1.3F),
	PALEHOUND(ShoreWorld.HALFDAY, 55, 10, 2, 0.36, 0.9F, 1.25F, true, "entity.wolf.growl", "entity.wolf.hurt", "entity.wolf.death", 0.6F),
	RAFTBACK(ShoreWorld.FATHOM, 400, 10, 12, 0.1, 9.0F, 3.0F, false, "entity.turtle.ambient_land", "entity.turtle.hurt", "entity.turtle.death", 0.3F),
	LAMPJAW(ShoreWorld.FATHOM, 90, 15, 6, 0.2, 1.2F, 1.1F, true, "entity.elder_guardian.ambient", "entity.guardian.hurt", "entity.guardian.death", 0.6F),
	SKIMMER(ShoreWorld.FATHOM, 20, 2, 0, 0.3, 1.0F, 0.45F, false, "", "entity.salmon.hurt", "entity.salmon.death", 1.2F),
	TWINHORN(ShoreWorld.TWAIN, 50, 9, 2, 0.27, 0.95F, 1.5F, false, "entity.goat.ambient", "entity.goat.hurt", "entity.goat.death", 0.8F),
	GAPWING(ShoreWorld.TWAIN, 160, 4, 4, 0.2, 3.4F, 1.0F, false, "entity.phantom.ambient", "entity.phantom.hurt", "entity.phantom.death", 0.4F),
	UNDERLING(ShoreWorld.TWAIN, 70, 11, 4, 0.3, 1.0F, 0.95F, true, "entity.silverfish.ambient", "entity.spider.hurt", "entity.spider.death", 0.7F),
	SHARDBACK(ShoreWorld.CULLET, 110, 13, 12, 0.29, 1.6F, 1.0F, true, "entity.spider.ambient", "block.glass.hit", "block.glass.break", 0.7F),
	GLASSWING(ShoreWorld.CULLET, 10, 4, 0, 0.3, 0.5F, 0.4F, true, "", "block.glass.hit", "block.glass.break", 1.7F),
	CHIMER(ShoreWorld.CULLET, 90, 4, 6, 0.1, 0.9F, 3.1F, false, "block.amethyst_block.chime", "block.amethyst_block.hit", "block.amethyst_cluster.break", 0.7F),
	HIDEWALKER(ShoreWorld.LONGBONE, 110, 11, 4, 0.18, 1.7F, 2.1F, false, "entity.cow.ambient", "entity.cow.hurt", "entity.cow.death", 0.5F),
	GORGETICK(ShoreWorld.LONGBONE, 130, 16, 8, 0.3, 1.5F, 1.15F, true, "entity.hoglin.ambient", "entity.hoglin.hurt", "entity.hoglin.death", 0.7F),
	WHITECELL(ShoreWorld.LONGBONE, 45, 9, 0, 0.27, 1.05F, 1.05F, true, "entity.slime.squish", "entity.slime.hurt", "entity.slime.death", 0.6F),
	PORTER(ShoreWorld.WORKS, 80, 12, 10, 0.2, 1.1F, 1.7F, false, "block.piston.extend", "entity.iron_golem.hurt", "entity.iron_golem.death", 1.5F),
	LAMPLEGS(ShoreWorld.WORKS, 60, 6, 6, 0.26, 1.1F, 2.8F, true, "block.lever.click", "entity.iron_golem.hurt", "entity.iron_golem.death", 1.7F),
	DROPFORGE(ShoreWorld.WORKS, 280, 22, 18, 0.13, 2.2F, 3.1F, true, "block.piston.contract", "entity.iron_golem.hurt", "entity.iron_golem.death", 0.5F);

	public final String key = this.name().toLowerCase(java.util.Locale.ROOT);
	public final ShoreWorld world;
	final double health, damage, armor, speed;
	final float wide, high, pitch;
	public final boolean hostile;
	final String voice, hurt, dies;
	/** Whether its model has something to show for its special, and whether that's done once and held rather than gone on with. */
	final boolean shows, holds;
	/** Its entity type, once {@link ShoreLife} has made it. */
	EntityType<? extends ShoreBeast> type;

	ShoreKind(ShoreWorld world, double health, double damage, double armor, double speed, float wide, float high, boolean hostile, String voice, String hurt, String dies, float pitch) {
		this.world = world;
		this.health = health;
		this.damage = damage;
		this.armor = armor;
		this.speed = speed;
		this.wide = wide;
		this.high = high;
		this.hostile = hostile;
		this.voice = voice;
		this.hurt = hurt;
		this.dies = dies;
		this.pitch = pitch;
		this.shows = switch (this.name()) {
			case "SUNBACK", "PALEHOUND", "SKIMMER", "TWINHORN", "UNDERLING", "SHARDBACK", "CHIMER", "GORGETICK", "LAMPLEGS", "DROPFORGE" -> true;
			default -> false;
		};
		this.holds = this.name().equals("SUNBACK") || this.name().equals("GORGETICK") || this.name().equals("PALEHOUND") || this.name().equals("TWINHORN") || this.name().equals("SHARDBACK");
	}

	public EntityType<? extends ShoreBeast> type() {
		return this.type;
	}
}
