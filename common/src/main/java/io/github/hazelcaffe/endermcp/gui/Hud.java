package io.github.hazelcaffe.endermcp.gui;

import io.github.hazelcaffe.endermcp.EnderMcp;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** A small label that shows whether an AI is connected, acting or paused. Drawn over everything, even with F1. */
public final class Hud {
    private static final int GREY = 0xFF9AA4B2;
    private static final int GREEN = 0xFF57D38C;
    private static final int YELLOW = 0xFFFFD166;
    private static final int RED = 0xFFFF6B6B;

    private Hud() {}

    public static void render(Minecraft mc) {
        if (mc.level == null || mc.getOverlay() != null) return;
        EnderMcp mod = EnderMcp.get();
        Component text;
        int color;
        String task = mod.currentTaskLabel();
        if (mod.serverError() != null) {
            text = Component.translatable("endermcp.hud.error", mod.serverError());
            color = RED;
        } else if (mod.gate().isPaused()) {
            text = Component.translatable("endermcp.hud.paused", mod.resumeKey().getTranslatedKeyMessage());
            color = RED;
        } else if (task != null) {
            text = Component.translatable("endermcp.hud.acting", task, mod.panicKey().getTranslatedKeyMessage());
            color = YELLOW;
        } else if (mod.isClientConnected()) {
            String name = mod.clientName();
            text = name == null ? Component.translatable("endermcp.hud.connected") : Component.translatable("endermcp.hud.connected_as", name);
            color = GREEN;
        } else {
            return;
        }
        GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
        Font font = mc.font;
        String line = font.plainSubstrByWidth(text.getString(), Math.max(60, g.guiWidth() - 24));
        g.pose().pushPose();
        g.pose().translate(0, 0, 9000);
        int width = font.width(line) + 16;
        g.fill(2, 2, 2 + width, 16, 0xC0101318);
        g.fill(5, 6, 10, 11, color);
        g.drawString(font, line, 14, 5, color == GREEN ? GREY : color, false);
        g.pose().popPose();
        g.flush();
    }
}
