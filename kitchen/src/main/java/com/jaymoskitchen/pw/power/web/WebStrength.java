package com.jaymoskitchen.pw.power.web;

import com.jaymoskitchen.pw.JaymosPowers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;

/** Stand-in: the web's fists (never set in Kitchen). */
public final class WebStrength {
	public static final AttachmentType<Boolean> FISTS = AttachmentRegistry.create(JaymosPowers.id("web_fists_unused"));

	private WebStrength() {
	}
}
