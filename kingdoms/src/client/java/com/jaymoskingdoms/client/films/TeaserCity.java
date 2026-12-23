package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.client.films.LoreFilmClient.Film;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

/** (being written) */
final class TeaserCity implements LoreFilmClient.Script {
	private final Film f;
	private final int[] site;

	TeaserCity(Film f, int[] site) {
		this.f = f;
		this.site = site;
	}

	void stage() {
	}

	@Override
	public void tick(int t) {
	}

	@Override
	public void end() {
	}

	@Override
	public double[] view(Minecraft minecraft, float t) {
		return new double[] {this.f.origin.x, this.f.origin.y + 12.0, this.f.origin.z, 0.0, 30.0};
	}

	@Override
	public void screen(GuiGraphicsExtractor graphics, float t, int width, int height, int bar) {
	}

	@Override
	public long hour() {
		return 1200L;
	}

	@Override
	public boolean keeps(Identifier id) {
		return false;
	}
}
