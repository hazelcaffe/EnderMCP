package com.example.waypoints;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Draws everything itself and has no widgets, like many screens of real mods. */
final class WaypointScreen extends Screen {
    static final int ROW_WIDTH = 160, ROW_HEIGHT = 14;
    private String selected;

    WaypointScreen() { super(Component.literal("Waypoints")); }

    String selected() { return selected; }

    int rowX() { return (width - ROW_WIDTH) / 2; }

    int rowY(int row) { return 40 + row * (ROW_HEIGHT + 2); }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawCenteredString(font, title, width / 2, 20, 0xFFFFFF);
        int row = 0;
        for (String name : WaypointsMod.WAYPOINTS.keySet()) {
            int y = rowY(row++);
            g.fill(rowX(), y, rowX() + ROW_WIDTH, y + ROW_HEIGHT, name.equals(selected) ? 0xFF2E7D32 : 0xFF444444);
            g.drawString(font, name, rowX() + 4, y + 3, 0xFFFFFF);
        }
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        List<String> names = List.copyOf(WaypointsMod.WAYPOINTS.keySet());
        for (int i = 0; i < names.size(); i++) {
            if (x >= rowX() && x < rowX() + ROW_WIDTH && y >= rowY(i) && y < rowY(i) + ROW_HEIGHT) {
                selected = names.get(i);
                return true;
            }
        }
        return super.mouseClicked(x, y, button);
    }
}
